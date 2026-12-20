package io.github.snvishna.frameshift.data.photos

import android.net.Uri
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.local.PhotoStorage
import java.io.File

/** True when the photo is read in place from a linked folder instead of an app-owned copy. */
val PhotoEntity.isReference: Boolean
    get() = storage == PhotoStorage.REFERENCE.name && !sourceUri.isNullOrBlank()

/** What image loaders (Coil, the wallpaper decoder) should open: a [Uri] or a [File]. */
fun PhotoEntity.imageModel(): Any =
    if (isReference) Uri.parse(sourceUri) else File(localFilePath)
