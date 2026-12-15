package io.github.snvishna.frameshift.wallpaper

import android.graphics.Rect
import android.graphics.RectF
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Decides how a photo meets the screen: cropped to fill it, or shown whole (optionally zoomed in
 * part of the way) over a backdrop. Pure geometry, so it is easy to test.
 */
object FitGeometry {

    /** Photos this close to the screen's shape always fill it; the crop is barely noticeable. */
    private const val ALWAYS_FILL_KEEP = 0.88f

    /** Without faces, Smart Fit fills the screen when the crop keeps at least this share of the photo. */
    private const val FILL_KEEP_WITHOUT_FACES = 0.5f

    /** With faces, Smart Fit fills down to this share, as long as every prominent face stays in. */
    private const val FILL_KEEP_WITH_FACES = 0.4f

    /** Room kept around the group of faces when checking that a crop keeps them, as a share of its size. */
    private const val FACE_SIDE_ROOM = 0.1f
    private const val FACE_HEADROOM = 0.25f
    private const val FACE_CHIN_ROOM = 0.1f

    /** Share of the photo (by width or height, whichever is cropped) that filling the screen keeps. */
    fun keepFraction(srcW: Int, srcH: Int, targetRatio: Float): Float {
        val srcRatio = srcW.toFloat() / srcH.coerceAtLeast(1)
        return min(srcRatio, targetRatio) / max(srcRatio, targetRatio)
    }

    /** True when the photo should be cropped to fill the screen; false to show it (mostly) whole. */
    fun fillsScreen(
        mode: WallpaperScaleMode,
        srcW: Int,
        srcH: Int,
        targetRatio: Float,
        faces: List<Rect>
    ): Boolean = when (mode) {
        WallpaperScaleMode.FILL_CROP -> true
        WallpaperScaleMode.FIT_BLUR, WallpaperScaleMode.FIT_SOLID -> false
        WallpaperScaleMode.SMART_FIT -> smartFitFills(srcW, srcH, targetRatio, faces)
    }

    /** Whether the fill decision or the framed zoom could use face positions for this photo. */
    fun needsFaces(mode: WallpaperScaleMode, srcW: Int, srcH: Int, targetRatio: Float, fillAmount: Float): Boolean {
        val keep = keepFraction(srcW, srcH, targetRatio)
        if (keep >= 0.98f) return false
        return when (mode) {
            WallpaperScaleMode.FILL_CROP -> true
            WallpaperScaleMode.SMART_FIT -> keep >= FILL_KEEP_WITH_FACES || fillAmount > 0.01f
            WallpaperScaleMode.FIT_BLUR, WallpaperScaleMode.FIT_SOLID -> fillAmount > 0.01f
        }
    }

    private fun smartFitFills(srcW: Int, srcH: Int, targetRatio: Float, faces: List<Rect>): Boolean {
        val keep = keepFraction(srcW, srcH, targetRatio)
        if (keep >= ALWAYS_FILL_KEEP) return true
        val group = FaceAwareCrop.subjectCandidates(faces, srcW, srcH).firstOrNull()
            ?: return keep >= FILL_KEEP_WITHOUT_FACES
        if (keep < FILL_KEEP_WITH_FACES) return false
        val crop = FaceAwareCrop.computeCropRect(srcW, srcH, targetRatio, faces)
        val needed = Rect(
            (group.left - group.width() * FACE_SIDE_ROOM).roundToInt(),
            (group.top - group.height() * FACE_HEADROOM).roundToInt(),
            (group.right + group.width() * FACE_SIDE_ROOM).roundToInt(),
            (group.bottom + group.height() * FACE_CHIN_ROOM).roundToInt()
        )
        if (!needed.intersect(0, 0, srcW, srcH)) return false
        return crop.contains(needed)
    }

    /** Where a photo shown whole goes: [src] is the part of the photo drawn into [dst] on screen. */
    data class Framed(val src: Rect, val dst: RectF)

    /**
     * Lays out a photo shown whole. [fillAmount] zooms it from fitting the screen (0) toward
     * filling it (1); the zoom is spread evenly, so each step of the slider feels the same. Any
     * part that no longer fits is cropped around the faces.
     */
    fun framedLayout(
        srcW: Int,
        srcH: Int,
        targetW: Int,
        targetH: Int,
        fillAmount: Float,
        faces: List<Rect>
    ): Framed {
        val sw = srcW.coerceAtLeast(1).toFloat()
        val sh = srcH.coerceAtLeast(1).toFloat()
        val fitScale = min(targetW / sw, targetH / sh)
        val fillScale = max(targetW / sw, targetH / sh)
        val scale = fitScale * (fillScale / fitScale).pow(fillAmount.coerceIn(0f, 1f))
        val visibleW = min(sw * scale, targetW.toFloat())
        val visibleH = min(sh * scale, targetH.toFloat())

        val src = if (visibleW < sw * scale - 0.5f || visibleH < sh * scale - 0.5f) {
            FaceAwareCrop.computeCropRect(srcW, srcH, visibleW / visibleH, faces)
        } else {
            Rect(0, 0, srcW, srcH)
        }
        val left = (targetW - visibleW) / 2f
        val top = (targetH - visibleH) / 2f
        return Framed(src, RectF(left, top, left + visibleW, top + visibleH))
    }
}
