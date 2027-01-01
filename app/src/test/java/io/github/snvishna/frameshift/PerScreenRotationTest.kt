package io.github.snvishna.frameshift

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.snvishna.frameshift.data.local.AlbumEntity
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.local.AppDatabase
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.preferences.IntervalUnit
import io.github.snvishna.frameshift.data.preferences.LockMode
import io.github.snvishna.frameshift.data.preferences.PerScreenSettingsMigration
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.Screen
import io.github.snvishna.frameshift.data.preferences.SettingsKeys
import io.github.snvishna.frameshift.data.preferences.SettingsRepository
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.data.preferences.WallpaperTarget
import io.github.snvishna.frameshift.data.preferences.toRotationSettings
import io.github.snvishna.frameshift.data.repository.AlbumRepository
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
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class PerScreenRotationTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var albumRepository: AlbumRepository
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var tempDir: File

    private data class ApplyCall(val filePath: String, val flags: Int, val scaleMode: WallpaperScaleMode, val dimAmount: Float)

    private class RecordingApplier(context: Context) : WallpaperApplier(context) {
        val calls = mutableListOf<ApplyCall>()
        override suspend fun applyPhotoFile(
            filePath: String,
            flags: Int,
            scaleMode: WallpaperScaleMode,
            systemThemeMode: SystemThemeMode,
            dimAmount: Float,
            fillAmount: Float
        ): Result<Unit> {
            calls.add(ApplyCall(filePath, flags, scaleMode, dimAmount))
            return Result.success(Unit)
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
        tempDir = File(context.cacheDir, "per_screen_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        database.close()
        tempDir.deleteRecursively()
    }

    private suspend fun albumWith(name: String, count: Int): Pair<Long, Set<String>> {
        val albumId = database.albumDao().insertAlbum(
            AlbumEntity(name = name, sourceType = AlbumSourceType.CLOUD_PHOTO_PICKER.name)
        )
        val files = (1..count).map { i ->
            File(tempDir, "$name-$i.jpg").also { file ->
                val bmp = Bitmap.createBitmap(40, 80, Bitmap.Config.ARGB_8888)
                bmp.eraseColor(Color.GRAY)
                FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }
                bmp.recycle()
            }
        }
        database.albumDao().insertPhotos(
            files.map { PhotoEntity(albumId = albumId, localFilePath = it.absolutePath, fileName = it.name) }
        )
        return albumId to files.map { it.absolutePath }.toSet()
    }

    @Test
    fun `home and lock screens draw from their own albums with their own fit and dimming`() = runTest {
        val (people, peopleFiles) = albumWith("people", 3)
        val (scenery, sceneryFiles) = albumWith("scenery", 3)

        settingsRepository.setScreenAlbum(Screen.HOME, people)
        settingsRepository.setScreenScaleMode(Screen.HOME, WallpaperScaleMode.FILL_CROP)
        settingsRepository.setScreenDimAmount(Screen.HOME, 0.3f)
        settingsRepository.setLockMode(LockMode.OWN)
        settingsRepository.setScreenAlbum(Screen.LOCK, scenery)
        settingsRepository.setScreenScaleMode(Screen.LOCK, WallpaperScaleMode.FIT_BLUR)
        settingsRepository.setScreenDimAmount(Screen.LOCK, 0f)

        val applier = RecordingApplier(context)
        val rotator = WallpaperRotator(albumRepository, settingsRepository, applier)

        repeat(3) {
            applier.calls.clear()
            val outcome = rotator.rotateOnce(scheduleNext = false)
            assertTrue(outcome.success)
            val home = applier.calls.single { it.flags == WallpaperManager.FLAG_SYSTEM }
            val lock = applier.calls.single { it.flags == WallpaperManager.FLAG_LOCK }
            assertTrue(home.filePath in peopleFiles)
            assertTrue(lock.filePath in sceneryFiles)
            assertEquals(WallpaperScaleMode.FILL_CROP, home.scaleMode)
            assertEquals(0.3f, home.dimAmount, 0.001f)
            assertEquals(WallpaperScaleMode.FIT_BLUR, lock.scaleMode)
            assertEquals(0f, lock.dimAmount, 0.001f)
        }
    }

    @Test
    fun `a screen with several albums shows every photo from all of them before repeating`() = runTest {
        val (family, familyFiles) = albumWith("family", 2)
        val (trips, tripFiles) = albumWith("trips", 3)
        settingsRepository.setScreenAlbums(Screen.HOME, listOf(family, trips))
        settingsRepository.setLockMode(LockMode.OFF)

        val applier = RecordingApplier(context)
        val rotator = WallpaperRotator(albumRepository, settingsRepository, applier)
        repeat(5) { assertTrue(rotator.rotateOnce(scheduleNext = false).success) }

        val shown = applier.calls.map { it.filePath }
        assertEquals(familyFiles + tripFiles, shown.toSet())
        assertEquals(5, shown.size)
    }

    @Test
    fun `a screen keeps its pre-2_3 single album and stores the list from then on`() = runTest {
        val (album, _) = albumWith("legacy", 1)
        settingsRepository.setScreenAlbum(Screen.HOME, album)
        assertEquals(listOf(album), settingsRepository.getCurrentSettings().homeAlbumIds)

        val (second, _) = albumWith("second", 1)
        settingsRepository.setScreenAlbums(Screen.HOME, listOf(album, second, album))
        val settings = settingsRepository.getCurrentSettings()
        assertEquals(listOf(album, second), settings.homeAlbumIds)
        assertEquals(album, settings.activeAlbumId)
    }

    @Test
    fun `rotating only the lock screen leaves the home screen alone`() = runTest {
        val (people, _) = albumWith("people2", 2)
        val (scenery, _) = albumWith("scenery2", 2)
        settingsRepository.setScreenAlbum(Screen.HOME, people)
        settingsRepository.setLockMode(LockMode.OWN)
        settingsRepository.setScreenAlbum(Screen.LOCK, scenery)

        val applier = RecordingApplier(context)
        val rotator = WallpaperRotator(albumRepository, settingsRepository, applier)
        val before = settingsRepository.getCurrentSettings().currentHomePhotoId

        val outcome = rotator.rotateOnce(scheduleNext = false, screens = setOf(Screen.LOCK))

        assertTrue(outcome.success)
        assertEquals(listOf(WallpaperManager.FLAG_LOCK), applier.calls.map { it.flags })
        assertNull(outcome.homePhoto)
        assertEquals(before, settingsRepository.getCurrentSettings().currentHomePhotoId)
    }

    @Test
    fun `same as home sets both screens with one photo`() = runTest {
        val (album, _) = albumWith("both", 2)
        settingsRepository.setScreenAlbum(Screen.HOME, album)
        settingsRepository.setLockMode(LockMode.SAME_AS_HOME)

        val applier = RecordingApplier(context)
        val outcome = WallpaperRotator(albumRepository, settingsRepository, applier).rotateOnce(scheduleNext = false)

        assertTrue(outcome.success)
        assertEquals(
            listOf(WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK),
            applier.calls.map { it.flags }
        )
        val settings = settingsRepository.getCurrentSettings()
        assertEquals(settings.currentHomePhotoId, settings.currentLockPhotoId)
    }

    @Test
    fun `previous and next walk each screen's own history`() = runTest {
        val (people, _) = albumWith("people3", 6)
        val (scenery, _) = albumWith("scenery3", 6)
        settingsRepository.setScreenAlbum(Screen.HOME, people)
        settingsRepository.setLockMode(LockMode.OWN)
        settingsRepository.setScreenAlbum(Screen.LOCK, scenery)
        val rotator = WallpaperRotator(albumRepository, settingsRepository, RecordingApplier(context))
        suspend fun next(screen: Screen) = rotator.rotateOnce(scheduleNext = false, screens = setOf(screen))
            .let { if (screen == Screen.HOME) it.homePhoto else it.lockPhoto }!!.id

        assertFalse("nothing to go back to yet", rotator.showPrevious(Screen.LOCK).success)
        val lock = (1..3).map { next(Screen.LOCK) }
        val home = (1..2).map { next(Screen.HOME) }

        assertEquals(lock[1], rotator.showPrevious(Screen.LOCK).lockPhoto!!.id)
        assertEquals(lock[0], rotator.showPrevious(Screen.LOCK).lockPhoto!!.id)
        assertEquals("the home screen did not move", home[1], settingsRepository.getCurrentSettings().currentHomePhotoId)

        assertEquals("next replays what was stepped back from", lock[1], next(Screen.LOCK))
        assertEquals(lock[2], next(Screen.LOCK))
        assertTrue("then draws new photos", next(Screen.LOCK) !in lock)
        assertEquals(home[0], rotator.showPrevious(Screen.HOME).homePhoto!!.id)
    }

    @Test
    fun `previous skips photos that were removed`() = runTest {
        val (album, _) = albumWith("gone", 4)
        settingsRepository.setScreenAlbum(Screen.HOME, album)
        settingsRepository.setLockMode(LockMode.SAME_AS_HOME)
        val rotator = WallpaperRotator(albumRepository, settingsRepository, RecordingApplier(context))
        val shown = (1..3).map { rotator.rotateOnce(scheduleNext = false).homePhoto!!.id }
        database.albumDao().deletePhotoById(shown[1])

        assertEquals(shown[0], rotator.showPrevious(Screen.HOME).homePhoto!!.id)
        assertEquals("the lock screen follows", shown[0], settingsRepository.getCurrentSettings().currentLockPhotoId)
    }

    @Test
    fun `a photo goes only on the screen it is applied to`() = runTest {
        val (album, _) = albumWith("apply", 2)
        settingsRepository.setScreenAlbum(Screen.HOME, album)
        settingsRepository.setLockMode(LockMode.SAME_AS_HOME)
        val applier = RecordingApplier(context)
        val rotator = WallpaperRotator(albumRepository, settingsRepository, applier)
        val photo = albumRepository.getPhotosInAlbum(album).first()

        rotator.applySpecificPhoto(photo, setOf(Screen.LOCK))
        rotator.applySpecificPhoto(photo, setOf(Screen.HOME))
        rotator.applySpecificPhoto(photo, setOf(Screen.HOME, Screen.LOCK))
        assertEquals(
            listOf(
                WallpaperManager.FLAG_LOCK,
                WallpaperManager.FLAG_SYSTEM,
                WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
            ),
            applier.calls.map { it.flags }
        )
    }

    @Test
    fun `each screen keeps its own schedule`() {
        val settings = RotationSettings(
            homeAlbumIds = listOf(1L),
            intervalValue = 1,
            intervalUnit = IntervalUnit.HOURS,
            lockMode = LockMode.OWN,
            lockAlbumIds = listOf(2L),
            lockIntervalValue = 5,
            lockIntervalUnit = IntervalUnit.MINUTES,
            nextRotationAtMillis = 5_000L,
            lockNextRotationAtMillis = 3_000L
        )
        assertEquals(setOf(Screen.HOME, Screen.LOCK), settings.scheduledScreens)
        assertTrue(settings.usesForegroundTimer) // the lock screen changes every 5 minutes
        assertFalse(settings.home.usesForegroundTimer)
        assertEquals(3_000L, settings.nextChangeAtMillis)

        val lockOnly = settings.copy(homeEnabled = false)
        assertEquals(setOf(Screen.LOCK), lockOnly.scheduledScreens)
        assertEquals(WallpaperTarget.LOCK, lockOnly.wallpaperTarget)
        assertEquals(emptySet<Screen>(), RotationSettings(lockMode = LockMode.OWN).scheduledScreens)
    }

    @Test
    fun `migration keeps different photos per screen by copying home settings to the lock screen`() = runTest {
        val old = mutablePreferencesOf(
            SettingsKeys.WALLPAPER_TARGET to WallpaperTarget.INDEPENDENT_BOTH.name,
            SettingsKeys.ACTIVE_ALBUM_ID to 7L,
            SettingsKeys.INTERVAL_VALUE to 2,
            SettingsKeys.INTERVAL_UNIT to IntervalUnit.HOURS.name,
            SettingsKeys.SCALE_MODE to WallpaperScaleMode.FIT_SOLID.name,
            SettingsKeys.DIM_AMOUNT to 0.2f
        )
        assertTrue(PerScreenSettingsMigration.shouldMigrate(old))

        val migrated = PerScreenSettingsMigration.migrate(old)
        val settings = migrated.toRotationSettings()

        assertFalse(PerScreenSettingsMigration.shouldMigrate(migrated))
        assertTrue(settings.homeEnabled)
        assertEquals(LockMode.OWN, settings.lockMode)
        assertEquals(7L, settings.lockAlbumId)
        assertEquals(2, settings.lockIntervalValue)
        assertEquals(IntervalUnit.HOURS, settings.lockIntervalUnit)
        assertEquals(WallpaperScaleMode.FIT_SOLID, settings.lockScaleMode)
        assertEquals(0.2f, settings.lockDimAmount, 0.001f)
    }

    @Test
    fun `migration maps every old choice`() = runTest {
        fun migrate(target: WallpaperTarget) = kotlinx.coroutines.runBlocking {
            PerScreenSettingsMigration.migrate(
                mutablePreferencesOf(
                    SettingsKeys.WALLPAPER_TARGET to target.name,
                    SettingsKeys.ACTIVE_ALBUM_ID to 1L
                )
            ).toRotationSettings()
        }
        for (target in WallpaperTarget.entries) {
            assertEquals(target, migrate(target).wallpaperTarget)
        }
        assertEquals(LockMode.SAME_AS_HOME, migrate(WallpaperTarget.BOTH).lockMode)
        assertEquals(LockMode.OFF, migrate(WallpaperTarget.HOME).lockMode)
        assertEquals(setOf(Screen.LOCK), migrate(WallpaperTarget.LOCK).scheduledScreens)
    }
}
