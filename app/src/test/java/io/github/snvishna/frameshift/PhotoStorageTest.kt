package io.github.snvishna.frameshift

import android.app.WallpaperManager
import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.net.Uri
import android.provider.DocumentsContract
import androidx.exifinterface.media.ExifInterface
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import io.github.snvishna.frameshift.data.local.AlbumEntity
import io.github.snvishna.frameshift.data.local.AlbumFolderEntity
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.local.AppDatabase
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.local.PhotoStorage
import io.github.snvishna.frameshift.data.photos.isReference
import io.github.snvishna.frameshift.data.preferences.Screen
import io.github.snvishna.frameshift.data.preferences.SettingsRepository
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.data.repository.AlbumRepository
import io.github.snvishna.frameshift.data.storage.PhotoOptimizer
import io.github.snvishna.frameshift.data.storage.PhotoStore
import io.github.snvishna.frameshift.data.storage.PixelSize
import io.github.snvishna.frameshift.data.storage.StorageMigration
import io.github.snvishna.frameshift.data.storage.StoreOutcome
import io.github.snvishna.frameshift.data.work.StorageOptimizationWorker
import io.github.snvishna.frameshift.wallpaper.FaceLocator
import io.github.snvishna.frameshift.wallpaper.PhotoUnreadableException
import io.github.snvishna.frameshift.wallpaper.WallpaperApplier
import io.github.snvishna.frameshift.wallpaper.WallpaperRotator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.util.function.Supplier

