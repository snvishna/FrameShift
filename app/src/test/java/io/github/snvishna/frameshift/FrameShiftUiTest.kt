package io.github.snvishna.frameshift

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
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
}
