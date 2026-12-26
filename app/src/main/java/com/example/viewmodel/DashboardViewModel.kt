package com.example.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.privilege.AccessMode
import com.example.core.privilege.PrivilegeCapabilities
import com.example.core.utils.ScanResult
import com.example.core.utils.StorageOverview
import com.example.core.utils.StorageStatsHelper
import com.example.data.db.ScanHistoryEntity
import com.example.data.prefs.SweepSettings
import com.example.scanner.MasterScanResults
import com.example.scanner.ScanProgress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DashboardUiState(
    val storage: StorageOverview = StorageOverview(),
    val storageStatus: ScanResult<StorageOverview>? = null,
    val isLoadingStorage: Boolean = true,
    val scanProgress: ScanProgress = ScanProgress(),
    val scanResults: MasterScanResults? = null,
    val isCleaning: Boolean = false,
    val lastMessage: String? = null,
)

class DashboardViewModel(
    private val context: Context,
    private val container: AppContainer,
) : ViewModel() {

    private val _uiState = MutableStateFlow(DashboardUiState())
    val uiState: StateFlow<DashboardUiState> = _uiState.asStateFlow()

    val activeMode: StateFlow<AccessMode> = container.privilegeManager.activeMode
    val capabilities: StateFlow<PrivilegeCapabilities> = container.privilegeManager.capabilities

    val settings: StateFlow<SweepSettings> = container.settingsDataStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SweepSettings())

    val totalReclaimedBytes: StateFlow<Long> = container.filterRepository.totalReclaimedBytes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val recentHistory: StateFlow<List<ScanHistoryEntity>> = container.filterRepository.scanHistory
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            settings.collect { prefs ->
                if (prefs.modePreference != container.privilegeManager.modePreference.value) {
                    container.privilegeManager.setModePreference(prefs.modePreference)
                }
            }
        }
        refreshEnvironment()
    }

    fun refreshEnvironment() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingStorage = true) }
            container.privilegeManager.refresh()
            val status = StorageStatsHelper.queryOverview(
                context = context,
                hasUsageAccess = container.privilegeManager.hasUsageAccess(),
            )
            _uiState.update {
                it.copy(
                    storage = status.valueOrNull() ?: it.storage,
                    storageStatus = status,
                    isLoadingStorage = false,
                )
            }
        }
    }

    fun runQuickScan() {
        if (_uiState.value.scanProgress.isScanning || _uiState.value.isCleaning) return
        viewModelScope.launch {
            val prefs = settings.value
            val results = container.scannerEngine.runQuickScan(
                enabledModules = prefs.enabledQuickScanModules,
                includeSystemAppsCache = prefs.includeSystemAppsCache,
            ) { progress ->
                _uiState.update { it.copy(scanProgress = progress) }
            }
            val message = when {
                results.errors.isNotEmpty() -> results.errors.first()
                results.missingPermissions.isNotEmpty() && results.totalItemCount == 0 ->
                    "Scan incomplete — grant ${results.missingPermissions.joinToString(", ") { it.label }} to scan."
                results.totalItemCount == 0 && !results.hasIssues -> "Everything looks spotless."
                else -> null
            }
            _uiState.update {
                it.copy(
                    scanResults = results,
                    scanProgress = ScanProgress(isScanning = false),
                    lastMessage = message,
                )
            }
        }
    }

    fun cleanAllResults() {
        val current = _uiState.value.scanResults ?: return
        if (_uiState.value.isCleaning) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCleaning = true) }
            val (count, bytes) = container.scannerEngine.cleanAll(current)
            val status = StorageStatsHelper.queryOverview(
                context = context,
                hasUsageAccess = container.privilegeManager.hasUsageAccess(),
            )
            _uiState.update {
                it.copy(
                    isCleaning = false,
                    scanResults = null,
                    storage = status.valueOrNull() ?: it.storage,
                    storageStatus = status,
                    lastMessage = "Cleaned $count items (${com.example.core.utils.Formatters.formatBytes(bytes)} freed).",
                )
            }
        }
    }

    fun dismissMessage() {
        _uiState.update { it.copy(lastMessage = null) }
    }

    fun toggleModuleEnabled(moduleId: String, enabled: Boolean) {
        viewModelScope.launch {
            container.settingsDataStore.toggleQuickScanModule(moduleId, enabled)
        }
    }

    class Factory(private val context: Context, private val container: AppContainer) :
        ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DashboardViewModel(context.applicationContext, container) as T
        }
    }
}
