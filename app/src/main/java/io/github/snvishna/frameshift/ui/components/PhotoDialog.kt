package io.github.snvishna.frameshift.ui.components

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.ImageSearch
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.photos.CaptureDates
import io.github.snvishna.frameshift.data.photos.imageModel
import io.github.snvishna.frameshift.data.preferences.Screen
import io.github.snvishna.frameshift.ui.screens.StarColor
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale

/**
 * One photo up close: put it on a screen, copy its file name or find that day's photos, star it,
 * move it ([onMove] is null for linked-folder photos) or remove it.
 */
@Composable
fun PhotoDialog(
    photo: PhotoEntity,
    onApply: (Set<Screen>) -> Unit,
    onToggleFavorite: () -> Unit,
    onMove: (() -> Unit)?,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    var choosingScreen by remember(photo.id) { mutableStateOf(false) }
    if (choosingScreen) {
        ApplyToDialog(onChoose = onApply, onDismiss = { choosingScreen = false })
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AsyncImage(
                    model = photo.imageModel(),
                    contentDescription = stringResource(R.string.cd_photo_thumbnail),
                    // The whole photo; the album grid and the wallpaper may crop it.
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .heightIn(max = 340.dp)
                        .clip(RoundedCornerShape(18.dp))
                )
                PhotoDetails(photo)
                Button(
                    onClick = { choosingScreen = true },
                    modifier = Modifier.fillMaxWidth().testTag("apply_single_photo_button")
                ) {
                    Icon(Icons.Filled.Wallpaper, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_apply_now), maxLines = 1)
                }
                Row(modifier = Modifier.fillMaxWidth()) {
                    LabelledAction(
                        icon = if (photo.isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        label = if (photo.isFavorite) R.string.photo_action_starred else R.string.photo_action_star,
                        onClick = onToggleFavorite,
                        tint = if (photo.isFavorite) StarColor else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).testTag("star_single_photo_button")
                    )
                    if (onMove != null) {
                        LabelledAction(
                            icon = Icons.AutoMirrored.Filled.DriveFileMove,
                            label = R.string.photo_action_move,
                            onClick = onMove,
                            modifier = Modifier.weight(1f).testTag("move_single_photo_button")
                        )
                    }
                    LabelledAction(
                        icon = Icons.Filled.DeleteOutline,
                        label = R.string.photo_action_remove,
                        onClick = onRemove,
                        modifier = Modifier.weight(1f).testTag("remove_single_photo_button")
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) }
        }
    )
}

/** The file name (tap to copy), when the photo was taken, and a way to find that day's photos. */
@Composable
private fun PhotoDetails(photo: PhotoEntity) {
    val context = LocalContext.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button) {
                    copyText(context, photo.fileName, R.string.toast_file_name_copied)
                }
                .heightIn(min = 48.dp)
                .padding(horizontal = 8.dp)
                .testTag("copy_file_name_button"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = photo.fileName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis
                )
                dateOf(photo.captureDate)?.let { date ->
                    Text(
                        text = stringResource(R.string.photo_taken_on, DateFormat.getDateInstance(DateFormat.LONG).format(date)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag("photo_taken_on")
                    )
                }
            }
            Icon(
                Icons.Filled.ContentCopy,
                contentDescription = stringResource(R.string.action_copy_file_name),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
        }
        dateOf(photo.captureDate)?.let { date ->
            TextButton(
                onClick = { openDayInGooglePhotos(context, date) },
                modifier = Modifier.testTag("find_same_day_button")
            ) {
                Icon(Icons.Filled.ImageSearch, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_find_same_day))
            }
        }
    }
}

/** Asks which screen gets the photo. */
@Composable
private fun ApplyToDialog(onChoose: (Set<Screen>) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.apply_to_title)) },
        text = {
            Column {
                ApplyToRow(Icons.Filled.Home, R.string.screen_home, "apply_to_home") { onChoose(setOf(Screen.HOME)) }
                ApplyToRow(Icons.Filled.Lock, R.string.screen_lock, "apply_to_lock") { onChoose(setOf(Screen.LOCK)) }
                ApplyToRow(Icons.Filled.PhoneAndroid, R.string.apply_to_both, "apply_to_both") {
                    onChoose(setOf(Screen.HOME, Screen.LOCK))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun ApplyToRow(icon: ImageVector, @StringRes label: Int, tag: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(horizontal = 8.dp)
            .testTag(tag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(label), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun LabelledAction(
    icon: ImageVector,
    @StringRes label: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Text(
            text = stringResource(label),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun dateOf(captureDate: Int?): Date? {
    if (captureDate == null || captureDate == CaptureDates.UNKNOWN) return null
    return GregorianCalendar(captureDate / 10000, captureDate / 100 % 100 - 1, captureDate % 100).time
}

internal fun copyText(context: Context, text: String, @StringRes confirmation: Int) {
    context.getSystemService(ClipboardManager::class.java)?.setPrimaryClip(ClipData.newPlainText(text, text))
    // Android 13+ shows what was copied by itself.
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
        Toast.makeText(context, confirmation, Toast.LENGTH_SHORT).show()
    }
}

/** The Google Photos search for everything taken on [date]. */
internal fun googlePhotosSearchUri(date: Date): Uri =
    Uri.parse("https://photos.google.com/search/").buildUpon().appendPath(searchDate(date)).build()

/** English month names are unambiguous, unlike 04/05, and Google Photos understands them everywhere. */
private fun searchDate(date: Date): String = SimpleDateFormat("MMMM d, yyyy", Locale.ENGLISH).format(date)

/**
 * Opens that day in Google Photos. The date is copied too: depending on its version, the app may
 * open without running the search.
 */
private fun openDayInGooglePhotos(context: Context, date: Date) {
    copyText(context, searchDate(date), R.string.toast_date_copied)
    try {
        context.startActivity(Intent(Intent.ACTION_VIEW, googlePhotosSearchUri(date)))
    } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, R.string.toast_no_app_for_link, Toast.LENGTH_SHORT).show()
    }
}
