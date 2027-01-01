package io.github.snvishna.frameshift

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.STORAGE_LIMIT_AUTO
import io.github.snvishna.frameshift.data.storage.BYTES_PER_MB
import io.github.snvishna.frameshift.ui.FrameShiftUiState
import io.github.snvishna.frameshift.ui.components.STORAGE_LIMIT_STEPS_MB
import io.github.snvishna.frameshift.ui.components.StorageUiState
import io.github.snvishna.frameshift.ui.screens.AlbumDetailScreen
import io.github.snvishna.frameshift.ui.screens.HomeScreen
import io.github.snvishna.frameshift.ui.screens.SettingsScreen
import io.github.snvishna.frameshift.ui.theme.FrameShiftTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Settings → Storage and the star toggles. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StorageSettingsUiTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun settingsScreen(
        storage: StorageUiState,
        removes: Int,
        applied: MutableList<Int>,
        previewed: MutableList<Int> = mutableListOf(),
        keepOriginals: MutableList<Boolean> = mutableListOf()
    ) {
        composeTestRule.setContent {
            FrameShiftTheme {
                SettingsScreen(
                    settings = RotationSettings(),
                    onBack = {}, onToggleShuffle = {}, onToggleOnThisDay = {},
                    onToggleAutoSyncLocalFolders = {}, onTogglePauseWhenScreenOff = {},
                    onToggleRespectBatterySaver = {}, onUpdateSystemThemeMode = {},
                    storage = storage,
                    onPreviewStorageLimit = { mb -> previewed += mb; removes },
                    onSetStorageLimit = { applied += it },
                    onToggleKeepOriginalPhotos = { keepOriginals += it }
                )
            }
        }
    }

    @Test
    fun `Auto shows usage and counts, and the keep-originals switch`() {
        val keep = mutableListOf<Boolean>()
        settingsScreen(
            StorageUiState(ownedBytes = 412 * BYTES_PER_MB, ownedCount = 318, favoriteCount = 24),
            removes = 0,
            applied = mutableListOf(),
            keepOriginals = keep
        )
        composeTestRule.onNodeWithTag("storage_usage").performScrollTo().assertTextEquals("412 MB used")
        composeTestRule.onNodeWithTag("storage_counts").assertTextEquals("318 photos · 24 starred")
        composeTestRule.onNodeWithTag("storage_auto").performScrollTo().assertIsSelected()
        assertEquals(0, composeTestRule.onAllNodesWithTag("storage_limit_slider").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithText("Keep original photos").performScrollTo().performClick()
        assertEquals(listOf(true), keep)
    }

    @Test
    fun `a limit that removes photos is confirmed first`() {
        val applied = mutableListOf<Int>()
        val previewed = mutableListOf<Int>()
        var storage by mutableStateOf(
            StorageUiState(ownedBytes = 412 * BYTES_PER_MB, ownedCount = 318, favoriteCount = 24, limitMb = 500)
        )
        composeTestRule.setContent {
            FrameShiftTheme {
                SettingsScreen(
                    settings = RotationSettings(),
                    onBack = {}, onToggleShuffle = {}, onToggleOnThisDay = {},
                    onToggleAutoSyncLocalFolders = {}, onTogglePauseWhenScreenOff = {},
                    onToggleRespectBatterySaver = {}, onUpdateSystemThemeMode = {},
                    storage = storage,
                    onPreviewStorageLimit = { mb -> previewed += mb; 84 },
                    onSetStorageLimit = { applied += it }
                )
            }
        }
        composeTestRule.onNodeWithTag("storage_usage").performScrollTo().assertTextEquals("412 MB of 500 MB")
        composeTestRule.onNodeWithTag("storage_limit_value").performScrollTo().assertTextEquals("500 MB")
        // 412 MB / 318 photos ≈ 1.3 MB each, so 500 MB holds about 385.
        composeTestRule.onNodeWithTag("storage_estimate").assertTextEquals("≈ 385 photos")

        // Lower to 200 MB (the first step).
        composeTestRule.onNodeWithTag("storage_limit_slider").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        composeTestRule.waitForIdle()
        assertEquals(listOf(200), previewed)
        assertTrue("nothing applied before confirming", applied.isEmpty())
        composeTestRule.onNodeWithText("This removes your 84 oldest photos. Starred photos stay.").assertIsDisplayed()

        // Cancel keeps the old limit.
        composeTestRule.onNodeWithTag("cancel_storage_limit_button").performClick()
        assertTrue(applied.isEmpty())
        composeTestRule.onNodeWithTag("storage_limit_value").assertTextEquals("500 MB")

        composeTestRule.onNodeWithTag("storage_limit_slider").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("confirm_storage_limit_button").performClick()
        assertEquals(listOf(200), applied)

        // Starred photos over the limit show a warning.
        storage = storage.copy(limitMb = 200, favoriteBytes = 250 * BYTES_PER_MB)
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("storage_over_limit_warning").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `choosing Custom starts at a limit that removes nothing, and Auto applies directly`() {
        val applied = mutableListOf<Int>()
        settingsScreen(
            StorageUiState(ownedBytes = 412 * BYTES_PER_MB, ownedCount = 318),
            removes = 0,
            applied = applied
        )
        composeTestRule.onNodeWithTag("storage_custom").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf(500), applied)
        assertEquals(STORAGE_LIMIT_STEPS_MB.size, 10)
    }

    @Test
    fun `switching back to Auto needs no confirmation`() {
        val applied = mutableListOf<Int>()
        val previewed = mutableListOf<Int>()
        settingsScreen(StorageUiState(limitMb = 300), removes = 5, applied = applied, previewed = previewed)
        composeTestRule.onNodeWithTag("storage_auto").performScrollTo().performClick()
        composeTestRule.waitForIdle()
        assertEquals(listOf(STORAGE_LIMIT_AUTO), applied)
        assertTrue(previewed.isEmpty())
    }

    @Test
    fun `photos can be starred from the album grid and the home screen`() {
        val photos = listOf(
            PhotoEntity(id = 1, albumId = 1, localFilePath = "/a.jpg", fileName = "a.jpg"),
            PhotoEntity(id = 2, albumId = 1, localFilePath = "/b.jpg", fileName = "b.jpg", isFavorite = true)
        )
        val toggled = mutableListOf<Long>()
        composeTestRule.setContent {
            FrameShiftTheme {
                AlbumDetailScreen(
                    album = null, photos = photos, currentHomePhotoId = null, currentLockPhotoId = null,
                    onBack = {}, onApplyPhotoNow = { _, _ -> }, onRemovePhoto = {}, onAddPhotos = {},
                    onSyncFolders = {}, onRenameAlbum = {},
                    onToggleFavorite = { toggled += it.id }
                )
            }
        }
        composeTestRule.onNodeWithTag("star_photo_1").performClick()
        composeTestRule.onNodeWithTag("star_photo_2").performClick()
        assertEquals(listOf(1L, 2L), toggled)
        composeTestRule.onNodeWithContentDescription("Unstar photo").assertIsDisplayed()
    }

    @Test
    fun `the home screen card stars the photo on screen`() {
        val shown = PhotoEntity(id = 9, albumId = 1, localFilePath = "/x.jpg", fileName = "x.jpg")
        val toggled = mutableListOf<Long>()
        composeTestRule.setContent {
            FrameShiftTheme {
                HomeScreen(
                    uiState = FrameShiftUiState(
                        albums = listOf(AlbumWithCount(1, "People", "CLOUD_PHOTO_PICKER", 0, 0, null, 3, 0)),
                        settings = RotationSettings(homeAlbumIds = listOf(1L), currentHomePhotoId = 9),
                        currentHomePhoto = shown
                    ),
                    onToggleRotation = {}, onChangeNow = {}, onOpenScreen = {}, onOpenAlbums = {},
                    onOpenSettings = {}, onPickPhotos = {}, onChooseFolder = {},
                    onToggleFavorite = { toggled += it.id }
                )
            }
        }
        composeTestRule.onNodeWithTag("keep_photo_home").performClick()
        assertEquals(9L, toggled.first())
    }
}
