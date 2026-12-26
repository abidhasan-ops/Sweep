package com.example.ui.navigation

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.core.utils.RequiredPermission
import com.example.core.utils.openSettings
import com.example.scanner.ModuleId
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ExclusionsScreen
import com.example.ui.screens.SetupSettingsScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.screens.modules.AppCleanerScreen
import com.example.ui.screens.modules.AppControlScreen
import com.example.ui.screens.modules.CorpseFinderScreen
import com.example.ui.screens.modules.DeduplicatorScreen
import com.example.ui.screens.modules.MediaSqueezerScreen
import com.example.ui.screens.modules.StorageAnalyzerScreen
import com.example.ui.screens.modules.SwiperScreen
import com.example.ui.screens.modules.SystemCleanerScreen
import com.example.viewmodel.DashboardViewModel
import com.example.viewmodel.ExclusionsViewModel
import com.example.viewmodel.SetupViewModel
import com.example.viewmodel.ToolsViewModel

object NavRoutes {
    const val DASHBOARD = "dashboard"
    const val TOOLS = "tools"
    const val EXCLUSIONS = "exclusions"
    const val SETUP = "setup"

    fun moduleRoute(moduleId: ModuleId): String = "module/${moduleId.id}"
}

private data class TopDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
)

private val topDestinations = listOf(
    TopDestination(NavRoutes.DASHBOARD, R.string.nav_dashboard, Icons.Rounded.Dashboard, Icons.Outlined.Dashboard),
    TopDestination(NavRoutes.TOOLS, R.string.nav_tools, Icons.Rounded.Build, Icons.Outlined.Build),
    TopDestination(NavRoutes.EXCLUSIONS, R.string.nav_exclusions, Icons.Rounded.Shield, Icons.Outlined.Shield),
    TopDestination(NavRoutes.SETUP, R.string.nav_setup, Icons.Rounded.Settings, Icons.Outlined.Settings),
)

