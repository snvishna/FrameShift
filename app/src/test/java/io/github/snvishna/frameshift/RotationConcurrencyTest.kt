package io.github.snvishna.frameshift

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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream

/**
 * Regression tests for rotations requested concurrently (timer service, WorkManager, the in-app
 * button and the notification action). Before rotations were serialized, concurrent callers read
 * the same shuffle deck and showed the same photo twice while losing switch-count updates.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class RotationConcurrencyTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var albumRepository: AlbumRepository
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var tempDir: File

    /** Slow applier widens the window in which unsynchronized rotations would interleave. */
    private class SlowApplier(context: Context) : WallpaperApplier(context) {
        override suspend fun applyPhotoFile(
            filePath: String,
            flags: Int,
            scaleMode: WallpaperScaleMode,
            systemThemeMode: SystemThemeMode,
            dimAmount: Float
        ): Result<Unit> {
            delay(25)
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
        tempDir = File(context.cacheDir, "concurrency_${System.nanoTime()}").apply { mkdirs() }
    }

    @After
    fun tearDown() {
        database.close()
        tempDir.deleteRecursively()
    }

    private fun createTestJpeg(name: String): File {
        val file = File(tempDir, name)
        val bmp = Bitmap.createBitmap(60, 120, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GRAY) }
        FileOutputStream(file).use { bmp.compress(Bitmap.CompressFormat.JPEG, 80, it) }
        bmp.recycle()
        return file
    }

    @Test
    fun `concurrent rotations draw distinct photos and record every switch`() = runBlocking {
        val photoCount = 6
        val albumId = database.albumDao().insertAlbum(
            AlbumEntity(name = "Concurrent", sourceType = AlbumSourceType.CLOUD_PHOTO_PICKER.name)
        )
        val ids = database.albumDao().insertPhotos(
            (1..photoCount).map { i ->
                PhotoEntity(albumId = albumId, localFilePath = createTestJpeg("c$i.jpg").absolutePath, fileName = "c$i.jpg")
            }
        )
        settingsRepository.setActiveAlbum(albumId)
        settingsRepository.setWallpaperTarget(WallpaperTarget.BOTH)
        settingsRepository.setShuffleEnabled(true)
        val switchesBefore = settingsRepository.getCurrentSettings().totalSwitchesCount

        val rotator = WallpaperRotator(albumRepository, settingsRepository, SlowApplier(context))

        val shown = (1..photoCount).map {
            async(Dispatchers.Default) { rotator.rotateOnce(scheduleNext = false) }
        }.awaitAll()

        assertTrue(shown.all { it.success })
        assertEquals(
            "One full deck of concurrent rotations must show every photo exactly once",
            ids.toSet(),
            shown.map { it.homePhoto!!.id }.toSet()
        )
        assertEquals(
            switchesBefore + photoCount,
            settingsRepository.getCurrentSettings().totalSwitchesCount
        )
    }
}
