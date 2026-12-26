package com.example.ui.screens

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.data.db.ExclusionEntity
import com.example.data.db.ExclusionType
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.InfoBadge

@Composable
fun ExclusionsScreen(
    exclusions: List<ExclusionEntity>,
    onAdd: (ExclusionType, String, String) -> Unit,
    onToggle: (ExclusionEntity, Boolean) -> Unit,
    onDelete: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var filterType by remember { mutableStateOf<ExclusionType?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    val filtered = remember(exclusions, filterType) {
        if (filterType == null) exclusions
        else exclusions.filter { it.exclusionType == filterType }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 700.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Column {
                    Text(
                        text = "Exclusions",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "Protected paths, apps, and regex patterns skipped by every scanner",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        FilterChip(
                            selected = filterType == null,
                            onClick = { filterType = null },
                            label = { Text("All (${exclusions.size})") },
                        )
                    }
                    items(ExclusionType.entries) { type ->
                        val count = exclusions.count { it.exclusionType == type }
                        FilterChip(
                            selected = filterType == type,
                            onClick = { filterType = if (filterType == type) null else type },
                            label = { Text("${type.label} ($count)") },
                        )
                    }
                }
            }

            if (filtered.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.Shield,
                        title = "No exclusions yet",
                        description = "Add paths, app package names, or regex patterns to keep them safe from all cleaners.",
                        actionLabel = "Add Exclusion",
                        onAction = { showAddDialog = true },
                    )
                }
            } else {
                items(filtered, key = { it.id }) { entity ->
                    val icon = when (entity.exclusionType) {
                        ExclusionType.PATH -> Icons.Rounded.Folder
                        ExclusionType.PACKAGE -> Icons.Rounded.Apps
                        ExclusionType.REGEX -> Icons.Rounded.Code
                    }
                    Card(
                        shape = MaterialTheme.shapes.medium,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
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
                                imageVector = icon,
                                contentDescription = entity.exclusionType.label,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = entity.label.ifBlank { entity.exclusionType.label },
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    InfoBadge(text = entity.exclusionType.name)
                                }
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = entity.pattern,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Switch(
                                checked = entity.enabled,
                                onCheckedChange = { onToggle(entity, it) },
                            )
                            IconButton(
                                onClick = { onDelete(entity.id) },
                                modifier = Modifier.testTag("delete_exclusion_${entity.id}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DeleteOutline,
                                    contentDescription = "Delete exclusion",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }
                }
            }
        }

        ExtendedFloatingActionButton(
            onClick = { showAddDialog = true },
            icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
            text = { Text("Add Rule") },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 20.dp)
                .testTag("add_exclusion_fab"),
        )
    }

    if (showAddDialog) {
        AddExclusionDialog(
            onDismiss = { showAddDialog = false },
            onSave = { type, pattern, label ->
                onAdd(type, pattern, label)
                showAddDialog = false
            },
        )
    }
}

@Composable
private fun AddExclusionDialog(
    onDismiss: () -> Unit,
    onSave: (ExclusionType, String, String) -> Unit,
) {
    var selectedType by remember { mutableStateOf(ExclusionType.PATH) }
    var pattern by remember { mutableStateOf("") }
    var label by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Exclusion Rule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(ExclusionType.entries) { type ->
                        FilterChip(
                            selected = selectedType == type,
                            onClick = { selectedType = type; errorText = null },
                            label = { Text(type.label) },
                        )
                    }
                }
                OutlinedTextField(
                    value = pattern,
                    onValueChange = { pattern = it; errorText = null },
                    label = {
                        Text(
                            when (selectedType) {
                                ExclusionType.PATH -> "Directory or file path"
                                ExclusionType.PACKAGE -> "Package name (e.g. com.example.app)"
                                ExclusionType.REGEX -> "Regex pattern (e.g. .*\\.bak$)"
                            },
                        )
                    },
                    isError = errorText != null,
                    supportingText = errorText?.let { { Text(it) } },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Optional label") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = pattern.trim()
                    if (trimmed.isEmpty()) {
                        errorText = "Pattern cannot be empty"
                        return@Button
                    }
                    if (selectedType == ExclusionType.REGEX) {
                        try {
                            Regex(trimmed)
                        } catch (e: Exception) {
                            errorText = "Invalid regex: ${e.message}"
                            return@Button
                        }
                    }
                    onSave(selectedType, trimmed, label.trim())
                },
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
    )
}