@Composable
fun SweepAppScaffold(
    dashboardViewModel: DashboardViewModel,
    toolsViewModel: ToolsViewModel,
    exclusionsViewModel: ExclusionsViewModel,
    setupViewModel: SetupViewModel,
) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showChrome = currentRoute in topDestinations.map { it.route }

    val dashboardState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
    val activeMode by dashboardViewModel.activeMode.collectAsStateWithLifecycle()
    val capabilities by setupViewModel.capabilities.collectAsStateWithLifecycle()
    val settings by setupViewModel.settings.collectAsStateWithLifecycle()
    val totalReclaimed by dashboardViewModel.totalReclaimedBytes.collectAsStateWithLifecycle()
    val recentHistory by dashboardViewModel.recentHistory.collectAsStateWithLifecycle()

    val toolsState by toolsViewModel.uiState.collectAsStateWithLifecycle()
    val customFilters by toolsViewModel.customFilters.collectAsStateWithLifecycle()
    val accessibilityQueue by toolsViewModel.accessibilityQueue.collectAsStateWithLifecycle()

    val exclusions by exclusionsViewModel.exclusions.collectAsStateWithLifecycle()
    val setupFeedback by setupViewModel.feedback.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toolsState.statusMessage) {
        toolsState.statusMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            toolsViewModel.dismissMessage()
        }
    }

    val context = LocalContext.current
    val navigateTop: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val onOpenPermission: (RequiredPermission) -> Unit = { perm ->
        if (perm == RequiredPermission.ROOT_OR_SHIZUKU) {
            navigateTop(NavRoutes.SETUP)
        } else {
            perm.openSettings(context)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (showChrome && !useRail) {
                    NavigationBar {
                        topDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val label = stringResource(dest.labelRes)
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTop(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = label,
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("nav_${dest.route}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (showChrome && useRail) {
                    NavigationRail {
                        topDestinations.forEach { dest ->
                            val selected = currentRoute == dest.route
                            val label = stringResource(dest.labelRes)
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTop(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = label,
                                    )
                                },
                                label = { Text(label) },
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = NavRoutes.DASHBOARD,
                    modifier = Modifier.weight(1f),
                ) {
                    composable(NavRoutes.DASHBOARD) {
                        DashboardScreen(
                            uiState = dashboardState,
                            activeMode = activeMode,
                            settings = settings,
                            totalReclaimedBytes = totalReclaimed,
                            recentHistory = recentHistory,
                            onNavigateSetup = { navigateTop(NavRoutes.SETUP) },
                            onOpenPermission = onOpenPermission,
                            onNavigateModule = { navController.navigate(NavRoutes.moduleRoute(it)) },
                            onRefresh = dashboardViewModel::refreshEnvironment,
                            onQuickScan = dashboardViewModel::runQuickScan,
                            onConfirmClean = dashboardViewModel::cleanAllResults,
                            onToggleModule = dashboardViewModel::toggleModuleEnabled,
                            onDismissMessage = dashboardViewModel::dismissMessage,
                        )
                    }

                    composable(NavRoutes.TOOLS) {
                        ToolsScreen(
                            activeMode = activeMode,
                            onOpenModule = { navController.navigate(NavRoutes.moduleRoute(it)) },
                        )
                    }

                    composable(NavRoutes.EXCLUSIONS) {
                        ExclusionsScreen(
                            exclusions = exclusions,
                            onAdd = exclusionsViewModel::addExclusion,
                            onToggle = exclusionsViewModel::toggle,
                            onDelete = exclusionsViewModel::delete,
                        )
                    }

                    composable(NavRoutes.SETUP) {
                        SetupSettingsScreen(
                            activeMode = activeMode,
                            capabilities = capabilities,
                            settings = settings,
                            feedback = setupFeedback,
                            onDismissFeedback = setupViewModel::dismissFeedback,
                            onRefresh = setupViewModel::refreshCapabilities,
                            onSelectMode = setupViewModel::selectMode,
                            onRequestRoot = setupViewModel::requestRoot,
                            onRequestShizuku = setupViewModel::requestShizukuPermission,
                            onSetThemeMode = setupViewModel::setThemeMode,
                            onSetDynamicColor = setupViewModel::setDynamicColor,
                            onSetIncludeSystemCache = setupViewModel::setIncludeSystemCache,
                            onUpdateSchedule = setupViewModel::updateSchedule,
                        )
                    }

                    composable(NavRoutes.moduleRoute(ModuleId.CORPSE_FINDER)) {
                        CorpseFinderScreen(
                            uiState = toolsState,
                            activeMode = activeMode,
                            onBack = { navController.popBackStack() },
                            onScan = toolsViewModel::scanCorpses,
                            onToggle = toolsViewModel::toggleCorpse,
                            onClean = toolsViewModel::cleanCorpses,
                            onOpenPermission = onOpenPermission,
                        )
                    }

                    composable(NavRoutes.moduleRoute(ModuleId.APP_CLEANER)) {
                        AppCleanerScreen(
                            uiState = toolsState,
                            activeMode = activeMode,
                            accessibilityQueue = accessibilityQueue,
                            onBack = { navController.popBackStack() },
                            onScan = toolsViewModel::scanAppCaches,
                            onToggle = toolsViewModel::toggleAppCache,
                            onCleanDirect = toolsViewModel::cleanAppCachesDirect,
                            onStartAccessibility = toolsViewModel::startAccessibilityCacheClean,
                            onCancelAccessibility = toolsViewModel::cancelAccessibilityClean,
                            onOpenPermission = onOpenPermission,
                        )
                    }

                    composable(NavRoutes.moduleRoute(ModuleId.SYSTEM_CLEANER)) {
                        SystemCleanerScreen(
                            uiState = toolsState,
                            customFilters = customFilters,
                            onBack = { navController.popBackStack() },
                            onScan = toolsViewModel::scanSystemJunk,
                            onToggleJunk = toolsViewModel::toggleJunk,
                            onClean = toolsViewModel::cleanSystemJunk,
                            onAddFilter = toolsViewModel::addCustomFilter,
                            onToggleFilter = toolsViewModel::toggleCustomFilter,
                            onDeleteFilter = toolsViewModel::deleteCustomFilter,
                            onOpenPermission = onOpenPermission,
                        )
                    }

                    composable(NavRoutes.moduleRoute(ModuleId.DEDUPLICATOR)) {
                        DeduplicatorScreen(
                            uiState = toolsState,
                            onBack = { navController.popBackStack() },
                            onScan = toolsViewModel::scanDuplicates,
                            onToggleFile = toolsViewModel::toggleDuplicateFile,
                            onClean = toolsViewModel::cleanDuplicates,
                            onOpenPermission = onOpenPermission,
                        )
                    }

                    composable(NavRoutes.moduleRoute(ModuleId.STORAGE_ANALYZER)) {
                        StorageAnalyzerScreen(
                            uiState = toolsState,
                            roots = toolsViewModel.getAnalyzerRoots(),
                            onBack = { navController.popBackStack() },
                            onOpenPath = toolsViewModel::openAnalyzerPath,
                            onOpenFile = toolsViewModel::openFileExternal,
                            onDeleteEntry = toolsViewModel::deleteAnalyzerEntry,
                            onOpenPermission = onOpenPermission,
                        )
                    }

                    composable(NavRoutes.moduleRoute(ModuleId.APP_CONTROL)) {
                        AppControlScreen(
                            uiState = toolsState,
                            activeMode = activeMode,
                            onBack = { navController.popBackStack() },
                            onLoadApps = toolsViewModel::loadManagedApps,
                            onSearch = toolsViewModel::updateAppSearch,
                            onSort = toolsViewModel::updateAppSort,
                            onFilter = toolsViewModel::updateAppFilter,
                            onExportApk = toolsViewModel::exportApk,
                            onOpenInfo = toolsViewModel::openAppInfo,
                            onUninstall = toolsViewModel::requestUninstall,
                            onFreezeToggle = toolsViewModel::freezeOrEnableApp,
                            onForceStop = toolsViewModel::forceStopApp,
                            onClearData = toolsViewModel::clearAppData,
                        )
                    }

                    composable(NavRoutes.moduleRoute(ModuleId.MEDIA_SQUEEZER)) {
                        MediaSqueezerScreen(
                            uiState = toolsState,
                            onBack = { navController.popBackStack() },
                            onScan = toolsViewModel::scanLargeMedia,
                            onUpdateSettings = toolsViewModel::updateMediaSettings,
                            onToggleSelect = toolsViewModel::toggleMediaSelection,
                            onEstimateItem = toolsViewModel::estimateMediaItem,
                            onCompress = toolsViewModel::compressSelectedMedia,
                        )
                    }

                    composable(NavRoutes.moduleRoute(ModuleId.SWIPER)) {
                        SwiperScreen(
                            uiState = toolsState,
                            onBack = { navController.popBackStack() },
                            onSelectFolder = toolsViewModel::loadSwiperFolder,
                            onSwipe = toolsViewModel::swipeCurrent,
                            onUndo = toolsViewModel::undoSwipe,
                            onCommitDeletes = toolsViewModel::commitSwiperDeletes,
                        )
                    }
                }
            }
        }
    }
}
