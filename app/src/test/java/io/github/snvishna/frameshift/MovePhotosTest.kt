package io.github.snvishna.frameshift

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.snvishna.frameshift.data.local.AlbumEntity
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.local.AppDatabase
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.local.PhotoStorage
import io.github.snvishna.frameshift.data.repository.AlbumRepository
import io.github.snvishna.frameshift.ui.screens.AlbumDetailScreen
import io.github.snvishna.frameshift.ui.theme.FrameShiftTheme
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** Moving photos from one FrameShift album to another. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp")
class MovePhotosTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: AlbumRepository
    private val dao get() = database.albumDao()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AlbumRepository(context, dao)
        File(context.filesDir, "albums").deleteRecursively()
    }

    @After
    fun tearDown() {
        database.close()
    }

    private suspend fun album(name: String): Long = dao.insertAlbum(AlbumEntity(name = name))

    /** An owned photo whose file lives in its album's folder. */
    private suspend fun ownedPhoto(
        albumId: Long,
        bytes: String,
        hash: String? = bytes,
        favorite: Boolean = false,
        addedAt: Long = 100L
    ): PhotoEntity {
        val dir = repository.photoStore.albumDir(albumId)!!
        val file = File(dir, "img_${bytes}.webp").apply { writeText(bytes) }
        val photo = PhotoEntity(
            albumId = albumId,
            localFilePath = file.absolutePath,
            fileName = "$bytes.jpg",
            addedAt = addedAt,
            isFavorite = favorite,
            byteSize = file.length(),
            contentHash = hash,
            storage = PhotoStorage.OWNED.name
        )
        val id = dao.insertPhotos(listOf(photo)).single()
        return dao.getPhotoById(id)!!
    }

    @Test
    fun `a moved photo and its file go to the other album, keeping its star and place`() = runTest {
        val from = album("Trip")
        val to = album("Family")
        val photo = ownedPhoto(from, "beach", favorite = true, addedAt = 42L)
        dao.updateAlbumCover(from, photo.localFilePath)

        val result = repository.movePhotos(listOf(photo.id), to)

        assertEquals(1, result.movedCount)
        val moved = dao.getPhotoById(photo.id)!!
        assertEquals(to, moved.albumId)
        assertTrue(moved.isFavorite)
        assertEquals(42L, moved.addedAt)
        val newFile = File(moved.localFilePath)
        assertTrue(newFile.exists())
        assertEquals(repository.photoStore.albumDir(to)!!.canonicalPath, newFile.parentFile!!.canonicalPath)
        assertFalse(File(photo.localFilePath).exists())
        assertEquals("beach", newFile.readText())
        // The old album's cover left with the photo; the new album shows it.
        assertNull(dao.getAlbumById(from)!!.coverFilePath)
        assertEquals(moved.localFilePath, dao.getAlbumById(to)!!.coverFilePath)

        // Deleting the old album no longer takes the photo along.
        repository.deleteAlbum(from)
        assertTrue(newFile.exists())
    }

    @Test
    fun `a photo the other album already has is merged, not duplicated`() = runTest {
        val from = album("Trip")
        val to = album("Family")
        val incoming = ownedPhoto(from, "sunset", favorite = true)
        val existing = ownedPhoto(to, "sunset-copy", hash = "sunset")

        val result = repository.movePhotos(listOf(incoming.id), to)

        assertEquals(0, result.movedCount)
        assertEquals(1, result.mergedCount)
        assertNull(dao.getPhotoById(incoming.id))
        assertFalse(File(incoming.localFilePath).exists())
        assertEquals(1, dao.getPhotosInAlbum(to).size)
        assertTrue("the star carries over", dao.getPhotoById(existing.id)!!.isFavorite)
    }

    @Test
    fun `photos from a linked folder stay with the folder`() = runTest {
        val from = album("Camera")
        val to = album("Family")
        val folderPhoto = PhotoEntity(
            albumId = from,
            localFilePath = "",
            fileName = "a.jpg",
            remoteMediaId = "doc:1",
            storage = PhotoStorage.REFERENCE.name,
            sourceUri = "content://docs/doc%3A1"
        )
        val folderId = dao.insertPhotos(listOf(folderPhoto)).single()
        val owned = ownedPhoto(from, "kept")

        val result = repository.movePhotos(listOf(folderId, owned.id), to)

        assertEquals(1, result.movedCount)
        assertEquals(1, result.folderPhotoCount)
        assertEquals(from, dao.getPhotoById(folderId)!!.albumId)
        assertEquals(to, dao.getPhotoById(owned.id)!!.albumId)
    }

    @Test
    fun `moving to a missing album or the same album changes nothing`() = runTest {
        val from = album("Trip")
        val photo = ownedPhoto(from, "hill")

        assertEquals(0, repository.movePhotos(listOf(photo.id), 999L).movedCount)
        assertEquals(0, repository.movePhotos(listOf(photo.id), from).movedCount)
        val unchanged = dao.getPhotoById(photo.id)!!
        assertEquals(from, unchanged.albumId)
        assertEquals(photo.localFilePath, unchanged.localFilePath)
        assertTrue(File(photo.localFilePath).exists())
    }

    @Test
    fun `a photo whose file name is taken in the other album gets a new name`() = runTest {
        val from = album("Trip")
        val to = album("Family")
        val photo = ownedPhoto(from, "same", hash = "a")
        val clash = File(repository.photoStore.albumDir(to)!!, File(photo.localFilePath).name).apply { writeText("other") }

        repository.movePhotos(listOf(photo.id), to)

        val moved = dao.getPhotoById(photo.id)!!
        assertTrue(moved.localFilePath != clash.absolutePath)
        assertEquals("same", File(moved.localFilePath).readText())
        assertEquals("other", clash.readText())
    }

    // --- Album screen ----------------------------------------------------------------------------

    private val photos = listOf(
        PhotoEntity(id = 1, albumId = 1, localFilePath = "/a.webp", fileName = "a.jpg"),
        PhotoEntity(id = 2, albumId = 1, localFilePath = "/b.webp", fileName = "b.jpg"),
        PhotoEntity(
            id = 3, albumId = 1, localFilePath = "", fileName = "c.jpg",
            storage = PhotoStorage.REFERENCE.name, sourceUri = "content://docs/c"
        )
    )
    private val others = listOf(AlbumWithCount(5, "Family", "CLOUD_PHOTO_PICKER", 0, 0, null, 12, 0))

    private fun albumScreen(
        moves: MutableList<Pair<List<Long>, Long>> = mutableListOf(),
        newAlbumMoves: MutableList<Pair<List<Long>, String>> = mutableListOf(),
        folderPresses: MutableList<Unit> = mutableListOf(),
        otherAlbums: List<AlbumWithCount> = others
    ) {
        composeTestRule.setContent {
            FrameShiftTheme {
                AlbumDetailScreen(
                    album = null, photos = photos, currentHomePhotoId = null, currentLockPhotoId = null,
                    onBack = {}, onApplyPhotoNow = { _, _ -> }, onRemovePhoto = {}, onAddPhotos = {},
                    onSyncFolders = {}, onRenameAlbum = {},
                    otherAlbums = otherAlbums,
                    onMovePhotos = { ids, target -> moves += ids to target },
                    onMovePhotosToNewAlbum = { ids, name -> newAlbumMoves += ids to name },
                    onFolderPhotoLongPress = { folderPresses += Unit }
                )
            }
        }
    }

    @Test
    fun `long-press selects photos and Move sends them to the chosen album`() {
        val moves = mutableListOf<Pair<List<Long>, Long>>()
        albumScreen(moves = moves)

        composeTestRule.onNodeWithTag("photo_tile_1").performTouchInput { longClick() }
        composeTestRule.onNodeWithTag("selected_mark_1", useUnmergedTree = true).assertIsDisplayed()
        // While selecting, a tap adds to the selection instead of opening the photo.
        composeTestRule.onNodeWithTag("photo_tile_2").performClick()
        composeTestRule.onNodeWithText("2 selected").assertIsDisplayed()

        composeTestRule.onNodeWithTag("move_selected_button").performClick()
        composeTestRule.onNodeWithText("Move 2 photos to").assertIsDisplayed()
        composeTestRule.onNodeWithTag("move_target_5").performClick()

        assertEquals(listOf(listOf(1L, 2L) to 5L), moves)
        composeTestRule.onNodeWithTag("selection_title").assertDoesNotExist()
    }

    @Test
    fun `a folder photo cannot be selected and says why`() {
        val presses = mutableListOf<Unit>()
        albumScreen(folderPresses = presses)

        composeTestRule.onNodeWithTag("photo_tile_3").performTouchInput { longClick() }

        assertEquals(1, presses.size)
        composeTestRule.onNodeWithTag("selection_title").assertDoesNotExist()
    }

    @Test
    fun `select all picks every movable photo`() {
        albumScreen()
        composeTestRule.onNodeWithTag("photo_tile_1").performTouchInput { longClick() }
        composeTestRule.onNodeWithTag("select_all_button").performClick()
        composeTestRule.onNodeWithText("2 selected").assertIsDisplayed()
        composeTestRule.onNodeWithTag("select_all_button").assertDoesNotExist()
    }

    private fun stepFrames() = repeat(30) {
        composeTestRule.mainClock.advanceTimeByFrame()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun `one photo moves into a new album from its preview`() {
        val newAlbumMoves = mutableListOf<Pair<List<Long>, String>>()
        albumScreen(newAlbumMoves = newAlbumMoves, otherAlbums = emptyList())

        composeTestRule.onNodeWithTag("photo_tile_2").performClick()
        // A text field in a dialog never lets Robolectric's clock go idle (its cursor blinks), so
        // time is stepped by hand from here.
        composeTestRule.onNodeWithTag("move_single_photo_button").assertExists()
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.onNodeWithTag("move_single_photo_button").performClick()
        stepFrames()
        // With no other album, the dialog goes straight to naming a new one (blank: the default name).
        composeTestRule.onNodeWithTag("move_new_album_name").assertExists()
        composeTestRule.onNodeWithTag("move_new_album_confirm").performClick()
        stepFrames()

        assertEquals(listOf(listOf(2L) to ""), newAlbumMoves)
    }

    @Test
    fun `a folder photo's preview offers no move`() {
        albumScreen()
        composeTestRule.onNodeWithTag("photo_tile_3").performClick()
        composeTestRule.onNodeWithTag("apply_single_photo_button").assertIsDisplayed()
        composeTestRule.onNodeWithTag("move_single_photo_button").assertDoesNotExist()
    }
}
