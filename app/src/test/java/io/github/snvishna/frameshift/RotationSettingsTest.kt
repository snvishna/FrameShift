package io.github.snvishna.frameshift

import io.github.snvishna.frameshift.data.preferences.IntervalUnit
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RotationSettingsTest {

    @Test
    fun `defaults prioritize smart framing, system theme adaptation, and battery safety`() {
        val defaults = RotationSettings()
        assertEquals(WallpaperScaleMode.SMART_FIT, defaults.scaleMode)
        assertEquals(SystemThemeMode.ADAPT_SYSTEM, defaults.systemThemeMode)
        assertTrue(defaults.pauseWhenScreenOff)
        assertTrue(defaults.respectBatterySaver)
        assertTrue(defaults.autoSyncLocalFolders)
        assertTrue(defaults.shuffleEnabled)
    }

    @Test
    fun `intervalMillis enforces 5-second safety minimum`() {
        val tooFast = RotationSettings(intervalValue = 1, intervalUnit = IntervalUnit.SECONDS)
        assertEquals(5_000L, tooFast.intervalMillis)
        assertEquals(5L, tooFast.intervalSeconds)
    }

    @Test
    fun `usesForegroundTimer switches cleanly at 15-minute WorkManager boundary`() {
        val fourteenMin = RotationSettings(homeAlbumIds = listOf(1L), intervalValue = 14, intervalUnit = IntervalUnit.MINUTES)
        val fifteenMin = RotationSettings(homeAlbumIds = listOf(1L), intervalValue = 15, intervalUnit = IntervalUnit.MINUTES)
        val oneHour = RotationSettings(homeAlbumIds = listOf(1L), intervalValue = 1, intervalUnit = IntervalUnit.HOURS)

        assertTrue(fourteenMin.usesForegroundTimer)
        assertFalse(fifteenMin.usesForegroundTimer)
        assertFalse(oneHour.usesForegroundTimer)
    }

    @Test
    fun `formattedInterval produces crisp human-readable labels`() {
        assertEquals("30 sec", RotationSettings(intervalValue = 30, intervalUnit = IntervalUnit.SECONDS).formattedInterval())
        assertEquals("5 min", RotationSettings(intervalValue = 5, intervalUnit = IntervalUnit.MINUTES).formattedInterval())
        assertEquals("1 hr", RotationSettings(intervalValue = 1, intervalUnit = IntervalUnit.HOURS).formattedInterval())
        assertEquals("6 hrs", RotationSettings(intervalValue = 6, intervalUnit = IntervalUnit.HOURS).formattedInterval())
        assertEquals("1 day", RotationSettings(intervalValue = 1, intervalUnit = IntervalUnit.DAYS).formattedInterval())
        assertEquals("7 days", RotationSettings(intervalValue = 7, intervalUnit = IntervalUnit.DAYS).formattedInterval())
    }

    @Test
    fun `day intervals run on WorkManager and a week is the longest interval`() {
        val week = RotationSettings(intervalValue = 7, intervalUnit = IntervalUnit.DAYS)
        assertFalse(week.usesForegroundTimer)
        assertEquals(7L * 24L * 60L * 60L * 1000L, week.intervalMillis)
        assertEquals(RotationSettings(intervalValue = 168, intervalUnit = IntervalUnit.HOURS).intervalMillis, week.intervalMillis)
    }
}
