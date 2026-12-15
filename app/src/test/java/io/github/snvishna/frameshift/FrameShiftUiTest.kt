package io.github.snvishna.frameshift

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.preferences.IntervalUnit
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.data.preferences.LockMode
import io.github.snvishna.frameshift.data.preferences.WallpaperTarget
import io.github.snvishna.frameshift.ui.FrameShiftUiState
import io.github.snvishna.frameshift.ui.FrameShiftViewModel
import io.github.snvishna.frameshift.ui.screens.AlbumsScreen
import io.github.snvishna.frameshift.ui.screens.ScheduleScreen
import io.github.snvishna.frameshift.ui.screens.StudioScreen
import io.github.snvishna.frameshift.ui.theme.FrameShiftTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FrameShiftUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `StudioScreen clearly marks Home screen untouched when Lock Screen only mode is active`() {
        val lockOnlyState = FrameShiftUiState(
            settings = RotationSettings(homeEnabled = false, lockMode = LockMode.OWN)
        )

        composeTestRule.setContent {
            FrameShiftTheme {
                StudioScreen(
                    uiState = lockOnlyState,
                    onToggleRotation = {},
                    onShuffleNow = {},
                    onNavigateToAlbums = {},
                    onNavigateToSchedule = {},
                    onQuickConnectGoogle = {},
                    onQuickLinkLocalFolder = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("preview_mode_home").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Home Screen Untouched").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `ScheduleScreen quick picks reach long intervals from any unit and highlight equivalents`() {
        val picked = mutableListOf<Pair<Int, IntervalUnit>>()

        composeTestRule.setContent {
            FrameShiftTheme {
                ScheduleScreen(
                    // 60 minutes is the same interval as the 1h quick pick.
                    settings = RotationSettings(intervalValue = 60, intervalUnit = IntervalUnit.MINUTES),
                    onUpdateInterval = { value, unit -> picked += value to unit },
                    onUpdateTarget = {},
                    onUpdateScaleMode = {},
                    onUpdateSystemThemeMode = {},
                    onToggleShuffle = {},
                    onUpdateDimAmount = {},
                    onTogglePauseWhenScreenOff = {},
                    onToggleRespectBatterySaver = {},
                    onToggleAutoSyncLocalFolders = {},
                    onToggleOnThisDay = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("preset_1h").performScrollTo().assertIsSelected()
        composeTestRule.onNodeWithTag("preset_4h").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("preset_12h").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("preset_1d").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("preset_1w").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("unit_days").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals(
            listOf(
                4 to IntervalUnit.HOURS,
                12 to IntervalUnit.HOURS,
                1 to IntervalUnit.DAYS,
                7 to IntervalUnit.DAYS,
                1 to IntervalUnit.DAYS
            ),
            picked
        )
    }

    @Test
    fun `ScheduleScreen allows selecting Seconds unit, Lock target, Smart Fit, and Dynamic Theme`() {
        var capturedUnit: IntervalUnit? = null
        var capturedTarget: WallpaperTarget? = null
        var capturedScale: WallpaperScaleMode? = null
        var capturedTheme: SystemThemeMode? = null

        composeTestRule.setContent {
            FrameShiftTheme {
                ScheduleScreen(
                    settings = RotationSettings(),
                    onUpdateInterval = { _, unit -> capturedUnit = unit },
                    onUpdateTarget = { capturedTarget = it },
                    onUpdateScaleMode = { capturedScale = it },
                    onUpdateSystemThemeMode = { capturedTheme = it },
                    onToggleShuffle = {},
                    onUpdateDimAmount = {},
                    onTogglePauseWhenScreenOff = {},
                    onToggleRespectBatterySaver = {},
                    onToggleAutoSyncLocalFolders = {},
                    onToggleOnThisDay = {}
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("unit_seconds").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("target_lock").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("scale_fit_blur").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("theme_dynamic_harmony").performScrollTo().performClick()
        composeTestRule.waitForIdle()

        assertEquals(IntervalUnit.SECONDS, capturedUnit)
        assertEquals(WallpaperTarget.LOCK, capturedTarget)
        assertEquals(WallpaperScaleMode.FIT_BLUR, capturedScale)
        assertEquals(SystemThemeMode.SYSTEM_ACCENT_HARMONY, capturedTheme)
    }

    private fun album(id: Long, name: String, source: AlbumSourceType, count: Int) = AlbumWithCount(
        id = id, name = name, sourceType = source.name, localTreeUri = null,
        createdAt = 0L, lastSyncedAt = 0L, coverFilePath = null, photoCount = count
    )

    @Test
    fun `StudioScreen first run leads with Add your photos and hides rotation controls`() {
        var pickerOpened = false
        composeTestRule.setContent {
            FrameShiftTheme {
                StudioScreen(
                    uiState = FrameShiftUiState(),
                    onToggleRotation = {}, onShuffleNow = {}, onNavigateToAlbums = {},
                    onNavigateToSchedule = {}, onQuickConnectGoogle = { pickerOpened = true },
                    onQuickLinkLocalFolder = {}
                )
            }
        }
        composeTestRule.onNodeWithText("Add your photos").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("toggle_rotation_button").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithText("Pick photos").performScrollTo().performClick()
        assertTrue(pickerOpened)
    }

    @Test
    fun `AlbumsScreen add sheet routes each option and cards select the album`() {
        val calls = mutableListOf<String>()
        val state = FrameShiftUiState(
            albums = listOf(
                album(1, "Family", AlbumSourceType.LOCAL_FOLDER_SYNC, 12),
                album(2, "Trip", AlbumSourceType.CLOUD_PHOTO_PICKER, 5)
            ),
            settings = RotationSettings(activeAlbumId = 1)
        )
        composeTestRule.setContent {
            FrameShiftTheme {
                AlbumsScreen(
                    uiState = state,
                    onConnectGooglePhotosApi = { _, _ -> calls += "google" },
                    onOpenSystemPhotoPicker = { _, _ -> calls += "pick" },
                    onLinkLocalFolder = { _, existing -> calls += "folder:$existing" },
                    onSyncLocalFolder = { calls += "sync:$it" },
                    onSetActiveAlbum = { calls += "active:$it" },
                    onOpenAlbumDetail = { calls += "view:$it" },
                    onDeleteAlbum = { calls += "delete:$it" },
                    onCancelGoogleSession = {}, onDismissGoogleStatus = {}
                )
            }
        }

        composeTestRule.onNodeWithTag("album_card_1").assertIsSelected()
        composeTestRule.onNodeWithTag("album_card_2").assertIsNotSelected()
        composeTestRule.onNodeWithTag("album_card_2").performScrollTo().performClick()

        composeTestRule.onNodeWithTag("album_menu_2").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("view_album_2").performClick()

        composeTestRule.onNodeWithTag("album_menu_2").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("delete_album_2").performClick()
        composeTestRule.onNodeWithTag("confirm_delete_album_button").performClick()

        for (option in listOf("add_option_folder", "add_option_pick")) {
            composeTestRule.onNodeWithTag("add_photos_button").performScrollTo().performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag(option).performClick()
            composeTestRule.waitForIdle()
        }

        assertEquals(listOf("active:2", "view:2", "delete:2", "folder:null", "pick"), calls)
    }

    @Test
    fun `first rotation auto-starts only before the wallpaper was ever changed`() {
        val fresh = RotationSettings(activeAlbumId = 1, isRotationEnabled = false, totalSwitchesCount = 0)
        assertTrue(FrameShiftViewModel.shouldAutoStartFirstRotation(fresh, activeAlbumPhotoCount = 3))
        assertFalse(FrameShiftViewModel.shouldAutoStartFirstRotation(fresh, activeAlbumPhotoCount = 0))
        assertFalse(FrameShiftViewModel.shouldAutoStartFirstRotation(fresh.copy(activeAlbumId = null), 3))
        assertFalse(FrameShiftViewModel.shouldAutoStartFirstRotation(fresh.copy(isRotationEnabled = true), 3))
        // User paused after it had already run: adding another album must not restart it.
        assertFalse(FrameShiftViewModel.shouldAutoStartFirstRotation(fresh.copy(totalSwitchesCount = 4), 3))
    }

    @Test
    fun `AlbumsScreen keeps Add more photos on picked albums and explains whole albums`() {
        val calls = mutableListOf<String>()
        val state = FrameShiftUiState(
            albums = listOf(
                album(1, "Family", AlbumSourceType.LOCAL_FOLDER_SYNC, 12).copy(localTreeUri = "content://tree/1"),
                album(2, "Trip", AlbumSourceType.CLOUD_PHOTO_PICKER, 100)
            ),
            settings = RotationSettings(activeAlbumId = 1)
        )
        composeTestRule.setContent {
            FrameShiftTheme {
                AlbumsScreen(
                    uiState = state,
                    onConnectGooglePhotosApi = { _, _ -> calls += "google" },
                    onOpenSystemPhotoPicker = { name, existing -> calls += "pick:$name:$existing" },
                    onLinkLocalFolder = { _, _ -> calls += "folder" },
                    onSyncLocalFolder = { calls += "sync:$it" },
                    onSetActiveAlbum = { calls += "active:$it" },
                    onOpenAlbumDetail = {}, onDeleteAlbum = {},
                    onCancelGoogleSession = {}, onDismissGoogleStatus = {}
                )
            }
        }

        // Only the picked album gets the one-tap button; it adds to that same album.
        assertEquals(0, composeTestRule.onAllNodesWithTag("add_more_album_1").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("add_more_album_2").performScrollTo().performClick()
        assertEquals(listOf("pick:Trip:2"), calls)

        composeTestRule.onNodeWithTag("add_photos_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("add_sheet_album_tip").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("Up to 100 at a time", substring = true).performScrollTo().assertIsDisplayed()
    }
}
