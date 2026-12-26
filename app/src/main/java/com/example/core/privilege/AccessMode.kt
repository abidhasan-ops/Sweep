package com.example.core.privilege

sealed class AccessMode(
    val id: String,
    val badgeLabel: String,
    val shortLabel: String,
    val unlockedScopeSummary: String,
    val isPrivileged: Boolean,
) {
    data class Root(
        val suBinaryPath: String = "/system/bin/su",
        val uid: Int = 0,
        val selinuxContext: String = "unknown",
    ) : AccessMode(
        id = "root",
        badgeLabel = "ROOT ACTIVE",
        shortLabel = "Root",
        unlockedScopeSummary = "/data/data, /data/app, /cache & User Storage Unlocked",
        isPrivileged = true,
    )

    data class Shizuku(
        val version: Int = 0,
        val shizukuUid: Int = 2000,
    ) : AccessMode(
        id = "shizuku",
        badgeLabel = "NON-ROOT • SHIZUKU",
        shortLabel = "Shizuku",
        unlockedScopeSummary = "/Android/data, /Android/obb & pm Commands Unlocked",
        isPrivileged = true,
    )

    data class Standard(
        val hasAllFilesAccess: Boolean = false,
        val hasUsageAccess: Boolean = false,
        val hasAccessibilityService: Boolean = false,
    ) : AccessMode(
        id = "standard",
        badgeLabel = "NON-ROOT • STANDARD",
        shortLabel = "Standard",
        unlockedScopeSummary = if (hasAllFilesAccess) {
            "User Storage & MediaStore Unlocked"
        } else {
            "Scoped Storage Only (Grant All Files)"
        },
        isPrivileged = false,
    )
}

enum class ModePreference(val key: String, val label: String, val description: String) {
    AUTO("auto", "Auto (Best Available)", "Uses Root if granted, else Shizuku, else Standard"),
    FORCE_ROOT("root", "Force Root", "Always attempt persistent su shell session"),
    FORCE_NON_ROOT("non_root", "Force Non-Root", "Use Shizuku when ready, or Standard APIs"),
}

data class PrivilegeCapabilities(
    val rootAvailable: Boolean = false,
    val rootGranted: Boolean = false,
    val suPath: String? = null,
    val shizukuInstalled: Boolean = false,
    val shizukuRunning: Boolean = false,
    val shizukuPermissionGranted: Boolean = false,
    val shizukuVersion: Int = 0,
    val hasAllFilesAccess: Boolean = false,
    val hasUsageAccess: Boolean = false,
    val hasAccessibilityEnabled: Boolean = false,
    val hasNotificationPermission: Boolean = false,
)
