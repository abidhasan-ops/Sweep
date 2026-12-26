package com.example.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.MainActivity
import com.example.R
import com.example.SweepApplication
import com.example.core.privilege.AccessMode
import com.example.core.utils.Formatters
import com.example.data.prefs.ScheduleInterval
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class MaintenanceWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? SweepApplication ?: return Result.success()
        val container = app.container
        container.privilegeManager.refresh()
        val settings = container.settingsDataStore.settingsFlow.first()

        val scanResults = container.scannerEngine.runQuickScan(
            enabledModules = settings.enabledQuickScanModules,
            includeSystemAppsCache = settings.includeSystemAppsCache,
            onProgress = {},
        )

        val isRoot = container.privilegeManager.activeMode.value is AccessMode.Root
        if (isRoot && scanResults.totalItemCount > 0) {
            val (count, reclaimed) = container.scannerEngine.cleanAll(scanResults)
            showNotification(
                context = applicationContext,
                title = "Sweep Cleaned ${Formatters.formatBytes(reclaimed)}",
                body = "Automatically removed $count items in Root Mode.",
            )
        } else if (scanResults.totalReclaimableBytes > 0L) {
            // In Non-Root mode, clean accessible files silently & notify for Accessibility cache clearing
            val cOutcome = container.scannerEngine.corpseFinder.clean(scanResults.corpses)
            val sOutcome = container.scannerEngine.systemCleaner.clean(scanResults.junkItems)
            val cacheBytes = scanResults.appCaches.sumOf { it.cacheBytes }
            val cleanedCount = cOutcome.deletedCount + sOutcome.deletedCount
            val cleanedBytes = cOutcome.reclaimedBytes + sOutcome.reclaimedBytes
            if (cleanedCount > 0) {
                container.filterRepository.recordCleanup(
                    moduleId = "scheduled_non_root",
                    modeUsed = container.privilegeManager.activeMode.value.id,
                    itemsCleaned = cleanedCount,
                    bytesReclaimed = cleanedBytes,
                )
            }
            val msg = if (cacheBytes > 0L) {
                "Cleaned ${Formatters.formatBytes(cleanedBytes)}. Tap to clear ${Formatters.formatBytes(cacheBytes)} app caches via Accessibility."
            } else {
                "Cleaned ${Formatters.formatBytes(cleanedBytes)} in background maintenance."
            }
            showNotification(
                context = applicationContext,
                title = applicationContext.getString(R.string.notification_clean_title),
                body = msg,
            )
        } else if (scanResults.missingPermissions.isNotEmpty() || scanResults.errors.isNotEmpty()) {
            val body = if (scanResults.missingPermissions.isNotEmpty()) {
                "Grant ${scanResults.missingPermissions.joinToString(", ") { it.label }} in Sweep so scheduled scans can run."
            } else {
                scanResults.errors.first()
            }
            showNotification(
                context = applicationContext,
                title = "Sweep scan needs attention",
                body = body,
            )
        }

        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "sweep_scheduled_maintenance"
        const val CHANNEL_ID = "sweep_maintenance_channel"
        private const val NOTIFICATION_ID = 2099

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    context.getString(R.string.notification_channel_name),
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = context.getString(R.string.notification_channel_desc)
                }
                nm.createNotificationChannel(channel)
            }
        }

        fun schedule(
            context: Context,
            interval: ScheduleInterval,
            requiresCharging: Boolean,
            requiresBatteryNotLow: Boolean,
        ) {
            val wm = WorkManager.getInstance(context)
            if (interval == ScheduleInterval.OFF) {
                wm.cancelUniqueWork(UNIQUE_WORK_NAME)
                return
            }
            ensureChannel(context)
            val constraints = Constraints.Builder()
                .setRequiresCharging(requiresCharging)
                .setRequiresBatteryNotLow(requiresBatteryNotLow)
                .build()
            val request = PeriodicWorkRequestBuilder<MaintenanceWorker>(
                interval.hours,
                TimeUnit.HOURS,
            )
                .setConstraints(constraints)
                .build()
            wm.enqueueUniquePeriodicWork(
                UNIQUE_WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request,
            )
        }

        fun showNotification(context: Context, title: String, body: String) {
            ensureChannel(context)
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pi = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(pi)
                .setAutoCancel(true)
                .build()
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            try {
                nm.notify(NOTIFICATION_ID, notification)
            } catch (_: SecurityException) {
            }
        }
    }
}
