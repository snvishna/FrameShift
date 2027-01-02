package io.github.snvishna.frameshift.data.preferences

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.annotation.VisibleForTesting
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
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

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "frameshift_settings",
    produceMigrations = { listOf(PerScreenSettingsMigration) }
)

enum class IntervalUnit(val secondsMultiplier: Long) {
    SECONDS(1L),
    MINUTES(60L),
    HOURS(3600L),
    DAYS(86400L)
}

/** The two wallpapers Android keeps: the home screen and the lock screen. */
enum class Screen { HOME, LOCK }

/** What the lock screen shows. */
enum class LockMode {
    /** The lock screen shows the same photo as the home screen and changes with it. */
    SAME_AS_HOME,

    /** The lock screen has its own album, timing, fit and dimming. */
    OWN,

    /** FrameShift leaves the lock screen alone. */
    OFF
}

/**
 * Pre-2.2 way of choosing screens. Still used by the legacy UI and by [PerScreenSettingsMigration];
 * [RotationSettings.wallpaperTarget] derives it from [RotationSettings.homeEnabled] and
 * [RotationSettings.lockMode].
 */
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

/** One screen's rotation settings and progress. */
data class ScreenSettings(
    val screen: Screen,
    /** Every album this screen draws photos from, in the order they were chosen. */
    val albumIds: List<Long>,
    val intervalValue: Int,
    val intervalUnit: IntervalUnit,
    val scaleMode: WallpaperScaleMode,
    val dimAmount: Float,
    /** How far photos shown whole are zoomed toward filling the screen: 0 whole photo, 1 fills. */
    val fillAmount: Float = DEFAULT_FILL_AMOUNT,
    val currentPhotoId: Long?,
    val shuffleQueueIds: List<Long>,
    val sequentialIndex: Int,
    val lastRotatedAtMillis: Long,
    val nextRotationAtMillis: Long,
    /** Photos shown before the current one, oldest first, for *Previous*. */
    val pastPhotoIds: List<Long> = emptyList(),
    /** Photos stepped back from, soonest first; *Next* and the timer replay them before drawing a new one. */
    val upcomingPhotoIds: List<Long> = emptyList()
) {
    /** The first chosen album, used where one album stands for the screen (cover, name). */
    val albumId: Long? get() = albumIds.firstOrNull()
    val intervalMillis: Long get() = intervalMillisOf(intervalValue, intervalUnit)
    val usesForegroundTimer: Boolean get() = intervalMillis < FOREGROUND_TIMER_LIMIT_MS
}

internal const val FOREGROUND_TIMER_LIMIT_MS = 15L * 60L * 1000L

internal fun intervalMillisOf(value: Int, unit: IntervalUnit): Long =
    (value.coerceAtLeast(1).toLong() * unit.secondsMultiplier * 1000L).coerceAtLeast(5_000L)

/**
 * Everything the rotation engine needs. The unprefixed album, interval, scale, dim, queue and timing
 * fields belong to the home screen; the `lock*` fields to the lock screen, used when
 * [lockMode] is [LockMode.OWN].
 */
