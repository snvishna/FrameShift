package io.github.snvishna.frameshift

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.snvishna.frameshift.data.preferences.IntervalUnit
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.data.preferences.WallpaperTarget
import io.github.snvishna.frameshift.ui.FrameShiftUiState
import io.github.snvishna.frameshift.ui.screens.ScheduleScreen
import io.github.snvishna.frameshift.ui.screens.StudioScreen
import io.github.snvishna.frameshift.ui.theme.FrameShiftTheme
import org.junit.Assert.assertEquals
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
            settings = RotationSettings(wallpaperTarget = WallpaperTarget.LOCK)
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
        composeTestRule.onNodeWithTag("preview_mode_home").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Home Screen Untouched").assertIsDisplayed()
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
}
