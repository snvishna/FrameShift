package io.github.snvishna.frameshift

import android.app.Activity
import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.provider.MediaStore
import androidx.test.core.app.ApplicationProvider
import io.github.snvishna.frameshift.ui.PickPhotosContract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PickPhotosContractTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun `uses Google Photos' own picker when it is installed`() {
        val pm = shadowOf(context.packageManager)
        val component = ComponentName(PickPhotosContract.GOOGLE_PHOTOS_PACKAGE, "com.google.android.apps.photos.picker.Picker")
        pm.addActivityIfNotPresent(component)
        pm.addIntentFilterForActivity(
            component,
            IntentFilter(Intent.ACTION_GET_CONTENT).apply {
                addCategory(Intent.CATEGORY_DEFAULT)
                addCategory(Intent.CATEGORY_OPENABLE)
                addDataType("image/*")
            }
        )

        val intent = PickPhotosContract().createIntent(context, Unit)

        assertEquals(Intent.ACTION_GET_CONTENT, intent.action)
        assertEquals(PickPhotosContract.GOOGLE_PHOTOS_PACKAGE, intent.`package`)
        assertTrue(intent.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false))
    }

    @Test
    fun `falls back to Android's photo picker without Google Photos`() {
        val intent = PickPhotosContract().createIntent(context, Unit)

        assertTrue(intent.`package` != PickPhotosContract.GOOGLE_PHOTOS_PACKAGE)
        assertEquals(MediaStore.ACTION_PICK_IMAGES, intent.action)
    }

    @Test
    fun `reads every selected photo once, from clip data or a single result`() {
        val a = Uri.parse("content://photos/a")
        val b = Uri.parse("content://photos/b")
        val many = Intent().apply {
            clipData = ClipData.newRawUri(null, a).apply { addItem(ClipData.Item(b)) }
            data = a
        }
        val contract = PickPhotosContract()

        assertEquals(listOf(a, b), contract.parseResult(Activity.RESULT_OK, many))
        assertEquals(listOf(b), contract.parseResult(Activity.RESULT_OK, Intent().setData(b)))
        assertEquals(emptyList<Uri>(), contract.parseResult(Activity.RESULT_CANCELED, many))
        assertEquals(emptyList<Uri>(), contract.parseResult(Activity.RESULT_OK, null))
    }
}
