package io.github.snvishna.frameshift.ui.share

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/** One staged photo: its bytes in [file], and the name the sharing app gave it. */
data class StagedPhoto(val file: File, val displayName: String)

/**
 * Share-sheet URI grants only last while the receiving activity is alive, so [ShareActivity] copies
 * the shared bytes here first (a fast local copy) and the background import reads them from here.
 *
 * Layout: `noBackupFilesDir/share_staging/<uuid>/` holds `0000.img`, `0001.img`, … and
 * [MANIFEST_NAME], one `file<TAB>display name` line per photo, in share order.
 */
object ShareStaging {
    const val MANIFEST_NAME = "manifest.tsv"

    /** Records the album a retried import already created, so it is not created twice. */
    const val ALBUM_ID_FILE = "album_id"

    private const val STALE_AFTER_MS = 24L * 60 * 60 * 1000

    fun rootDir(context: Context): File = File(context.noBackupFilesDir, "share_staging")

    /** Resolves a batch directory by name, refusing anything outside [rootDir]. */
    fun batchDir(context: Context, name: String): File? {
        val clean = File(name).name
        if (clean.isBlank() || clean == "." || clean == "..") return null
        val dir = File(rootDir(context), clean)
        return dir.takeIf { it.canonicalPath.startsWith(rootDir(context).canonicalPath + File.separator) }
    }

    /**
     * Copies every readable URI into a new batch directory. Unreadable URIs are skipped. Returns the
     * batch directory (deleted again, and `null` returned, when nothing could be read).
     */
    fun stage(
        context: Context,
        uris: List<Uri>,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }
    ): File? {
        val dir = File(rootDir(context), UUID.randomUUID().toString()).apply { mkdirs() }
        val lines = StringBuilder()
        var staged = 0
        uris.forEachIndexed { index, uri ->
            val file = File(dir, "%04d.img".format(index))
            val copied = runCatching {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(file).use { input.copyTo(it, 64 * 1024) }
                } != null
            }.getOrDefault(false)
            if (copied && file.length() > 0L) {
                val name = cleanDisplayName(queryDisplayName(context, uri), index)
                lines.append(file.name).append('\t').append(name).append('\n')
                staged++
            } else {
                file.delete()
            }
            onProgress(index + 1, uris.size)
        }
        if (staged == 0) {
            dir.deleteRecursively()
            return null
        }
        File(dir, MANIFEST_NAME).writeText(lines.toString())
        return dir
    }

    /** Reads a batch's photos, in share order. Lines whose file is gone are skipped. */
    fun read(dir: File): List<StagedPhoto> {
        val manifest = File(dir, MANIFEST_NAME)
        if (!manifest.isFile) return emptyList()
        return manifest.readLines().mapNotNull { line ->
            val tab = line.indexOf('\t')
            if (tab <= 0) return@mapNotNull null
            val file = File(dir, File(line.substring(0, tab)).name)
            if (!file.isFile) return@mapNotNull null
            StagedPhoto(file, line.substring(tab + 1).ifBlank { file.name })
        }
    }

    /** Deletes batches older than a day, left behind by an import that never ran. */
    fun deleteStale(context: Context, now: Long = System.currentTimeMillis(), keep: File? = null) {
        rootDir(context).listFiles()?.forEach { dir ->
            if (dir != keep && now - dir.lastModified() > STALE_AFTER_MS) dir.deleteRecursively()
        }
    }

    private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) cursor.getString(idx) else null
            } else null
        }
    }.getOrNull()

    /** A single-line file name (no path, tabs or newlines); `photo_N.jpg` when there is none. */
    internal fun cleanDisplayName(raw: String?, index: Int): String {
        val name = raw?.substringAfterLast('/')
            ?.replace(Regex("[\\p{Cntrl}]"), " ")
            ?.trim()
            ?.take(120)
        return if (name.isNullOrBlank()) "photo_${index + 1}.jpg" else name
    }
}
