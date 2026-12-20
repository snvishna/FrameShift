package io.github.snvishna.frameshift

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.snvishna.frameshift.data.local.AlbumDao
import io.github.snvishna.frameshift.data.local.AlbumEntity
import io.github.snvishna.frameshift.data.local.AppDatabase
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.local.PhotoStorage
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.STORAGE_LIMIT_AUTO
import io.github.snvishna.frameshift.data.repository.AlbumRepository
import io.github.snvishna.frameshift.data.storage.BYTES_PER_MB
import io.github.snvishna.frameshift.data.storage.EvictionReport
import io.github.snvishna.frameshift.data.storage.PhotoStore
import io.github.snvishna.frameshift.data.storage.StorageBudget
import io.github.snvishna.frameshift.wallpaper.PhotoDraw
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** The storage limit: what is removed, in which order, and what is never removed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StorageBudgetTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var dao: AlbumDao
    private lateinit var store: PhotoStore
    private lateinit var repository: AlbumRepository

    private var settings = RotationSettings()
    private var free = 0L
    private var total = 0L
    private val notified = mutableListOf<EvictionReport>()
    private lateinit var budget: StorageBudget

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        dao = database.albumDao()
        store = PhotoStore(context, dao)
        repository = AlbumRepository(context, dao, store)
        budget = StorageBudget(
            albumDao = dao,
            photoStore = store,
            readSettings = { settings },
            freeBytes = { free },
            totalBytes = { total },
            onEvicted = { notified += it }
        )
    }

    @After
    fun tearDown() {
        database.close()
        store.albumsRootDir.deleteRecursively()
    }

    private suspend fun album(name: String = "Album"): Long = dao.insertAlbum(AlbumEntity(name = name))

    /** Inserts an owned photo of [mb] MB with a real file, added at [addedAt]. */
    private suspend fun owned(
        albumId: Long,
        addedAt: Long,
        mb: Long = 100,
        favorite: Boolean = false,
        path: String? = null
    ): PhotoEntity {
        val file = path?.let(::File) ?: File(store.albumDir(albumId), "img_$addedAt.jpg")
        file.writeBytes(ByteArray(16))
        val photo = PhotoEntity(
            albumId = albumId,
            localFilePath = file.absolutePath,
            fileName = file.name,
            addedAt = addedAt,
            byteSize = mb * BYTES_PER_MB,
            isFavorite = favorite,
            storage = PhotoStorage.OWNED.name
        )
        val id = dao.insertPhotos(listOf(photo)).single()
        return photo.copy(id = id)
    }

    private suspend fun reference(albumId: Long, addedAt: Long): PhotoEntity {
        val photo = PhotoEntity(
            albumId = albumId,
            localFilePath = "",
            fileName = "ref_$addedAt.jpg",
            addedAt = addedAt,
            storage = PhotoStorage.REFERENCE.name,
            sourceUri = "content://tree/doc/$addedAt"
        )
        return photo.copy(id = dao.insertPhotos(listOf(photo)).single())
    }

    private suspend fun remainingIds(albumId: Long) = dao.getPhotosInAlbum(albumId).map { it.id }

    @Test
    fun `a custom limit removes the oldest unstarred photos first until it fits`() = runTest {
        val a = album()
        val p1 = owned(a, addedAt = 1)
        val p2 = owned(a, addedAt = 2)
        val p3 = owned(a, addedAt = 3)
        val p4 = owned(a, addedAt = 4)
        settings = RotationSettings(storageLimitMb = 250)

        val report = budget.enforce()

        assertEquals(2, report.removedCount)
        assertEquals(listOf(p1.id, p2.id), report.removedPhotoIds)
        assertEquals(200 * BYTES_PER_MB, report.freedBytes)
        assertEquals(listOf(p3.id, p4.id), remainingIds(a))
        assertFalse(File(p1.localFilePath).exists())
        assertTrue(File(p3.localFilePath).exists())
        assertEquals(listOf(report), notified)
        // Already under the limit: nothing more to do, and no second notification.
        assertTrue(budget.enforce().isEmpty)
        assertEquals(1, notified.size)
    }

    @Test
    fun `starred photos and the photos on screen are never removed`() = runTest {
        val a = album()
        val starred = owned(a, addedAt = 1, favorite = true)
        val onHome = owned(a, addedAt = 2)
        val onLock = owned(a, addedAt = 3)
        val p4 = owned(a, addedAt = 4)
        val p5 = owned(a, addedAt = 5)
        settings = RotationSettings(
            storageLimitMb = 300,
            currentHomePhotoId = onHome.id,
            currentLockPhotoId = onLock.id
        )

        val report = budget.enforce()

        assertEquals(listOf(p4.id, p5.id), report.removedPhotoIds)
        assertEquals(listOf(starred.id, onHome.id, onLock.id), remainingIds(a))
    }

    @Test
    fun `photos read in place use no space and are never removed`() = runTest {
        val a = album()
        val ref1 = reference(a, addedAt = 1)
        val p2 = owned(a, addedAt = 2)
        val p3 = owned(a, addedAt = 3)
        val ref4 = reference(a, addedAt = 4)
        settings = RotationSettings(storageLimitMb = 100)

        val report = budget.enforce()

        assertEquals(listOf(p2.id), report.removedPhotoIds)
        assertEquals(listOf(ref1.id, p3.id, ref4.id), remainingIds(a))
    }

    @Test
    fun `when starred photos alone exceed the limit nothing is removed and it is reported`() = runTest {
        val a = album()
        owned(a, addedAt = 1, mb = 150, favorite = true)
        owned(a, addedAt = 2, mb = 150, favorite = true)
        owned(a, addedAt = 3)
        settings = RotationSettings(storageLimitMb = 200)

        val report = budget.enforce()

        assertTrue(report.overLimitByFavorites)
        assertEquals(0, report.removedCount)
        assertEquals(3, remainingIds(a).size)
        assertTrue(notified.isEmpty())
    }

    @Test
    fun `Auto removes nothing while the phone has room`() = runTest {
        val a = album()
        owned(a, addedAt = 1)
        owned(a, addedAt = 2)
        settings = RotationSettings(storageLimitMb = STORAGE_LIMIT_AUTO)
        total = 64_000L * BYTES_PER_MB
        free = 10_000L * BYTES_PER_MB

        assertTrue(budget.enforce().isEmpty)
        assertEquals(2, remainingIds(a).size)
    }

    @Test
    fun `Auto frees space when the phone runs low, oldest first`() = runTest {
        val a = album()
        val p1 = owned(a, addedAt = 1, mb = 200)
        val p2 = owned(a, addedAt = 2, mb = 200)
        val p3 = owned(a, addedAt = 3, mb = 200)
        settings = RotationSettings(storageLimitMb = STORAGE_LIMIT_AUTO)
        // 64 GB phone: the floor is 5% = 3.2 GB. 2.9 GB free is 300 MB short.
        total = 64_000L * BYTES_PER_MB
        free = 2_900L * BYTES_PER_MB
        assertEquals(3_200L * BYTES_PER_MB, StorageBudget.autoFloorBytes(total))

        val report = budget.enforce()

        assertEquals(listOf(p1.id, p2.id), report.removedPhotoIds)
        assertEquals(listOf(p3.id), remainingIds(a))
        // Small phones keep at least 1 GB free.
        assertEquals(1_000L * BYTES_PER_MB, StorageBudget.autoFloorBytes(8_000L * BYTES_PER_MB))
    }

    @Test
    fun `Auto never removes photos when the phone's size is unknown`() = runTest {
        val a = album()
        owned(a, addedAt = 1)
        settings = RotationSettings(storageLimitMb = STORAGE_LIMIT_AUTO)
        total = 0L
        free = 0L

        assertTrue(budget.enforce().isEmpty)
        assertEquals(1, remainingIds(a).size)
    }

    @Test
    fun `preview reports what enforce then removes, without removing anything`() = runTest {
        val a = album()
        repeat(6) { owned(a, addedAt = it.toLong() + 1, mb = 90) }
        owned(a, addedAt = 10, favorite = true)
        settings = RotationSettings(storageLimitMb = STORAGE_LIMIT_AUTO)

        val preview = budget.preview(300)
        assertEquals(7, remainingIds(a).size)
        assertTrue(budget.enforce().isEmpty) // Auto with an unknown phone size: nothing.

        settings = settings.copy(storageLimitMb = 300)
        val report = budget.enforce()
        assertEquals(preview, report)
        assertEquals(4, report.removedCount)
    }

    @Test
    fun `a file another photo still uses is kept, and the album cover moves on`() = runTest {
        val a = album("A")
        val b = album("B")
        val shared = owned(a, addedAt = 1)
        val sameFileInB = owned(b, addedAt = 5, path = shared.localFilePath)
        val newer = owned(a, addedAt = 2)
        dao.updateAlbumCover(a, shared.localFilePath)
        val coverOnlyInA = owned(a, addedAt = 3)
        settings = RotationSettings(storageLimitMb = 300, currentHomePhotoId = sameFileInB.id)

        val report = budget.enforce()

        assertEquals(listOf(shared.id), report.removedPhotoIds)
        assertTrue("B still shows this file", File(shared.localFilePath).exists())
        // The cover file still exists (album B uses it), so album A keeps it as its cover.
        assertEquals(shared.localFilePath, dao.getAlbumById(a)?.coverFilePath)

        dao.updateAlbumCover(a, newer.localFilePath)
        settings = settings.copy(storageLimitMb = 200)
        assertEquals(listOf(newer.id), budget.enforce().removedPhotoIds)
        assertFalse(File(newer.localFilePath).exists())
        assertEquals(coverOnlyInA.localFilePath, dao.getAlbumById(a)?.coverFilePath)
    }

    @Test
    fun `a removed cover falls back to a folder photo by its content uri`() = runTest {
        val a = album()
        val folderPhoto = reference(a, addedAt = 10)
        val cover = owned(a, addedAt = 1)
        dao.updateAlbumCover(a, cover.localFilePath)
        settings = RotationSettings(storageLimitMb = 50)

        assertEquals(listOf(cover.id), budget.enforce().removedPhotoIds)
        // Folder photos have no file path; the cover must point at their content URI.
        assertEquals(folderPhoto.sourceUri, dao.getAlbumById(a)?.coverFilePath)
    }

    @Test
    fun `setFavorite round-trips and starred photos are counted`() = runTest {
        val a = album()
        val p = owned(a, addedAt = 1, mb = 3)
        owned(a, addedAt = 2, mb = 2)

        repository.setFavorite(p.id, true)
        assertTrue(dao.getPhotoById(p.id)!!.isFavorite)
        assertEquals(1, repository.observeFavoriteCount().first())
        assertEquals(3 * BYTES_PER_MB, repository.observeFavoriteBytes().first())
        assertEquals(5 * BYTES_PER_MB, repository.observeOwnedBytes().first())
        assertEquals(2, repository.observeOwnedCount().first())

        repository.setFavorite(p.id, false)
        assertFalse(dao.getPhotoById(p.id)!!.isFavorite)
        assertEquals(0, repository.observeFavoriteCount().first())
    }

    @Test
    fun `the shuffle deck skips photos removed to make room`() {
        val photos = (1L..3L).map { PhotoEntity(id = it, albumId = 1, localFilePath = "/p$it", fileName = "p$it") }
        // Deck dealt earlier still names photos 7 and 8, removed since.
        val draw = PhotoDraw(
            photos = photos,
            queue = listOf(7L, 2L, 8L, 3L),
            sequentialIndex = 0,
            shuffle = true,
            onScreenNow = emptySet(),
            today = 20260101,
            onThisDay = false
        )
        assertTrue(draw.remainingQueue.none { it == 7L || it == 8L })
        val drawn = List(3) { draw.next(emptySet()).id }
        assertEquals(setOf(1L, 2L, 3L), drawn.toSet())
    }
}
