package io.github.snvishna.frameshift

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import androidx.test.core.app.ApplicationProvider
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.wallpaper.FaceAwareCrop
import io.github.snvishna.frameshift.wallpaper.FaceLocator
import io.github.snvishna.frameshift.wallpaper.WallpaperApplier
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FaceAwareCropTest {

    // A 1080 x 2400 phone screen.
    private val phoneRatio = 1080f / 2400f

    @Test
    fun withoutFacesKeepsTheCentreOfWidePhotos() {
        val crop = FaceAwareCrop.computeCropRect(4000, 3000, phoneRatio, emptyList())
        assertEquals(3000, crop.height())
        assertEquals((4000 - crop.width()) / 2, crop.left)
    }

    @Test
    fun withoutFacesKeepsTheUpperMiddleOfTallPhotos() {
        // A 1:3 panorama-style portrait is taller than the screen.
        val crop = FaceAwareCrop.computeCropRect(1000, 3000, phoneRatio, emptyList())
        assertEquals(1000, crop.width())
        assertEquals(((3000 - crop.height()) * 0.36f).toInt(), crop.top)
    }

    @Test
    fun wideCropFollowsAnOffCentreFace() {
        // Landscape group shot with the only face near the right edge; a centred crop would miss it.
        val face = Rect(3300, 800, 3700, 1300)
        val crop = FaceAwareCrop.computeCropRect(4000, 3000, phoneRatio, listOf(face))
        assertContainsWithMargin(crop, face)
    }

    @Test
    fun tallCropKeepsHairAndChinOfAFaceNearTheTop() {
        // The heuristic band would start at ~36% and cut this face off.
        val face = Rect(400, 80, 600, 330)
        val crop = FaceAwareCrop.computeCropRect(1000, 3000, phoneRatio, listOf(face))
        assertTrue("crop $crop keeps the head", crop.top <= face.top)
        assertTrue("crop $crop keeps the chin", crop.bottom >= face.bottom)
        assertEquals("Clamped to the top of the photo", 0, crop.top)
    }

    @Test
    fun tallCropKeepsAFaceNearTheBottom() {
        val face = Rect(400, 2500, 600, 2750)
        val crop = FaceAwareCrop.computeCropRect(1000, 3000, phoneRatio, listOf(face))
        assertTrue(crop.top <= face.top && crop.bottom >= face.bottom)
    }

    @Test
    fun smallBackgroundFacesDoNotPullTheCrop() {
        val subject = Rect(600, 900, 1100, 1500)
        val stranger = Rect(3700, 1000, 3760, 1070) // under 12% of the subject's area
        val crop = FaceAwareCrop.computeCropRect(4000, 3000, phoneRatio, listOf(subject, stranger))
        assertContainsWithMargin(crop, subject)
        assertTrue("crop $crop ignores the background face", crop.right < stranger.left)
    }

    @Test
    fun keepsTheWholeGroupWhenItFits() {
        val left = Rect(1300, 1000, 1550, 1300)
        val right = Rect(1800, 1050, 2050, 1350)
        val crop = FaceAwareCrop.computeCropRect(4000, 3000, phoneRatio, listOf(left, right))
        assertContainsWithMargin(crop, left)
        assertContainsWithMargin(crop, right)
    }

    @Test
    fun keepsTheLargestFaceWhenTheGroupIsTooWide() {
        // Two people at opposite ends of a landscape photo cannot both fit a portrait crop.
        val small = Rect(200, 1000, 500, 1350)
        val large = Rect(3300, 900, 3700, 1400)
        val crop = FaceAwareCrop.computeCropRect(4000, 3000, phoneRatio, listOf(small, large))
        assertContainsWithMargin(crop, large)
    }

    @Test
    fun cropAlwaysHasTheScreenRatioAndStaysInsideThePhoto() {
        val faces = listOf(Rect(-100, -50, 200, 300), Rect(3900, 2800, 4200, 3200))
        for ((w, h) in listOf(4000 to 3000, 1000 to 3000, 3000 to 3000)) {
            val crop = FaceAwareCrop.computeCropRect(w, h, phoneRatio, faces)
            assertTrue(crop.left >= 0 && crop.top >= 0 && crop.right <= w && crop.bottom <= h)
            assertEquals(phoneRatio, crop.width().toFloat() / crop.height(), 0.01f)
        }
    }

    @Test
    fun detectsFacesOnlyWhenThePhotoMayBeCropped() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var detections = 0
        val applier = WallpaperApplier(context, FaceLocator { detections++; emptyList() })
        val landscape = File(context.cacheDir, "landscape.jpg").apply {
            val bitmap = Bitmap.createBitmap(400, 300, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
            outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        }

        for (mode in listOf(WallpaperScaleMode.FIT_BLUR, WallpaperScaleMode.FIT_SOLID)) {
            applier.applyPhotoFile(landscape.absolutePath, 1, mode, SystemThemeMode.ORIGINAL, 0f, fillAmount = 0f)
        }
        assertEquals("Shown whole without zoom, so nothing is detected", 0, detections)

        applier.applyPhotoFile(landscape.absolutePath, 1, WallpaperScaleMode.FIT_BLUR, SystemThemeMode.ORIGINAL, 0f, fillAmount = 0.5f)
        assertEquals("Zooming in crops, so faces are found", 1, detections)

        applier.applyPhotoFile(landscape.absolutePath, 1, WallpaperScaleMode.FILL_CROP, SystemThemeMode.ORIGINAL, 0f, fillAmount = 0f)
        assertEquals(2, detections)
    }

    private fun assertContainsWithMargin(crop: Rect, face: Rect) {
        assertTrue("crop $crop contains face $face", crop.contains(face))
    }
}
