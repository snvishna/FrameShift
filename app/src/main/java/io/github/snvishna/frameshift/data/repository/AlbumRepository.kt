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
import io.github.snvishna.frameshift.data.local.AlbumFolderEntity
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.local.PhotoStorage
import io.github.snvishna.frameshift.data.photos.CaptureDates
import io.github.snvishna.frameshift.data.photos.pixelLocation
import io.github.snvishna.frameshift.data.storage.PhotoStore
import io.github.snvishna.frameshift.data.storage.StoreOutcome
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** What [AlbumRepository.movePhotos] did. */
data class MovePhotosResult(
    /** Photos now in the target album. */
    val movedCount: Int = 0,
    /** Photos the target album already had (same bytes): the moved copy was dropped, its star kept. */
    val mergedCount: Int = 0,
    /** Photos from a linked folder, which stay with the folder's album. */
    val folderPhotoCount: Int = 0
)

data class LocalFolderSyncResult(
    val albumId: Long,
    val addedCount: Int,
    val removedCount: Int,
    val totalCount: Int
)

class AlbumRepository(
    private val context: Context,
    private val albumDao: AlbumDao,
    /** Where imported photos are stored; the only path into app storage for owned copies. */
    val photoStore: PhotoStore = PhotoStore(context, albumDao)
) {
    private val albumsRootDir: File
        get() = File(context.filesDir, "albums").apply { mkdirs() }

    /**
     * Folder syncs are triggered from several places (ContentObserver, app resume, the periodic
     * worker and the rotator). Without serialization two syncs can both see a new file as "not yet
     * imported" and insert it twice.
     */
    private val folderSyncMutex = Mutex()

    /** One move at a time, so two moves of the same photo cannot both relocate its file. */
    private val moveMutex = Mutex()

    fun observeAlbumsWithCount(): Flow<List<AlbumWithCount>> = albumDao.observeAlbumsWithCount()

    fun observeAlbum(albumId: Long): Flow<AlbumEntity?> = albumDao.observeAlbumById(albumId)

    fun observePhotosInAlbum(albumId: Long): Flow<List<PhotoEntity>> = albumDao.observePhotosInAlbum(albumId)

    fun observePhoto(photoId: Long): Flow<PhotoEntity?> = albumDao.observePhotoById(photoId)

    fun observeFolders(albumId: Long): Flow<List<AlbumFolderEntity>> = albumDao.observeFolders(albumId)

    suspend fun getFolders(albumId: Long): List<AlbumFolderEntity> = albumDao.getFolders(albumId)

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
            // Linked-folder photos are read in place through the content resolver.
            val model: Any = photo.sourceUri
                ?.takeIf { photo.storage == PhotoStorage.REFERENCE.name && it.isNotBlank() }
                ?.let(Uri::parse)
                ?: File(photo.localFilePath)
            val date = CaptureDates.read(context, model, photo.fileName, todayKey)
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
        val folders = albumDao.getFolders(albumId)
        albumDao.deleteAlbumById(albumId)
        folders.forEach { releaseFolderAccessIfUnused(it.treeUri) }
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
        albumDao.updateAlbumCover(photo.albumId, remaining.firstOrNull()?.pixelLocation)
    }

    /**
     * Moves [photoIds] into [targetAlbumId]. Each stored photo's file moves into the target
     * album's folder (so deleting the old album later cannot take it along) and keeps its star,
     * capture date and the time it was added (its place in the storage limit's removal order).
     *
     * A photo the target album already holds (same bytes) is not duplicated: the moved row is
     * dropped and the copy in the target is starred if the moved one was. Photos from a linked
     * folder are left where they are: the folder's next sync would only bring them back.
     */
    suspend fun movePhotos(photoIds: Collection<Long>, targetAlbumId: Long): MovePhotosResult =
        moveMutex.withLock {
            withContext(Dispatchers.IO) {
                albumDao.getAlbumById(targetAlbumId) ?: return@withContext MovePhotosResult()
                val targetDir = photoStore.albumDir(targetAlbumId) ?: return@withContext MovePhotosResult()
                var moved = 0
                var merged = 0
                var folderPhotos = 0
                val vacatedPaths = HashMap<Long, MutableSet<String>>()

                for (id in photoIds.distinct()) {
                    val photo = albumDao.getPhotoById(id) ?: continue
                    if (photo.albumId == targetAlbumId) continue
                    if (photo.storage == PhotoStorage.REFERENCE.name) {
                        folderPhotos++
                        continue
                    }
                    val vacated = vacatedPaths.getOrPut(photo.albumId) { mutableSetOf() }
                    val existing = photo.contentHash?.let { albumDao.findPhotoByHash(targetAlbumId, it) }
                    if (existing != null) {
                        if (photo.isFavorite && !existing.isFavorite) albumDao.setFavorite(existing.id, true)
                        albumDao.deletePhotoById(photo.id)
                        photoStore.deleteOwnedFile(photo.localFilePath)
                        vacated += photo.localFilePath
                        merged++
                        continue
                    }
                    val newPath = relocateOwnedFile(photo.localFilePath, targetDir) ?: continue
                    if (albumDao.movePhoto(photo.id, targetAlbumId, newPath) == 0) {
                        // The row went away meanwhile (removed to free space): don't leave its file behind.
                        if (newPath != photo.localFilePath) photoStore.deleteOwnedFile(newPath)
                        continue
                    }
                    vacated += photo.localFilePath
                    moved++
                }

                // An album whose cover just left falls back to its first remaining photo.
                for ((albumId, paths) in vacatedPaths) {
                    val cover = albumDao.getAlbumById(albumId)?.coverFilePath ?: continue
                    if (cover !in paths) continue
                    albumDao.updateAlbumCover(albumId, albumDao.getPhotosInAlbum(albumId).firstOrNull()?.pixelLocation)
                }
                if (moved > 0 && albumDao.getAlbumById(targetAlbumId)?.coverFilePath == null) {
                    albumDao.updateAlbumCover(
                        targetAlbumId,
                        albumDao.getPhotosInAlbum(targetAlbumId).firstOrNull()?.pixelLocation
                    )
                }
                MovePhotosResult(movedCount = moved, mergedCount = merged, folderPhotoCount = folderPhotos)
            }
        }

    /**
     * Moves an owned file into [targetDir] and returns its new path. A file that is already gone
     * keeps its old path (the row still moves; the rotator skips unreadable photos). Returns
     * `null` when the file exists but could not be moved.
     */
    private fun relocateOwnedFile(path: String, targetDir: File): String? {
        val source = File(path)
        if (path.isBlank() || !source.exists()) return path
        if (!isPathConfined(source, albumsRootDir)) return null
        var target = File(targetDir, source.name)
        if (target.exists()) {
            target = File(targetDir, "img_${java.util.UUID.randomUUID()}.${source.extension.ifBlank { "jpg" }}")
        }
        if (!isPathConfined(target, albumsRootDir)) return null
        if (source.renameTo(target)) return target.absolutePath
        // renameTo can fail across mounts; copy, then remove the original.
        return runCatching {
            source.copyTo(target, overwrite = false)
            source.delete()
            target.absolutePath
        }.getOrElse {
            target.delete()
            null
        }
    }

    /**
     * Links a local phone folder chosen via Storage Access Framework (OpenDocumentTree)
     * with persistable read permission and performs an initial sync of its images.
     *
     * With [existingAlbumId] the folder joins that album: its photos are added next to the ones
     * already there (picked photos and other folders), so an album can gather several folders.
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
            // Linking a folder as a new album when it already has one (e.g. a repeated tap) syncs
            // that album instead of creating a duplicate.
            val alreadyLinkedId = if (existingAlbumId == null) {
                albumDao.getFoldersByTreeUri(treeUri.toString()).firstOrNull()?.albumId
            } else {
                null
            }
            val albumId = if (alreadyLinkedId != null) {
                alreadyLinkedId
            } else if (existingAlbumId != null) {
                albumDao.getAlbumById(existingAlbumId)
                    ?: return@withContext Result.failure(IllegalStateException(context.getString(R.string.error_album_not_found)))
                existingAlbumId
            } else {
                val inferredName = customAlbumName?.trim()?.takeIf { it.isNotEmpty() }
                    ?: extractFolderNameFromTreeUri(treeUri)
                    ?: context.getString(R.string.default_album_name_local_folder)

                createAlbum(name = inferredName, sourceType = AlbumSourceType.LOCAL_FOLDER_SYNC)
            }
            albumDao.insertFolder(AlbumFolderEntity(albumId = albumId, treeUri = treeUri.toString()))
            albumDao.markFolderSynced(albumId, System.currentTimeMillis())
            syncLocalFolderAlbum(albumId, onProgress)
        } catch (e: Exception) {
            Result.failure(IllegalStateException(context.getString(R.string.error_link_local_folder, e.localizedMessage.toString())))
        }
    }

    /**
     * Stops [treeUri] from feeding [albumId] and removes the photos that came from it. Picked
     * photos and photos from the album's other folders stay.
     */
    suspend fun unlinkFolder(albumId: Long, treeUri: String): Result<LocalFolderSyncResult> {
        albumDao.deleteFolder(albumId, treeUri)
        withContext(Dispatchers.IO) { releaseFolderAccessIfUnused(treeUri) }
        return syncLocalFolderAlbum(albumId)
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
     * Incrementally syncs an album with its phone folders: adds newly placed photos (including in
     * immediate subfolders) and cleans up photos deleted from the folders, or from folders that
     * were unlinked. Picked photos are never touched.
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
        albumDao.getAlbumById(albumId)
            ?: return@withContext Result.failure(IllegalStateException(context.getString(R.string.error_album_not_found)))
        val folders = albumDao.getFolders(albumId)

        // Scan every folder. One that cannot be read (access revoked, card removed) must not make
        // its photos disappear, so nothing is removed unless every folder was read.
        var anyFolderUnreadable = false
        val discoveredDocs = LinkedHashMap<String, LocalDocImage>()
        for (folder in folders) {
            val treeUri = runCatching { Uri.parse(folder.treeUri) }.getOrNull()
            val docs = treeUri?.let { queryImagesInDocumentTree(it) }
            if (docs == null) {
                anyFolderUnreadable = true
                continue
            }
            docs.forEach { discoveredDocs.putIfAbsent(it.docId, it) }
        }
        if (folders.isNotEmpty() && anyFolderUnreadable && discoveredDocs.isEmpty()) {
            return@withContext Result.failure(
                IllegalStateException(context.getString(R.string.error_folder_access_expired))
            )
        }

        val existingPhotos = albumDao.getPhotosInAlbum(albumId)
        val existingByDocId = existingPhotos
            .filter { !it.remoteMediaId.isNullOrBlank() }
            .associateBy { it.remoteMediaId!! }

        val activeDocIds = discoveredDocs.keys

        // Remove photos whose source files were deleted from the phone folders
        var removedCount = 0
        if (!anyFolderUnreadable) existingPhotos.forEach { photo ->
            val docId = photo.remoteMediaId
            if (!docId.isNullOrBlank() && docId !in activeDocIds) {
                albumDao.deletePhotoById(photo.id)
                deleteConfinedFile(photo.localFilePath)
                removedCount++
            }
        }

        // Add newly placed images. They are read in place from the folder (no copy, no app
        // storage), through the persisted tree grant.
        val newDocs = discoveredDocs.values.filter { it.docId !in existingByDocId }
        val now = System.currentTimeMillis()
        val insertedEntities = newDocs.mapIndexed { idx, doc ->
            PhotoEntity(
                albumId = albumId,
                localFilePath = "",
                fileName = doc.displayName,
                remoteMediaId = doc.docId,
                addedAt = now + idx,
                byteSize = 0L,
                storage = PhotoStorage.REFERENCE.name,
                sourceUri = doc.documentUri.toString()
            )
        }
        if (newDocs.isNotEmpty()) onProgress(newDocs.size, newDocs.size)

        if (insertedEntities.isNotEmpty()) {
            albumDao.insertPhotos(insertedEntities)
        }

        val finalPhotos = albumDao.getPhotosInAlbum(albumId)
        albumDao.updateAlbumSync(
            albumId = albumId,
            timestamp = System.currentTimeMillis(),
            coverPath = finalPhotos.firstOrNull()?.pixelLocation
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

    /**
     * Keeps picked [uris] readable after the activity that received them is gone, for a background
     * import. Android's photo picker offers persistable grants. Google Photos does not, and its
     * grants end with the activity, so those are granted again to FrameShift itself: such a grant
     * lasts until it is revoked or the phone restarts.
     *
     * Best effort: a photo that cannot be kept is still readable while the activity exists.
     */
    fun keepReadAccess(uris: List<Uri>) {
        if (takePersistableReadAccess(uris)) return
        uris.forEach { uri ->
            runCatching {
                context.grantUriPermission(context.packageName, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
    }

    /** Gives back the access taken by [keepReadAccess]. */
    fun releaseReadAccess(uris: List<Uri>) {
        releasePersistableReadAccess(uris)
        uris.forEach { uri ->
            runCatching { context.revokeUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        }
    }

    /** Gives back the persisted grant for a folder no album uses any more (the grant count is capped). */
    private suspend fun releaseFolderAccessIfUnused(treeUri: String) {
        if (albumDao.getFoldersByTreeUri(treeUri).isNotEmpty()) return
        runCatching { releasePersistableReadAccess(listOf(Uri.parse(treeUri))) }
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
        resolveAlbumDir(albumId) ?: throw IllegalStateException("Invalid album directory")
        val insertedEntities = mutableListOf<PhotoEntity>()
        val seenHashes = HashSet<String>()

        uris.forEachIndexed { index, uri ->
            val displayName = queryFileName(uri) ?: "photo.jpg"
            val outcome = photoStore.storeOwned(albumId, uri, displayName, System.currentTimeMillis() + index)
            if (outcome is StoreOutcome.Stored) {
                // The same photo picked twice in one selection is stored once.
                val hash = outcome.photo.contentHash
                if (hash == null || seenHashes.add(hash)) {
                    insertedEntities.add(outcome.photo)
                } else {
                    deleteConfinedFile(outcome.photo.localFilePath)
                }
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
        if (path.isBlank()) return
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

    // --- Stars and storage usage ------------------------------------------------------------------

    /** Stars (or unstars) a photo. Starred photos are never removed to stay under the storage limit. */
    suspend fun setFavorite(photoId: Long, favorite: Boolean) = albumDao.setFavorite(photoId, favorite)

    /** Bytes used by photos FrameShift keeps a copy of. */
    fun observeOwnedBytes(): Flow<Long> = albumDao.observeOwnedBytes()

    /** How many photos FrameShift keeps a copy of. */
    fun observeOwnedCount(): Flow<Int> = albumDao.observeOwnedCount()

    fun observeFavoriteCount(): Flow<Int> = albumDao.observeFavoriteCount()

    /** Bytes used by starred photos FrameShift keeps a copy of. */
    fun observeFavoriteBytes(): Flow<Long> = albumDao.observeFavoriteBytes()

    // --- Share imports ---------------------------------------------------------------------------

    /**
     * Adds photos [PhotoStore.storeOwned] returned as [StoreOutcome.Stored] to [albumId] and makes
     * the first one the cover. Returns the new row ids.
     */
    suspend fun addStoredPhotos(albumId: Long, photos: List<PhotoEntity>): List<Long> {
        if (photos.isEmpty()) return emptyList()
        val ids = albumDao.insertPhotos(photos.map { it.copy(albumId = albumId) })
        albumDao.updateAlbumSync(albumId, System.currentTimeMillis(), photos.first().localFilePath)
        return ids
    }
}
