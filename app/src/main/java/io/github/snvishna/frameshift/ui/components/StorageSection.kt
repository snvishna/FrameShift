package io.github.snvishna.frameshift.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.preferences.STORAGE_LIMIT_AUTO
import io.github.snvishna.frameshift.data.storage.BYTES_PER_MB
import io.github.snvishna.frameshift.ui.theme.TimerMonoFamily
import kotlinx.coroutines.launch
import java.text.NumberFormat
import kotlin.math.roundToInt

/** The limits the Custom slider steps through, in MB. */
val STORAGE_LIMIT_STEPS_MB = listOf(200, 300, 500, 750, 1000, 1500, 2000, 3000, 4000, 5000)

/** Size used to estimate how many photos fit before any photo has been stored. */
const val DEFAULT_PHOTO_BYTES = 1_200_000L

/** What the Storage section of Settings shows. */
data class StorageUiState(
    /** Bytes used by photos FrameShift keeps a copy of. */
    val ownedBytes: Long = 0L,
    val ownedCount: Int = 0,
    val favoriteCount: Int = 0,
    val favoriteBytes: Long = 0L,
    val limitMb: Int = STORAGE_LIMIT_AUTO,
    val keepOriginalPhotos: Boolean = false
) {
    val isAuto: Boolean get() = limitMb <= STORAGE_LIMIT_AUTO

    val averagePhotoBytes: Long
        get() = if (ownedCount > 0 && ownedBytes > 0L) ownedBytes / ownedCount else DEFAULT_PHOTO_BYTES

    /** Starred photos alone use more than the custom limit, so it cannot be met. */
    val overLimitByFavorites: Boolean get() = !isAuto && favoriteBytes > limitMb * BYTES_PER_MB

    /** About how many photos fit in [limitMb]. */
    fun estimatedPhotos(limitMb: Int): Int = (limitMb * BYTES_PER_MB / averagePhotoBytes).toInt()

    /** The limit Custom starts at: the smallest step that holds everything stored now. */
    val suggestedCustomMb: Int
        get() = STORAGE_LIMIT_STEPS_MB.firstOrNull { it * BYTES_PER_MB >= ownedBytes } ?: STORAGE_LIMIT_STEPS_MB.last()
}

/** The slider position closest to [limitMb]. */
internal fun storageStepIndex(limitMb: Int): Int =
    STORAGE_LIMIT_STEPS_MB.indices.minBy { kotlin.math.abs(STORAGE_LIMIT_STEPS_MB[it] - limitMb) }

/**
 * Settings → Storage: how much space photos use, the limit (Auto or a custom size) and whether to
 * keep originals. A new limit that would remove photos is confirmed first.
 *
 * @param onPreviewLimit how many photos a limit would remove right now.
 * @param onSetLimit applies a limit (MB, or [STORAGE_LIMIT_AUTO]).
 */
