package com.example.core.privilege

import android.Manifest
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.service.CacheCleanerAccessibilityService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Unified privilege detection and switching engine supporting Root, Shizuku, and Standard modes.
 */
class PrivilegeManager(
    private val context: Context,
    val rootShell: RootShellSession = RootShellSession(),
    val shizukuBridge: ShizukuBridge = ShizukuBridge(context),
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _modePreference = MutableStateFlow(ModePreference.AUTO)
    val modePreference: StateFlow<ModePreference> = _modePreference.asStateFlow()

    private val _capabilities = MutableStateFlow(PrivilegeCapabilities())
    val capabilities: StateFlow<PrivilegeCapabilities> = _capabilities.asStateFlow()

    private val _activeMode = MutableStateFlow<AccessMode>(AccessMode.Standard())
    val activeMode: StateFlow<AccessMode> = _activeMode.asStateFlow()

    init {
        shizukuBridge.registerListeners {
            scope.launch { refresh() }
        }
    }

    fun hasAllFilesAccess(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun hasUsageAccess(): Boolean {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager
                ?: return false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                appOps.unsafeCheckOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName,
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    AppOpsManager.OPSTR_GET_USAGE_STATS,
                    Process.myUid(),
                    context.packageName,
                )
            }
            mode == AppOpsManager.MODE_ALLOWED
        } catch (_: Exception) {
            false
        }
    }

    fun hasAccessibilityEnabled(): Boolean {
        val expected = ComponentName(context, CacheCleanerAccessibilityService::class.java)
            .flattenToString()
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false
        return enabledServices.split(':').any { it.equals(expected, ignoreCase = true) } ||
            CacheCleanerAccessibilityService.isRunning
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    suspend fun setModePreference(preference: ModePreference) {
        _modePreference.value = preference
        refresh()
    }

    suspend fun requestRootAndRefresh(): Boolean {
        val (granted, suPath) = rootShell.testRootAccess()
        val current = _capabilities.value.copy(
            rootAvailable = suPath != null,
            rootGranted = granted,
            suPath = suPath,
        )
        _capabilities.value = current
        resolveActiveMode(current)
        return granted
    }

    fun requestShizukuPermission(): Boolean {
        return shizukuBridge.requestPermission()
    }

    suspend fun refresh() {
        val (rootGranted, suPath) = rootShell.testRootAccess()
        val shizukuInstalled = shizukuBridge.isInstalled()
        val shizukuRunning = shizukuBridge.isRunning()
        val shizukuGranted = shizukuRunning && shizukuBridge.isPermissionGranted()
        val shizukuVersion = shizukuBridge.getVersion()

        val caps = PrivilegeCapabilities(
            rootAvailable = suPath != null,
            rootGranted = rootGranted,
            suPath = suPath,
            shizukuInstalled = shizukuInstalled,
            shizukuRunning = shizukuRunning,
            shizukuPermissionGranted = shizukuGranted,
            shizukuVersion = shizukuVersion,
            hasAllFilesAccess = hasAllFilesAccess(),
            hasUsageAccess = hasUsageAccess(),
            hasAccessibilityEnabled = hasAccessibilityEnabled(),
            hasNotificationPermission = hasNotificationPermission(),
        )
        _capabilities.value = caps
        resolveActiveMode(caps)
    }

    private suspend fun resolveActiveMode(caps: PrivilegeCapabilities) {
        val mode = when (_modePreference.value) {
            ModePreference.FORCE_ROOT -> {
                if (caps.rootGranted) {
                    AccessMode.Root(
                        suBinaryPath = caps.suPath ?: "/system/bin/su",
                        selinuxContext = rootShell.getSelinuxContext(),
                    )
                } else {
                    // Fallback gracefully while flagging lack of root
                    AccessMode.Standard(
                        hasAllFilesAccess = caps.hasAllFilesAccess,
                        hasUsageAccess = caps.hasUsageAccess,
                        hasAccessibilityService = caps.hasAccessibilityEnabled,
                    )
                }
            }
            ModePreference.FORCE_NON_ROOT -> {
                if (caps.shizukuPermissionGranted) {
                    AccessMode.Shizuku(
                        version = caps.shizukuVersion,
                        shizukuUid = shizukuBridge.getUid(),
                    )
                } else {
                    AccessMode.Standard(
                        hasAllFilesAccess = caps.hasAllFilesAccess,
                        hasUsageAccess = caps.hasUsageAccess,
                        hasAccessibilityService = caps.hasAccessibilityEnabled,
                    )
                }
            }
            ModePreference.AUTO -> {
                when {
                    caps.rootGranted -> AccessMode.Root(
                        suBinaryPath = caps.suPath ?: "/system/bin/su",
                        selinuxContext = rootShell.getSelinuxContext(),
                    )
                    caps.shizukuPermissionGranted -> AccessMode.Shizuku(
                        version = caps.shizukuVersion,
                        shizukuUid = shizukuBridge.getUid(),
                    )
                    else -> AccessMode.Standard(
                        hasAllFilesAccess = caps.hasAllFilesAccess,
                        hasUsageAccess = caps.hasUsageAccess,
                        hasAccessibilityService = caps.hasAccessibilityEnabled,
                    )
                }
            }
        }
        _activeMode.value = mode
    }

    fun shutdown() {
        shizukuBridge.unregisterListeners()
    }
}
