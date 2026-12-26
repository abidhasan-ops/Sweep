package com.example.ui.screens.modules

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.core.utils.Formatters
import com.example.scanner.SwiperFolder
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.EmptyStateCard
import com.example.viewmodel.ToolsUiState
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SwiperScreen(
    uiState: ToolsUiState,
    onBack: () -> Unit,
    onSelectFolder: (SwiperFolder) -> Unit,
    onSwipe: (String) -> Unit,
    onUndo: () -> Unit,
    onCommitDeletes: () -> Unit,
) {
    var showConfirm by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (uiState.swiperDeck.isEmpty() && !uiState.swiperLoading) {
            onSelectFolder(uiState.swiperFolder)
        }
    }

    val currentItem = uiState.swiperDeck.getOrNull(uiState.swiperIndex)
    val markedBytes = uiState.swiperMarkedDelete.sumOf { it.sizeBytes }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Swiper Triage") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(
                        onClick = onUndo,
                        enabled = uiState.swiperHistory.isNotEmpty(),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo swipe")
                    }
                },
            )
        },
        bottomBar = {
            if (uiState.swiperMarkedDelete.isNotEmpty()) {
                Row(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Button(
                        onClick = { showConfirm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Icon(Icons.Rounded.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Delete ${uiState.swiperMarkedDelete.size} Marked (${Formatters.formatBytes(markedBytes)})")
                    }
                }
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(SwiperFolder.entries) { folder ->
                    FilterChip(
                        selected = uiState.swiperFolder == folder,
                        onClick = { onSelectFolder(folder) },
                        label = { Text(folder.label) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "Card ${(uiState.swiperIndex + 1).coerceAtMost(uiState.swiperDeck.size)} / ${uiState.swiperDeck.size}",
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    "Delete ${uiState.swiperMarkedDelete.size} • Keep ${uiState.swiperKeptCount} • Skip ${uiState.swiperSkippedCount}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                when {
                    uiState.swiperLoading -> CircularProgressIndicator()
                    currentItem == null -> {
                        EmptyStateCard(
                            icon = Icons.Rounded.Swipe,
                            title = if (uiState.swiperDeck.isEmpty()) "No media in folder" else "All caught up!",
                            description = if (uiState.swiperMarkedDelete.isNotEmpty()) {
                                "${uiState.swiperMarkedDelete.size} items marked for deletion (${Formatters.formatBytes(markedBytes)})."
                            } else {
                                "Pick another folder above to continue triaging photos and videos."
                            },
                            actionLabel = "Reload Deck",
                            onAction = { onSelectFolder(uiState.swiperFolder) },
                        )
                    }
                    else -> {
                        var offsetX by remember(currentItem.path) { mutableFloatStateOf(0f) }
                        var offsetY by remember(currentItem.path) { mutableFloatStateOf(0f) }
                        val animX by animateFloatAsState(targetValue = offsetX, label = "cardX")
                        val animY by animateFloatAsState(targetValue = offsetY, label = "cardY")

                        Card(
                            shape = RoundedCornerShape(28.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .offset { IntOffset(animX.roundToInt(), animY.roundToInt()) }
                                .graphicsLayer {
                                    rotationZ = (animX / 30f).coerceIn(-16f, 16f)
                                }
                                .pointerInput(currentItem.path) {
                                    detectDragGestures(
                                        onDragEnd = {
                                            when {
                                                offsetX < -220f -> onSwipe("DELETE")
                                                offsetX > 220f -> onSwipe("KEEP")
                                                offsetY < -200f -> onSwipe("SKIP")
                                                else -> {
                                                    offsetX = 0f
                                                    offsetY = 0f
                                                }
                                            }
                                        },
                                        onDragCancel = { offsetX = 0f; offsetY = 0f },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            offsetX += dragAmount.x
                                            offsetY += dragAmount.y
                                        },
                                    )
                                },
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                AsyncImage(
                                    model = File(currentItem.path),
                                    contentDescription = currentItem.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)),
                                                startY = 400f,
                                            ),
                                        ),
                                )
                                if (currentItem.isVideo) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayCircle,
                                        contentDescription = "Video",
                                        tint = Color.White,
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .size(64.dp),
                                    )
                                }

                                // Direction feedback badge
                                if (abs(animX) > 40f || animY < -40f) {
                                    val (badgeText, badgeColor) = when {
                                        animX < -40f -> "DELETE" to MaterialTheme.colorScheme.error
                                        animX > 40f -> "KEEP" to Color(0xFF139A67)
                                        else -> "SKIP" to MaterialTheme.colorScheme.tertiary
                                    }
                                    Surface(
                                        color = badgeColor.copy(alpha = 0.88f),
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier
                                            .align(Alignment.TopCenter)
                                            .padding(top = 24.dp),
                                    ) {
                                        Text(
                                            text = badgeText,
                                            style = MaterialTheme.typography.titleLarge,
                                            color = Color.White,
                                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                                        )
                                    }
                                }

                                Column(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(20.dp),
                                ) {
                                    Text(
                                        currentItem.name,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = Color.White,
                                        maxLines = 1,
                                    )
                                    Text(
                                        "${currentItem.bucketName} • ${Formatters.formatBytes(currentItem.sizeBytes)} • ${Formatters.formatDate(currentItem.lastModifiedMs)}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White.copy(alpha = 0.85f),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Tap controls matching gestures (Left=Delete, Up=Skip, Right=Keep)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledIconButton(
                    onClick = { onSwipe("DELETE") },
                    enabled = currentItem != null,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.error,
                    ),
                    modifier = Modifier.size(60.dp).clip(CircleShape),
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Mark for deletion", modifier = Modifier.size(28.dp))
                }
                FilledIconButton(
                    onClick = { onSwipe("SKIP") },
                    enabled = currentItem != null,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                        contentColor = MaterialTheme.colorScheme.tertiary,
                    ),
                    modifier = Modifier.size(52.dp).clip(CircleShape),
                ) {
                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Skip", modifier = Modifier.size(24.dp))
                }
                FilledIconButton(
                    onClick = { onSwipe("KEEP") },
                    enabled = currentItem != null,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.primary,
                    ),
                    modifier = Modifier.size(60.dp).clip(CircleShape),
                ) {
                    Icon(Icons.Rounded.Check, contentDescription = "Keep", modifier = Modifier.size(28.dp))
                }
            }
        }
    }

    if (showConfirm) {
        ConfirmDeleteDialog(
            title = "Delete ${uiState.swiperMarkedDelete.size} triaged items?",
            message = "Permanently delete marked media to reclaim ${Formatters.formatBytes(markedBytes)}.",
            onConfirm = {
                showConfirm = false
                onCommitDeletes()
            },
            onDismiss = { showConfirm = false },
        )
    }
}
