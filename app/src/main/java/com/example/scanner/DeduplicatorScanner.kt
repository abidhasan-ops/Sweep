package com.example.scanner

import android.os.Build
import android.os.Environment
import com.example.core.fs.FileOperator
import com.example.core.fs.FileSource
import com.example.core.utils.Formatters
import com.example.core.utils.RequiredPermission
import com.example.core.utils.ScanResult
import com.example.data.repo.ExclusionRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Deduplicator: Two-pass duplicate detection engine.
 * - Pass 1: Group files by exact byte size.
 * - Pass 2: Fast 64KB head/tail partial SHA-256 hash, then full file SHA-256 hash.
 * Keeps the oldest/original copy unchecked and auto-selects redundant duplicates.
 */
class DeduplicatorScanner(
    private val fileOperator: FileOperator,
    private val exclusionRepository: ExclusionRepository,
) {
    suspend fun scan(
        minFileSizeBytes: Long = 10_240L,
        onProgress: (path: String, fraction: Float, foundBytes: Long) -> Unit = { _, _, _ -> },
    ): ScanResult<List<DuplicateCluster>> = withContext(Dispatchers.IO) {
        val isStandard = fileOperator.source == FileSource.STANDARD
        val hasAllFiles = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            true
        }
        if (isStandard && !hasAllFiles) {
            onProgress("Permission required", 1f, 0L)
            return@withContext ScanResult.PermissionMissing(
                permission = RequiredPermission.ALL_FILES_ACCESS,
                message = "Grant All Files Access to scan shared media and document folders for duplicates.",
                partialData = emptyList(),
            )
        }

        val matcher = exclusionRepository.getMatcher()
        val sdRoot = Environment.getExternalStorageDirectory().absolutePath
        val scanDirs = listOf(
            "$sdRoot/DCIM",
            "$sdRoot/Pictures",
            "$sdRoot/Download",
            "$sdRoot/Documents",
            "$sdRoot/Music",
            "$sdRoot/Movies",
        )

        // Pass 1: Collect & group by exact byte size
        val bySize = mutableMapOf<Long, MutableList<File>>()
        val warnings = mutableListOf<String>()
        var readableDirCount = 0
        var lastError: Throwable? = null

        scanDirs.forEachIndexed { idx, dir ->
            onProgress("Pass 1 • $dir", (idx.toFloat() / scanDirs.size) * 0.45f, 0L)
            if (matcher.isPathExcluded(dir)) return@forEachIndexed
            try {
                if (isStandard) {
                    val f = File(dir)
                    if (!f.exists()) return@forEachIndexed
                    if (!f.canRead() || f.listFiles() == null) {
                        warnings.add("Permission denied reading $dir")
                        return@forEachIndexed
                    }
                    readableDirCount++
                } else {
                    readableDirCount++
                }
                val entries = fileOperator.listFilesRecursive(dir, maxFiles = 2000)
                for (entry in entries) {
                    if (entry.isDirectory || entry.sizeBytes < minFileSizeBytes) continue
                    if (matcher.isPathExcluded(entry.path)) continue
                    val f = File(entry.path)
                    if (f.exists() && f.canRead()) {
                        bySize.getOrPut(entry.sizeBytes) { mutableListOf() }.add(f)
                    }
                }
            } catch (e: Exception) {
                lastError = e
                warnings.add("Failed scanning $dir: ${e.message ?: e::class.java.simpleName}")
            }
        }

        if (readableDirCount == 0 && warnings.isNotEmpty()) {
            onProgress("Error", 1f, 0L)
            return@withContext ScanResult.Error(
                message = warnings.first(),
                cause = lastError,
                partialData = emptyList(),
            )
        }

        val sizeCandidates = bySize.values.filter { it.size > 1 }
        if (sizeCandidates.isEmpty()) {
            onProgress("Done", 1f, 0L)
            return@withContext ScanResult.Success(data = emptyList(), warnings = warnings)
        }

        // Pass 2a: Partial 64KB head/tail SHA-256 hash
        val partialBuckets = mutableMapOf<String, MutableList<File>>()
        var hashFailures = 0
        sizeCandidates.forEachIndexed { idx, group ->
            onProgress(
                "Pass 2 • Partial hash (${group.first().name})",
                0.45f + (idx.toFloat() / sizeCandidates.size) * 0.30f,
                0L,
            )
            val size = group.first().length()
            for (f in group) {
                val partial = Formatters.partialSha256(f)
                if (partial == null) {
                    hashFailures++
                    continue
                }
                partialBuckets.getOrPut("$size:$partial") { mutableListOf() }.add(f)
            }
        }

        val fullCandidates = partialBuckets.values.filter { it.size > 1 }
        val clusters = mutableListOf<DuplicateCluster>()
        var reclaimable = 0L

        // Pass 2b: Full SHA-256 hash confirmation
        fullCandidates.forEachIndexed { idx, group ->
            onProgress(
                "Pass 2 • Full SHA-256 (${group.first().name})",
                0.75f + (idx.toFloat() / fullCandidates.size.coerceAtLeast(1)) * 0.25f,
                reclaimable,
            )
            val byFullHash = mutableMapOf<String, MutableList<File>>()
            for (f in group) {
                val hash = Formatters.fullSha256(f)
                if (hash == null) {
                    hashFailures++
                    continue
                }
                byFullHash.getOrPut(hash) { mutableListOf() }.add(f)
            }
            for ((hash, files) in byFullHash) {
                if (files.size < 2) continue
                val sorted = files.sortedBy { it.lastModified() }
                val dupFiles = sorted.mapIndexed { i, f ->
                    DuplicateFile(
                        path = f.absolutePath,
                        name = f.name,
                        sizeBytes = f.length(),
                        lastModifiedMs = f.lastModified(),
                        isOriginal = i == 0,
                        selected = i > 0, // Keep oldest original unchecked!
                    )
                }
                val cluster = DuplicateCluster(
                    sha256 = hash,
                    fileSizeBytes = sorted.first().length(),
                    files = dupFiles,
                )
                reclaimable += cluster.reclaimableBytes
                clusters.add(cluster)
            }
        }

        if (hashFailures > 0) {
            warnings.add("Skipped $hashFailures unreadable files during hashing.")
        }

        onProgress("Done", 1f, reclaimable)
        ScanResult.Success(
            data = clusters.sortedByDescending { it.totalDuplicateBytes },
            warnings = warnings,
        )
    }

    suspend fun clean(clusters: List<DuplicateCluster>): Pair<Int, Long> {
        val toDelete = clusters.flatMap { it.files }.filter { it.selected && !it.isOriginal }
        val deleted = fileOperator.deleteBatch(toDelete.map { it.path })
        val bytes = toDelete.take(deleted).sumOf { it.sizeBytes }
        return deleted to bytes
    }
}
