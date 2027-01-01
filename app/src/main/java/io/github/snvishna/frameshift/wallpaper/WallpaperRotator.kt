package io.github.snvishna.frameshift.wallpaper

import android.app.WallpaperManager
import androidx.annotation.StringRes
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.UiText
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.photos.CaptureDates
import io.github.snvishna.frameshift.data.photos.isReference
import io.github.snvishna.frameshift.data.preferences.SettingsRepository
import io.github.snvishna.frameshift.data.preferences.LockMode
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.Screen
import io.github.snvishna.frameshift.data.preferences.ScreenSettings
import io.github.snvishna.frameshift.data.repository.AlbumRepository
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

data class RotationOutcome(
    val success: Boolean,
    val message: UiText,
    val homePhoto: PhotoEntity? = null,
    val lockPhoto: PhotoEntity? = null
)

class WallpaperRotator(
    private val albumRepository: AlbumRepository,
    private val settingsRepository: SettingsRepository,
    private val wallpaperApplier: WallpaperApplier,
    private val clock: () -> Long = System::currentTimeMillis
) {

    /**
     * Rotations can be requested concurrently by the foreground timer, WorkManager, the in-app
     * "Shuffle now" button and the notification action. Each one reads the shuffle deck, draws from
     * it and writes it back, so they must not interleave or photos repeat and counters are lost.
     */
    private val rotationMutex = Mutex()

    /**
     * Changes the wallpaper on [screens] (default: every screen with a schedule). A home screen
     * rotation also sets the lock screen when the lock screen follows the home screen.
     */
    suspend fun rotateOnce(
        scheduleNext: Boolean = true,
        forceFolderSync: Boolean = false,
        screens: Set<Screen>? = null
    ): RotationOutcome = rotationMutex.withLock {
        rotateOnceLocked(scheduleNext, forceFolderSync, screens)
    }

    /**
     * Goes back to the photo [screen] showed before this one. The lock screen goes back too when it
     * follows the home screen. Photos that are gone by now are skipped.
     */
    suspend fun showPrevious(screen: Screen, scheduleNext: Boolean = true): RotationOutcome =
        rotationMutex.withLock { showPreviousLocked(screen, scheduleNext) }

    /**
     * Puts [photo] on [screens] right away. By default that is every screen FrameShift manages: the
     * home screen if it is on, and the lock screen unless it is off.
     */
    suspend fun applySpecificPhoto(photo: PhotoEntity, screens: Set<Screen>? = null): RotationOutcome =
        rotationMutex.withLock { applySpecificPhotoLocked(photo, screens) }

    private class ScreenResult(
        val screen: Screen,
        val photo: PhotoEntity?,
        val alsoLock: Boolean,
        val error: UiText?,
        val memoryMessage: UiText?
    ) {
        val success: Boolean get() = photo != null && error == null
    }

    private suspend fun rotateOnceLocked(
        scheduleNext: Boolean,
        forceFolderSync: Boolean,
        screens: Set<Screen>?
    ): RotationOutcome {
        val settings = settingsRepository.getCurrentSettings()
        val targets = Screen.entries.filter { it in settings.scheduledScreens && (screens == null || it in screens) }
        if (targets.isEmpty()) {
            return RotationOutcome(false, UiText.Resource(R.string.rotation_select_album_first))
        }

        val now = clock()
        val albumIds = targets.flatMap { settings.screen(it).albumIds }.distinct()
        syncFoldersIfDue(settings, albumIds, now, forceFolderSync)
        if (settings.onThisDayEnabled) {
            albumIds.forEach { runCatching { albumRepository.ensureCaptureDates(it) } }
        }

        val results = mutableListOf<ScreenResult>()
        for (screen in targets) {
            val shownElsewhere = results.firstOrNull { it.success }?.photo?.id
            results += rotateScreen(settings, screen, now, scheduleNext, shownElsewhere)
        }
        return combine(results)
    }

    private suspend fun syncFoldersIfDue(
        settings: RotationSettings,
        albumIds: List<Long>,
        now: Long,
        force: Boolean
    ) {
        // Throttle inline local folder sync to at most once every 10 minutes to protect battery.
        // Live ContentObserver, onResume, and LocalFolderSyncWorker handle immediate & periodic syncs.
        if (!settings.autoSyncLocalFolders) return
        if (!force && now - settings.lastFolderSyncAtMillis < FOLDER_SYNC_THROTTLE_MS) return
        var synced = false
        for (albumId in albumIds) {
            if (albumRepository.getFolders(albumId).isEmpty()) continue
            runCatching { albumRepository.syncLocalFolderAlbum(albumId) }
            synced = true
        }
        if (synced) settingsRepository.recordFolderSyncTimestamp(now)
    }

    private suspend fun rotateScreen(
        settings: RotationSettings,
        screen: Screen,
        now: Long,
        scheduleNext: Boolean,
        shownOnOtherScreen: Long?
    ): ScreenResult {
        val config = settings.screen(screen)
        val alsoLock = screen == Screen.HOME && settings.lockFollowsHome
        if (config.albumIds.isEmpty()) {
            return ScreenResult(screen, null, alsoLock, UiText.Resource(R.string.rotation_select_album_first), null)
        }

        // A screen can draw from several albums; their photos form one deck.
        val validPhotos = config.albumIds
            .flatMap { albumRepository.getPhotosInAlbum(it) }
            .distinctBy { it.id }
            // Linked-folder photos are read in place; whether they can still be read is only
            // known when they are opened, so an unreadable one is skipped below.
            .filter { it.isReference || File(it.localFilePath).exists() }
        if (validPhotos.isEmpty()) {
            return ScreenResult(screen, null, alsoLock, UiText.Resource(R.string.rotation_album_has_no_photos), null)
        }

        val draw = PhotoDraw(
            photos = validPhotos,
            queue = config.shuffleQueueIds,
            sequentialIndex = config.sequentialIndex,
            shuffle = settings.shuffleEnabled,
            onScreenNow = setOfNotNull(settings.currentHomePhotoId, settings.currentLockPhotoId),
            today = CaptureDates.dayKeyOf(now),
            onThisDay = settings.onThisDayEnabled
        )
        val avoid = setOfNotNull(config.currentPhotoId, shownOnOtherScreen).toMutableSet()
        // After *Previous*, the photos stepped back from come first, in the order they were shown.
        val photosById = validPhotos.associateBy { it.id }
        val replay = ArrayDeque(config.upcomingPhotoIds.mapNotNull { photosById[it] })
        fun nextPhoto() = replay.removeFirstOrNull() ?: draw.next(avoid)
        var photo = nextPhoto()

        suspend fun apply(candidate: PhotoEntity) = applyToScreen(candidate, settings, screen)
        var res = apply(photo)
        // A photo that cannot be read (deleted from its folder, access revoked) is skipped in
        // favour of the next one instead of failing the rotation.
        var attempts = 1
        while (res.exceptionOrNull() is PhotoUnreadableException && attempts < minOf(MAX_UNREADABLE_SKIPS, validPhotos.size)) {
            avoid += photo.id
            photo = nextPhoto()
            res = apply(photo)
            attempts++
        }
        if (res.isFailure) return ScreenResult(screen, photo, alsoLock, res.errorText(failureText(screen, alsoLock)), null)

        albumRepository.markPhotoShown(photo.id, now)
        settingsRepository.recordScreenRotation(
            screen = screen,
            photoId = photo.id,
            rotatedAtMillis = now,
            nextRotationAtMillis = if (scheduleNext && settings.isRotationEnabled) now + config.intervalMillis else 0L,
            remainingShuffleQueue = draw.remainingQueue,
            nextSequentialIndex = draw.sequentialIndex,
            alsoLock = alsoLock
        )
        return ScreenResult(screen, photo, alsoLock, null, draw.memoryMessage(photo))
    }

    /** Sets [photo] on [screen] with that screen's look (and on the lock screen when it follows home). */
    private suspend fun applyToScreen(photo: PhotoEntity, settings: RotationSettings, screen: Screen): Result<Unit> {
        val config = settings.screen(screen)
        return wallpaperApplier.applyPhoto(
            photo = photo,
            flags = when {
                screen == Screen.LOCK -> WallpaperManager.FLAG_LOCK
                settings.lockFollowsHome -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                else -> WallpaperManager.FLAG_SYSTEM
            },
            scaleMode = config.scaleMode,
            systemThemeMode = settings.systemThemeMode,
            dimAmount = config.dimAmount,
            fillAmount = config.fillAmount
        )
    }

    @StringRes
    private fun failureText(screen: Screen, alsoLock: Boolean): Int = when {
        alsoLock -> R.string.rotation_failed_wallpaper
        screen == Screen.HOME -> R.string.rotation_failed_home
        else -> R.string.rotation_failed_lock
    }

    private suspend fun showPreviousLocked(screen: Screen, scheduleNext: Boolean): RotationOutcome {
        val settings = settingsRepository.getCurrentSettings()
        val config = settings.screen(screen)
        val alsoLock = screen == Screen.HOME && settings.lockFollowsHome
        var attempts = 0
        for (id in config.pastPhotoIds.asReversed()) {
            if (id == config.currentPhotoId) continue
            val photo = albumRepository.getPhotoById(id) ?: continue
            val res = applyToScreen(photo, settings, screen)
            if (res.exceptionOrNull() is PhotoUnreadableException) {
                if (++attempts >= MAX_UNREADABLE_SKIPS) break
                continue
            }
            if (res.isFailure) return RotationOutcome(false, res.errorText(failureText(screen, alsoLock)))

            val now = clock()
            albumRepository.markPhotoShown(photo.id, now)
            settingsRepository.recordScreenRotation(
                screen = screen,
                photoId = photo.id,
                rotatedAtMillis = now,
                nextRotationAtMillis = if (scheduleNext && settings.isRotationEnabled) now + config.intervalMillis else 0L,
                remainingShuffleQueue = config.shuffleQueueIds,
                nextSequentialIndex = config.sequentialIndex,
                alsoLock = alsoLock,
                steppedBack = true
            )
            return combine(listOf(ScreenResult(screen, photo, alsoLock, null, null)))
        }
        return RotationOutcome(false, UiText.Resource(R.string.rotation_no_previous_photo))
    }

    private fun combine(results: List<ScreenResult>): RotationOutcome {
        val home = results.firstOrNull { it.screen == Screen.HOME }
        val lock = results.firstOrNull { it.screen == Screen.LOCK }
        val homePhoto = home?.takeIf { it.success }?.photo
        val lockPhoto = lock?.takeIf { it.success }?.photo ?: home?.takeIf { it.success && it.alsoLock }?.photo
        val succeeded = results.filter { it.success }

        if (succeeded.isEmpty()) {
            val error = if (results.size > 1) {
                results.first().error?.takeIf { it is UiText.Dynamic } ?: UiText.Resource(R.string.rotation_failed_wallpapers)
            } else {
                results.first().error ?: UiText.Resource(R.string.rotation_failed_wallpaper)
            }
            return RotationOutcome(false, error)
        }

        val memory = succeeded.firstNotNullOfOrNull { it.memoryMessage }
        val message = when {
            home != null && lock != null && !home.success -> UiText.Resource(R.string.rotation_updated_lock_home_failed)
            home != null && lock != null && !lock.success -> UiText.Resource(R.string.rotation_updated_home_lock_failed)
            memory != null -> memory
            home != null && lock != null -> UiText.Resource(R.string.rotation_updated_both_distinct)
            home != null && home.alsoLock -> UiText.Resource(R.string.rotation_updated_both)
            home != null -> UiText.Resource(R.string.rotation_updated_home_only)
            else -> UiText.Resource(R.string.rotation_updated_lock_only)
        }
        return RotationOutcome(true, message, homePhoto = homePhoto, lockPhoto = lockPhoto)
    }

    private suspend fun applySpecificPhotoLocked(photo: PhotoEntity, screens: Set<Screen>?): RotationOutcome {
        val settings = settingsRepository.getCurrentSettings()
        val managed = buildSet {
            if (settings.homeEnabled) add(Screen.HOME)
            if (settings.lockMode != LockMode.OFF || !settings.homeEnabled) add(Screen.LOCK)
        }
        val targets = screens ?: managed
        val home = Screen.HOME in targets
        val lock = Screen.LOCK in targets
        // One call for both screens when they share a look, so the system crops and themes once.
        val together = home && lock && (settings.lockFollowsHome || screens == null && settings.lockMode != LockMode.OWN)

        val now = clock()
        var homeOk = false
        var lockOk = false
        var error: UiText? = null

        suspend fun apply(flags: Int, config: ScreenSettings): Boolean {
            val res = wallpaperApplier.applyPhoto(
                photo = photo,
                flags = flags,
                scaleMode = config.scaleMode,
                systemThemeMode = settings.systemThemeMode,
                dimAmount = config.dimAmount,
                fillAmount = config.fillAmount
            )
            if (res.isFailure && error == null) error = res.errorText(R.string.rotation_failed_apply_photo)
            return res.isSuccess
        }

        if (together) {
            homeOk = apply(WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK, settings.home)
            lockOk = homeOk
        } else {
            if (home) homeOk = apply(WallpaperManager.FLAG_SYSTEM, settings.home)
            if (lock) lockOk = apply(WallpaperManager.FLAG_LOCK, if (settings.lockMode == LockMode.OWN) settings.lock else settings.home)
        }
        if (!homeOk && !lockOk) {
            return RotationOutcome(false, error ?: UiText.Resource(R.string.rotation_failed_apply_photo))
        }

        albumRepository.markPhotoShown(photo.id, now)
        if (homeOk) {
            settingsRepository.recordScreenRotation(
                screen = Screen.HOME,
                photoId = photo.id,
                rotatedAtMillis = now,
                nextRotationAtMillis = if (settings.isRotationEnabled && Screen.HOME in settings.scheduledScreens) now + settings.home.intervalMillis else 0L,
                remainingShuffleQueue = settings.shuffleQueueIds.filter { it != photo.id },
                nextSequentialIndex = settings.sequentialIndex,
                alsoLock = lockOk && together
            )
        }
        if (lockOk && !together) {
            settingsRepository.recordScreenRotation(
                screen = Screen.LOCK,
                photoId = photo.id,
                rotatedAtMillis = now,
                nextRotationAtMillis = if (settings.isRotationEnabled && Screen.LOCK in settings.scheduledScreens) now + settings.lock.intervalMillis else 0L,
                remainingShuffleQueue = settings.lockShuffleQueueIds.filter { it != photo.id },
                nextSequentialIndex = settings.lockSequentialIndex
            )
        }
        val appliedMsg = when {
            homeOk && lockOk -> R.string.rotation_applied_both
            homeOk -> R.string.rotation_applied_home
            else -> R.string.rotation_applied_lock
        }
        return RotationOutcome(
            true,
            UiText.Resource(appliedMsg),
            homePhoto = photo.takeIf { homeOk },
            lockPhoto = photo.takeIf { lockOk }
        )
    }

    private fun Result<*>.errorText(@StringRes fallback: Int): UiText =
        exceptionOrNull()?.localizedMessage?.let { UiText.Dynamic(it) } ?: UiText.Resource(fallback)

    companion object {
        private const val FOLDER_SYNC_THROTTLE_MS = 10L * 60L * 1000L

        /** How many unreadable photos one rotation skips before giving up. */
        private const val MAX_UNREADABLE_SKIPS = 5
    }
}

