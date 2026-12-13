package io.github.snvishna.frameshift.data.work

import android.content.Context
import android.net.Uri
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.snvishna.frameshift.data.photos.PickerSessionResponse
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.util.UUID

/** Unique work names and input/output/progress keys shared by the import workers and the UI. */
object ImportWork {
    const val GOOGLE_PHOTOS_PICKER = "import_google_photos_picker"
    const val SYSTEM_PICKER = "import_system_picker"
    const val LOCAL_FOLDER = "import_local_folder"

    // Inputs
    const val KEY_ACCESS_TOKEN = "access_token"
    const val KEY_SESSION_ID = "session_id"
    const val KEY_PICKER_URI = "picker_uri"
    const val KEY_POLL_INTERVAL = "poll_interval"
    const val KEY_TARGET_ALBUM_ID = "target_album_id"
    const val KEY_ALBUM_NAME = "album_name"
    const val KEY_TREE_URI = "tree_uri"
    const val KEY_URI_LIST_FILE = "uri_list_file"

    // Progress
    const val KEY_PROGRESS_TEXT = "progress_text"
    const val KEY_PROGRESS_DONE = "progress_done"
    const val KEY_PROGRESS_TOTAL = "progress_total"
    const val KEY_PHASE = "phase"
    const val PHASE_AWAITING_SELECTION = "awaiting_selection"
    const val PHASE_DOWNLOADING = "downloading"

    // Outputs
    const val KEY_ALBUM_ID = "album_id"
    const val KEY_IMPORTED_COUNT = "imported_count"
    const val KEY_TOTAL_COUNT = "total_count"
    const val KEY_ERROR = "error"

    const val NO_ALBUM = -1L

    /** Directory for URI lists that are too large for WorkManager's 10 KB input [androidx.work.Data]. */
    fun pendingImportsDir(context: Context): File = File(context.noBackupFilesDir, "pending_imports")
}

/**
 * Enqueues and observes the import workers. Each import kind has a unique work name so a repeated
 * tap cannot start a second concurrent import of the same kind.
 */
class ImportWorkScheduler(private val context: Context) {

    private val workManager: WorkManager
        get() = WorkManager.getInstance(context)

    fun observe(uniqueWorkName: String): Flow<List<WorkInfo>> =
        workManager.getWorkInfosForUniqueWorkFlow(uniqueWorkName)

    /**
     * Polls the already-created picker [session] and downloads the selection in the background.
     * REPLACE: a new session supersedes an older one the user abandoned.
     */
    fun enqueueGooglePhotosImport(
        accessToken: String,
        session: PickerSessionResponse,
        targetAlbumId: Long?,
        newAlbumName: String
    ): UUID {
        // The OAuth access token is passed as input data, which WorkManager persists in its
        // app-private database until the work is pruned. Accepted trade-off: the token is
        // short-lived (~1 h), scoped to read-only picker access, and never leaves the app sandbox.
        // It must never be logged.
        val request = expeditedRequest<GooglePhotosImportWorker>(
            workDataOf(
                ImportWork.KEY_ACCESS_TOKEN to accessToken,
                ImportWork.KEY_SESSION_ID to session.id,
                ImportWork.KEY_PICKER_URI to session.pickerUri.orEmpty(),
                ImportWork.KEY_POLL_INTERVAL to session.pollingConfig?.pollInterval,
                ImportWork.KEY_TARGET_ALBUM_ID to (targetAlbumId ?: ImportWork.NO_ALBUM),
                ImportWork.KEY_ALBUM_NAME to newAlbumName
            )
        )
        workManager.enqueueUniqueWork(ImportWork.GOOGLE_PHOTOS_PICKER, ExistingWorkPolicy.REPLACE, request)
        return request.id
    }

    fun cancelGooglePhotosImport() {
        workManager.cancelUniqueWork(ImportWork.GOOGLE_PHOTOS_PICKER)
    }

    /**
     * Copies photo-picker [uris] in the background. The caller must already hold persistable read
     * access to every URI. Additional picks queue behind a running one (APPEND_OR_REPLACE).
     */
    fun enqueueSystemPickerImport(uris: List<Uri>, targetAlbumId: Long?, newAlbumName: String): UUID {
        val dir = ImportWork.pendingImportsDir(context).apply { mkdirs() }
        val listFile = File(dir, "${UUID.randomUUID()}.txt")
        listFile.writeText(uris.joinToString("\n") { it.toString() })
        val request = expeditedRequest<SystemPickerImportWorker>(
            workDataOf(
                ImportWork.KEY_URI_LIST_FILE to listFile.name,
                ImportWork.KEY_TARGET_ALBUM_ID to (targetAlbumId ?: ImportWork.NO_ALBUM),
                ImportWork.KEY_ALBUM_NAME to newAlbumName
            )
        )
        workManager.enqueueUniqueWork(ImportWork.SYSTEM_PICKER, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        return request.id
    }

    /**
     * Links and initially syncs a SAF folder in the background. The caller must already hold the
     * persistable tree permission. Re-linking the same folder reuses its album.
     */
    fun enqueueLocalFolderLink(treeUri: Uri, customAlbumName: String?, existingAlbumId: Long?): UUID {
        val request = expeditedRequest<LocalFolderLinkWorker>(
            workDataOf(
                ImportWork.KEY_TREE_URI to treeUri.toString(),
                ImportWork.KEY_ALBUM_NAME to customAlbumName,
                ImportWork.KEY_TARGET_ALBUM_ID to (existingAlbumId ?: ImportWork.NO_ALBUM)
            )
        )
        workManager.enqueueUniqueWork(ImportWork.LOCAL_FOLDER, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        return request.id
    }

    private inline fun <reified W : ImportWorker> expeditedRequest(input: Data): OneTimeWorkRequest =
        OneTimeWorkRequestBuilder<W>()
            .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            .setInputData(input)
            .build()
}