@Composable
fun StorageSection(
    state: StorageUiState,
    onPreviewLimit: suspend (Int) -> Int,
    onSetLimit: (Int) -> Unit,
    onToggleKeepOriginals: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var pending by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var sliderIndex by remember(state.limitMb) {
        mutableFloatStateOf(storageStepIndex(if (state.isAuto) state.suggestedCustomMb else state.limitMb).toFloat())
    }

    fun request(limitMb: Int) {
        if (limitMb == state.limitMb) return
        scope.launch {
            val removes = if (limitMb == STORAGE_LIMIT_AUTO) 0 else onPreviewLimit(limitMb)
            if (removes > 0) pending = limitMb to removes else onSetLimit(limitMb)
        }
    }

    SettingsSection(title = stringResource(R.string.section_storage), modifier = modifier.testTag("storage_section")) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            val used = formatBytes(state.ownedBytes)
            Text(
                text = if (state.isAuto) {
                    stringResource(R.string.storage_usage_used, used)
                } else {
                    stringResource(R.string.storage_usage_of, used, formatMb(state.limitMb))
                },
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.testTag("storage_usage")
            )
            if (!state.isAuto) {
                LinearProgressIndicator(
                    progress = { (state.ownedBytes.toFloat() / (state.limitMb * BYTES_PER_MB)).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                text = stringResource(
                    R.string.storage_counts,
                    pluralStringResource(R.plurals.storage_photos, state.ownedCount, state.ownedCount),
                    pluralStringResource(R.plurals.storage_starred, state.favoriteCount, state.favoriteCount)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("storage_counts")
            )
            if (state.overLimitByFavorites) {
                Text(
                    text = stringResource(R.string.storage_over_limit_favorites),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("storage_over_limit_warning")
                )
            }
        }

        Text(
            text = stringResource(R.string.storage_space_for_photos),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
        )
        ChoiceRow(
            title = stringResource(R.string.storage_auto),
            subtitle = stringResource(R.string.storage_auto_desc),
            selected = state.isAuto,
            onClick = { request(STORAGE_LIMIT_AUTO) },
            modifier = Modifier.testTag("storage_auto")
        )
        ChoiceRow(
            title = stringResource(R.string.storage_custom),
            subtitle = stringResource(R.string.storage_custom_desc),
            selected = !state.isAuto,
            onClick = { if (state.isAuto) request(state.suggestedCustomMb) },
            modifier = Modifier.testTag("storage_custom")
        )
        if (!state.isAuto) {
            val shownMb = STORAGE_LIMIT_STEPS_MB[sliderIndex.roundToInt().coerceIn(STORAGE_LIMIT_STEPS_MB.indices)]
            Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = pluralStringResource(
                            R.plurals.storage_estimate,
                            state.estimatedPhotos(shownMb),
                            state.estimatedPhotos(shownMb)
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f).testTag("storage_estimate")
                    )
                    Text(
                        text = formatMb(shownMb),
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = TimerMonoFamily),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.testTag("storage_limit_value")
                    )
                }
                Slider(
                    value = sliderIndex,
                    onValueChange = { sliderIndex = it },
                    onValueChangeFinished = {
                        request(STORAGE_LIMIT_STEPS_MB[sliderIndex.roundToInt().coerceIn(STORAGE_LIMIT_STEPS_MB.indices)])
                    },
                    valueRange = 0f..STORAGE_LIMIT_STEPS_MB.lastIndex.toFloat(),
                    steps = STORAGE_LIMIT_STEPS_MB.size - 2,
                    modifier = Modifier.fillMaxWidth().testTag("storage_limit_slider")
                )
            }
        }
        SettingsToggleRow(
            icon = Icons.Filled.HighQuality,
            title = stringResource(R.string.storage_keep_originals),
            subtitle = stringResource(R.string.storage_keep_originals_desc),
            checked = state.keepOriginalPhotos,
            onCheckedChange = onToggleKeepOriginals,
            testTag = "toggle_keep_originals"
        )
    }

    pending?.let { (limitMb, removes) ->
        val cancel = {
            pending = null
            sliderIndex = storageStepIndex(if (state.isAuto) state.suggestedCustomMb else state.limitMb).toFloat()
        }
        AlertDialog(
            onDismissRequest = cancel,
            title = { Text(stringResource(R.string.dialog_storage_limit_title, formatMb(limitMb))) },
            text = { Text(pluralStringResource(R.plurals.dialog_storage_limit_body, removes, removes)) },
            confirmButton = {
                Button(
                    onClick = {
                        pending = null
                        onSetLimit(limitMb)
                    },
                    modifier = Modifier.testTag("confirm_storage_limit_button")
                ) { Text(stringResource(R.string.action_remove_photos)) }
            },
            dismissButton = {
                TextButton(onClick = cancel, modifier = Modifier.testTag("cancel_storage_limit_button")) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

/** "500 MB", "1 GB", "1.5 GB". */
@Composable
fun formatMb(mb: Int): String = if (mb < 1000) {
    stringResource(R.string.storage_size_mb, NumberFormat.getIntegerInstance().format(mb))
} else {
    stringResource(R.string.storage_size_gb, oneDecimal(mb / 1000.0))
}

/** "412 MB", "1.2 GB" (SI units, as Android shows storage). */
@Composable
fun formatBytes(bytes: Long): String {
    val mb = bytes.toDouble() / BYTES_PER_MB
    return if (mb < 1000) {
        stringResource(R.string.storage_size_mb, NumberFormat.getIntegerInstance().format(mb.roundToInt()))
    } else {
        stringResource(R.string.storage_size_gb, oneDecimal(mb / 1000.0))
    }
}

private fun oneDecimal(value: Double): String =
    NumberFormat.getNumberInstance().apply {
        maximumFractionDigits = 1
        minimumFractionDigits = 0
    }.format(value)