/**
 * Draws photos for one screen from its album: each On This Day memory once on its day, then the
 * shuffle deck (or the album in order when shuffle is off). Photos added since the deck was dealt
 * are woven in.
 */
internal class PhotoDraw(
    private val photos: List<PhotoEntity>,
    queue: List<Long>,
    sequentialIndex: Int,
    private val shuffle: Boolean,
    onScreenNow: Set<Long>,
    private val today: Int,
    onThisDay: Boolean
) {
    private val photoMap = photos.associateBy { it.id }

    var remainingQueue: List<Long>
        private set
    var sequentialIndex: Int = sequentialIndex
        private set

    /**
     * Memories still to be shown today. One that was already shown today is left to the normal
     * rotation: an album with a single memory would otherwise show that photo all day long.
     */
    private val memories: List<PhotoEntity> = if (onThisDay) {
        photos.filter { photo ->
            photo.captureDate?.let { CaptureDates.isAnniversary(it, today) } == true &&
                CaptureDates.dayKeyOf(photo.lastShownAt) != today
        }.shuffled()
    } else {
        emptyList()
    }
    private var memoriesDrawn = 0

    init {
        val existing = queue.filter { it in photoMap }
        val newlyDiscovered = if (existing.isNotEmpty()) {
            val queued = existing.toSet()
            photos.filter { it.id !in queued && it.playCount == 0 && it.id !in onScreenNow }.map { it.id }
        } else {
            emptyList()
        }
        remainingQueue = if (newlyDiscovered.isNotEmpty()) (existing + newlyDiscovered).shuffled() else existing
    }

    fun next(avoid: Set<Long>): PhotoEntity {
        // Unreadable memories must not use up every attempt of a rotation, or the screen never changes.
        val memory = if (memoriesDrawn < MAX_MEMORY_DRAWS) memories.firstOrNull { it.id !in avoid } else null
        if (memory != null) {
            memoriesDrawn++
            // Shown now, so it does not come up again in this round of the deck.
            if (shuffle) {
                dealIfEmpty()
                remainingQueue = remainingQueue - memory.id
            }
            return memory
        }

        if (!shuffle) {
            val idx = sequentialIndex % photos.size
            sequentialIndex = (idx + 1) % photos.size
            return photos[idx]
        }

        dealIfEmpty()
        // Skip a photo that is already showing, when there is anything else left to show.
        val pick = remainingQueue.firstOrNull { it !in avoid } ?: remainingQueue.first()
        remainingQueue = remainingQueue - pick
        return photoMap[pick] ?: photos.first()
    }

    private fun dealIfEmpty() {
        if (remainingQueue.isEmpty()) remainingQueue = photos.map { it.id }.shuffled()
    }

    /** Names the memory being shown instead of the generic message, e.g. "On this day, 3 years ago". */
    fun memoryMessage(photo: PhotoEntity): UiText? {
        val date = photo.captureDate
        if (memories.isEmpty() || date == null || photo !in memories) return null
        val years = CaptureDates.yearsAgo(date, today)
        return UiText.Plural(R.plurals.rotation_on_this_day, years, years)
    }

    private companion object {
        /** How many memories one rotation tries before it goes on with the normal deck. */
        const val MAX_MEMORY_DRAWS = 3
    }
}
