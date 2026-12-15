package io.github.snvishna.frameshift

import android.graphics.Rect
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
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
        assertFalse("photo already the screen's shape", FitGeometry.needsFaces(WallpaperScaleMode.SMART_FIT, 1080, 2400, phone, 0.3f))
        assertFalse("whole photo, no zoom", FitGeometry.needsFaces(WallpaperScaleMode.FIT_BLUR, 4000, 3000, phone, 0f))
        assertTrue(FitGeometry.needsFaces(WallpaperScaleMode.FIT_BLUR, 4000, 3000, phone, 0.4f))
        assertTrue(FitGeometry.needsFaces(WallpaperScaleMode.SMART_FIT, 2000, 2000, phone, 0f))
        assertTrue(FitGeometry.needsFaces(WallpaperScaleMode.FILL_CROP, 4000, 3000, phone, 0f))
    }
}
