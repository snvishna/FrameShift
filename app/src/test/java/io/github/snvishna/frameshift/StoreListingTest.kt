package io.github.snvishna.frameshift

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.File

/** Google Play's limits for the store listing, so a bad edit fails here and not in Play Console. */
class StoreListingTest {

    private val listing = File("../fastlane/metadata/android/en-US")

    private fun assertLength(file: String, max: Int) {
        val text = File(listing, file).readText().trim()
        assertTrue("$file has ${text.length} characters, allowed 1 to $max", text.length in 1..max)
    }

    /** Width, height and PNG color type (2 = RGB without alpha, 6 = RGB with alpha). */
    private fun png(file: File): Triple<Int, Int, Int> = DataInputStream(file.inputStream().buffered()).use {
        it.readFully(ByteArray(16))
        Triple(it.readInt(), it.readInt(), it.run { readByte(); readByte().toInt() })
    }

    @Test
    fun textsFit() {
        assertLength("title.txt", 30)
        assertLength("short_description.txt", 80)
        assertLength("full_description.txt", 4000)
        File(listing, "changelogs").listFiles().orEmpty().forEach { assertLength("changelogs/${it.name}", 500) }
    }

    @Test
    fun graphicsHaveTheRightSizes() {
        val icon = File(listing, "images/icon.png")
        assertEquals(512 to 512, png(icon).let { it.first to it.second })
        assertTrue(icon.length() <= 1024 * 1024)

        assertEquals("no alpha allowed", Triple(1024, 500, 2), png(File(listing, "images/featureGraphic.png")))

        val screenshots = File(listing, "images/phoneScreenshots").listFiles().orEmpty()
        assertTrue("Play takes 2 to 8 screenshots, found ${screenshots.size}", screenshots.size in 2..8)
        screenshots.forEach {
            assertEquals(it.name, 1080 to 1920, png(it).let { (w, h) -> w to h })
            assertTrue(it.length() <= 8 * 1024 * 1024)
        }
    }
}
