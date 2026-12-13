package com.example.wallpaper

import android.app.WallpaperManager
import com.example.data.local.AlbumSourceType
import com.example.data.local.PhotoEntity
import com.example.data.preferences.SettingsRepository
import com.example.data.preferences.WallpaperTarget
import com.example.data.repository.AlbumRepository
import java.io.File

data class RotationOutcome(
    val success: Boolean,
    val message: String,
    val homePhoto: PhotoEntity? = null,
    val lockPhoto: PhotoEntity? = null
)

class WallpaperRotator(
    private val albumRepository: AlbumRepository,
    private val settingsRepository: SettingsRepository,
    private val wallpaperApplier: WallpaperApplier
) {

    suspend fun rotateOnce(
        scheduleNext: Boolean = true,
        forceFolderSync: Boolean = false
    ): RotationOutcome {
        val settings = settingsRepository.getCurrentSettings()
        val albumId = settings.activeAlbumId
            ?: return RotationOutcome(false, "Select an album before shuffling wallpapers.")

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

        val validPhotos = albumRepository.getPhotosInAlbum(albumId)
            .filter { File(it.localFilePath).exists() }

        if (validPhotos.isEmpty()) {
            return RotationOutcome(false, "Active album has no cached photos yet.")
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

        fun drawNextPhoto(avoidId: Long?): PhotoEntity {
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
                if (res.isFailure) return RotationOutcome(false, res.exceptionOrNull()?.localizedMessage ?: "Failed to update home wallpaper.")
                albumRepository.markPhotoShown(photo.id, now)
                settingsRepository.recordRotationResult(
                    homePhotoId = photo.id,
                    lockPhotoId = settings.currentLockPhotoId,
                    rotatedAtMillis = now,
                    nextRotationAtMillis = nextAt,
                    remainingShuffleQueue = workingQueue,
                    nextSequentialIndex = workingSeqIndex
                )
                RotationOutcome(true, "Updated Home screen only", homePhoto = photo)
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
                if (res.isFailure) return RotationOutcome(false, res.exceptionOrNull()?.localizedMessage ?: "Failed to update lock screen.")
                albumRepository.markPhotoShown(photo.id, now)
                settingsRepository.recordRotationResult(
                    homePhotoId = settings.currentHomePhotoId,
                    lockPhotoId = photo.id,
                    rotatedAtMillis = now,
                    nextRotationAtMillis = nextAt,
                    remainingShuffleQueue = workingQueue,
                    nextSequentialIndex = workingSeqIndex
                )
                RotationOutcome(true, "Updated Lock screen only", lockPhoto = photo)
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
                if (res.isFailure) return RotationOutcome(false, res.exceptionOrNull()?.localizedMessage ?: "Failed to update wallpaper.")
                albumRepository.markPhotoShown(photo.id, now)
                settingsRepository.recordRotationResult(
                    homePhotoId = photo.id,
                    lockPhotoId = photo.id,
                    rotatedAtMillis = now,
                    nextRotationAtMillis = nextAt,
                    remainingShuffleQueue = workingQueue,
                    nextSequentialIndex = workingSeqIndex
                )
                RotationOutcome(true, "Updated Home & Lock screen", homePhoto = photo, lockPhoto = photo)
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
                    return RotationOutcome(false, homeRes.exceptionOrNull()?.localizedMessage ?: "Failed to update wallpapers.")
                }
                albumRepository.markPhotoShown(homePhoto.id, now)
                if (lockPhoto.id != homePhoto.id) albumRepository.markPhotoShown(lockPhoto.id, now)
                settingsRepository.recordRotationResult(
                    homePhotoId = homePhoto.id,
                    lockPhotoId = lockPhoto.id,
                    rotatedAtMillis = now,
                    nextRotationAtMillis = nextAt,
                    remainingShuffleQueue = workingQueue,
                    nextSequentialIndex = workingSeqIndex
                )
                RotationOutcome(true, "Updated Home & Lock with distinct photos", homePhoto = homePhoto, lockPhoto = lockPhoto)
            }
        }
    }

    suspend fun applySpecificPhoto(photo: PhotoEntity): RotationOutcome {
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
            return RotationOutcome(false, res.exceptionOrNull()?.localizedMessage ?: "Failed to apply photo.")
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
        val targetMsg = when (settings.wallpaperTarget) {
            WallpaperTarget.HOME -> "Home screen"
            WallpaperTarget.LOCK -> "Lock screen"
            else -> "Home & Lock screen"
        }
        return RotationOutcome(true, "Applied to $targetMsg", homePhoto = photo, lockPhoto = photo)
    }

    companion object {
        private const val FOLDER_SYNC_THROTTLE_MS = 10L * 60L * 1000L
    }
}
