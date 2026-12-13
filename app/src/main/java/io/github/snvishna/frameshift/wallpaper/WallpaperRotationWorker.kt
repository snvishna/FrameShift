package io.github.snvishna.frameshift.wallpaper

import android.content.Context
import android.os.PowerManager
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.snvishna.frameshift.FrameShiftApplication

class WallpaperRotationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FrameShiftApplication ?: return Result.failure()
        val settings = app.container.settingsRepository.getCurrentSettings()
        if (!settings.isRotationEnabled || settings.activeAlbumId == null) {
            return Result.success()
        }

        if (settings.respectBatterySaver) {
            val pm = applicationContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (pm?.isPowerSaveMode == true) {
                return Result.success()
            }
        }

        val outcome = app.container.wallpaperRotator.rotateOnce(scheduleNext = true)
        return if (outcome.success) Result.success() else Result.retry()
    }
}
