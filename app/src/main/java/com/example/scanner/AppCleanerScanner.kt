package com.example.scanner

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Environment
import com.example.core.fs.FileOperator
import com.example.core.privilege.AccessMode
import com.example.core.privilege.PrivilegeManager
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
    ): List<AppCacheItem> = withContext(Dispatchers.IO) {
        val matcher = exclusionRepository.getMatcher()
        val pm = context.packageManager
        val packages = try {
            pm.getInstalledPackages(0)
        } catch (_: Exception) {
            emptyList()
        }
        val sdRoot = Environment.getExternalStorageDirectory().absolutePath
        val isRoot = privilegeManager.activeMode.value is AccessMode.Root
        val hasUsage = privilegeManager.hasUsageAccess()

        val results = mutableListOf<AppCacheItem>()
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
                val (_, _, cache) = StorageStatsHelper.getAppStorageStats(context, pkgName)
                reportedCache = cache
            }

            val extCache = "$sdRoot/Android/data/$pkgName/cache"
            val extCachePaths = mutableListOf<String>()
            if (!matcher.isPathExcluded(extCache) && fileOperator.exists(extCache)) {
                extCachePaths.add(extCache)
            }

            val rootCachePaths = mutableListOf<String>()
            if (isRoot) {
                val internalCache = "/data/data/$pkgName/cache"
                val codeCache = "/data/data/$pkgName/code_cache"
                if (!matcher.isPathExcluded(internalCache) && fileOperator.exists(internalCache)) {
                    rootCachePaths.add(internalCache)
                }
                if (!matcher.isPathExcluded(codeCache) && fileOperator.exists(codeCache)) {
                    rootCachePaths.add(codeCache)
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

        onProgress("Done", 1f, totalFound)
        results.sortedByDescending { it.cacheBytes }
    }

    suspend fun cleanDirect(items: List<AppCacheItem>): Pair<Int, Long> {
        val selected = items.filter { it.selected }
        val isRoot = privilegeManager.activeMode.value is AccessMode.Root
        var cleanedApps = 0
        var reclaimed = 0L
        for (item in selected) {
            val targets = if (isRoot) {
                item.rootCachePaths + item.externalCachePaths
            } else {
                item.externalCachePaths
            }
            val deleted = fileOperator.deleteBatch(targets)
            if (deleted > 0) {
                cleanedApps++
                reclaimed += item.cacheBytes
            }
        }
        return cleanedApps to reclaimed
    }
}
