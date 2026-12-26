package com.example.viewmodel

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.core.privilege.AccessMode
import com.example.core.privilege.ModePreference
import com.example.core.privilege.PrivilegeCapabilities
import com.example.data.prefs.ScheduleInterval
import com.example.data.prefs.SweepSettings
import com.example.data.prefs.ThemeMode
import com.example.service.MaintenanceWorker
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class SetupViewModel(
    private val context: Context,
    private val container: AppContainer,
) : ViewModel() {

    val activeMode: StateFlow<AccessMode> = container.privilegeManager.activeMode
    val capabilities: StateFlow<PrivilegeCapabilities> = container.privilegeManager.capabilities

    val settings: StateFlow<SweepSettings> = container.settingsDataStore.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SweepSettings())

    private val _feedback = MutableStateFlow<String?>(null)
    val feedback: StateFlow<String?> = _feedback.asStateFlow()

    fun dismissFeedback() {
        _feedback.value = null
    }

    fun refreshCapabilities() {
        viewModelScope.launch { container.privilegeManager.refresh() }
    }

    fun selectMode(preference: ModePreference) {
        viewModelScope.launch {
            container.settingsDataStore.setModePreference(preference)
            container.privilegeManager.setModePreference(preference)
            _feedback.value = "Switched preference to ${preference.label}"
        }
    }

    fun requestRoot() {
        viewModelScope.launch {
            val granted = container.privilegeManager.requestRootAndRefresh()
            _feedback.value = if (granted) {
                "Root access granted (uid=0). Persistent su shell ready."
            } else {
                "Root access not detected or denied. Staying in Non-Root mode."
            }
        }
    }

    fun requestShizukuPermission() {
        val sent = container.privilegeManager.requestShizukuPermission()
        _feedback.value = if (sent) {
            "Requested Shizuku permission."
        } else {
            "Shizuku service is not running. Start Shizuku first."
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { container.settingsDataStore.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { container.settingsDataStore.setDynamicColor(enabled) }
    }

    fun setIncludeSystemCache(enabled: Boolean) {
        viewModelScope.launch { container.settingsDataStore.setIncludeSystemAppsCache(enabled) }
    }

    fun updateSchedule(
        interval: ScheduleInterval,
        requiresCharging: Boolean,
        requiresBatteryNotLow: Boolean,
    ) {
        viewModelScope.launch {
            container.settingsDataStore.setSchedule(interval, requiresCharging, requiresBatteryNotLow)
            MaintenanceWorker.schedule(context, interval, requiresCharging, requiresBatteryNotLow)
            _feedback.value = if (interval == ScheduleInterval.OFF) {
                "Scheduled maintenance disabled."
            } else {
                "Scheduled ${interval.label.lowercase()} maintenance."
            }
        }
    }

    class Factory(private val context: Context, private val container: AppContainer) :
        ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SetupViewModel(context.applicationContext, container) as T
        }
    }
}
