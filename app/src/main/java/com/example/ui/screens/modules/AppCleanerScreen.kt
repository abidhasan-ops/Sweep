package com.example.ui.screens.modules

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccessibilityNew
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.privilege.AccessMode
import com.example.core.utils.Formatters
import com.example.core.utils.RequiredPermission
import com.example.core.utils.ScanResult
import com.example.service.AccessibilityQueueState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InfoBadge
import com.example.ui.components.ScanProgressBanner
import com.example.ui.components.ScanStatusBanner
import com.example.viewmodel.ToolsUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppCleanerScreen(
    uiState: ToolsUiState,
    activeMode: AccessMode,
    accessibilityQueue: AccessibilityQueueState,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onToggle: (String) -> Unit,
    onCleanDirect: () -> Unit,
    onStartAccessibility: () -> Unit,
    onCancelAccessibility: () -> Unit,
    onOpenPermission: (RequiredPermission) -> Unit,
) {
    val isRoot = activeMode is AccessMode.Root
    val selected = uiState.appCaches.filter { it.selected }
    val selectedBytes = selected.sumOf { it.cacheBytes }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("AppCleaner") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            if (selected.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onCleanDirect,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("app_cleaner_clean_button"),
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            if (isRoot) "Clean ${Formatters.formatBytes(selectedBytes)}"
                            else "Clean External",
                        )
                    }
                    if (!isRoot) {
                        FilledTonalButton(
                            onClick = onStartAccessibility,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("app_cleaner_accessibility_button"),
                        ) {
                            Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Auto Clear")
                        }
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    shape = MaterialTheme.shapes.large,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = if (isRoot) {
                                "Root Mode: Silently purges /data/data/<pkg>/cache, code_cache & external caches."
                            } else {
                                "Non-Root Mode: Deletes accessible external caches and automates App Info via Accessibility."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = onScan,
                            enabled = !uiState.activeProgress.isScanning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("app_cleaner_scan_button"),
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (uiState.appCacheScanned) "Rescan Caches" else "Scan App Caches")
                        }
                    }
                }
            }

            item { ScanProgressBanner(progress = uiState.activeProgress) }

            if (uiState.appCacheStatus != null && !uiState.activeProgress.isScanning) {
                item {
                    ScanStatusBanner(
                        status = uiState.appCacheStatus,
                        onOpenPermission = onOpenPermission,
                        onRetry = onScan,
                    )
                }
            }

            item {
                AnimatedVisibility(visible = accessibilityQueue.isActive) {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        ),
                        shape = MaterialTheme.shapes.medium,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "Auto-clearing (${accessibilityQueue.processedCount}/${accessibilityQueue.totalCount})",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                TextButton(onClick = onCancelAccessibility) { Text("Stop") }
                            }
                            Text(accessibilityQueue.statusMessage, style = MaterialTheme.typography.bodyMedium)
                            LinearProgressIndicator(
                                progress = {
                                    if (accessibilityQueue.totalCount > 0) {
                                        accessibilityQueue.processedCount.toFloat() / accessibilityQueue.totalCount
                                    } else 0f
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            if (uiState.appCacheScanned && uiState.appCaches.isEmpty() && !uiState.activeProgress.isScanning && uiState.appCacheStatus is ScanResult.Success) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.CleaningServices,
                        title = "All caches clean",
                        description = "No significant expendable app caches were found.",
                    )
                }
            }

            items(uiState.appCaches, key = { it.packageName }) { item ->
                Card(
                    onClick = { onToggle(item.packageName) },
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = item.selected, onCheckedChange = { onToggle(item.packageName) })
                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    item.appName,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (item.isSystemApp) InfoBadge(text = "SYS")
                            }
                            Text(
                                item.packageName,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (item.rootCachePaths.isNotEmpty() || item.externalCachePaths.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(3.dp))
                                InfoBadge(
                                    text = "${item.rootCachePaths.size} internal • ${item.externalCachePaths.size} external",
                                    color = MaterialTheme.colorScheme.secondary,
                                )
                            }
                        }
                        Text(
                            text = Formatters.formatBytes(item.cacheBytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        }
    }
}
