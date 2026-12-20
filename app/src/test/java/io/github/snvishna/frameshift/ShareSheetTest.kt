package io.github.snvishna.frameshift

import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.ui.share.ShareSheet
import io.github.snvishna.frameshift.ui.share.ShareStep
import io.github.snvishna.frameshift.ui.share.ShareUiState
import io.github.snvishna.frameshift.ui.theme.FrameShiftTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The share sheet's chooser and progress states. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ShareSheetTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val beach = AlbumWithCount(
        id = 3, name = "Beach", sourceType = "CLOUD_PHOTO_PICKER", createdAt = 0, lastSyncedAt = 0,
        coverFilePath = null, photoCount = 12
    )
    private val images = listOf(Uri.parse("content://x/1"), Uri.parse("content://x/2"))

    @Test
    fun `chooser lists albums and creates a named album`() {
        var chosen: AlbumWithCount? = null
        var created: String? = null
        composeTestRule.setContent {
            FrameShiftTheme {
                ShareSheet(
                    state = ShareUiState(images, listOf(beach), ShareStep.Choosing, "Shared Dec 20"),
                    onChooseAlbum = { chosen = it },
                    onCreateAlbum = { created = it },
                    onCancel = {}
                )
            }
        }
        composeTestRule.onNodeWithText("Add 2 photos to…").assertIsDisplayed()
        composeTestRule.onNodeWithText("12 photos").assertIsDisplayed()
        composeTestRule.onNodeWithTag("share_album_3").performClick()
        assertEquals(beach, chosen)

        composeTestRule.onNodeWithTag("share_new_album").performClick()
        composeTestRule.onNodeWithTag("share_new_album_create").performClick()
        assertEquals("Shared Dec 20", created)
    }

    @Test
    fun `progress state shows the album`() {
        composeTestRule.setContent {
            FrameShiftTheme {
                ShareSheet(
                    state = ShareUiState(images, listOf(beach), ShareStep.Preparing("Beach", 1, 2), ""),
                    onChooseAlbum = {}, onCreateAlbum = {}, onCancel = {}
                )
            }
        }
        composeTestRule.onNodeWithText("Adding to Beach…").assertIsDisplayed()
        composeTestRule.onNodeWithText("Getting photos ready · 1 of 2").assertIsDisplayed()
    }
}
