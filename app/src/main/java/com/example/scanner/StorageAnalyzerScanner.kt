package com.example.scanner

import android.os.Environment
import com.example.core.fs.FileOperator
import com.example.core.privilege.AccessMode
import com.example.core.privilege.PrivilegeManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

    suspend fun inspectDirectory(dirPath: String): AnalyzerSnapshot = withContext(Dispatchers.IO) {
        val rawChildren = fileOperator.listChildren(dirPath)
        val categories = mutableMapOf<MediaCategory, Long>()

        val sizedEntries = rawChildren.map { entry ->
            val size = if (entry.isDirectory) {
                fileOperator.computeDirectorySize(entry.path, maxDepth = 3)
            } else {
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

        val normalized = dirPath.trimEnd('/')
        val parent = when {
            normalized.isEmpty() -> null
            privilegeManager.activeMode.value is AccessMode.Root -> {
                normalized.substringBeforeLast('/').ifEmpty { "/" }
            }
            normalized == getDefaultRootPath().trimEnd('/') -> null
            else -> normalized.substringBeforeLast('/').ifEmpty { null }
        }

        AnalyzerSnapshot(
            currentPath = dirPath,
            parentPath = parent,
            entries = entries,
            totalBytes = sizedEntries.sumOf { it.second },
            categoryTotals = categories,
        )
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
