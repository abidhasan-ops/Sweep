package com.example.scanner

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import com.example.core.fs.FileOperator
import com.example.core.privilege.AccessMode
import com.example.core.privilege.PrivilegeManager
import com.example.data.repo.ExclusionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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
    ): List<CorpseItem> = withContext(Dispatchers.IO) {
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
        } catch (_: Exception) {
            emptySet()
        }

        val sdRoot = Environment.getExternalStorageDirectory().absolutePath
        val targets = mutableListOf(
            "$sdRoot/Android/data" to "External Data",
            "$sdRoot/Android/obb" to "External OBB",
            "$sdRoot/Android/media" to "External Media",
        )

        val isRoot = privilegeManager.activeMode.value is AccessMode.Root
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
        var totalFoundBytes = 0L

        targets.forEachIndexed { idx, (dirPath, label) ->
            onProgress(dirPath, idx.toFloat() / targets.size.coerceAtLeast(1), totalFoundBytes)
            val children = fileOperator.listChildren(dirPath)
            for (child in children) {
                if (!child.isDirectory) continue
                if (child.path in seenPaths) continue
                if (matcher.isPathExcluded(child.path)) continue

                val candidatePkg = extractPackageName(child.name, dirPath) ?: continue
                if (candidatePkg in installedPackages) continue
                if (matcher.isPackageExcluded(candidatePkg)) continue
                if (candidatePkg == context.packageName) continue

                val size = fileOperator.computeDirectorySize(child.path, maxDepth = 4)
                seenPaths.add(child.path)
                totalFoundBytes += size
                results.add(
                    CorpseItem(
                        path = child.path,
                        suspectedPackage = candidatePkg,
                        areaLabel = label,
                        sizeBytes = size,
                        lastModifiedMs = child.lastModifiedMs,
                        source = child.source,
                    ),
                )
            }
        }

        onProgress("Done", 1f, totalFoundBytes)
        results.sortedByDescending { it.sizeBytes }
    }

    private fun extractPackageName(folderName: String, parentDir: String): String? {
        if (parentDir == "/data/app") {
            // Handle /data/app/~~hash==/com.pkg-hash== or legacy com.pkg-1
            val trimmed = folderName.substringBefore('-')
            return if (pkgNameRegex.matches(trimmed)) trimmed else null
        }
        return if (pkgNameRegex.matches(folderName)) folderName else null
    }

    suspend fun clean(items: List<CorpseItem>): Pair<Int, Long> {
        val selected = items.filter { it.selected }
        val deleted = fileOperator.deleteBatch(selected.map { it.path })
        val bytes = selected.take(deleted).sumOf { it.sizeBytes }
        return deleted to bytes
    }
}
