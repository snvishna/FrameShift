package io.github.snvishna.frameshift.wallpaper

import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.UiText
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.Screen
import io.github.snvishna.frameshift.data.preferences.SettingsRepository
import java.util.concurrent.TimeUnit

class RotationScheduler(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val wallpaperRotator: WallpaperRotator
) {

    suspend fun startOrUpdateRotation(applyImmediately: Boolean = true): RotationOutcome? {
        val settings = settingsRepository.getCurrentSettings()
        if (!settings.hasSomethingToRotate) {
            stopRotation()
            return RotationOutcome(false, UiText.Resource(R.string.rotation_select_active_album_first))
        }

        settingsRepository.setRotationEnabled(true)

        if (settings.autoSyncLocalFolders) {
            ensurePeriodicLocalFolderSync()
        }

        return if (settings.usesForegroundTimer) {
            // The timer service drives every screen, so the two schedules never run twice.
            cancelWorkManager()
            startForegroundTimerService(applyImmediately = applyImmediately)
            null
        } else {
            stopForegroundTimerService()
            scheduleWorkManager(settings)
            if (applyImmediately) {
                wallpaperRotator.rotateOnce(scheduleNext = true)
            } else {
                null
            }
        }
    }

    suspend fun stopRotation() {
        settingsRepository.setRotationEnabled(false)
        stopForegroundTimerService()
        cancelWorkManager()
    }

    suspend fun rescheduleIfActive() {
        val settings = settingsRepository.getCurrentSettings()
        if (!settings.isRotationEnabled) return
        if (settings.hasSomethingToRotate) {
            startOrUpdateRotation(applyImmediately = false)
        } else {
            stopRotation()
        }
    }

    /**
     * Idempotently makes sure an enabled sub-15-minute rotation has its timer service running,
     * without resetting the countdown. Safe to call on every app resume.
     */
    suspend fun ensureForegroundTimerRunning() {
        val settings = settingsRepository.getCurrentSettings()
        if (!settings.isRotationEnabled || !settings.hasSomethingToRotate || !settings.usesForegroundTimer) {
            return
        }
        val intent = Intent(context, WallpaperRotationService::class.java).apply {
            action = WallpaperRotationService.ACTION_ENSURE_RUNNING
        }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (e: IllegalStateException) {
            Log.w(TAG, "Foreground timer service could not be started", e)
        }
    }

    fun ensurePeriodicLocalFolderSync() {
        val constraints = Constraints.Builder()
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<LocalFolderSyncWorker>(30L, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            LOCAL_SYNC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun cancelPeriodicLocalFolderSync() {
        WorkManager.getInstance(context).cancelUniqueWork(LOCAL_SYNC_WORK_NAME)
    }

    private fun startForegroundTimerService(applyImmediately: Boolean) {
        val intent = Intent(context, WallpaperRotationService::class.java).apply {
            action = WallpaperRotationService.ACTION_START_ROTATION
            putExtra(WallpaperRotationService.EXTRA_APPLY_IMMEDIATELY, applyImmediately)
        }
        try {
            ContextCompat.startForegroundService(context, intent)
        } catch (e: IllegalStateException) {
            // Android 12+ throws ForegroundServiceStartNotAllowedException (an IllegalStateException)
            // when the app is in the background without an exemption. Rotation stays enabled and the
            // service is restarted by ensureForegroundTimerRunning() the next time the app is resumed.
            Log.w(TAG, "Foreground timer service could not be started from the background", e)
        }
    }

    private fun stopForegroundTimerService() {
        val intent = Intent(context, WallpaperRotationService::class.java)
        context.stopService(intent)
    }

    private fun scheduleWorkManager(settings: RotationSettings) {
        val workManager = WorkManager.getInstance(context)
        for (screen in Screen.entries) {
            if (screen !in settings.scheduledScreens) {
                workManager.cancelUniqueWork(workNameFor(screen))
                continue
            }
            val minutes = (settings.screen(screen).intervalMillis / 60_000L).coerceAtLeast(15L)
            val constraints = Constraints.Builder()
                .setRequiresBatteryNotLow(settings.respectBatterySaver)
                .build()
            val request = PeriodicWorkRequestBuilder<WallpaperRotationWorker>(minutes, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .setInitialDelay(minutes, TimeUnit.MINUTES)
                .setInputData(workDataOf(WallpaperRotationWorker.KEY_SCREEN to screen.name))
                .build()
            workManager.enqueueUniquePeriodicWork(
                workNameFor(screen),
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }
    }

    private fun cancelWorkManager() {
        val workManager = WorkManager.getInstance(context)
        Screen.entries.forEach { workManager.cancelUniqueWork(workNameFor(it)) }
    }

    companion object {
        private const val TAG = "RotationScheduler"
        // The home screen keeps the pre-2.2 name, so an update replaces the old job instead of adding one.
        private const val UNIQUE_WORK_NAME = "frameshift_periodic_wallpaper_rotation"
        private const val LOCK_WORK_NAME = "frameshift_periodic_wallpaper_rotation_lock"

        internal fun workNameFor(screen: Screen): String = when (screen) {
            Screen.HOME -> UNIQUE_WORK_NAME
            Screen.LOCK -> LOCK_WORK_NAME
        }
        private const val LOCAL_SYNC_WORK_NAME = "frameshift_periodic_local_folder_sync"
    }
}
