package io.github.snvishna.frameshift

import android.content.Context
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.work.ImportWork
import io.github.snvishna.frameshift.data.work.ShareImportWorker
import io.github.snvishna.frameshift.ui.share.ShareStaging
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File

/** Staging shared photos and importing them into an album. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShareImportWorkerTest {

    private lateinit var context: Context
    private val container get() = (context as FrameShiftApplication).container
    private var nextUri = 0

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        runBlocking { container.settingsRepository.setActiveAlbum(null) }
    }

    /** Registers a shared content URI with [fill] bytes. */
    private fun sharedUri(fill: Int): Uri {
        val uri = Uri.parse("content://test.share/image/${nextUri++}")
        shadowOf(context.contentResolver).registerInputStream(uri, ByteArrayInputStream(ByteArray(128) { fill.toByte() }))
        return uri
    }

    private suspend fun runWorker(batch: File, targetAlbumId: Long? = null, name: String = "Beach"): ListenableWorker.Result =
        TestListenableWorkerBuilder<ShareImportWorker>(context)
            .setInputData(
                workDataOf(
                    ShareImportWorker.KEY_STAGING_DIR to batch.name,
                    ImportWork.KEY_TARGET_ALBUM_ID to (targetAlbumId ?: ImportWork.NO_ALBUM),
                    ImportWork.KEY_ALBUM_NAME to name
                )
            )
            .build()
            .doWork()

    @Test
    fun `staging copies readable uris and names them`() {
        val missing = Uri.parse("content://test.share/missing")
        val batch = ShareStaging.stage(context, listOf(sharedUri(1), missing, sharedUri(2)))
        assertNotNull(batch)
        val photos = ShareStaging.read(batch!!)
        assertEquals(2, photos.size)
        assertTrue(photos.all { it.file.length() == 128L })
        // The test provider has no display names, so names fall back to the share position.
        assertEquals(listOf("photo_1.jpg", "photo_3.jpg"), photos.map { it.displayName })
        assertNull("Nothing readable stages nothing", ShareStaging.stage(context, listOf(missing)))
    }

    @Test
    fun `new album is created, filled, made active and remembered`() = runBlocking {
        val batch = ShareStaging.stage(context, listOf(sharedUri(1), sharedUri(2), sharedUri(1)))!!

        val result = runWorker(batch, name = "Beach")

        assertTrue(result is ListenableWorker.Result.Success)
        val albumId = result.outputData.getLong(ImportWork.KEY_ALBUM_ID, ImportWork.NO_ALBUM)
        val album = container.albumRepository.getAlbumById(albumId)
        assertEquals("Beach", album?.name)
        assertEquals(AlbumSourceType.CLOUD_PHOTO_PICKER.name, album?.sourceType)
        // The same photo twice in one share is kept once.
        assertEquals(2, result.outputData.getInt(ImportWork.KEY_IMPORTED_COUNT, -1))
        assertEquals(1, result.outputData.getInt(ShareImportWorker.KEY_DUPLICATE_COUNT, -1))
        val photos = container.albumRepository.getPhotosInAlbum(albumId)
        assertEquals(2, photos.size)
        assertTrue(photos.all { File(it.localFilePath).isFile })
        assertNotNull(album?.coverFilePath)
        val settings = container.settingsRepository.getCurrentSettings()
        assertEquals(albumId, settings.activeAlbumId)
        assertEquals(albumId, settings.recentShareAlbumIds.first())
        assertFalse("Staging is deleted", batch.exists())
    }

    @Test
    fun `existing album grows and a photo shared twice is stored once`() = runBlocking {
        val albumId = container.albumRepository.createAlbum("Trips", AlbumSourceType.CLOUD_PHOTO_PICKER)

        val first = runWorker(ShareStaging.stage(context, listOf(sharedUri(7)))!!, albumId, "Trips")
        val secondBatch = ShareStaging.stage(context, listOf(sharedUri(7), sharedUri(8)))!!
        val second = runWorker(secondBatch, albumId, "Trips")

        assertEquals(albumId, first.outputData.getLong(ImportWork.KEY_ALBUM_ID, -1))
        assertEquals(albumId, second.outputData.getLong(ImportWork.KEY_ALBUM_ID, -1))
        assertEquals(1, second.outputData.getInt(ImportWork.KEY_IMPORTED_COUNT, -1))
        assertEquals(1, second.outputData.getInt(ShareImportWorker.KEY_DUPLICATE_COUNT, -1))
        assertEquals(2, container.albumRepository.getPhotosInAlbum(albumId).size)
        assertEquals(albumId, container.settingsRepository.getCurrentSettings().recentShareAlbumIds.first())
        assertFalse(secondBatch.exists())
    }

    @Test
    fun `an album deleted before the import runs is recreated under its name`() = runBlocking {
        val albumId = container.albumRepository.createAlbum("Gone", AlbumSourceType.CLOUD_PHOTO_PICKER)
        container.albumRepository.deleteAlbum(albumId)

        val result = runWorker(ShareStaging.stage(context, listOf(sharedUri(3)))!!, albumId, "Gone")

        val newId = result.outputData.getLong(ImportWork.KEY_ALBUM_ID, -1)
        assertTrue(newId > 0L && newId != albumId)
        assertEquals("Gone", container.albumRepository.getAlbumById(newId)?.name)
    }

    @Test
    fun `stale batches are cleaned up and a missing batch fails`() = runBlocking {
        val stale = File(ShareStaging.rootDir(context), "old-batch").apply { mkdirs() }
        File(stale, "0000.img").writeBytes(ByteArray(4))
        stale.setLastModified(System.currentTimeMillis() - 2L * 24 * 60 * 60 * 1000)
        val fresh = ShareStaging.stage(context, listOf(sharedUri(4)))!!

        val result = runWorker(File(ShareStaging.rootDir(context), "does-not-exist"))

        assertTrue(result is ListenableWorker.Result.Failure)
        assertFalse("Day-old batch removed", stale.exists())
        assertTrue("Recent batch kept", fresh.exists())
    }

    @Test
    fun `batch names cannot escape the staging folder`() {
        assertNull(ShareStaging.batchDir(context, ".."))
        assertEquals(ShareStaging.rootDir(context), ShareStaging.batchDir(context, "../../x")?.parentFile)
    }
}
