package io.github.snvishna.frameshift.wallpaper

import android.graphics.Bitmap
import android.graphics.Rect
import androidx.core.graphics.scale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Where the interesting parts of a photo are, as the share of its detail in each column and row.
 * Edges and colours that stand out count; plain sky, walls and water hardly do. It lets cropping
 * work for photos without faces: a crop can be placed over the subject, and [kept] says how much
 * of what matters a crop would lose.
 */
class DetailMap internal constructor(columns: FloatArray, rows: FloatArray) {

    private val columnSums = cumulative(columns)
    private val rowSums = cumulative(rows)

    /** The share (0 to 1) of the photo's detail inside [crop] of a [srcW] x [srcH] photo. */
    fun kept(crop: Rect, srcW: Int, srcH: Int): Float =
        share(columnSums, crop.left.toFloat() / srcW, crop.right.toFloat() / srcW) *
            share(rowSums, crop.top.toFloat() / srcH, crop.bottom.toFloat() / srcH)

    /**
     * Where a crop [cropFraction] of the photo's width (or height, when not [horizontal]) should
     * start, 0 to 1. Keeps the most detail; near ties stay close to [defaultStart].
     */
    fun bestStart(horizontal: Boolean, cropFraction: Float, defaultStart: Float): Float {
        val sums = if (horizontal) columnSums else rowSums
        val room = (1f - cropFraction).coerceAtLeast(0f)
        var best = defaultStart
        var bestScore = Float.NEGATIVE_INFINITY
        for (step in 0..PLACEMENT_STEPS) {
            val start = room * step / PLACEMENT_STEPS
            val score = share(sums, start, start + cropFraction) - OFF_DEFAULT_COST * abs(start - defaultStart)
            if (score > bestScore) {
                bestScore = score
                best = start
            }
        }
        return best
    }

    private fun share(sums: FloatArray, from: Float, to: Float): Float = (at(sums, to) - at(sums, from)).coerceIn(0f, 1f)

    /** The cumulative share up to [position] (0 to 1), interpolated between cells. */
    private fun at(sums: FloatArray, position: Float): Float {
        val x = position.coerceIn(0f, 1f) * (sums.size - 1)
        val i = x.toInt().coerceAtMost(sums.size - 2)
        return sums[i] + (sums[i + 1] - sums[i]) * (x - i)
    }

    private fun cumulative(values: FloatArray): FloatArray {
        val total = values.sum()
        val sums = FloatArray(values.size + 1)
        for (i in values.indices) {
            sums[i + 1] = sums[i] + if (total > 0f) values[i] / total else 1f / values.size
        }
        return sums
    }

    companion object {
        /** Cells along the photo's longer side. Enough to place a crop, and quick to work out. */
        private const val CELLS = 64
        private const val SAMPLES_PER_CELL = 4
        private const val PLACEMENT_STEPS = 48

        /** Detail a crop must gain to be worth moving by the whole photo. */
        private const val OFF_DEFAULT_COST = 0.12f

        /** Every cell counts a little, so large plain areas are not free to cut away. */
        private const val BASE_WEIGHT = 0.06f

        /** Together, the faces weigh this much compared with everything else in the photo. */
        private const val FACE_WEIGHT = 1.5f

        /** Measures [bitmap]; [faces] (in its pixels) count for more than anything else. */
        fun of(bitmap: Bitmap, faces: List<Rect> = emptyList()): DetailMap {
            val longer = max(bitmap.width, bitmap.height).coerceAtLeast(1).toFloat()
            val cols = (CELLS * bitmap.width / longer).roundToInt().coerceAtLeast(8)
            val rows = (CELLS * bitmap.height / longer).roundToInt().coerceAtLeast(8)
            val w = cols * SAMPLES_PER_CELL
            val h = rows * SAMPLES_PER_CELL
            val small = bitmap.scale(w, h)
            val pixels = IntArray(w * h)
            small.getPixels(pixels, 0, w, 0, 0, w, h)
            if (small !== bitmap) small.recycle()

            val weights = weigh(pixels, cols, rows)
            addFaces(weights, cols, rows, faces, bitmap.width, bitmap.height)

            val columnWeights = FloatArray(cols)
            val rowWeights = FloatArray(rows)
            for (y in 0 until rows) for (x in 0 until cols) {
                columnWeights[x] += weights[y * cols + x]
                rowWeights[y] += weights[y * cols + x]
            }
            return DetailMap(columnWeights, rowWeights)
        }

        /** The weight of each cell: its edges plus how far its colour is from the photo's average. */
        private fun weigh(pixels: IntArray, cols: Int, rows: Int): FloatArray {
            val n = cols * rows
            val r = FloatArray(n)
            val g = FloatArray(n)
            val b = FloatArray(n)
            val w = cols * SAMPLES_PER_CELL
            for (i in pixels.indices) {
                val cell = (i / w / SAMPLES_PER_CELL) * cols + (i % w) / SAMPLES_PER_CELL
                r[cell] += ((pixels[i] shr 16) and 0xFF).toFloat()
                g[cell] += ((pixels[i] shr 8) and 0xFF).toFloat()
                b[cell] += (pixels[i] and 0xFF).toFloat()
            }
            val samples = (SAMPLES_PER_CELL * SAMPLES_PER_CELL * 255).toFloat()
            for (i in 0 until n) { r[i] /= samples; g[i] /= samples; b[i] /= samples }
            val meanR = r.average().toFloat()
            val meanG = g.average().toFloat()
            val meanB = b.average().toFloat()

            val edges = FloatArray(n)
            val colours = FloatArray(n)
            for (y in 0 until rows) for (x in 0 until cols) {
                val i = y * cols + x
                val right = y * cols + min(x + 1, cols - 1)
                val below = min(y + 1, rows - 1) * cols + x
                edges[i] = distance(r, g, b, i, right) + distance(r, g, b, i, below)
                val dr = r[i] - meanR
                val dg = g[i] - meanG
                val db = b[i] - meanB
                colours[i] = sqrt(dr * dr + dg * dg + db * db)
            }
            val edgeScale = strong(edges)
            val colourScale = strong(colours)
            return FloatArray(n) { i ->
                BASE_WEIGHT + min(edges[i] / edgeScale, 1f) + 0.5f * square(min(colours[i] / colourScale, 1f))
            }
        }

        private fun distance(r: FloatArray, g: FloatArray, b: FloatArray, i: Int, j: Int): Float =
            abs(r[i] - r[j]) + abs(g[i] - g[j]) + abs(b[i] - b[j])

        /** A strong value in [values] (95th percentile), never so small that noise looks like detail. */
        private fun strong(values: FloatArray): Float =
            values.sortedArray()[(values.size * 95 / 100).coerceAtMost(values.size - 1)].coerceAtLeast(0.08f)

        private fun square(x: Float) = x * x

        private fun addFaces(weights: FloatArray, cols: Int, rows: Int, faces: List<Rect>, srcW: Int, srcH: Int) {
            val cells = HashSet<Int>()
            for (face in faces) {
                val left = (face.left * cols / srcW).coerceIn(0, cols - 1)
                val right = ((face.right * cols - 1) / srcW).coerceIn(left, cols - 1)
                val top = (face.top * rows / srcH).coerceIn(0, rows - 1)
                val bottom = ((face.bottom * rows - 1) / srcH).coerceIn(top, rows - 1)
                for (y in top..bottom) for (x in left..right) cells += y * cols + x
            }
            if (cells.isEmpty()) return
            val extra = weights.sum() * FACE_WEIGHT / cells.size
            for (cell in cells) weights[cell] += extra
        }
    }
}
