package io.github.snvishna.frameshift.data.storage

import android.content.Context
import android.os.StatFs
import io.github.snvishna.frameshift.data.local.AlbumDao
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.photos.pixelLocation
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.STORAGE_LIMIT_AUTO
import io.github.snvishna.frameshift.data.preferences.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** What [StorageBudget.enforce] removed (or, from [StorageBudget.preview], would remove). */
data class EvictionReport(
    val removedCount: Int = 0,
    val freedBytes: Long = 0L,
    /** Starred photos alone use more than the limit, so it could not be met. */
    val overLimitByFavorites: Boolean = false,
    /** Ids of the photos removed (or that would be removed), oldest first. */
    val removedPhotoIds: List<Long> = emptyList()
) {
    val isEmpty: Boolean get() = removedCount == 0 && !overLimitByFavorites
}

/** Bytes in one storage-limit MB. Sizes are shown in SI units, as Android's Files app does. */
const val BYTES_PER_MB = 1_000_000L

/** Auto mode keeps at least this much of the phone free (or [AUTO_MIN_FREE_FRACTION], if larger). */
const val AUTO_MIN_FREE_BYTES = 1_000L * BYTES_PER_MB

/** Auto mode keeps at least this share of the phone's storage free. */
const val AUTO_MIN_FREE_FRACTION = 0.05

/**
 * Keeps the photos FrameShift owns a copy of under the user's storage limit. Run after every import
 * and when the limit is lowered.
 *
 * - Only [io.github.snvishna.frameshift.data.local.PhotoStorage.OWNED] photos count; photos read in
 *   place from a linked folder use no app storage and are never removed.
 * - Custom limit: removes owned, unstarred photos, oldest added first, until the owned bytes fit.
 * - Auto ([STORAGE_LIMIT_AUTO]): no fixed limit; only when the phone's free space drops below
 *   max(1 GB, 5% of total) does it remove the oldest photos until it is back above that.
 * - Starred photos and the photos on the home and lock screen right now are never removed. When
 *   starred photos alone exceed the limit, nothing is removed and [EvictionReport.overLimitByFavorites]
 *   is set, so the user can raise the limit or unstar some.
 */
open class StorageBudget(
    private val albumDao: AlbumDao,
    private val photoStore: PhotoStore,
    private val readSettings: suspend () -> RotationSettings,
    private val freeBytes: () -> Long,
    private val totalBytes: () -> Long,
    /** Told about every real removal (posts the "Made room" notification in the app). */
    private val onEvicted: (EvictionReport) -> Unit = {}
) {
    constructor(
        context: Context,
        albumDao: AlbumDao,
        photoStore: PhotoStore,
        settingsRepository: SettingsRepository,
        onEvicted: (EvictionReport) -> Unit = {}
    ) : this(
        albumDao = albumDao,
        photoStore = photoStore,
        readSettings = { settingsRepository.getCurrentSettings() },
        freeBytes = { statFs(context)?.availableBytes ?: -1L },
        totalBytes = { statFs(context)?.totalBytes ?: -1L },
        onEvicted = onEvicted
    )

    /** One enforcement at a time: imports finishing together must not remove photos twice. */
    private val mutex = Mutex()

    /**
     * Removes photos until the current limit is met. [notify] = false skips the "Made room"
     * notification (the caller tells the user itself, e.g. after they lowered the limit).
     */
    open suspend fun enforce(notify: Boolean = true): EvictionReport = mutex.withLock {
        withContext(Dispatchers.IO) {
            val settings = readSettings()
            val plan = plan(settings.storageLimitMb, settings)
            if (plan.photos.isEmpty()) return@withContext plan.report
            remove(plan.photos)
            if (notify) runCatching { onEvicted(plan.report) }
            plan.report
        }
    }

    /** What a limit of [limitMb] (or [STORAGE_LIMIT_AUTO]) would remove right now. Removes nothing. */
    open suspend fun preview(limitMb: Int): EvictionReport = mutex.withLock {
        withContext(Dispatchers.IO) { plan(limitMb, readSettings()).report }
    }

    private class Plan(val photos: List<PhotoEntity>, val report: EvictionReport)

    private suspend fun plan(limitMb: Int, settings: RotationSettings): Plan {
        val onScreen = setOfNotNull(settings.currentHomePhotoId, settings.currentLockPhotoId)
        val candidates = albumDao.getEvictionCandidates().filter { it.id !in onScreen }

        val bytesToFree: Long = if (limitMb > STORAGE_LIMIT_AUTO) {
            val limit = limitMb * BYTES_PER_MB
            val owned = albumDao.getOwnedPhotos()
            val ownedBytes = owned.sumOf { it.byteSize }
            if (ownedBytes <= limit) return Plan(emptyList(), EvictionReport())
            val favoriteBytes = owned.filter { it.isFavorite }.sumOf { it.byteSize }
            if (favoriteBytes > limit) {
                return Plan(emptyList(), EvictionReport(overLimitByFavorites = true))
            }
            ownedBytes - limit
        } else {
            val total = totalBytes()
            val free = freeBytes()
            // Unknown sizes (e.g. the volume could not be read): never remove photos on a guess.
            if (total <= 0L || free < 0L) return Plan(emptyList(), EvictionReport())
            autoFloorBytes(total) - free
        }
        if (bytesToFree <= 0L) return Plan(emptyList(), EvictionReport())

        val chosen = mutableListOf<PhotoEntity>()
        var freed = 0L
        for (photo in candidates) {
            if (freed >= bytesToFree) break
            chosen += photo
            freed += photo.byteSize
        }
        return Plan(
            chosen,
            EvictionReport(
                removedCount = chosen.size,
                freedBytes = freed,
                removedPhotoIds = chosen.map { it.id }
            )
        )
    }

    private suspend fun remove(photos: List<PhotoEntity>) {
        for (photo in photos) {
            albumDao.deletePhotoById(photo.id)
            // Kept on disk while another row (e.g. the same photo in another album) still uses it.
            photoStore.deleteOwnedFile(photo.localFilePath)
        }
        // An album whose cover was a removed photo falls back to its first remaining photo.
        for ((albumId, removed) in photos.groupBy { it.albumId }) {
            val album = albumDao.getAlbumById(albumId) ?: continue
            val cover = album.coverFilePath ?: continue
            if (removed.none { it.localFilePath == cover }) continue
            if (albumDao.countPhotosWithPath(cover) > 0) continue
            albumDao.updateAlbumCover(albumId, albumDao.getPhotosInAlbum(albumId).firstOrNull()?.pixelLocation)
        }
    }

    companion object {
        /** The free space Auto mode keeps: max(1 GB, 5% of [totalBytes]). */
        fun autoFloorBytes(totalBytes: Long): Long =
            maxOf(AUTO_MIN_FREE_BYTES, (totalBytes * AUTO_MIN_FREE_FRACTION).toLong())

        private fun statFs(context: Context): StatFs? = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
    }
}
