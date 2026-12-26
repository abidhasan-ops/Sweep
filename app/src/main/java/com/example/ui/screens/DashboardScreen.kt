package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.FolderOff
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.core.privilege.AccessMode
import com.example.core.utils.Formatters
import com.example.core.utils.RequiredPermission
import com.example.core.utils.ScanResult
import com.example.data.db.ScanHistoryEntity
import com.example.data.prefs.SweepSettings
import com.example.scanner.ModuleId
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.PrivilegeStatusPill
import com.example.ui.components.ScanProgressBanner
import com.example.ui.components.ScanStatusBanner
import com.example.ui.components.SectionHeader
import com.example.ui.components.SegmentedStorageBar
import com.example.viewmodel.DashboardUiState

@Composable
fun DashboardScreen(
    uiState: DashboardUiState,
    activeMode: AccessMode,
    settings: SweepSettings,
    totalReclaimedBytes: Long,
    recentHistory: List<ScanHistoryEntity>,
    onNavigateSetup: () -> Unit,
    onOpenPermission: (RequiredPermission) -> Unit,
    onNavigateModule: (ModuleId) -> Unit,
    onRefresh: () -> Unit,
    onQuickScan: () -> Unit,
    onConfirmClean: () -> Unit,
    onToggleModule: (String, Boolean) -> Unit,
    onDismissMessage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCleanDialog by remember { mutableStateOf(false) }
    val results = uiState.scanResults
    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_storage_hero)
    } else null

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 700.dp),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Header row with title + Privilege Status Pill
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = "Sweep",
                                style = MaterialTheme.typography.headlineLarge,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = "System Maintenance",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        IconButton(
                            onClick = onRefresh,
                            modifier = Modifier.testTag("dashboard_refresh_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Refresh storage stats",
                            )
                        }
                    }

                    PrivilegeStatusPill(
                        mode = activeMode,
                        onClick = onNavigateSetup,
                    )
                }
            }

            // Hero Storage Overview Card
            item {
                Card(
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column {
                        // Visual banner strip with Coil AsyncImage + scrim overlay
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(132.dp)
                                .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)),
                        ) {
                            AsyncImage(
                                model = R.drawable.img_storage_hero,
                                contentDescription = "Storage optimization backdrop",
                                placeholder = previewPainter,
                                error = previewPainter,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            colors = listOf(
                                                Color(0xFF0A1D1A).copy(alpha = 0.25f),
                                                Color(0xFF0A1D1A).copy(alpha = 0.88f),
                                            ),
                                        ),
                                    ),
                            )
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(18.dp),
                            ) {
                                Text(
                                    text = activeMode.unlockedScopeSummary,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF9DF2E1),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    verticalAlignment = Alignment.Bottom,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = if (uiState.isLoadingStorage) "…" else Formatters.formatBytes(uiState.storage.usedBytes),
                                        style = MaterialTheme.typography.headlineLarge,
                                        color = Color.White,
                                    )
                                    Text(
                                        text = "of ${Formatters.formatBytes(uiState.storage.totalBytes)} used",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White.copy(alpha = 0.82f),
                                        modifier = Modifier.padding(bottom = 5.dp),
                                    )
                                }
                            }
                            Surface(
                                color = Color.White.copy(alpha = 0.16f),
                                shape = RoundedCornerShape(50),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(14.dp),
                            ) {
                                Text(
                                    text = "${Formatters.formatBytes(uiState.storage.freeBytes)} free",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                )
                            }
                        }

                        // Segmented breakdown bar & actions
                        Column(modifier = Modifier.padding(18.dp)) {
                            SegmentedStorageBar(overview = uiState.storage)
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Button(
                                    onClick = onQuickScan,
                                    enabled = !uiState.scanProgress.isScanning && !uiState.isCleaning,
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("dashboard_scan_button"),
                                ) {
                                    if (uiState.scanProgress.isScanning) {
                                        CircularProgressIndicator(
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Scanning…")
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.Search,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Quick Scan")
                                    }
                                }

                                val results = uiState.scanResults
                                if (results != null && results.totalItemCount > 0) {
                                    Button(
                                        onClick = { showCleanDialog = true },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = MaterialTheme.colorScheme.error,
                                            contentColor = MaterialTheme.colorScheme.onError,
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("dashboard_clean_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.DeleteSweep,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Clean ${Formatters.formatBytes(results.totalReclaimableBytes)}")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Storage permission / error banner
            if (uiState.storageStatus != null && uiState.storageStatus !is ScanResult.Success ||
                (uiState.storageStatus is ScanResult.Success && uiState.storageStatus.warnings.isNotEmpty())
            ) {
                item {
                    ScanStatusBanner(
                        status = uiState.storageStatus,
                        onOpenPermission = onOpenPermission,
                        onRetry = onRefresh,
                    )
                }
            }

            // Live Scan Progress Banner
            item {
                ScanProgressBanner(progress = uiState.scanProgress)
            }

            // Toast-like inline status feedback
            item {
                AnimatedVisibility(visible = uiState.lastMessage != null) {
                    Surface(
                        onClick = onDismissMessage,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = uiState.lastMessage.orEmpty(),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }

            // Quick Scan Results Summary
            val results = uiState.scanResults
            if (results != null) {
                if (results.missingPermissions.isNotEmpty()) {
                    item {
                        ScanStatusBanner(
                            status = ScanResult.PermissionMissing<Unit>(
                                permission = results.missingPermissions.first(),
                                message = "Some modules could not scan completely without additional access.",
                                missingPermissions = results.missingPermissions,
                            ),
                            onOpenPermission = onOpenPermission,
                        )
                    }
                }
                if (results.errors.isNotEmpty()) {
                    item {
                        ScanStatusBanner(
                            status = ScanResult.Error<Unit>(message = results.errors.joinToString("\n")),
                            onOpenPermission = onOpenPermission,
                            onRetry = onQuickScan,
                        )
                    }
                }
                item {
                    SectionHeader(
                        title = "Scan Summary",
                        trailing = "${results.totalItemCount} items • ${Formatters.formatBytes(results.totalReclaimableBytes)}",
                    )
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ResultRow(
                            icon = Icons.Rounded.FolderOff,
                            title = "CorpseFinder",
                            subtitle = "${results.corpses.size} orphaned folders",
                            bytes = results.corpses.sumOf { it.sizeBytes },
                            onClick = { onNavigateModule(ModuleId.CORPSE_FINDER) },
                        )
                        ResultRow(
                            icon = Icons.Rounded.CleaningServices,
                            title = "AppCleaner",
                            subtitle = "${results.appCaches.size} apps with cache",
                            bytes = results.appCaches.sumOf { it.cacheBytes },
                            onClick = { onNavigateModule(ModuleId.APP_CLEANER) },
                        )
                        ResultRow(
                            icon = Icons.Rounded.DeleteSweep,
                            title = "SystemCleaner",
                            subtitle = "${results.junkItems.size} junk entries",
                            bytes = results.junkItems.sumOf { it.sizeBytes },
                            onClick = { onNavigateModule(ModuleId.SYSTEM_CLEANER) },
                        )
                        ResultRow(
                            icon = Icons.Rounded.ContentCopy,
                            title = "Deduplicator",
                            subtitle = "${results.duplicateClusters.size} duplicate groups",
                            bytes = results.duplicateClusters.sumOf { it.reclaimableBytes },
                            onClick = { onNavigateModule(ModuleId.DEDUPLICATOR) },
                        )
                    }
                }
            }

            // Quick Scan Modules Config Checklist
            item {
                SectionHeader(title = "Included in Quick Scan")
            }
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column {
                        listOf(
                            ModuleId.CORPSE_FINDER to Icons.Rounded.FolderOff,
                            ModuleId.APP_CLEANER to Icons.Rounded.CleaningServices,
                            ModuleId.SYSTEM_CLEANER to Icons.Rounded.DeleteSweep,
                            ModuleId.DEDUPLICATOR to Icons.Rounded.ContentCopy,
                        ).forEachIndexed { idx, (mod, icon) ->
                            val checked = mod.id in settings.enabledQuickScanModules
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onNavigateModule(mod) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { onToggleModule(mod.id, it) },
                                )
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(mod.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        mod.subtitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            if (idx < 3) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 56.dp)
                                        .height(0.5.dp)
                                        .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                                )
                            }
                        }
                    }
                }
            }

            // Lifetime reclaimed & recent history
            item {
                Card(
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                                modifier = Modifier.size(44.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Storage,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                            Column {
                                Text(
                                    text = "Total Space Reclaimed",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = Formatters.formatBytes(totalReclaimedBytes),
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        if (!uiState.storage.hasExactStats) {
                            Text(
                                text = "Grant Usage\nfor exact stats",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.clickable(onClick = onNavigateSetup),
                            )
                        }
                    }
                }
            }

            if (recentHistory.isNotEmpty()) {
                item { SectionHeader(title = "Recent Activity") }
                items(recentHistory.take(5), key = { it.id }) { entry ->
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                                Column {
                                    Text(
                                        text = entry.moduleId.replace("_", " ").replaceFirstChar { it.uppercase() },
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = "${entry.itemsCleaned} items • ${Formatters.formatDateTime(entry.timestamp)} • ${entry.modeUsed.uppercase()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                            Text(
                                text = Formatters.formatBytes(entry.bytesReclaimed),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCleanDialog && results != null) {
        ConfirmDeleteDialog(
            title = "Clean ${results.totalItemCount} items?",
            message = "Sweep will permanently remove ${results.totalItemCount} selected items and reclaim approximately ${Formatters.formatBytes(results.totalReclaimableBytes)} using ${activeMode.shortLabel} mode.",
            confirmLabel = "Clean Now",
            onConfirm = {
                showCleanDialog = false
                onConfirmClean()
            },
            onDismiss = { showCleanDialog = false },
        )
    }
}

@Composable
private fun ResultRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    bytes: Long,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                    modifier = Modifier.size(40.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Column {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text(
                text = Formatters.formatBytes(bytes),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
