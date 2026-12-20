package io.github.snvishna.frameshift.ui.share

import android.content.ContentResolver
import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat
import androidx.core.content.pm.ShortcutManagerCompat

/** What another app shared with FrameShift. */
data class SharedImages(
    /** Image content URIs, in the order they were shared, without repeats. */
    val uris: List<Uri>,
    /** The album of the Direct Share target the user tapped, if any (it may since have been deleted). */
    val shortcutAlbumId: Long? = null
)

/**
 * Reads an [Intent.ACTION_SEND] / [Intent.ACTION_SEND_MULTIPLE] intent. Only `content://` URIs whose
 * type is an image are kept: videos and other files in a mixed share are dropped, and `file://` URIs
 * are refused so another app cannot make FrameShift copy one of its own private files.
 *
 * [typeOf] resolves a URI's MIME type (normally [ContentResolver.getType]); when it does not know,
 * the intent's own type decides.
 */
fun parseShareIntent(intent: Intent?, typeOf: (Uri) -> String?): SharedImages {
    if (intent == null) return SharedImages(emptyList())
    val candidates: List<Uri> = when (intent.action) {
        Intent.ACTION_SEND -> listOfNotNull(
            IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
        )
        Intent.ACTION_SEND_MULTIPLE -> IntentCompat
            .getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            .orEmpty()
            .filterNotNull()
        else -> emptyList()
    }.ifEmpty { clipDataUris(intent) }

    val intentType = intent.type
    val uris = candidates
        .filter { it.scheme == ContentResolver.SCHEME_CONTENT }
        .filter { uri ->
            val type = runCatching { typeOf(uri) }.getOrNull()
            if (type != null) isImageType(type) else isImageType(intentType)
        }
        .distinct()
    return SharedImages(uris = uris, shortcutAlbumId = shortcutAlbumId(intent))
}

private fun clipDataUris(intent: Intent): List<Uri> {
    if (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE) return emptyList()
    val clip = intent.clipData ?: return emptyList()
    return (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
}

internal fun isImageType(type: String?): Boolean =
    type != null && type.lowercase().startsWith("image/")

/** The album a Direct Share target (or our own extra) points at. */
internal fun shortcutAlbumId(intent: Intent): Long? {
    val fromExtra = intent.getLongExtra(ShareShortcuts.EXTRA_ALBUM_ID, -1L).takeIf { it > 0L }
    if (fromExtra != null) return fromExtra
    // Android 10+ adds the tapped sharing shortcut's id to the share intent.
    return ShareShortcuts.albumIdFromShortcutId(intent.getStringExtra(ShortcutManagerCompat.EXTRA_SHORTCUT_ID))
}
