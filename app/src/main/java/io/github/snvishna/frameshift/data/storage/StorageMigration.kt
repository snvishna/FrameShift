package io.github.snvishna.frameshift.data.storage

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.net.toUri
import io.github.snvishna.frameshift.data.local.AlbumDao
import io.github.snvishna.frameshift.data.local.AlbumFolderEntity
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.local.PhotoStorage
import io.github.snvishna.frameshift.data.photos.CaptureDates
import io.github.snvishna.frameshift.data.photos.PhotoDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** What one [StorageMigration.run] did. */
data class StorageMigrationReport(
    /** Owned photos replaced by a screen-sized WebP. */
    val optimizedCount: Int = 0,
    /** Linked-folder copies replaced by reading the folder's file in place. */
    val referencedCount: Int = 0,
    val freedBytes: Long = 0L,
    /** False when it was stopped before every photo was visited. */
    val complete: Boolean = true
)

/**
 * Brings photos stored by earlier versions in line with how photos are stored now (see
 * docs/ARCHITECTURE.md §3.7), once per install:
 * - fills in the content hash, capture date, size and pixel dimensions of every owned photo,
 *   reading the capture date before anything is transcoded (WebP keeps no EXIF);
 * - photos that were copied from a linked folder are read in place from the folder again, and
 *   the copy is deleted (only when the folder can still read the file);
 * - other photos larger than the screen needs are transcoded to a screen-sized WebP, unless
 *   [keepOriginals][run] is on.
 *
 * Every step is saved per photo, so a run that is stopped picks up where it left off, and running
 * it again changes nothing.
 */
