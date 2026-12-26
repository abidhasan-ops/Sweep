package com.example.core.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings

/**
 * Permissions or privileges required for full scanner functionality.
 */
enum class RequiredPermission(
    val label: String,
    val shortAction: String,
    val rationale: String,
) {
    ALL_FILES_ACCESS(
        label = "All Files Access",
        shortAction = "Open Settings",
        rationale = "Required to scan and clean shared storage folders on Android 11+.",
    ),
    USAGE_ACCESS(
        label = "Usage Access",
        shortAction = "Open Settings",
        rationale = "Required to read per-app storage and cache sizes via StorageStatsManager.",
    ),
    ROOT_OR_SHIZUKU(
        label = "Root or Shizuku",
        shortAction = "Open Setup",
        rationale = "Required to access protected /data/data and /Android/data directories.",
    ),
}

/**
 * Builds the best available Android Settings intent for granting [permission].
 */
fun RequiredPermission.createSettingsIntent(context: Context): Intent {
    return when (this) {
        RequiredPermission.ALL_FILES_ACCESS -> {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            } else {
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
        }
        RequiredPermission.USAGE_ACCESS -> {
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        RequiredPermission.ROOT_OR_SHIZUKU -> {
            context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            } ?: Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
    }
}

/**
 * Launches the appropriate Settings screen for [permission], falling back safely if an OEM ROM
 * rejects the primary intent action.
 */
fun RequiredPermission.openSettings(context: Context): Boolean {
    return try {
        context.startActivity(createSettingsIntent(context))
        true
    } catch (_: Exception) {
        try {
            val fallback = when (this) {
                RequiredPermission.ALL_FILES_ACCESS -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                } else {
                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                    }
                }
                else -> Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                }
            }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
            context.startActivity(fallback)
            true
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Structured outcome returned by storage helpers and scanners so missing permissions
 * and I/O failures are surfaced explicitly instead of silently yielding empty lists.
 */
sealed class ScanResult<out T> {
    data class Success<out T>(
        val data: T,
        val warnings: List<String> = emptyList(),
    ) : ScanResult<T>()

    data class PermissionMissing<out T>(
        val permission: RequiredPermission,
        val message: String,
        val missingPermissions: Set<RequiredPermission> = setOf(permission),
        val partialData: T? = null,
    ) : ScanResult<T>()

    data class Error<out T>(
        val message: String,
        val cause: Throwable? = null,
        val partialData: T? = null,
    ) : ScanResult<T>()

    fun valueOrNull(): T? = when (this) {
        is Success -> data
        is PermissionMissing -> partialData
        is Error -> partialData
    }

    val warningList: List<String>
        get() = when (this) {
            is Success -> warnings
            is PermissionMissing -> emptyList()
            is Error -> emptyList()
        }
}
