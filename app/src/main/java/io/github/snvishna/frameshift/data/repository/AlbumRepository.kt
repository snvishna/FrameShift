package io.github.snvishna.frameshift.data.repository

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.UiText
import io.github.snvishna.frameshift.data.local.AlbumDao
import io.github.snvishna.frameshift.data.local.AlbumEntity
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.photos.CaptureDates
import io.github.snvishna.frameshift.data.photos.GooglePhotosApiFactory
import io.github.snvishna.frameshift.data.photos.GooglePhotosPickerApi
import io.github.snvishna.frameshift.data.photos.PickedMediaItem
import io.github.snvishna.frameshift.data.photos.PickerSessionResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID

sealed class PickerSessionProgress {
    data object Idle : PickerSessionProgress()
    data object CreatingSession : PickerSessionProgress()
    data class AwaitingUserSelection(val sessionId: String, val pickerUri: String) : PickerSessionProgress()
    data class DownloadingPhotos(val completed: Int, val total: Int) : PickerSessionProgress()
    data class Completed(val albumId: Long, val importedCount: Int) : PickerSessionProgress()
    data class Failed(val message: UiText) : PickerSessionProgress()
}

data class LocalFolderSyncResult(
    val albumId: Long,
    val addedCount: Int,
    val removedCount: Int,
    val totalCount: Int
)

