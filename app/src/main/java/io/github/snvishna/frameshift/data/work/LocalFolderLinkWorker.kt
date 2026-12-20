package io.github.snvishna.frameshift.data.work

import android.content.Context
import androidx.core.net.toUri
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.snvishna.frameshift.FrameShiftApplication
import io.github.snvishna.frameshift.R

/**
 * Links a Storage Access Framework folder to an album and performs its initial sync. The
 * ViewModel takes the persistable tree permission before enqueueing, so the folder stays readable
 * from the background.
 */
class LocalFolderLinkWorker(
    appContext: Context,
    params: WorkerParameters
) : ImportWorker(appContext, params) {

    override val notificationId: Int = 4203
    override val notificationTitleRes: Int = R.string.notif_import_folder_title

    override suspend fun runImport(app: FrameShiftApplication): Result {
        val treeUri = inputData.getString(ImportWork.KEY_TREE_URI)?.toUri()
            ?: return failure(applicationContext.getString(R.string.snackbar_folder_link_failed))
        val existingAlbumId = inputData.getLong(ImportWork.KEY_TARGET_ALBUM_ID, ImportWork.NO_ALBUM)
            .takeIf { it > 0L }
        val customName = inputData.getString(ImportWork.KEY_ALBUM_NAME)

        reportProgress(applicationContext.getString(R.string.progress_scanning_folder))
        val result = app.container.albumRepository.linkAndSyncLocalFolder(
            treeUri = treeUri,
            customAlbumName = customName,
            existingAlbumId = existingAlbumId,
            onProgress = { done, total -> reportProgress(applicationContext.resources.getQuantityString(R.plurals.progress_syncing_local_photos, total, done, total), done, total) }
        )

        return result.fold(
            onSuccess = { sync ->
                val settingsRepository = app.container.settingsRepository
                settingsRepository.recordFolderSyncTimestamp(System.currentTimeMillis())
                if (settingsRepository.getCurrentSettings().autoSyncLocalFolders) {
                    app.container.rotationScheduler.ensurePeriodicLocalFolderSync()
                }
                settingsRepository.setActiveAlbumIfNone(sync.albumId)
                app.container.storageBudget.enforce()
                Result.success(
                    workDataOf(
                        ImportWork.KEY_ALBUM_ID to sync.albumId,
                        ImportWork.KEY_IMPORTED_COUNT to sync.addedCount,
                        ImportWork.KEY_TOTAL_COUNT to sync.totalCount
                    )
                )
            },
            onFailure = { err -> failure(err.localizedMessage ?: applicationContext.getString(R.string.snackbar_folder_link_failed)) }
        )
    }
}
