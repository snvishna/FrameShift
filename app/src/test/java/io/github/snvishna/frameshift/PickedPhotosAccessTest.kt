package io.github.snvishna.frameshift

import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import io.github.snvishna.frameshift.data.local.AppDatabase
import io.github.snvishna.frameshift.data.repository.AlbumRepository
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Keeping picked photos readable for the background import. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PickedPhotosAccessTest {

    private val app: FrameShiftApplication = ApplicationProvider.getApplicationContext()
    private val uris = listOf(Uri.parse("content://photos/a"), Uri.parse("content://photos/b"))

    /** Records grants; [persistable] says whether the photo app offers persistable ones. */
    private class RecordingContext(base: Context, private val persistable: Boolean) : ContextWrapper(base) {
        val granted = mutableListOf<Uri>()
        val revoked = mutableListOf<Uri>()
        val persisted = mutableListOf<Uri>()

        override fun getContentResolver(): ContentResolver = object : ContentResolver(baseContext) {
            override fun takePersistableUriPermission(uri: Uri, modeFlags: Int) {
                if (!persistable) throw SecurityException("No persistable permission grants found")
                persisted += uri
            }

            override fun releasePersistableUriPermission(uri: Uri, modeFlags: Int) {
                if (!persisted.remove(uri)) throw SecurityException("No persistable permission grants found")
            }
        }

        override fun grantUriPermission(toPackage: String, uri: Uri, modeFlags: Int) {
            assertEquals(packageName, toPackage)
            granted += uri
        }

        override fun revokeUriPermission(uri: Uri, modeFlags: Int) {
            revoked += uri
        }
    }

    private fun repository(context: Context) = AlbumRepository(context, AppDatabase.getInstance(app).albumDao())

    @Test
    fun `photos without a persistable grant are granted to FrameShift itself, then given back`() {
        val context = RecordingContext(app, persistable = false)
        val repository = repository(context)

        repository.keepReadAccess(uris)
        assertEquals(uris, context.granted)

        repository.releaseReadAccess(uris)
        assertEquals(uris, context.revoked)
    }

    @Test
    fun `persistable grants are used when offered, and released`() {
        val context = RecordingContext(app, persistable = true)
        val repository = repository(context)

        repository.keepReadAccess(uris)
        assertEquals(uris, context.persisted)
        assertEquals(emptyList<Uri>(), context.granted)

        repository.releaseReadAccess(uris)
        assertEquals(emptyList<Uri>(), context.persisted)
    }
}
