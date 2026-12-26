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
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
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
fun DeduplicatorScreen(
    uiState: ToolsUiState,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onToggleFile: (String, String) -> Unit,
    onClean: () -> Unit,
    onOpenPermission: (RequiredPermission) -> Unit,
) {
    var showConfirm by remember { mutableStateOf(false) }
    val selectedCount = uiState.duplicateClusters.sumOf { c -> c.files.count { !it.isOriginal && it.selected } }
    val reclaimable = uiState.duplicateClusters.sumOf { it.reclaimableBytes }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Deduplicator") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
            )
        },
        bottomBar = {
            if (selectedCount > 0) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Button(
                        onClick = { showConfirm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("dedupe_clean_button"),
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Delete $selectedCount Copies (${Formatters.formatBytes(reclaimable)})")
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
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Pass 1 groups exact byte sizes. Pass 2 verifies 64KB head/tail partial SHA-256 then full SHA-256.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = onScan,
                            enabled = !uiState.activeProgress.isScanning,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("dedupe_scan_button"),
                        ) {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (uiState.dupeScanned) "Scan Again" else "Find Duplicates")
                        }
                    }
                }
            }

            item { ScanProgressBanner(progress = uiState.activeProgress) }

            if (uiState.dupeStatus != null && !uiState.activeProgress.isScanning) {
                item {
                    ScanStatusBanner(
                        status = uiState.dupeStatus,
                        onOpenPermission = onOpenPermission,
                        onRetry = onScan,
                    )
                }
            }

            if (uiState.dupeScanned && uiState.duplicateClusters.isEmpty() && !uiState.activeProgress.isScanning && uiState.dupeStatus is ScanResult.Success) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.ContentCopy,
                        title = "No duplicate files found",
                        description = "Every scanned file across DCIM, Pictures, Downloads, Documents, Music, and Movies is unique.",
                    )
                }
            }

            items(uiState.duplicateClusters, key = { it.sha256 }) { cluster ->
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "SHA-256: ${cluster.sha256.take(12)}…",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "${cluster.files.size} × ${Formatters.formatBytes(cluster.fileSizeBytes)}",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                        cluster.files.forEach { file ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = file.selected,
                                    enabled = !file.isOriginal,
                                    onCheckedChange = { onToggleFile(cluster.sha256, file.path) },
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            file.name,
                                            style = MaterialTheme.typography.bodyLarge,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (file.isOriginal) {
                                            InfoBadge(text = "ORIGINAL", color = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                    Text(
                                        "${Formatters.formatDate(file.lastModifiedMs)} • ${file.path}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showConfirm) {
        ConfirmDeleteDialog(
            title = "Delete $selectedCount duplicate files?",
            message = "Oldest original copies remain protected. Reclaim ${Formatters.formatBytes(reclaimable)}.",
            onConfirm = {
                showConfirm = false
                onClean()
            },
            onDismiss = { showConfirm = false },
        )
    }
}
