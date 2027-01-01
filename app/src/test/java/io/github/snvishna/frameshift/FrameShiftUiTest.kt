package io.github.snvishna.frameshift

import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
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
import io.github.snvishna.frameshift.data.preferences.LockMode
import io.github.snvishna.frameshift.ui.FrameShiftUiState
import io.github.snvishna.frameshift.ui.FrameShiftViewModel
import io.github.snvishna.frameshift.ui.screens.AlbumsScreen
import io.github.snvishna.frameshift.ui.screens.HomeScreen
import io.github.snvishna.frameshift.ui.screens.ScreenSettingsScreen
import io.github.snvishna.frameshift.ui.screens.SettingsScreen
import io.github.snvishna.frameshift.data.preferences.Screen
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextEquals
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

    private fun twoScreenState(lockMode: LockMode) = FrameShiftUiState(
        albums = listOf(
            album(1, "People", AlbumSourceType.CLOUD_PHOTO_PICKER, 12),
            album(2, "Scenery", AlbumSourceType.CLOUD_PHOTO_PICKER, 30)
        ),
        settings = RotationSettings(
            homeAlbumIds = listOf(1L),
            lockMode = lockMode,
            lockAlbumIds = listOf(2L),
            lockIntervalValue = 1,
            lockIntervalUnit = IntervalUnit.HOURS
        )
    )

    @Test
    fun `HomeScreen shows both screens and opens each one's settings`() {
        val calls = mutableListOf<String>()
        composeTestRule.setContent {
            FrameShiftTheme {
                HomeScreen(
                    uiState = twoScreenState(LockMode.OWN),
                    onToggleRotation = { calls += "toggle" },
                    onChangeNow = { calls += "next:$it" },
                    onOpenScreen = { calls += "open:$it" },
                    onOpenAlbums = { calls += "albums" },
                    onOpenSettings = { calls += "settings" },
                    onPickPhotos = {}, onChooseFolder = {}
                )
            }
        }

        composeTestRule.onNodeWithText("People").assertIsDisplayed()
        composeTestRule.onNodeWithText("Scenery").assertIsDisplayed()
        composeTestRule.onNodeWithTag("screen_card_lock").performClick()
        composeTestRule.onNodeWithTag("change_now_home").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("change_now_lock").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("toggle_rotation_button").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("open_settings").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("open_albums").performScrollTo().performClick()

        assertEquals(
            listOf("open:LOCK", "next:HOME", "next:LOCK", "toggle", "settings", "albums"),
            calls
        )
    }

    @Test
    fun `previous is offered on each screen once it has shown another photo`() {
        val calls = mutableListOf<Screen>()
        val state = twoScreenState(LockMode.OWN).let { it.copy(settings = it.settings.copy(lockPastPhotoIds = listOf(4L))) }
        composeTestRule.setContent {
            FrameShiftTheme { HomeScreen(state, {}, {}, {}, {}, {}, {}, {}, onShowPrevious = { calls += it }) }
        }
        composeTestRule.onNodeWithTag("show_previous_home").performScrollTo().assertIsNotEnabled()
        composeTestRule.onNodeWithTag("show_previous_lock").performScrollTo().performClick()
        assertEquals(listOf(Screen.LOCK), calls)
    }

    @Test
    fun `HomeScreen marks a lock screen that follows home or is left alone`() {
        var state by mutableStateOf(twoScreenState(LockMode.SAME_AS_HOME))
        composeTestRule.setContent { FrameShiftTheme { HomeScreen(state, {}, {}, {}, {}, {}, {}, {}) } }

        composeTestRule.onNodeWithTag("screen_status_lock", useUnmergedTree = true).assertTextEquals("Changes with the home screen")
        assertEquals(0, composeTestRule.onAllNodesWithTag("change_now_lock").fetchSemanticsNodes().size)

        state = twoScreenState(LockMode.OFF)
        composeTestRule.onNodeWithTag("screen_status_lock", useUnmergedTree = true).assertTextEquals("Not changed")
        composeTestRule.onNodeWithText("FrameShift leaves this screen alone").assertIsDisplayed()
    }

    @Test
    fun `lock screen settings choose its own album, interval, fit and dimming`() {
        val calls = mutableListOf<String>()
        composeTestRule.setContent {
            FrameShiftTheme {
                ScreenSettingsScreen(
                    screen = Screen.LOCK,
                    uiState = twoScreenState(LockMode.OWN),
                    onBack = { calls += "back" },
                    onSetHomeEnabled = { calls += "home:$it" },
                    onSetLockMode = { calls += "mode:$it" },
                    onToggleAlbum = { calls += "album:$it" },
                    // 60 minutes is the same interval as the 1h quick pick.
                    onSetInterval = { value, unit -> calls += "every:$value$unit" },
                    onSetScaleMode = { calls += "fit:$it" },
                    onSetDimAmount = {},
                    onAddPhotos = { calls += "add" },
                    onManageAlbums = { calls += "manage" }
                )
            }
        }

        composeTestRule.onNodeWithTag("lock_mode_own").assertIsSelected()
        composeTestRule.onNodeWithTag("choose_album_2").performScrollTo().assertIsOn()
        composeTestRule.onNodeWithTag("choose_album_1").performScrollTo().assertIsOff()
        composeTestRule.onNodeWithTag("choose_album_1").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("preset_1h").performScrollTo().assertIsSelected()
        composeTestRule.onNodeWithTag("preset_1w").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("interval_custom_toggle").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("unit_seconds").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("scale_fit_blur").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("screen_add_photos").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("lock_mode_same_as_home").performScrollTo().performClick()

        assertEquals(
            listOf("album:1", "every:7DAYS", "every:30SECONDS", "fit:FIT_BLUR", "add", "mode:SAME_AS_HOME"),
            calls
        )
    }

    @Test
    fun `lock screen settings hide the photo controls while it follows home`() {
        composeTestRule.setContent {
            FrameShiftTheme {
                ScreenSettingsScreen(
                    screen = Screen.LOCK, uiState = twoScreenState(LockMode.SAME_AS_HOME),
                    onBack = {}, onSetHomeEnabled = {}, onSetLockMode = {}, onToggleAlbum = {},
                    onSetInterval = { _, _ -> }, onSetScaleMode = {}, onSetDimAmount = {},
                    onAddPhotos = {}, onManageAlbums = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("lock_mode_same_as_home").assertIsSelected()
        assertEquals(0, composeTestRule.onAllNodesWithTag("choose_album_1").fetchSemanticsNodes().size)
        assertEquals(0, composeTestRule.onAllNodesWithTag("preset_1h").fetchSemanticsNodes().size)
    }

    @Test
    fun `the zoom slider shows for photos shown whole and hides for Fill Screen`() {
        var fill = -1f
        var state by mutableStateOf(twoScreenState(LockMode.OWN))
        composeTestRule.setContent {
            FrameShiftTheme {
                ScreenSettingsScreen(
                    screen = Screen.LOCK, uiState = state,
                    onBack = {}, onSetHomeEnabled = {}, onSetLockMode = {}, onToggleAlbum = {},
                    onSetInterval = { _, _ -> }, onSetScaleMode = {}, onSetDimAmount = {},
                    onAddPhotos = {}, onManageAlbums = {}, onSetFillAmount = { fill = it }
                )
            }
        }
        composeTestRule.onNodeWithTag("fill_amount_slider").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0.8f) }
        assertEquals(0.8f, fill, 0.01f)

        state = state.copy(settings = state.settings.copy(lockScaleMode = WallpaperScaleMode.FILL_CROP))
        composeTestRule.waitForIdle()
        assertEquals(0, composeTestRule.onAllNodesWithTag("fill_amount_slider").fetchSemanticsNodes().size)
    }

    @Test
    fun `SettingsScreen groups the shared settings`() {
        var theme: SystemThemeMode? = null
        var shuffle: Boolean? = null
        composeTestRule.setContent {
            FrameShiftTheme {
                SettingsScreen(
                    settings = RotationSettings(),
                    onBack = {},
                    onToggleShuffle = { shuffle = it },
                    onToggleOnThisDay = {}, onToggleAutoSyncLocalFolders = {},
                    onTogglePauseWhenScreenOff = {}, onToggleRespectBatterySaver = {},
                    onUpdateSystemThemeMode = { theme = it },
                    versionName = "2.2.0"
                )
            }
        }
        composeTestRule.onNodeWithText("Photos").assertIsDisplayed()
        composeTestRule.onNodeWithText("Battery").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("No repeats").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("theme_system_accent_harmony").performScrollTo().performClick()
        composeTestRule.onNodeWithText("FrameShift 2.2.0").performScrollTo().assertIsDisplayed()
        assertEquals(false, shuffle)
        assertEquals(SystemThemeMode.SYSTEM_ACCENT_HARMONY, theme)
    }

    private fun album(id: Long, name: String, source: AlbumSourceType, count: Int) = AlbumWithCount(
        id = id, name = name, sourceType = source.name,
        createdAt = 0L, lastSyncedAt = 0L, coverFilePath = null, photoCount = count
    )

    @Test
    fun `HomeScreen first run leads with Add your photos and hides rotation controls`() {
        var pickerOpened = false
        composeTestRule.setContent {
            FrameShiftTheme {
                HomeScreen(
                    uiState = FrameShiftUiState(),
                    onToggleRotation = {}, onChangeNow = {}, onOpenScreen = {}, onOpenAlbums = {},
                    onOpenSettings = {}, onPickPhotos = { pickerOpened = true }, onChooseFolder = {}
                )
            }
        }
        composeTestRule.onNodeWithText("Add your photos").assertIsDisplayed()
        assertEquals(0, composeTestRule.onAllNodesWithTag("toggle_rotation_button").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("empty_pick_photos_button").performScrollTo().performClick()
        assertTrue(pickerOpened)
    }

    @Test
    fun `AlbumsScreen add sheet routes each option and cards show where albums are used`() {
        val calls = mutableListOf<String>()
        val state = FrameShiftUiState(
            albums = listOf(
                album(1, "Family", AlbumSourceType.LOCAL_FOLDER_SYNC, 12),
                album(2, "Trip", AlbumSourceType.CLOUD_PHOTO_PICKER, 5)
            ),
            settings = RotationSettings(homeAlbumIds = listOf(1L), lockMode = LockMode.OWN, lockAlbumIds = listOf(1L))
        )
        composeTestRule.setContent {
            FrameShiftTheme {
                AlbumsScreen(
                    uiState = state,
                    onOpenSystemPhotoPicker = { _, existing -> calls += "pick:$existing" },
                    onLinkLocalFolder = { _, existing -> calls += "folder:$existing" },
                    onSyncLocalFolder = { calls += "sync:$it" },
                    onOpenAlbumDetail = { calls += "view:$it" },
                    onDeleteAlbum = { calls += "delete:$it" }
                )
            }
        }

        composeTestRule.onNodeWithTag("album_used_on_1", useUnmergedTree = true).assertExists()
        composeTestRule.onNodeWithText("Home · Lock").assertExists()
        assertEquals(0, composeTestRule.onAllNodesWithTag("album_used_on_2", useUnmergedTree = true).fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("album_card_2").performScrollTo().performClick()

        composeTestRule.onNodeWithTag("album_menu_2").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("view_album_2").performClick()

        composeTestRule.onNodeWithTag("album_menu_2").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("delete_album_2").performClick()
        composeTestRule.onNodeWithTag("confirm_delete_album_button").performClick()

        // With albums already there, each option asks which album the photos go to.
        for ((option, destination) in listOf(
            "add_option_folder" to "choose_album_new",
            "add_option_pick" to "choose_album_new",
            "add_option_pick" to "choose_album_1",
            "add_option_folder" to "choose_album_2"
        )) {
            composeTestRule.onNodeWithTag("add_photos_button").performScrollTo().performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag(option).performClick()
            composeTestRule.waitForIdle()
            composeTestRule.onNodeWithTag(destination).performScrollTo().performClick()
            composeTestRule.waitForIdle()
        }

        assertEquals(
            listOf("view:2", "view:2", "delete:2", "folder:null", "pick:null", "pick:1", "folder:2"),
            calls
        )
    }

    @Test
    fun `ticking albums adds and removes them but keeps the last one`() {
        assertEquals(listOf(1L, 2L), FrameShiftViewModel.toggledAlbums(listOf(1L), 2L))
        assertEquals(listOf(2L), FrameShiftViewModel.toggledAlbums(listOf(1L, 2L), 1L))
        assertEquals(null, FrameShiftViewModel.toggledAlbums(listOf(1L), 1L))
    }

    @Test
    fun `screen settings tick several albums and say how many photos they add up to`() {
        val toggled = mutableListOf<Long>()
        val state = FrameShiftUiState(
            albums = listOf(
                album(1, "Family", AlbumSourceType.CLOUD_PHOTO_PICKER, 10),
                album(2, "Trip", AlbumSourceType.CLOUD_PHOTO_PICKER, 5),
                album(3, "Scenery", AlbumSourceType.CLOUD_PHOTO_PICKER, 7)
            ),
            settings = RotationSettings(homeAlbumIds = listOf(1L, 2L))
        )
        composeTestRule.setContent {
            FrameShiftTheme {
                ScreenSettingsScreen(
                    screen = Screen.HOME, uiState = state,
                    onBack = {}, onSetHomeEnabled = {}, onSetLockMode = {},
                    onToggleAlbum = { toggled += it },
                    onSetInterval = { _, _ -> }, onSetScaleMode = {}, onSetDimAmount = {},
                    onAddPhotos = {}, onManageAlbums = {}
                )
            }
        }
        composeTestRule.onNodeWithTag("choose_album_1").performScrollTo().assertIsOn()
        composeTestRule.onNodeWithTag("choose_album_2").performScrollTo().assertIsOn()
        composeTestRule.onNodeWithTag("choose_album_3").performScrollTo().assertIsOff().performClick()
        composeTestRule.onNodeWithText("Using 2 albums · 15 photos, mixed together.").performScrollTo().assertIsDisplayed()
        assertEquals(listOf(3L), toggled)
    }

    @Test
    fun `first rotation auto-starts only before the wallpaper was ever changed`() {
        val fresh = RotationSettings(homeAlbumIds = listOf(1L), isRotationEnabled = false, totalSwitchesCount = 0)
        assertTrue(FrameShiftViewModel.shouldAutoStartFirstRotation(fresh, activeAlbumPhotoCount = 3))
        assertFalse(FrameShiftViewModel.shouldAutoStartFirstRotation(fresh, activeAlbumPhotoCount = 0))
        assertFalse(FrameShiftViewModel.shouldAutoStartFirstRotation(fresh.copy(homeAlbumIds = emptyList()), 3))
        assertFalse(FrameShiftViewModel.shouldAutoStartFirstRotation(fresh.copy(isRotationEnabled = true), 3))
        // User paused after it had already run: adding another album must not restart it.
        assertFalse(FrameShiftViewModel.shouldAutoStartFirstRotation(fresh.copy(totalSwitchesCount = 4), 3))
    }

    @Test
    fun `AlbumsScreen keeps Add more photos on every album and explains whole albums`() {
        val calls = mutableListOf<String>()
        val state = FrameShiftUiState(
            albums = listOf(
                album(1, "Family", AlbumSourceType.LOCAL_FOLDER_SYNC, 12).copy(folderCount = 1),
                album(2, "Trip", AlbumSourceType.CLOUD_PHOTO_PICKER, 100)
            ),
            settings = RotationSettings(homeAlbumIds = listOf(1L))
        )
        composeTestRule.setContent {
            FrameShiftTheme {
                AlbumsScreen(
                    uiState = state,
                    onOpenSystemPhotoPicker = { name, existing -> calls += "pick:$name:$existing" },
                    onLinkLocalFolder = { _, _ -> calls += "folder" },
                    onSyncLocalFolder = { calls += "sync:$it" },
                    onOpenAlbumDetail = {}, onDeleteAlbum = {}
                )
            }
        }

        // Every album, folder albums included, gets the one-tap button; it adds to that same album.
        composeTestRule.onNodeWithTag("add_more_album_1").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("add_more_album_2").performScrollTo().performClick()
        assertEquals(listOf("pick:Family:1", "pick:Trip:2"), calls)

        // A folder album can link another folder; a picked album can link its first.
        composeTestRule.onNodeWithTag("album_menu_1").performScrollTo().performClick()
        composeTestRule.onNodeWithText("Link another folder").assertIsDisplayed()
        composeTestRule.onNodeWithTag("link_folder_album_1").performClick()
        assertEquals("folder", calls.last())

        composeTestRule.onNodeWithTag("add_photos_button").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("add_sheet_album_tip").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("including your albums", substring = true).performScrollTo().assertIsDisplayed()
    }
}
