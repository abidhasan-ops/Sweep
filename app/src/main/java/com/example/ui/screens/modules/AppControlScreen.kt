package com.example.ui.screens.modules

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.privilege.AccessMode
import com.example.core.utils.Formatters
import com.example.scanner.AppFilterTag
import com.example.scanner.AppSortOrder
import com.example.scanner.ManagedApp
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InfoBadge
import com.example.viewmodel.ToolsUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppControlScreen(
    uiState: ToolsUiState,
    activeMode: AccessMode,
    onBack: () -> Unit,
    onLoadApps: () -> Unit,
    onSearch: (String) -> Unit,
    onSort: (AppSortOrder) -> Unit,
    onFilter: (AppFilterTag) -> Unit,
    onExportApk: (ManagedApp) -> Unit,
    onOpenInfo: (String) -> Unit,
    onUninstall: (String) -> Unit,
    onFreezeToggle: (String, Boolean) -> Unit,
    onForceStop: (String) -> Unit,
    onClearData: (String) -> Unit,
) {
    var selectedApp by remember { mutableStateOf<ManagedApp?>(null) }
    val isPrivileged = activeMode is AccessMode.Root || activeMode is AccessMode.Shizuku

    LaunchedEffect(Unit) {
        if (uiState.managedApps.isEmpty()) onLoadApps()
    }

    val filteredApps = remember(uiState.managedApps, uiState.appSearch, uiState.appFilter, uiState.appSort) {
        val base = uiState.managedApps.filter { app ->
            val matchQuery = uiState.appSearch.isBlank() ||
                app.appName.contains(uiState.appSearch, ignoreCase = true) ||
                app.packageName.contains(uiState.appSearch, ignoreCase = true)
            val matchTag = when (uiState.appFilter) {
                AppFilterTag.ALL -> true
                AppFilterTag.USER -> !app.isSystemApp
                AppFilterTag.SYSTEM -> app.isSystemApp
                AppFilterTag.DISABLED -> !app.isEnabled
                AppFilterTag.RUNNING -> app.isRunning
            }
            matchQuery && matchTag
        }
        when (uiState.appSort) {
            AppSortOrder.TOTAL_SIZE -> base.sortedByDescending { it.totalBytes }
            AppSortOrder.CACHE_SIZE -> base.sortedByDescending { it.cacheBytes }
            AppSortOrder.NAME -> base.sortedBy { it.appName.lowercase() }
            AppSortOrder.INSTALL_DATE -> base.sortedByDescending { it.firstInstallTime }
            AppSortOrder.LAST_UPDATED -> base.sortedByDescending { it.lastUpdateTime }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AppControl (${filteredApps.size})") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                OutlinedTextField(
                    value = uiState.appSearch,
                    onValueChange = onSearch,
                    placeholder = { Text("Search apps or packages…") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AppFilterTag.entries) { tag ->
                        FilterChip(
                            selected = uiState.appFilter == tag,
                            onClick = { onFilter(tag) },
                            label = { Text(tag.label) },
                        )
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(AppSortOrder.entries) { sort ->
                        FilterChip(
                            selected = uiState.appSort == sort,
                            onClick = { onSort(sort) },
                            label = { Text("Sort: ${sort.label}") },
                        )
                    }
                }
            }

            if (uiState.appsLoading) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            } else if (filteredApps.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.Apps,
                        title = "No matching apps",
                        description = "Try clearing your search or switching filter tags.",
                    )
                }
            } else {
                items(filteredApps, key = { it.packageName }) { app ->
                    Card(
                        onClick = { selectedApp = app },
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        app.appName,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (app.isSystemApp) InfoBadge(text = "SYS")
                                    if (!app.isEnabled) InfoBadge(text = "OFF", color = MaterialTheme.colorScheme.error)
                                    if (app.isRunning) InfoBadge(text = "RUN", color = MaterialTheme.colorScheme.tertiary)
                                }
                                Text(
                                    app.packageName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    Formatters.formatBytes(app.totalBytes),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    "Cache ${Formatters.formatBytes(app.cacheBytes)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    selectedApp?.let { app ->
        ModalBottomSheet(onDismissRequest = { selectedApp = null }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(app.appName, style = MaterialTheme.typography.headlineMedium)
                Text(app.packageName, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                InfoBadge(text = if (isPrivileged) "Privileged: ${activeMode.shortLabel} pm/am" else "Standard System Intents")

                Text(
                    "Version ${app.versionName} (${app.versionCode}) • UID ${app.uid}\nInstalled ${Formatters.formatDate(app.firstInstallTime)} • Updated ${Formatters.formatDate(app.lastUpdateTime)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "APK: ${Formatters.formatBytes(app.appBytes)} • Data: ${Formatters.formatBytes(app.dataBytes)} • Cache: ${Formatters.formatBytes(app.cacheBytes)}",
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    app.apkPath,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )

                Spacer(modifier = Modifier.height(6.dp))

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { onExportApk(app); selectedApp = null },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Export APK")
                    }
                    OutlinedButton(
                        onClick = { onOpenInfo(app.packageName); selectedApp = null },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("App Info")
                    }
                }

                if (isPrivileged) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { onFreezeToggle(app.packageName, !app.isEnabled); selectedApp = null },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (app.isEnabled) "Freeze" else "Enable")
                        }
                        FilledTonalButton(
                            onClick = { onForceStop(app.packageName); selectedApp = null },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.StopCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Force Stop")
                        }
                    }
                    FilledTonalButton(
                        onClick = { onClearData(app.packageName); selectedApp = null },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Clear App Data (pm clear)")
                    }
                }

                Button(
                    onClick = { onUninstall(app.packageName); selectedApp = null },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isPrivileged) "Silent Uninstall" else "Uninstall")
                }
            }
        }
    }
}
