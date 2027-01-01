package io.github.snvishna.frameshift

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.core.app.ApplicationProvider
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.preferences.Screen
import io.github.snvishna.frameshift.ui.components.PhotoDialog
import io.github.snvishna.frameshift.ui.theme.FrameShiftTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp-xhdpi")
class PhotoDialogTest {

    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val photo = PhotoEntity(
        id = 1, albumId = 1, localFilePath = "/x.jpg", fileName = "PXL_20261225_011537185.jpg", captureDate = 20261224
    )
    private val applied = mutableListOf<Set<Screen>>()

    private fun show(photo: PhotoEntity = this.photo) = composeTestRule.setContent {
        FrameShiftTheme {
            PhotoDialog(photo, onApply = { applied += it }, onToggleFavorite = {}, onMove = {}, onRemove = {}, onDismiss = {})
        }
    }

    @Test
    fun `the apply button stays one line high next to every action`() {
        show()
        val button = composeTestRule.onNodeWithTag("apply_single_photo_button").performScrollTo().assertIsDisplayed()
        assertTrue(button.getUnclippedBoundsInRoot().height <= 56.dp)
        val tops = listOf("star_single_photo_button", "move_single_photo_button", "remove_single_photo_button")
            .map { composeTestRule.onNodeWithTag(it).getUnclippedBoundsInRoot().top }
        assertEquals("actions share one row", 1, tops.toSet().size)
    }

    @Test
    fun `apply asks which screen first`() {
        show()
        composeTestRule.onNodeWithTag("apply_single_photo_button").performScrollTo().performClick()
        assertTrue("nothing is applied before choosing", applied.isEmpty())
        composeTestRule.onNodeWithTag("apply_to_lock").performClick()
        composeTestRule.onNodeWithTag("apply_to_home").performClick()
        composeTestRule.onNodeWithTag("apply_to_both").performClick()
        assertEquals(listOf(setOf(Screen.LOCK), setOf(Screen.HOME), setOf(Screen.HOME, Screen.LOCK)), applied)
    }

    @Test
    fun `the file name is copied`() {
        show()
        composeTestRule.onNodeWithTag("copy_file_name_button").performScrollTo().performClick()
        assertEquals("PXL_20261225_011537185.jpg", clipboardText())
    }

    @Test
    fun `the day is searched by capture date, not by the date in the file name`() {
        show()
        composeTestRule.onNodeWithTag("find_same_day_button").performScrollTo().performClick()
        val intent = shadowOf(composeTestRule.activity).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://photos.google.com/search/December%2024%2C%202026", intent.dataString)
        assertEquals("December 24, 2026", clipboardText())
    }

    @Test
    fun `a photo without a known date offers only its name`() {
        show(photo.copy(captureDate = 0))
        composeTestRule.onNodeWithTag("copy_file_name_button").assertExists()
        composeTestRule.onNodeWithTag("find_same_day_button").assertDoesNotExist()
    }

    private fun clipboardText(): String {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return context.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
    }
}
