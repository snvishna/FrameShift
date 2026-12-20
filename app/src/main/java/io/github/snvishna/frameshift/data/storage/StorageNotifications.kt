package io.github.snvishna.frameshift.data.storage

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.snvishna.frameshift.MainActivity
import io.github.snvishna.frameshift.R

/**
 * Tells the user when FrameShift removed old photos to stay under the storage limit: one silent,
 * low-importance notification on the Photo Imports channel. Posted only when notifications are allowed.
 */
class StorageNotifications(private val context: Context) {

    fun showMadeRoom(report: EvictionReport) {
        if (report.removedCount <= 0 || !canPost()) return
        ensureChannel()
        val openPending = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = context.resources.getQuantityString(
            R.plurals.storage_made_room,
            report.removedCount,
            report.removedCount
        )
        val notification = NotificationCompat.Builder(context, IMPORTS_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_frameshift)
            .setContentTitle(context.getString(R.string.storage_made_room_title))
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .build()
        runCatching {
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIFICATION_ID, notification)
        }
    }

    private fun canPost(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return false
        }
        return NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(IMPORTS_CHANNEL_ID) != null) return
        // Same channel as the import workers (ImportWorker), created here if no import has run yet.
        val channel = NotificationChannel(
            IMPORTS_CHANNEL_ID,
            context.getString(R.string.notif_import_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notif_import_channel_desc)
            setShowBadge(false)
        }
        nm.createNotificationChannel(channel)
    }

    companion object {
        /** The Photo Imports channel; matches ImportWorker's channel id. */
        const val IMPORTS_CHANNEL_ID = "frameshift_imports"
        const val NOTIFICATION_ID = 4210
    }
}
