package io.github.snvishna.frameshift.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.photos.PhotoDecoder
import io.github.snvishna.frameshift.data.photos.imageModel
import io.github.snvishna.frameshift.data.photos.isReference
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.data.storage.PhotoSizing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** How far framed photos fade into the backdrop, as a share of the screen. */
private const val EDGE_FADE_SHARE = 0.07f

/** The strip along each edge that the blurred backdrop continues, as a share of the photo. */
private const val MIRRORED_SHARE = 0.2f

/**
 * The photo could not be read or decoded (an owned file is missing, or a linked folder's file was
 * deleted or its access revoked). Rotation skips to another photo instead of failing.
 */
class PhotoUnreadableException(message: String) : IOException(message)

open class WallpaperApplier(
    private val context: Context,
    private val faceLocator: FaceLocator = MlKitFaceLocator()
) {

    /** Sets [photo] as the wallpaper, reading a linked-folder photo in place from its content URI. */
    open suspend fun applyPhoto(
        photo: PhotoEntity,
        flags: Int,
        scaleMode: WallpaperScaleMode,
        systemThemeMode: SystemThemeMode,
        dimAmount: Float,
        fillAmount: Float
    ): Result<Unit> = if (photo.isReference) {
        withContext(Dispatchers.IO) {
            applyImage(photo.imageModel(), flags, scaleMode, systemThemeMode, dimAmount, fillAmount)
        }
    } else {
        applyPhotoFile(photo.localFilePath, flags, scaleMode, systemThemeMode, dimAmount, fillAmount)
    }

    open suspend fun applyPhotoFile(
        filePath: String,
        flags: Int,
        scaleMode: WallpaperScaleMode,
        systemThemeMode: SystemThemeMode,
        dimAmount: Float,
        fillAmount: Float
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists() || file.length() == 0L) {
            return@withContext Result.failure(PhotoUnreadableException(context.getString(R.string.error_photo_missing_from_cache)))
        }
        applyImage(file, flags, scaleMode, systemThemeMode, dimAmount, fillAmount)
    }

    /** Renders [model] (a [File] or content [android.net.Uri]) for this screen and sets it. */
    private suspend fun applyImage(
        model: Any,
        flags: Int,
        scaleMode: WallpaperScaleMode,
        systemThemeMode: SystemThemeMode,
        dimAmount: Float,
        fillAmount: Float
    ): Result<Unit> {
        val (targetWidth, targetHeight) = screenSize()
        var composed: Bitmap? = null
        try {
            composed = renderPhoto(model, targetWidth, targetHeight, scaleMode, fillAmount, systemThemeMode, dimAmount)
                ?: return Result.failure(PhotoUnreadableException(context.getString(R.string.error_decode_wallpaper)))

            val wallpaperManager = WallpaperManager.getInstance(context)

            // Use setStream with an exact 1:1 visibleCropHint and allowBackup=false.
            // This strictly isolates FLAG_LOCK vs FLAG_SYSTEM and avoids unwanted parallax over-zoom.
            val streamBytes = ByteArrayOutputStream().use { out ->
                composed.compress(Bitmap.CompressFormat.JPEG, 92, out)
                out.toByteArray()
            }
            val cropHint = Rect(0, 0, targetWidth, targetHeight)
            ByteArrayInputStream(streamBytes).use { inputStream ->
                wallpaperManager.setStream(inputStream, cropHint, false, flags)
            }
            return Result.success(Unit)
        } catch (e: Exception) {
            return Result.failure(e)
        } finally {
            composed?.recycle()
        }
    }

    /**
     * Draws [model] (an owned [File] or a linked folder's content [android.net.Uri], see
     * [io.github.snvishna.frameshift.data.photos.imageModel]) exactly as it would look as a
     * wallpaper of [targetWidth] x [targetHeight]. Used for the real wallpaper and, at a smaller
     * size, for the in-app preview. Call off the main thread.
     */
    suspend fun renderPhoto(
        model: Any,
        targetWidth: Int,
        targetHeight: Int,
        scaleMode: WallpaperScaleMode,
        fillAmount: Float,
        systemThemeMode: SystemThemeMode,
        dimAmount: Float,
        isSystemDark: Boolean = isSystemInDarkMode()
    ): Bitmap? {
        val decoded = decodeScaledBitmap(model, targetWidth, targetHeight) ?: return null
        try {
            val targetRatio = targetWidth.toFloat() / targetHeight.coerceAtLeast(1)
            val mayCrop = FitGeometry.mayCrop(scaleMode, decoded.width, decoded.height, targetRatio, fillAmount)
            val faces = if (mayCrop) faceLocator.locateFaces(decoded) else emptyList()
            val detail = if (mayCrop) DetailMap.of(decoded, faces) else null
            return composeWallpaperBitmap(
                source = decoded,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
                scaleMode = scaleMode,
                fillAmount = fillAmount,
                systemThemeMode = systemThemeMode,
                isSystemDark = isSystemDark,
                dimAmount = dimAmount,
                faces = faces,
                detail = detail
            )
        } finally {
            decoded.recycle()
        }
    }

    private fun isSystemInDarkMode(): Boolean {
        val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightMask == Configuration.UI_MODE_NIGHT_YES
    }

    /** The full screen size in pixels, portrait, as wallpapers are drawn. */
    fun screenSize(): Pair<Int, Int> {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bounds = wm.maximumWindowMetrics.bounds
            Pair(bounds.width().coerceAtLeast(720), bounds.height().coerceAtLeast(1280))
        } else {
            @Suppress("DEPRECATION")
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            wm.defaultDisplay?.getRealMetrics(metrics)
            Pair(metrics.widthPixels.coerceAtLeast(720), metrics.heightPixels.coerceAtLeast(1280))
        }
    }

    /**
     * Decodes [model] upright at the smallest size that still covers [reqWidth] x [reqHeight] in
     * every fit mode (cropping a landscape photo to fill a portrait screen needs the most), so
     * the wallpaper is never upscaled from a short decode. Memory stays bounded by
     * [PhotoSizing.MAX_DECODE_PIXELS].
     */
    private fun decodeScaledBitmap(model: Any, reqWidth: Int, reqHeight: Int): Bitmap? =
        PhotoDecoder.decode(context, model) { size ->
            PhotoSizing.decodeSize(size.width, size.height, reqWidth, reqHeight)
        }

    private fun composeWallpaperBitmap(
        source: Bitmap,
        targetWidth: Int,
        targetHeight: Int,
        scaleMode: WallpaperScaleMode,
        fillAmount: Float,
        systemThemeMode: SystemThemeMode,
        isSystemDark: Boolean,
        dimAmount: Float,
        faces: List<Rect>,
        detail: DetailMap?
    ): Bitmap {
        val output = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val targetRatio = targetWidth.toFloat() / targetHeight.coerceAtLeast(1).toFloat()

        val themeColorFilter = buildSystemThemeColorFilter(systemThemeMode, isSystemDark)
        val photoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = themeColorFilter
        }

        if (FitGeometry.fillsScreen(scaleMode, source.width, source.height, targetRatio, faces, detail)) {
            // Fill the screen, keeping detected faces (or, without faces, the most detailed part) in frame
            val srcRect = FaceAwareCrop.computeCropRect(source.width, source.height, targetRatio, faces, detail)
            canvas.drawBitmap(source, srcRect, Rect(0, 0, targetWidth, targetHeight), photoPaint)
        } else {
            val framed = FitGeometry.framedLayout(source.width, source.height, targetWidth, targetHeight, fillAmount, faces, detail)
            if (scaleMode == WallpaperScaleMode.FIT_SOLID) {
                canvas.drawColor(resolveSolidBackdropColor(systemThemeMode, isSystemDark))
            } else {
                drawBlurredBackdrop(canvas, source, framed, targetWidth, targetHeight, systemThemeMode, isSystemDark)
            }
            drawWithSoftEdges(canvas, source, framed, targetWidth, targetHeight, photoPaint)
        }

        // Apply subtle System Accent Harmony gradient wash if enabled
        if (systemThemeMode == SystemThemeMode.SYSTEM_ACCENT_HARMONY) {
            val accentColor = resolveSystemAccentColor(isSystemDark)
            val washAlpha = if (isSystemDark) 34 else 24
            val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f,
                    0f,
                    0f,
                    targetHeight.toFloat(),
                    Color.argb(washAlpha, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                    Color.argb(washAlpha / 2, Color.red(accentColor), Color.green(accentColor), Color.blue(accentColor)),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, targetWidth.toFloat(), targetHeight.toFloat(), tintPaint)
        }

        // Apply user-configured dim scrim for icon & clock legibility
        val clampedDim = dimAmount.coerceIn(0f, 0.45f)
        if (clampedDim > 0.01f) {
            val alpha = (clampedDim * 255f).roundToInt().coerceIn(0, 140)
            canvas.drawColor(Color.argb(alpha, 0, 0, 0))
        }

        return output
    }

    /**
     * Draws the framed photo and fades its edges into the backdrop wherever there is a band, so it
     * reads as part of the wallpaper instead of a picture in a box.
     */
    private fun drawWithSoftEdges(
        canvas: Canvas,
        source: Bitmap,
        framed: FitGeometry.Framed,
        targetWidth: Int,
        targetHeight: Int,
        photoPaint: Paint
    ) {
        val dst = framed.dst
        // The masks reach past the photo's edge, or a faint line of it would be left along the seam.
        val layer = canvas.saveLayer(dst.left - 2f, dst.top - 2f, dst.right + 2f, dst.bottom + 2f, null)
        canvas.drawBitmap(source, framed.src, dst, photoPaint)

        val fadeMask = Paint(Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN) }
        val opaque = Color.BLACK
        val clear = Color.TRANSPARENT
        if (dst.top > 1f) {
            val fade = min(targetHeight * EDGE_FADE_SHARE, dst.height() * 0.25f)
            fadeMask.shader = LinearGradient(0f, dst.top, 0f, dst.top + fade, clear, opaque, Shader.TileMode.CLAMP)
            canvas.drawRect(dst.left - 2f, dst.top - 2f, dst.right + 2f, dst.top + fade, fadeMask)
            fadeMask.shader = LinearGradient(0f, dst.bottom - fade, 0f, dst.bottom, opaque, clear, Shader.TileMode.CLAMP)
            canvas.drawRect(dst.left - 2f, dst.bottom - fade, dst.right + 2f, dst.bottom + 2f, fadeMask)
        }
        if (dst.left > 1f) {
            val fade = min(targetWidth * EDGE_FADE_SHARE, dst.width() * 0.25f)
            fadeMask.shader = LinearGradient(dst.left, 0f, dst.left + fade, 0f, clear, opaque, Shader.TileMode.CLAMP)
            canvas.drawRect(dst.left - 2f, dst.top - 2f, dst.left + fade, dst.bottom + 2f, fadeMask)
            fadeMask.shader = LinearGradient(dst.right - fade, 0f, dst.right, 0f, opaque, clear, Shader.TileMode.CLAMP)
            canvas.drawRect(dst.right - fade, dst.top - 2f, dst.right + 2f, dst.bottom + 2f, fadeMask)
        }
        canvas.restoreToCount(layer)
    }

    /**
     * Continues the photo past its edges: the part next to each edge is mirrored outward and
     * blurred, so sky goes on as sky and ground as ground and the seam does not show.
     */
    private fun drawBlurredBackdrop(
        canvas: Canvas,
        source: Bitmap,
        framed: FitGeometry.Framed,
        targetWidth: Int,
        targetHeight: Int,
        systemThemeMode: SystemThemeMode,
        isSystemDark: Boolean
    ) {
        // Downscale sharply to ~48px wide, apply fast multi-pass box blur, then scale smoothly up
        val tinyW = 48
        val tinyH = ((targetHeight.toFloat() / targetWidth.toFloat()) * tinyW).roundToInt().coerceIn(48, 128)
        val tiny = createBitmap(tinyW, tinyH).also { bmp ->
            val tinyCanvas = Canvas(bmp)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            tinyCanvas.scale(tinyW.toFloat() / targetWidth, tinyH.toFloat() / targetHeight)
            val dst = framed.dst
            tinyCanvas.drawBitmap(source, framed.src, dst, paint)
            // Only the strip next to the edge is reflected, stretched to fill the band: sky must not
            // run into the ground from the far side of the photo.
            fun mirror(scaleX: Float, scaleY: Float, pivotX: Float, pivotY: Float) {
                val saved = tinyCanvas.save()
                tinyCanvas.scale(scaleX, scaleY, pivotX, pivotY)
                tinyCanvas.drawBitmap(source, framed.src, dst, paint)
                tinyCanvas.restoreToCount(saved)
            }
            if (dst.top > 1f) {
                val stretch = max(1f, dst.top / (dst.height() * MIRRORED_SHARE))
                mirror(1f, -stretch, 0f, dst.top)
                mirror(1f, -stretch, 0f, dst.bottom)
            }
            if (dst.left > 1f) {
                val stretch = max(1f, dst.left / (dst.width() * MIRRORED_SHARE))
                mirror(-stretch, 1f, dst.left, 0f)
                mirror(-stretch, 1f, dst.right, 0f)
            }
        }
        val blurred = fastBoxBlur(tiny, radius = 4)
        if (blurred !== tiny) tiny.recycle()

        // Keep the photo's own colors, slightly richer, so the backdrop reads as part of the picture.
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.15f) })
        }
        canvas.drawBitmap(blurred, null, Rect(0, 0, targetWidth, targetHeight), bgPaint)
        blurred.recycle()

        // Harmonize ambient backdrop brightness with system theme
        val overlayColor = when {
            systemThemeMode == SystemThemeMode.ORIGINAL -> Color.argb(40, 10, 12, 16)
            isSystemDark -> {
                val base = resolveSystemNeutralColor(dark = true)
                Color.argb(85, Color.red(base), Color.green(base), Color.blue(base))
            }
            else -> {
                val base = resolveSystemNeutralColor(dark = false)
                Color.argb(55, Color.red(base), Color.green(base), Color.blue(base))
            }
        }
        canvas.drawColor(overlayColor)
    }

    private fun buildSystemThemeColorFilter(
        mode: SystemThemeMode,
        isSystemDark: Boolean
    ): ColorMatrixColorFilter? {
        if (mode == SystemThemeMode.ORIGINAL) return null

        val matrix = ColorMatrix()
        if (isSystemDark) {
            // Refined Dark Mode treatment: gently ease bright highlights (~0.84 scale) & deepen mood
            val darkScale = 0.84f
            val darkOffset = -6f
            matrix.set(
                floatArrayOf(
                    darkScale, 0f, 0f, 0f, darkOffset,
                    0f, darkScale, 0f, 0f, darkOffset,
                    0f, 0f, darkScale * 1.02f, 0f, darkOffset,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            val sat = ColorMatrix().apply { setSaturation(0.92f) }
            matrix.postConcat(sat)
        } else {
            // Refined Light Mode treatment: crisp brightness & subtly lifted shadows
            val lightScale = 1.04f
            val lightOffset = 8f
            matrix.set(
                floatArrayOf(
                    lightScale, 0f, 0f, 0f, lightOffset,
                    0f, lightScale, 0f, 0f, lightOffset,
                    0f, 0f, lightScale, 0f, lightOffset,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            val sat = ColorMatrix().apply { setSaturation(1.04f) }
            matrix.postConcat(sat)
        }
        return ColorMatrixColorFilter(matrix)
    }

    private fun resolveSolidBackdropColor(mode: SystemThemeMode, isSystemDark: Boolean): Int {
        if (mode == SystemThemeMode.ORIGINAL) return Color.rgb(16, 19, 26)
        return resolveSystemNeutralColor(dark = isSystemDark)
    }

    private fun resolveSystemNeutralColor(dark: Boolean): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val resId = if (dark) android.R.color.system_neutral1_900 else android.R.color.system_neutral1_100
            runCatching { ContextCompat.getColor(context, resId) }
                .getOrDefault(if (dark) Color.rgb(16, 19, 26) else Color.rgb(240, 237, 231))
        } else {
            if (dark) Color.rgb(16, 19, 26) else Color.rgb(240, 237, 231)
        }
    }

    private fun resolveSystemAccentColor(dark: Boolean): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val resId = if (dark) android.R.color.system_accent1_600 else android.R.color.system_accent1_200
            runCatching { ContextCompat.getColor(context, resId) }
                .getOrDefault(if (dark) Color.rgb(72, 92, 130) else Color.rgb(228, 210, 194))
        } else {
            if (dark) Color.rgb(72, 92, 130) else Color.rgb(228, 210, 194)
        }
    }

    private fun fastBoxBlur(src: Bitmap, radius: Int): Bitmap {
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)

        repeat(2) {
            // Horizontal pass
            for (y in 0 until h) {
                val rowOffset = y * w
                for (x in 0 until w) {
                    var r = 0
                    var g = 0
                    var b = 0
                    var count = 0
                    val start = max(0, x - radius)
                    val end = min(w - 1, x + radius)
                    for (kx in start..end) {
                        val c = pix[rowOffset + kx]
                        r += (c shr 16) and 0xFF
                        g += (c shr 8) and 0xFF
                        b += c and 0xFF
                        count++
                    }
                    tmp[rowOffset + x] = (0xFF shl 24) or ((r / count) shl 16) or ((g / count) shl 8) or (b / count)
                }
            }
            // Vertical pass
            for (x in 0 until w) {
                for (y in 0 until h) {
                    var r = 0
                    var g = 0
                    var b = 0
                    var count = 0
                    val start = max(0, y - radius)
                    val end = min(h - 1, y + radius)
                    for (ky in start..end) {
                        val c = tmp[ky * w + x]
                        r += (c shr 16) and 0xFF
                        g += (c shr 8) and 0xFF
                        b += c and 0xFF
                        count++
                    }
                    pix[y * w + x] = (0xFF shl 24) or ((r / count) shl 16) or ((g / count) shl 8) or (b / count)
                }
            }
        }

        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        out.setPixels(pix, 0, w, 0, 0, w, h)
        return out
    }
}
