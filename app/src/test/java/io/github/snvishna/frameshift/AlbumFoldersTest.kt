package io.github.snvishna.frameshift

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import io.github.snvishna.frameshift.data.local.AlbumEntity
import io.github.snvishna.frameshift.data.local.AlbumFolderEntity
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.local.AppDatabase
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.repository.AlbumRepository
import io.github.snvishna.frameshift.ui.screens.folderLabel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** Albums that gather picked photos and several phone folders. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AlbumFoldersTest {

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: AlbumRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AlbumRepository(context, database.albumDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun migrationFrom2To3MovesTheLinkedFolderIntoAlbumFolders() {
        val name = "folders-migration-test.db"
        migrationHelper.createDatabase(name, 2).apply {
            execSQL("INSERT INTO albums (id, name, sourceType, localTreeUri, createdAt, lastSyncedAt, coverFilePath) VALUES (1, 'Camera', 'LOCAL_FOLDER_SYNC', 'content://tree/camera', 5, 0, NULL)")
            execSQL("INSERT INTO albums (id, name, sourceType, localTreeUri, createdAt, lastSyncedAt, coverFilePath) VALUES (2, 'Picked', 'CLOUD_PHOTO_PICKER', NULL, 0, 0, NULL)")
            execSQL("INSERT INTO photos (id, albumId, localFilePath, fileName, remoteMediaId, addedAt, lastShownAt, playCount, captureDate) VALUES (7, 1, '/x.jpg', 'x.jpg', 'doc:1', 0, 0, 0, NULL)")
            close()
        }
        val migrated = migrationHelper.runMigrationsAndValidate(name, 3, true, AppDatabase.MIGRATION_2_3)
        migrated.query("SELECT albumId, treeUri, addedAt FROM album_folders").use { cursor ->
            assertEquals(1, cursor.count)
            assertTrue(cursor.moveToFirst())
            assertEquals(1L, cursor.getLong(0))
            assertEquals("content://tree/camera", cursor.getString(1))
            assertEquals(5L, cursor.getLong(2))
        }
        migrated.query("SELECT COUNT(*) FROM photos").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(1, cursor.getInt(0))
        }
        migrated.close()
    }

    @Test
    fun albumListCountsLinkedFolders() = runTest {
        val dao = database.albumDao()
        val albumId = dao.insertAlbum(AlbumEntity(name = "Everything", sourceType = AlbumSourceType.LOCAL_FOLDER_SYNC.name))
        dao.insertFolder(AlbumFolderEntity(albumId = albumId, treeUri = "content://tree/a"))
        dao.insertFolder(AlbumFolderEntity(albumId = albumId, treeUri = "content://tree/b"))
        // Linking the same folder twice is ignored.
        dao.insertFolder(AlbumFolderEntity(albumId = albumId, treeUri = "content://tree/a"))

        val album = repository.observeAlbumsWithCount().first().single()
        assertEquals(2, album.folderCount)
        assertTrue(album.isLocalFolderSynced)
        assertEquals(listOf(albumId), dao.getLocalSyncedAlbums().map { it.id })
    }

    @Test
    fun unlinkingTheLastFolderKeepsPickedPhotosAndDropsFolderPhotos() = runTest {
        val dao = database.albumDao()
        val albumId = dao.insertAlbum(AlbumEntity(name = "Mixed", sourceType = AlbumSourceType.LOCAL_FOLDER_SYNC.name))
        dao.insertFolder(AlbumFolderEntity(albumId = albumId, treeUri = "content://tree/gone"))
        val albumDir = File(context.filesDir, "albums/album_$albumId").apply { mkdirs() }
        val picked = File(albumDir, "picked.jpg").apply { writeText("p") }
        val fromFolder = File(albumDir, "folder.jpg").apply { writeText("f") }
        dao.insertPhotos(
            listOf(
                PhotoEntity(albumId = albumId, localFilePath = picked.absolutePath, fileName = "picked.jpg"),
                PhotoEntity(albumId = albumId, localFilePath = fromFolder.absolutePath, fileName = "folder.jpg", remoteMediaId = "primary:DCIM/folder.jpg")
            )
        )

        val result = repository.unlinkFolder(albumId, "content://tree/gone").getOrThrow()

        assertEquals(1, result.removedCount)
        assertEquals(listOf("picked.jpg"), repository.getPhotosInAlbum(albumId).map { it.fileName })
        assertTrue(repository.getFolders(albumId).isEmpty())
        assertTrue(picked.exists())
        assertTrue(!fromFolder.exists())
    }

    @Test
    fun folderLabelShowsThePathInsideStorage() {
        assertEquals(
            "Pictures/Wallpapers",
            folderLabel("content://com.android.externalstorage.documents/tree/primary%3APictures%2FWallpapers")
        )
    }
}
