package io.github.snvishna.frameshift.data.work

import android.content.Context
import android.util.Log
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.snvishna.frameshift.FrameShiftApplication
import io.github.snvishna.frameshift.data.local.AppDatabase
import io.github.snvishna.frameshift.data.storage.StorageMigration

/**
 * Runs [StorageMigration] once per install, in the background, so photos stored by earlier
 * versions shrink to screen size and linked-folder copies are dropped. Resumable: if it is stopped
 * it runs again later and continues; once done it records `storageOptimized` and never runs again.
 */
class StorageOptimizationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? FrameShiftApplication ?: return Result.failure()
        val settingsRepository = app.container.settingsRepository
        val settings = settingsRepository.getCurrentSettings()
        if (settings.storageOptimized) return Result.success()

        val migration = StorageMigration(
            context = app,
            albumDao = AppDatabase.getInstance(app).albumDao(),
            photoStore = app.container.albumRepository.photoStore
        )
        val report = runCatching {
            migration.run(keepOriginals = settings.keepOriginalPhotos) { isStopped }
        }.getOrElse { error ->
            Log.w(TAG, "Storage optimization failed; will retry", error)
            return Result.retry()
        }
        if (!report.complete) return Result.retry()

        settingsRepository.setStorageOptimized(true)
        Log.i(
            TAG,
            "Storage optimized: ${report.optimizedCount} photos resized, " +
                "${report.referencedCount} folder copies dropped, ${report.freedBytes} bytes freed"
        )
        return Result.success()
    }

    companion object {
        private const val TAG = "StorageOptimization"
        const val UNIQUE_WORK_NAME = "storage_optimization"

        /** Queues the one-time optimization; a request already queued or running is kept. */
        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<StorageOptimizationWorker>()
                .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
