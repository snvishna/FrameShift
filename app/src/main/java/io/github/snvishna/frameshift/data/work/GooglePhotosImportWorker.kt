package io.github.snvishna.frameshift.data.work

import android.content.Context
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.snvishna.frameshift.FrameShiftApplication
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.photos.PickerSessionResponse
import io.github.snvishna.frameshift.data.photos.PollingConfig
import io.github.snvishna.frameshift.data.repository.PickerSessionProgress

/**
 * Polls a Google Photos Picker API session until the user finishes picking (they are in a Custom
 * Tab meanwhile, so FrameShift is in the background) and downloads the selection.
 */
class GooglePhotosImportWorker(
    appContext: Context,
    params: WorkerParameters
) : ImportWorker(appContext, params) {

    override val notificationId: Int = 4201
    override val notificationTitleRes: Int = R.string.notif_import_google_title

    override suspend fun runImport(app: FrameShiftApplication): Result {
        val accessToken = inputData.getString(ImportWork.KEY_ACCESS_TOKEN)
        val sessionId = inputData.getString(ImportWork.KEY_SESSION_ID)
        if (accessToken.isNullOrBlank() || sessionId.isNullOrBlank()) {
            return failure(applicationContext.getString(R.string.error_google_session_missing))
        }
        val pickerUri = inputData.getString(ImportWork.KEY_PICKER_URI).orEmpty()
        val targetAlbumId = inputData.getLong(ImportWork.KEY_TARGET_ALBUM_ID, ImportWork.NO_ALBUM)
            .takeIf { it > 0L }
        val albumName = inputData.getString(ImportWork.KEY_ALBUM_NAME) ?: applicationContext.getString(R.string.default_album_name_google)
        val session = PickerSessionResponse(
            id = sessionId,
            pickerUri = pickerUri,
            pollingConfig = PollingConfig(pollInterval = inputData.getString(ImportWork.KEY_POLL_INTERVAL))
        )

        reportProgress(
            text = applicationContext.getString(R.string.progress_waiting_google_selection),
            extra = workDataOf(
                ImportWork.KEY_PHASE to ImportWork.PHASE_AWAITING_SELECTION,
                ImportWork.KEY_SESSION_ID to sessionId,
                ImportWork.KEY_PICKER_URI to pickerUri
            )
        )

        val result = app.container.albumRepository.pollAndImportPickerSession(
            accessToken = accessToken,
            session = session,
            targetAlbumId = targetAlbumId,
            newAlbumName = albumName,
            onProgress = { progress ->
                if (progress is PickerSessionProgress.DownloadingPhotos) {
                    reportProgress(
                        text = applicationContext.resources.getQuantityString(R.plurals.progress_downloading_photos, progress.total, progress.completed, progress.total),
                        done = progress.completed,
                        total = progress.total,
                        extra = workDataOf(ImportWork.KEY_PHASE to ImportWork.PHASE_DOWNLOADING)
                    )
                }
            }
        )

        return result.fold(
            onSuccess = { (albumId, count) ->
                app.container.settingsRepository.setActiveAlbumIfNone(albumId)
                Result.success(
                    workDataOf(ImportWork.KEY_ALBUM_ID to albumId, ImportWork.KEY_IMPORTED_COUNT to count)
                )
            },
            onFailure = { err -> failure(err.localizedMessage ?: applicationContext.getString(R.string.snackbar_google_import_failed)) }
        )
    }
}
