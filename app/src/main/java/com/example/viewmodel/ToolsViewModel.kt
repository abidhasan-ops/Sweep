package com.example.viewmodel

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.privilege.AccessMode
import com.example.core.utils.Formatters
import com.example.core.utils.ScanResult
import com.example.data.db.CustomFilterEntity
import com.example.data.prefs.SweepSettings
import com.example.scanner.AnalyzerSnapshot
import com.example.scanner.AppCacheItem
import com.example.scanner.AppFilterTag
import com.example.scanner.AppSortOrder
import com.example.scanner.CorpseItem
import com.example.scanner.DuplicateCluster
import com.example.scanner.JunkItem
import com.example.scanner.ManagedApp
import com.example.scanner.MediaImageItem
import com.example.scanner.ScanProgress
import com.example.scanner.SwiperFolder
import com.example.scanner.SwiperMediaItem
import com.example.service.AccessibilityQueueState
import com.example.service.CacheCleanerAccessibilityService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class ToolsUiState(
    val activeProgress: ScanProgress = ScanProgress(),
    val statusMessage: String? = null,
    // CorpseFinder
    val corpses: List<CorpseItem> = emptyList(),
    val corpseScanned: Boolean = false,
    val corpseStatus: ScanResult<List<CorpseItem>>? = null,
    // AppCleaner
    val appCaches: List<AppCacheItem> = emptyList(),
    val appCacheScanned: Boolean = false,
    val appCacheStatus: ScanResult<List<AppCacheItem>>? = null,
    // SystemCleaner
    val junkItems: List<JunkItem> = emptyList(),
    val systemScanned: Boolean = false,
    val systemStatus: ScanResult<List<JunkItem>>? = null,
    // Deduplicator
    val duplicateClusters: List<DuplicateCluster> = emptyList(),
    val dupeScanned: Boolean = false,
    val dupeStatus: ScanResult<List<DuplicateCluster>>? = null,
    // StorageAnalyzer
    val analyzerSnapshot: AnalyzerSnapshot? = null,
    val analyzerStatus: ScanResult<AnalyzerSnapshot>? = null,
    val analyzerLoading: Boolean = false,
    // AppControl
    val managedApps: List<ManagedApp> = emptyList(),
    val appsLoading: Boolean = false,
    val appSearch: String = "",
    val appSort: AppSortOrder = AppSortOrder.TOTAL_SIZE,
    val appFilter: AppFilterTag = AppFilterTag.ALL,
    // MediaSqueezer
    val mediaImages: List<MediaImageItem> = emptyList(),
    val mediaScanned: Boolean = false,
    val mediaScanning: Boolean = false,
    val mediaQuality: Int = 80,
    val mediaMinSizeMb: Int = 2,
    val mediaMaxDim: Int = 2560,
    val mediaPreserveExif: Boolean = true,
    val estimatedSizes: Map<String, Long> = emptyMap(),
    val isCompressing: Boolean = false,
    // Swiper
    val swiperFolder: SwiperFolder = SwiperFolder.ALL,
    val swiperDeck: List<SwiperMediaItem> = emptyList(),
    val swiperIndex: Int = 0,
    val swiperMarkedDelete: List<SwiperMediaItem> = emptyList(),
    val swiperKeptCount: Int = 0,
    val swiperSkippedCount: Int = 0,
    val swiperHistory: List<Pair<SwiperMediaItem, String>> = emptyList(),
    val swiperLoading: Boolean = false,
)

