package com.example.scanner

import com.example.core.fs.FileSource

enum class ModuleId(
    val id: String,
    val title: String,
    val subtitle: String,
    val isQuickScannable: Boolean = true,
) {
    CORPSE_FINDER("corpse_finder", "CorpseFinder", "Orphaned app data & leftovers", true),
    APP_CLEANER("app_cleaner", "AppCleaner", "Expendable app caches", true),
    SYSTEM_CLEANER("system_cleaner", "SystemCleaner", "Rule-based junk & temp files", true),
    DEDUPLICATOR("deduplicator", "Deduplicator", "Two-pass SHA-256 duplicates", true),
    STORAGE_ANALYZER("storage_analyzer", "StorageAnalyzer", "Visual disk breakdown", false),
    APP_CONTROL("app_control", "AppControl", "Package & app manager", false),
    MEDIA_SQUEEZER("media_squeezer", "MediaSqueezer", "Lossy photo compressor", false),
    SWIPER("swiper", "Swiper", "Swipe-based media triage", false),
}

data class ScanProgress(
    val isScanning: Boolean = false,
    val moduleTitle: String = "",
    val currentPath: String = "",
    val progressFraction: Float = 0f,
    val foundBytes: Long = 0L,
)

data class DeleteOutcome(
    val deletedKeys: Set<String> = emptySet(),
    val failedKeys: Set<String> = emptySet(),
    val reclaimedBytes: Long = 0L,
) {
    val deletedCount: Int get() = deletedKeys.size
    val failedCount: Int get() = failedKeys.size
}

data class CorpseItem(
    val path: String,
    val suspectedPackage: String,
    val areaLabel: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val source: FileSource,
    val selected: Boolean = true,
)

data class AppCacheItem(
    val packageName: String,
    val appName: String,
    val isSystemApp: Boolean,
    val cacheBytes: Long,
    val externalCachePaths: List<String>,
    val rootCachePaths: List<String>,
    val selected: Boolean = true,
)

enum class JunkCategory(val label: String) {
    EMPTY_DIR("Empty Directories"),
    TEMP_FILE("Temporary Files"),
    LOG_CRASH("Logs & Crash Dumps"),
    THUMBNAILS("Thumbnail Caches"),
    ORPHAN_APK("Installer APKs"),
    CUSTOM("Custom Filter"),
}

data class JunkItem(
    val path: String,
    val name: String,
    val category: JunkCategory,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val isDirectory: Boolean,
    val source: FileSource,
    val selected: Boolean = true,
)

data class DuplicateFile(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val isOriginal: Boolean,
    val selected: Boolean,
)

data class DuplicateCluster(
    val sha256: String,
    val fileSizeBytes: Long,
    val files: List<DuplicateFile>,
) {
    val reclaimableBytes: Long
        get() = files.filter { !it.isOriginal && it.selected }.sumOf { it.sizeBytes }
    val totalDuplicateBytes: Long
        get() = files.drop(1).sumOf { it.sizeBytes }
}

enum class MediaCategory(val label: String) {
    VIDEO("Video"),
    IMAGES("Images"),
    AUDIO("Audio"),
    ARCHIVES("Archives"),
    APKS("APKs"),
    DOCUMENTS("Documents"),
    OTHER("Other"),
}

data class AnalyzerEntry(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val childCount: Int,
    val lastModifiedMs: Long,
    val category: MediaCategory,
    val fractionOfParent: Float,
)

data class AnalyzerSnapshot(
    val currentPath: String,
    val parentPath: String?,
    val entries: List<AnalyzerEntry>,
    val totalBytes: Long,
    val categoryTotals: Map<MediaCategory, Long>,
)

data class ManagedApp(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val uid: Int,
    val apkPath: String,
    val isSystemApp: Boolean,
    val isEnabled: Boolean,
    val isRunning: Boolean,
    val appBytes: Long,
    val dataBytes: Long,
    val cacheBytes: Long,
    val firstInstallTime: Long,
    val lastUpdateTime: Long,
) {
    val totalBytes: Long get() = appBytes + dataBytes + cacheBytes
}

enum class AppSortOrder(val label: String) {
    TOTAL_SIZE("Total Size"),
    CACHE_SIZE("Cache Size"),
    NAME("Name"),
    INSTALL_DATE("Install Date"),
    LAST_UPDATED("Last Updated"),
}

enum class AppFilterTag(val label: String) {
    ALL("All"),
    USER("User"),
    SYSTEM("System"),
    DISABLED("Disabled"),
    RUNNING("Running"),
}

data class MediaImageItem(
    val path: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val width: Int,
    val height: Int,
    val lastModifiedMs: Long,
    val selected: Boolean = false,
)

data class SwiperMediaItem(
    val path: String,
    val name: String,
    val bucketName: String,
    val sizeBytes: Long,
    val isVideo: Boolean,
    val lastModifiedMs: Long,
)

data class ModuleSummary(
    val moduleId: ModuleId,
    val itemCount: Int = 0,
    val totalBytes: Long = 0L,
    val lastScannedMs: Long = 0L,
)
