package io.github.snvishna.frameshift

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.datastore.preferences.core.mutablePreferencesOf
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.preferences.IntervalUnit
import io.github.snvishna.frameshift.data.preferences.LockMode
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.SettingsKeys
import io.github.snvishna.frameshift.data.preferences.toRotationSettings
import io.github.snvishna.frameshift.ui.FrameShiftUiState
import io.github.snvishna.frameshift.ui.KeepRunningStatus
import io.github.snvishna.frameshift.ui.screens.OnboardingScreen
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
class OnboardingTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `fresh installs see setup and existing users with photos skip it`() {
        assertFalse(mutablePreferencesOf().toRotationSettings().onboardingDone)
        assertTrue(mutablePreferencesOf(SettingsKeys.ACTIVE_ALBUM_ID to 4L).toRotationSettings().onboardingDone)
        assertTrue(mutablePreferencesOf(SettingsKeys.TOTAL_SWITCHES to 12).toRotationSettings().onboardingDone)
        assertFalse(
            "an explicit choice wins",
            mutablePreferencesOf(SettingsKeys.ACTIVE_ALBUM_ID to 4L, SettingsKeys.ONBOARDING_DONE to false)
                .toRotationSettings().onboardingDone
        )
        assertTrue(mutablePreferencesOf(SettingsKeys.ONBOARDING_DONE to true).toRotationSettings().onboardingDone)
    }

    @Test
    fun `walks through every step and finishes with Done`() {
        val calls = mutableListOf<String>()
        val state = FrameShiftUiState(
            settings = RotationSettings(),
            albums = listOf(AlbumWithCount(7, "Family", AlbumSourceType.LOCAL_FOLDER_SYNC.name, "content://tree", 0L, 0L, null, 42)),
            isLoaded = true
        )
        setContent(state, calls, notificationsAllowed = false)

        composeTestRule.onNodeWithTag("onboarding_next").performClick()

        // Photos
        composeTestRule.onNodeWithTag("onboarding_choose_folder").performClick()
        composeTestRule.onNodeWithTag("onboarding_pick_photos").performClick()
        composeTestRule.onNodeWithTag("onboarding_album_7").assertIsDisplayed()
        composeTestRule.onNodeWithTag("onboarding_next").performClick()

        // How it changes
        composeTestRule.onNodeWithTag("preset_1h").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("onboarding_lock_own").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("onboarding_next").performClick()

        // Keep it running: battery and notifications still needed, hibernation already off
        composeTestRule.onNodeWithTag("onboarding_notifications_open").performClick()
        composeTestRule.onNodeWithTag("onboarding_battery_open").performClick()
        composeTestRule.onNodeWithTag("onboarding_unused_done").assertIsDisplayed()
        composeTestRule.onNodeWithTag("onboarding_next").performClick()

        composeTestRule.onNodeWithTag("onboarding_done").performClick()

        assertEquals(
            listOf("folder", "pick", "interval:1 HOURS", "lock:OWN", "notifications", "battery", "finish"),
            calls
        )
    }

    @Test
    fun `Skip on the first page finishes setup and Back returns a step`() {
        val calls = mutableListOf<String>()
        setContent(FrameShiftUiState(isLoaded = true), calls, notificationsAllowed = null)

        composeTestRule.onNodeWithTag("onboarding_next").performClick()
        composeTestRule.onNodeWithTag("onboarding_choose_folder").assertIsDisplayed()
        composeTestRule.onNodeWithTag("onboarding_back").performClick()
        composeTestRule.onNodeWithTag("onboarding_skip").performClick()

        assertEquals(listOf("finish"), calls)
    }

    private fun setContent(state: FrameShiftUiState, calls: MutableList<String>, notificationsAllowed: Boolean?) {
        composeTestRule.setContent {
            FrameShiftTheme {
                OnboardingScreen(
                    uiState = state,
                    keepRunning = KeepRunningStatus(batteryUnrestricted = false, pauseIfUnusedOff = true),
                    notificationsAllowed = notificationsAllowed,
                    onChooseFolder = { calls += "folder" },
                    onPickPhotos = { calls += "pick" },
                    onSetInterval = { value: Int, unit: IntervalUnit -> calls += "interval:$value $unit" },
                    onSetLockMode = { mode: LockMode -> calls += "lock:$mode" },
                    onAllowNotifications = { calls += "notifications" },
                    onOpenBatterySettings = { calls += "battery" },
                    onOpenPauseIfUnusedSettings = { calls += "unused" },
                    onFinish = { calls += "finish" }
                )
            }
        }
    }
}
