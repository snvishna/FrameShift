package io.github.snvishna.frameshift.wallpaper

import android.app.WallpaperManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ImageDecoder
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager
import androidx.core.content.ContextCompat
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

open class WallpaperApplier(
    private val context: Context,
    private val faceLocator: FaceLocator = MlKitFaceLocator()
) {

    open suspend fun applyPhotoFile(
        filePath: String,
        flags: Int,
        scaleMode: WallpaperScaleMode,
        systemThemeMode: SystemThemeMode,
        dimAmount: Float
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val file = File(filePath)
        if (!file.exists() || file.length() == 0L) {
            return@withContext Result.failure(IllegalStateException(context.getString(R.string.error_photo_missing_from_cache)))
        }

        val (targetWidth, targetHeight) = resolveScreenSize()
        var decoded: Bitmap? = null
        var composed: Bitmap? = null
        try {
            decoded = decodeScaledBitmap(file, targetWidth, targetHeight)
                ?: return@withContext Result.failure(IllegalStateException(context.getString(R.string.error_decode_wallpaper)))

            // Face detection only matters when the photo will be cropped to fill the screen.
            val faces = if (willCrop(decoded, targetWidth, targetHeight, scaleMode)) {
                faceLocator.locateFaces(decoded)
            } else {
                emptyList()
            }

            val isSystemDark = isSystemInDarkMode()
            composed = composeWallpaperBitmap(
                source = decoded,
                targetWidth = targetWidth,
                targetHeight = targetHeight,
                scaleMode = scaleMode,
                systemThemeMode = systemThemeMode,
                isSystemDark = isSystemDark,
                dimAmount = dimAmount,
                faces = faces
            )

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
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            if (composed != null && composed !== decoded) {
                composed.recycle()
            }
            decoded?.recycle()
        }
    }

    private fun isSystemInDarkMode(): Boolean {
        val nightMask = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightMask == Configuration.UI_MODE_NIGHT_YES
    }

    private fun resolveScreenSize(): Pair<Int, Int> {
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

    private fun decodeScaledBitmap(file: File, reqWidth: Int, reqHeight: Int): Bitmap? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val decoded = runCatching {
                val source = ImageDecoder.createSource(file)
                ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    val srcW = info.size.width.coerceAtLeast(1)
                    val srcH = info.size.height.coerceAtLeast(1)
                    val maxDim = max(reqWidth, reqHeight).toFloat()
                    val srcMax = max(srcW, srcH).toFloat()
                    if (srcMax > maxDim * 1.25f) {
                        val scale = (maxDim * 1.25f) / srcMax
                        decoder.setTargetSize(
                            (srcW * scale).roundToInt().coerceAtLeast(1),
                            (srcH * scale).roundToInt().coerceAtLeast(1)
                        )
                    }
                }
            }.getOrNull()
            if (decoded != null) return decoded
        }

        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        val sampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, reqWidth, reqHeight)
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
    }

    private fun calculateInSampleSize(srcW: Int, srcH: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (srcH > reqH || srcW > reqW) {
            val halfH = srcH / 2
            val halfW = srcW / 2
            while ((halfH / inSampleSize) >= reqH && (halfW / inSampleSize) >= reqW) {
                inSampleSize *= 2
            }
        }
        return inSampleSize.coerceAtLeast(1)
    }

    private fun composeWallpaperBitmap(
        source: Bitmap,
        targetWidth: Int,
        targetHeight: Int,
        scaleMode: WallpaperScaleMode,
        systemThemeMode: SystemThemeMode,
        isSystemDark: Boolean,
        dimAmount: Float,
        faces: List<Rect>
    ): Bitmap {
        val output = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)

        val srcRatio = source.width.toFloat() / source.height.coerceAtLeast(1).toFloat()
        val targetRatio = targetWidth.toFloat() / targetHeight.coerceAtLeast(1).toFloat()

        val themeColorFilter = buildSystemThemeColorFilter(systemThemeMode, isSystemDark)
        val photoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = themeColorFilter
        }

        val shouldUseAmbientFrame = usesAmbientFrame(scaleMode, srcRatio, targetRatio)

        if (shouldUseAmbientFrame) {
            if (scaleMode == WallpaperScaleMode.FIT_SOLID) {
                canvas.drawColor(resolveSolidBackdropColor(systemThemeMode, isSystemDark))
            } else {
                drawBlurredBackdrop(canvas, source, targetWidth, targetHeight, systemThemeMode, isSystemDark)
            }

            // Fit entire image cleanly inside screen with subtle breathing margin on wide shots
            val horizontalPad = if (srcRatio > 1.05f) (targetWidth * 0.025f) else 0f
            val availW = targetWidth - horizontalPad * 2f
            val availH = targetHeight.toFloat()
            val fitScale = min(availW / source.width, availH / source.height)
            val drawW = source.width * fitScale
            val drawH = source.height * fitScale
            val left = (targetWidth - drawW) / 2f
            // Position slightly below lock-screen clock zone if vertical space is generous
            val freeVertical = targetHeight - drawH
            val top = if (freeVertical > targetHeight * 0.22f) {
                (freeVertical * 0.52f)
            } else {
                freeVertical / 2f
            }

            // Soft elevation shadow behind framed photo
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(if (isSystemDark) 130 else 60, 0, 0, 0)
            }
            val dstRect = RectF(left, top, left + drawW, top + drawH)
            canvas.drawRoundRect(
                RectF(dstRect.left - 4f, dstRect.top + 10f, dstRect.right + 4f, dstRect.bottom + 14f),
                24f,
                24f,
                shadowPaint
            )

            // Draw full uncropped sharp photo
            canvas.drawBitmap(source, null, dstRect, photoPaint)
        } else {
            // Fill the screen, keeping detected faces (or, without faces, the upper-middle band) in frame
            val srcRect = FaceAwareCrop.computeCropRect(source.width, source.height, targetRatio, faces)
            val dstRect = Rect(0, 0, targetWidth, targetHeight)
            canvas.drawBitmap(source, srcRect, dstRect, photoPaint)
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

    private fun willCrop(source: Bitmap, targetWidth: Int, targetHeight: Int, scaleMode: WallpaperScaleMode): Boolean {
        val srcRatio = source.width.toFloat() / source.height.coerceAtLeast(1).toFloat()
        val targetRatio = targetWidth.toFloat() / targetHeight.coerceAtLeast(1).toFloat()
        return !usesAmbientFrame(scaleMode, srcRatio, targetRatio)
    }

    /** Whether the whole photo is shown over a backdrop (true) or cropped to fill the screen (false). */
    private fun usesAmbientFrame(scaleMode: WallpaperScaleMode, srcRatio: Float, targetRatio: Float): Boolean =
        when (scaleMode) {
            WallpaperScaleMode.SMART_FIT -> srcRatio > targetRatio * 1.28f || srcRatio < targetRatio * 0.65f
            WallpaperScaleMode.FIT_BLUR -> true
            WallpaperScaleMode.FIT_SOLID -> true
            WallpaperScaleMode.FILL_CROP -> false
        }

    private fun drawBlurredBackdrop(
        canvas: Canvas,
        source: Bitmap,
        targetWidth: Int,
        targetHeight: Int,
        systemThemeMode: SystemThemeMode,
        isSystemDark: Boolean
    ) {
        // Downscale sharply to ~48px wide, apply fast multi-pass box blur, then scale smoothly up
        val tinyW = 48
        val tinyH = ((targetHeight.toFloat() / targetWidth.toFloat()) * tinyW).roundToInt().coerceIn(48, 128)
        val tiny = Bitmap.createScaledBitmap(source, tinyW, tinyH, true)
        val blurred = fastBoxBlur(tiny, radius = 4)
        if (blurred !== tiny) tiny.recycle()

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(blurred, null, Rect(0, 0, targetWidth, targetHeight), bgPaint)
        blurred.recycle()

        // Harmonize ambient backdrop brightness with system theme
        val overlayColor = when {
            systemThemeMode == SystemThemeMode.ORIGINAL -> Color.argb(95, 10, 12, 16)
            isSystemDark -> {
                val base = resolveSystemNeutralColor(dark = true)
                Color.argb(140, Color.red(base), Color.green(base), Color.blue(base))
            }
            else -> {
                val base = resolveSystemNeutralColor(dark = false)
                Color.argb(115, Color.red(base), Color.green(base), Color.blue(base))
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
