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
import io.github.snvishna.frameshift.data.preferences.Screen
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
    private val folderSyncJobs = mutableMapOf<Long, Job>()
    private data class FolderKey(val albumId: Long, val treeUri: String)

    /** Each linked folder of a scheduled album to the URI being watched and its observer. */
    private val folderObservers = mutableMapOf<FolderKey, Pair<Uri, ContentObserver>>()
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
                            // Screens that came due while the display was off change now.
                            restartRotationLoop(applyImmediately = false)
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

            ACTION_KEEP_CURRENT -> {
                // Stars the photo on the home screen (or the lock screen when the home screen is
                // not changed) so it is never removed to make room. The timer keeps running.
                container.applicationScope.launch {
                    val settings = container.settingsRepository.getCurrentSettings()
                    val photoId = settings.currentHomePhotoId ?: settings.currentLockPhotoId
                    if (photoId != null) container.albumRepository.setFavorite(photoId, true)
                }
                if (timerJob?.isActive != true) {
                    ensureNotificationChannel()
                    startForegroundSafe(buildNotification(getString(R.string.notif_status_active)))
                    restartRotationLoop(applyImmediately = false)
                }
                return START_STICKY
            }

            ACTION_ENSURE_RUNNING -> {
                ensureNotificationChannel()
                startForegroundSafe(buildNotification(getString(R.string.notif_status_active)))
                if (timerJob?.isActive != true) {
                    restartRotationLoop(applyImmediately = false)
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
                if (!settings.isRotationEnabled || !settings.hasSomethingToRotate || !settings.usesForegroundTimer) {
                    stopSelf()
                    break
                }

                // Keep ContentObservers attached to the scheduled local phone folders for instant auto-sync
                val albumIds = settings.scheduledScreens.flatMap { settings.screen(it).albumIds }.toSet()
                ensureLocalFolderObservers(albumIds, settings.autoSyncLocalFolders)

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

                val lead = settings.screen(settings.scheduledScreens.first())
                val leadNames = lead.albumIds.mapNotNull { container.albumRepository.getAlbumById(it)?.name }
                val albumName = when {
                    leadNames.isEmpty() -> getString(R.string.notif_active_album_fallback)
                    leadNames.size == 1 -> leadNames.first()
                    else -> resources.getQuantityString(R.plurals.album_names_more, leadNames.size - 1, leadNames.first(), leadNames.size - 1)
                }
                updateNotification(
                    getString(
                        R.string.notif_status_shuffling_album,
                        albumName,
                        intervalText(lead.intervalValue, lead.intervalUnit).asString(resources)
                    )
                )

                val now = System.currentTimeMillis()
                if (shouldApplyNow) {
                    container.wallpaperRotator.rotateOnce(scheduleNext = true)
                    shouldApplyNow = false
                } else {
                    // Each screen keeps its own countdown: change the ones that are due, and give a
                    // countdown to any screen that has none yet.
                    val due = mutableSetOf<Screen>()
                    for (screen in settings.scheduledScreens) {
                        val config = settings.screen(screen)
                        when {
                            config.nextRotationAtMillis <= 0L ||
                                config.nextRotationAtMillis > now + config.intervalMillis ->
                                container.settingsRepository.updateNextRotationTimestamp(screen, now + config.intervalMillis)
                            config.nextRotationAtMillis <= now -> due += screen
                        }
                    }
                    if (due.isNotEmpty()) {
                        // Move the countdown first, so a failed change waits a full interval
                        // instead of retrying every few seconds.
                        for (screen in due) {
                            container.settingsRepository.updateNextRotationTimestamp(
                                screen,
                                now + settings.screen(screen).intervalMillis
                            )
                        }
                        container.wallpaperRotator.rotateOnce(scheduleNext = true, screens = due)
                    }
                }

                val latest = container.settingsRepository.getCurrentSettings()
                if (!latest.isRotationEnabled || !latest.usesForegroundTimer) {
                    stopSelf()
                    break
                }

                val nextAt = latest.nextChangeAtMillis
                val waitMs = if (nextAt > 0L) nextAt - System.currentTimeMillis() else latest.intervalMillis
                delay(waitMs.coerceAtLeast(MIN_WAIT_MS))
            }
        }
    }

    private suspend fun ensureLocalFolderObservers(albumIds: Set<Long>, autoSyncEnabled: Boolean) {
        // One observer per (album, folder): an album can gather several folders.
        val wanted = mutableMapOf<FolderKey, Uri>()
        if (autoSyncEnabled) {
            for (albumId in albumIds) {
                for (folder in appContainer().albumRepository.getFolders(albumId)) {
                    val childrenUri = runCatching {
                        val treeUri = Uri.parse(folder.treeUri)
                        val docId = DocumentsContract.getTreeDocumentId(treeUri)
                        DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                    }.getOrNull() ?: continue
                    wanted[FolderKey(albumId, folder.treeUri)] = childrenUri
                }
            }
        }

        // Drop observers for folders that are no longer scheduled or have moved.
        folderObservers.keys.filter { wanted[it] != folderObservers[it]?.first }.forEach { key ->
            folderObservers.remove(key)?.let { (_, obs) ->
                runCatching { contentResolver.unregisterContentObserver(obs) }
            }
        }

        for ((key, childrenUri) in wanted) {
            if (key in folderObservers) continue
            val albumId = key.albumId
            val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    super.onChange(selfChange)
                    // Debounce bursts when multiple photos are copied into the folder
                    folderSyncJobs[albumId]?.cancel()
                    folderSyncJobs[albumId] = serviceScope.launch {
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
                folderObservers[key] = childrenUri to observer
            }
        }
    }

    private fun unregisterLocalFolderObservers() {
        folderObservers.values.forEach { (_, obs) ->
            runCatching { contentResolver.unregisterContentObserver(obs) }
        }
        folderObservers.clear()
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

        val keepIntent = Intent(this, WallpaperRotationService::class.java).apply {
            action = ACTION_KEEP_CURRENT
        }
        val keepPending = PendingIntent.getService(
            this,
            3,
            keepIntent,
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
            .addAction(0, getString(R.string.notif_action_keep), keepPending)
            .addAction(0, getString(R.string.notif_action_stop), stopPending)
            .build()
    }

    override fun onDestroy() {
        if (isReceiverRegistered) {
            runCatching { unregisterReceiver(screenAndPowerReceiver) }
            isReceiverRegistered = false
        }
        unregisterLocalFolderObservers()
        timerJob?.cancel()
        folderSyncJobs.values.forEach { it.cancel() }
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
        const val ACTION_KEEP_CURRENT = "io.github.snvishna.frameshift.action.KEEP_CURRENT"
        const val EXTRA_APPLY_IMMEDIATELY = "extra_apply_immediately"
        private const val MIN_WAIT_MS = 5_000L
    }
}
