package io.github.snvishna.frameshift.data.work

import android.content.Context
import android.net.Uri
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.snvishna.frameshift.FrameShiftApplication
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.storage.StoreOutcome
import io.github.snvishna.frameshift.ui.share.ShareStaging
import java.io.File
import java.util.UUID

/**
 * Adds photos shared from another app (see [io.github.snvishna.frameshift.ui.share.ShareActivity])
 * to an album. The activity has already copied the shared bytes to a staging batch, because share
 * grants end with the activity; this stores each one through
 * [PhotoStore][io.github.snvishna.frameshift.data.storage.PhotoStore] (which skips photos the album
 * already has), then deletes the batch.
 */
class ShareImportWorker(
    appContext: Context,
    params: WorkerParameters
) : ImportWorker(appContext, params) {

    override val notificationId: Int = 4211
    override val notificationTitleRes: Int = R.string.notif_import_photos_title

    override suspend fun runImport(app: FrameShiftApplication): Result {
        val context = applicationContext
        val batch = inputData.getString(KEY_STAGING_DIR)?.let { ShareStaging.batchDir(context, it) }
        ShareStaging.deleteStale(context, keep = batch)
        if (batch == null || !batch.isDirectory) {
            return failure(context.getString(R.string.error_import_selection_unavailable))
        }
        val photos = ShareStaging.read(batch)
        if (photos.isEmpty()) {
            batch.deleteRecursively()
            return failure(context.getString(R.string.error_import_selection_unavailable))
        }

        val container = app.container
        val repository = container.albumRepository
        val (albumId, isNewAlbum) = resolveAlbum(app, batch)

        reportProgress(context.getString(R.string.progress_importing, 0, photos.size), 0, photos.size)
        val stored = mutableListOf<PhotoEntity>()
        val seenHashes = HashSet<String>()
        var duplicates = 0
        val start = System.currentTimeMillis()
        photos.forEachIndexed { index, photo ->
            when (val outcome = repository.photoStore.storeOwned(albumId, Uri.fromFile(photo.file), photo.displayName, start + index)) {
                is StoreOutcome.Stored -> {
                    val hash = outcome.photo.contentHash
                    if (hash == null || seenHashes.add(hash)) {
                        stored += outcome.photo
                    } else {
                        // The same photo twice in one share is kept once.
                        duplicates++
                        repository.photoStore.deleteOwnedFile(outcome.photo.localFilePath)
                    }
                }
                is StoreOutcome.Duplicate -> duplicates++
                StoreOutcome.Failed -> Unit
            }
            reportProgress(
                context.resources.getQuantityString(R.plurals.progress_caching_photos, photos.size, index + 1, photos.size),
                index + 1,
                photos.size
            )
        }

        if (stored.isEmpty() && duplicates == 0) {
            // Nothing was readable: do not leave an empty new album behind.
            if (isNewAlbum) repository.deleteAlbum(albumId)
            batch.deleteRecursively()
            return failure(context.getString(R.string.error_import_selection_unavailable))
        }
        repository.addStoredPhotos(albumId, stored)
        val settings = container.settingsRepository
        settings.setActiveAlbumIfNone(albumId)
        settings.recordShareAlbum(albumId)
        container.storageBudget.enforce()
        batch.deleteRecursively()

        return Result.success(
            workDataOf(
                ImportWork.KEY_ALBUM_ID to albumId,
                ImportWork.KEY_IMPORTED_COUNT to stored.size,
                ImportWork.KEY_TOTAL_COUNT to photos.size,
                KEY_DUPLICATE_COUNT to duplicates
            )
        )
    }

    /**
     * The chosen album (and whether it is new), or a new one (also when the chosen album was deleted meanwhile). A new
     * album's id is written to the batch so a retried run adds to it instead of making another.
     */
    private suspend fun resolveAlbum(app: FrameShiftApplication, batch: File): Pair<Long, Boolean> {
        val repository = app.container.albumRepository
        val target = inputData.getLong(ImportWork.KEY_TARGET_ALBUM_ID, ImportWork.NO_ALBUM)
        if (target > 0L && repository.getAlbumById(target) != null) return target to false
        val idFile = File(batch, ShareStaging.ALBUM_ID_FILE)
        idFile.takeIf { it.isFile }?.readText()?.trim()?.toLongOrNull()
            ?.takeIf { repository.getAlbumById(it) != null }
            ?.let { return it to true }
        val name = inputData.getString(ImportWork.KEY_ALBUM_NAME)
            ?: applicationContext.getString(R.string.share_default_album_name)
        val created = repository.createAlbum(name, AlbumSourceType.CLOUD_PHOTO_PICKER)
        idFile.writeText(created.toString())
        return created to true
    }

    companion object {
        /** Unique work name: shares queue behind each other. */
        const val WORK_NAME = "import_share"
        const val KEY_STAGING_DIR = "staging_dir"
        const val KEY_DUPLICATE_COUNT = "duplicate_count"

        /**
         * Queues the import of a staged batch into [targetAlbumId], or into a new album named
         * [albumName] when [targetAlbumId] is null. For an existing album pass its name too: it is
         * used if the album is deleted before the import runs.
         */
        fun enqueue(context: Context, batch: File, targetAlbumId: Long?, albumName: String): UUID {
            val request = OneTimeWorkRequestBuilder<ShareImportWorker>()
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setInputData(
                    workDataOf(
                        KEY_STAGING_DIR to batch.name,
                        ImportWork.KEY_TARGET_ALBUM_ID to (targetAlbumId ?: ImportWork.NO_ALBUM),
                        ImportWork.KEY_ALBUM_NAME to albumName
                    )
                )
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(WORK_NAME, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
            return request.id
        }
    }
}
