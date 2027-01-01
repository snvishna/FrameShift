package io.github.snvishna.frameshift

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.core.content.UnusedAppRestrictionsConstants
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.ui.FrameShiftUiState
import io.github.snvishna.frameshift.ui.KeepRunningStatus
import io.github.snvishna.frameshift.ui.screens.HomeScreen
import io.github.snvishna.frameshift.ui.screens.SettingsScreen
import io.github.snvishna.frameshift.ui.shouldShowKeepRunningCard
import io.github.snvishna.frameshift.ui.theme.FrameShiftTheme
import io.github.snvishna.frameshift.ui.unusedAppRestrictionsActive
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
class KeepRunningTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val needsBoth = KeepRunningStatus(batteryUnrestricted = false, pauseIfUnusedOff = false)

    @Test
    fun `hibernation counts as active only while the pause-if-unused switch is on`() {
        assertTrue(unusedAppRestrictionsActive(UnusedAppRestrictionsConstants.API_31))
        assertTrue(unusedAppRestrictionsActive(UnusedAppRestrictionsConstants.API_30))
        assertTrue(unusedAppRestrictionsActive(UnusedAppRestrictionsConstants.API_30_BACKPORT))
        assertFalse(unusedAppRestrictionsActive(UnusedAppRestrictionsConstants.DISABLED))
        assertFalse(unusedAppRestrictionsActive(UnusedAppRestrictionsConstants.FEATURE_NOT_AVAILABLE))
        assertFalse(unusedAppRestrictionsActive(UnusedAppRestrictionsConstants.ERROR))
    }

    @Test
    fun `card appears after rotation starts and goes away when done or dismissed`() {
        val running = RotationSettings(isRotationEnabled = true)
        assertFalse("not before the first change", shouldShowKeepRunningCard(RotationSettings(), needsBoth))
        assertTrue(shouldShowKeepRunningCard(running, needsBoth))
        assertTrue("paused but has run before", shouldShowKeepRunningCard(RotationSettings(totalSwitchesCount = 3), needsBoth))
        assertFalse(shouldShowKeepRunningCard(running, KeepRunningStatus(batteryUnrestricted = true, pauseIfUnusedOff = true)))
        assertFalse(shouldShowKeepRunningCard(running.copy(keepRunningTipDismissed = true), needsBoth))
    }

    @Test
    fun `Home card opens the right settings and can be dismissed`() {
        val calls = mutableListOf<String>()
        val state = FrameShiftUiState(
            albums = listOf(
                AlbumWithCount(1, "Family", AlbumSourceType.CLOUD_PHOTO_PICKER.name, 0L, 0L, null, 5)
            ),
            settings = RotationSettings(homeAlbumIds = listOf(1L), isRotationEnabled = true)
        )
        composeTestRule.setContent {
            FrameShiftTheme {
                HomeScreen(
                    uiState = state,
                    onToggleRotation = {}, onChangeNow = {}, onOpenScreen = {}, onOpenAlbums = {},
                    onOpenSettings = {}, onPickPhotos = {}, onChooseFolder = {},
                    keepRunning = KeepRunningStatus(batteryUnrestricted = false, pauseIfUnusedOff = true),
                    onOpenBatterySettings = { calls += "battery" },
                    onOpenPauseIfUnusedSettings = { calls += "unused" },
                    onDismissKeepRunning = { calls += "dismiss" }
                )
            }
        }

        composeTestRule.onNodeWithTag("keep_running_card").performScrollTo().assertIsDisplayed()
        // Already-done settings show a checkmark instead of a button.
        assertEquals(0, composeTestRule.onAllNodesWithTag("keep_running_unused_open").fetchSemanticsNodes().size)
        composeTestRule.onNodeWithTag("keep_running_unused_done").assertExists()

        composeTestRule.onNodeWithTag("keep_running_battery_open").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("keep_running_dismiss").performScrollTo().performClick()
        assertEquals(listOf("battery", "dismiss"), calls)
    }

    @Test
    fun `settings link to the privacy policy`() {
        val opened = mutableListOf<String>()
        val uriHandler = object : UriHandler { override fun openUri(uri: String) { opened += uri } }
        composeTestRule.setContent {
            CompositionLocalProvider(LocalUriHandler provides uriHandler) {
                FrameShiftTheme { SettingsScreen(RotationSettings(), {}, {}, {}, {}, {}, {}, {}) }
            }
        }
        composeTestRule.onNodeWithTag("open_privacy_policy").performScrollTo().performClick()
        assertEquals(listOf("https://github.com/snvishna/FrameShift/blob/main/PRIVACY.md"), opened)
    }
}
