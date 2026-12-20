package io.github.snvishna.frameshift.data.storage

import android.content.Context
import android.net.Uri
import io.github.snvishna.frameshift.data.local.AlbumDao
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.local.PhotoStorage
import io.github.snvishna.frameshift.data.photos.CaptureDates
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
 *
 * Unless [keepOriginals] says otherwise, a photo larger than the screen needs is stored as a
 * screen-sized WebP (see [PhotoOptimizer]); smaller photos keep their original bytes.
 */
class PhotoStore(
    private val context: Context,
    private val albumDao: AlbumDao,
    private val keepOriginals: suspend () -> Boolean = { false },
    private val optimizer: PhotoOptimizer = PhotoOptimizer(context)
) {
    val albumsRootDir: File
        get() = File(context.filesDir, "albums").apply { mkdirs() }

    /**
     * Copies [uri] into [albumId]'s folder. Does not insert the row: callers batch inserts.
     * Skips bytes the album already holds (same SHA-256 of the source bytes, so sharing the same
     * photo again is caught even when the stored copy was optimized).
     */
    suspend fun storeOwned(
        albumId: Long,
        uri: Uri,
        displayName: String,
        addedAt: Long = System.currentTimeMillis()
    ): StoreOutcome = withContext(Dispatchers.IO) {
        val albumDir = albumDir(albumId) ?: return@withContext StoreOutcome.Failed
        val baseName = "img_${UUID.randomUUID()}"
        val original = File(albumDir, "$baseName.jpg")
        if (!isConfined(original)) return@withContext StoreOutcome.Failed
        val digest = MessageDigest.getInstance("SHA-256")
        val ok = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(original).use { output ->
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
        if (!ok || original.length() == 0L) {
            original.delete()
            return@withContext StoreOutcome.Failed
        }
        val hash = digest.digest().toHex()
        albumDao.findPhotoByHash(albumId, hash)?.let { existing ->
            original.delete()
            return@withContext StoreOutcome.Duplicate(existing)
        }
        // WebP keeps no EXIF, so the capture date (On This Day) is read before transcoding.
        val captureDate = CaptureDates.read(original, displayName)
        val stored = if (keepOriginals()) null else optimizeInPlace(original, albumDir, baseName)
        val file = stored?.first ?: original
        val size = stored?.second ?: optimizer.sizeOf(original)
        StoreOutcome.Stored(
            PhotoEntity(
                albumId = albumId,
                localFilePath = file.absolutePath,
                fileName = displayName,
                addedAt = addedAt,
                captureDate = captureDate,
                byteSize = file.length(),
                contentHash = hash,
                storage = PhotoStorage.OWNED.name,
                width = size?.width ?: 0,
                height = size?.height ?: 0
            )
        )
    }

    /**
     * Replaces [original] with a screen-sized WebP next to it when that is smaller. Returns the
     * new file and its size, or `null` when [original] stays as it is.
     */
    private fun optimizeInPlace(original: File, dir: File, baseName: String): Pair<File, PixelSize>? {
        val target = File(dir, "$baseName.${PhotoOptimizer.OPTIMIZED_EXTENSION}")
        if (!isConfined(target) || target.exists()) return null
        val size = runCatching { optimizer.optimize(original, target) }.getOrNull()
        if (size == null) {
            target.delete()
            return null
        }
        original.delete()
        return target to size
    }

    /** Writes a screen-sized WebP of [original] as a new file in [dir], leaving [original] alone. */
    fun optimizedCopy(original: File, dir: File): Pair<File, PixelSize>? {
        val target = File(dir, "img_${UUID.randomUUID()}.${PhotoOptimizer.OPTIMIZED_EXTENSION}")
        if (!isConfined(target)) return null
        val size = runCatching { optimizer.optimize(original, target) }.getOrNull()
        if (size == null) target.delete()
        return size?.let { target to it }
    }

    /** Upright pixel size of an owned file, or `null` when it is not a readable image. */
    fun sizeOf(file: File): PixelSize? = optimizer.sizeOf(file)

    /** SHA-256 (hex) of [file]'s bytes, or `null` when it cannot be read. */
    fun hashOf(file: File): String? = runCatching {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        digest.digest().toHex()
    }.getOrNull()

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
