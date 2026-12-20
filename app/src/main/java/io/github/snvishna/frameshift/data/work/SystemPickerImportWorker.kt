package io.github.snvishna.frameshift.data.work

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.snvishna.frameshift.FrameShiftApplication
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.repository.AlbumRepository
import kotlinx.coroutines.CancellationException
import java.io.File

/**
 * Copies photos chosen in the Android photo picker into app storage. The ViewModel only enqueues
 * this after taking persistable read access to every URI (so they remain readable without the
 * activity); the grants are released again once the copy has finished.
 */
class SystemPickerImportWorker(
    appContext: Context,
    params: WorkerParameters
) : ImportWorker(appContext, params) {

    override val notificationId: Int = 4202
    override val notificationTitleRes: Int = R.string.notif_import_photos_title

    override suspend fun runImport(app: FrameShiftApplication): Result {
        val listFile = inputData.getString(ImportWork.KEY_URI_LIST_FILE)
            ?.let { File(ImportWork.pendingImportsDir(applicationContext), File(it).name) }
        if (listFile == null || !listFile.isFile) {
            return failure(applicationContext.getString(R.string.error_import_selection_unavailable))
        }
        val uris = listFile.readLines().filter { it.isNotBlank() }.map { it.toUri() }
        val targetAlbumId = inputData.getLong(ImportWork.KEY_TARGET_ALBUM_ID, ImportWork.NO_ALBUM)
            .takeIf { it > 0L }
        val albumName = inputData.getString(ImportWork.KEY_ALBUM_NAME) ?: applicationContext.getString(R.string.default_album_name_selection)
        val repository = app.container.albumRepository

        reportProgress(applicationContext.getString(R.string.progress_importing, 0, uris.size), 0, uris.size)
        val imported = try {
            repository.importFromSystemPhotoPicker(
                targetAlbumId = targetAlbumId,
                newAlbumName = albumName,
                uris = uris,
                onProgress = { done, total -> reportProgress(applicationContext.resources.getQuantityString(R.plurals.progress_caching_photos, total, done, total), done, total) }
            )
        } catch (e: CancellationException) {
            // Keep the grants and URI list: WorkManager may run this request again after a stop.
            throw e
        } catch (e: Exception) {
            cleanUp(repository, uris, listFile)
            return failure(applicationContext.getString(R.string.snackbar_import_failed, e.localizedMessage.orEmpty()))
        }
        cleanUp(repository, uris, listFile)

        val (albumId, count) = imported
        app.container.settingsRepository.setActiveAlbumIfNone(albumId)
        app.container.storageBudget.enforce()
        return Result.success(
            workDataOf(ImportWork.KEY_ALBUM_ID to albumId, ImportWork.KEY_IMPORTED_COUNT to count)
        )
    }

    private fun cleanUp(repository: AlbumRepository, uris: List<Uri>, listFile: File) {
        repository.releasePersistableReadAccess(uris)
        listFile.delete()
    }
}
