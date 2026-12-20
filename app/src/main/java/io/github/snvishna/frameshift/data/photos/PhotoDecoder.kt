package io.github.snvishna.frameshift.data.photos

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.core.graphics.scale
import androidx.exifinterface.media.ExifInterface
import io.github.snvishna.frameshift.data.storage.PhotoSizing
import io.github.snvishna.frameshift.data.storage.PixelSize
import java.io.File
import java.io.FileInputStream
import java.io.InputStream

/**
 * Reads photos wherever they live: an app-owned [File] or a content [Uri] of a linked folder
 * (see [imageModel] and [imageModelOf]). Decodes straight to the size needed, so a 200 MP photo
 * never has to fit in memory at full size, and always bakes the EXIF orientation in.
 */
object PhotoDecoder {

    /** Opens [model] ([File] or [Uri]); `null` when it cannot be read. */
    fun openStream(context: Context, model: Any): InputStream? = runCatching {
        when (model) {
            is File -> FileInputStream(model)
            is Uri -> context.contentResolver.openInputStream(model)
            else -> null
        }
    }.getOrNull()

    /** True when [model] can be opened right now (a linked folder's file may be gone or its access revoked). */
    fun isReadable(context: Context, model: Any): Boolean = runCatching {
        openStream(context, model)?.use { it.read() >= 0 } ?: false
    }.getOrDefault(false)

    /** The EXIF orientation tag of [model], [ExifInterface.ORIENTATION_NORMAL] when absent. */
    fun exifOrientation(context: Context, model: Any): Int = runCatching {
        openStream(context, model)?.use { stream ->
            ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        }
    }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

    /** Size as stored in the file, before EXIF orientation. Reads only the header. */
    fun rawSize(context: Context, model: Any): PixelSize? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val stream = openStream(context, model) ?: return null
        // With inJustDecodeBounds the result is always null; only the options are filled in.
        runCatching { stream.use { BitmapFactory.decodeStream(it, null, options) } }
        if (options.outWidth <= 0 || options.outHeight <= 0) return null
        return PixelSize(options.outWidth, options.outHeight)
    }

    /** Size as the photo is seen (EXIF orientation applied). Reads only the headers. */
    fun orientedSize(context: Context, model: Any): PixelSize? {
        val raw = rawSize(context, model) ?: return null
        return PhotoSizing.oriented(raw.width, raw.height, exifOrientation(context, model))
    }

    /**
     * Decodes [model] upright. [sizeFor] gets the oriented size and returns the size to decode at
     * (`null` for full size); it should keep the aspect ratio.
     */
    fun decode(context: Context, model: Any, sizeFor: (PixelSize) -> PixelSize?): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            decodeWithImageDecoder(context, model, sizeFor)?.let { return it }
        }
        return decodeWithBitmapFactory(context, model, sizeFor)
    }

    private fun decodeWithImageDecoder(context: Context, model: Any, sizeFor: (PixelSize) -> PixelSize?): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return null
        return runCatching {
            val source = when (model) {
                is File -> ImageDecoder.createSource(model)
                is Uri -> ImageDecoder.createSource(context.contentResolver, model)
                else -> return null
            }
            // ImageDecoder applies EXIF orientation itself, and reports and sizes the upright image.
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val target = sizeFor(PixelSize(info.size.width, info.size.height))
                if (target != null) decoder.setTargetSize(target.width, target.height)
            }
        }.getOrNull()
    }

    private fun decodeWithBitmapFactory(context: Context, model: Any, sizeFor: (PixelSize) -> PixelSize?): Bitmap? {
        val raw = rawSize(context, model) ?: return null
        val orientation = exifOrientation(context, model)
        val upright = PhotoSizing.oriented(raw.width, raw.height, orientation)
        val target = sizeFor(upright)
        val swaps = orientation in 5..8
        val rawTarget = target?.let { if (swaps) PixelSize(it.height, it.width) else it }
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inSampleSize = rawTarget?.let { PhotoSizing.sampleSizeFor(raw.width, raw.height, it) } ?: 1
        }
        var bitmap = runCatching {
            openStream(context, model)?.use { BitmapFactory.decodeStream(it, null, options) }
        }.getOrNull() ?: return null
        if (rawTarget != null && (bitmap.width > rawTarget.width || bitmap.height > rawTarget.height)) {
            val scaled = bitmap.scale(rawTarget.width, rawTarget.height)
            if (scaled !== bitmap) bitmap.recycle()
            bitmap = scaled
        }
        return applyOrientation(bitmap, orientation)
    }

    private fun applyOrientation(bitmap: Bitmap, orientation: Int): Bitmap {
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.setScale(-1f, 1f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.setRotate(180f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> { matrix.setRotate(180f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.setRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.setRotate(90f)
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.setRotate(-90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.setRotate(-90f)
            else -> return bitmap
        }
        val rotated = runCatching {
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }.getOrNull() ?: return bitmap
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }
}
