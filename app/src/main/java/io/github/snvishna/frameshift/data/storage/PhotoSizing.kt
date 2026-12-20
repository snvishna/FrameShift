package io.github.snvishna.frameshift.data.storage

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A width and height in pixels. */
data class PixelSize(val width: Int, val height: Int) {
    val pixels: Long get() = width.toLong() * height
}

/**
 * The sizing rules for stored photos and decoded wallpapers. Pure math, so it is unit tested
 * without decoding anything.
 */
object PhotoSizing {

    /** EXIF orientations 5 to 8 rotate the photo by 90 degrees, swapping width and height. */
    fun oriented(width: Int, height: Int, exifOrientation: Int): PixelSize =
        if (exifOrientation in 5..8) PixelSize(height, width) else PixelSize(width, height)

    /**
     * The smallest size (same aspect ratio) of a [width] x [height] photo (already oriented) that
     * still covers a portrait screen of [screenWidth] x [screenHeight] when cropped to fill it.
     * The screen is treated as portrait whatever order its sides are given in.
     *
     * `null` when the photo is not larger than that: photos are never upscaled.
     */
    fun coverSize(width: Int, height: Int, screenWidth: Int, screenHeight: Int): PixelSize? {
        if (width <= 0 || height <= 0) return null
        val short = min(screenWidth, screenHeight).coerceAtLeast(1)
        val long = max(screenWidth, screenHeight).coerceAtLeast(1)
        val scale = max(short.toDouble() / width, long.toDouble() / height)
        if (scale >= 1.0) return null
        return scaled(width, height, scale)
    }

    /**
     * The size to decode a [srcWidth] x [srcHeight] photo at so that it covers a
     * [reqWidth] x [reqHeight] wallpaper in every fit mode (cropping to fill needs the most),
     * without decoding more than [maxPixels]. `null` means decode at full size.
     */
    fun decodeSize(
        srcWidth: Int,
        srcHeight: Int,
        reqWidth: Int,
        reqHeight: Int,
        maxPixels: Long = MAX_DECODE_PIXELS
    ): PixelSize? {
        if (srcWidth <= 0 || srcHeight <= 0) return null
        var scale = max(reqWidth.toDouble() / srcWidth, reqHeight.toDouble() / srcHeight).coerceAtMost(1.0)
        val pixelsAtScale = srcWidth.toDouble() * srcHeight * scale * scale
        if (pixelsAtScale > maxPixels) {
            // Only very long panoramas get here: covering the screen would need a huge bitmap.
            scale = sqrt(maxPixels.toDouble() / (srcWidth.toDouble() * srcHeight))
        }
        if (scale >= 1.0) return null
        return scaled(srcWidth, srcHeight, scale)
    }

    /**
     * The largest power-of-two subsample of a [srcWidth] x [srcHeight] image that is still at
     * least [target] in both directions (for decoders without arbitrary target sizes).
     */
    fun sampleSizeFor(srcWidth: Int, srcHeight: Int, target: PixelSize): Int {
        var sample = 1
        while (srcWidth / (sample * 2) >= target.width && srcHeight / (sample * 2) >= target.height) {
            sample *= 2
        }
        return sample
    }

    private fun scaled(width: Int, height: Int, scale: Double): PixelSize = PixelSize(
        // Round up so the result never falls a pixel short of the screen (the epsilon absorbs
        // floating point noise such as 2400.0000001).
        ceil(width * scale - EPSILON).toInt().coerceIn(1, width),
        ceil(height * scale - EPSILON).toInt().coerceIn(1, height)
    )

    /** About 64 MB as ARGB_8888: enough to cover a 1440 x 3200 screen with a 4:3 landscape photo. */
    const val MAX_DECODE_PIXELS: Long = 16_000_000L

    private const val EPSILON = 1e-6
}
