package com.example.scanner

import com.example.core.privilege.PrivilegeManager
import com.example.data.repo.FilterRepository

data class MasterScanResults(
    val corpses: List<CorpseItem> = emptyList(),
    val appCaches: List<AppCacheItem> = emptyList(),
    val junkItems: List<JunkItem> = emptyList(),
    val duplicateClusters: List<DuplicateCluster> = emptyList(),
    val scannedAtMs: Long = 0L,
) {
    val totalReclaimableBytes: Long
        get() = corpses.filter { it.selected }.sumOf { it.sizeBytes } +
            appCaches.filter { it.selected }.sumOf { it.cacheBytes } +
            junkItems.filter { it.selected }.sumOf { it.sizeBytes } +
            duplicateClusters.sumOf { it.reclaimableBytes }

    val totalItemCount: Int
        get() = corpses.count { it.selected } +
            appCaches.count { it.selected } +
            junkItems.count { it.selected } +
            duplicateClusters.sumOf { c -> c.files.count { !it.isOriginal && it.selected } }
}

class MasterScannerEngine(
    val corpseFinder: CorpseFinderScanner,
    val appCleaner: AppCleanerScanner,
    val systemCleaner: SystemCleanerScanner,
    val deduplicator: DeduplicatorScanner,
    val storageAnalyzer: StorageAnalyzerScanner,
    val appControl: AppControlScanner,
    val mediaSqueezer: MediaSqueezerScanner,
    val swiper: SwiperScanner,
    private val privilegeManager: PrivilegeManager,
    private val filterRepository: FilterRepository,
) {
    suspend fun runQuickScan(
        enabledModules: Set<String>,
        includeSystemAppsCache: Boolean,
        onProgress: (ScanProgress) -> Unit,
    ): MasterScanResults {
        val activeList = listOf(
            ModuleId.CORPSE_FINDER,
            ModuleId.APP_CLEANER,
            ModuleId.SYSTEM_CLEANER,
            ModuleId.DEDUPLICATOR,
        ).filter { it.id in enabledModules }

        if (activeList.isEmpty()) return MasterScanResults(scannedAtMs = System.currentTimeMillis())

        var corpses = emptyList<CorpseItem>()
        var caches = emptyList<AppCacheItem>()
        var junk = emptyList<JunkItem>()
        var dupes = emptyList<DuplicateCluster>()
        var cumulative = 0L

        activeList.forEachIndexed { idx, mod ->
            val base = idx.toFloat() / activeList.size
            val span = 1f / activeList.size
            when (mod) {
                ModuleId.CORPSE_FINDER -> {
                    corpses = corpseFinder.scan { path, frac, bytes ->
                        onProgress(ScanProgress(true, mod.title, path, base + frac * span, cumulative + bytes))
                    }
                    cumulative += corpses.sumOf { it.sizeBytes }
                }
                ModuleId.APP_CLEANER -> {
                    caches = appCleaner.scan(includeSystemAppsCache) { path, frac, bytes ->
                        onProgress(ScanProgress(true, mod.title, path, base + frac * span, cumulative + bytes))
                    }
                    cumulative += caches.sumOf { it.cacheBytes }
                }
                ModuleId.SYSTEM_CLEANER -> {
                    junk = systemCleaner.scan { path, frac, bytes ->
                        onProgress(ScanProgress(true, mod.title, path, base + frac * span, cumulative + bytes))
                    }
                    cumulative += junk.sumOf { it.sizeBytes }
                }
                ModuleId.DEDUPLICATOR -> {
                    dupes = deduplicator.scan { path, frac, bytes ->
                        onProgress(ScanProgress(true, mod.title, path, base + frac * span, cumulative + bytes))
                    }
                    cumulative += dupes.sumOf { it.reclaimableBytes }
                }
                else -> Unit
            }
        }

        onProgress(ScanProgress(false, "", "", 1f, cumulative))
        return MasterScanResults(
            corpses = corpses,
            appCaches = caches,
            junkItems = junk,
            duplicateClusters = dupes,
            scannedAtMs = System.currentTimeMillis(),
        )
    }

    suspend fun cleanAll(results: MasterScanResults): Pair<Int, Long> {
        val modeId = privilegeManager.activeMode.value.id
        var totalItems = 0
        var totalBytes = 0L

        val (cCount, cBytes) = corpseFinder.clean(results.corpses)
        totalItems += cCount; totalBytes += cBytes

        val (aCount, aBytes) = appCleaner.cleanDirect(results.appCaches)
        totalItems += aCount; totalBytes += aBytes

        val (sCount, sBytes) = systemCleaner.clean(results.junkItems)
        totalItems += sCount; totalBytes += sBytes

        val (dCount, dBytes) = deduplicator.clean(results.duplicateClusters)
        totalItems += dCount; totalBytes += dBytes

        filterRepository.recordCleanup("master_clean", modeId, totalItems, totalBytes)
        return totalItems to totalBytes
    }
}
