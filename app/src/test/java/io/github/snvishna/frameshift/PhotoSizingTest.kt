package io.github.snvishna.frameshift

import io.github.snvishna.frameshift.data.storage.PhotoSizing
import io.github.snvishna.frameshift.data.storage.PixelSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sizing rules for stored photos and decoded wallpapers (pure math). */
class PhotoSizingTest {

    // A 1080 x 2400 phone.
    private val screenW = 1080
    private val screenH = 2400

    @Test
    fun portraitPhotoIsStoredAtTheScreenHeight() {
        assertEquals(PixelSize(1800, 2400), PhotoSizing.coverSize(3000, 4000, screenW, screenH))
    }

    @Test
    fun landscapePhotoKeepsEnoughWidthToBeCroppedToFillThePortraitScreen() {
        val size = PhotoSizing.coverSize(4000, 3000, screenW, screenH)!!
        assertEquals(PixelSize(3200, 2400), size)
        // Cropped to the screen's shape it is still at least screen-sized: never upscaled.
        assertTrue(size.height >= screenH)
        assertTrue(size.height * screenW / screenH >= screenW)
    }

    @Test
    fun screenSidesInEitherOrderAreTreatedAsPortrait() {
        assertEquals(
            PhotoSizing.coverSize(4000, 3000, screenW, screenH),
            PhotoSizing.coverSize(4000, 3000, screenH, screenW)
        )
    }

    @Test
    fun smallPhotoIsNeverUpscaled() {
        assertNull(PhotoSizing.coverSize(800, 600, screenW, screenH))
        assertNull("exactly screen-sized stays as it is", PhotoSizing.coverSize(1080, 2400, screenW, screenH))
        // Narrower than the screen but taller: the width already needs every pixel.
        assertNull(PhotoSizing.coverSize(1000, 5000, screenW, screenH))
    }

    @Test
    fun twoHundredMegapixelPhotoShrinksToAFewMegapixels() {
        val size = PhotoSizing.coverSize(16320, 12240, screenW, screenH)!!
        assertEquals(PixelSize(3200, 2400), size)
        assertTrue(size.pixels < 8_000_000L)
    }

    @Test
    fun exifRotatedPhotoIsSizedUpright() {
        // Stored 4000 x 3000 with orientation 6 (rotate 90): seen as a 3000 x 4000 portrait.
        val upright = PhotoSizing.oriented(4000, 3000, exifOrientation = 6)
        assertEquals(PixelSize(3000, 4000), upright)
        assertEquals(PixelSize(1800, 2400), PhotoSizing.coverSize(upright.width, upright.height, screenW, screenH))
        // Orientations that do not rotate by 90 degrees keep the stored size.
        assertEquals(PixelSize(4000, 3000), PhotoSizing.oriented(4000, 3000, exifOrientation = 3))
    }

    @Test
    fun decodeSizeCoversTheScreenForLandscapePhotos() {
        // The old 1.25 x long-edge clamp decoded this at 3000 x 2250, short of 2400 high.
        val size = PhotoSizing.decodeSize(4000, 3000, screenW, screenH)!!
        assertEquals(PixelSize(3200, 2400), size)
        assertTrue(size.height >= screenH && size.width >= screenW)
    }

    @Test
    fun decodeSizeNeverUpscalesAndKeepsSmallPhotosWhole() {
        assertNull(PhotoSizing.decodeSize(800, 600, screenW, screenH))
        assertNull(PhotoSizing.decodeSize(1800, 2400, screenW, screenH))
    }

    @Test
    fun decodeSizeStaysWithinTheMemoryBudgetForPanoramas() {
        val size = PhotoSizing.decodeSize(40000, 4000, screenW, screenH, maxPixels = 16_000_000L)!!
        assertTrue(size.pixels <= 16_000_000L + 40000)
        assertEquals(10.0, size.width.toDouble() / size.height, 0.01)
    }

    @Test
    fun previewDecodeIsSmall() {
        assertEquals(PixelSize(720, 540), PhotoSizing.decodeSize(4000, 3000, 360, 540))
    }

    @Test
    fun sampleSizeStaysAtOrAboveTheTarget() {
        assertEquals(4, PhotoSizing.sampleSizeFor(16320, 12240, PixelSize(3200, 2400)))
        assertEquals(1, PhotoSizing.sampleSizeFor(4000, 3000, PixelSize(3200, 2400)))
        assertEquals(2, PhotoSizing.sampleSizeFor(4000, 3000, PixelSize(1800, 1350)))
    }
}
