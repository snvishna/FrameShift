package com.example.wallpaper

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.FrameShiftApplication

class LocalFolderSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FrameShiftApplication ?: return Result.failure()
        val settings = app.container.settingsRepository.getCurrentSettings()
        if (!settings.autoSyncLocalFolders) {
            return Result.success()
        }

        return runCatching {
            app.container.albumRepository.syncAllLocalFolders()
            app.container.settingsRepository.recordFolderSyncTimestamp(System.currentTimeMillis())
            Result.success()
        }.getOrElse {
            Result.retry()
        }
    }
}