class AlbumRepository(
    private val context: Context,
    private val albumDao: AlbumDao,
    private val pickerApi: GooglePhotosPickerApi,
    private val okHttpClient: OkHttpClient
) {
    private val albumsRootDir: File
        get() = File(context.filesDir, "albums").apply { mkdirs() }

    /**
     * Folder syncs are triggered from several places (ContentObserver, app resume, the periodic
     * worker and the rotator). Without serialization two syncs can both see a new file as "not yet
     * imported" and insert it twice.
     */
    private val folderSyncMutex = Mutex()

    fun observeAlbumsWithCount(): Flow<List<AlbumWithCount>> = albumDao.observeAlbumsWithCount()

    fun observeAlbum(albumId: Long): Flow<AlbumEntity?> = albumDao.observeAlbumById(albumId)

    fun observePhotosInAlbum(albumId: Long): Flow<List<PhotoEntity>> = albumDao.observePhotosInAlbum(albumId)

    fun observePhoto(photoId: Long): Flow<PhotoEntity?> = albumDao.observePhotoById(photoId)

    suspend fun getAlbumById(albumId: Long): AlbumEntity? = albumDao.getAlbumById(albumId)

    suspend fun getPhotosInAlbum(albumId: Long): List<PhotoEntity> = albumDao.getPhotosInAlbum(albumId)

    suspend fun getPhotoById(photoId: Long): PhotoEntity? = albumDao.getPhotoById(photoId)

    suspend fun markPhotoShown(photoId: Long, timestamp: Long = System.currentTimeMillis()) {
        albumDao.markPhotoShown(photoId, timestamp)
    }

    /**
     * Reads the capture date of every photo in [albumId] that has not been scanned yet. Each photo
     * is scanned once (only its EXIF header is read), so after the first call this is a single query.
     */
    suspend fun ensureCaptureDates(albumId: Long) = withContext(Dispatchers.IO) {
        val todayKey = CaptureDates.todayKey()
        albumDao.getPhotosMissingCaptureDate(albumId).forEach { photo ->
            val date = CaptureDates.read(File(photo.localFilePath), photo.fileName, todayKey)
            albumDao.setCaptureDate(photo.id, date)
        }
    }

    suspend fun createAlbum(
        name: String,
        sourceType: AlbumSourceType,
        localTreeUri: String? = null
    ): Long {
        val cleanName = name.trim().ifBlank { context.getString(R.string.default_album_name_generic) }
        return albumDao.insertAlbum(
            AlbumEntity(
                name = cleanName,
                sourceType = sourceType.name,
                localTreeUri = localTreeUri,
                createdAt = System.currentTimeMillis(),
                lastSyncedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun renameAlbum(albumId: Long, newName: String) {
        val clean = newName.trim()
        if (clean.isNotEmpty()) {
            albumDao.renameAlbum(albumId, clean)
        }
    }

    suspend fun deleteAlbum(albumId: Long) = withContext(Dispatchers.IO) {
        val photos = albumDao.getPhotosInAlbum(albumId)
        albumDao.deleteAlbumById(albumId)
        photos.forEach { deleteConfinedFile(it.localFilePath) }
        val albumDir = resolveAlbumDir(albumId)
        if (albumDir != null && albumDir.exists()) {
            albumDir.deleteRecursively()
        }
    }

    suspend fun removePhoto(photo: PhotoEntity) = withContext(Dispatchers.IO) {
        albumDao.deletePhotoById(photo.id)
        deleteConfinedFile(photo.localFilePath)
        val remaining = albumDao.getPhotosInAlbum(photo.albumId)
        albumDao.updateAlbumCover(photo.albumId, remaining.firstOrNull()?.localFilePath)
    }

    /**
     * Links a local phone folder chosen via Storage Access Framework (OpenDocumentTree)
     * with persistable read permission and performs an initial sync of its images.
     */
    suspend fun linkAndSyncLocalFolder(
        treeUri: Uri,
        customAlbumName: String?,
        existingAlbumId: Long? = null,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<LocalFolderSyncResult> = withContext(Dispatchers.IO) {
        try {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            // Re-linking a folder that is already linked (e.g. a repeated tap) syncs that album
            // instead of creating a duplicate.
            val alreadyLinkedId = if (existingAlbumId == null) {
                albumDao.getLocalSyncedAlbums().firstOrNull { it.localTreeUri == treeUri.toString() }?.id
            } else {
                null
            }
            val albumId = if (alreadyLinkedId != null) {
                alreadyLinkedId
            } else if (existingAlbumId != null) {
                albumDao.attachLocalTreeUri(
                    albumId = existingAlbumId,
                    treeUri = treeUri.toString(),
                    timestamp = System.currentTimeMillis()
                )
                existingAlbumId
            } else {
                val inferredName = customAlbumName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: extractFolderNameFromTreeUri(treeUri)
                    ?: context.getString(R.string.default_album_name_local_folder)

                createAlbum(
                    name = inferredName,
                    sourceType = AlbumSourceType.LOCAL_FOLDER_SYNC,
                    localTreeUri = treeUri.toString()
                )
            }
            syncLocalFolderAlbum(albumId, onProgress)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(context.getString(R.string.error_link_local_folder, e.localizedMessage.toString())))
        }
    }

    /**
     * Silently syncs every linked local phone folder album so newly saved pictures
     * automatically enter the rotation shuffle.
     */
    suspend fun syncAllLocalFolders(): Int = withContext(Dispatchers.IO) {
        val syncedAlbums = albumDao.getLocalSyncedAlbums()
        var totalAdded = 0
        syncedAlbums.forEach { album ->
            syncLocalFolderAlbum(album.id).onSuccess { res ->
                totalAdded += res.addedCount
            }
        }
        totalAdded
    }

    /**
     * Incrementally syncs a linked local phone folder album: adds newly placed photos
     * (including in immediate subfolders) and cleans up photos deleted from the source folder.
     */
    suspend fun syncLocalFolderAlbum(
        albumId: Long,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Result<LocalFolderSyncResult> = folderSyncMutex.withLock {
        syncLocalFolderAlbumLocked(albumId, onProgress)
    }

    private suspend fun syncLocalFolderAlbumLocked(
        albumId: Long,
        onProgress: (Int, Int) -> Unit
    ): Result<LocalFolderSyncResult> = withContext(Dispatchers.IO) {
        val album = albumDao.getAlbumById(albumId)
            ?: return@withContext Result.failure(IllegalStateException(context.getString(R.string.error_album_not_found)))
        val treeUriString = album.localTreeUri
            ?: return@withContext Result.failure(IllegalStateException(context.getString(R.string.error_album_not_linked_to_folder)))
        val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull()
            ?: return@withContext Result.failure(IllegalStateException(context.getString(R.string.error_invalid_folder_reference)))

        val albumDir = resolveAlbumDir(albumId)
            ?: return@withContext Result.failure(IllegalStateException(context.getString(R.string.error_invalid_cache_directory)))

        val discoveredDocs = queryImagesInDocumentTree(treeUri)
            ?: return@withContext Result.failure(
                IllegalStateException(context.getString(R.string.error_folder_access_expired))
            )

        val existingPhotos = albumDao.getPhotosInAlbum(albumId)
        val existingByDocId = existingPhotos
            .filter { !it.remoteMediaId.isNullOrBlank() }
            .associateBy { it.remoteMediaId!! }

        val activeDocIds = discoveredDocs.map { it.docId }.toSet()

        // Remove cached items whose source files were deleted from the phone folder
        var removedCount = 0
        existingPhotos.forEach { photo ->
            val docId = photo.remoteMediaId
            if (!docId.isNullOrBlank() && docId !in activeDocIds) {
                albumDao.deletePhotoById(photo.id)
                deleteConfinedFile(photo.localFilePath)
                removedCount++
            }
        }

        // Import newly added images from the phone folder
        val newDocs = discoveredDocs.filter { it.docId !in existingByDocId }
        val insertedEntities = mutableListOf<PhotoEntity>()
        newDocs.forEachIndexed { idx, doc ->
            val savedFile = copyUriToAlbumDir(doc.documentUri, albumDir)
            if (savedFile != null) {
                insertedEntities.add(
                    PhotoEntity(
                        albumId = albumId,
                        localFilePath = savedFile.absolutePath,
                        fileName = doc.displayName,
                        remoteMediaId = doc.docId,
                        addedAt = System.currentTimeMillis() + idx
                    )
                )
            }
            onProgress(idx + 1, newDocs.size)
        }

        if (insertedEntities.isNotEmpty()) {
            albumDao.insertPhotos(insertedEntities)
        }

        val finalPhotos = albumDao.getPhotosInAlbum(albumId)
        albumDao.updateAlbumSync(
            albumId = albumId,
            timestamp = System.currentTimeMillis(),
            coverPath = finalPhotos.firstOrNull()?.localFilePath
        )

        Result.success(
            LocalFolderSyncResult(
                albumId = albumId,
                addedCount = insertedEntities.size,
                removedCount = removedCount,
                totalCount = finalPhotos.size
            )
        )
    }

    private data class LocalDocImage(
        val docId: String,
        val displayName: String,
        val documentUri: Uri
    )

    private fun queryImagesInDocumentTree(treeUri: Uri): List<LocalDocImage>? {
        val results = mutableListOf<LocalDocImage>()
        val subDirs = mutableListOf<String>()
        return try {
            val rootDocId = DocumentsContract.getTreeDocumentId(treeUri)
            scanDirectoryNode(treeUri, rootDocId, results, subDirs)
            // Scan immediate subfolders as well (e.g., Pictures/Trips) up to 500 images total
            for (subDocId in subDirs) {
                if (results.size >= 500) break
                scanDirectoryNode(treeUri, subDocId, results, null)
            }
            results
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    private fun scanDirectoryNode(
        treeUri: Uri,
        parentDocId: String,
        results: MutableList<LocalDocImage>,
        subDirsOut: MutableList<String>?
    ) {
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )
        context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
            val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)

            while (cursor.moveToNext() && results.size < 500) {
                val docId = if (idCol >= 0) cursor.getString(idCol) else continue
                val mime = if (mimeCol >= 0) cursor.getString(mimeCol).orEmpty() else ""
                val name = if (nameCol >= 0) cursor.getString(nameCol).orEmpty() else "photo.jpg"
                if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                    if (subDirsOut != null && !name.startsWith(".")) {
                        subDirsOut.add(docId)
                    }
                } else if (mime.startsWith("image/")) {
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    results.add(LocalDocImage(docId = docId, displayName = name, documentUri = docUri))
                }
            }
        }
    }

    private fun extractFolderNameFromTreeUri(treeUri: Uri): String? {
        return runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            docId.substringAfterLast('/').substringAfterLast(':').takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    /**
     * Takes persistable read access to [uris] so they stay readable after the activity that
     * received them is gone (e.g. from a background import worker). All-or-nothing: if any URI
     * cannot be persisted, grants taken so far are released and `false` is returned.
     */
    fun takePersistableReadAccess(uris: List<Uri>): Boolean {
        val taken = mutableListOf<Uri>()
        for (uri in uris) {
            val ok = runCatching {
                context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }.isSuccess
            if (!ok) {
                releasePersistableReadAccess(taken)
                return false
            }
            taken.add(uri)
        }
        return true
    }

    /** Releases grants taken with [takePersistableReadAccess] (the per-app grant count is capped). */
    fun releasePersistableReadAccess(uris: List<Uri>) {
        uris.forEach { uri ->
            runCatching {
                context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    /**
     * Imports photos selected via the zero-permission Android Cloud Photo Picker
     * (which includes both Google Photos albums and local device albums) into app-private storage.
     */
    suspend fun importFromSystemPhotoPicker(
        targetAlbumId: Long?,
        newAlbumName: String,
        uris: List<Uri>,
        onProgress: (Int, Int) -> Unit = { _, _ -> }
    ): Pair<Long, Int> = withContext(Dispatchers.IO) {
        if (uris.isEmpty()) return@withContext Pair(targetAlbumId ?: -1L, 0)

        val albumId = targetAlbumId ?: createAlbum(newAlbumName, AlbumSourceType.CLOUD_PHOTO_PICKER)
        val albumDir = resolveAlbumDir(albumId) ?: throw IllegalStateException("Invalid album directory")
        val insertedEntities = mutableListOf<PhotoEntity>()

        uris.forEachIndexed { index, uri ->
            val savedFile = copyUriToAlbumDir(uri, albumDir)
            if (savedFile != null) {
                val displayName = queryFileName(uri) ?: savedFile.name
                insertedEntities.add(
                    PhotoEntity(
                        albumId = albumId,
                        localFilePath = savedFile.absolutePath,
                        fileName = displayName,
                        addedAt = System.currentTimeMillis() + index
                    )
                )
            }
            onProgress(index + 1, uris.size)
        }

        if (insertedEntities.isNotEmpty()) {
            albumDao.insertPhotos(insertedEntities)
            albumDao.updateAlbumSync(
                albumId = albumId,
                timestamp = System.currentTimeMillis(),
                coverPath = insertedEntities.first().localFilePath
            )
        }
        Pair(albumId, insertedEntities.size)
    }

    /**
     * Creates a Google Photos Picker API session using the user's OAuth access token.
     */
    suspend fun createGooglePhotosPickerSession(accessToken: String): Result<PickerSessionResponse> =
        withContext(Dispatchers.IO) {
            try {
                val response = pickerApi.createSession(bearerToken = "Bearer $accessToken")
                val body = response.body()
                if (response.isSuccessful && body != null) {
                    if (!GooglePhotosApiFactory.isTrustedPickerUri(body.pickerUri)) {
                        return@withContext Result.failure(
                            SecurityException(context.getString(R.string.error_untrusted_picker_url))
                        )
                    }
                    Result.success(body)
                } else {
                    val code = response.code()
                    val msg = when (code) {
                        401 -> context.getString(R.string.error_google_session_expired_reconnect)
                        403 -> context.getString(R.string.error_google_picker_api_disabled)
                        else -> context.getString(R.string.error_google_api_http, code)
                    }
                    Result.failure(IllegalStateException(msg))
                }
            } catch (e: Exception) {
                Result.failure(IllegalStateException(context.getString(R.string.error_google_network, e.localizedMessage.toString())))
            }
        }

    /**
     * Polls a Google Photos Picker API session until the user finishes choosing their album/photos,
     * then downloads the selected images into local storage before temporary baseUrls expire.
     */
    suspend fun pollAndImportPickerSession(
        accessToken: String,
        session: PickerSessionResponse,
        targetAlbumId: Long?,
        newAlbumName: String,
        onProgress: (PickerSessionProgress) -> Unit
    ): Result<Pair<Long, Int>> = withContext(Dispatchers.IO) {
        val bearer = "Bearer $accessToken"
        val pollDelayMs = GooglePhotosApiFactory.parseDurationSeconds(
            session.pollingConfig?.pollInterval,
            defaultSeconds = 4L
        ) * 1000L

        val deadline = System.currentTimeMillis() + 5L * 60L * 1000L
        var isReady = session.mediaItemsSet

        while (!isReady && System.currentTimeMillis() < deadline) {
            delay(pollDelayMs)
            val statusResp = runCatching { pickerApi.getSession(bearer, session.id) }.getOrNull()
            if (statusResp?.isSuccessful == true) {
                isReady = statusResp.body()?.mediaItemsSet == true
            } else if (statusResp != null && statusResp.code() in listOf(401, 404, 410)) {
                return@withContext Result.failure(IllegalStateException(context.getString(R.string.error_google_picker_session_expired)))
            }
        }

        if (!isReady) {
            return@withContext Result.failure(IllegalStateException(context.getString(R.string.error_google_selection_timeout)))
        }

        val allPickedPhotos = mutableListOf<PickedMediaItem>()
        var pageToken: String? = null
        do {
            val pageResp = try {
                pickerApi.listMediaItems(
                    bearerToken = bearer,
                    sessionId = session.id,
                    pageSize = 100,
                    pageToken = pageToken
                )
            } catch (e: IOException) {
                return@withContext Result.failure(
                    IllegalStateException(context.getString(R.string.error_google_fetch_network), e)
                )
            }
            if (!pageResp.isSuccessful) {
                return@withContext Result.failure(
                    IllegalStateException(context.getString(R.string.error_google_fetch_http, pageResp.code()))
                )
            }
            val body = pageResp.body()
            val items = body?.mediaItems.orEmpty().filter { item ->
                val mime = item.mediaFile?.mimeType.orEmpty()
                item.type != "VIDEO" && (mime.isBlank() || mime.startsWith("image/"))
            }
            allPickedPhotos.addAll(items)
            pageToken = body?.nextPageToken?.takeIf { it.isNotBlank() }
        } while (pageToken != null && allPickedPhotos.size < 500)

        if (allPickedPhotos.isEmpty()) {
            runCatching { pickerApi.deleteSession(bearer, session.id) }
            return@withContext Result.failure(IllegalStateException(context.getString(R.string.error_no_images_selected)))
        }

        val albumId = targetAlbumId ?: createAlbum(newAlbumName, AlbumSourceType.GOOGLE_PHOTOS_API)
        val albumDir = resolveAlbumDir(albumId) ?: return@withContext Result.failure(
            IllegalStateException(context.getString(R.string.error_prepare_album_storage))
        )

        val existingRemoteIds = albumDao.getPhotosInAlbum(albumId)
            .mapNotNull { it.remoteMediaId }
            .toSet()

        val savedEntities = mutableListOf<PhotoEntity>()
        allPickedPhotos.forEachIndexed { idx, item ->
            onProgress(PickerSessionProgress.DownloadingPhotos(idx + 1, allPickedPhotos.size))
            if (item.id in existingRemoteIds) return@forEachIndexed
            val baseUrl = item.mediaFile?.baseUrl
            if (GooglePhotosApiFactory.isTrustedMediaDownloadUrl(baseUrl)) {
                val downloadUrl = "${baseUrl}=w1440-h3120"
                val file = downloadPhotoBytes(downloadUrl, bearer, albumDir)
                if (file != null) {
                    savedEntities.add(
                        PhotoEntity(
                            albumId = albumId,
                            localFilePath = file.absolutePath,
                            fileName = item.mediaFile?.filename ?: "photo_${idx + 1}.jpg",
                            remoteMediaId = item.id,
                            addedAt = System.currentTimeMillis() + idx
                        )
                    )
                }
            }
        }

        runCatching { pickerApi.deleteSession(bearer, session.id) }

        if (savedEntities.isEmpty() && existingRemoteIds.isEmpty()) {
            return@withContext Result.failure(IllegalStateException(context.getString(R.string.error_google_download_failed)))
        }

        if (savedEntities.isNotEmpty()) {
            albumDao.insertPhotos(savedEntities)
        }
        val cover = savedEntities.firstOrNull()?.localFilePath
            ?: albumDao.getPhotosInAlbum(albumId).firstOrNull()?.localFilePath
        albumDao.updateAlbumSync(
            albumId = albumId,
            timestamp = System.currentTimeMillis(),
            coverPath = cover
        )

        Result.success(Pair(albumId, savedEntities.size))
    }

    private fun downloadPhotoBytes(url: String, bearer: String, albumDir: File): File? {
        if (!GooglePhotosApiFactory.isTrustedMediaDownloadUrl(url)) return null
        val request = Request.Builder()
            .url(url)
            .header("Authorization", bearer)
            .get()
            .build()

        return runCatching {
            okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val bodyStream = response.body?.byteStream() ?: return@use null
                val targetFile = File(albumDir, "gp_${UUID.randomUUID()}.jpg")
                if (!isPathConfined(targetFile, albumsRootDir)) return@use null
                FileOutputStream(targetFile).use { output ->
                    bodyStream.copyTo(output)
                }
                if (targetFile.length() > 0L) targetFile else {
                    targetFile.delete()
                    null
                }
            }
        }.getOrNull()
    }

    private fun copyUriToAlbumDir(uri: Uri, albumDir: File): File? {
        return runCatching {
            val targetFile = File(albumDir, "img_${UUID.randomUUID()}.jpg")
            if (!isPathConfined(targetFile, albumsRootDir)) return null
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(targetFile).use { output ->
                    input.copyTo(output)
                }
            } ?: return null
            if (targetFile.length() > 0L) targetFile else {
                targetFile.delete()
                null
            }
        }.getOrNull()
    }

    private fun queryFileName(uri: Uri): String? {
        return runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) cursor.getString(idx) else null
                } else null
            }
        }.getOrNull()
    }

    private fun resolveAlbumDir(albumId: Long): File? {
        if (albumId <= 0L) return null
        val dir = File(albumsRootDir, "album_$albumId")
        if (!isPathConfined(dir, albumsRootDir)) return null
        dir.mkdirs()
        return dir
    }

    private fun deleteConfinedFile(path: String) {
        val file = File(path)
        if (isPathConfined(file, albumsRootDir) && file.exists()) {
            file.delete()
        }
    }

    private fun isPathConfined(target: File, root: File): Boolean {
        val rootCanonical = root.canonicalPath
        val targetCanonical = target.canonicalPath
        return targetCanonical.startsWith(rootCanonical + File.separator)
    }
}
