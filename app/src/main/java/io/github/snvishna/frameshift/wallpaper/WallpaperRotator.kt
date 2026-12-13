package io.github.snvishna.frameshift.wallpaper

import android.app.WallpaperManager
import androidx.annotation.StringRes
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.UiText
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.photos.CaptureDates
import io.github.snvishna.frameshift.data.preferences.SettingsRepository
import io.github.snvishna.frameshift.data.preferences.WallpaperTarget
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
    private val todayKey: () -> Int = { CaptureDates.todayKey() }
) {

    /**
     * Rotations can be requested concurrently by the foreground timer, WorkManager, the in-app
     * "Shuffle now" button and the notification action. Each one reads the shuffle deck, draws from
     * it and writes it back, so they must not interleave or photos repeat and counters are lost.
     */
    private val rotationMutex = Mutex()

    suspend fun rotateOnce(
        scheduleNext: Boolean = true,
        forceFolderSync: Boolean = false
    ): RotationOutcome = rotationMutex.withLock {
        rotateOnceLocked(scheduleNext, forceFolderSync)
    }

    suspend fun applySpecificPhoto(photo: PhotoEntity): RotationOutcome = rotationMutex.withLock {
        applySpecificPhotoLocked(photo)
    }

    private suspend fun rotateOnceLocked(
        scheduleNext: Boolean,
        forceFolderSync: Boolean
    ): RotationOutcome {
        val settings = settingsRepository.getCurrentSettings()
        val albumId = settings.activeAlbumId
            ?: return RotationOutcome(false, UiText.Resource(R.string.rotation_select_album_first))

        val now = System.currentTimeMillis()

        // Throttle inline local folder sync to at most once every 10 minutes to protect battery.
        // Live ContentObserver, onResume, and LocalFolderSyncWorker handle immediate & periodic syncs.
        val album = albumRepository.getAlbumById(albumId)
        val shouldSyncFolder = settings.autoSyncLocalFolders &&
            album?.sourceType == AlbumSourceType.LOCAL_FOLDER_SYNC.name &&
            !album.localTreeUri.isNullOrBlank() &&
            (forceFolderSync || (now - settings.lastFolderSyncAtMillis) >= FOLDER_SYNC_THROTTLE_MS)

        if (shouldSyncFolder) {
            runCatching {
                albumRepository.syncLocalFolderAlbum(albumId)
                settingsRepository.recordFolderSyncTimestamp(now)
            }
        }

        if (settings.onThisDayEnabled) {
            runCatching { albumRepository.ensureCaptureDates(albumId) }
        }

        val validPhotos = albumRepository.getPhotosInAlbum(albumId)
            .filter { File(it.localFilePath).exists() }

        if (validPhotos.isEmpty()) {
            return RotationOutcome(false, UiText.Resource(R.string.rotation_album_has_no_photos))
        }

        val photoMap = validPhotos.associateBy { it.id }
        val validIds = validPhotos.map { it.id }

        // Keep existing shuffle queue AND weave any newly synced photos into it automatically
        val existingQueue = settings.shuffleQueueIds.filter { it in photoMap }
        val newlyDiscoveredIds = if (existingQueue.isNotEmpty()) {
            val shownOrQueued = existingQueue.toSet()
            validPhotos
                .filter { it.id !in shownOrQueued && it.playCount == 0 && it.id != settings.currentHomePhotoId && it.id != settings.currentLockPhotoId }
                .map { it.id }
        } else {
            emptyList()
        }

        var workingQueue = if (newlyDiscoveredIds.isNotEmpty()) {
            (existingQueue + newlyDiscoveredIds).shuffled()
        } else {
            existingQueue
        }
        var workingSeqIndex = settings.sequentialIndex

        // On This Day: on a photo's anniversary, its memories take over the rotation for the day,
        // least recently shown first. The regular shuffle deck is left untouched, so normal
        // rotation picks up where it left off tomorrow.
        val today = todayKey()
        val memories = if (settings.onThisDayEnabled) {
            validPhotos.filter { photo -> photo.captureDate?.let { CaptureDates.isAnniversary(it, today) } == true }
        } else {
            emptyList()
        }

        fun drawNextPhoto(avoidId: Long?): PhotoEntity {
            if (memories.isNotEmpty()) {
                return memories
                    .filter { it.id != avoidId }
                    .ifEmpty { memories }
                    .minWith(compareBy<PhotoEntity>({ it.lastShownAt }, { it.id }))
            }

            if (!settings.shuffleEnabled) {
                val idx = workingSeqIndex % validPhotos.size
                workingSeqIndex = (idx + 1) % validPhotos.size
                return validPhotos[idx]
            }

            if (workingQueue.isEmpty()) {
                val fresh = validIds.shuffled().toMutableList()
                if (fresh.size > 1 && avoidId != null && fresh.first() == avoidId) {
                    val swapIdx = fresh.lastIndex
                    val first = fresh[0]
                    fresh[0] = fresh[swapIdx]
                    fresh[swapIdx] = first
                }
                workingQueue = fresh
            }

            val nextId = workingQueue.first()
            workingQueue = workingQueue.drop(1)
            return photoMap[nextId] ?: validPhotos.first()
        }

        val nextAt = if (scheduleNext && settings.isRotationEnabled) now + settings.intervalMillis else 0L

        /** Names the memory being shown instead of the generic message, e.g. "On this day, 3 years ago". */
        fun messageFor(photo: PhotoEntity, default: UiText): UiText {
            val date = photo.captureDate
            if (memories.isEmpty() || date == null) return default
            val years = CaptureDates.yearsAgo(date, today)
            return UiText.Plural(R.plurals.rotation_on_this_day, years, years)
        }

        return when (settings.wallpaperTarget) {
            WallpaperTarget.HOME -> {
                val photo = drawNextPhoto(settings.currentHomePhotoId)
                val res = wallpaperApplier.applyPhotoFile(
                    filePath = photo.localFilePath,
                    flags = WallpaperManager.FLAG_SYSTEM,
                    scaleMode = settings.scaleMode,
                    systemThemeMode = settings.systemThemeMode,
                    dimAmount = settings.dimAmount
                )
                if (res.isFailure) return RotationOutcome(false, res.errorText(R.string.rotation_failed_home))
                albumRepository.markPhotoShown(photo.id, now)
                settingsRepository.recordRotationResult(
                    homePhotoId = photo.id,
                    lockPhotoId = settings.currentLockPhotoId,
                    rotatedAtMillis = now,
                    nextRotationAtMillis = nextAt,
                    remainingShuffleQueue = workingQueue,
                    nextSequentialIndex = workingSeqIndex
                )
                RotationOutcome(true, messageFor(photo, UiText.Resource(R.string.rotation_updated_home_only)), homePhoto = photo)
            }

            WallpaperTarget.LOCK -> {
                val photo = drawNextPhoto(settings.currentLockPhotoId)
                val res = wallpaperApplier.applyPhotoFile(
                    filePath = photo.localFilePath,
                    flags = WallpaperManager.FLAG_LOCK,
                    scaleMode = settings.scaleMode,
                    systemThemeMode = settings.systemThemeMode,
                    dimAmount = settings.dimAmount
                )
                if (res.isFailure) return RotationOutcome(false, res.errorText(R.string.rotation_failed_lock))
                albumRepository.markPhotoShown(photo.id, now)
                settingsRepository.recordRotationResult(
                    homePhotoId = settings.currentHomePhotoId,
                    lockPhotoId = photo.id,
                    rotatedAtMillis = now,
                    nextRotationAtMillis = nextAt,
                    remainingShuffleQueue = workingQueue,
                    nextSequentialIndex = workingSeqIndex
                )
                RotationOutcome(true, messageFor(photo, UiText.Resource(R.string.rotation_updated_lock_only)), lockPhoto = photo)
            }

            WallpaperTarget.BOTH -> {
                val photo = drawNextPhoto(settings.currentHomePhotoId)
                val flags = WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                val res = wallpaperApplier.applyPhotoFile(
                    filePath = photo.localFilePath,
                    flags = flags,
                    scaleMode = settings.scaleMode,
                    systemThemeMode = settings.systemThemeMode,
                    dimAmount = settings.dimAmount
                )
                if (res.isFailure) return RotationOutcome(false, res.errorText(R.string.rotation_failed_wallpaper))
                albumRepository.markPhotoShown(photo.id, now)
                settingsRepository.recordRotationResult(
                    homePhotoId = photo.id,
                    lockPhotoId = photo.id,
                    rotatedAtMillis = now,
                    nextRotationAtMillis = nextAt,
                    remainingShuffleQueue = workingQueue,
                    nextSequentialIndex = workingSeqIndex
                )
                RotationOutcome(true, messageFor(photo, UiText.Resource(R.string.rotation_updated_both)), homePhoto = photo, lockPhoto = photo)
            }

            WallpaperTarget.INDEPENDENT_BOTH -> {
                val homePhoto = drawNextPhoto(settings.currentHomePhotoId)
                val lockPhoto = if (validPhotos.size > 1) drawNextPhoto(homePhoto.id) else homePhoto

                val homeRes = wallpaperApplier.applyPhotoFile(
                    filePath = homePhoto.localFilePath,
                    flags = WallpaperManager.FLAG_SYSTEM,
                    scaleMode = settings.scaleMode,
                    systemThemeMode = settings.systemThemeMode,
                    dimAmount = settings.dimAmount
                )
                val lockRes = wallpaperApplier.applyPhotoFile(
                    filePath = lockPhoto.localFilePath,
                    flags = WallpaperManager.FLAG_LOCK,
                    scaleMode = settings.scaleMode,
                    systemThemeMode = settings.systemThemeMode,
                    dimAmount = settings.dimAmount
                )
                if (homeRes.isFailure && lockRes.isFailure) {
                    return RotationOutcome(false, homeRes.errorText(R.string.rotation_failed_wallpapers))
                }
                // Only record the screens that were actually updated, so the preview never claims a
                // photo is showing on a screen where applying it failed.
                if (homeRes.isSuccess) albumRepository.markPhotoShown(homePhoto.id, now)
                if (lockRes.isSuccess && lockPhoto.id != homePhoto.id) albumRepository.markPhotoShown(lockPhoto.id, now)
                settingsRepository.recordRotationResult(
                    homePhotoId = if (homeRes.isSuccess) homePhoto.id else settings.currentHomePhotoId,
                    lockPhotoId = if (lockRes.isSuccess) lockPhoto.id else settings.currentLockPhotoId,
                    rotatedAtMillis = now,
                    nextRotationAtMillis = nextAt,
                    remainingShuffleQueue = workingQueue,
                    nextSequentialIndex = workingSeqIndex
                )
                val message = when {
                    homeRes.isFailure -> UiText.Resource(R.string.rotation_updated_lock_home_failed)
                    lockRes.isFailure -> UiText.Resource(R.string.rotation_updated_home_lock_failed)
                    else -> messageFor(homePhoto, UiText.Resource(R.string.rotation_updated_both_distinct))
                }
                RotationOutcome(true, message, homePhoto = homePhoto, lockPhoto = lockPhoto)
            }
        }
    }

    private suspend fun applySpecificPhotoLocked(photo: PhotoEntity): RotationOutcome {
        val settings = settingsRepository.getCurrentSettings()
        val flags = when (settings.wallpaperTarget) {
            WallpaperTarget.HOME -> WallpaperManager.FLAG_SYSTEM
            WallpaperTarget.LOCK -> WallpaperManager.FLAG_LOCK
            WallpaperTarget.BOTH, WallpaperTarget.INDEPENDENT_BOTH ->
                WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
        }

        val res = wallpaperApplier.applyPhotoFile(
            filePath = photo.localFilePath,
            flags = flags,
            scaleMode = settings.scaleMode,
            systemThemeMode = settings.systemThemeMode,
            dimAmount = settings.dimAmount
        )
        if (res.isFailure) {
            return RotationOutcome(false, res.errorText(R.string.rotation_failed_apply_photo))
        }

        val now = System.currentTimeMillis()
        val nextAt = if (settings.isRotationEnabled) now + settings.intervalMillis else 0L
        albumRepository.markPhotoShown(photo.id, now)
        settingsRepository.recordRotationResult(
            homePhotoId = if (flags and WallpaperManager.FLAG_SYSTEM != 0) photo.id else settings.currentHomePhotoId,
            lockPhotoId = if (flags and WallpaperManager.FLAG_LOCK != 0) photo.id else settings.currentLockPhotoId,
            rotatedAtMillis = now,
            nextRotationAtMillis = nextAt,
            remainingShuffleQueue = settings.shuffleQueueIds.filter { it != photo.id },
            nextSequentialIndex = settings.sequentialIndex
        )
        val appliedMsg = when (settings.wallpaperTarget) {
            WallpaperTarget.HOME -> R.string.rotation_applied_home
            WallpaperTarget.LOCK -> R.string.rotation_applied_lock
            else -> R.string.rotation_applied_both
        }
        return RotationOutcome(true, UiText.Resource(appliedMsg), homePhoto = photo, lockPhoto = photo)
    }

    private fun Result<*>.errorText(@StringRes fallback: Int): UiText =
        exceptionOrNull()?.localizedMessage?.let { UiText.Dynamic(it) } ?: UiText.Resource(fallback)

    companion object {
        private const val FOLDER_SYNC_THROTTLE_MS = 10L * 60L * 1000L
    }
}
