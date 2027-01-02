package io.github.snvishna.frameshift.data.work

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.snvishna.frameshift.FrameShiftApplication
import io.github.snvishna.frameshift.MainActivity
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.preferences.SettingsRepository
import kotlinx.coroutines.CancellationException

/**
 * Base class for the one-off import workers. Imports are user-initiated, so they run as expedited
 * work and promote themselves to a foreground service (low-importance progress notification) so
 * that the import keeps running while the user is in another app (e.g. the Google Photos picker in
 * a Custom Tab) and is not lost if the UI process would otherwise be reclaimed.
 *
 * Subclasses stay thin: [AlbumRepository][io.github.snvishna.frameshift.data.repository.AlbumRepository]
 * does the actual work.
 */
abstract class ImportWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    protected abstract val notificationId: Int

    @get:StringRes
    protected abstract val notificationTitleRes: Int

    private var lastNotificationUpdateMs = 0L
    private var isForeground = false

    protected abstract suspend fun runImport(app: FrameShiftApplication): Result

    final override suspend fun doWork(): Result {
        val app = applicationContext as? FrameShiftApplication
            ?: return failure(applicationContext.getString(R.string.error_app_not_initialized))
        // Promotion can be refused on Android 12+ when the app is already in the background (e.g.
        // the job was deferred); the import then simply runs as a regular/expedited job.
        isForeground = runCatching { setForeground(getForegroundInfo()) }.isSuccess
        return try {
            runImport(app)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failure(e.localizedMessage ?: applicationContext.getString(R.string.error_import_failed))
        }
    }

    override suspend fun getForegroundInfo(): ForegroundInfo =
        buildForegroundInfo(applicationContext.getString(R.string.notif_import_starting), 0, 0)

    /**
     * Publishes progress to observers (via WorkManager) and, throttled, to the notification.
     * Safe to call from non-suspending repository callbacks.
     */
    protected fun reportProgress(text: String, done: Int = 0, total: Int = 0, extra: Data = Data.EMPTY) {
        val data = Data.Builder()
            .putAll(extra)
            .putString(ImportWork.KEY_PROGRESS_TEXT, text)
            .putInt(ImportWork.KEY_PROGRESS_DONE, done)
            .putInt(ImportWork.KEY_PROGRESS_TOTAL, total)
            .build()
        setProgressAsync(data)

        val now = System.currentTimeMillis()
        if (isForeground && (now - lastNotificationUpdateMs >= NOTIFICATION_THROTTLE_MS || done == total)) {
            lastNotificationUpdateMs = now
            runCatching { setForegroundAsync(buildForegroundInfo(text, done, total)) }
        }
    }

    protected fun failure(message: String): Result =
        Result.failure(workDataOf(ImportWork.KEY_ERROR to message))

    protected suspend fun SettingsRepository.setActiveAlbumIfNone(albumId: Long) {
        setAlbumWhereMissing(albumId)
    }

    private fun buildForegroundInfo(text: String, done: Int, total: Int): ForegroundInfo {
        val context = applicationContext
        ensureChannel(context)
        val openPending = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_frameshift)
            .setContentTitle(context.getString(notificationTitleRes))
            .setContentText(text)
            .setProgress(total, done, total <= 0)
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            // Android otherwise waits 10 seconds before showing it.
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openPending)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_import_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.notif_import_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private companion object {
        const val CHANNEL_ID = "frameshift_imports"
        const val NOTIFICATION_THROTTLE_MS = 750L
    }
}
