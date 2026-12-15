package io.github.snvishna.frameshift.ui

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.HourglassDisabled
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.IntentCompat
import androidx.core.content.PackageManagerCompat
import androidx.core.content.UnusedAppRestrictionsConstants
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * The two Android settings that decide whether FrameShift keeps changing the wallpaper when it is
 * rarely opened: battery optimization (Doze and App Standby defer or ration background work) and
 * "Pause app activity if unused" (app hibernation cancels all background work after a few months
 * without the app being opened, which is normal for a set-and-forget wallpaper app).
 */
data class KeepRunningStatus(
    val batteryUnrestricted: Boolean,
    val pauseIfUnusedOff: Boolean
) {
    val allSet: Boolean get() = batteryUnrestricted && pauseIfUnusedOff
}

/** True when Android may hibernate the app (the "Pause app activity if unused" switch is on). */
internal fun unusedAppRestrictionsActive(status: Int): Boolean = when (status) {
    UnusedAppRestrictionsConstants.API_30_BACKPORT,
    UnusedAppRestrictionsConstants.API_30,
    UnusedAppRestrictionsConstants.API_31 -> true
    // DISABLED: the user turned it off. FEATURE_NOT_AVAILABLE / ERROR: nothing to ask for.
    else -> false
}

suspend fun readKeepRunningStatus(context: Context): KeepRunningStatus {
    val battery = context.getSystemService(PowerManager::class.java)
        ?.isIgnoringBatteryOptimizations(context.packageName) ?: true
    val unusedStatus = runCatching {
        val future = PackageManagerCompat.getUnusedAppRestrictionsStatus(context)
        suspendCancellableCoroutine { cont ->
            future.addListener(
                { cont.resume(runCatching { future.get() }.getOrDefault(UnusedAppRestrictionsConstants.ERROR)) },
                Runnable::run
            )
        }
    }.getOrDefault(UnusedAppRestrictionsConstants.ERROR)
    return KeepRunningStatus(batteryUnrestricted = battery, pauseIfUnusedOff = !unusedAppRestrictionsActive(unusedStatus))
}

/** Home shows the card after the first wallpaper change, until both are done or it is closed. */
internal fun shouldShowKeepRunningCard(settings: RotationSettings, status: KeepRunningStatus): Boolean =
    !status.allSet &&
        !settings.keepRunningTipDismissed &&
        (settings.isRotationEnabled || settings.totalSwitchesCount > 0)

/** Live status plus the actions that open the matching Android settings screens. */
class KeepRunningState(
    val status: KeepRunningStatus,
    val openBatterySettings: () -> Unit,
    val openPauseIfUnusedSettings: () -> Unit
)

/**
 * Reads the status on every resume, so returning from Android settings updates the checkmarks.
 * Until the first read finishes the status reads as all set, so nothing flashes on screen.
 */
@SuppressLint("BatteryLife") // Sideloaded app; see openBatterySettings.
@Composable
fun rememberKeepRunningState(): KeepRunningState {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf(KeepRunningStatus(batteryUnrestricted = true, pauseIfUnusedOff = true)) }
    val refresh: () -> Unit = { scope.launch { status = readKeepRunningStatus(context) } }

    LifecycleResumeEffect(Unit) {
        refresh()
        onPauseOrDispose { }
    }
    // The unused-app-restrictions screen must be started for a result.
    val unusedLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh() }

    return KeepRunningState(
        status = status,
        openBatterySettings = {
            // Android's own "Let app always run in background?" dialog: one tap on Allow. This
            // app is sideloaded, not on Google Play, whose policy limits this request. Falls back
            // to App info (Battery -> Unrestricted) on phones that do not offer the dialog.
            val request = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", context.packageName, null))
            val appInfo = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            val opened = listOf(request, appInfo, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)).any { intent ->
                try {
                    context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    true
                } catch (_: ActivityNotFoundException) {
                    false
                } catch (_: SecurityException) {
                    false
                }
            }
            if (!opened) refresh()
        },
        openPauseIfUnusedSettings = {
            runCatching {
                unusedLauncher.launch(IntentCompat.createManageUnusedAppRestrictionsIntent(context, context.packageName))
            }
        }
    )
}

/**
 * Card listing both settings with a checkmark for each one already done. [onDismiss] adds a
 * "Not now" button (Home); without it the card is a plain settings section (Settings tab).
 */
@Composable
fun KeepRunningCard(
    status: KeepRunningStatus,
    onOpenBatterySettings: () -> Unit,
    onOpenPauseIfUnusedSettings: () -> Unit,
    modifier: Modifier = Modifier,
    title: String = stringResource(R.string.keep_running_title),
    onDismiss: (() -> Unit)? = null
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                text = stringResource(if (status.allSet) R.string.keep_running_all_set else R.string.keep_running_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            KeepRunningRow(
                icon = Icons.Filled.BatteryChargingFull,
                title = stringResource(R.string.keep_running_battery_title),
                description = stringResource(R.string.keep_running_battery_desc),
                done = status.batteryUnrestricted,
                onOpen = onOpenBatterySettings,
                testTag = "keep_running_battery",
                actionLabel = stringResource(R.string.onboarding_allow)
            )
            KeepRunningRow(
                icon = Icons.Filled.HourglassDisabled,
                title = stringResource(R.string.keep_running_unused_title),
                description = stringResource(R.string.keep_running_unused_desc),
                done = status.pauseIfUnusedOff,
                onOpen = onOpenPauseIfUnusedSettings,
                testTag = "keep_running_unused"
            )
            Text(
                text = stringResource(R.string.keep_running_brand_tip),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (onDismiss != null) {
                TextButton(onClick = onDismiss, modifier = Modifier.align(Alignment.End).testTag("keep_running_dismiss")) {
                    Text(stringResource(R.string.keep_running_dismiss))
                }
            }
        }
    }
}

@Composable
internal fun KeepRunningRow(
    icon: ImageVector,
    title: String,
    description: String,
    done: Boolean,
    onOpen: () -> Unit,
    testTag: String,
    actionLabel: String = stringResource(R.string.keep_running_open)
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(text = description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (done) {
            Icon(
                imageVector = Icons.Filled.CheckCircle,
                contentDescription = stringResource(R.string.keep_running_done),
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp).testTag("${testTag}_done")
            )
        } else {
            FilledTonalButton(onClick = onOpen, modifier = Modifier.testTag("${testTag}_open")) {
                Text(actionLabel)
            }
        }
    }
}
