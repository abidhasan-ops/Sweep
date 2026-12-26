package com.example.scanner

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Environment
import com.example.core.fs.FileOperator
import com.example.core.privilege.AccessMode
import com.example.core.privilege.PrivilegeManager
import com.example.core.utils.RequiredPermission
import com.example.core.utils.ScanResult
import com.example.core.utils.StorageStatsHelper
import com.example.data.repo.ExclusionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * AppCleaner: Discovers expendable caches across installed apps using PackageManager,
 * StorageStatsManager, and direct filesystem probing.
 * - Root: Silently cleans /data/data/<pkg>/cache, code_cache, and external cache in batch.
 * - Non-Root: Cleans accessible external caches directly; queues remaining apps for
 *   CacheCleanerAccessibilityService automated clearing.
 */
class AppCleanerScanner(
    private val context: Context,
    private val privilegeManager: PrivilegeManager,
    private val fileOperator: FileOperator,
    private val exclusionRepository: ExclusionRepository,
) {
    suspend fun scan(
        includeSystemApps: Boolean = false,
        onProgress: (path: String, fraction: Float, foundBytes: Long) -> Unit = { _, _, _ -> },
    ): ScanResult<List<AppCacheItem>> = withContext(Dispatchers.IO) {
        val matcher = exclusionRepository.getMatcher()
        val pm = context.packageManager
        val packages = try {
            pm.getInstalledPackages(0)
        } catch (e: Exception) {
            onProgress("Error", 1f, 0L)
            return@withContext ScanResult.Error(
                message = "Unable to list installed packages: ${e.message ?: e::class.java.simpleName}",
                cause = e,
            )
        }
        val sdRoot = Environment.getExternalStorageDirectory().absolutePath
        val mode = privilegeManager.activeMode.value
        val isRoot = mode is AccessMode.Root
        val isStandard = mode is AccessMode.Standard
        val hasUsage = privilegeManager.hasUsageAccess()
        val hasAllFiles = privilegeManager.hasAllFilesAccess()

        val results = mutableListOf<AppCacheItem>()
        val warnings = mutableListOf<String>()
        var statFailures = 0
        var totalFound = 0L

        packages.forEachIndexed { idx, pkgInfo ->
            val appInfo = pkgInfo.applicationInfo ?: return@forEachIndexed
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            if (isSystem && !includeSystemApps) return@forEachIndexed
            val pkgName = pkgInfo.packageName
            if (pkgName == context.packageName) return@forEachIndexed
            if (matcher.isPackageExcluded(pkgName)) return@forEachIndexed

            if (idx % 5 == 0) {
                onProgress(pkgName, idx.toFloat() / packages.size.coerceAtLeast(1), totalFound)
            }

            var reportedCache = 0L
            if (hasUsage) {
                val statsResult = StorageStatsHelper.getAppStorageStatsResult(context, pkgName)
                statsResult.onSuccess { (_, _, cache) ->
                    reportedCache = cache
                }.onFailure {
                    statFailures++
                }
            }

            val extCache = "$sdRoot/Android/data/$pkgName/cache"
            val extCachePaths = mutableListOf<String>()
            if (!matcher.isPathExcluded(extCache)) {
                try {
                    if (fileOperator.exists(extCache)) extCachePaths.add(extCache)
                } catch (e: Exception) {
                    warnings.add("Failed reading $extCache: ${e.message ?: e::class.java.simpleName}")
                }
            }

            val rootCachePaths = mutableListOf<String>()
            if (isRoot) {
                val internalCache = "/data/data/$pkgName/cache"
                val codeCache = "/data/data/$pkgName/code_cache"
                try {
                    if (!matcher.isPathExcluded(internalCache) && fileOperator.exists(internalCache)) {
                        rootCachePaths.add(internalCache)
                    }
                    if (!matcher.isPathExcluded(codeCache) && fileOperator.exists(codeCache)) {
                        rootCachePaths.add(codeCache)
                    }
                } catch (e: Exception) {
                    warnings.add("Failed reading root cache for $pkgName: ${e.message ?: e::class.java.simpleName}")
                }
            }

            val probedSize = if (reportedCache == 0L && (extCachePaths.isNotEmpty() || rootCachePaths.isNotEmpty())) {
                (extCachePaths + rootCachePaths).sumOf { fileOperator.computeDirectorySize(it, maxDepth = 3) }
            } else {
                0L
            }

            val finalCacheBytes = maxOf(reportedCache, probedSize)
            if (finalCacheBytes > 4096L || rootCachePaths.isNotEmpty() || extCachePaths.isNotEmpty()) {
                val label = try {
                    appInfo.loadLabel(pm).toString()
                } catch (_: Exception) {
                    pkgName
                }
                totalFound += finalCacheBytes
                results.add(
                    AppCacheItem(
                        packageName = pkgName,
                        appName = label,
                        isSystemApp = isSystem,
                        cacheBytes = finalCacheBytes,
                        externalCachePaths = extCachePaths,
                        rootCachePaths = rootCachePaths,
                        selected = finalCacheBytes > 64 * 1024L,
                    ),
                )
            }
        }

        if (statFailures > 0) {
            warnings.add("Could not query storage stats for $statFailures apps.")
        }

        val sorted = results.sortedByDescending { it.cacheBytes }
        onProgress("Done", 1f, totalFound)

        val missing = mutableSetOf<RequiredPermission>()
        if (!hasUsage) missing.add(RequiredPermission.USAGE_ACCESS)
        if (isStandard && !hasAllFiles) missing.add(RequiredPermission.ALL_FILES_ACCESS)

        if (missing.isNotEmpty()) {
            val primary = if (!hasUsage) RequiredPermission.USAGE_ACCESS else RequiredPermission.ALL_FILES_ACCESS
            val reason = when {
                !hasUsage && isStandard && !hasAllFiles ->
                    "Usage Access and All Files Access are missing; cache totals are incomplete."
                !hasUsage ->
                    "Grant Usage Access so Sweep can read per-app cache sizes from StorageStatsManager."
                else ->
                    "Grant All Files Access to detect external app caches in shared storage."
            }
            ScanResult.PermissionMissing(
                permission = primary,
                message = reason,
                missingPermissions = missing,
                partialData = sorted,
            )
        } else {
            ScanResult.Success(data = sorted, warnings = warnings)
        }
    }

    suspend fun cleanDirect(items: List<AppCacheItem>): DeleteOutcome {
        val selected = items.filter { it.selected }
        val isRoot = privilegeManager.activeMode.value is AccessMode.Root
        val deletedPackages = mutableSetOf<String>()
        val failedPackages = mutableSetOf<String>()
        var reclaimed = 0L
        for (item in selected) {
            val targets = if (isRoot) {
                item.rootCachePaths + item.externalCachePaths
            } else {
                item.externalCachePaths
            }
            if (targets.isEmpty()) continue

            var deletedAny = false
            var failedAny = false
            var itemReclaimed = 0L
            for (path in targets) {
                val measuredSize = try {
                    fileOperator.computeDirectorySize(path, maxDepth = 4)
                } catch (_: Exception) {
                    0L
                }
                val ok = try {
                    fileOperator.delete(path)
                } catch (_: Exception) {
                    false
                }
                if (ok) {
                    deletedAny = true
                    itemReclaimed += measuredSize
                } else {
                    failedAny = true
                }
            }
            if (isRoot && deletedAny && !failedAny && itemReclaimed == 0L) {
                // Only fall back to reported cacheBytes when Root successfully wiped all targets
                // and du returned 0 (e.g. empty/stat-restricted metadata)
                itemReclaimed = item.cacheBytes
            }
            reclaimed += itemReclaimed
            if (deletedAny && !failedAny) {
                deletedPackages.add(item.packageName)
            } else if (failedAny) {
                failedPackages.add(item.packageName)
            }
        }
        return DeleteOutcome(
            deletedKeys = deletedPackages,
            failedKeys = failedPackages,
            reclaimedBytes = reclaimed,
        )
    }
}
