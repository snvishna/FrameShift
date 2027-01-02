package io.github.snvishna.frameshift.ui

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import java.util.concurrent.TimeUnit

private const val PLAY_STORE_PACKAGE = "com.android.vending"
private val ASK_AFTER_MS = TimeUnit.DAYS.toMillis(7)
private const val ASK_AFTER_CHANGES = 20

/**
 * Home asks for a Google Play review once, after a week of real use. Either button ends it for good.
 * Google's rules: no rewards, no pressure, and nobody is asked for a particular rating.
 */
internal fun shouldAskForReview(
    settings: RotationSettings,
    installedFromPlay: Boolean,
    installedAtMillis: Long,
    nowMillis: Long
): Boolean =
    installedFromPlay &&
        !settings.reviewAsked &&
        settings.isRotationEnabled &&
        settings.totalSwitchesCount >= ASK_AFTER_CHANGES &&
        nowMillis - installedAtMillis >= ASK_AFTER_MS

/** Only people who installed from Google Play can review there. */
internal fun isInstalledFromPlay(context: Context): Boolean = runCatching {
    val installer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.getInstallerPackageName(context.packageName)
    }
    installer == PLAY_STORE_PACKAGE
}.getOrDefault(false)

internal fun installedAtMillis(context: Context): Long = runCatching {
    context.packageManager.getPackageInfo(context.packageName, 0).firstInstallTime
}.getOrDefault(Long.MAX_VALUE)

/** Opens FrameShift's page in the Play Store app, or in a browser without it. */
internal fun openPlayListing(context: Context) {
    val page = Intent(
        Intent.ACTION_VIEW,
        "https://play.google.com/store/apps/details?id=${context.packageName}".toUri()
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(Intent(page).setPackage(PLAY_STORE_PACKAGE)) }
        .recoverCatching { context.startActivity(page) }
}

@Composable
fun ReviewCard(onReview: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(R.string.review_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(R.string.review_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.align(Alignment.End),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onDismiss, modifier = Modifier.testTag("review_dismiss")) {
                    Text(stringResource(R.string.review_dismiss))
                }
                FilledTonalButton(onClick = onReview, modifier = Modifier.testTag("review_open")) {
                    Text(stringResource(R.string.review_open))
                }
            }
        }
    }
}
