package io.github.snvishna.frameshift

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.snvishna.frameshift.data.local.AlbumEntity
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.local.AppDatabase
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.photos.GooglePhotosApiFactory
import io.github.snvishna.frameshift.data.preferences.SettingsRepository
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.data.preferences.WallpaperTarget
import io.github.snvishna.frameshift.data.repository.AlbumRepository
import io.github.snvishna.frameshift.wallpaper.WallpaperApplier
import io.github.snvishna.frameshift.wallpaper.WallpaperRotator
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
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
class WallpaperEngineTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var albumRepository: AlbumRepository
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var tempDir: File

    private data class ApplyCall(
        val filePath: String,
        val flags: Int,
        val scaleMode: WallpaperScaleMode,
        val systemThemeMode: SystemThemeMode,
        val dimAmount: Float
    )

    private class RecordingWallpaperApplier(context: Context) : WallpaperApplier(context) {
        val calls = mutableListOf<ApplyCall>()
        override suspend fun applyPhotoFile(
            filePath: String,
            flags: Int,
            scaleMode: WallpaperScaleMode,
            systemThemeMode: SystemThemeMode,
            dimAmount: Float
        ): Result<Unit> {
            calls.add(ApplyCall(filePath, flags, scaleMode, systemThemeMode, dimAmount))
            return Result.success(Unit)
        }
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val okHttp = GooglePhotosApiFactory.createOkHttpClient()
        albumRepository = AlbumRepository(
            context = context,
            albumDao = database.albumDao(),
            pickerApi = GooglePhotosApiFactory.createPickerApi(okHttp),
            okHttpClient = okHttp
        )
        settingsRepository = SettingsRepository(context)
        tempDir = File(context.cacheDir, "engine_test_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        database.close()
        tempDir.deleteRecursively()
    }

    private fun createTestJpeg(name: String, width: Int, height: Int, color: Int): File {
        val file = File(tempDir, name)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bmp.eraseColor(color)
        FileOutputStream(file).use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 90, out)
        }
        bmp.recycle()
        return file
    }

    @Test
    fun `lock-only mode applies strictly FLAG_LOCK and never touches home screen`() = runTest {
        val p1 = createTestJpeg("p1.jpg", 400, 800, Color.BLUE)
        val p2 = createTestJpeg("p2.jpg", 400, 800, Color.RED)
        val albumId = database.albumDao().insertAlbum(
            AlbumEntity(name = "Lock Only Test", sourceType = AlbumSourceType.CLOUD_PHOTO_PICKER.name)
        )
        database.albumDao().insertPhotos(
            listOf(
                PhotoEntity(albumId = albumId, localFilePath = p1.absolutePath, fileName = "p1.jpg"),
                PhotoEntity(albumId = albumId, localFilePath = p2.absolutePath, fileName = "p2.jpg")
            )
        )

        settingsRepository.setActiveAlbum(albumId)
        settingsRepository.setWallpaperTarget(WallpaperTarget.LOCK)
        settingsRepository.setScaleMode(WallpaperScaleMode.SMART_FIT)
        settingsRepository.setSystemThemeMode(SystemThemeMode.ADAPT_SYSTEM)

        val spyApplier = RecordingWallpaperApplier(context)
        val rotator = WallpaperRotator(albumRepository, settingsRepository, spyApplier)

        val outcome = rotator.rotateOnce(scheduleNext = false)
        assertTrue(outcome.success)
        assertEquals(1, spyApplier.calls.size)
        assertEquals(WallpaperManager.FLAG_LOCK, spyApplier.calls.first().flags)
        assertEquals(WallpaperScaleMode.SMART_FIT, spyApplier.calls.first().scaleMode)
        assertEquals(SystemThemeMode.ADAPT_SYSTEM, spyApplier.calls.first().systemThemeMode)
        assertNull(outcome.homePhoto)
        assertTrue(outcome.lockPhoto != null)
    }

    @Test
    fun `home-only mode applies strictly FLAG_SYSTEM and never touches lock screen`() = runTest {
        val p1 = createTestJpeg("h1.jpg", 400, 800, Color.GREEN)
        val albumId = database.albumDao().insertAlbum(
            AlbumEntity(name = "Home Only Test", sourceType = AlbumSourceType.CLOUD_PHOTO_PICKER.name)
        )
        database.albumDao().insertPhotos(
            listOf(PhotoEntity(albumId = albumId, localFilePath = p1.absolutePath, fileName = "h1.jpg"))
        )

        settingsRepository.setActiveAlbum(albumId)
        settingsRepository.setWallpaperTarget(WallpaperTarget.HOME)

        val spyApplier = RecordingWallpaperApplier(context)
        val rotator = WallpaperRotator(albumRepository, settingsRepository, spyApplier)

        val outcome = rotator.rotateOnce(scheduleNext = false)
        assertTrue(outcome.success)
        assertEquals(1, spyApplier.calls.size)
        assertEquals(WallpaperManager.FLAG_SYSTEM, spyApplier.calls.first().flags)
        assertNull(outcome.lockPhoto)
        assertTrue(outcome.homePhoto != null)
    }

    @Test
    fun `no-repeat shuffle bag cycles every photo once before repeating and weaves in new photos`() = runTest {
        val files = (1..4).map { i -> createTestJpeg("s$i.jpg", 300, 600, Color.DKGRAY) }
        val albumId = database.albumDao().insertAlbum(
            AlbumEntity(name = "Shuffle Deck", sourceType = AlbumSourceType.CLOUD_PHOTO_PICKER.name)
        )
        val ids = database.albumDao().insertPhotos(
            files.mapIndexed { idx, f ->
                PhotoEntity(albumId = albumId, localFilePath = f.absolutePath, fileName = "s${idx + 1}.jpg")
            }
        )

        settingsRepository.setActiveAlbum(albumId)
        settingsRepository.setWallpaperTarget(WallpaperTarget.BOTH)
        settingsRepository.setShuffleEnabled(true)

        val spyApplier = RecordingWallpaperApplier(context)
        val rotator = WallpaperRotator(albumRepository, settingsRepository, spyApplier)

        // First full cycle of 4 photos must visit all 4 distinct photos
        val firstCycleIds = mutableListOf<Long>()
        repeat(4) {
            val out = rotator.rotateOnce(scheduleNext = false)
            assertTrue(out.success)
            firstCycleIds.add(out.homePhoto!!.id)
        }
        assertEquals(ids.toSet(), firstCycleIds.toSet())

        // First draw of second cycle must not immediately repeat last draw of first cycle
        val fifth = rotator.rotateOnce(scheduleNext = false)
        assertTrue(fifth.success)
        assertNotEquals(firstCycleIds.last(), fifth.homePhoto!!.id)

        // Newly added photo should be woven into the active deck automatically
        val p5 = createTestJpeg("s5.jpg", 300, 600, Color.MAGENTA)
        val newPhotoId = database.albumDao().insertPhotos(
            listOf(PhotoEntity(albumId = albumId, localFilePath = p5.absolutePath, fileName = "s5.jpg"))
        ).first()

        val remainingIds = mutableSetOf<Long>()
        repeat(4) {
            val out = rotator.rotateOnce(scheduleNext = false)
            assertTrue(out.success)
            remainingIds.add(out.homePhoto!!.id)
        }
        assertTrue("Newly synced photo should enter active shuffle deck", newPhotoId in remainingIds)
    }

    @Test
    fun `real WallpaperApplier handles wide landscape and portrait photos across Smart Fit and Theme modes`() = runTest {
        val landscapeFile = createTestJpeg("wide.jpg", 640, 360, Color.rgb(180, 120, 70))
        val portraitFile = createTestJpeg("tall.jpg", 360, 760, Color.rgb(40, 80, 140))

        val realApplier = WallpaperApplier(context)

        // Test landscape Smart Fit + System Theme Adaptation
        val wideResult = realApplier.applyPhotoFile(
            filePath = landscapeFile.absolutePath,
            flags = WallpaperManager.FLAG_LOCK,
            scaleMode = WallpaperScaleMode.SMART_FIT,
            systemThemeMode = SystemThemeMode.ADAPT_SYSTEM,
            dimAmount = 0.1f
        )
        assertTrue(
            "Expected wideResult success, got: ${wideResult.exceptionOrNull()?.stackTraceToString()}",
            wideResult.isSuccess
        )

        // Test portrait Fill Crop + Dynamic Accent Harmony
        val tallResult = realApplier.applyPhotoFile(
            filePath = portraitFile.absolutePath,
            flags = WallpaperManager.FLAG_SYSTEM,
            scaleMode = WallpaperScaleMode.FILL_CROP,
            systemThemeMode = SystemThemeMode.SYSTEM_ACCENT_HARMONY,
            dimAmount = 0f
        )
        assertTrue(
            "Expected tallResult success, got: ${tallResult.exceptionOrNull()?.stackTraceToString()}",
            tallResult.isSuccess
        )
    }
}
