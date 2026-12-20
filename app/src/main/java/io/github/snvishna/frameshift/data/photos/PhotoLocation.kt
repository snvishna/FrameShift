package io.github.snvishna.frameshift.data.photos

import android.net.Uri
import androidx.core.net.toUri
import io.github.snvishna.frameshift.data.local.PhotoEntity
import java.io.File

/**
 * Where a photo's pixels are, as one string: the content URI of a photo read in place from a
 * linked folder, or the path of FrameShift's own copy. Album covers and previews store this.
 */
val PhotoEntity.pixelLocation: String
    get() = if (isReference) sourceUri.orEmpty() else localFilePath

/** True when [location] is a content (or file) URI rather than a plain file path. */
fun isUriLocation(location: String): Boolean =
    location.startsWith("content://") || location.startsWith("file://")

/**
 * What image loaders (Coil, the wallpaper decoder) should open for a [pixelLocation]-style string:
 * a [Uri], or a [File] that exists. `null` when it points nowhere usable.
 */
fun imageModelOf(location: String?): Any? {
    if (location.isNullOrBlank()) return null
    if (isUriLocation(location)) return location.toUri()
    return File(location).takeIf { it.exists() }
}