/**
 * How photos are stored: optimized to screen size, linked folders read in place, and the one-time
 * migration of photos stored by earlier versions. Real image codecs (native graphics).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36])
class PhotoStorageTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var tempDir: File

    /** Sized for a small 300 x 400 screen so the test images stay small. */
    private val screen = PixelSize(300, 400)

    private val dao get() = database.albumDao()

    private fun photoStore(keepOriginals: Boolean = false) = PhotoStore(
        context = context,
        albumDao = dao,
        keepOriginals = { keepOriginals },
        optimizer = PhotoOptimizer(context) { screen }
    )

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        tempDir = File(context.cacheDir, "storage_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        database.close()
        tempDir.deleteRecursively()
    }

    // --- Optimized storage ------------------------------------------------------------------------

    @Test
    fun largePhotoIsStoredScreenSizedAsWebpWithTheSourceHashAndCaptureDate() = runTest {
        val source = jpeg("big.jpg", 1200, 1600, dateTaken = "2019:06:01 10:00:00")
        val uri = shareable(source)
        val albumId = album("Shared")

        val stored = (photoStore().storeOwned(albumId, uri, "big.jpg") as StoreOutcome.Stored).photo

        val file = File(stored.localFilePath)
        assertTrue(file.exists())
        assertEquals("webp", file.extension)
        assertEquals(300, stored.width)
        assertEquals(400, stored.height)
        val decoded = BitmapFactory.decodeFile(file.absolutePath)
        assertEquals(300, decoded.width)
        assertEquals(400, decoded.height)
        assertEquals(file.length(), stored.byteSize)
        assertTrue("smaller than the source", stored.byteSize < source.length())
        assertEquals(sha256(source.readBytes()), stored.contentHash)
        assertEquals("read before transcoding", 20190601, stored.captureDate)
        assertEquals(PhotoStorage.OWNED.name, stored.storage)
        assertEquals("only the WebP is left", listOf(file.name), file.parentFile!!.list()!!.toList())

        // Sharing the same photo again is caught although the stored copy differs from the source.
        dao.insertPhotos(listOf(stored))
        val again = photoStore().storeOwned(albumId, shareable(source, "again"), "big.jpg")
        assertTrue(again is StoreOutcome.Duplicate)
    }

    @Test
    fun keepOriginalsStoresTheExactBytes() = runTest {
        val source = jpeg("big.jpg", 1200, 1600)
        val stored = (photoStore(keepOriginals = true).storeOwned(album("Originals"), shareable(source), "big.jpg") as StoreOutcome.Stored).photo

        assertArrayEquals(source.readBytes(), File(stored.localFilePath).readBytes())
        assertEquals(1200, stored.width)
        assertEquals(1600, stored.height)
    }

    @Test
    fun photoNoLargerThanTheScreenKeepsItsOriginalBytes() = runTest {
        val source = jpeg("small.jpg", 240, 320)
        val stored = (photoStore().storeOwned(album("Small"), shareable(source), "small.jpg") as StoreOutcome.Stored).photo

        assertArrayEquals(source.readBytes(), File(stored.localFilePath).readBytes())
        assertEquals(PixelSize(240, 320), PixelSize(stored.width, stored.height))
    }

    @Test
    fun exifRotatedPhotoIsStoredUpright() = runTest {
        // Stored landscape with "rotate 90": it is a portrait photo.
        val source = jpeg("rotated.jpg", 1600, 1200, orientation = ExifInterface.ORIENTATION_ROTATE_90)
        val stored = (photoStore().storeOwned(album("Rotated"), shareable(source), "rotated.jpg") as StoreOutcome.Stored).photo

        val decoded = BitmapFactory.decodeFile(stored.localFilePath)
        assertEquals(300, decoded.width)
        assertEquals(400, decoded.height)
    }

    // --- Linked folders are read in place ---------------------------------------------------------

    @Test
    fun folderSyncReadsPhotosInPlaceWithoutCopying() = runTest {
        FakeDocsProvider.docs = listOf(
            FakeDocsProvider.Doc("doc1", "IMG_20200315_101112.jpg", "image/jpeg"),
            FakeDocsProvider.Doc("doc2", "notes.txt", "text/plain")
        )
        Robolectric.buildContentProvider(FakeDocsProvider::class.java).create(FakeDocsProvider.AUTHORITY)
        val repository = AlbumRepository(context, dao, photoStore())
        val albumId = album("Camera", AlbumSourceType.LOCAL_FOLDER_SYNC)
        dao.insertFolder(AlbumFolderEntity(albumId = albumId, treeUri = TREE.toString()))

        val result = repository.syncLocalFolderAlbum(albumId).getOrThrow()

        assertEquals(1, result.addedCount)
        val photo = repository.getPhotosInAlbum(albumId).single()
        val documentUri = DocumentsContract.buildDocumentUriUsingTree(TREE, "doc1")
        assertTrue(photo.isReference)
        assertEquals(documentUri.toString(), photo.sourceUri)
        assertEquals("", photo.localFilePath)
        assertEquals(0L, photo.byteSize)
        assertEquals("doc1", photo.remoteMediaId)
        val albumDir = File(context.filesDir, "albums/album_$albumId")
        assertTrue("nothing copied", !albumDir.exists() || albumDir.list().isNullOrEmpty())
        assertEquals(documentUri.toString(), repository.observeAlbumsWithCount().first().single().coverFilePath)

        // A second sync adds nothing.
        assertEquals(0, repository.syncLocalFolderAlbum(albumId).getOrThrow().addedCount)

        // Capture dates of linked photos are read through the content resolver (here from the name).
        repository.ensureCaptureDates(albumId)
        assertEquals(20200315, repository.getPhotoById(photo.id)!!.captureDate)
    }

    @Test
    fun linkedPhotoBecomesTheWallpaperWithoutACopy() = runTest {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(TREE, "wall")
        val bytes = jpeg("wall.jpg", 600, 800).readBytes()
        shadowOf(context.contentResolver).registerInputStreamSupplier(docUri, Supplier { ByteArrayInputStream(bytes) })
        val linked = PhotoEntity(albumId = 1, localFilePath = "", fileName = "wall.jpg", storage = PhotoStorage.REFERENCE.name, sourceUri = docUri.toString())
        // A file deleted from the folder: the provider reports it missing.
        val goneUri = DocumentsContract.buildDocumentUriUsingTree(TREE, "gone")
        shadowOf(context.contentResolver).registerInputStreamSupplier(goneUri, Supplier { throw FileNotFoundException("deleted") })
        val missing = linked.copy(sourceUri = goneUri.toString())
        val applier = WallpaperApplier(context, FaceLocator { emptyList() })

        val ok = applier.applyPhoto(linked, WallpaperManager.FLAG_SYSTEM, WallpaperScaleMode.FILL_CROP, SystemThemeMode.ORIGINAL, 0f, 0f)
        assertTrue("${ok.exceptionOrNull()}", ok.isSuccess)
        val gone = applier.applyPhoto(missing, WallpaperManager.FLAG_SYSTEM, WallpaperScaleMode.FILL_CROP, SystemThemeMode.ORIGINAL, 0f, 0f)
        assertTrue(gone.exceptionOrNull() is PhotoUnreadableException)
    }

    @Test
    fun rotationSkipsALinkedPhotoThatCannotBeRead() = runTest {
        val settings = SettingsRepository(context)
        val albumId = album("Linked", AlbumSourceType.LOCAL_FOLDER_SYNC)
        fun linked(name: String) = PhotoEntity(
            albumId = albumId, localFilePath = "", fileName = name, remoteMediaId = name,
            storage = PhotoStorage.REFERENCE.name,
            sourceUri = DocumentsContract.buildDocumentUriUsingTree(TREE, name).toString()
        )
        dao.insertPhotos(listOf(linked("deleted"), linked("fine")))
        val applied = mutableListOf<String>()
        val applier = object : WallpaperApplier(context) {
            override suspend fun applyPhoto(
                photo: PhotoEntity, flags: Int, scaleMode: WallpaperScaleMode,
                systemThemeMode: SystemThemeMode, dimAmount: Float, fillAmount: Float
            ): Result<Unit> {
                applied += photo.fileName
                return if (photo.fileName == "deleted") Result.failure(PhotoUnreadableException("gone")) else Result.success(Unit)
            }
        }
        val rotator = WallpaperRotator(AlbumRepository(context, dao, photoStore()), settings, applier)
        settings.setHomeEnabled(true)
        settings.setScreenAlbum(Screen.HOME, albumId)
        settings.setShuffleEnabled(false)
        try {
            val outcome = rotator.rotateOnce(scheduleNext = false, screens = setOf(Screen.HOME))
            assertTrue(outcome.message.toString(), outcome.success)
            assertEquals("fine", outcome.homePhoto!!.fileName)
            assertEquals("linked photos are not filtered out", listOf("deleted", "fine"), applied)
        } finally {
            settings.setShuffleEnabled(true)
            settings.setActiveAlbum(null)
        }
    }

    // --- One-time migration -----------------------------------------------------------------------

    @Test
    fun migrationShrinksOwnedPhotosAndDropsLinkedFolderCopies() = runTest {
        val store = photoStore()
        // A picked photo stored at full size by an earlier version.
        val pickedAlbum = album("Picked")
        val pickedDir = store.albumDir(pickedAlbum)!!
        val picked = jpeg("p.jpg", 1200, 1600, dateTaken = "2018:02:03 04:05:06").copyTo(File(pickedDir, "img_old.jpg"))
        val pickedBytes = picked.readBytes()
        dao.insertPhotos(listOf(PhotoEntity(albumId = pickedAlbum, localFilePath = picked.absolutePath, fileName = "p.jpg")))
        dao.updateAlbumCover(pickedAlbum, picked.absolutePath)

        // A copy of a linked folder's photo.
        val folderAlbum = album("Camera", AlbumSourceType.LOCAL_FOLDER_SYNC)
        dao.insertFolder(AlbumFolderEntity(albumId = folderAlbum, treeUri = TREE.toString()))
        val copy = jpeg("c.jpg", 1200, 1600).copyTo(File(store.albumDir(folderAlbum)!!, "img_copy.jpg"))
        val copyBytes = copy.readBytes()
        val docUri = DocumentsContract.buildDocumentUriUsingTree(TREE, "doc9")
        shadowOf(context.contentResolver).registerInputStreamSupplier(docUri, Supplier { ByteArrayInputStream(copyBytes) })
        dao.insertPhotos(listOf(PhotoEntity(albumId = folderAlbum, localFilePath = copy.absolutePath, fileName = "c.jpg", remoteMediaId = "doc9")))
        // A copy whose folder can no longer read it stays (and is optimized).
        val orphan = jpeg("o.jpg", 1200, 1600).copyTo(File(store.albumDir(folderAlbum)!!, "img_orphan.jpg"))
        dao.insertPhotos(listOf(PhotoEntity(albumId = folderAlbum, localFilePath = orphan.absolutePath, fileName = "o.jpg", remoteMediaId = "unreadable")))

        val migration = StorageMigration(context, dao, store)
        val report = migration.run(keepOriginals = false)

        assertTrue(report.complete)
        assertEquals(2, report.optimizedCount)
        assertEquals(1, report.referencedCount)
        assertTrue(report.freedBytes > copyBytes.size)

        val pickedRow = dao.getPhotosInAlbum(pickedAlbum).single()
        assertEquals("webp", File(pickedRow.localFilePath).extension)
        assertFalse(picked.exists())
        assertEquals(PixelSize(300, 400), PixelSize(pickedRow.width, pickedRow.height))
        assertEquals(File(pickedRow.localFilePath).length(), pickedRow.byteSize)
        assertEquals(sha256(pickedBytes), pickedRow.contentHash)
        assertEquals(20180203, pickedRow.captureDate)
        assertEquals("cover follows the photo", pickedRow.localFilePath, dao.getAlbumById(pickedAlbum)!!.coverFilePath)

        val folderRows = dao.getPhotosInAlbum(folderAlbum).associateBy { it.remoteMediaId }
        val linked = folderRows.getValue("doc9")
        assertTrue(linked.isReference)
        assertEquals(docUri.toString(), linked.sourceUri)
        assertEquals("", linked.localFilePath)
        assertEquals(0L, linked.byteSize)
        assertFalse(copy.exists())
        val kept = folderRows.getValue("unreadable")
        assertEquals(PhotoStorage.OWNED.name, kept.storage)
        assertTrue(File(kept.localFilePath).exists())

        // Running again changes nothing.
        val before = dao.getOwnedPhotos()
        val second = migration.run(keepOriginals = false)
        assertEquals(0, second.optimizedCount + second.referencedCount)
        assertEquals(before, dao.getOwnedPhotos())
    }

    @Test
    fun migrationKeepsOriginalsWhenAskedButStillFillsInDetails() = runTest {
        val store = photoStore()
        val albumId = album("Keep")
        val original = jpeg("k.jpg", 1200, 1600).copyTo(File(store.albumDir(albumId)!!, "img_keep.jpg"))
        dao.insertPhotos(listOf(PhotoEntity(albumId = albumId, localFilePath = original.absolutePath, fileName = "k.jpg")))

        val report = StorageMigration(context, dao, store).run(keepOriginals = true)

        assertEquals(0, report.optimizedCount)
        val row = dao.getPhotosInAlbum(albumId).single()
        assertEquals(original.absolutePath, row.localFilePath)
        assertEquals(original.length(), row.byteSize)
        assertEquals(PixelSize(1200, 1600), PixelSize(row.width, row.height))
        assertNotNull(row.contentHash)
        assertNotNull(row.captureDate)
    }

    @Test
    fun optimizationWorkerRecordsThatItRan() = runBlocking {
        val settings = (context as FrameShiftApplication).container.settingsRepository
        settings.setStorageOptimized(false)
        try {
            val result = TestListenableWorkerBuilder<StorageOptimizationWorker>(context).build().doWork()
            assertTrue(result is ListenableWorker.Result.Success)
            assertTrue(settings.getCurrentSettings().storageOptimized)
        } finally {
            settings.setStorageOptimized(false)
        }
    }

    // --- Helpers ----------------------------------------------------------------------------------

    private suspend fun album(name: String, type: AlbumSourceType = AlbumSourceType.CLOUD_PHOTO_PICKER): Long =
        dao.insertAlbum(AlbumEntity(name = name, sourceType = type.name))

    private fun jpeg(
        name: String,
        width: Int,
        height: Int,
        dateTaken: String? = null,
        orientation: Int? = null
    ): File {
        val file = File(tempDir, name)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        // A gradient, so the JPEG is not trivially small.
        for (y in 0 until height step 8) for (x in 0 until width step 8) {
            bitmap.setPixel(x, y, Color.rgb(x * 255 / width, y * 255 / height, (x + y) % 256))
        }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        bitmap.recycle()
        if (dateTaken != null || orientation != null) {
            ExifInterface(file.absolutePath).apply {
                dateTaken?.let { setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, it) }
                orientation?.let { setAttribute(ExifInterface.TAG_ORIENTATION, it.toString()) }
                saveAttributes()
            }
        }
        return file
    }

    /** A content URI that serves [file]'s bytes, like a photo shared from another app. */
    private fun shareable(file: File, tag: String = file.name): Uri {
        val uri = Uri.parse("content://test.share/${tempDir.name}/$tag")
        val bytes = file.readBytes()
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri, Supplier { ByteArrayInputStream(bytes) })
        return uri
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Lists [docs] as the children of any folder, like a Storage Access Framework tree. */
    class FakeDocsProvider : ContentProvider() {
        data class Doc(val id: String, val name: String, val mime: String)

        override fun onCreate() = true

        override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor {
            val columns = projection ?: arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            return MatrixCursor(columns).apply {
                docs.forEach { doc ->
                    addRow(columns.map { column ->
                        when (column) {
                            DocumentsContract.Document.COLUMN_DOCUMENT_ID -> doc.id
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME -> doc.name
                            DocumentsContract.Document.COLUMN_MIME_TYPE -> doc.mime
                            else -> null
                        }
                    })
                }
            }
        }

        override fun getType(uri: Uri): String? = null
        override fun insert(uri: Uri, values: ContentValues?): Uri? = null
        override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?) = 0
        override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?) = 0

        companion object {
            const val AUTHORITY = "io.github.snvishna.frameshift.test.docs"
            var docs: List<Doc> = emptyList()
        }
    }

    private companion object {
        val TREE: Uri = DocumentsContract.buildTreeDocumentUri(FakeDocsProvider.AUTHORITY, "primary:DCIM")
    }
}