class ToolsViewModel(
    private val context: Context,
    private val container: AppContainer,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ToolsUiState())
    val uiState: StateFlow<ToolsUiState> = _uiState.asStateFlow()

    val activeMode: StateFlow<AccessMode> = container.privilegeManager.activeMode
    val accessibilityQueue: StateFlow<AccessibilityQueueState> =
        CacheCleanerAccessibilityService.queueState

    val customFilters: StateFlow<List<CustomFilterEntity>> =
        container.filterRepository.customFilters
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val settings: StateFlow<SweepSettings> = container.settingsDataStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SweepSettings())

    fun dismissMessage() = _uiState.update { it.copy(statusMessage = null) }

    // --- 1. CorpseFinder ---
    fun scanCorpses() {
        viewModelScope.launch {
            _uiState.update { it.copy(activeProgress = ScanProgress(true, "CorpseFinder", "Preparing...", 0f)) }
            val result = container.corpseFinderScanner.scan { path, frac, found ->
                _uiState.update { it.copy(activeProgress = ScanProgress(true, "CorpseFinder", path, frac, found)) }
            }
            _uiState.update {
                it.copy(
                    corpses = result.valueOrNull().orEmpty(),
                    corpseScanned = true,
                    corpseStatus = result,
                    activeProgress = ScanProgress(),
                )
            }
        }
    }

    fun toggleCorpse(path: String) {
        _uiState.update { s ->
            s.copy(corpses = s.corpses.map { if (it.path == path) it.copy(selected = !it.selected) else it })
        }
    }

    fun cleanCorpses() {
        viewModelScope.launch {
            val outcome = container.corpseFinderScanner.clean(_uiState.value.corpses)
            container.filterRepository.recordCleanup(
                "corpse_finder",
                activeMode.value.id,
                outcome.deletedCount,
                outcome.reclaimedBytes,
            )
            val msg = if (outcome.failedCount > 0) {
                "Removed ${outcome.deletedCount} folders (${Formatters.formatBytes(outcome.reclaimedBytes)}); ${outcome.failedCount} failed."
            } else {
                "Removed ${outcome.deletedCount} orphaned folders (${Formatters.formatBytes(outcome.reclaimedBytes)})."
            }
            _uiState.update {
                it.copy(
                    corpses = it.corpses.filterNot { c -> c.path in outcome.deletedKeys },
                    statusMessage = msg,
                )
            }
        }
    }

    // --- 2. AppCleaner ---
    fun scanAppCaches() {
        viewModelScope.launch {
            _uiState.update { it.copy(activeProgress = ScanProgress(true, "AppCleaner", "Querying packages...", 0f)) }
            val result = container.appCleanerScanner.scan(settings.value.includeSystemAppsCache) { path, frac, found ->
                _uiState.update { it.copy(activeProgress = ScanProgress(true, "AppCleaner", path, frac, found)) }
            }
            _uiState.update {
                it.copy(
                    appCaches = result.valueOrNull().orEmpty(),
                    appCacheScanned = true,
                    appCacheStatus = result,
                    activeProgress = ScanProgress(),
                )
            }
        }
    }

    fun toggleAppCache(pkg: String) {
        _uiState.update { s ->
            s.copy(appCaches = s.appCaches.map { if (it.packageName == pkg) it.copy(selected = !it.selected) else it })
        }
    }

    fun cleanAppCachesDirect() {
        viewModelScope.launch {
            val outcome = container.appCleanerScanner.cleanDirect(_uiState.value.appCaches)
            container.filterRepository.recordCleanup(
                "app_cleaner",
                activeMode.value.id,
                outcome.deletedCount,
                outcome.reclaimedBytes,
            )
            val msg = if (outcome.failedCount > 0) {
                "Cleared ${outcome.deletedCount} app caches (${Formatters.formatBytes(outcome.reclaimedBytes)}); ${outcome.failedCount} failed."
            } else {
                "Cleared ${outcome.deletedCount} app caches (${Formatters.formatBytes(outcome.reclaimedBytes)})."
            }
            _uiState.update {
                it.copy(
                    appCaches = it.appCaches.filterNot { c -> c.packageName in outcome.deletedKeys },
                    statusMessage = msg,
                )
            }
        }
    }

    fun startAccessibilityCacheClean() {
        val targets = _uiState.value.appCaches
            .filter { it.selected }
            .map { it.packageName to it.appName }
        val started = CacheCleanerAccessibilityService.startBatch(context, targets)
        if (!started) {
            _uiState.update {
                it.copy(statusMessage = "Enable Sweep Cache Cleaner in Accessibility Settings to automate clearing.")
            }
        }
    }

    fun cancelAccessibilityClean() = CacheCleanerAccessibilityService.cancelBatch()

    // --- 3. SystemCleaner ---
    fun scanSystemJunk() {
        viewModelScope.launch {
            _uiState.update { it.copy(activeProgress = ScanProgress(true, "SystemCleaner", "Scanning rules...", 0f)) }
            val result = container.systemCleanerScanner.scan { path, frac, found ->
                _uiState.update { it.copy(activeProgress = ScanProgress(true, "SystemCleaner", path, frac, found)) }
            }
            _uiState.update {
                it.copy(
                    junkItems = result.valueOrNull().orEmpty(),
                    systemScanned = true,
                    systemStatus = result,
                    activeProgress = ScanProgress(),
                )
            }
        }
    }

    fun toggleJunk(path: String) {
        _uiState.update { s ->
            s.copy(junkItems = s.junkItems.map { if (it.path == path) it.copy(selected = !it.selected) else it })
        }
    }

    fun cleanSystemJunk() {
        viewModelScope.launch {
            val outcome = container.systemCleanerScanner.clean(_uiState.value.junkItems)
            container.filterRepository.recordCleanup(
                "system_cleaner",
                activeMode.value.id,
                outcome.deletedCount,
                outcome.reclaimedBytes,
            )
            val msg = if (outcome.failedCount > 0) {
                "Removed ${outcome.deletedCount} junk items (${Formatters.formatBytes(outcome.reclaimedBytes)}); ${outcome.failedCount} failed."
            } else {
                "Removed ${outcome.deletedCount} junk items (${Formatters.formatBytes(outcome.reclaimedBytes)})."
            }
            _uiState.update {
                it.copy(
                    junkItems = it.junkItems.filterNot { j -> j.path in outcome.deletedKeys },
                    statusMessage = msg,
                )
            }
        }
    }

    fun addCustomFilter(
        name: String,
        pathPrefix: String,
        extensions: String,
        regex: String,
        minAgeDays: Int,
        minSizeKb: Long,
    ) {
        viewModelScope.launch {
            container.filterRepository.addFilter(
                CustomFilterEntity(
                    name = name.trim(),
                    pathPrefix = pathPrefix.trim(),
                    extensionFilter = extensions.trim(),
                    regexPattern = regex.trim(),
                    minAgeDays = minAgeDays.coerceAtLeast(0),
                    minSizeBytes = minSizeKb.coerceAtLeast(0L) * 1024L,
                ),
            )
            _uiState.update { it.copy(statusMessage = "Added filter \"$name\".") }
        }
    }

    fun toggleCustomFilter(filter: CustomFilterEntity, enabled: Boolean) {
        viewModelScope.launch { container.filterRepository.toggleFilter(filter, enabled) }
    }

    fun deleteCustomFilter(filter: CustomFilterEntity) {
        viewModelScope.launch { container.filterRepository.deleteFilter(filter) }
    }

    // --- 4. Deduplicator ---
    fun scanDuplicates() {
        viewModelScope.launch {
            _uiState.update { it.copy(activeProgress = ScanProgress(true, "Deduplicator", "Pass 1: Size grouping...", 0f)) }
            val result = container.deduplicatorScanner.scan { path, frac, found ->
                _uiState.update { it.copy(activeProgress = ScanProgress(true, "Deduplicator", path, frac, found)) }
            }
            _uiState.update {
                it.copy(
                    duplicateClusters = result.valueOrNull().orEmpty(),
                    dupeScanned = true,
                    dupeStatus = result,
                    activeProgress = ScanProgress(),
                )
            }
        }
    }

    fun toggleDuplicateFile(sha256: String, path: String) {
        _uiState.update { s ->
            s.copy(
                duplicateClusters = s.duplicateClusters.map { cluster ->
                    if (cluster.sha256 != sha256) cluster
                    else cluster.copy(
                        files = cluster.files.map { f ->
                            if (f.path == path && !f.isOriginal) f.copy(selected = !f.selected) else f
                        },
                    )
                },
            )
        }
    }

    fun cleanDuplicates() {
        viewModelScope.launch {
            val (count, bytes) = container.deduplicatorScanner.clean(_uiState.value.duplicateClusters)
            container.filterRepository.recordCleanup("deduplicator", activeMode.value.id, count, bytes)
            scanDuplicates()
            _uiState.update {
                it.copy(statusMessage = "Deleted $count duplicates (${Formatters.formatBytes(bytes)} freed).")
            }
        }
    }

    // --- 5. StorageAnalyzer ---
    fun getAnalyzerRoots(): List<Pair<String, String>> =
        container.storageAnalyzerScanner.getAvailableRoots()

    fun openAnalyzerPath(path: String? = null) {
        val target = path ?: container.storageAnalyzerScanner.getDefaultRootPath()
        viewModelScope.launch {
            _uiState.update { it.copy(analyzerLoading = true) }
            val result = container.storageAnalyzerScanner.inspectDirectory(target)
            _uiState.update {
                it.copy(
                    analyzerSnapshot = result.valueOrNull(),
                    analyzerStatus = result,
                    analyzerLoading = false,
                )
            }
        }
    }

    fun deleteAnalyzerEntry(path: String) {
        viewModelScope.launch {
            val ok = container.storageAnalyzerScanner.deleteEntry(path)
            if (ok) {
                _uiState.value.analyzerSnapshot?.currentPath?.let { openAnalyzerPath(it) }
                _uiState.update { it.copy(statusMessage = "Deleted entry.") }
            } else {
                _uiState.update { it.copy(statusMessage = "Unable to delete (protected or insufficient access).") }
            }
        }
    }

    fun openFileExternal(path: String) {
        try {
            val file = File(path)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val mime = context.contentResolver.getType(uri) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            _uiState.update { it.copy(statusMessage = "No app found to open this file.") }
        }
    }

    // --- 6. AppControl ---
    fun loadManagedApps() {
        viewModelScope.launch {
            _uiState.update { it.copy(appsLoading = true) }
            val apps = container.appControlScanner.loadApps()
            _uiState.update { it.copy(managedApps = apps, appsLoading = false) }
        }
    }

    fun updateAppSearch(q: String) = _uiState.update { it.copy(appSearch = q) }
    fun updateAppSort(sort: AppSortOrder) = _uiState.update { it.copy(appSort = sort) }
    fun updateAppFilter(filter: AppFilterTag) = _uiState.update { it.copy(appFilter = filter) }

    fun exportApk(app: ManagedApp) {
        viewModelScope.launch {
            val res = container.appControlScanner.exportApk(app)
            _uiState.update {
                it.copy(
                    statusMessage = res.fold(
                        onSuccess = { f -> "Exported APK to ${f.name}" },
                        onFailure = { e -> "Export failed: ${e.message}" },
                    ),
                )
            }
        }
    }

    fun openAppInfo(pkg: String) {
        try {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", pkg, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        } catch (_: Exception) {
        }
    }

    fun requestUninstall(pkg: String) {
        if (activeMode.value is AccessMode.Standard) {
            try {
                context.startActivity(
                    Intent(Intent.ACTION_DELETE).apply {
                        data = Uri.fromParts("package", pkg, null)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    },
                )
            } catch (_: Exception) {
            }
        } else {
            viewModelScope.launch {
                val (ok, msg) = container.appControlScanner.silentUninstall(pkg)
                if (ok) loadManagedApps()
                _uiState.update { it.copy(statusMessage = if (ok) "Uninstalled $pkg" else msg) }
            }
        }
    }

    fun freezeOrEnableApp(pkg: String, enable: Boolean) {
        viewModelScope.launch {
            val (ok, msg) = container.appControlScanner.freezeOrEnable(pkg, enable)
            if (ok) loadManagedApps()
            _uiState.update {
                it.copy(statusMessage = if (ok) "${if (enable) "Enabled" else "Frozen"} $pkg" else msg)
            }
        }
    }

    fun forceStopApp(pkg: String) {
        viewModelScope.launch {
            val (ok, msg) = container.appControlScanner.forceStop(pkg)
            _uiState.update { it.copy(statusMessage = if (ok) "Force stopped $pkg" else msg) }
        }
    }

    fun clearAppData(pkg: String) {
        viewModelScope.launch {
            val (ok, msg) = container.appControlScanner.clearData(pkg)
            if (ok) loadManagedApps()
            _uiState.update { it.copy(statusMessage = if (ok) "Cleared data for $pkg" else msg) }
        }
    }

    // --- 7. MediaSqueezer ---
    fun scanLargeMedia() {
        if (_uiState.value.mediaScanning) return
        viewModelScope.launch {
            _uiState.update { it.copy(mediaScanning = true) }
            val minMb = _uiState.value.mediaMinSizeMb
            val imgs = container.mediaSqueezerScanner.scan(minMb)
            _uiState.update {
                it.copy(
                    mediaImages = imgs,
                    mediaScanned = true,
                    mediaScanning = false,
                    estimatedSizes = emptyMap(),
                )
            }
        }
    }

    fun updateMediaSettings(quality: Int, minMb: Int, maxDim: Int, keepExif: Boolean) {
        _uiState.update {
            it.copy(
                mediaQuality = quality,
                mediaMinSizeMb = minMb,
                mediaMaxDim = maxDim,
                mediaPreserveExif = keepExif,
            )
        }
        viewModelScope.launch {
            container.settingsDataStore.setMediaDefaults(minMb, quality, maxDim, keepExif)
        }
    }

    fun toggleMediaSelection(path: String) {
        _uiState.update { s ->
            s.copy(mediaImages = s.mediaImages.map { if (it.path == path) it.copy(selected = !it.selected) else it })
        }
    }

    fun estimateMediaItem(item: MediaImageItem) {
        viewModelScope.launch {
            val s = _uiState.value
            val est = container.mediaSqueezerScanner.estimateCompressedSize(item, s.mediaQuality, s.mediaMaxDim)
            _uiState.update { it.copy(estimatedSizes = it.estimatedSizes + (item.path to est)) }
        }
    }

    fun compressSelectedMedia(replaceOriginal: Boolean) {
        viewModelScope.launch {
            val s = _uiState.value
            val selected = s.mediaImages.filter { it.selected }
            if (selected.isEmpty()) return@launch
            _uiState.update { it.copy(isCompressing = true) }
            var saved = 0L
            var done = 0
            for (img in selected) {
                val res = container.mediaSqueezerScanner.compress(
                    item = img,
                    quality = s.mediaQuality,
                    maxDimension = s.mediaMaxDim,
                    preserveExif = s.mediaPreserveExif,
                    replaceOriginal = replaceOriginal,
                )
                res.onSuccess { delta ->
                    saved += delta
                    done++
                }
            }
            container.filterRepository.recordCleanup("media_squeezer", activeMode.value.id, done, saved)
            val refreshed = container.mediaSqueezerScanner.scan(s.mediaMinSizeMb)
            _uiState.update {
                it.copy(
                    isCompressing = false,
                    mediaImages = refreshed,
                    statusMessage = "Compressed $done photos, saved ${Formatters.formatBytes(saved)}.",
                )
            }
        }
    }

    // --- 8. Swiper ---
    fun loadSwiperFolder(folder: SwiperFolder) {
        viewModelScope.launch {
            _uiState.update { it.copy(swiperFolder = folder, swiperLoading = true) }
            val deck = container.swiperScanner.loadDeck(folder)
            _uiState.update {
                it.copy(
                    swiperDeck = deck,
                    swiperIndex = 0,
                    swiperMarkedDelete = emptyList(),
                    swiperKeptCount = 0,
                    swiperSkippedCount = 0,
                    swiperHistory = emptyList(),
                    swiperLoading = false,
                )
            }
        }
    }

    fun swipeCurrent(action: String) { // "DELETE", "KEEP", "SKIP"
        _uiState.update { s ->
            val current = s.swiperDeck.getOrNull(s.swiperIndex) ?: return@update s
            s.copy(
                swiperIndex = (s.swiperIndex + 1).coerceAtMost(s.swiperDeck.size),
                swiperMarkedDelete = if (action == "DELETE") s.swiperMarkedDelete + current else s.swiperMarkedDelete,
                swiperKeptCount = if (action == "KEEP") s.swiperKeptCount + 1 else s.swiperKeptCount,
                swiperSkippedCount = if (action == "SKIP") s.swiperSkippedCount + 1 else s.swiperSkippedCount,
                swiperHistory = s.swiperHistory + (current to action),
            )
        }
    }

    fun undoSwipe() {
        _uiState.update { s ->
            val last = s.swiperHistory.lastOrNull() ?: return@update s
            s.copy(
                swiperIndex = (s.swiperIndex - 1).coerceAtLeast(0),
                swiperMarkedDelete = if (last.second == "DELETE") s.swiperMarkedDelete.dropLast(1) else s.swiperMarkedDelete,
                swiperKeptCount = if (last.second == "KEEP") (s.swiperKeptCount - 1).coerceAtLeast(0) else s.swiperKeptCount,
                swiperSkippedCount = if (last.second == "SKIP") (s.swiperSkippedCount - 1).coerceAtLeast(0) else s.swiperSkippedCount,
                swiperHistory = s.swiperHistory.dropLast(1),
            )
        }
    }

    fun commitSwiperDeletes() {
        viewModelScope.launch {
            val targets = _uiState.value.swiperMarkedDelete
            val (count, bytes) = container.swiperScanner.deleteMarked(targets)
            container.filterRepository.recordCleanup("swiper", activeMode.value.id, count, bytes)
            val refreshed = container.swiperScanner.loadDeck(_uiState.value.swiperFolder)
            _uiState.update {
                it.copy(
                    swiperDeck = refreshed,
                    swiperIndex = 0,
                    swiperMarkedDelete = emptyList(),
                    swiperHistory = emptyList(),
                    statusMessage = "Deleted $count media items (${Formatters.formatBytes(bytes)} freed).",
                )
            }
        }
    }

    class Factory(private val context: Context, private val container: AppContainer) :
        ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ToolsViewModel(context.applicationContext, container) as T
        }
    }
}
