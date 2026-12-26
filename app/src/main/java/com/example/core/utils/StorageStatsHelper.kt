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

    suspend fun queryOverview(context: Context, hasUsageAccess: Boolean): ScanResult<StorageOverview> =
        withContext(Dispatchers.IO) {
            val stat = try {
                StatFs(Environment.getDataDirectory().path)
            } catch (e: Exception) {
                return@withContext ScanResult.Error(
                    message = "Unable to read storage partition stats: ${e.message ?: e::class.java.simpleName}",
                    cause = e,
                )
            }

            var totalBytes = stat.totalBytes
            var freeBytes = stat.availableBytes
            var appsBytes = 0L
            var cacheBytes = 0L
            var exact = false
            var permissionDeniedBySystem = false
            val warnings = mutableListOf<String>()

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                try {
                    val ssm = context.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
                    totalBytes = ssm.getTotalBytes(StorageManager.UUID_DEFAULT).takeIf { it > 0 } ?: totalBytes
                    freeBytes = ssm.getFreeBytes(StorageManager.UUID_DEFAULT).takeIf { it > 0 } ?: freeBytes

                    if (hasUsageAccess) {
                        val pm = context.packageManager
                        val packages = pm.getInstalledPackages(0)
                        var pkgFailures = 0
                        for (pkg in packages) {
                            try {
                                val stats = ssm.queryStatsForPackage(
                                    StorageManager.UUID_DEFAULT,
                                    pkg.packageName,
                                    Process.myUserHandle(),
                                )
                                val nonCacheData = (stats.dataBytes - stats.cacheBytes).coerceAtLeast(0L)
                                appsBytes += stats.appBytes + nonCacheData
                                cacheBytes += stats.cacheBytes
                            } catch (se: SecurityException) {
                                permissionDeniedBySystem = true
                                break
                            } catch (_: Exception) {
                                pkgFailures++
                            }
                        }
                        if (!permissionDeniedBySystem) {
                            exact = true
                            if (pkgFailures > 0) {
                                warnings.add("Skipped $pkgFailures packages whose storage stats could not be read.")
                            }
                        }
                    }
                } catch (se: SecurityException) {
                    permissionDeniedBySystem = true
                } catch (e: Exception) {
                    warnings.add("StorageStatsManager error: ${e.message ?: e::class.java.simpleName}")
                }
            }

            val (mediaBytes, mediaError) = queryMediaStoreBytes(context)
            if (mediaError != null) {
                warnings.add(mediaError)
            }

            val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
            val systemBytes = (usedBytes - appsBytes - cacheBytes - mediaBytes).coerceAtLeast(0L)
            val overview = StorageOverview(
                totalBytes = totalBytes,
                freeBytes = freeBytes,
                usedBytes = usedBytes,
                appsBytes = appsBytes,
                mediaBytes = mediaBytes,
                cacheBytes = cacheBytes,
                systemBytes = systemBytes,
                hasExactStats = exact,
            )

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && (!hasUsageAccess || permissionDeniedBySystem)) {
                ScanResult.PermissionMissing(
                    permission = RequiredPermission.USAGE_ACCESS,
                    message = "Grant Usage Access to display exact app and cache sizes.",
                    partialData = overview,
                )
            } else {
                ScanResult.Success(data = overview, warnings = warnings)
            }
        }

    private fun queryMediaStoreBytes(context: Context): Pair<Long, String?> {
        var total = 0L
        var errorMsg: String? = null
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
            } catch (e: Exception) {
                errorMsg = "MediaStore query failed: ${e.message ?: e::class.java.simpleName}"
            }
        }
        return total to errorMsg
    }

    fun getAppStorageStats(
        context: Context,
        packageName: String,
    ): Triple<Long, Long, Long> {
        return getAppStorageStatsResult(context, packageName).getOrDefault(Triple(0L, 0L, 0L))
    }

    fun getAppStorageStatsResult(
        context: Context,
        packageName: String,
    ): Result<Triple<Long, Long, Long>> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return Result.success(Triple(0L, 0L, 0L))
        return try {
            val ssm = context.getSystemService(Context.STORAGE_STATS_SERVICE) as StorageStatsManager
            val stats = ssm.queryStatsForPackage(
                StorageManager.UUID_DEFAULT,
                packageName,
                Process.myUserHandle(),
            )
            Result.success(Triple(stats.appBytes, stats.dataBytes, stats.cacheBytes))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    fun isPackageInstalled(pm: PackageManager, pkg: String): Boolean = try {
        pm.getPackageInfo(pkg, 0)
        true
    } catch (_: Exception) {
        false
    }
}
