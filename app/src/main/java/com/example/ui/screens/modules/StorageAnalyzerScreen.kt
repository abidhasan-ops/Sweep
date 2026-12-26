package com.example.ui.screens.modules

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.InsertDriveFile
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.utils.Formatters
import com.example.core.utils.RequiredPermission
import com.example.core.utils.ScanResult
import com.example.scanner.AnalyzerEntry
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InfoBadge
import com.example.ui.components.ScanStatusBanner
import com.example.viewmodel.ToolsUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StorageAnalyzerScreen(
    uiState: ToolsUiState,
    roots: List<Pair<String, String>>,
    onBack: () -> Unit,
    onOpenPath: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onDeleteEntry: (String) -> Unit,
    onOpenPermission: (RequiredPermission) -> Unit,
) {
    var pendingDelete by remember { mutableStateOf<AnalyzerEntry?>(null) }

    LaunchedEffect(Unit) {
        if (uiState.analyzerSnapshot == null && uiState.analyzerStatus == null && roots.isNotEmpty()) {
            onOpenPath(roots.first().first)
        }
    }

    val snapshot = uiState.analyzerSnapshot

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("StorageAnalyzer") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    snapshot?.parentPath?.let { parent ->
                        IconButton(onClick = { onOpenPath(parent) }) {
                            Icon(Icons.Rounded.ArrowUpward, contentDescription = "Parent directory")
                        }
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
            if (roots.size > 1) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(roots) { (path, label) ->
                            FilterChip(
                                selected = snapshot?.currentPath == path,
                                onClick = { onOpenPath(path) },
                                label = { Text(label) },
                            )
                        }
                    }
                }
            }

            if (snapshot != null) {
                item {
                    Card(
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = snapshot.currentPath,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${Formatters.formatBytes(snapshot.totalBytes)} • ${snapshot.entries.size} entries",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (snapshot.categoryTotals.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    items(snapshot.categoryTotals.entries.sortedByDescending { it.value }) { (cat, bytes) ->
                                        InfoBadge(text = "${cat.label}: ${Formatters.formatBytes(bytes)}")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (uiState.analyzerLoading) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }
            } else {
                if (uiState.analyzerStatus != null) {
                    item {
                        ScanStatusBanner(
                            status = uiState.analyzerStatus,
                            onOpenPermission = onOpenPermission,
                            onRetry = {
                                val target = snapshot?.currentPath ?: roots.firstOrNull()?.first
                                if (target != null) onOpenPath(target)
                            },
                        )
                    }
                }
                if (snapshot != null && snapshot.entries.isEmpty() && uiState.analyzerStatus is ScanResult.Success) {
                    item {
                        EmptyStateCard(
                            icon = Icons.Rounded.PieChart,
                            title = "Directory is empty",
                            description = "No files or subdirectories were found in ${snapshot.currentPath}.",
                        )
                    }
                }
            }
            if (!uiState.analyzerLoading && snapshot != null && snapshot.entries.isNotEmpty()) {
                items(snapshot.entries, key = { it.path }) { entry ->
                    Card(
                        onClick = {
                            if (entry.isDirectory) onOpenPath(entry.path) else onOpenFile(entry.path)
                        },
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = if (entry.isDirectory) Icons.Rounded.Folder else Icons.AutoMirrored.Rounded.InsertDriveFile,
                                    contentDescription = null,
                                    tint = if (entry.isDirectory) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(22.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        entry.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        if (entry.isDirectory) "${entry.childCount} items" else entry.category.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    Formatters.formatBytes(entry.sizeBytes),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                if (!entry.isDirectory) {
                                    IconButton(onClick = { onOpenFile(entry.path) }) {
                                        Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = "Open file", modifier = Modifier.size(18.dp))
                                    }
                                }
                                IconButton(onClick = { pendingDelete = entry }) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Delete",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { entry.fractionOfParent },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            )
                        }
                    }
                }
            }
        }
    }

    pendingDelete?.let { entry ->
        ConfirmDeleteDialog(
            title = "Delete ${entry.name}?",
            message = "This removes ${Formatters.formatBytes(entry.sizeBytes)} from storage permanently.",
            onConfirm = {
                onDeleteEntry(entry.path)
                pendingDelete = null
            },
            onDismiss = { pendingDelete = null },
        )
    }
}
