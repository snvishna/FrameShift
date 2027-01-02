package io.github.snvishna.frameshift

import android.content.Intent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.ui.FrameShiftUiState
import io.github.snvishna.frameshift.ui.KeepRunningStatus
import io.github.snvishna.frameshift.ui.isInstalledFromPlay
import io.github.snvishna.frameshift.ui.openPlayListing
import io.github.snvishna.frameshift.ui.screens.HomeScreen
import io.github.snvishna.frameshift.ui.shouldAskForReview
import io.github.snvishna.frameshift.ui.theme.FrameShiftTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ReviewRequestTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private val app: FrameShiftApplication = ApplicationProvider.getApplicationContext()
    private val installedAt = 1_000L
    private val weekLater = installedAt + TimeUnit.DAYS.toMillis(7)
    private val inUse = RotationSettings(
        homeAlbumIds = listOf(1L), isRotationEnabled = true, totalSwitchesCount = 20, keepRunningTipDismissed = true
    )

    private fun asks(
        settings: RotationSettings = inUse,
        fromPlay: Boolean = true,
        now: Long = weekLater
    ) = shouldAskForReview(settings, fromPlay, installedAt, now)

    @Test
    fun `asks only after a week of real use, and only Google Play installs`() {
        assertTrue(asks())
        assertFalse("too early", asks(now = weekLater - 1))
        assertFalse("too few changes", asks(inUse.copy(totalSwitchesCount = 19)))
        assertFalse("paused", asks(inUse.copy(isRotationEnabled = false)))
        assertFalse("not from Play", asks(fromPlay = false))
        assertFalse("already answered", asks(inUse.copy(reviewAsked = true)))
    }

    @Test
    fun `the answer is remembered`() = runBlocking {
        app.container.settingsRepository.setReviewAsked()
        assertTrue(app.container.settingsRepository.settingsFlow.first().reviewAsked)
    }

    @Test
    fun `knows whether Google Play installed the app, and opens its page there`() {
        assertFalse(isInstalledFromPlay(app))
        shadowOf(app.packageManager).setInstallSourceInfo(app.packageName, "com.android.vending", "com.android.vending")
        assertTrue(isInstalledFromPlay(app))

        openPlayListing(app)
        val intent = shadowOf(app).nextStartedActivity
        assertEquals(Intent.ACTION_VIEW, intent.action)
        assertEquals("https://play.google.com/store/apps/details?id=${app.packageName}", intent.dataString)
    }

    @Test
    fun `Home shows the card with two answers, but never next to the battery card`() {
        val calls = mutableListOf<String>()
        val state = mutableStateOf(KeepRunningStatus(batteryUnrestricted = true, pauseIfUnusedOff = true))
        composeTestRule.setContent {
            FrameShiftTheme {
                HomeScreen(
                    uiState = FrameShiftUiState(
                        albums = listOf(AlbumWithCount(1, "Family", AlbumSourceType.CLOUD_PHOTO_PICKER.name, 0L, 0L, null, 5)),
                        settings = inUse.copy(isRotationEnabled = false, keepRunningTipDismissed = false)
                    ),
                    onToggleRotation = {}, onChangeNow = {}, onOpenScreen = {}, onOpenAlbums = {},
                    onOpenSettings = {}, onPickPhotos = {}, onChooseFolder = {},
                    keepRunning = state.value,
                    askForReview = true,
                    onReview = { calls += "review" },
                    onDismissReview = { calls += "dismiss" }
                )
            }
        }
        composeTestRule.onNodeWithTag("review_open").performScrollTo().performClick()
        composeTestRule.onNodeWithTag("review_dismiss").performScrollTo().performClick()
        assertEquals(listOf("review", "dismiss"), calls)

        state.value = KeepRunningStatus(batteryUnrestricted = false, pauseIfUnusedOff = true)
        composeTestRule.waitForIdle()
        assertEquals(0, composeTestRule.onAllNodesWithTag("review_card").fetchSemanticsNodes().size)
    }
}
