package io.github.snvishna.frameshift

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import io.github.snvishna.frameshift.data.work.GooglePhotosImportWorker
import io.github.snvishna.frameshift.data.work.ImportWork
import io.github.snvishna.frameshift.data.work.LocalFolderLinkWorker
import io.github.snvishna.frameshift.data.work.SystemPickerImportWorker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File

/**
 * Result mapping of the background import workers: success outputs (album id, counts), the
 * "set as active album if none" side effect, and failure messages surfaced to the UI.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ImportWorkersTest {

    private lateinit var context: Context
    private val container get() = (context as FrameShiftApplication).container

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        // DataStore state can outlive a single Robolectric test; start without an active album.
        runBlocking { container.settingsRepository.setActiveAlbum(null) }
    }

    @Test
    fun `system picker worker copies photos, reports counts and sets active album`() = runBlocking {
        val uris = listOf(Uri.parse("content://test.photos/image/1"), Uri.parse("content://test.photos/image/2"))
        val resolver = shadowOf(context.contentResolver)
        uris.forEach { resolver.registerInputStream(it, ByteArrayInputStream(ByteArray(64) { 7 })) }
        val listFile = File(ImportWork.pendingImportsDir(context).apply { mkdirs() }, "test.txt")
        listFile.writeText(uris.joinToString("\n"))
        assertEquals(null, container.settingsRepository.getCurrentSettings().activeAlbumId)

        val worker = TestListenableWorkerBuilder<SystemPickerImportWorker>(context)
            .setInputData(
                workDataOf(
                    ImportWork.KEY_URI_LIST_FILE to listFile.name,
                    ImportWork.KEY_ALBUM_NAME to "Picked"
                )
            )
            .build()
        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Success)
        val albumId = result.outputData.getLong(ImportWork.KEY_ALBUM_ID, ImportWork.NO_ALBUM)
        assertTrue(albumId > 0L)
        assertEquals(2, result.outputData.getInt(ImportWork.KEY_IMPORTED_COUNT, -1))
        assertEquals(2, container.albumRepository.getPhotosInAlbum(albumId).size)
        assertEquals(albumId, container.settingsRepository.settingsFlow.first().activeAlbumId)
        assertFalse("URI list is cleaned up", listFile.exists())
    }

    @Test
    fun `system picker worker fails when its URI list is gone`() = runBlocking {
        val worker = TestListenableWorkerBuilder<SystemPickerImportWorker>(context)
            .setInputData(workDataOf(ImportWork.KEY_URI_LIST_FILE to "missing.txt"))
            .build()
        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Failure)
        assertTrue(result.outputData.getString(ImportWork.KEY_ERROR).orEmpty().startsWith("Failed to import photos"))
    }

    @Test
    fun `local folder worker maps repository failure to an error message`() = runBlocking {
        val worker = TestListenableWorkerBuilder<LocalFolderLinkWorker>(context)
            .setInputData(
                workDataOf(
                    ImportWork.KEY_TREE_URI to "content://com.android.externalstorage.documents/tree/primary%3APictures",
                    ImportWork.KEY_TARGET_ALBUM_ID to 987_654L
                )
            )
            .build()
        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Failure)
        assertEquals("Album not found.", result.outputData.getString(ImportWork.KEY_ERROR))
        assertEquals(null, container.settingsRepository.getCurrentSettings().activeAlbumId)
    }

    @Test
    fun `local folder worker fails without a tree uri`() = runBlocking {
        val result = TestListenableWorkerBuilder<LocalFolderLinkWorker>(context).build().doWork()

        assertTrue(result is ListenableWorker.Result.Failure)
        assertEquals("Failed to link local folder.", result.outputData.getString(ImportWork.KEY_ERROR))
    }

    @Test
    fun `google photos worker fails fast without a session or token`() = runBlocking {
        val result = TestListenableWorkerBuilder<GooglePhotosImportWorker>(context)
            .setInputData(workDataOf(ImportWork.KEY_SESSION_ID to "abc"))
            .build()
            .doWork()

        assertTrue(result is ListenableWorker.Result.Failure)
        assertEquals(
            "Google Photos session is missing. Please try again.",
            result.outputData.getString(ImportWork.KEY_ERROR)
        )
    }
}
