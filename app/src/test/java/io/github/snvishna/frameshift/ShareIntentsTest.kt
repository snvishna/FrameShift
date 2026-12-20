package io.github.snvishna.frameshift

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.core.content.pm.ShortcutManagerCompat
import io.github.snvishna.frameshift.ui.share.ShareShortcuts
import io.github.snvishna.frameshift.ui.share.parseShareIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** What [parseShareIntent] keeps from a share intent. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShareIntentsTest {

    private val jpeg = Uri.parse("content://media/external/images/media/1")
    private val png = Uri.parse("content://media/external/images/media/2")
    private val video = Uri.parse("content://media/external/video/media/3")
    private val types = mapOf(jpeg to "image/jpeg", png to "image/png", video to "video/mp4")
    private val typeOf: (Uri) -> String? = { types[it] }

    @Test
    fun `single photo share is read`() {
        val intent = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, jpeg)
        val shared = parseShareIntent(intent, typeOf)
        assertEquals(listOf(jpeg), shared.uris)
        assertNull(shared.shortcutAlbumId)
    }

    @Test
    fun `multiple photos keep their order and drop repeats`() {
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE)
            .setType("image/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(png, jpeg, png))
        assertEquals(listOf(png, jpeg), parseShareIntent(intent, typeOf).uris)
    }

    @Test
    fun `videos and other files in a mixed share are ignored`() {
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE)
            .setType("*/*")
            .putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(jpeg, video, png))
        assertEquals(listOf(jpeg, png), parseShareIntent(intent, typeOf).uris)
    }

    @Test
    fun `unknown item type falls back to the intent type`() {
        val unknown = Uri.parse("content://files/doc/9")
        val asImages = Intent(Intent.ACTION_SEND).setType("image/*").putExtra(Intent.EXTRA_STREAM, unknown)
        val asAnything = Intent(Intent.ACTION_SEND).setType("*/*").putExtra(Intent.EXTRA_STREAM, unknown)
        assertEquals(listOf(unknown), parseShareIntent(asImages, typeOf).uris)
        assertTrue(parseShareIntent(asAnything, typeOf).uris.isEmpty())
    }

    @Test
    fun `file uris are refused`() {
        val file = Uri.parse("file:///data/data/io.github.snvishna.frameshift/databases/frameshift_gallery.db")
        val intent = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, file)
        assertTrue(parseShareIntent(intent, { "image/jpeg" }).uris.isEmpty())
    }

    @Test
    fun `empty, text-only and unrelated intents give nothing`() {
        assertTrue(parseShareIntent(null, typeOf).uris.isEmpty())
        assertTrue(parseShareIntent(Intent(Intent.ACTION_SEND).setType("image/*"), typeOf).uris.isEmpty())
        assertTrue(parseShareIntent(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "hi"), typeOf).uris.isEmpty())
        assertTrue(parseShareIntent(Intent(Intent.ACTION_VIEW, jpeg), typeOf).uris.isEmpty())
        assertTrue(parseShareIntent(Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/*"), typeOf).uris.isEmpty())
    }

    @Test
    fun `clip data is used when there is no stream extra`() {
        val intent = Intent(Intent.ACTION_SEND_MULTIPLE).setType("image/*").apply {
            clipData = ClipData.newRawUri(null, jpeg).apply { addItem(ClipData.Item(png)) }
        }
        assertEquals(listOf(jpeg, png), parseShareIntent(intent, typeOf).uris)
    }

    @Test
    fun `direct share target carries its album`() {
        val intent = Intent(Intent.ACTION_SEND).setType("image/jpeg").putExtra(Intent.EXTRA_STREAM, jpeg)
            .putExtra(ShortcutManagerCompat.EXTRA_SHORTCUT_ID, ShareShortcuts.shortcutId(42L))
        assertEquals(42L, parseShareIntent(intent, typeOf).shortcutAlbumId)

        val other = Intent(intent).putExtra(ShortcutManagerCompat.EXTRA_SHORTCUT_ID, "someone_else")
        assertNull(parseShareIntent(other, typeOf).shortcutAlbumId)
    }
}
