package com.example.scanner

import com.example.core.privilege.PrivilegeManager
import com.example.core.utils.RequiredPermission
import com.example.core.utils.ScanResult
import com.example.data.repo.FilterRepository

data class MasterScanResults(
    val corpses: List<CorpseItem> = emptyList(),
    val appCaches: List<AppCacheItem> = emptyList(),
    val junkItems: List<JunkItem> = emptyList(),
    val duplicateClusters: List<DuplicateCluster> = emptyList(),
    val scannedAtMs: Long = 0L,
    val moduleStatuses: Map<ModuleId, ScanResult<*>> = emptyMap(),
    val missingPermissions: Set<RequiredPermission> = emptySet(),
    val warnings: List<String> = emptyList(),
    val errors: List<String> = emptyList(),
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

    val hasIssues: Boolean
        get() = missingPermissions.isNotEmpty() || errors.isNotEmpty() || warnings.isNotEmpty()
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
        val statuses = mutableMapOf<ModuleId, ScanResult<*>>()
        val missingPerms = linkedSetOf<RequiredPermission>()
        val warnings = mutableListOf<String>()
        val errors = mutableListOf<String>()
        var cumulative = 0L

        fun recordStatus(mod: ModuleId, result: ScanResult<*>) {
            statuses[mod] = result
            when (result) {
                is ScanResult.Success -> warnings.addAll(result.warnings.map { "${mod.title}: $it" })
                is ScanResult.PermissionMissing -> {
                    missingPerms.addAll(result.missingPermissions)
                    warnings.add("${mod.title}: ${result.message}")
                }
                is ScanResult.Error -> errors.add("${mod.title}: ${result.message}")
            }
        }

        activeList.forEachIndexed { idx, mod ->
            val base = idx.toFloat() / activeList.size
            val span = 1f / activeList.size
            when (mod) {
                ModuleId.CORPSE_FINDER -> {
                    val res = corpseFinder.scan { path, frac, bytes ->
                        onProgress(ScanProgress(true, mod.title, path, base + frac * span, cumulative + bytes))
                    }
                    recordStatus(mod, res)
                    corpses = res.valueOrNull().orEmpty()
                    cumulative += corpses.sumOf { it.sizeBytes }
                }
                ModuleId.APP_CLEANER -> {
                    val res = appCleaner.scan(includeSystemAppsCache) { path, frac, bytes ->
                        onProgress(ScanProgress(true, mod.title, path, base + frac * span, cumulative + bytes))
                    }
                    recordStatus(mod, res)
                    caches = res.valueOrNull().orEmpty()
                    cumulative += caches.sumOf { it.cacheBytes }
                }
                ModuleId.SYSTEM_CLEANER -> {
                    val res = systemCleaner.scan { path, frac, bytes ->
                        onProgress(ScanProgress(true, mod.title, path, base + frac * span, cumulative + bytes))
                    }
                    recordStatus(mod, res)
                    junk = res.valueOrNull().orEmpty()
                    cumulative += junk.sumOf { it.sizeBytes }
                }
                ModuleId.DEDUPLICATOR -> {
                    val res = deduplicator.scan { path, frac, bytes ->
                        onProgress(ScanProgress(true, mod.title, path, base + frac * span, cumulative + bytes))
                    }
                    recordStatus(mod, res)
                    dupes = res.valueOrNull().orEmpty()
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
            moduleStatuses = statuses,
            missingPermissions = missingPerms,
            warnings = warnings,
            errors = errors,
        )
    }

    suspend fun cleanAll(results: MasterScanResults): Pair<Int, Long> {
        val modeId = privilegeManager.activeMode.value.id
        var totalItems = 0
        var totalBytes = 0L

        val cOutcome = corpseFinder.clean(results.corpses)
        totalItems += cOutcome.deletedCount; totalBytes += cOutcome.reclaimedBytes

        val aOutcome = appCleaner.cleanDirect(results.appCaches)
        totalItems += aOutcome.deletedCount; totalBytes += aOutcome.reclaimedBytes

        val sOutcome = systemCleaner.clean(results.junkItems)
        totalItems += sOutcome.deletedCount; totalBytes += sOutcome.reclaimedBytes

        val (dCount, dBytes) = deduplicator.clean(results.duplicateClusters)
        totalItems += dCount; totalBytes += dBytes

        filterRepository.recordCleanup("master_clean", modeId, totalItems, totalBytes)
        return totalItems to totalBytes
    }
}
