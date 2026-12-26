package com.example

import android.content.Context
import com.example.core.fs.RoutingFileOperator
import com.example.core.privilege.PrivilegeManager
import com.example.data.db.SweepDatabase
import com.example.data.prefs.SettingsDataStore
import com.example.data.repo.ExclusionRepository
import com.example.data.repo.FilterRepository
import com.example.scanner.AppCleanerScanner
import com.example.scanner.AppControlScanner
import com.example.scanner.CorpseFinderScanner
import com.example.scanner.DeduplicatorScanner
import com.example.scanner.MasterScannerEngine
import com.example.scanner.MediaSqueezerScanner
import com.example.scanner.StorageAnalyzerScanner
import com.example.scanner.SwiperScanner
import com.example.scanner.SystemCleanerScanner

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: SweepDatabase by lazy { SweepDatabase.getInstance(appContext) }
    val exclusionRepository: ExclusionRepository by lazy { ExclusionRepository(database.sweepDao()) }
    val filterRepository: FilterRepository by lazy { FilterRepository(database.sweepDao()) }
    val settingsDataStore: SettingsDataStore by lazy { SettingsDataStore(appContext) }

    val privilegeManager: PrivilegeManager by lazy { PrivilegeManager(appContext) }
    val fileOperator: RoutingFileOperator by lazy { RoutingFileOperator(privilegeManager) }

    val corpseFinderScanner: CorpseFinderScanner by lazy {
        CorpseFinderScanner(appContext, privilegeManager, fileOperator, exclusionRepository)
    }
    val appCleanerScanner: AppCleanerScanner by lazy {
        AppCleanerScanner(appContext, privilegeManager, fileOperator, exclusionRepository)
    }
    val systemCleanerScanner: SystemCleanerScanner by lazy {
        SystemCleanerScanner(privilegeManager, fileOperator, exclusionRepository, filterRepository)
    }
    val deduplicatorScanner: DeduplicatorScanner by lazy {
        DeduplicatorScanner(fileOperator, exclusionRepository)
    }
    val storageAnalyzerScanner: StorageAnalyzerScanner by lazy {
        StorageAnalyzerScanner(privilegeManager, fileOperator)
    }
    val appControlScanner: AppControlScanner by lazy {
        AppControlScanner(appContext, privilegeManager)
    }
    val mediaSqueezerScanner: MediaSqueezerScanner by lazy {
        MediaSqueezerScanner(appContext, exclusionRepository)
    }
    val swiperScanner: SwiperScanner by lazy {
        SwiperScanner(appContext, fileOperator, exclusionRepository)
    }

    val scannerEngine: MasterScannerEngine by lazy {
        MasterScannerEngine(
            corpseFinder = corpseFinderScanner,
            appCleaner = appCleanerScanner,
            systemCleaner = systemCleanerScanner,
            deduplicator = deduplicatorScanner,
            storageAnalyzer = storageAnalyzerScanner,
            appControl = appControlScanner,
            mediaSqueezer = mediaSqueezerScanner,
            swiper = swiperScanner,
            privilegeManager = privilegeManager,
            filterRepository = filterRepository,
        )
    }
}
