package com.example.ui.screens.modules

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
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.privilege.AccessMode
import com.example.core.utils.Formatters
import com.example.core.utils.RequiredPermission
import com.example.core.utils.ScanResult
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InfoBadge
import com.example.ui.components.ScanProgressBanner
import com.example.ui.components.ScanStatusBanner
import com.example.viewmodel.ToolsUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CorpseFinderScreen(
    uiState: ToolsUiState,
    activeMode: AccessMode,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onToggle: (String) -> Unit,
    onClean: () -> Unit,
    onOpenPermission: (RequiredPermission) -> Unit,
) {
    var showConfirm by remember { mutableStateOf(false) }
    val selectedItems = uiState.corpses.filter { it.selected }
    val selectedBytes = selectedItems.sumOf { it.sizeBytes }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("CorpseFinder") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            if (selectedItems.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = { showConfirm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("corpse_clean_button"),
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Remove ${selectedItems.size} (${Formatters.formatBytes(selectedBytes)})")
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
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            InfoBadge(
                                text = if (activeMode is AccessMode.Root) "ROOT SCOPE" else "NON-ROOT SCOPE",
                            )
                            Text(
                                text = if (activeMode is AccessMode.Root) {
                                    "/data/data, /data/user/0, /data/app & SD"
                                } else {
                                    "/Android/data, /Android/obb, /Android/media"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Button(
                            onClick = onScan,
                            enabled = !uiState.activeProgress.isScanning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("corpse_scan_button"),
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (uiState.corpseScanned) "Scan Again" else "Scan for Leftovers")
                        }
                    }
                }
            }

            item { ScanProgressBanner(progress = uiState.activeProgress) }

            if (uiState.corpseStatus != null && !uiState.activeProgress.isScanning) {
                item {
                    ScanStatusBanner(
                        status = uiState.corpseStatus,
                        onOpenPermission = onOpenPermission,
                        onRetry = onScan,
                    )
                }
            }

            if (uiState.corpseScanned && uiState.corpses.isEmpty() && !uiState.activeProgress.isScanning && uiState.corpseStatus is ScanResult.Success) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.FolderOff,
                        title = "No orphaned data found",
                        description = "All accessible app directories match currently installed packages.",
                    )
                }
            }

            items(uiState.corpses, key = { it.path }) { item ->
                Card(
                    onClick = { onToggle(item.path) },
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
                        Checkbox(checked = item.selected, onCheckedChange = { onToggle(item.path) })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(item.suspectedPackage, style = MaterialTheme.typography.titleMedium)
                            Text(
                                item.path,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                InfoBadge(text = item.areaLabel)
                                InfoBadge(text = item.source.name, color = MaterialTheme.colorScheme.secondary)
                            }
                        }
                        Text(
                            text = Formatters.formatBytes(item.sizeBytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        }
    }

    if (showConfirm) {
        ConfirmDeleteDialog(
            title = "Delete ${selectedItems.size} corpse folders?",
            message = "This will permanently delete ${Formatters.formatBytes(selectedBytes)} of orphaned app data.",
            onConfirm = {
                showConfirm = false
                onClean()
            },
            onDismiss = { showConfirm = false },
        )
    }
}
