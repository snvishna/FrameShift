package io.github.snvishna.frameshift.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "frameshift_settings")

enum class IntervalUnit(val secondsMultiplier: Long) {
    SECONDS(1L),
    MINUTES(60L),
    HOURS(3600L),
    DAYS(86400L)
}

enum class WallpaperTarget {
    HOME,
    LOCK,
    BOTH,
    INDEPENDENT_BOTH
}

enum class WallpaperScaleMode {
    SMART_FIT,
    FILL_CROP,
    FIT_BLUR,
    FIT_SOLID
}

enum class SystemThemeMode {
    ADAPT_SYSTEM,
    SYSTEM_ACCENT_HARMONY,
    ORIGINAL
}

data class RotationSettings(
    val isRotationEnabled: Boolean = false,
    val activeAlbumId: Long? = null,
    val intervalValue: Int = 5,
    val intervalUnit: IntervalUnit = IntervalUnit.MINUTES,
    val wallpaperTarget: WallpaperTarget = WallpaperTarget.BOTH,
    val scaleMode: WallpaperScaleMode = WallpaperScaleMode.SMART_FIT,
    val systemThemeMode: SystemThemeMode = SystemThemeMode.ADAPT_SYSTEM,
    val shuffleEnabled: Boolean = true,
    val dimAmount: Float = 0f,
    val pauseWhenScreenOff: Boolean = true,
    val respectBatterySaver: Boolean = true,
    val autoSyncLocalFolders: Boolean = true,
    val onThisDayEnabled: Boolean = true,
    /** The user closed the "Keep your wallpaper changing" card on Home. */
    val keepRunningTipDismissed: Boolean = false,
    val currentHomePhotoId: Long? = null,
    val currentLockPhotoId: Long? = null,
    val lastRotatedAtMillis: Long = 0L,
    val nextRotationAtMillis: Long = 0L,
    val lastFolderSyncAtMillis: Long = 0L,
    val totalSwitchesCount: Int = 0,
    val shuffleQueueIds: List<Long> = emptyList(),
    val sequentialIndex: Int = 0
) {
    val intervalMillis: Long
        get() = (intervalValue.coerceAtLeast(1).toLong() * intervalUnit.secondsMultiplier * 1000L)
            .coerceAtLeast(5_000L)

    val intervalSeconds: Long
        get() = intervalMillis / 1000L

    val usesForegroundTimer: Boolean
        get() = intervalMillis < 15L * 60L * 1000L

    fun formattedInterval(): String {
        val unitLabel = when (intervalUnit) {
            IntervalUnit.SECONDS -> "sec"
            IntervalUnit.MINUTES -> "min"
            IntervalUnit.HOURS -> if (intervalValue == 1) "hr" else "hrs"
            IntervalUnit.DAYS -> if (intervalValue == 1) "day" else "days"
        }
        return "$intervalValue $unitLabel"
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val IS_ENABLED = booleanPreferencesKey("is_rotation_enabled")
        val ACTIVE_ALBUM_ID = longPreferencesKey("active_album_id")
        val INTERVAL_VALUE = intPreferencesKey("interval_value")
        val INTERVAL_UNIT = stringPreferencesKey("interval_unit")
        val WALLPAPER_TARGET = stringPreferencesKey("wallpaper_target")
        val SCALE_MODE = stringPreferencesKey("scale_mode")
        val SYSTEM_THEME_MODE = stringPreferencesKey("system_theme_mode")
        val SHUFFLE_ENABLED = booleanPreferencesKey("shuffle_enabled")
        val DIM_AMOUNT = floatPreferencesKey("dim_amount")
        val PAUSE_WHEN_SCREEN_OFF = booleanPreferencesKey("pause_when_screen_off")
        val RESPECT_BATTERY_SAVER = booleanPreferencesKey("respect_battery_saver")
        val AUTO_SYNC_LOCAL_FOLDERS = booleanPreferencesKey("auto_sync_local_folders")
        val ON_THIS_DAY_ENABLED = booleanPreferencesKey("on_this_day_enabled")
        val KEEP_RUNNING_TIP_DISMISSED = booleanPreferencesKey("keep_running_tip_dismissed")
        val CURRENT_HOME_PHOTO_ID = longPreferencesKey("current_home_photo_id")
        val CURRENT_LOCK_PHOTO_ID = longPreferencesKey("current_lock_photo_id")
        val LAST_ROTATED_AT = longPreferencesKey("last_rotated_at")
        val NEXT_ROTATION_AT = longPreferencesKey("next_rotation_at")
        val LAST_FOLDER_SYNC_AT = longPreferencesKey("last_folder_sync_at")
        val TOTAL_SWITCHES = intPreferencesKey("total_switches")
        val SHUFFLE_QUEUE = stringPreferencesKey("shuffle_queue")
        val SEQUENTIAL_INDEX = intPreferencesKey("sequential_index")
    }

    val settingsFlow: Flow<RotationSettings> = context.dataStore.data.map { prefs ->
        val rawUnit = prefs[Keys.INTERVAL_UNIT] ?: IntervalUnit.MINUTES.name
        val unit = runCatching { IntervalUnit.valueOf(rawUnit) }.getOrDefault(IntervalUnit.MINUTES)

        val rawTarget = prefs[Keys.WALLPAPER_TARGET] ?: WallpaperTarget.BOTH.name
        val target = runCatching { WallpaperTarget.valueOf(rawTarget) }.getOrDefault(WallpaperTarget.BOTH)

        val rawScale = prefs[Keys.SCALE_MODE] ?: WallpaperScaleMode.SMART_FIT.name
        val scaleMode = runCatching { WallpaperScaleMode.valueOf(rawScale) }.getOrDefault(WallpaperScaleMode.SMART_FIT)

        val rawThemeMode = prefs[Keys.SYSTEM_THEME_MODE] ?: SystemThemeMode.ADAPT_SYSTEM.name
        val themeMode = runCatching { SystemThemeMode.valueOf(rawThemeMode) }.getOrDefault(SystemThemeMode.ADAPT_SYSTEM)

        val queueRaw = prefs[Keys.SHUFFLE_QUEUE].orEmpty()
        val queueIds = if (queueRaw.isBlank()) {
            emptyList()
        } else {
            queueRaw.split(",").mapNotNull { it.toLongOrNull() }
        }

        val activeId = prefs[Keys.ACTIVE_ALBUM_ID]?.takeIf { it > 0L }
        val homeId = prefs[Keys.CURRENT_HOME_PHOTO_ID]?.takeIf { it > 0L }
        val lockId = prefs[Keys.CURRENT_LOCK_PHOTO_ID]?.takeIf { it > 0L }

        RotationSettings(
            isRotationEnabled = prefs[Keys.IS_ENABLED] ?: false,
            activeAlbumId = activeId,
            intervalValue = (prefs[Keys.INTERVAL_VALUE] ?: 5).coerceAtLeast(1),
            intervalUnit = unit,
            wallpaperTarget = target,
            scaleMode = scaleMode,
            systemThemeMode = themeMode,
            shuffleEnabled = prefs[Keys.SHUFFLE_ENABLED] ?: true,
            dimAmount = (prefs[Keys.DIM_AMOUNT] ?: 0f).coerceIn(0f, 0.45f),
            pauseWhenScreenOff = prefs[Keys.PAUSE_WHEN_SCREEN_OFF] ?: true,
            respectBatterySaver = prefs[Keys.RESPECT_BATTERY_SAVER] ?: true,
            autoSyncLocalFolders = prefs[Keys.AUTO_SYNC_LOCAL_FOLDERS] ?: true,
            onThisDayEnabled = prefs[Keys.ON_THIS_DAY_ENABLED] ?: true,
            keepRunningTipDismissed = prefs[Keys.KEEP_RUNNING_TIP_DISMISSED] ?: false,
            currentHomePhotoId = homeId,
            currentLockPhotoId = lockId,
            lastRotatedAtMillis = prefs[Keys.LAST_ROTATED_AT] ?: 0L,
            nextRotationAtMillis = prefs[Keys.NEXT_ROTATION_AT] ?: 0L,
            lastFolderSyncAtMillis = prefs[Keys.LAST_FOLDER_SYNC_AT] ?: 0L,
            totalSwitchesCount = prefs[Keys.TOTAL_SWITCHES] ?: 0,
            shuffleQueueIds = queueIds,
            sequentialIndex = prefs[Keys.SEQUENTIAL_INDEX] ?: 0
        )
    }

    suspend fun getCurrentSettings(): RotationSettings = settingsFlow.first()

    suspend fun setRotationEnabled(enabled: Boolean, nextRotationAt: Long = 0L) {
        context.dataStore.edit { prefs ->
            prefs[Keys.IS_ENABLED] = enabled
            prefs[Keys.NEXT_ROTATION_AT] = if (enabled) nextRotationAt else 0L
        }
    }

    suspend fun setActiveAlbum(albumId: Long?) {
        context.dataStore.edit { prefs ->
            if (albumId == null) {
                prefs.remove(Keys.ACTIVE_ALBUM_ID)
                prefs[Keys.IS_ENABLED] = false
                prefs[Keys.NEXT_ROTATION_AT] = 0L
            } else {
                prefs[Keys.ACTIVE_ALBUM_ID] = albumId
            }
            prefs[Keys.SHUFFLE_QUEUE] = ""
            prefs[Keys.SEQUENTIAL_INDEX] = 0
        }
    }

    suspend fun setInterval(value: Int, unit: IntervalUnit) {
        val sanitizedValue = when (unit) {
            IntervalUnit.SECONDS -> value.coerceIn(5, 3600)
            IntervalUnit.MINUTES -> value.coerceIn(1, 1440)
            IntervalUnit.HOURS -> value.coerceIn(1, 168)
            IntervalUnit.DAYS -> value.coerceIn(1, 7)
        }
        context.dataStore.edit { prefs ->
            prefs[Keys.INTERVAL_VALUE] = sanitizedValue
            prefs[Keys.INTERVAL_UNIT] = unit.name
        }
    }

    suspend fun setWallpaperTarget(target: WallpaperTarget) {
        context.dataStore.edit { prefs ->
            prefs[Keys.WALLPAPER_TARGET] = target.name
        }
    }

    suspend fun setScaleMode(mode: WallpaperScaleMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SCALE_MODE] = mode.name
        }
    }

    suspend fun setSystemThemeMode(mode: SystemThemeMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SYSTEM_THEME_MODE] = mode.name
        }
    }

    suspend fun setShuffleEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SHUFFLE_ENABLED] = enabled
            prefs[Keys.SHUFFLE_QUEUE] = ""
        }
    }

    suspend fun setDimAmount(amount: Float) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DIM_AMOUNT] = amount.coerceIn(0f, 0.45f)
        }
    }

    suspend fun setPauseWhenScreenOff(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PAUSE_WHEN_SCREEN_OFF] = enabled
        }
    }

    suspend fun setRespectBatterySaver(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.RESPECT_BATTERY_SAVER] = enabled
        }
    }

    suspend fun setAutoSyncLocalFolders(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.AUTO_SYNC_LOCAL_FOLDERS] = enabled
        }
    }

    suspend fun setOnThisDayEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ON_THIS_DAY_ENABLED] = enabled
        }
    }

    suspend fun setKeepRunningTipDismissed(dismissed: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.KEEP_RUNNING_TIP_DISMISSED] = dismissed
        }
    }

    suspend fun recordFolderSyncTimestamp(timestamp: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LAST_FOLDER_SYNC_AT] = timestamp
        }
    }

    suspend fun recordRotationResult(
        homePhotoId: Long?,
        lockPhotoId: Long?,
        rotatedAtMillis: Long,
        nextRotationAtMillis: Long,
        remainingShuffleQueue: List<Long>,
        nextSequentialIndex: Int
    ) {
        context.dataStore.edit { prefs ->
            if (homePhotoId != null) prefs[Keys.CURRENT_HOME_PHOTO_ID] = homePhotoId
            if (lockPhotoId != null) prefs[Keys.CURRENT_LOCK_PHOTO_ID] = lockPhotoId
            prefs[Keys.LAST_ROTATED_AT] = rotatedAtMillis
            prefs[Keys.NEXT_ROTATION_AT] = nextRotationAtMillis
            prefs[Keys.TOTAL_SWITCHES] = (prefs[Keys.TOTAL_SWITCHES] ?: 0) + 1
            prefs[Keys.SHUFFLE_QUEUE] = remainingShuffleQueue.joinToString(",")
            prefs[Keys.SEQUENTIAL_INDEX] = nextSequentialIndex
        }
    }

    suspend fun updateNextRotationTimestamp(nextAtMillis: Long) {
        context.dataStore.edit { prefs ->
            prefs[Keys.NEXT_ROTATION_AT] = nextAtMillis
        }
    }
}
