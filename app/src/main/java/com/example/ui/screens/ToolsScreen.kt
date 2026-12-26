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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.PieChart
import androidx.compose.material.icons.rounded.Swipe
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.privilege.AccessMode
import com.example.scanner.ModuleId
import com.example.ui.components.InfoBadge

private data class ToolDescriptor(
    val moduleId: ModuleId,
    val icon: ImageVector,
    val capabilityNote: String,
    val rootBadge: Boolean,
)

@Composable
fun ToolsScreen(
    activeMode: AccessMode,
    onOpenModule: (ModuleId) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isRoot = activeMode is AccessMode.Root
    val isShizuku = activeMode is AccessMode.Shizuku

    val tools = listOf(
        ToolDescriptor(
            ModuleId.CORPSE_FINDER,
            Icons.Rounded.FolderOff,
            if (isRoot) "Root: /data + SD" else "External /Android",
            rootBadge = isRoot,
        ),
        ToolDescriptor(
            ModuleId.APP_CLEANER,
            Icons.Rounded.CleaningServices,
            if (isRoot) "Silent Batch" else "Accessibility Auto",
            rootBadge = isRoot,
        ),
        ToolDescriptor(
            ModuleId.SYSTEM_CLEANER,
            Icons.Rounded.DeleteSweep,
            if (isRoot) "Includes /data/log" else "Rules & Filters",
            rootBadge = isRoot,
        ),
        ToolDescriptor(
            ModuleId.DEDUPLICATOR,
            Icons.Rounded.ContentCopy,
            "2-Pass SHA-256",
            rootBadge = false,
        ),
        ToolDescriptor(
            ModuleId.STORAGE_ANALYZER,
            Icons.Rounded.PieChart,
            if (isRoot) "Full / & /data" else "User Storage",
            rootBadge = isRoot,
        ),
        ToolDescriptor(
            ModuleId.APP_CONTROL,
            Icons.Rounded.Apps,
            when {
                isRoot -> "Root pm/am"
                isShizuku -> "Shizuku pm"
                else -> "System Intents"
            },
            rootBadge = isRoot || isShizuku,
        ),
        ToolDescriptor(
            ModuleId.MEDIA_SQUEEZER,
            Icons.Rounded.Compress,
            "EXIF-Safe JPEG",
            rootBadge = false,
        ),
        ToolDescriptor(
            ModuleId.SWIPER,
            Icons.Rounded.Swipe,
            "Gesture Triage",
            rootBadge = false,
        ),
    )

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 158.dp),
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 840.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 100.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(modifier = Modifier.padding(bottom = 4.dp)) {
                    Text(
                        text = "Maintenance Tools",
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onBackground,
                    )
                    Text(
                        text = "All 8 modules adapt to ${activeMode.badgeLabel}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            items(tools, key = { it.moduleId.id }) { tool ->
                Card(
                    onClick = { onOpenModule(tool.moduleId) },
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(166.dp)
                        .testTag("tool_card_${tool.moduleId.id}"),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.Top,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                modifier = Modifier.size(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = tool.icon,
                                        contentDescription = tool.moduleId.title,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                            InfoBadge(
                                text = tool.capabilityNote,
                                color = if (tool.rootBadge) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.secondary
                                },
                            )
                        }

                        Column {
                            Text(
                                text = tool.moduleId.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = tool.moduleId.subtitle,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
