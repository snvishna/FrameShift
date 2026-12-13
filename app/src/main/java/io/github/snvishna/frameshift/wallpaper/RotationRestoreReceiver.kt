package io.github.snvishna.frameshift.wallpaper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.snvishna.frameshift.FrameShiftApplication
import kotlinx.coroutines.launch

/**
 * Restores an active rotation after the device reboots or the app is updated.
 *
 * WorkManager re-arms its own periodic jobs, but the foreground timer service used for intervals
 * under 15 minutes is killed on reboot/update and would otherwise stay stopped until the user
 * reopened the app. Both broadcasts are exempt from background foreground-service start limits.
 */
class RotationRestoreReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED &&
            intent.action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            return
        }
        val container = (context.applicationContext as? FrameShiftApplication)?.container ?: return
        val pendingResult = goAsync()
        container.applicationScope.launch {
            try {
                container.rotationScheduler.rescheduleIfActive()
            } finally {
                pendingResult.finish()
            }
        }
    }
}
