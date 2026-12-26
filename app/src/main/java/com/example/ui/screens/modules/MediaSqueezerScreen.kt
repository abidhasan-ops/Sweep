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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.utils.Formatters
import com.example.scanner.MediaImageItem
import com.example.ui.components.EmptyStateCard
import com.example.viewmodel.ToolsUiState
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaSqueezerScreen(
    uiState: ToolsUiState,
    onBack: () -> Unit,
    onScan: () -> Unit,
    onUpdateSettings: (Int, Int, Int, Boolean) -> Unit,
    onToggleSelect: (String) -> Unit,
    onEstimateItem: (MediaImageItem) -> Unit,
    onCompress: (Boolean) -> Unit,
) {
    val selected = uiState.mediaImages.filter { it.selected }

    LaunchedEffect(Unit) {
        if (!uiState.mediaScanned && !uiState.mediaScanning) {
            onScan()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("MediaSqueezer") },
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
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = { onCompress(false) },
                        enabled = !uiState.isCompressing,
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        Text("Save Copy (${selected.size})")
                    }
                    Button(
                        onClick = { onCompress(true) },
                        enabled = !uiState.isCompressing,
                        modifier = Modifier.weight(1f).height(48.dp),
                    ) {
                        if (uiState.isCompressing) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Icon(Icons.Rounded.Compress, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Replace (${selected.size})")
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
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Quality", style = MaterialTheme.typography.titleMedium)
                            Text("${uiState.mediaQuality}%", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                        Slider(
                            value = uiState.mediaQuality.toFloat(),
                            onValueChange = {
                                onUpdateSettings(it.toInt(), uiState.mediaMinSizeMb, uiState.mediaMaxDim, uiState.mediaPreserveExif)
                            },
                            valueRange = 50f..95f,
                        )
                        Text("Minimum size threshold", style = MaterialTheme.typography.bodyMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(1, 2, 4, 8)) { mb ->
                                FilterChip(
                                    selected = uiState.mediaMinSizeMb == mb,
                                    onClick = {
                                        onUpdateSettings(uiState.mediaQuality, mb, uiState.mediaMaxDim, uiState.mediaPreserveExif)
                                    },
                                    label = { Text("> $mb MB") },
                                )
                            }
                        }
                        Text("Max resolution", style = MaterialTheme.typography.bodyMedium)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(1600 to "1600px", 2048 to "2K", 2560 to "2.5K", 4096 to "Original")) { (dim, lbl) ->
                                FilterChip(
                                    selected = uiState.mediaMaxDim == dim,
                                    onClick = {
                                        onUpdateSettings(uiState.mediaQuality, uiState.mediaMinSizeMb, dim, uiState.mediaPreserveExif)
                                    },
                                    label = { Text(lbl) },
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Preserve EXIF metadata", style = MaterialTheme.typography.bodyLarge)
                            Switch(
                                checked = uiState.mediaPreserveExif,
                                onCheckedChange = {
                                    onUpdateSettings(uiState.mediaQuality, uiState.mediaMinSizeMb, uiState.mediaMaxDim, it)
                                },
                            )
                        }
                        Button(
                            onClick = onScan,
                            enabled = !uiState.mediaScanning,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            if (uiState.mediaScanning) {
                                CircularProgressIndicator(
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Scanning…")
                            } else {
                                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (uiState.mediaScanned) "Rescan Large Photos" else "Scan Large Photos")
                            }
                        }
                    }
                }
            }

            if (uiState.mediaScanned && uiState.mediaImages.isEmpty()) {
                item {
                    EmptyStateCard(
                        icon = Icons.Rounded.Compress,
                        title = "No large photos found",
                        description = "No JPEG, PNG, or WebP images exceed ${uiState.mediaMinSizeMb} MB.",
                    )
                }
            }

            items(uiState.mediaImages, key = { it.path }) { img ->
                val est = uiState.estimatedSizes[img.path]
                Card(
                    onClick = {
                        onToggleSelect(img.path)
                        if (est == null) onEstimateItem(img)
                    },
                    shape = MaterialTheme.shapes.medium,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Checkbox(checked = img.selected, onCheckedChange = { onToggleSelect(img.path) })
                        AsyncImage(
                            model = File(img.path),
                            contentDescription = img.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(56.dp)
                                .clip(RoundedCornerShape(10.dp)),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                img.name,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${img.width}×${img.height} • ${Formatters.formatBytes(img.sizeBytes)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (est != null) {
                                val saved = (img.sizeBytes - est).coerceAtLeast(0L)
                                Text(
                                    "Est. ${Formatters.formatBytes(est)} (save ${Formatters.formatBytes(saved)})",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
