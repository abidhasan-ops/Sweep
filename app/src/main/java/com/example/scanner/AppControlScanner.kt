package com.example.scanner

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import com.example.core.privilege.AccessMode
import com.example.core.privilege.PrivilegeManager
import com.example.core.utils.StorageStatsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * AppControl: Lists User and System apps with sizes, install/update dates, and
 * mode-aware actions (Root `pm`/`am` shell commands, Shizuku `pm` commands, or Standard intents).
 */
class AppControlScanner(
    private val context: Context,
    private val privilegeManager: PrivilegeManager,
) {
    suspend fun loadApps(): List<ManagedApp> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val runningPkgs = try {
            am?.runningAppProcesses?.flatMap { it.pkgList?.toList().orEmpty() }?.toSet().orEmpty()
        } catch (_: Exception) {
            emptySet()
        }
        val hasUsage = privilegeManager.hasUsageAccess()
        val packages = try {
            pm.getInstalledPackages(0)
        } catch (_: Exception) {
            emptyList()
        }

        packages.mapNotNull { pkgInfo ->
            val appInfo = pkgInfo.applicationInfo ?: return@mapNotNull null
            val isSystem = (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0
            val label = try {
                appInfo.loadLabel(pm).toString()
            } catch (_: Exception) {
                pkgInfo.packageName
            }
            val (appBytes, dataBytes, cacheBytes) = if (hasUsage) {
                StorageStatsHelper.getAppStorageStats(context, pkgInfo.packageName)
            } else {
                val apkLen = try {
                    File(appInfo.sourceDir).length()
                } catch (_: Exception) {
                    0L
                }
                Triple(apkLen, 0L, 0L)
            }
            val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pkgInfo.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                pkgInfo.versionCode.toLong()
            }
            ManagedApp(
                packageName = pkgInfo.packageName,
                appName = label,
                versionName = pkgInfo.versionName ?: "—",
                versionCode = versionCode,
                uid = appInfo.uid,
                apkPath = appInfo.sourceDir ?: "",
                isSystemApp = isSystem,
                isEnabled = appInfo.enabled,
                isRunning = pkgInfo.packageName in runningPkgs,
                appBytes = appBytes,
                dataBytes = dataBytes,
                cacheBytes = cacheBytes,
                firstInstallTime = pkgInfo.firstInstallTime,
                lastUpdateTime = pkgInfo.lastUpdateTime,
            )
        }.sortedByDescending { it.totalBytes }
    }

    suspend fun exportApk(app: ManagedApp): Result<File> = withContext(Dispatchers.IO) {
        try {
            val src = File(app.apkPath)
            if (!src.exists() || !src.canRead()) {
                return@withContext Result.failure(IllegalStateException("APK is not readable"))
            }
            val exportDir = File(
                context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.cacheDir,
                "SweepExports",
            ).apply { mkdirs() }
            val safeName = app.appName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            val dest = File(exportDir, "${safeName}_${app.versionName}.apk")
            src.copyTo(dest, overwrite = true)
            Result.success(dest)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun executePrivilegedCommand(command: String): Pair<Boolean, String> {
        return when (privilegeManager.activeMode.value) {
            is AccessMode.Root -> {
                val res = privilegeManager.rootShell.exec(command)
                res.isSuccess to (res.stdout.firstOrNull() ?: res.stderr.firstOrNull() ?: "Done")
            }
            is AccessMode.Shizuku -> {
                val res = privilegeManager.shizukuBridge.exec(command)
                res.isSuccess to (res.stdout.firstOrNull() ?: res.stderr.firstOrNull() ?: "Done")
            }
            is AccessMode.Standard -> false to "Requires Root or Shizuku"
        }
    }

    private val packageNameRegex = Regex("^[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z0-9_]+)+$")

    private fun quoteValidPackage(pkg: String): String? {
        val trimmed = pkg.trim()
        return if (packageNameRegex.matches(trimmed)) {
            com.example.core.privilege.RootShellSession.quote(trimmed)
        } else {
            null
        }
    }

    suspend fun freezeOrEnable(pkg: String, enable: Boolean): Pair<Boolean, String> {
        val quoted = quoteValidPackage(pkg) ?: return false to "Invalid package name: $pkg"
        val action = if (enable) "enable" else "disable-user --user 0"
        return executePrivilegedCommand("pm $action $quoted")
    }

    suspend fun forceStop(pkg: String): Pair<Boolean, String> {
        val quoted = quoteValidPackage(pkg) ?: return false to "Invalid package name: $pkg"
        return executePrivilegedCommand("am force-stop $quoted")
    }

    suspend fun clearData(pkg: String): Pair<Boolean, String> {
        val quoted = quoteValidPackage(pkg) ?: return false to "Invalid package name: $pkg"
        return executePrivilegedCommand("pm clear $quoted")
    }

    suspend fun silentUninstall(pkg: String): Pair<Boolean, String> {
        val quoted = quoteValidPackage(pkg) ?: return false to "Invalid package name: $pkg"
        return executePrivilegedCommand("pm uninstall --user 0 $quoted")
    }
}
