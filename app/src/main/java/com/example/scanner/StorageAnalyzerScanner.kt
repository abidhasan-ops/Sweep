package com.example.scanner

import android.os.Environment
import com.example.core.fs.FileOperator
import com.example.core.privilege.AccessMode
import com.example.core.privilege.PrivilegeManager
import com.example.core.utils.RequiredPermission
import com.example.core.utils.ScanResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * StorageAnalyzer: Interactive drill-down disk explorer sorted by descending size
 * with MIME-type category totals. Supports `/` and `/data` in Root mode and
 * `/storage/emulated/0` in Non-Root mode.
 */
class StorageAnalyzerScanner(
    private val privilegeManager: PrivilegeManager,
    private val fileOperator: FileOperator,
) {
    fun getDefaultRootPath(): String {
        return Environment.getExternalStorageDirectory().absolutePath
    }

    fun getAvailableRoots(): List<Pair<String, String>> {
        val sd = Environment.getExternalStorageDirectory().absolutePath
        val roots = mutableListOf(sd to "Internal Storage")
        if (privilegeManager.activeMode.value is AccessMode.Root) {
            roots.add("/data" to "Data Partition (/data)")
            roots.add("/" to "System Root (/)")
        }
        return roots
    }

    suspend fun inspectDirectory(dirPath: String): ScanResult<AnalyzerSnapshot> = withContext(Dispatchers.IO) {
        val mode = privilegeManager.activeMode.value
        val isStandard = mode is AccessMode.Standard
        val isSharedStorage = dirPath.startsWith(getDefaultRootPath()) ||
            dirPath.startsWith("/sdcard") ||
            dirPath.startsWith("/storage/")
        val isProtectedRoot = dirPath.startsWith("/data") ||
            dirPath == "/" ||
            dirPath.contains("/Android/data") ||
            dirPath.contains("/Android/obb")

        val normalized = dirPath.trimEnd('/')
        val parent = when {
            normalized.isEmpty() -> null
            mode is AccessMode.Root -> {
                normalized.substringBeforeLast('/').ifEmpty { "/" }
            }
            normalized == getDefaultRootPath().trimEnd('/') -> null
            else -> normalized.substringBeforeLast('/').ifEmpty { null }
        }
        val emptySnapshot = AnalyzerSnapshot(
            currentPath = dirPath,
            parentPath = parent,
            entries = emptyList(),
            totalBytes = 0L,
            categoryTotals = emptyMap(),
        )

        if (isStandard && isSharedStorage && !privilegeManager.hasAllFilesAccess()) {
            return@withContext ScanResult.PermissionMissing(
                permission = RequiredPermission.ALL_FILES_ACCESS,
                message = "Grant All Files Access to browse $dirPath.",
                partialData = emptySnapshot,
            )
        }

        if (isStandard && isProtectedRoot) {
            return@withContext ScanResult.PermissionMissing(
                permission = RequiredPermission.ROOT_OR_SHIZUKU,
                message = "Protected directory ($dirPath) requires Root or Shizuku access.",
                partialData = emptySnapshot,
            )
        }

        try {
            if (isStandard) {
                val dir = File(dirPath)
                if (!dir.exists()) {
                    return@withContext ScanResult.Error(
                        message = "Directory does not exist: $dirPath",
                        partialData = emptySnapshot,
                    )
                }
                if (!dir.canRead() || dir.listFiles() == null) {
                    return@withContext ScanResult.PermissionMissing(
                        permission = if (isSharedStorage) RequiredPermission.ALL_FILES_ACCESS else RequiredPermission.ROOT_OR_SHIZUKU,
                        message = "Access denied while reading $dirPath.",
                        partialData = emptySnapshot,
                    )
                }
            }

            val rawChildren = fileOperator.listChildren(dirPath)
            val categories = mutableMapOf<MediaCategory, Long>()
            val warnings = mutableListOf<String>()

            val sizedEntries = rawChildren.map { entry ->
                val size = try {
                    if (entry.isDirectory) {
                        fileOperator.computeDirectorySize(entry.path, maxDepth = 3)
                    } else {
                        entry.sizeBytes
                    }
                } catch (e: Exception) {
                    warnings.add("Could not measure ${entry.name}: ${e.message ?: e::class.java.simpleName}")
                    entry.sizeBytes
                }
                val category = if (entry.isDirectory) MediaCategory.OTHER else classifyCategory(entry.name)
                if (!entry.isDirectory) {
                    categories[category] = (categories[category] ?: 0L) + size
                }
                Triple(entry, size, category)
            }.sortedByDescending { it.second }

            val totalBytes = sizedEntries.sumOf { it.second }.coerceAtLeast(1L)
            val entries = sizedEntries.map { (entry, size, category) ->
                AnalyzerEntry(
                    path = entry.path,
                    name = entry.name,
                    isDirectory = entry.isDirectory,
                    sizeBytes = size,
                    childCount = entry.childCount,
                    lastModifiedMs = entry.lastModifiedMs,
                    category = category,
                    fractionOfParent = (size.toFloat() / totalBytes).coerceIn(0f, 1f),
                )
            }

            ScanResult.Success(
                data = AnalyzerSnapshot(
                    currentPath = dirPath,
                    parentPath = parent,
                    entries = entries,
                    totalBytes = sizedEntries.sumOf { it.second },
                    categoryTotals = categories,
                ),
                warnings = warnings,
            )
        } catch (se: SecurityException) {
            ScanResult.PermissionMissing(
                permission = if (isSharedStorage) RequiredPermission.ALL_FILES_ACCESS else RequiredPermission.ROOT_OR_SHIZUKU,
                message = "Permission denied for $dirPath: ${se.message ?: "SecurityException"}",
                partialData = emptySnapshot,
            )
        } catch (e: Exception) {
            ScanResult.Error(
                message = "Failed to inspect $dirPath: ${e.message ?: e::class.java.simpleName}",
                cause = e,
                partialData = emptySnapshot,
            )
        }
    }

    suspend fun deleteEntry(path: String): Boolean = fileOperator.delete(path)

    private fun classifyCategory(name: String): MediaCategory {
        return when (name.substringAfterLast('.', "").lowercase()) {
            "mp4", "mkv", "avi", "mov", "webm", "3gp" -> MediaCategory.VIDEO
            "jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp" -> MediaCategory.IMAGES
            "mp3", "wav", "flac", "aac", "ogg", "m4a", "opus" -> MediaCategory.AUDIO
            "zip", "rar", "7z", "tar", "gz", "bz2", "xz" -> MediaCategory.ARCHIVES
            "apk", "apks", "xapk", "aab" -> MediaCategory.APKS
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "txt", "csv", "md" -> MediaCategory.DOCUMENTS
            else -> MediaCategory.OTHER
        }
    }
}