class StorageMigration(
    private val context: Context,
    private val albumDao: AlbumDao,
    private val photoStore: PhotoStore
) {

    suspend fun run(keepOriginals: Boolean, shouldStop: () -> Boolean = { false }): StorageMigrationReport =
        withContext(Dispatchers.IO) {
            val foldersByAlbum = HashMap<Long, List<AlbumFolderEntity>>()
            // Old path -> where its pixels are now, to repoint album covers and rows sharing a file.
            val moved = HashMap<String, Moved>()
            var optimized = 0
            var referenced = 0
            var freed = 0L
            val todayKey = CaptureDates.todayKey()

            for (photo in albumDao.getOwnedPhotos()) {
                if (shouldStop()) {
                    return@withContext StorageMigrationReport(optimized, referenced, freed, complete = false)
                }
                val outcome = runCatching {
                    migrate(photo, keepOriginals, todayKey, foldersByAlbum, moved)
                }.onFailure { Log.w(TAG, "Could not migrate photo ${photo.id}", it) }.getOrNull() ?: continue
                when (outcome) {
                    is Outcome.Referenced -> { referenced++; freed += outcome.freed }
                    is Outcome.Optimized -> { optimized++; freed += outcome.freed }
                    Outcome.Unchanged -> Unit
                }
            }

            // Covers that pointed at a file that is gone now point at where its pixels went.
            if (moved.isNotEmpty()) {
                albumDao.getOwnedPhotos().map { it.albumId }
                    .plus(foldersByAlbum.keys)
                    .distinct()
                    .forEach { albumId ->
                        val cover = albumDao.getAlbumById(albumId)?.coverFilePath ?: return@forEach
                        moved[cover]?.let { albumDao.updateAlbumCover(albumId, it.location) }
                    }
            }
            StorageMigrationReport(optimized, referenced, freed, complete = true)
        }

    private data class Moved(val location: String, val size: PixelSize?, val storage: PhotoStorage)

    private sealed interface Outcome {
        data class Referenced(val freed: Long) : Outcome
        data class Optimized(val freed: Long) : Outcome
        data object Unchanged : Outcome
    }

    private suspend fun migrate(
        photo: PhotoEntity,
        keepOriginals: Boolean,
        todayKey: Int,
        foldersByAlbum: HashMap<Long, List<AlbumFolderEntity>>,
        moved: HashMap<String, Moved>
    ): Outcome {
        val path = photo.localFilePath
        val file = File(path)

        // Another row with the same file was already moved: follow it.
        moved[path]?.let { target ->
            if (target.storage == PhotoStorage.OWNED && !File(target.location).exists()) return@let
            albumDao.updatePhotoStorage(
                photoId = photo.id,
                path = if (target.storage == PhotoStorage.OWNED) target.location else "",
                byteSize = if (target.storage == PhotoStorage.OWNED) File(target.location).length() else 0L,
                width = target.size?.width ?: 0,
                height = target.size?.height ?: 0,
                storage = target.storage.name,
                sourceUri = if (target.storage == PhotoStorage.REFERENCE) target.location else null
            )
            photoStore.deleteOwnedFile(path)
            return Outcome.Unchanged
        }

        if (path.isBlank() || !file.exists() || !photoStore.isConfined(file)) return Outcome.Unchanged
        val before = file.length()

        if (photo.contentHash == null) {
            photoStore.hashOf(file)?.let { albumDao.setContentHash(photo.id, it) }
        }
        if (photo.captureDate == null) {
            albumDao.setCaptureDate(photo.id, CaptureDates.read(file, photo.fileName, todayKey))
        }

        // A copy of a linked folder's photo: read the folder's file in place instead.
        val docId = photo.remoteMediaId
        if (!docId.isNullOrBlank()) {
            val folders = foldersByAlbum.getOrPut(photo.albumId) { albumDao.getFolders(photo.albumId) }
            val documentUri = folders.firstNotNullOfOrNull { folder -> readableDocument(folder.treeUri, docId) }
            if (documentUri != null) {
                val size = photoStore.sizeOf(file)
                albumDao.updatePhotoStorage(
                    photoId = photo.id,
                    path = "",
                    byteSize = 0L,
                    width = size?.width ?: photo.width,
                    height = size?.height ?: photo.height,
                    storage = PhotoStorage.REFERENCE.name,
                    sourceUri = documentUri.toString()
                )
                moved[path] = Moved(documentUri.toString(), size, PhotoStorage.REFERENCE)
                photoStore.deleteOwnedFile(path)
                return Outcome.Referenced(if (file.exists()) 0L else before)
            }
        }

        // Already optimized files are not re-encoded (that would only lose quality).
        if (!keepOriginals && file.extension != PhotoOptimizer.OPTIMIZED_EXTENSION) {
            val dir = file.parentFile
            val optimized = dir?.let { photoStore.optimizedCopy(file, it) }
            if (optimized != null) {
                val (newFile, size) = optimized
                albumDao.updatePhotoStorage(
                    photoId = photo.id,
                    path = newFile.absolutePath,
                    byteSize = newFile.length(),
                    width = size.width,
                    height = size.height,
                    storage = PhotoStorage.OWNED.name,
                    sourceUri = photo.sourceUri
                )
                moved[path] = Moved(newFile.absolutePath, size, PhotoStorage.OWNED)
                photoStore.deleteOwnedFile(path)
                return Outcome.Optimized(if (file.exists()) 0L else before - newFile.length())
            }
        }

        if (photo.byteSize != before || photo.width == 0 || photo.height == 0) {
            val size = photoStore.sizeOf(file)
            albumDao.updatePhotoStorage(
                photoId = photo.id,
                path = path,
                byteSize = before,
                width = size?.width ?: photo.width,
                height = size?.height ?: photo.height,
                storage = PhotoStorage.OWNED.name,
                sourceUri = photo.sourceUri
            )
        }
        return Outcome.Unchanged
    }

    /** The document URI of [docId] under [treeUri], if that folder can read it right now. */
    private fun readableDocument(treeUri: String, docId: String): Uri? {
        val uri = runCatching {
            DocumentsContract.buildDocumentUriUsingTree(treeUri.toUri(), docId)
        }.getOrNull() ?: return null
        return uri.takeIf { PhotoDecoder.isReadable(context, it) }
    }

    private companion object {
        const val TAG = "StorageMigration"
    }
}