data class RotationSettings(
    val isRotationEnabled: Boolean = false,
    val homeEnabled: Boolean = true,
    val lockMode: LockMode = LockMode.SAME_AS_HOME,
    /** The albums the home screen rotates through, all mixed together. */
    val homeAlbumIds: List<Long> = emptyList(),
    val intervalValue: Int = 5,
    val intervalUnit: IntervalUnit = IntervalUnit.MINUTES,
    val scaleMode: WallpaperScaleMode = WallpaperScaleMode.SMART_FIT,
    val dimAmount: Float = 0f,
    val fillAmount: Float = DEFAULT_FILL_AMOUNT,
    val lockFillAmount: Float = DEFAULT_FILL_AMOUNT,
    /** The albums the lock screen rotates through when [lockMode] is [LockMode.OWN]. */
    val lockAlbumIds: List<Long> = emptyList(),
    val lockIntervalValue: Int = 5,
    val lockIntervalUnit: IntervalUnit = IntervalUnit.MINUTES,
    val lockScaleMode: WallpaperScaleMode = WallpaperScaleMode.SMART_FIT,
    val lockDimAmount: Float = 0f,
    val systemThemeMode: SystemThemeMode = SystemThemeMode.ADAPT_SYSTEM,
    val shuffleEnabled: Boolean = true,
    val pauseWhenScreenOff: Boolean = true,
    val respectBatterySaver: Boolean = true,
    val autoSyncLocalFolders: Boolean = true,
    val onThisDayEnabled: Boolean = true,
    /** The user closed the "Keep your wallpaper changing" card on Home. */
    val keepRunningTipDismissed: Boolean = false,
    /** Home asked for a Google Play review and the user answered; it never asks again. */
    val reviewAsked: Boolean = false,
    /** The first-run setup was finished or skipped. Existing installs that already had photos count as done. */
    val onboardingDone: Boolean = false,
    val currentHomePhotoId: Long? = null,
    val currentLockPhotoId: Long? = null,
    val lastRotatedAtMillis: Long = 0L,
    val nextRotationAtMillis: Long = 0L,
    val lockLastRotatedAtMillis: Long = 0L,
    val lockNextRotationAtMillis: Long = 0L,
    val lastFolderSyncAtMillis: Long = 0L,
    val totalSwitchesCount: Int = 0,
    val shuffleQueueIds: List<Long> = emptyList(),
    val sequentialIndex: Int = 0,
    val lockShuffleQueueIds: List<Long> = emptyList(),
    val lockSequentialIndex: Int = 0,
    val pastPhotoIds: List<Long> = emptyList(),
    val upcomingPhotoIds: List<Long> = emptyList(),
    val lockPastPhotoIds: List<Long> = emptyList(),
    val lockUpcomingPhotoIds: List<Long> = emptyList(),
    /** Store photos exactly as received instead of optimizing them to screen size. */
    val keepOriginalPhotos: Boolean = false,
    /** Storage limit for photos FrameShift keeps a copy of, in MB. [STORAGE_LIMIT_AUTO] = Auto. */
    val storageLimitMb: Int = STORAGE_LIMIT_AUTO,
    /** The one-time optimization of photos stored by earlier versions has run. */
    val storageOptimized: Boolean = false,
    /** Albums most recently chosen from the share sheet, most recent first. */
    val recentShareAlbumIds: List<Long> = emptyList()
) {
    /** The home screen's first album (pre-2.3 single album). */
    val activeAlbumId: Long? get() = homeAlbumIds.firstOrNull()

    /** The lock screen's first album (pre-2.3 single album). */
    val lockAlbumId: Long? get() = lockAlbumIds.firstOrNull()

    /** The home screen's interval. */
    val intervalMillis: Long
        get() = intervalMillisOf(intervalValue, intervalUnit)

    val intervalSeconds: Long
        get() = intervalMillis / 1000L

    val home: ScreenSettings
        get() = ScreenSettings(
            screen = Screen.HOME,
            albumIds = homeAlbumIds,
            intervalValue = intervalValue,
            intervalUnit = intervalUnit,
            scaleMode = scaleMode,
            dimAmount = dimAmount,
            fillAmount = fillAmount,
            currentPhotoId = currentHomePhotoId,
            shuffleQueueIds = shuffleQueueIds,
            sequentialIndex = sequentialIndex,
            lastRotatedAtMillis = lastRotatedAtMillis,
            nextRotationAtMillis = nextRotationAtMillis,
            pastPhotoIds = pastPhotoIds,
            upcomingPhotoIds = upcomingPhotoIds
        )

    val lock: ScreenSettings
        get() = ScreenSettings(
            screen = Screen.LOCK,
            albumIds = lockAlbumIds,
            intervalValue = lockIntervalValue,
            intervalUnit = lockIntervalUnit,
            scaleMode = lockScaleMode,
            dimAmount = lockDimAmount,
            fillAmount = lockFillAmount,
            currentPhotoId = currentLockPhotoId,
            shuffleQueueIds = lockShuffleQueueIds,
            sequentialIndex = lockSequentialIndex,
            lastRotatedAtMillis = lockLastRotatedAtMillis,
            nextRotationAtMillis = lockNextRotationAtMillis,
            pastPhotoIds = lockPastPhotoIds,
            upcomingPhotoIds = lockUpcomingPhotoIds
        )

    fun screen(screen: Screen): ScreenSettings = when (screen) {
        Screen.HOME -> home
        Screen.LOCK -> lock
    }

    /**
     * Screens with their own rotation schedule. With [LockMode.SAME_AS_HOME] the lock screen is
     * not listed: it changes together with the home screen.
     */
    val scheduledScreens: Set<Screen>
        get() = buildSet {
            if (homeEnabled && homeAlbumIds.isNotEmpty()) add(Screen.HOME)
            if (lockMode == LockMode.OWN && lockAlbumIds.isNotEmpty()) add(Screen.LOCK)
        }

    /** True when there is at least one screen with an album to rotate. */
    val hasSomethingToRotate: Boolean
        get() = scheduledScreens.isNotEmpty()

    /** Whether rotating the home screen also sets the lock screen. */
    val lockFollowsHome: Boolean
        get() = lockMode == LockMode.SAME_AS_HOME

    /** Any scheduled screen changes faster than WorkManager allows, so the timer service runs. */
    val usesForegroundTimer: Boolean
        get() = scheduledScreens.any { screen(it).usesForegroundTimer }

    /** When the next screen changes, or 0 when nothing is scheduled. */
    val nextChangeAtMillis: Long
        get() = scheduledScreens
            .map { screen(it).nextRotationAtMillis }
            .filter { it > 0L }
            .minOrNull() ?: 0L

    /** The pre-2.2 screen choice that matches [homeEnabled] and [lockMode]. */
    val wallpaperTarget: WallpaperTarget
        get() = when {
            !homeEnabled -> WallpaperTarget.LOCK
            lockMode == LockMode.SAME_AS_HOME -> WallpaperTarget.BOTH
            lockMode == LockMode.OFF -> WallpaperTarget.HOME
            else -> WallpaperTarget.INDEPENDENT_BOTH
        }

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

internal object SettingsKeys {
    val IS_ENABLED = booleanPreferencesKey("is_rotation_enabled")
    val HOME_ENABLED = booleanPreferencesKey("home_enabled")
    val LOCK_MODE = stringPreferencesKey("lock_mode")
    /** First home album. Kept next to [HOME_ALBUM_IDS] so a pre-2.3 build still finds one. */
    val ACTIVE_ALBUM_ID = longPreferencesKey("active_album_id")
    /** Comma-separated album ids for the home screen (2.3+). */
    val HOME_ALBUM_IDS = stringPreferencesKey("home_album_ids")
    val INTERVAL_VALUE = intPreferencesKey("interval_value")
    val INTERVAL_UNIT = stringPreferencesKey("interval_unit")
    val SCALE_MODE = stringPreferencesKey("scale_mode")
    val DIM_AMOUNT = floatPreferencesKey("dim_amount")
    val LOCK_ALBUM_ID = longPreferencesKey("lock_album_id")
    val LOCK_ALBUM_IDS = stringPreferencesKey("lock_album_ids")
    val LOCK_INTERVAL_VALUE = intPreferencesKey("lock_interval_value")
    val LOCK_INTERVAL_UNIT = stringPreferencesKey("lock_interval_unit")
    val LOCK_SCALE_MODE = stringPreferencesKey("lock_scale_mode")
    val LOCK_DIM_AMOUNT = floatPreferencesKey("lock_dim_amount")
    val FILL_AMOUNT = floatPreferencesKey("fill_amount")
    val LOCK_FILL_AMOUNT = floatPreferencesKey("lock_fill_amount")
    /** Pre-2.2 screen choice; read only by [PerScreenSettingsMigration]. */
    val WALLPAPER_TARGET = stringPreferencesKey("wallpaper_target")
    val SYSTEM_THEME_MODE = stringPreferencesKey("system_theme_mode")
    val SHUFFLE_ENABLED = booleanPreferencesKey("shuffle_enabled")
    val PAUSE_WHEN_SCREEN_OFF = booleanPreferencesKey("pause_when_screen_off")
    val RESPECT_BATTERY_SAVER = booleanPreferencesKey("respect_battery_saver")
    val AUTO_SYNC_LOCAL_FOLDERS = booleanPreferencesKey("auto_sync_local_folders")
    val ON_THIS_DAY_ENABLED = booleanPreferencesKey("on_this_day_enabled")
    val KEEP_RUNNING_TIP_DISMISSED = booleanPreferencesKey("keep_running_tip_dismissed")
    val REVIEW_ASKED = booleanPreferencesKey("review_asked")
    val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
    val KEEP_ORIGINAL_PHOTOS = booleanPreferencesKey("keep_original_photos")
    val STORAGE_LIMIT_MB = intPreferencesKey("storage_limit_mb")
    val STORAGE_OPTIMIZED = booleanPreferencesKey("storage_optimized_v4")
    val RECENT_SHARE_ALBUM_IDS = stringPreferencesKey("recent_share_album_ids")
    val CURRENT_HOME_PHOTO_ID = longPreferencesKey("current_home_photo_id")
    val CURRENT_LOCK_PHOTO_ID = longPreferencesKey("current_lock_photo_id")
    val LAST_ROTATED_AT = longPreferencesKey("last_rotated_at")
    val NEXT_ROTATION_AT = longPreferencesKey("next_rotation_at")
    val LOCK_LAST_ROTATED_AT = longPreferencesKey("lock_last_rotated_at")
    val LOCK_NEXT_ROTATION_AT = longPreferencesKey("lock_next_rotation_at")
    val LAST_FOLDER_SYNC_AT = longPreferencesKey("last_folder_sync_at")
    val TOTAL_SWITCHES = intPreferencesKey("total_switches")
    val SHUFFLE_QUEUE = stringPreferencesKey("shuffle_queue")
    val SEQUENTIAL_INDEX = intPreferencesKey("sequential_index")
    val LOCK_SHUFFLE_QUEUE = stringPreferencesKey("lock_shuffle_queue")
    val LOCK_SEQUENTIAL_INDEX = intPreferencesKey("lock_sequential_index")
    val PAST_PHOTOS = stringPreferencesKey("past_photos")
    val UPCOMING_PHOTOS = stringPreferencesKey("upcoming_photos")
    val LOCK_PAST_PHOTOS = stringPreferencesKey("lock_past_photos")
    val LOCK_UPCOMING_PHOTOS = stringPreferencesKey("lock_upcoming_photos")
}

/**
 * Turns the pre-2.2 single "Apply to" choice into separate home and lock screen settings. Users who
 * had different photos on each screen get a lock screen with its own copy of the home settings, so
 * nothing changes for them until they pick a different lock screen album.
 */
internal object PerScreenSettingsMigration : DataMigration<Preferences> {
    override suspend fun shouldMigrate(currentData: Preferences): Boolean =
        currentData[SettingsKeys.WALLPAPER_TARGET] != null

    override suspend fun migrate(currentData: Preferences): Preferences {
        val prefs = currentData.toMutablePreferences()
        val target = prefs[SettingsKeys.WALLPAPER_TARGET]
            ?.let { runCatching { WallpaperTarget.valueOf(it) }.getOrNull() }
            ?: WallpaperTarget.BOTH
        prefs.applyTarget(target)
        prefs.remove(SettingsKeys.WALLPAPER_TARGET)
        return prefs.toPreferences()
    }

    override suspend fun cleanUp() = Unit
}

/** Sets [SettingsKeys.HOME_ENABLED] and [SettingsKeys.LOCK_MODE] the way [target] meant them. */
internal fun MutablePreferences.applyTarget(target: WallpaperTarget) {
    val (homeOn, lockMode) = when (target) {
        WallpaperTarget.HOME -> true to LockMode.OFF
        WallpaperTarget.LOCK -> false to LockMode.OWN
        WallpaperTarget.BOTH -> true to LockMode.SAME_AS_HOME
        WallpaperTarget.INDEPENDENT_BOTH -> true to LockMode.OWN
    }
    this[SettingsKeys.HOME_ENABLED] = homeOn
    this[SettingsKeys.LOCK_MODE] = lockMode.name
    // The pre-2.2 choice had one album for both screens, so the lock screen starts from the home one.
    if (lockMode == LockMode.OWN) copyHomeToLock()
}

/** Gives the lock screen the home screen's album, timing, fit and dimming. */
internal fun MutablePreferences.copyHomeToLock() {
    this[SettingsKeys.ACTIVE_ALBUM_ID]?.let { this[SettingsKeys.LOCK_ALBUM_ID] = it }
    val homeAlbumIds = this[SettingsKeys.HOME_ALBUM_IDS]
    if (homeAlbumIds != null) this[SettingsKeys.LOCK_ALBUM_IDS] = homeAlbumIds else remove(SettingsKeys.LOCK_ALBUM_IDS)
    this[SettingsKeys.INTERVAL_VALUE]?.let { this[SettingsKeys.LOCK_INTERVAL_VALUE] = it }
    this[SettingsKeys.INTERVAL_UNIT]?.let { this[SettingsKeys.LOCK_INTERVAL_UNIT] = it }
    this[SettingsKeys.SCALE_MODE]?.let { this[SettingsKeys.LOCK_SCALE_MODE] = it }
    this[SettingsKeys.DIM_AMOUNT]?.let { this[SettingsKeys.LOCK_DIM_AMOUNT] = it }
    this[SettingsKeys.FILL_AMOUNT]?.let { this[SettingsKeys.LOCK_FILL_AMOUNT] = it }
    this[SettingsKeys.LOCK_SHUFFLE_QUEUE] = ""
    this[SettingsKeys.LOCK_SEQUENTIAL_INDEX] = 0
}

private inline fun <reified T : Enum<T>> enumOr(raw: String?, default: T): T =
    raw?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: default

private fun parseQueue(raw: String?): List<Long> =
    if (raw.isNullOrBlank()) emptyList() else raw.split(",").mapNotNull { it.toLongOrNull() }

/** A screen's albums: the 2.3+ list when present, else the pre-2.3 single album. */
private fun albumIdsOf(list: String?, single: Long?): List<Long> =
    if (list != null) parseQueue(list).filter { it > 0L }.distinct() else listOfNotNull(single?.takeIf { it > 0L })

internal fun sanitizeInterval(value: Int, unit: IntervalUnit): Int = when (unit) {
    IntervalUnit.SECONDS -> value.coerceIn(5, 3600)
    IntervalUnit.MINUTES -> value.coerceIn(1, 1440)
    IntervalUnit.HOURS -> value.coerceIn(1, 168)
    IntervalUnit.DAYS -> value.coerceIn(1, 7)
}

internal fun Preferences.toRotationSettings(): RotationSettings {
    val k = SettingsKeys
    return RotationSettings(
        isRotationEnabled = this[k.IS_ENABLED] ?: false,
        homeEnabled = this[k.HOME_ENABLED] ?: true,
        lockMode = enumOr(this[k.LOCK_MODE], LockMode.SAME_AS_HOME),
        homeAlbumIds = albumIdsOf(this[k.HOME_ALBUM_IDS], this[k.ACTIVE_ALBUM_ID]),
        intervalValue = (this[k.INTERVAL_VALUE] ?: 5).coerceAtLeast(1),
        intervalUnit = enumOr(this[k.INTERVAL_UNIT], IntervalUnit.MINUTES),
        scaleMode = enumOr(this[k.SCALE_MODE], WallpaperScaleMode.SMART_FIT),
        dimAmount = (this[k.DIM_AMOUNT] ?: 0f).coerceIn(0f, MAX_DIM),
        fillAmount = (this[k.FILL_AMOUNT] ?: DEFAULT_FILL_AMOUNT).coerceIn(0f, 1f),
        lockFillAmount = (this[k.LOCK_FILL_AMOUNT] ?: DEFAULT_FILL_AMOUNT).coerceIn(0f, 1f),
        lockAlbumIds = albumIdsOf(this[k.LOCK_ALBUM_IDS], this[k.LOCK_ALBUM_ID]),
        lockIntervalValue = (this[k.LOCK_INTERVAL_VALUE] ?: 5).coerceAtLeast(1),
        lockIntervalUnit = enumOr(this[k.LOCK_INTERVAL_UNIT], IntervalUnit.MINUTES),
        lockScaleMode = enumOr(this[k.LOCK_SCALE_MODE], WallpaperScaleMode.SMART_FIT),
        lockDimAmount = (this[k.LOCK_DIM_AMOUNT] ?: 0f).coerceIn(0f, MAX_DIM),
        systemThemeMode = enumOr(this[k.SYSTEM_THEME_MODE], SystemThemeMode.ADAPT_SYSTEM),
        shuffleEnabled = this[k.SHUFFLE_ENABLED] ?: true,
        pauseWhenScreenOff = this[k.PAUSE_WHEN_SCREEN_OFF] ?: true,
        respectBatterySaver = this[k.RESPECT_BATTERY_SAVER] ?: true,
        autoSyncLocalFolders = this[k.AUTO_SYNC_LOCAL_FOLDERS] ?: true,
        onThisDayEnabled = this[k.ON_THIS_DAY_ENABLED] ?: true,
        keepRunningTipDismissed = this[k.KEEP_RUNNING_TIP_DISMISSED] ?: false,
        reviewAsked = this[k.REVIEW_ASKED] ?: false,
        onboardingDone = this[k.ONBOARDING_DONE]
            ?: ((this[k.TOTAL_SWITCHES] ?: 0) > 0 || (this[k.ACTIVE_ALBUM_ID] ?: 0L) > 0L),
        currentHomePhotoId = this[k.CURRENT_HOME_PHOTO_ID]?.takeIf { it > 0L },
        currentLockPhotoId = this[k.CURRENT_LOCK_PHOTO_ID]?.takeIf { it > 0L },
        lastRotatedAtMillis = this[k.LAST_ROTATED_AT] ?: 0L,
        nextRotationAtMillis = this[k.NEXT_ROTATION_AT] ?: 0L,
        lockLastRotatedAtMillis = this[k.LOCK_LAST_ROTATED_AT] ?: 0L,
        lockNextRotationAtMillis = this[k.LOCK_NEXT_ROTATION_AT] ?: 0L,
        lastFolderSyncAtMillis = this[k.LAST_FOLDER_SYNC_AT] ?: 0L,
        totalSwitchesCount = this[k.TOTAL_SWITCHES] ?: 0,
        shuffleQueueIds = parseQueue(this[k.SHUFFLE_QUEUE]),
        sequentialIndex = this[k.SEQUENTIAL_INDEX] ?: 0,
        lockShuffleQueueIds = parseQueue(this[k.LOCK_SHUFFLE_QUEUE]),
        lockSequentialIndex = this[k.LOCK_SEQUENTIAL_INDEX] ?: 0,
        pastPhotoIds = parseQueue(this[k.PAST_PHOTOS]),
        upcomingPhotoIds = parseQueue(this[k.UPCOMING_PHOTOS]),
        lockPastPhotoIds = parseQueue(this[k.LOCK_PAST_PHOTOS]),
        lockUpcomingPhotoIds = parseQueue(this[k.LOCK_UPCOMING_PHOTOS]),
        keepOriginalPhotos = this[k.KEEP_ORIGINAL_PHOTOS] ?: false,
        storageLimitMb = (this[k.STORAGE_LIMIT_MB] ?: STORAGE_LIMIT_AUTO).coerceAtLeast(STORAGE_LIMIT_AUTO),
        storageOptimized = this[k.STORAGE_OPTIMIZED] ?: false,
        recentShareAlbumIds = parseQueue(this[k.RECENT_SHARE_ALBUM_IDS])
    )
}

/** [RotationSettings.storageLimitMb] value meaning Auto: no fixed limit, trim only when the phone runs low. */
const val STORAGE_LIMIT_AUTO = 0

internal const val MAX_DIM = 0.45f

/** A little zoom by default, so photos shown whole have slimmer bands. */
const val DEFAULT_FILL_AMOUNT = 0.3f

class SettingsRepository(private val context: Context) {

    private object Keys {
        val IS_ENABLED = SettingsKeys.IS_ENABLED
        val HOME_ENABLED = SettingsKeys.HOME_ENABLED
        val LOCK_MODE = SettingsKeys.LOCK_MODE
        val SYSTEM_THEME_MODE = SettingsKeys.SYSTEM_THEME_MODE
        val SHUFFLE_ENABLED = SettingsKeys.SHUFFLE_ENABLED
        val PAUSE_WHEN_SCREEN_OFF = SettingsKeys.PAUSE_WHEN_SCREEN_OFF
        val RESPECT_BATTERY_SAVER = SettingsKeys.RESPECT_BATTERY_SAVER
        val AUTO_SYNC_LOCAL_FOLDERS = SettingsKeys.AUTO_SYNC_LOCAL_FOLDERS
        val ON_THIS_DAY_ENABLED = SettingsKeys.ON_THIS_DAY_ENABLED
        val KEEP_RUNNING_TIP_DISMISSED = SettingsKeys.KEEP_RUNNING_TIP_DISMISSED
        val REVIEW_ASKED = SettingsKeys.REVIEW_ASKED
        val ONBOARDING_DONE = SettingsKeys.ONBOARDING_DONE
        val CURRENT_HOME_PHOTO_ID = SettingsKeys.CURRENT_HOME_PHOTO_ID
        val CURRENT_LOCK_PHOTO_ID = SettingsKeys.CURRENT_LOCK_PHOTO_ID
        val LAST_FOLDER_SYNC_AT = SettingsKeys.LAST_FOLDER_SYNC_AT
        val TOTAL_SWITCHES = SettingsKeys.TOTAL_SWITCHES
    }

    /** The per-screen keys, so the same code edits either screen. */
    private class ScreenKeys(
        val albumId: Preferences.Key<Long>,
        val albumIds: Preferences.Key<String>,
        val intervalValue: Preferences.Key<Int>,
        val intervalUnit: Preferences.Key<String>,
        val scaleMode: Preferences.Key<String>,
        val dimAmount: Preferences.Key<Float>,
        val lastRotatedAt: Preferences.Key<Long>,
        val nextRotationAt: Preferences.Key<Long>,
        val shuffleQueue: Preferences.Key<String>,
        val sequentialIndex: Preferences.Key<Int>,
        val currentPhotoId: Preferences.Key<Long>,
        val pastPhotos: Preferences.Key<String>,
        val upcomingPhotos: Preferences.Key<String>
    )

    private fun keysFor(screen: Screen): ScreenKeys = when (screen) {
        Screen.HOME -> ScreenKeys(
            SettingsKeys.ACTIVE_ALBUM_ID, SettingsKeys.HOME_ALBUM_IDS, SettingsKeys.INTERVAL_VALUE, SettingsKeys.INTERVAL_UNIT,
            SettingsKeys.SCALE_MODE, SettingsKeys.DIM_AMOUNT, SettingsKeys.LAST_ROTATED_AT,
            SettingsKeys.NEXT_ROTATION_AT, SettingsKeys.SHUFFLE_QUEUE, SettingsKeys.SEQUENTIAL_INDEX,
            SettingsKeys.CURRENT_HOME_PHOTO_ID, SettingsKeys.PAST_PHOTOS, SettingsKeys.UPCOMING_PHOTOS
        )
        Screen.LOCK -> ScreenKeys(
            SettingsKeys.LOCK_ALBUM_ID, SettingsKeys.LOCK_ALBUM_IDS, SettingsKeys.LOCK_INTERVAL_VALUE, SettingsKeys.LOCK_INTERVAL_UNIT,
            SettingsKeys.LOCK_SCALE_MODE, SettingsKeys.LOCK_DIM_AMOUNT, SettingsKeys.LOCK_LAST_ROTATED_AT,
            SettingsKeys.LOCK_NEXT_ROTATION_AT, SettingsKeys.LOCK_SHUFFLE_QUEUE, SettingsKeys.LOCK_SEQUENTIAL_INDEX,
            SettingsKeys.CURRENT_LOCK_PHOTO_ID, SettingsKeys.LOCK_PAST_PHOTOS, SettingsKeys.LOCK_UPCOMING_PHOTOS
        )
    }

    val settingsFlow: Flow<RotationSettings> = context.dataStore.data.map { it.toRotationSettings() }

    /** Back to a fresh install. Tests in one process share the store, so each starts with this. */
    @VisibleForTesting
    internal suspend fun clear() {
        context.dataStore.edit { it.clear() }
    }

    suspend fun getCurrentSettings(): RotationSettings = settingsFlow.first()

    /**
     * Turns rotation on or off. When turning on, each scheduled screen's next change is set from its
     * own interval, counted from [now].
     */
    suspend fun setRotationEnabled(enabled: Boolean, now: Long = System.currentTimeMillis()) {
        context.dataStore.edit { prefs ->
            prefs[Keys.IS_ENABLED] = enabled
            val settings = prefs.toRotationSettings()
            for (screen in Screen.entries) {
                val keys = keysFor(screen)
                prefs[keys.nextRotationAt] = if (enabled && screen in settings.scheduledScreens) {
                    now + settings.screen(screen).intervalMillis
                } else {
                    0L
                }
            }
        }
    }

    /**
     * Pre-2.2 single album choice: sets the album for both screens. The screen-specific settings
     * use [setScreenAlbum].
     */
    suspend fun setActiveAlbum(albumId: Long?) = Screen.entries.forEach { setScreenAlbum(it, albumId) }

    /** Gives [albumId] to every screen that has no album yet, e.g. after the first import. */
    suspend fun setAlbumWhereMissing(albumId: Long) {
        if (albumId <= 0L) return
        val settings = getCurrentSettings()
        Screen.entries
            .filter { settings.screen(it).albumIds.isEmpty() }
            .forEach { setScreenAlbum(it, albumId) }
    }

    /** Makes [albumId] the only album [screen] uses (none when null). */
    suspend fun setScreenAlbum(screen: Screen, albumId: Long?) = setScreenAlbums(screen, listOfNotNull(albumId))

    /**
     * Sets every album [screen] rotates through. Their photos are mixed into one deck, so the
     * deck and the *Previous* history start over.
     */
    suspend fun setScreenAlbums(screen: Screen, albumIds: List<Long>) {
        val keys = keysFor(screen)
        val ids = albumIds.filter { it > 0L }.distinct()
        context.dataStore.edit { prefs ->
            prefs[keys.albumIds] = ids.joinToString(",")
            val first = ids.firstOrNull()
            if (first == null) prefs.remove(keys.albumId) else prefs[keys.albumId] = first
            prefs[keys.shuffleQueue] = ""
            prefs[keys.sequentialIndex] = 0
            prefs[keys.pastPhotos] = ""
            prefs[keys.upcomingPhotos] = ""
            if (!prefs.toRotationSettings().hasSomethingToRotate) {
                prefs[Keys.IS_ENABLED] = false
                prefs[SettingsKeys.NEXT_ROTATION_AT] = 0L
                prefs[SettingsKeys.LOCK_NEXT_ROTATION_AT] = 0L
            }
        }
    }

    /** Pre-2.2 single interval: sets both screens. */
    suspend fun setInterval(value: Int, unit: IntervalUnit) =
        Screen.entries.forEach { setScreenInterval(it, value, unit) }

    suspend fun setScreenInterval(screen: Screen, value: Int, unit: IntervalUnit) {
        val keys = keysFor(screen)
        context.dataStore.edit { prefs ->
            prefs[keys.intervalValue] = sanitizeInterval(value, unit)
            prefs[keys.intervalUnit] = unit.name
        }
    }

    /** Pre-2.2 single fit: sets both screens. */
    suspend fun setScaleMode(mode: WallpaperScaleMode) = Screen.entries.forEach { setScreenScaleMode(it, mode) }

    suspend fun setScreenScaleMode(screen: Screen, mode: WallpaperScaleMode) {
        context.dataStore.edit { prefs -> prefs[keysFor(screen).scaleMode] = mode.name }
    }

    /** Pre-2.2 single dimming: sets both screens. */
    suspend fun setDimAmount(amount: Float) = Screen.entries.forEach { setScreenDimAmount(it, amount) }

    suspend fun setScreenFillAmount(screen: Screen, amount: Float) {
        val key = if (screen == Screen.HOME) SettingsKeys.FILL_AMOUNT else SettingsKeys.LOCK_FILL_AMOUNT
        context.dataStore.edit { prefs -> prefs[key] = amount.coerceIn(0f, 1f) }
    }

    suspend fun setScreenDimAmount(screen: Screen, amount: Float) {
        context.dataStore.edit { prefs -> prefs[keysFor(screen).dimAmount] = amount.coerceIn(0f, MAX_DIM) }
    }

    suspend fun setHomeEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.HOME_ENABLED] = enabled
            // The lock screen cannot follow a home screen FrameShift no longer changes.
            if (!enabled && prefs[Keys.LOCK_MODE] in setOf(null, LockMode.SAME_AS_HOME.name)) {
                prefs[Keys.LOCK_MODE] = LockMode.OWN.name
                if (prefs[SettingsKeys.LOCK_ALBUM_ID] == null) prefs.copyHomeToLock()
            }
        }
    }

    /**
     * Sets what the lock screen shows. Choosing [LockMode.OWN] for the first time starts the lock
     * screen from a copy of the home screen settings.
     */
    suspend fun setLockMode(mode: LockMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.LOCK_MODE] = mode.name
            if (mode == LockMode.OWN && prefs[SettingsKeys.LOCK_ALBUM_ID] == null) prefs.copyHomeToLock()
            if (mode == LockMode.SAME_AS_HOME) prefs[Keys.HOME_ENABLED] = true
            if (mode != LockMode.OWN) prefs[SettingsKeys.LOCK_NEXT_ROTATION_AT] = 0L
        }
    }

    /** Pre-2.2 "Apply to" choice, mapped onto [setHomeEnabled] and [setLockMode]. */
    suspend fun setWallpaperTarget(target: WallpaperTarget) {
        context.dataStore.edit { prefs -> prefs.applyTarget(target) }
    }

    suspend fun setSystemThemeMode(mode: SystemThemeMode) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SYSTEM_THEME_MODE] = mode.name
        }
    }

    suspend fun setShuffleEnabled(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SHUFFLE_ENABLED] = enabled
            prefs[SettingsKeys.SHUFFLE_QUEUE] = ""
            prefs[SettingsKeys.LOCK_SHUFFLE_QUEUE] = ""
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

    suspend fun setOnboardingDone(done: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ONBOARDING_DONE] = done
        }
    }

    suspend fun setKeepOriginalPhotos(keep: Boolean) {
        context.dataStore.edit { it[SettingsKeys.KEEP_ORIGINAL_PHOTOS] = keep }
    }

    /** [mb] in MB, or [STORAGE_LIMIT_AUTO]. */
    suspend fun setStorageLimitMb(mb: Int) {
        context.dataStore.edit { it[SettingsKeys.STORAGE_LIMIT_MB] = mb.coerceAtLeast(STORAGE_LIMIT_AUTO) }
    }

    suspend fun setStorageOptimized(done: Boolean) {
        context.dataStore.edit { it[SettingsKeys.STORAGE_OPTIMIZED] = done }
    }

    /** Moves [albumId] to the front of the share sheet's recent albums (keeps 8). */
    suspend fun recordShareAlbum(albumId: Long) {
        context.dataStore.edit { prefs ->
            val current = parseQueue(prefs[SettingsKeys.RECENT_SHARE_ALBUM_IDS])
            val updated = (listOf(albumId) + current.filter { it != albumId }).take(8)
            prefs[SettingsKeys.RECENT_SHARE_ALBUM_IDS] = updated.joinToString(",")
        }
    }

    suspend fun setReviewAsked() {
        context.dataStore.edit { prefs ->
            prefs[Keys.REVIEW_ASKED] = true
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

    /**
     * Records that [screen] now shows [photoId]. With [alsoLock] the photo went on the lock screen
     * too (the lock screen follows the home screen). [steppedBack] says *Previous* was used, so the
     * photo it replaces comes up again on *Next*.
     */
    suspend fun recordScreenRotation(
        screen: Screen,
        photoId: Long,
        rotatedAtMillis: Long,
        nextRotationAtMillis: Long,
        remainingShuffleQueue: List<Long>,
        nextSequentialIndex: Int,
        alsoLock: Boolean = false,
        steppedBack: Boolean = false
    ) {
        val keys = keysFor(screen)
        context.dataStore.edit { prefs ->
            prefs.updateHistory(keys, photoId, steppedBack)
            prefs[keys.currentPhotoId] = photoId
            if (alsoLock) {
                prefs.updateHistory(keysFor(Screen.LOCK), photoId, steppedBack)
                prefs[Keys.CURRENT_LOCK_PHOTO_ID] = photoId
            }
            prefs[keys.lastRotatedAt] = rotatedAtMillis
            prefs[keys.nextRotationAt] = nextRotationAtMillis
            prefs[keys.shuffleQueue] = remainingShuffleQueue.joinToString(",")
            prefs[keys.sequentialIndex] = nextSequentialIndex
            prefs[Keys.TOTAL_SWITCHES] = (prefs[Keys.TOTAL_SWITCHES] ?: 0) + 1
        }
    }

    /** Moves the screen's place in its history to [photoId]; call before the current photo changes. */
    private fun MutablePreferences.updateHistory(keys: ScreenKeys, photoId: Long, steppedBack: Boolean) {
        val current = this[keys.currentPhotoId]?.takeIf { it > 0L && it != photoId }
        val past = parseQueue(this[keys.pastPhotos])
        val upcoming = parseQueue(this[keys.upcomingPhotos])
        val backTo = if (steppedBack) past.lastIndexOf(photoId) else -1
        if (backTo >= 0) {
            this[keys.pastPhotos] = past.take(backTo).joinToString(",")
            this[keys.upcomingPhotos] = (listOfNotNull(current) + upcoming).take(HISTORY_SIZE).joinToString(",")
        } else {
            this[keys.pastPhotos] = (past + listOfNotNull(current)).takeLast(HISTORY_SIZE).joinToString(",")
            // Replaying a photo stepped back from keeps what comes after it; any other photo starts afresh.
            val at = upcoming.indexOf(photoId)
            this[keys.upcomingPhotos] = if (at >= 0) upcoming.drop(at + 1).joinToString(",") else ""
        }
    }

    /** Sets when [screen] changes next. */
    suspend fun updateNextRotationTimestamp(screen: Screen, nextAtMillis: Long) {
        context.dataStore.edit { prefs ->
            prefs[keysFor(screen).nextRotationAt] = nextAtMillis
        }
    }

    private companion object {
        /** How many photos *Previous* can go back. */
        const val HISTORY_SIZE = 50
    }
}
