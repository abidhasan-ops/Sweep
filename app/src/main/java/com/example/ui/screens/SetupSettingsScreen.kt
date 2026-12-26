package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.QueryStats
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.BuildConfig
import com.example.core.privilege.AccessMode
import com.example.core.privilege.ModePreference
import com.example.core.privilege.PrivilegeCapabilities
import com.example.data.prefs.ScheduleInterval
import com.example.data.prefs.SweepSettings
import com.example.data.prefs.ThemeMode
import com.example.ui.components.InfoBadge
import com.example.ui.components.SectionHeader

@Composable
fun SetupSettingsScreen(
    activeMode: AccessMode,
    capabilities: PrivilegeCapabilities,
    settings: SweepSettings,
    feedback: String?,
    onDismissFeedback: () -> Unit,
    onRefresh: () -> Unit,
    onSelectMode: (ModePreference) -> Unit,
    onRequestRoot: () -> Unit,
    onRequestShizuku: () -> Unit,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetDynamicColor: (Boolean) -> Unit,
    onSetIncludeSystemCache: (Boolean) -> Unit,
    onUpdateSchedule: (ScheduleInterval, Boolean, Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Refresh permissions automatically when returning from Android Settings screens
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onRefresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { onRefresh() }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 700.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column {
                        Text(
                            text = "Setup & Settings",
                            style = MaterialTheme.typography.headlineLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Active: ${activeMode.badgeLabel}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    IconButton(onClick = onRefresh) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Re-check permissions")
                    }
                }
            }

            item {
                AnimatedVisibility(visible = feedback != null) {
                    Surface(
                        onClick = onDismissFeedback,
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = feedback.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                }
            }

            // Privilege Mode Switcher
            item { SectionHeader(title = "Privilege Mode") }
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(vertical = 6.dp)) {
                        ModePreference.entries.forEach { pref ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = settings.modePreference == pref,
                                    onClick = { onSelectMode(pref) },
                                    modifier = Modifier.testTag("mode_radio_${pref.key}"),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pref.label, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        pref.description,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6-item Permissions & Setup Checklist
            item { SectionHeader(title = "Setup Checklist", trailing = "Tap to configure") }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PermissionItem(
                        icon = Icons.Rounded.AdminPanelSettings,
                        title = "Root Access (su)",
                        statusText = when {
                            capabilities.rootGranted -> "Granted • uid=0 (${capabilities.suPath ?: "su"})"
                            capabilities.rootAvailable -> "su binary found • Not granted"
                            else -> "Not rooted (Non-Root active)"
                        },
                        granted = capabilities.rootGranted,
                        actionLabel = if (capabilities.rootGranted) "Verify" else "Request",
                        onAction = onRequestRoot,
                    )

                    PermissionItem(
                        icon = Icons.Rounded.Bolt,
                        title = "Shizuku Service",
                        statusText = when {
                            capabilities.shizukuPermissionGranted -> "Connected • v${capabilities.shizukuVersion}"
                            capabilities.shizukuRunning -> "Running • Permission needed"
                            capabilities.shizukuInstalled -> "Installed • Service stopped"
                            else -> "Optional for /Android/data access"
                        },
                        granted = capabilities.shizukuPermissionGranted,
                        actionLabel = when {
                            capabilities.shizukuRunning -> "Authorize"
                            capabilities.shizukuInstalled -> "Open"
                            else -> "Check"
                        },
                        onAction = {
                            if (capabilities.shizukuRunning) {
                                onRequestShizuku()
                            } else {
                                val launch = context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
                                if (launch != null) {
                                    context.startActivity(launch)
                                } else {
                                    onRefresh()
                                }
                            }
                        },
                    )

                    PermissionItem(
                        icon = Icons.Rounded.FolderOpen,
                        title = "All Files Access",
                        statusText = if (capabilities.hasAllFilesAccess) "Granted" else "Required for deep storage scans",
                        granted = capabilities.hasAllFilesAccess,
                        actionLabel = if (capabilities.hasAllFilesAccess) "Manage" else "Grant",
                        onAction = {
                            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                            } else {
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                            }
                            runCatching { context.startActivity(intent) }
                        },
                    )

                    PermissionItem(
                        icon = Icons.Rounded.QueryStats,
                        title = "Usage Access",
                        statusText = if (capabilities.hasUsageAccess) "Granted" else "Needed for exact app & cache sizes",
                        granted = capabilities.hasUsageAccess,
                        actionLabel = if (capabilities.hasUsageAccess) "Manage" else "Grant",
                        onAction = {
                            runCatching { context.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
                        },
                    )

                    PermissionItem(
                        icon = Icons.Rounded.AccessibilityNew,
                        title = "Accessibility Cache Cleaner",
                        statusText = if (capabilities.hasAccessibilityEnabled) "Enabled" else "Automates Non-Root cache clearing",
                        granted = capabilities.hasAccessibilityEnabled,
                        actionLabel = if (capabilities.hasAccessibilityEnabled) "Settings" else "Enable",
                        onAction = {
                            runCatching { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                        },
                    )

                    PermissionItem(
                        icon = Icons.Rounded.Notifications,
                        title = "Notifications",
                        statusText = if (capabilities.hasNotificationPermission) "Granted" else "For scheduled maintenance alerts",
                        granted = capabilities.hasNotificationPermission,
                        actionLabel = if (capabilities.hasNotificationPermission) "Granted" else "Allow",
                        onAction = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                onRefresh()
                            }
                        },
                    )
                }
            }

            // Automation Scheduler (WorkManager)
            item { SectionHeader(title = "Scheduled Maintenance") }
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(Icons.Rounded.Schedule, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Text("WorkManager Schedule", style = MaterialTheme.typography.titleMedium)
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(ScheduleInterval.entries) { interval ->
                                FilterChip(
                                    selected = settings.scheduleInterval == interval,
                                    onClick = {
                                        onUpdateSchedule(
                                            interval,
                                            settings.requiresCharging,
                                            settings.requiresBatteryNotLow,
                                        )
                                    },
                                    label = { Text(interval.label) },
                                )
                            }
                        }
                        ToggleRow(
                            title = "Requires charging",
                            checked = settings.requiresCharging,
                            onCheckedChange = {
                                onUpdateSchedule(settings.scheduleInterval, it, settings.requiresBatteryNotLow)
                            },
                        )
                        ToggleRow(
                            title = "Battery not low",
                            checked = settings.requiresBatteryNotLow,
                            onCheckedChange = {
                                onUpdateSchedule(settings.scheduleInterval, settings.requiresCharging, it)
                            },
                        )
                        Text(
                            text = if (activeMode is AccessMode.Root) {
                                "Root active: scheduled runs clean silently in the background."
                            } else {
                                "Non-Root mode: cleans accessible files and sends a notification for Accessibility cache clearing."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Appearance & Scanner Preferences
            item { SectionHeader(title = "Appearance & Options") }
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(ThemeMode.entries) { mode ->
                                FilterChip(
                                    selected = settings.themeMode == mode,
                                    onClick = { onSetThemeMode(mode) },
                                    label = { Text(mode.label) },
                                )
                            }
                        }
                        ToggleRow(
                            title = "Material You Dynamic Color",
                            checked = settings.dynamicColor,
                            onCheckedChange = onSetDynamicColor,
                        )
                        ToggleRow(
                            title = "Include system apps in AppCleaner",
                            checked = settings.includeSystemAppsCache,
                            onCheckedChange = onSetIncludeSystemCache,
                        )
                    }
                }
            }

            // About / Version info
            item { SectionHeader(title = "About") }
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Sweep", style = MaterialTheme.typography.titleMedium)
                            InfoBadge(text = "v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                        }
                        Text(
                            text = "Dual-mode Root, Shizuku & Standard storage maintenance utility.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) • Local-only • Zero ads",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionItem(
    icon: ImageVector,
    title: String,
    statusText: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Card(
        shape = MaterialTheme.shapes.medium,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = if (granted) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                contentDescription = if (granted) "Granted" else "Not granted",
                tint = if (granted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(title, style = MaterialTheme.typography.titleMedium)
                }
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            FilledTonalButton(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
