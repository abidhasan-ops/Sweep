package com.example.scanner

import android.os.Environment
import com.example.core.fs.FileOperator
import com.example.core.privilege.AccessMode
import com.example.core.privilege.PrivilegeManager
import com.example.core.utils.RequiredPermission
import com.example.core.utils.ScanResult
import com.example.data.db.CustomFilterEntity
import com.example.data.repo.ExclusionRepository
import com.example.data.repo.FilterRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * SystemCleaner: Rule-based junk filter scanning empty dirs, temp files, logs/crash dumps,
 * thumbnail caches, orphaned APK installers, and user-defined custom filters.
 */
class SystemCleanerScanner(
    private val privilegeManager: PrivilegeManager,
    private val fileOperator: FileOperator,
    private val exclusionRepository: ExclusionRepository,
    private val filterRepository: FilterRepository,
) {
    private val tempExtensions = setOf("tmp", "temp", "bak", "old", "chk", "part")
    private val logExtensions = setOf("log", "dump", "trace", "tombstone")

    suspend fun scan(
        onProgress: (path: String, fraction: Float, foundBytes: Long) -> Unit = { _, _, _ -> },
    ): ScanResult<List<JunkItem>> = withContext(Dispatchers.IO) {
        val mode = privilegeManager.activeMode.value
        val isRoot = mode is AccessMode.Root
        val isStandard = mode is AccessMode.Standard
        if (isStandard && !privilegeManager.hasAllFilesAccess()) {
            onProgress("Permission required", 1f, 0L)
            return@withContext ScanResult.PermissionMissing(
                permission = RequiredPermission.ALL_FILES_ACCESS,
                message = "Grant All Files Access to scan Downloads, thumbnails, temp files, and empty folders.",
                partialData = emptyList(),
            )
        }

        val matcher = exclusionRepository.getMatcher()
        val customFilters = filterRepository.getEnabledFilters()
        val sdRoot = Environment.getExternalStorageDirectory().absolutePath

        val scanRoots = mutableListOf(
            "$sdRoot/Download",
            "$sdRoot/DCIM/.thumbnails",
            "$sdRoot/Pictures/.thumbnails",
            "$sdRoot/Documents",
            "$sdRoot/Android/data",
        )
        if (isRoot) {
            scanRoots.addAll(
                listOf(
                    "/data/log",
                    "/data/tombstones",
                    "/data/anr",
                    "/cache",
                ),
            )
        }

        val results = mutableListOf<JunkItem>()
        val seen = mutableSetOf<String>()
        val warnings = mutableListOf<String>()
        var totalBytes = 0L
        val nowMs = System.currentTimeMillis()
        var fatalError: Throwable? = null

        scanRoots.forEachIndexed { idx, rootPath ->
            onProgress(rootPath, idx.toFloat() / scanRoots.size.coerceAtLeast(1), totalBytes)
            if (matcher.isPathExcluded(rootPath)) return@forEachIndexed

            try {
                if (isStandard) {
                    val rootDir = File(rootPath)
                    if (rootDir.exists() && (!rootDir.canRead() || rootDir.listFiles() == null)) {
                        warnings.add("Skipped restricted path: $rootPath")
                        return@forEachIndexed
                    }
                }
                val entries = fileOperator.listFilesRecursive(rootPath, maxFiles = 1200)
                for (entry in entries) {
                    if (entry.path in seen) continue
                    if (matcher.isPathExcluded(entry.path)) continue

                    val category = classifyEntry(entry.path, entry.name, entry.isDirectory, rootPath)
                        ?: matchCustomFilter(entry.path, entry.name, entry.sizeBytes, entry.lastModifiedMs, nowMs, customFilters)
                    if (category != null) {
                        seen.add(entry.path)
                        totalBytes += entry.sizeBytes
                        results.add(
                            JunkItem(
                                path = entry.path,
                                name = entry.name,
                                category = category,
                                sizeBytes = entry.sizeBytes,
                                lastModifiedMs = entry.lastModifiedMs,
                                isDirectory = entry.isDirectory,
                                source = entry.source,
                            ),
                        )
                    }
                }

                // Also detect empty immediate subdirectories under Download/Documents
                if (rootPath.endsWith("/Download") || rootPath.endsWith("/Documents")) {
                    val children = fileOperator.listChildren(rootPath)
                    for (child in children) {
                        if (child.isDirectory && child.childCount == 0 && child.path !in seen && !matcher.isPathExcluded(child.path)) {
                            seen.add(child.path)
                            results.add(
                                JunkItem(
                                    path = child.path,
                                    name = child.name,
                                    category = JunkCategory.EMPTY_DIR,
                                    sizeBytes = 0L,
                                    lastModifiedMs = child.lastModifiedMs,
                                    isDirectory = true,
                                    source = child.source,
                                ),
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                fatalError = e
                warnings.add("Failed scanning $rootPath: ${e.message ?: e::class.java.simpleName}")
            }
        }

        // Explicitly include user custom filter root paths if outside standard scanRoots
        for (filter in customFilters) {
            if (filter.pathPrefix.isBlank() || filter.pathPrefix in scanRoots) continue
            try {
                val entries = fileOperator.listFilesRecursive(filter.pathPrefix, maxFiles = 500)
                for (entry in entries) {
                    if (entry.path in seen || matcher.isPathExcluded(entry.path)) continue
                    val matched = matchCustomFilter(
                        entry.path, entry.name, entry.sizeBytes, entry.lastModifiedMs, nowMs, listOf(filter),
                    )
                    if (matched != null) {
                        seen.add(entry.path)
                        totalBytes += entry.sizeBytes
                        results.add(
                            JunkItem(
                                path = entry.path,
                                name = entry.name,
                                category = matched,
                                sizeBytes = entry.sizeBytes,
                                lastModifiedMs = entry.lastModifiedMs,
                                isDirectory = entry.isDirectory,
                                source = entry.source,
                            ),
                        )
                    }
                }
            } catch (e: Exception) {
                warnings.add("Custom rule '${filter.name}' failed: ${e.message ?: e::class.java.simpleName}")
            }
        }

        val sorted = results.sortedByDescending { it.sizeBytes }
        onProgress("Done", 1f, totalBytes)
        if (sorted.isEmpty() && fatalError != null) {
            ScanResult.Error(
                message = warnings.firstOrNull() ?: "System scan failed: ${fatalError?.message}",
                cause = fatalError,
                partialData = sorted,
            )
        } else {
            ScanResult.Success(data = sorted, warnings = warnings)
        }
    }

    private fun classifyEntry(
        path: String,
        name: String,
        isDirectory: Boolean,
        rootPath: String,
    ): JunkCategory? {
        if (isDirectory) return null
        val lower = name.lowercase()
        val ext = lower.substringAfterLast('.', "")
        return when {
            path.contains("/.thumbnails/", ignoreCase = true) || rootPath.endsWith("/.thumbnails") ->
                JunkCategory.THUMBNAILS
            rootPath.startsWith("/data/log") || rootPath.startsWith("/data/tombstones") ||
                rootPath.startsWith("/data/anr") || ext in logExtensions ->
                JunkCategory.LOG_CRASH
            ext in tempExtensions || name.startsWith("~") ->
                JunkCategory.TEMP_FILE
            ext == "apk" && path.contains("/Download", ignoreCase = true) ->
                JunkCategory.ORPHAN_APK
            else -> null
        }
    }

    private fun matchCustomFilter(
        path: String,
        name: String,
        sizeBytes: Long,
        lastModifiedMs: Long,
        nowMs: Long,
        filters: List<CustomFilterEntity>,
    ): JunkCategory? {
        val ext = name.substringAfterLast('.', "").lowercase()
        for (filter in filters) {
            if (filter.pathPrefix.isNotBlank() && !path.startsWith(filter.pathPrefix)) continue
            if (filter.minSizeBytes > 0L && sizeBytes < filter.minSizeBytes) continue
            if (filter.minAgeDays > 0) {
                val ageDays = (nowMs - lastModifiedMs) / 86_400_000L
                if (ageDays < filter.minAgeDays) continue
            }
            val exts = filter.extensionFilter
                .split(',')
                .map { it.trim().lowercase().removePrefix(".") }
                .filter { it.isNotEmpty() }
            if (exts.isNotEmpty() && ext !in exts) continue
            if (filter.regexPattern.isNotBlank()) {
                val matched = try {
                    Regex(filter.regexPattern, RegexOption.IGNORE_CASE).containsMatchIn(name)
                } catch (_: Exception) {
                    false
                }
                if (!matched) continue
            }
            return JunkCategory.CUSTOM
        }
        return null
    }

    suspend fun clean(items: List<JunkItem>): DeleteOutcome {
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
