package io.github.snvishna.frameshift.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import android.view.WindowManager
import io.github.snvishna.frameshift.data.photos.PhotoDecoder
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max
import kotlin.math.min

/**
 * Makes stored photos small but crisp: a photo larger than the screen needs is stored at the
 * smallest size that still covers the screen when cropped to fill it (see
 * [PhotoSizing.coverSize]), as WebP at quality 90. Smaller photos are never touched or upscaled.
 */
open class PhotoOptimizer(
    private val context: Context,
    private val screenSize: () -> PixelSize = { storageScreenSize(context) }
) {

    /** Upright pixel size of [file], or `null` when it is not a readable image. */
    fun sizeOf(file: File): PixelSize? = PhotoDecoder.orientedSize(context, file)

    /**
     * Writes a screen-sized WebP of [source] to [target] when that is worth it. Returns its size,
     * or `null` (and leaves no [target]) when the original should be kept: it is not larger than
     * the screen, cannot be decoded, or the WebP would not be smaller.
     */
    open fun optimize(source: File, target: File): PixelSize? {
        val size = sizeOf(source) ?: return null
        val screen = screenSize()
        val cover = PhotoSizing.coverSize(size.width, size.height, screen.width, screen.height) ?: return null
        val bitmap = PhotoDecoder.decode(context, source) { cover } ?: return null
        try {
            val written = runCatching {
                FileOutputStream(target).use { out -> bitmap.compress(webpFormat(), WEBP_QUALITY, out) }
            }.getOrDefault(false)
            if (!written || target.length() == 0L || target.length() >= source.length()) {
                target.delete()
                return null
            }
            return PixelSize(bitmap.width, bitmap.height)
        } finally {
            bitmap.recycle()
        }
    }

    companion object {
        const val WEBP_QUALITY = 90
        const val OPTIMIZED_EXTENSION = "webp"

        @Suppress("DEPRECATION")
        private fun webpFormat(): Bitmap.CompressFormat =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP

        /**
         * The screen photos are sized for, portrait (width <= height): the larger of the current
         * window bounds and the panel's highest display mode, so switching the phone to a higher
         * screen resolution later does not leave stored photos short.
         */
        fun storageScreenSize(context: Context): PixelSize {
            var short = MIN_SHORT
            var long = MIN_LONG
            fun consider(w: Int, h: Int) {
                if (w <= 0 || h <= 0) return
                short = max(short, min(w, h))
                long = max(long, max(w, h))
            }
            runCatching {
                val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val bounds = wm.maximumWindowMetrics.bounds
                    consider(bounds.width(), bounds.height())
                } else {
                    val metrics = DisplayMetrics()
                    @Suppress("DEPRECATION")
                    wm.defaultDisplay?.getRealMetrics(metrics)
                    consider(metrics.widthPixels, metrics.heightPixels)
                }
            }
            runCatching {
                val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
                display?.supportedModes?.forEach { consider(it.physicalWidth, it.physicalHeight) }
            }
            return PixelSize(short, long)
        }

        private const val MIN_SHORT = 720
        private const val MIN_LONG = 1280
    }
}
