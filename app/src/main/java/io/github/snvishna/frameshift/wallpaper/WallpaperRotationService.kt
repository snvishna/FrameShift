package io.github.snvishna.frameshift.wallpaper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import io.github.snvishna.frameshift.FrameShiftApplication
import io.github.snvishna.frameshift.MainActivity
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.intervalText
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class WallpaperRotationService : Service() {

    private val serviceScope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, error ->
            Log.e(TAG, "Rotation service task failed", error)
        }
    )
    private var timerJob: Job? = null
    private var folderSyncJob: Job? = null
    private var folderObserver: ContentObserver? = null
    private var observedFolderUri: Uri? = null
    private var isReceiverRegistered = false

    private val screenAndPowerReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    serviceScope.launch {
                        val settings = appContainer().settingsRepository.getCurrentSettings()
                        if (settings.pauseWhenScreenOff) {
                            // Suspend timer loop completely while screen is asleep — zero wakeups!
                            timerJob?.cancel()
                            updateNotification(getString(R.string.notif_status_paused_screen_off))
                        }
                    }
                }
                Intent.ACTION_SCREEN_ON, Intent.ACTION_USER_PRESENT -> {
                    serviceScope.launch {
                        val settings = appContainer().settingsRepository.getCurrentSettings()
                        if (settings.isRotationEnabled && settings.usesForegroundTimer) {
                            val elapsed = System.currentTimeMillis() - settings.lastRotatedAtMillis
                            val dueNow = elapsed >= settings.intervalMillis
                            restartRotationLoop(applyImmediately = dueNow)
                        }
                    }
                }
                PowerManager.ACTION_POWER_SAVE_MODE_CHANGED -> {
                    serviceScope.launch {
                        val settings = appContainer().settingsRepository.getCurrentSettings()
                        if (settings.isRotationEnabled && settings.usesForegroundTimer) {
                            restartRotationLoop(applyImmediately = false)
                        }
                    }
                }
            }
        }
    }

    private fun appContainer() = (application as FrameShiftApplication).container

    override fun onCreate() {
        super.onCreate()
        registerScreenAndPowerReceiver()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = appContainer()

        when (intent?.action) {
            ACTION_STOP_ROTATION -> {
                timerJob?.cancel()
                // Persist on the application scope: serviceScope is cancelled in onDestroy(), which
                // can run before the write completes and would silently drop the user's "Pause".
                container.applicationScope.launch {
                    container.settingsRepository.setRotationEnabled(false, 0L)
                }
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_ENSURE_RUNNING -> {
                ensureNotificationChannel()
                startForegroundSafe(buildNotification(getString(R.string.notif_status_active)))
                if (timerJob?.isActive != true) {
                    serviceScope.launch {
                        val settings = container.settingsRepository.getCurrentSettings()
                        val dueNow = System.currentTimeMillis() - settings.lastRotatedAtMillis >= settings.intervalMillis
                        restartRotationLoop(applyImmediately = dueNow)
                    }
                }
                return START_STICKY
            }

            ACTION_SHUFFLE_NOW -> {
                ensureNotificationChannel()
                startForegroundSafe(buildNotification(getString(R.string.notif_status_shuffling_next)))
                restartRotationLoop(applyImmediately = true)
                return START_STICKY
            }

            else -> {
                ensureNotificationChannel()
                val applyNow = intent?.getBooleanExtra(EXTRA_APPLY_IMMEDIATELY, true) ?: true
                startForegroundSafe(buildNotification(getString(R.string.notif_status_active)))
                restartRotationLoop(applyImmediately = applyNow)
                return START_STICKY
            }
        }
    }

    private fun restartRotationLoop(applyImmediately: Boolean) {
        timerJob?.cancel()
        val container = appContainer()

        timerJob = serviceScope.launch {
            var shouldApplyNow = applyImmediately
            while (isActive) {
                val settings = container.settingsRepository.getCurrentSettings()
                if (!settings.isRotationEnabled || settings.activeAlbumId == null || !settings.usesForegroundTimer) {
                    stopSelf()
                    break
                }

                // Keep ContentObserver attached to active local phone folder for instant auto-sync
                ensureLocalFolderObserver(settings.activeAlbumId, settings.autoSyncLocalFolders)

                // Battery protection #1: Do not decode/apply while screen is off
                if (settings.pauseWhenScreenOff && !isScreenInteractive()) {
                    updateNotification(getString(R.string.notif_status_paused_screen_off))
                    break // BroadcastReceiver wakes loop cleanly on ACTION_SCREEN_ON
                }

                // Battery protection #2: Pause while Android Battery Saver or low battery (<= 15%) is active
                if (settings.respectBatterySaver && isPowerConstrained()) {
                    updateNotification(getString(R.string.notif_status_paused_battery_saver))
                    delay(60_000L)
                    continue
                }

                val albumName = container.albumRepository.getAlbumById(settings.activeAlbumId)?.name
                    ?: getString(R.string.notif_active_album_fallback)
                updateNotification(
                    getString(
                        R.string.notif_status_shuffling_album,
                        albumName,
                        intervalText(settings.intervalValue, settings.intervalUnit).asString(resources)
                    )
                )

                if (shouldApplyNow) {
                    container.wallpaperRotator.rotateOnce(scheduleNext = true)
                    shouldApplyNow = false
                } else {
                    val nextAt = System.currentTimeMillis() + settings.intervalMillis
                    container.settingsRepository.updateNextRotationTimestamp(nextAt)
                }

                val latest = container.settingsRepository.getCurrentSettings()
                if (!latest.isRotationEnabled || !latest.usesForegroundTimer) {
                    stopSelf()
                    break
                }

                val waitMs = latest.intervalMillis.coerceAtLeast(5_000L)
                delay(waitMs)
                shouldApplyNow = true
            }
        }
    }

    private suspend fun ensureLocalFolderObserver(albumId: Long, autoSyncEnabled: Boolean) {
        if (!autoSyncEnabled) {
            unregisterLocalFolderObserver()
            return
        }
        val album = appContainer().albumRepository.getAlbumById(albumId)
        val treeUriString = album?.localTreeUri
        if (album?.sourceType != AlbumSourceType.LOCAL_FOLDER_SYNC.name || treeUriString.isNullOrBlank()) {
            unregisterLocalFolderObserver()
            return
        }
        val treeUri = runCatching { Uri.parse(treeUriString) }.getOrNull() ?: return
        val childrenUri = runCatching {
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
        }.getOrNull() ?: return

        if (observedFolderUri == childrenUri && folderObserver != null) return

        unregisterLocalFolderObserver()
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                super.onChange(selfChange)
                // Debounce bursts when multiple photos are copied into the folder
                folderSyncJob?.cancel()
                folderSyncJob = serviceScope.launch {
                    delay(2_500L)
                    runCatching {
                        appContainer().albumRepository.syncLocalFolderAlbum(albumId)
                        appContainer().settingsRepository.recordFolderSyncTimestamp(System.currentTimeMillis())
                    }
                }
            }
        }
        runCatching {
            contentResolver.registerContentObserver(childrenUri, true, observer)
            folderObserver = observer
            observedFolderUri = childrenUri
        }
    }

    private fun unregisterLocalFolderObserver() {
        folderObserver?.let { obs ->
            runCatching { contentResolver.unregisterContentObserver(obs) }
        }
        folderObserver = null
        observedFolderUri = null
    }

    private fun isScreenInteractive(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        return pm.isInteractive
    }

    private fun isPowerConstrained(): Boolean {
        val pm = getSystemService(Context.POWER_SERVICE) as PowerManager
        if (pm.isPowerSaveMode) return true

        val bm = getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: 100
        val charging = bm?.isCharging == true
        return !charging && pct in 1..15
    }

    private fun registerScreenAndPowerReceiver() {
        if (isReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
            addAction(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenAndPowerReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenAndPowerReceiver, filter)
        }
        isReceiverRegistered = true
    }

    private fun startForegroundSafe(notification: Notification) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.notif_channel_desc)
                setShowBadge(false)
            }
            nm.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(contentText: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(contentText))
    }

    private fun buildNotification(contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val nextIntent = Intent(this, WallpaperRotationService::class.java).apply {
            action = ACTION_SHUFFLE_NOW
        }
        val nextPending = PendingIntent.getService(
            this,
            1,
            nextIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, WallpaperRotationService::class.java).apply {
            action = ACTION_STOP_ROTATION
        }
        val stopPending = PendingIntent.getService(
            this,
            2,
            stopIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_frameshift)
            .setContentTitle(getString(R.string.notif_title))
            .setContentText(contentText)
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openPending)
            .addAction(0, getString(R.string.notif_action_next), nextPending)
            .addAction(0, getString(R.string.notif_action_stop), stopPending)
            .build()
    }

    override fun onDestroy() {
        if (isReceiverRegistered) {
            runCatching { unregisterReceiver(screenAndPowerReceiver) }
            isReceiverRegistered = false
        }
        unregisterLocalFolderObserver()
        timerJob?.cancel()
        folderSyncJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "WallpaperRotationSvc"
        const val CHANNEL_ID = "frameshift_rotation_timer"
        const val NOTIFICATION_ID = 4102
        const val ACTION_START_ROTATION = "io.github.snvishna.frameshift.action.START_ROTATION"
        const val ACTION_ENSURE_RUNNING = "io.github.snvishna.frameshift.action.ENSURE_RUNNING"
        const val ACTION_SHUFFLE_NOW = "io.github.snvishna.frameshift.action.SHUFFLE_NOW"
        const val ACTION_STOP_ROTATION = "io.github.snvishna.frameshift.action.STOP_ROTATION"
        const val EXTRA_APPLY_IMMEDIATELY = "extra_apply_immediately"
    }
}
