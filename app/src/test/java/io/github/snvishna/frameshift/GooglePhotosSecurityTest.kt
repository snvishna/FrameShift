package io.github.snvishna.frameshift

import io.github.snvishna.frameshift.data.photos.GooglePhotosApiFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GooglePhotosSecurityTest {

    @Test
    fun `isTrustedPickerUri accepts only HTTPS Google Photos picker hosts`() {
        assertTrue(GooglePhotosApiFactory.isTrustedPickerUri("https://photos.google.com/picker/session-123"))
        assertTrue(GooglePhotosApiFactory.isTrustedPickerUri("https://photospicker.googleapis.com/v1/sessions/abc"))

        // Reject insecure schemes and untrusted or spoofed domains
        assertFalse(GooglePhotosApiFactory.isTrustedPickerUri("http://photos.google.com/picker/session-123"))
        assertFalse(GooglePhotosApiFactory.isTrustedPickerUri("javascript:alert(1)"))
        assertFalse(GooglePhotosApiFactory.isTrustedPickerUri("https://photos.google.com.evil.example/picker"))
        assertFalse(GooglePhotosApiFactory.isTrustedPickerUri("https://example.com/photos"))
        assertFalse(GooglePhotosApiFactory.isTrustedPickerUri(""))
        assertFalse(GooglePhotosApiFactory.isTrustedPickerUri(null))
    }

    @Test
    fun `isTrustedMediaDownloadUrl allows only HTTPS Google media hosts`() {
        assertTrue(GooglePhotosApiFactory.isTrustedMediaDownloadUrl("https://lh3.googleusercontent.com/lr/abc=w1440-h3120"))
        assertTrue(GooglePhotosApiFactory.isTrustedMediaDownloadUrl("https://photospicker.googleapis.com/v1/mediaItems/bytes/1"))

        assertFalse(GooglePhotosApiFactory.isTrustedMediaDownloadUrl("http://lh3.googleusercontent.com/lr/abc"))
        assertFalse(GooglePhotosApiFactory.isTrustedMediaDownloadUrl("https://googleusercontent.com.attacker.test/img.jpg"))
        assertFalse(GooglePhotosApiFactory.isTrustedMediaDownloadUrl("https://169.254.169.254/latest/meta-data"))
        assertFalse(GooglePhotosApiFactory.isTrustedMediaDownloadUrl(null))
    }

    @Test
    fun `parseDurationSeconds clamps values safely between 2 and 30 seconds`() {
        assertEquals(5L, GooglePhotosApiFactory.parseDurationSeconds("5s", defaultSeconds = 4L))
        assertEquals(2L, GooglePhotosApiFactory.parseDurationSeconds("0.5s", defaultSeconds = 4L))
        assertEquals(30L, GooglePhotosApiFactory.parseDurationSeconds("120s", defaultSeconds = 4L))
        assertEquals(4L, GooglePhotosApiFactory.parseDurationSeconds("invalid", defaultSeconds = 4L))
        assertEquals(4L, GooglePhotosApiFactory.parseDurationSeconds(null, defaultSeconds = 4L))
    }
}
