package io.github.snvishna.frameshift

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.snvishna.frameshift.ui.components.StorageSection
import io.github.snvishna.frameshift.ui.components.StorageUiState
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.preferences.DEFAULT_FILL_AMOUNT
import io.github.snvishna.frameshift.data.preferences.IntervalUnit
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.LockMode
import io.github.snvishna.frameshift.ui.FrameShiftUiState
import io.github.snvishna.frameshift.ui.components.PhotoDialog
import io.github.snvishna.frameshift.ui.screens.AlbumDetailScreen
import io.github.snvishna.frameshift.ui.screens.AlbumsScreen
import io.github.snvishna.frameshift.ui.screens.ScreenSettingsScreen
import io.github.snvishna.frameshift.ui.screens.SettingsScreen
import io.github.snvishna.frameshift.ui.KeepRunningStatus
import io.github.snvishna.frameshift.data.preferences.Screen
import io.github.snvishna.frameshift.ui.screens.HomeScreen
import io.github.snvishna.frameshift.ui.screens.OnboardingScreen
import io.github.snvishna.frameshift.ui.theme.FrameShiftTheme
import io.github.snvishna.frameshift.wallpaper.WallpaperApplier
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import java.io.File

/**
 * Renders the screenshots in docs/screenshots, which the README, the store listing and the website
 * use, with the photos in docs/sample-photos. Skipped in normal test runs; regenerate with:
 *
 *   ./gradlew :app:testDebugUnitTest --tests '*ReadmeScreenshots*' -PscreenshotDir="$PWD/docs/screenshots"
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xxhdpi")
class ReadmeScreenshots {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val outputDir: File? = System.getProperty("frameshift.screenshotDir")?.let(::File)

    private fun sample(name: String) = File("../docs/sample-photos/$name.webp").absolutePath

    private val landscapes = listOf(
        "fjord", "canyon", "highlands", "yosemite", "waterfall", "snow-camp", "coast", "hiker", "jellyfish", "canal", "lotus", "balloon"
    ).mapIndexed { i, name ->
        PhotoEntity(
            id = 10L + i, albumId = 3, localFilePath = sample(name), fileName = "PXL_202606${10 + i}_183012456.jpg",
            captureDate = 20260610 + i, isFavorite = i == 3
        )
    }
    private val puppy = PhotoEntity(id = 1, albumId = 1, localFilePath = sample("puppy"), fileName = "PXL_20260502_101500123.jpg")

    private val sampleAlbums = listOf(
        AlbumWithCount(1, "Family & pets", AlbumSourceType.LOCAL_FOLDER_SYNC.name, 0, System.currentTimeMillis(), sample("puppy"), 248, folderCount = 1),
        AlbumWithCount(2, "Bruges trip", AlbumSourceType.CLOUD_PHOTO_PICKER.name, 0, System.currentTimeMillis() - 86_400_000, sample("canal"), 64),
        AlbumWithCount(3, "Landscapes", AlbumSourceType.CLOUD_PHOTO_PICKER.name, 0, System.currentTimeMillis() - 7 * 86_400_000, sample("fjord"), 112),
    )

    private val sampleState = FrameShiftUiState(
        settings = RotationSettings(
            isRotationEnabled = true,
            homeAlbumIds = listOf(1L),
            intervalValue = 30,
            intervalUnit = IntervalUnit.MINUTES,
            lockMode = LockMode.OWN,
            lockAlbumIds = listOf(3L),
            lockIntervalValue = 2,
            lockIntervalUnit = IntervalUnit.HOURS,
            lockDimAmount = 0.15f,
            lockNextRotationAtMillis = System.currentTimeMillis() + 74 * 60_000,
            pastPhotoIds = listOf(2L),
            lockPastPhotoIds = listOf(11L),
            totalSwitchesCount = 1284,
            lastRotatedAtMillis = System.currentTimeMillis() - 12 * 60_000,
            nextRotationAtMillis = System.currentTimeMillis() + 18 * 60_000,
        ),
        albums = sampleAlbums,
        activeAlbum = sampleAlbums.first(),
        currentHomePhoto = puppy,
        currentLockPhoto = landscapes.first(),
    )

    private fun capture(name: String, content: @Composable () -> Unit) {
        assumeTrue("Set -PscreenshotDir to render README screenshots", outputDir != null)
        // Screens contain infinite animations (live countdown, pulse), so never wait for idle:
        // drive the clock manually far enough for entry animations to settle.
        composeTestRule.mainClock.autoAdvance = false
        composeTestRule.setContent {
            FrameShiftTheme {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Box(Modifier.fillMaxSize()) { content() }
                }
            }
        }
        // Photos are decoded on real background threads, so give them real time too.
        repeat(20) {
            composeTestRule.mainClock.advanceTimeBy(200)
            Thread.sleep(50)
            shadowOf(Looper.getMainLooper()).idle()
        }
        val root = composeTestRule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        val dialog = ShadowDialog.getLatestDialog()?.takeIf { it.isShowing }?.window?.decorView
        composeTestRule.runOnUiThread {
            val canvas = Canvas(bitmap)
            root.draw(canvas)
            if (dialog != null) {
                canvas.drawColor(Color.argb(110, 0, 0, 0))
                canvas.translate((root.width - dialog.width) / 2f, (root.height - dialog.height) / 2f)
                dialog.draw(canvas)
            }
        }
        outputDir!!.mkdirs()
        File(outputDir, "$name.webp").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.WEBP_LOSSY, 82, it)
        }
    }

    @Test
    fun home() = capture("home") {
        HomeScreen(
            uiState = sampleState,
            onToggleRotation = {}, onChangeNow = {}, onOpenScreen = {}, onOpenAlbums = {},
            onOpenSettings = {}, onPickPhotos = {}, onChooseFolder = {},
        )
    }

    @Test
    fun albums() = capture("albums") {
        AlbumsScreen(
            uiState = sampleState,
            onOpenSystemPhotoPicker = { _, _ -> },
            onLinkLocalFolder = { _, _ -> }, onSyncLocalFolder = {},
            onOpenAlbumDetail = {}, onDeleteAlbum = {}, onBack = {},
        )
    }

    @Test
    fun album() = capture("album") { Landscapes() }

    @Test
    fun photo() = capture("photo") {
        Landscapes()
        PhotoDialog(landscapes[3], onApply = {}, onToggleFavorite = {}, onMove = {}, onRemove = {}, onDismiss = {})
    }

    @Composable
    private fun Landscapes() = AlbumDetailScreen(
        album = sampleAlbums[2], photos = landscapes, currentHomePhotoId = null, currentLockPhotoId = 10L,
        onBack = {}, onApplyPhotoNow = { _, _ -> }, onRemovePhoto = {}, onAddPhotos = {},
        onSyncFolders = {}, onRenameAlbum = {}, otherAlbums = sampleAlbums.take(2), onMovePhotos = { _, _ -> },
    )

    @Test
    fun lock_screen() = capture("lock-screen") {
        ScreenSettingsScreen(
            screen = Screen.LOCK, uiState = sampleState,
            onBack = {}, onSetHomeEnabled = {}, onSetLockMode = {}, onToggleAlbum = {},
            onSetInterval = { _, _ -> }, onSetScaleMode = {}, onSetDimAmount = {},
            onAddPhotos = {}, onManageAlbums = {},
        )
    }

    @Test
    fun settings() = capture("settings") {
        SettingsScreen(
            settings = sampleState.settings, onBack = {},
            onToggleShuffle = {}, onToggleOnThisDay = {}, onToggleAutoSyncLocalFolders = {},
            onTogglePauseWhenScreenOff = {}, onToggleRespectBatterySaver = {},
            onUpdateSystemThemeMode = {}, versionName = BuildConfig.VERSION_NAME,
            keepRunning = KeepRunningStatus(batteryUnrestricted = true, pauseIfUnusedOff = false),
        )
    }

    @Test
    fun storage() = capture("storage") {
        Column(Modifier.padding(16.dp)) {
            StorageSection(
                state = StorageUiState(
                    ownedBytes = 412_000_000L, ownedCount = 318, favoriteCount = 24,
                    favoriteBytes = 31_000_000L, limitMb = 500,
                ),
                onPreviewLimit = { 0 }, onSetLimit = {}, onToggleKeepOriginals = {},
            )
        }
    }

    @Test
    fun setup() = capture("setup") {
        OnboardingScreen(
            uiState = sampleState, initialPage = 3,
            keepRunning = KeepRunningStatus(batteryUnrestricted = false, pauseIfUnusedOff = true),
            notificationsAllowed = true,
            onChooseFolder = {}, onPickPhotos = {}, onSetInterval = { _, _ -> }, onSetLockMode = {},
            onAllowNotifications = {}, onOpenBatterySettings = {}, onOpenPauseIfUnusedSettings = {}, onFinish = {},
        )
    }

    /** The website's wallpapers, drawn by the same code that sets them on a phone. */
    @Test
    fun wallpapers() {
        assumeTrue("Set -PscreenshotDir to render the website's wallpapers", outputDir != null)
        // ML Kit needs Play services, so faces are not looked for here; only the detail map is used.
        val applier = WallpaperApplier(composeTestRule.activity) { emptyList() }
        val dir = File(outputDir, "wallpapers").apply { mkdirs() }
        listOf("puppy", "hiker", "lotus", "canal", "fjord", "yosemite", "jellyfish", "highlands", "stag").forEach { name ->
            val wallpaper = runBlocking {
                applier.renderPhoto(
                    File(sample(name)), 540, 1200, WallpaperScaleMode.SMART_FIT, DEFAULT_FILL_AMOUNT,
                    SystemThemeMode.ORIGINAL, 0f, false
                )
            }!!
            File(dir, "$name.webp").outputStream().use { wallpaper.compress(Bitmap.CompressFormat.WEBP_LOSSY, 82, it) }
        }
    }
}
