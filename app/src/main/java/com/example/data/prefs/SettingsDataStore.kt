package com.example.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.privilege.ModePreference
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "sweep_settings")

enum class ThemeMode(val key: String, val label: String) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark"),
}

enum class ScheduleInterval(val key: String, val label: String, val hours: Long) {
    OFF("off", "Disabled", 0L),
    DAILY("daily", "Daily", 24L),
    EVERY_3_DAYS("3days", "Every 3 Days", 72L),
    WEEKLY("weekly", "Weekly", 168L),
}

data class SweepSettings(
    val modePreference: ModePreference = ModePreference.AUTO,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    val scheduleInterval: ScheduleInterval = ScheduleInterval.OFF,
    val requiresCharging: Boolean = true,
    val requiresBatteryNotLow: Boolean = true,
    val mediaMinSizeMb: Int = 2,
    val mediaQuality: Int = 80,
    val mediaMaxDimension: Int = 2560,
    val mediaPreserveExif: Boolean = true,
    val includeSystemAppsCache: Boolean = false,
    val enabledQuickScanModules: Set<String> = setOf(
        "corpse_finder",
        "app_cleaner",
        "system_cleaner",
        "deduplicator",
    ),
)

class SettingsDataStore(private val context: Context) {
    private object Keys {
        val MODE_PREF = stringPreferencesKey("mode_preference")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val SCHEDULE_INTERVAL = stringPreferencesKey("schedule_interval")
        val REQ_CHARGING = booleanPreferencesKey("requires_charging")
        val REQ_BATTERY_NOT_LOW = booleanPreferencesKey("requires_battery_not_low")
        val MEDIA_MIN_SIZE_MB = intPreferencesKey("media_min_size_mb")
        val MEDIA_QUALITY = intPreferencesKey("media_quality")
        val MEDIA_MAX_DIM = intPreferencesKey("media_max_dim")
        val MEDIA_KEEP_EXIF = booleanPreferencesKey("media_keep_exif")
        val INCLUDE_SYSTEM_CACHE = booleanPreferencesKey("include_system_cache")
        val ENABLED_MODULES = stringSetPreferencesKey("enabled_quick_scan_modules")
    }

    val settingsFlow: Flow<SweepSettings> = context.dataStore.data.map { prefs ->
        val modeKey = prefs[Keys.MODE_PREF] ?: ModePreference.AUTO.key
        val themeKey = prefs[Keys.THEME_MODE] ?: ThemeMode.SYSTEM.key
        val schedKey = prefs[Keys.SCHEDULE_INTERVAL] ?: ScheduleInterval.OFF.key
        SweepSettings(
            modePreference = ModePreference.entries.firstOrNull { it.key == modeKey } ?: ModePreference.AUTO,
            themeMode = ThemeMode.entries.firstOrNull { it.key == themeKey } ?: ThemeMode.SYSTEM,
            dynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: true,
            scheduleInterval = ScheduleInterval.entries.firstOrNull { it.key == schedKey } ?: ScheduleInterval.OFF,
            requiresCharging = prefs[Keys.REQ_CHARGING] ?: true,
            requiresBatteryNotLow = prefs[Keys.REQ_BATTERY_NOT_LOW] ?: true,
            mediaMinSizeMb = prefs[Keys.MEDIA_MIN_SIZE_MB] ?: 2,
            mediaQuality = prefs[Keys.MEDIA_QUALITY] ?: 80,
            mediaMaxDimension = prefs[Keys.MEDIA_MAX_DIM] ?: 2560,
            mediaPreserveExif = prefs[Keys.MEDIA_KEEP_EXIF] ?: true,
            includeSystemAppsCache = prefs[Keys.INCLUDE_SYSTEM_CACHE] ?: false,
            enabledQuickScanModules = prefs[Keys.ENABLED_MODULES] ?: setOf(
                "corpse_finder",
                "app_cleaner",
                "system_cleaner",
                "deduplicator",
            ),
        )
    }

    suspend fun setModePreference(mode: ModePreference) {
        context.dataStore.edit { it[Keys.MODE_PREF] = mode.key }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.dataStore.edit { it[Keys.THEME_MODE] = mode.key }
    }

    suspend fun setDynamicColor(enabled: Boolean) {
        context.dataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setSchedule(
        interval: ScheduleInterval,
        requiresCharging: Boolean,
        requiresBatteryNotLow: Boolean,
    ) {
        context.dataStore.edit {
            it[Keys.SCHEDULE_INTERVAL] = interval.key
            it[Keys.REQ_CHARGING] = requiresCharging
            it[Keys.REQ_BATTERY_NOT_LOW] = requiresBatteryNotLow
        }
    }

    suspend fun setMediaDefaults(
        minSizeMb: Int,
        quality: Int,
        maxDimension: Int,
        preserveExif: Boolean,
    ) {
        context.dataStore.edit {
            it[Keys.MEDIA_MIN_SIZE_MB] = minSizeMb
            it[Keys.MEDIA_QUALITY] = quality
            it[Keys.MEDIA_MAX_DIM] = maxDimension
            it[Keys.MEDIA_KEEP_EXIF] = preserveExif
        }
    }

    suspend fun setIncludeSystemAppsCache(include: Boolean) {
        context.dataStore.edit { it[Keys.INCLUDE_SYSTEM_CACHE] = include }
    }

    suspend fun toggleQuickScanModule(moduleId: String, enabled: Boolean) {
        context.dataStore.edit { prefs ->
            val current = (prefs[Keys.ENABLED_MODULES] ?: setOf(
                "corpse_finder", "app_cleaner", "system_cleaner", "deduplicator",
            )).toMutableSet()
            if (enabled) current.add(moduleId) else current.remove(moduleId)
            prefs[Keys.ENABLED_MODULES] = current
        }
    }
}
