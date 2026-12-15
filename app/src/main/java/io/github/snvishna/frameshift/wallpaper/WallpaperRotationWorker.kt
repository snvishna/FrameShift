package io.github.snvishna.frameshift.wallpaper

import android.content.Context
import android.os.PowerManager
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.snvishna.frameshift.FrameShiftApplication
import io.github.snvishna.frameshift.data.preferences.Screen

class WallpaperRotationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FrameShiftApplication ?: return Result.failure()
        val settings = app.container.settingsRepository.getCurrentSettings()
        if (!settings.isRotationEnabled || !settings.hasSomethingToRotate) {
            return Result.success()
        }
        // Jobs scheduled before 2.2 carry no screen: they rotate every scheduled screen.
        val screens = inputData.getString(KEY_SCREEN)
            ?.let { name -> Screen.entries.firstOrNull { it.name == name } }
            ?.let { setOf(it) }
        if (screens != null && screens.none { it in settings.scheduledScreens }) {
            return Result.success()
        }

        if (settings.respectBatterySaver) {
            val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm?.isPowerSaveMode == true) {
                return Result.success()
            }
        }

        val outcome = app.container.wallpaperRotator.rotateOnce(scheduleNext = true, screens = screens)
        return if (outcome.success) Result.success() else Result.retry()
    }

    companion object {
        const val KEY_SCREEN = "screen"
    }
}
