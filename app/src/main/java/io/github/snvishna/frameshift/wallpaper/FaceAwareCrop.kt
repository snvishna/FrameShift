package io.github.snvishna.frameshift.wallpaper

import android.graphics.Bitmap
import android.graphics.Rect
import android.util.Log
import androidx.core.graphics.scale
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Finds faces in a photo so cropping can keep them in frame. */
fun interface FaceLocator {
    /** Face bounds in [bitmap]'s pixel coordinates; empty when none are found or detection fails. */
    suspend fun locateFaces(bitmap: Bitmap): List<Rect>
}

/**
 * On-device face detection with ML Kit, via Google Play services. Nothing leaves the phone. The
 * model is delivered by Play services (see the `com.google.mlkit.vision.DEPENDENCIES` manifest
 * entry), which keeps the APK small; until it is available, or on devices without Play services,
 * detection returns no faces and cropping falls back to the composition heuristic.
 */
class MlKitFaceLocator : FaceLocator {

    private val options = FaceDetectorOptions.Builder()
        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
        .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_NONE)
        .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
        .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
        .setMinFaceSize(MIN_FACE_SIZE)
        .build()

    override suspend fun locateFaces(bitmap: Bitmap): List<Rect> {
        // Detection on a ~720 px copy is as accurate for framing and several times faster.
        val scale = min(1f, DETECTION_MAX_DIMENSION / max(bitmap.width, bitmap.height).toFloat())
        val input = if (scale < 1f) {
            bitmap.scale(
                (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                (bitmap.height * scale).roundToInt().coerceAtLeast(1)
            )
        } else {
            bitmap
        }
        var detector: FaceDetector? = null
        return try {
            // Inside the try: without Play services ML Kit fails here, and a wallpaper change must
            // never fail because of face detection.
            val client = FaceDetection.getClient(options).also { detector = it }
            // Called on Dispatchers.IO from WallpaperApplier; Tasks.await must not run on the main thread.
            Tasks.await(client.process(InputImage.fromBitmap(input, 0)), TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .map { face ->
                    val box = face.boundingBox
                    Rect(
                        (box.left / scale).roundToInt(),
                        (box.top / scale).roundToInt(),
                        (box.right / scale).roundToInt(),
                        (box.bottom / scale).roundToInt()
                    )
                }
        } catch (e: Exception) {
            Log.w(TAG, "Face detection unavailable; using default framing", e)
            emptyList()
        } finally {
            detector?.close()
            if (input !== bitmap) input.recycle()
        }
    }

    private companion object {
        const val TAG = "MlKitFaceLocator"
        const val DETECTION_MAX_DIMENSION = 720f
        const val MIN_FACE_SIZE = 0.08f
        const val TIMEOUT_SECONDS = 5L
    }
}

/** Chooses which part of a photo to keep when it is cropped to the screen's aspect ratio. */
object FaceAwareCrop {

    /** Faces smaller than this share of the largest face's area are treated as background people. */
    private const val BACKGROUND_FACE_AREA_RATIO = 0.12f

    /** Room kept above a face box for hair and forehead, as a share of the face height. */
    private const val HEADROOM = 0.45f

    /** Room kept below a face box for the chin and neck, as a share of the face height. */
    private const val CHIN_ROOM = 0.25f

    /** Room kept beside a face box, as a share of the face width. */
    private const val SIDE_ROOM = 0.2f

    /** Where faces sit in a vertical crop: just above the middle, below the lock-screen clock. */
    private const val FACE_VERTICAL_ANCHOR = 0.42f

    /** Without faces, vertical crops keep the area 36% of the way down, where subjects usually are. */
    private const val DEFAULT_VERTICAL_FOCUS = 0.36f

    /**
     * Returns the source rectangle with aspect ratio [targetRatio] (width / height) to draw.
     *
     * With faces, the crop is placed so every prominent face, with room for hair and chin, stays in
     * frame. If they cannot all fit, it keeps the largest face. Without faces it follows [detail],
     * or keeps the horizontal centre or the upper-middle band when there is none.
     */
    fun computeCropRect(
        srcW: Int,
        srcH: Int,
        targetRatio: Float,
        faces: List<Rect>,
        detail: DetailMap? = null
    ): Rect {
        val srcRatio = srcW.toFloat() / srcH.coerceAtLeast(1).toFloat()
        val candidates = subjectCandidates(faces, srcW, srcH)

        return if (srcRatio > targetRatio) {
            val cropW = (srcH * targetRatio).roundToInt().coerceIn(1, srcW)
            val subject = candidates.firstOrNull { it.width() * (1f + 2f * SIDE_ROOM) <= cropW }
                ?: candidates.lastOrNull()
            val left = if (subject == null) {
                startOf(detail, horizontal = true, cropSize = cropW, srcSize = srcW, default = (srcW - cropW) / 2)
            } else {
                place(
                    start = subject.left - subject.width() * SIDE_ROOM,
                    end = subject.right + subject.width() * SIDE_ROOM,
                    anchor = subject.exactCenterX(),
                    anchorFraction = 0.5f,
                    cropSize = cropW,
                    srcSize = srcW
                )
            }
            Rect(left, 0, left + cropW, srcH)
        } else {
            val cropH = (srcW / targetRatio).roundToInt().coerceIn(1, srcH)
            val subject = candidates.firstOrNull { it.height() * (1f + HEADROOM + CHIN_ROOM) <= cropH }
                ?: candidates.lastOrNull()
            val top = if (subject == null) {
                startOf(
                    detail, horizontal = false, cropSize = cropH, srcSize = srcH,
                    default = ((srcH - cropH).coerceAtLeast(0) * DEFAULT_VERTICAL_FOCUS).roundToInt()
                )
            } else {
                place(
                    start = subject.top - subject.height() * HEADROOM,
                    end = subject.bottom + subject.height() * CHIN_ROOM,
                    anchor = subject.exactCenterY(),
                    anchorFraction = FACE_VERTICAL_ANCHOR,
                    cropSize = cropH,
                    srcSize = srcH
                )
            }
            Rect(0, top, srcW, top + cropH)
        }
    }

    private fun startOf(detail: DetailMap?, horizontal: Boolean, cropSize: Int, srcSize: Int, default: Int): Int {
        if (detail == null) return default
        val start = detail.bestStart(horizontal, cropSize.toFloat() / srcSize, default.toFloat() / srcSize)
        return (start * srcSize).roundToInt().coerceIn(0, (srcSize - cropSize).coerceAtLeast(0))
    }

    /**
     * What the crop should keep, in order of preference: the bounds of all prominent faces, then
     * the largest face alone (used when the group is spread wider than the crop). Empty without faces.
     */
    internal fun subjectCandidates(faces: List<Rect>, srcW: Int, srcH: Int): List<Rect> {
        val inImage = faces.mapNotNull { face ->
            Rect(face).takeIf { it.intersect(0, 0, srcW, srcH) && !it.isEmpty }
        }
        val largest = inImage.maxByOrNull { it.area() } ?: return emptyList()
        val prominent = inImage.filter { it.area() >= largest.area() * BACKGROUND_FACE_AREA_RATIO }
        val group = Rect(prominent.first()).apply { prominent.drop(1).forEach { union(it) } }
        return if (group == largest) listOf(largest) else listOf(group, largest)
    }

    /**
     * Positions a crop of [cropSize] along one axis of length [srcSize]: puts [anchor] at
     * [anchorFraction] of the crop, then shifts it as little as needed to contain [start]..[end].
     * When that span is larger than the crop, the leading edge (top of the head) wins.
     */
    private fun place(
        start: Float,
        end: Float,
        anchor: Float,
        anchorFraction: Float,
        cropSize: Int,
        srcSize: Int
    ): Int {
        val maxOffset = (srcSize - cropSize).coerceAtLeast(0)
        var offset = anchor - cropSize * anchorFraction
        val mustStartBefore = start // offset <= start keeps the leading edge
        val mustEndAfter = end - cropSize // offset >= end - cropSize keeps the trailing edge
        offset = if (mustEndAfter <= mustStartBefore) {
            offset.coerceIn(mustEndAfter, mustStartBefore)
        } else {
            // The subject is larger than the crop: keep its leading edge, centred if possible.
            min(mustStartBefore, (start + end - cropSize) / 2f)
        }
        return offset.roundToInt().coerceIn(0, maxOffset)
    }

    private fun Rect.area(): Long = width().toLong() * height().toLong()
}
