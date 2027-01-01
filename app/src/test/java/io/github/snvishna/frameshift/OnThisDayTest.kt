package io.github.snvishna.frameshift

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import io.github.snvishna.frameshift.data.local.AlbumEntity
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.local.AppDatabase
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.photos.CaptureDates
import io.github.snvishna.frameshift.data.preferences.Screen
import io.github.snvishna.frameshift.data.preferences.SettingsRepository
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.data.preferences.WallpaperTarget
import io.github.snvishna.frameshift.data.repository.AlbumRepository
import io.github.snvishna.frameshift.wallpaper.PhotoUnreadableException
import io.github.snvishna.frameshift.wallpaper.WallpaperApplier
import io.github.snvishna.frameshift.wallpaper.WallpaperRotator
import kotlinx.coroutines.runBlocking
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
import org.robolectric.annotation.Config
import java.io.File
import java.util.GregorianCalendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OnThisDayTest {

    @get:Rule
    val migrationHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        AppDatabase::class.java
    )

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var albumRepository: AlbumRepository
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var tempDir: File
    private lateinit var applier: RecordingApplier

    private class RecordingApplier(context: Context) : WallpaperApplier(context) {
        val unreadable = mutableSetOf<String>()
        override suspend fun applyPhotoFile(
            filePath: String,
            flags: Int,
            scaleMode: WallpaperScaleMode,
            systemThemeMode: SystemThemeMode,
            dimAmount: Float,
            fillAmount: Float
        ): Result<Unit> {
            return if (filePath in unreadable) Result.failure(PhotoUnreadableException("gone")) else Result.success(Unit)
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        albumRepository = AlbumRepository(
            context = context,
            albumDao = database.albumDao()
        )
        settingsRepository = SettingsRepository(context)
        runBlocking { settingsRepository.clear() }
        applier = RecordingApplier(context)
        tempDir = File(context.cacheDir, "on_this_day_test").apply { deleteRecursively(); mkdirs() }
    }

    @After
    fun tearDown() {
        database.close()
        tempDir.deleteRecursively()
    }

    // --- Date parsing ---------------------------------------------------------------------------

    @Test
    fun parsesExifDates() {
        assertEquals(20191213, CaptureDates.parseExifDate("2019:12:13 08:30:00"))
        assertEquals(20191213, CaptureDates.parseExifDate("2019-12-13T08:30:00"))
        assertNull(CaptureDates.parseExifDate("0000:00:00 00:00:00"))
        assertNull(CaptureDates.parseExifDate("2019:02:30 08:30:00"))
        assertNull(CaptureDates.parseExifDate("garbage"))
    }

    @Test
    fun parsesDatesFromCommonFileNames() {
        assertEquals(20231213, CaptureDates.parseFileNameDate("IMG_20231213_101112.jpg"))
        assertEquals(20231213, CaptureDates.parseFileNameDate("PXL_20231213_101112345.jpg"))
        assertEquals(20190101, CaptureDates.parseFileNameDate("IMG-20190101-WA0001.jpg"))
        assertEquals(20231213, CaptureDates.parseFileNameDate("Screenshot_2023-12-13-10-11-12.png"))
        assertNull(CaptureDates.parseFileNameDate("IMG_20231399_101112.jpg"))
        assertNull(CaptureDates.parseFileNameDate("holiday.jpg"))
        // A longer digit run is an ID, not a date.
        assertNull(CaptureDates.parseFileNameDate("photo_9920231213.jpg"))
    }

    @Test
    fun matchesAnniversariesInEarlierYearsOnly() {
        assertTrue(CaptureDates.isAnniversary(20191213, 20261213))
        assertFalse(CaptureDates.isAnniversary(20261213, 20261213))
        assertFalse(CaptureDates.isAnniversary(20191212, 20261213))
        assertFalse(CaptureDates.isAnniversary(CaptureDates.UNKNOWN, 20261213))
    }

    @Test
    fun leapDayPhotosAppearOnFebruary28InCommonYears() {
        assertTrue(CaptureDates.isAnniversary(20200229, 20230228))
        assertFalse(CaptureDates.isAnniversary(20200229, 20240228))
        assertTrue(CaptureDates.isAnniversary(20200229, 20240229))
    }

    @Test
    fun readsExifBeforeFileNameAndRejectsFutureDates() {
        val file = writeJpeg("IMG_20230101_000000.jpg")
        ExifInterface(file).apply {
            setAttribute(ExifInterface.TAG_DATETIME_ORIGINAL, "2018:12:13 09:00:00")
            saveAttributes()
        }
        assertEquals(20181213, CaptureDates.read(file, file.name, todayKey = 20261213))

        val noExif = writeJpeg("IMG_20230101_000000_b.jpg")
        assertEquals(20230101, CaptureDates.read(noExif, noExif.name, todayKey = 20261213))
        assertEquals(CaptureDates.UNKNOWN, CaptureDates.read(noExif, noExif.name, todayKey = 20221231))
    }

    // --- Rotation ---------------------------------------------------------------------------------

    @Test
    fun eachMemoryIsShownOnceThenNormalRotationResumes() = runTest {
        val albumId = createAlbum()
        val ordinary = (1..4).map { insertPhoto(albumId, "IMG_2024060${it}_000000.jpg") }
        val memoryA = insertPhoto(albumId, "IMG_20191213_090000.jpg")
        val memoryB = insertPhoto(albumId, "IMG_20211213_090000.jpg")
        settingsRepository.setActiveAlbum(albumId)
        settingsRepository.setWallpaperTarget(WallpaperTarget.BOTH)

        val rotator = rotatorOn(2026, 12, 13)
        val outcomes = (1..6).map { rotator.rotateOnce(scheduleNext = false) }

        val shown = outcomes.map { it.homePhoto!!.localFilePath }
        assertEquals(setOf(memoryA, memoryB), shown.take(2).toSet())
        assertEquals("The rest of the album follows, each photo once", ordinary.toSet(), shown.drop(2).toSet())
        assertEquals(
            UiText.Plural(R.plurals.rotation_on_this_day, 7, 7),
            outcomes.first { it.homePhoto!!.localFilePath == memoryA }.message
        )
        assertEquals(UiText.Resource(R.string.rotation_updated_both), outcomes[2].message)
    }

    @Test
    fun singleMemoryDoesNotFreezeTheLockScreen() = runTest {
        val homeAlbum = createAlbum()
        repeat(4) { insertPhoto(homeAlbum, "IMG_2024050${it + 1}_000000.jpg") }
        val lockAlbum = createAlbum()
        repeat(4) { insertPhoto(lockAlbum, "IMG_2024060${it + 1}_000000.jpg") }
        val memory = insertPhoto(lockAlbum, "IMG_20191213_090000.jpg")
        settingsRepository.setWallpaperTarget(WallpaperTarget.INDEPENDENT_BOTH)
        settingsRepository.setScreenAlbum(Screen.HOME, homeAlbum)
        settingsRepository.setScreenAlbum(Screen.LOCK, lockAlbum)

        val rotator = rotatorOn(2026, 12, 13)
        val shown = (1..5).map { rotator.rotateOnce(scheduleNext = false).lockPhoto!!.localFilePath }
        assertEquals(memory, shown.first())
        assertEquals("Every photo in the album gets its turn", 5, shown.toSet().size)

        // Choosing the album again deals a new deck; the memory must not take over again.
        settingsRepository.setScreenAlbum(Screen.LOCK, lockAlbum)
        val again = (1..5).map { rotator.rotateOnce(scheduleNext = false).lockPhoto!!.localFilePath }
        assertEquals(5, again.toSet().size)

        // It leads again on its next anniversary, unless it happens to be on screen already.
        val nextYearRotator = rotatorOn(2027, 12, 13)
        if (again.last() == memory) nextYearRotator.rotateOnce(scheduleNext = false)
        val nextYear = nextYearRotator.rotateOnce(scheduleNext = false)
        assertEquals(memory, nextYear.lockPhoto!!.localFilePath)
    }

    @Test
    fun unreadableMemoriesDoNotBlockRotation() = runTest {
        val albumId = createAlbum()
        val ordinary = insertPhoto(albumId, "IMG_20240601_000000.jpg")
        (1..6).forEach { applier.unreadable += insertPhoto(albumId, "IMG_201${it}1213_090000.jpg") }
        settingsRepository.setActiveAlbum(albumId)
        settingsRepository.setShuffleEnabled(false)

        val outcome = rotatorOn(2026, 12, 13).rotateOnce(scheduleNext = false)
        assertTrue(outcome.success)
        assertEquals(ordinary, outcome.homePhoto!!.localFilePath)
    }

    @Test
    fun ordinaryRotationWhenDisabledOrNoAnniversary() = runTest {
        val albumId = createAlbum()
        val memory = insertPhoto(albumId, "IMG_20191213_090000.jpg")
        val others = (1..3).map { insertPhoto(albumId, "IMG_2024060${it}_000000.jpg") }
        settingsRepository.setActiveAlbum(albumId)
        settingsRepository.setOnThisDayEnabled(false)

        val rotator = rotatorOn(2026, 12, 13)
        val shown = (1..4).map { rotator.rotateOnce(scheduleNext = false).homePhoto!!.localFilePath }
        assertEquals("The normal shuffle deck shows every photo once", (others + memory).toSet(), shown.toSet())

        settingsRepository.setOnThisDayEnabled(true)
        val otherDay = rotatorOn(2026, 1, 1)
        val outcome = otherDay.rotateOnce(scheduleNext = false)
        assertEquals(UiText.Resource(R.string.rotation_updated_both), outcome.message)
    }

    @Test
    fun captureDatesAreScannedOnce() = runTest {
        val albumId = createAlbum()
        insertPhoto(albumId, "holiday.jpg")
        albumRepository.ensureCaptureDates(albumId)
        val photo = albumRepository.getPhotosInAlbum(albumId).single()
        assertEquals(CaptureDates.UNKNOWN, photo.captureDate)
        assertTrue(database.albumDao().getPhotosMissingCaptureDate(albumId).isEmpty())
    }

    // --- Database migration -------------------------------------------------------------------------

    @Test
    fun migrationFrom1To2KeepsPhotosAndLeavesThemUnscanned() {
        val name = "migration-test.db"
        migrationHelper.createDatabase(name, 1).apply {
            execSQL("INSERT INTO albums (id, name, sourceType, localTreeUri, createdAt, lastSyncedAt, coverFilePath) VALUES (1, 'Trips', 'CLOUD_PHOTO_PICKER', NULL, 0, 0, NULL)")
            execSQL("INSERT INTO photos (id, albumId, localFilePath, fileName, remoteMediaId, addedAt, lastShownAt, playCount) VALUES (7, 1, '/x.jpg', 'x.jpg', NULL, 0, 0, 3)")
            close()
        }
        val migrated = migrationHelper.runMigrationsAndValidate(name, 2, true)
        migrated.query("SELECT playCount, captureDate FROM photos WHERE id = 7").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals(3, cursor.getInt(0))
            assertTrue(cursor.isNull(1))
        }
        migrated.close()
    }

    // --- Helpers ----------------------------------------------------------------------------------

    /** A rotator whose clock says noon on the given day. */
    private fun rotatorOn(year: Int, month: Int, day: Int): WallpaperRotator {
        val noon = GregorianCalendar(year, month - 1, day, 12, 0).timeInMillis
        return WallpaperRotator(albumRepository, settingsRepository, applier, clock = { noon })
    }

    private suspend fun createAlbum(): Long =
        database.albumDao().insertAlbum(AlbumEntity(name = "Memories", sourceType = AlbumSourceType.CLOUD_PHOTO_PICKER.name))

    private suspend fun insertPhoto(albumId: Long, fileName: String): String {
        val file = writeJpeg(fileName)
        database.albumDao().insertPhotos(
            listOf(PhotoEntity(albumId = albumId, localFilePath = file.absolutePath, fileName = fileName))
        )
        return file.absolutePath
    }

    private fun writeJpeg(name: String): File {
        val file = File(tempDir, name)
        val bitmap = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return file
    }
}
