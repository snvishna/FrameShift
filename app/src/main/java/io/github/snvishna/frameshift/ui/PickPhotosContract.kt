package io.github.snvishna.frameshift.ui

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContract
import androidx.activity.result.contract.ActivityResultContracts

/**
 * Picks photos with Google Photos when it is installed, otherwise with Android's photo picker.
 *
 * Google Photos opens full screen with its own Photos, Albums and search, and keeps the selection
 * while scrolling. Android's picker is a sheet that closes when flung down from the top, which
 * loses the selection. Either way the result is a list of content URIs that FrameShift copies.
 */
class PickPhotosContract(
    private val maxItems: Int = SYSTEM_PICKER_MAX
) : ActivityResultContract<Unit, List<Uri>>() {

    private val systemPicker = ActivityResultContracts.PickMultipleVisualMedia(maxItems)

    override fun createIntent(context: Context, input: Unit): Intent =
        googlePhotosIntent(context)
            ?: systemPicker.createIntent(context, PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))

    override fun parseResult(resultCode: Int, intent: Intent?): List<Uri> {
        if (resultCode != Activity.RESULT_OK || intent == null) return emptyList()
        val uris = LinkedHashSet<Uri>()
        intent.clipData?.let { clip ->
            for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let(uris::add)
        }
        intent.data?.let(uris::add)
        return uris.toList()
    }

    companion object {
        const val GOOGLE_PHOTOS_PACKAGE = "com.google.android.apps.photos"
        const val SYSTEM_PICKER_MAX = 100

        /** Google Photos' own multi-select picker, or null if it is missing or disabled. */
        internal fun googlePhotosIntent(context: Context): Intent? {
            val intent = Intent(Intent.ACTION_GET_CONTENT)
                .setType("image/*")
                .addCategory(Intent.CATEGORY_OPENABLE)
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                .putExtra(Intent.EXTRA_LOCAL_ONLY, false)
                .setPackage(GOOGLE_PHOTOS_PACKAGE)
            return intent.takeIf { it.resolveActivity(context.packageManager) != null }
        }
    }
}
