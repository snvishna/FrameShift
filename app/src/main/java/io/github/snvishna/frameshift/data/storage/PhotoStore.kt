package io.github.snvishna.frameshift.data.storage

import android.content.Context
import android.net.Uri
import io.github.snvishna.frameshift.data.local.AlbumDao
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.local.PhotoStorage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

/** What happened to one photo handed to [PhotoStore.storeOwned]. */
sealed interface StoreOutcome {
    /** Stored; [photo] is ready to insert (its id is 0). */
    data class Stored(val photo: PhotoEntity) : StoreOutcome

    /** The album already has these exact bytes. */
    data class Duplicate(val existing: PhotoEntity) : StoreOutcome

    /** The source could not be read. */
    data object Failed : StoreOutcome
}

/**
 * The single place photos enter app storage. Every import path (photo picker, share sheet,
 * migration) goes through [storeOwned], so how photos are stored (optimized or original) and how
 * duplicates are detected is decided here only.
 */
class PhotoStore(
    private val context: Context,
    private val albumDao: AlbumDao
) {
    val albumsRootDir: File
        get() = File(context.filesDir, "albums").apply { mkdirs() }

    /**
     * Copies [uri] into [albumId]'s folder. Does not insert the row: callers batch inserts.
     * Skips bytes the album already holds (same SHA-256).
     */
    suspend fun storeOwned(
        albumId: Long,
        uri: Uri,
        displayName: String,
        addedAt: Long = System.currentTimeMillis()
    ): StoreOutcome = withContext(Dispatchers.IO) {
        val albumDir = albumDir(albumId) ?: return@withContext StoreOutcome.Failed
        val target = File(albumDir, "img_${UUID.randomUUID()}.jpg")
        if (!isConfined(target)) return@withContext StoreOutcome.Failed
        val digest = MessageDigest.getInstance("SHA-256")
        val ok = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(target).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                    }
                }
            } != null
        }.getOrDefault(false)
        if (!ok || target.length() == 0L) {
            target.delete()
            return@withContext StoreOutcome.Failed
        }
        val hash = digest.digest().toHex()
        albumDao.findPhotoByHash(albumId, hash)?.let { existing ->
            target.delete()
            return@withContext StoreOutcome.Duplicate(existing)
        }
        StoreOutcome.Stored(
            PhotoEntity(
                albumId = albumId,
                localFilePath = target.absolutePath,
                fileName = displayName,
                addedAt = addedAt,
                byteSize = target.length(),
                contentHash = hash,
                storage = PhotoStorage.OWNED.name
            )
        )
    }

    fun albumDir(albumId: Long): File? {
        if (albumId <= 0L) return null
        val dir = File(albumsRootDir, "album_$albumId")
        if (!isConfined(dir)) return null
        dir.mkdirs()
        return dir
    }

    /** Deletes an owned file, unless another row still points at it. */
    suspend fun deleteOwnedFile(path: String) = withContext(Dispatchers.IO) {
        if (path.isBlank()) return@withContext
        if (albumDao.countPhotosWithPath(path) > 0) return@withContext
        val file = File(path)
        if (isConfined(file) && file.exists()) file.delete()
    }

    fun isConfined(target: File): Boolean {
        val rootCanonical = albumsRootDir.canonicalPath
        return target.canonicalPath.startsWith(rootCanonical + File.separator)
    }
}

internal fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
