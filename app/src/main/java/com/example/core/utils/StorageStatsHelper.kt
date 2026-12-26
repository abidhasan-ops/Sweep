package com.example.core.utils

import android.app.usage.StorageStatsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.os.Process
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class StorageOverview(
    val totalBytes: Long = 0L,
    val freeBytes: Long = 0L,
    val usedBytes: Long = 0L,
    val appsBytes: Long = 0L,
    val mediaBytes: Long = 0L,
    val cacheBytes: Long = 0L,
    val systemBytes: Long = 0L,
    val hasExactStats: Boolean = false,
) {
    val usedFraction: Float
        get() = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
}

object StorageStatsHelper {

    suspend fun queryOverview(context: Context, hasUsageAccess: Boolean): StorageOverview =
        withContext(Dispatchers.IO) {
            val stat = StatFs(Environment.getDataDirectory().path)
            var totalBytes = stat.totalBytes
            var freeBytes = stat.availableBytes

            var appsBytes = 0L
            var cacheBytes = 0L
            var exact = false

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    val ssm = context.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
                    totalBytes = ssm.getTotalBytes(StorageManager.UUID_DEFAULT).takeIf { it > 0 } ?: totalBytes
                    freeBytes = ssm.getFreeBytes(StorageManager.UUID_DEFAULT).takeIf { it > 0 } ?: freeBytes

                    if (hasUsageAccess) {
                        val pm = context.packageManager
                        val packages = pm.getInstalledPackages(0)
                        for (pkg in packages) {
                            try {
                                val stats = ssm.queryStatsForPackage(
                                    StorageManager.UUID_DEFAULT,
                                    pkg.packageName,
                                    Process.myUserHandle(),
                                )
                                appsBytes += stats.appBytes + stats.dataBytes
                                cacheBytes += stats.cacheBytes
                            } catch (_: Exception) {
                            }
                        }
                        exact = true
                    }
                } catch (_: Exception) {
                }
            }

            val mediaBytes = queryMediaStoreBytes(context)
            val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
            val systemBytes = (usedBytes - appsBytes - mediaBytes).coerceAtLeast(0L)

            StorageOverview(
                totalBytes = totalBytes,
                freeBytes = freeBytes,
                usedBytes = usedBytes,
                appsBytes = appsBytes,
                mediaBytes = mediaBytes,
                cacheBytes = cacheBytes,
                systemBytes = systemBytes,
                hasExactStats = exact,
            )
        }

    private fun queryMediaStoreBytes(context: Context): Long {
        var total = 0L
        val uris = listOf(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
        )
        val projection = arrayOf(MediaStore.MediaColumns.SIZE)
        for (uri in uris) {
            try {
                context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
                    val idx = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                    if (idx >= 0) {
                        while (cursor.moveToNext()) {
                            total += cursor.getLong(idx).coerceAtLeast(0L)
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }
        return total
    }

    fun getAppStorageStats(
        context: Context,
        packageName: String,
    ): Triple<Long, Long, Long> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return Triple(0L, 0L, 0L)
        return try {
            val ssm = context.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
            val stats = ssm.queryStatsForPackage(
                StorageManager.UUID_DEFAULT,
                packageName,
                Process.myUserHandle(),
            )
            Triple(stats.appBytes, stats.dataBytes, stats.cacheBytes)
        } catch (_: Exception) {
            Triple(0L, 0L, 0L)
        }
    }

    fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean = try {
        pm.getPackageInfo(pkg, 0)
        true
    } catch (_: Exception) {
        false
    }
}
