package io.github.snvishna.frameshift

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.wallpaper.DetailMap
import io.github.snvishna.frameshift.wallpaper.FaceAwareCrop
import io.github.snvishna.frameshift.wallpaper.FitGeometry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FitGeometryTest {

    /** A typical modern phone, 1080 x 2400. */
    private val phone = 1080f / 2400f

    private fun smartFills(w: Int, h: Int, faces: List<Rect> = emptyList()) =
        FitGeometry.fillsScreen(WallpaperScaleMode.SMART_FIT, w, h, phone, faces)

    @Test
    fun `Smart Fit fills the screen with 9x16 and 3x4 photos`() {
        assertTrue("9:16", smartFills(900, 1600))
        assertTrue("3:4 without faces keeps 60% of the width", smartFills(1500, 2000))
    }

    @Test
    fun `Smart Fit fills with a square photo only when the faces fit`() {
        assertFalse("square without faces would lose more than half", smartFills(2000, 2000))
        val centredFace = listOf(Rect(850, 600, 1150, 950))
        assertTrue(smartFills(2000, 2000, centredFace))
        val spreadGroup = listOf(Rect(150, 700, 450, 1000), Rect(1550, 700, 1850, 1000))
        assertFalse("a group wider than the crop is shown whole", smartFills(2000, 2000, spreadGroup))
    }

    @Test
    fun `Smart Fit shows landscapes whole, even with a face`() {
        assertFalse(smartFills(4000, 3000))
        assertFalse(smartFills(4000, 3000, listOf(Rect(1800, 1000, 2200, 1500))))
        assertFalse(smartFills(1920, 1080))
    }

    @Test
    fun `fill and fit modes ignore the photo's shape`() {
        assertTrue(FitGeometry.fillsScreen(WallpaperScaleMode.FILL_CROP, 4000, 3000, phone, emptyList()))
        assertFalse(FitGeometry.fillsScreen(WallpaperScaleMode.FIT_BLUR, 900, 1600, phone, emptyList()))
        assertFalse(FitGeometry.fillsScreen(WallpaperScaleMode.FIT_SOLID, 900, 1600, phone, emptyList()))
    }

    @Test
    fun `the slider zooms from the whole photo to filling the screen`() {
        val whole = FitGeometry.framedLayout(2000, 2000, 1080, 2400, 0f, emptyList())
        assertEquals(Rect(0, 0, 2000, 2000), whole.src)
        assertEquals(1080f, whole.dst.width(), 0.5f)
        assertEquals(1080f, whole.dst.height(), 0.5f)
        assertEquals((2400f - 1080f) / 2f, whole.dst.top, 0.5f)

        val half = FitGeometry.framedLayout(2000, 2000, 1080, 2400, 0.5f, emptyList())
        assertTrue("taller than the whole photo", half.dst.height() > 1080f && half.dst.height() < 2400f)
        assertEquals("still as wide as the screen", 1080f, half.dst.width(), 0.5f)
        assertTrue("the sides are cropped", half.src.width() < 2000)

        val full = FitGeometry.framedLayout(2000, 2000, 1080, 2400, 1f, emptyList())
        assertEquals(2400f, full.dst.height(), 0.5f)
        assertEquals(0f, full.dst.top, 0.5f)
    }

    @Test
    fun `zoomed crops keep the face in view`() {
        val face = Rect(1500, 800, 1800, 1100)
        val layout = FitGeometry.framedLayout(2000, 2000, 1080, 2400, 0.7f, listOf(face))
        assertTrue("crop ${layout.src} keeps $face", layout.src.contains(face))
    }

    @Test
    fun `faces are looked for only when they can change the result`() {
        assertFalse("photo already the screen's shape", FitGeometry.mayCrop(WallpaperScaleMode.SMART_FIT, 1080, 2400, phone, 0.3f))
        assertFalse("whole photo, no zoom", FitGeometry.mayCrop(WallpaperScaleMode.FIT_BLUR, 4000, 3000, phone, 0f))
        assertTrue(FitGeometry.mayCrop(WallpaperScaleMode.FIT_BLUR, 4000, 3000, phone, 0.4f))
        assertTrue(FitGeometry.mayCrop(WallpaperScaleMode.SMART_FIT, 2000, 2000, phone, 0f))
        assertTrue(FitGeometry.mayCrop(WallpaperScaleMode.FILL_CROP, 4000, 3000, phone, 0f))
    }

    // --- Detail-aware framing ---------------------------------------------------------------------

    /** A plain grey photo with a busy checkerboard in [busy]. */
    private fun photoWithDetail(w: Int, h: Int, busy: Rect): DetailMap {
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.rgb(120, 130, 140)) }
        val cell = 20
        for (y in busy.top until busy.bottom step cell) for (x in busy.left until busy.right step cell) {
            val color = if ((x / cell + y / cell) % 2 == 0) Color.WHITE else Color.BLACK
            for (dy in 0 until cell) for (dx in 0 until cell) bitmap.setPixel(x + dx, y + dy, color)
        }
        return DetailMap.of(bitmap)
    }

    @Test
    fun `a 3x4 photo fills the screen only when the crop keeps its subject`() {
        val centred = photoWithDetail(600, 800, Rect(220, 200, 380, 700))
        assertTrue(FitGeometry.fillsScreen(WallpaperScaleMode.SMART_FIT, 600, 800, phone, emptyList(), centred))

        val edgeToEdge = photoWithDetail(600, 800, Rect(0, 300, 600, 700))
        assertFalse(
            "filling would cut off both ends of the subject",
            FitGeometry.fillsScreen(WallpaperScaleMode.SMART_FIT, 600, 800, phone, emptyList(), edgeToEdge)
        )
    }

    @Test
    fun `a crop without faces follows an off-centre subject`() {
        val subject = Rect(560, 100, 740, 500)
        val detail = photoWithDetail(800, 600, subject)
        val crop = FaceAwareCrop.computeCropRect(800, 600, phone, emptyList(), detail)
        assertTrue("crop $crop keeps $subject", crop.left <= subject.left && crop.right >= subject.right)
    }

    @Test
    fun `the default zoom never cuts much detail, and the full slider still fills`() {
        val detail = photoWithDetail(800, 600, Rect(0, 200, 800, 400))
        val plain = FitGeometry.framedLayout(800, 600, 1080, 2400, 0.3f, emptyList())
        val careful = FitGeometry.framedLayout(800, 600, 1080, 2400, 0.3f, emptyList(), detail)
        assertTrue(careful.src.width() > plain.src.width())
        assertTrue("keeps ${careful.src}", detail.kept(careful.src, 800, 600) >= 0.93f)

        val full = FitGeometry.framedLayout(800, 600, 1080, 2400, 1f, emptyList(), detail)
        assertEquals(2400f, full.dst.height(), 0.5f)
    }

    @Test
    fun `faces outweigh everything else`() {
        val bitmap = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        val detail = DetailMap.of(bitmap, listOf(Rect(0, 200, 100, 300)))
        assertTrue(detail.kept(Rect(0, 0, 200, 600), 800, 600) > 0.6f)
        assertTrue(detail.kept(Rect(200, 0, 800, 600), 800, 600) < 0.4f)
    }
}
