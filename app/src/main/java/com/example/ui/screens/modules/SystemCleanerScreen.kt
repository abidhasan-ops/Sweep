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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.db.CustomFilterEntity
import com.example.scanner.JunkCategory
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InfoBadge
import com.example.ui.components.ScanProgressBanner
import com.example.ui.components.ScanStatusBanner
import com.example.ui.components.SectionHeader
import com.example.viewmodel.ToolsUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SystemCleanerScreen(
    uiState: ToolsUiState,
    customFilters: List<CustomFilterEntity>,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onToggleJunk: (String) -> Unit,
    onClean: () -> Unit,
    onAddFilter: (String, String, String, String, Int, Long) -> Unit,
    onToggleFilter: (CustomFilterEntity, Boolean) -> Unit,
    onDeleteFilter: (CustomFilterEntity) -> Unit,
    onOpenPermission: (RequiredPermission) -> Unit,
) {
    var selectedCategory by remember { mutableStateOf<JunkCategory?>(null) }
    var showAddFilter by remember { mutableStateOf(false) }

    val filtered = remember(uiState.junkItems, selectedCategory) {
        if (selectedCategory == null) uiState.junkItems
        else uiState.junkItems.filter { it.category == selectedCategory }
    }
    val selectedItems = uiState.junkItems.filter { it.selected }
    val selectedBytes = selectedItems.sumOf { it.sizeBytes }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("SystemCleaner") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = { showAddFilter = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Add custom filter")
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
                ) {
                    Button(
                        onClick = onClean,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("system_clean_button"),
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Delete ${selectedItems.size} (${Formatters.formatBytes(selectedBytes)})")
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onScan,
                        enabled = !uiState.activeProgress.isScanning,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("system_scan_button"),
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Run Junk Filter")
                    }
                    OutlinedButton(
                        onClick = { showAddFilter = true },
                        modifier = Modifier.height(48.dp),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Rule")
                    }
                }
            }

            item { ScanProgressBanner(progress = uiState.activeProgress) }

            if (uiState.systemStatus != null && !uiState.activeProgress.isScanning) {
                item {
                    ScanStatusBanner(
                        status = uiState.systemStatus,
                        onOpenPermission = onOpenPermission,
                        onRetry = onScan,
                    )
                }
            }

            if (customFilters.isNotEmpty()) {
                item { SectionHeader(title = "Custom Filter Rules (${customFilters.size})") }
                items(customFilters, key = { "f_${it.id}" }) { filter ->
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(filter.name, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "${filter.pathPrefix.ifBlank { "All paths" }} • ${filter.extensionFilter.ifBlank { "any ext" }} • ≥${filter.minAgeDays}d",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(checked = filter.enabled, onCheckedChange = { onToggleFilter(filter, it) })
                            IconButton(onClick = { onDeleteFilter(filter) }) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete rule")
                            }
                        }
                    }
                }
            }

            if (uiState.junkItems.isNotEmpty()) {
                item {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        item {
                            FilterChip(
                                selected = selectedCategory == null,
                                onClick = { selectedCategory = null },
                                label = { Text("All (${uiState.junkItems.size})") },
                            )
                        }
                        items(JunkCategory.entries) { cat ->
                            val cnt = uiState.junkItems.count { it.category == cat }
                            if (cnt > 0) {
                                FilterChip(
                                    selected = selectedCategory == cat,
                                    onClick = { selectedCategory = if (selectedCategory == cat) null else cat },
                                    label = { Text("${cat.label} ($cnt)") },
                                )
                            }
                        }
                    }
                }
            }

            if (uiState.systemScanned && uiState.junkItems.isEmpty() && !uiState.activeProgress.isScanning && uiState.systemStatus is ScanResult.Success) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.DeleteSweep,
                        title = "No junk matched",
                        description = "Empty directories, temp files, logs, thumbnails, and orphaned APKs are clean.",
                    )
                }
            }

            items(filtered, key = { it.path }) { item ->
                Card(
                    onClick = { onToggleJunk(item.path) },
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = item.selected, onCheckedChange = { onToggleJunk(item.path) })
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                item.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                item.path,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            InfoBadge(text = item.category.label)
                        }
                        Text(
                            text = if (item.isDirectory) "DIR" else Formatters.formatBytes(item.sizeBytes),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
            }
        }
    }

    if (showAddFilter) {
        AddCustomFilterDialog(
            onDismiss = { showAddFilter = false },
            onSave = { name, path, ext, regex, age, sizeKb ->
                onAddFilter(name, path, ext, regex, age, sizeKb)
                showAddFilter = false
            },
        )
    }
}

@Composable
private fun AddCustomFilterDialog(
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, Int, Long) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var path by remember { mutableStateOf("/storage/emulated/0/Download") }
    var exts by remember { mutableStateOf("tmp,log") }
    var regex by remember { mutableStateOf("") }
    var minAge by remember { mutableStateOf("7") }
    var minSizeKb by remember { mutableStateOf("0") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Custom Filter") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Rule name") }, singleLine = true)
                OutlinedTextField(value = path, onValueChange = { path = it }, label = { Text("Path prefix") }, singleLine = true)
                OutlinedTextField(value = exts, onValueChange = { exts = it }, label = { Text("Extensions (comma sep)") }, singleLine = true)
                OutlinedTextField(value = regex, onValueChange = { regex = it }, label = { Text("Regex (optional)") }, singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = minAge,
                        onValueChange = { minAge = it.filter(Char::isDigit) },
                        label = { Text("Min days") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = minSizeKb,
                        onValueChange = { minSizeKb = it.filter(Char::isDigit) },
                        label = { Text("Min KB") },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (name.isNotBlank()) {
                        onSave(
                            name,
                            path,
                            exts,
                            regex,
                            minAge.toIntOrNull() ?: 0,
                            minSizeKb.toLongOrNull() ?: 0L,
                        )
                    }
                },
            ) { Text("Add") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}
