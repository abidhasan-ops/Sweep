package com.example.scanner

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import com.example.core.fs.FileOperator
import com.example.core.privilege.AccessMode
import com.example.core.privilege.PrivilegeManager
import com.example.core.utils.RequiredPermission
import com.example.core.utils.ScanResult
import com.example.data.repo.ExclusionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * CorpseFinder: Identifies orphaned directories left behind by uninstalled apps.
 * - Non-Root: /Android/data, /Android/obb, /Android/media
 * - Root (Extended): /data/data, /data/user/0, /data/user_de/0, /data/media/0/Android/data, /data/app
 */
class CorpseFinderScanner(
    private val context: Context,
    private val privilegeManager: PrivilegeManager,
    private val fileOperator: FileOperator,
    private val exclusionRepository: ExclusionRepository,
) {
    private val pkgNameRegex = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")

    suspend fun scan(
        onProgress: (path: String, fraction: Float, foundBytes: Long) -> Unit = { _, _, _ -> },
    ): ScanResult<List<CorpseItem>> = withContext(Dispatchers.IO) {
        val mode = privilegeManager.activeMode.value
        val isRoot = mode is AccessMode.Root
        val isStandard = mode is AccessMode.Standard
        val hasAllFiles = privilegeManager.hasAllFilesAccess()

        if (isStandard && !hasAllFiles) {
            onProgress("Permission required", 1f, 0L)
            return@withContext ScanResult.PermissionMissing(
                permission = RequiredPermission.ALL_FILES_ACCESS,
                message = "Grant All Files Access to scan orphaned app folders in shared storage.",
                partialData = emptyList(),
            )
        }

        val matcher = exclusionRepository.getMatcher()
        val pm = context.packageManager
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            PackageManager.MATCH_UNINSTALLED_PACKAGES or PackageManager.MATCH_DISABLED_COMPONENTS
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_UNINSTALLED_PACKAGES
        }
        val installedPackages = try {
            pm.getInstalledPackages(flags).map { it.packageName }.toSet()
        } catch (e: Exception) {
            onProgress("Error", 1f, 0L)
            return@withContext ScanResult.Error(
                message = "Unable to query installed packages: ${e.message ?: e::class.java.simpleName}",
                cause = e,
            )
        }
        if (installedPackages.isEmpty()) {
            onProgress("Error", 1f, 0L)
            return@withContext ScanResult.Error(
                message = "PackageManager returned no installed packages; aborting scan to prevent false positives.",
            )
        }

        val sdRoot = Environment.getExternalStorageDirectory().absolutePath
        val targets = mutableListOf(
            "$sdRoot/Android/data" to "External Data",
            "$sdRoot/Android/obb" to "External OBB",
            "$sdRoot/Android/media" to "External Media",
        )

        if (isRoot) {
            targets.addAll(
                listOf(
                    "/data/data" to "Internal Data",
                    "/data/user/0" to "User 0 Data",
                    "/data/user_de/0" to "Device Encrypted Data",
                    "/data/media/0/Android/data" to "Media0 Android Data",
                    "/data/app" to "App Leftovers",
                ),
            )
        }

        val results = mutableListOf<CorpseItem>()
        val seenPaths = mutableSetOf<String>()
        val warnings = mutableListOf<String>()
        val unreadableRestricted = mutableListOf<String>()
        var totalFoundBytes = 0L

        targets.forEachIndexed { idx, (dirPath, label) ->
            onProgress(dirPath, idx.toFloat() / targets.size.coerceAtLeast(1), totalFoundBytes)
            try {
                if (isStandard && (dirPath.endsWith("/Android/data") || dirPath.endsWith("/Android/obb"))) {
                    val dir = File(dirPath)
                    if (dir.exists() && (!dir.canRead() || dir.listFiles() == null)) {
                        unreadableRestricted.add(dirPath)
                        return@forEachIndexed
                    }
                }
                val children = fileOperator.listChildren(dirPath)
                for (child in children) {
                    if (!child.isDirectory) continue
                    val candidates = if (dirPath == "/data/app" && child.name.startsWith("~~")) {
                        // Android 11+ stores apps at /data/app/~~random==/<pkg>-random==
                        fileOperator.listChildren(child.path)
                            .filter { it.isDirectory }
                    } else {
                        listOf(child)
                    }

                    for (entry in candidates) {
                        if (entry.path in seenPaths) continue
                        if (matcher.isPathExcluded(entry.path)) continue

                        val candidatePkg = extractPackageName(entry.name, dirPath) ?: continue
                        if (candidatePkg in installedPackages) continue
                        if (matcher.isPackageExcluded(candidatePkg)) continue
                        if (candidatePkg == context.packageName) continue

                        val size = fileOperator.computeDirectorySize(entry.path, maxDepth = 4)
                        seenPaths.add(entry.path)
                        totalFoundBytes += size
                        results.add(
                            CorpseItem(
                                path = entry.path,
                                suspectedPackage = candidatePkg,
                                areaLabel = label,
                                sizeBytes = size,
                                lastModifiedMs = entry.lastModifiedMs,
                                source = entry.source,
                            ),
                        )
                    }
                }
            } catch (se: SecurityException) {
                warnings.add("Permission denied: $dirPath")
                unreadableRestricted.add(dirPath)
            } catch (e: Exception) {
                warnings.add("Failed scanning $dirPath: ${e.message ?: e::class.java.simpleName}")
            }
        }

        val sorted = results.sortedByDescending { it.sizeBytes }
        onProgress("Done", 1f, totalFoundBytes)

        if (isStandard && unreadableRestricted.isNotEmpty()) {
            ScanResult.PermissionMissing(
                permission = RequiredPermission.ROOT_OR_SHIZUKU,
                message = "Android restricts ${unreadableRestricted.joinToString(", ")} in Standard mode. Enable Shizuku or Root for full scanning.",
                partialData = sorted,
            )
        } else {
            ScanResult.Success(data = sorted, warnings = warnings)
        }
    }

    private fun extractPackageName(folderName: String, parentDir: String): String? {
        if (parentDir == "/data/app") {
            if (folderName.startsWith("~~")) return null
            // Handle <pkg>-<base64hash>== or legacy <pkg>-1 / <pkg>-2
            val trimmed = folderName.substringBefore('-')
            return if (pkgNameRegex.matches(trimmed)) trimmed else null
        }
        return if (pkgNameRegex.matches(folderName)) folderName else null
    }

    suspend fun clean(items: List<CorpseItem>): DeleteOutcome {
        val selected = items.filter { it.selected }
        val deletedPaths = mutableSetOf<String>()
        val failedPaths = mutableSetOf<String>()
        var reclaimed = 0L
        for (item in selected) {
            val ok = try {
                fileOperator.delete(item.path)
            } catch (_: Exception) {
                false
            }
            if (ok) {
                deletedPaths.add(item.path)
                reclaimed += item.sizeBytes
            } else {
                failedPaths.add(item.path)
            }
        }
        return DeleteOutcome(
            deletedKeys = deletedPaths,
            failedKeys = failedPaths,
            reclaimedBytes = reclaimed,
        )
    }
}
