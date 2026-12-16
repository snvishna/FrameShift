package io.github.snvishna.frameshift.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Checkbox
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.preferences.IntervalUnit
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.intervalText
import io.github.snvishna.frameshift.ui.theme.TimerMonoFamily
import kotlin.math.roundToInt

/** A titled group of settings on a tinted surface. */
@Composable
fun SettingsSection(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(start = 4.dp)
        )
        Surface(
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(vertical = 8.dp),
                content = content
            )
        }
    }
}

@Composable
fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectable(selected = checked, onClick = { onCheckedChange(!checked) }, role = Role.Switch)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) {
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Switch(checked = checked, onCheckedChange = null, modifier = Modifier.testTag(testTag))
    }
}

/** One option of a single choice, shown as a radio row. */
@Composable
fun ChoiceRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .selectable(selected = selected, onClick = onClick, role = Role.RadioButton)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (leading != null) leading()
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) {
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        RadioButton(selected = selected, onClick = null)
    }
}

/** A row with a checkbox, for choosing several items from a list. */
@Composable
fun CheckRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .toggleable(value = checked, onValueChange = { onClick() }, role = Role.Checkbox)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (leading != null) leading()
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            if (subtitle != null) {
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Checkbox(checked = checked, onCheckedChange = null)
    }
}

internal data class IntervalPick(val value: Int, val unit: IntervalUnit, val tag: String) {
    val millis: Long get() = value * unit.secondsMultiplier * 1000L
}

internal val INTERVAL_QUICK_PICKS = listOf(
    IntervalPick(30, IntervalUnit.SECONDS, "30s"),
    IntervalPick(5, IntervalUnit.MINUTES, "5m"),
    IntervalPick(15, IntervalUnit.MINUTES, "15m"),
    IntervalPick(1, IntervalUnit.HOURS, "1h"),
    IntervalPick(4, IntervalUnit.HOURS, "4h"),
    IntervalPick(12, IntervalUnit.HOURS, "12h"),
    IntervalPick(1, IntervalUnit.DAYS, "1d"),
    IntervalPick(7, IntervalUnit.DAYS, "1w")
)

@Composable
private fun intervalPickLabel(pick: IntervalPick): String = when {
    pick.unit == IntervalUnit.DAYS && pick.value == 7 -> stringResource(R.string.interval_preset_week)
    else -> stringResource(
        when (pick.unit) {
            IntervalUnit.SECONDS -> R.string.interval_preset_seconds
            IntervalUnit.MINUTES -> R.string.interval_preset_minutes
            IntervalUnit.HOURS -> R.string.interval_preset_hours
            IntervalUnit.DAYS -> R.string.interval_preset_days
        },
        pick.value
    )
}

/**
 * How often a screen changes: one-tap picks from 30 seconds to a week, and a custom value behind
 * *Custom*. A pick is highlighted when it equals the current interval (60 min counts as 1 h).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun IntervalPicker(
    value: Int,
    unit: IntervalUnit,
    onChange: (Int, IntervalUnit) -> Unit,
    modifier: Modifier = Modifier
) {
    val millis = value.toLong() * unit.secondsMultiplier * 1000L
    val isQuickPick = INTERVAL_QUICK_PICKS.any { it.millis == millis }
    var showCustom by rememberSaveable { mutableStateOf(!isQuickPick) }

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            INTERVAL_QUICK_PICKS.forEach { pick ->
                val description = stringResource(R.string.cd_interval_preset, intervalText(pick.value, pick.unit).asString())
                FilterChip(
                    selected = millis == pick.millis,
                    onClick = { onChange(pick.value, pick.unit) },
                    label = { Text(intervalPickLabel(pick)) },
                    modifier = Modifier
                        .semantics { contentDescription = description }
                        .testTag("preset_${pick.tag}")
                )
            }
            FilterChip(
                selected = showCustom && !isQuickPick,
                onClick = { showCustom = !showCustom },
                label = { Text(stringResource(R.string.interval_custom)) },
                modifier = Modifier.testTag("interval_custom_toggle")
            )
        }

        AnimatedVisibility(visible = showCustom) {
            CustomInterval(value = value, unit = unit, onChange = onChange)
        }

        Text(
            text = stringResource(
                if (millis < 15L * 60L * 1000L) R.string.engine_live_timer_note else R.string.engine_battery_saver_note
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun CustomInterval(value: Int, unit: IntervalUnit, onChange: (Int, IntervalUnit) -> Unit) {
    var text by remember(value, unit) { mutableStateOf(value.toString()) }
    val minVal = if (unit == IntervalUnit.SECONDS) 5 else 1
    val step = if (unit == IntervalUnit.SECONDS) 5 else 1

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalIconButton(
                onClick = { onChange((value - step).coerceAtLeast(minVal), unit) },
                modifier = Modifier.testTag("interval_decrement_button")
            ) {
                Icon(Icons.Filled.Remove, contentDescription = stringResource(R.string.cd_decrease_interval))
            }
            OutlinedTextField(
                value = text,
                onValueChange = { raw ->
                    val digits = raw.filter { it.isDigit() }.take(4)
                    text = digits
                    digits.toIntOrNull()?.takeIf { it >= minVal }?.let { onChange(it, unit) }
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleLarge.copy(fontFamily = TimerMonoFamily, textAlign = TextAlign.Center),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f).testTag("interval_custom_input")
            )
            FilledTonalIconButton(
                onClick = { onChange(value + step, unit) },
                modifier = Modifier.testTag("interval_increment_button")
            ) {
                Icon(Icons.Filled.Add, contentDescription = stringResource(R.string.cd_increase_interval))
            }
        }
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            IntervalUnit.entries.forEachIndexed { index, option ->
                SegmentedButton(
                    selected = unit == option,
                    onClick = {
                        val defaultVal = when (option) {
                            IntervalUnit.SECONDS -> 30
                            IntervalUnit.MINUTES -> 5
                            IntervalUnit.HOURS -> 1
                            IntervalUnit.DAYS -> 1
                        }
                        onChange(defaultVal, option)
                    },
                    shape = SegmentedButtonDefaults.itemShape(index, IntervalUnit.entries.size),
                    modifier = Modifier.testTag("unit_${option.name.lowercase()}"),
                    label = {
                        Text(
                            stringResource(
                                when (option) {
                                    IntervalUnit.SECONDS -> R.string.unit_seconds
                                    IntervalUnit.MINUTES -> R.string.unit_minutes
                                    IntervalUnit.HOURS -> R.string.unit_hours
                                    IntervalUnit.DAYS -> R.string.unit_days
                                }
                            ),
                            maxLines = 1
                        )
                    }
                )
            }
        }
    }
}

/** How photos fill the screen. */
@Composable
fun ScaleModeChooser(selected: WallpaperScaleMode, onSelect: (WallpaperScaleMode) -> Unit) {
    listOf(
        Triple(WallpaperScaleMode.SMART_FIT, R.string.scale_smart_fit, R.string.scale_smart_fit_desc),
        Triple(WallpaperScaleMode.FILL_CROP, R.string.scale_fill_crop, R.string.scale_fill_crop_desc),
        Triple(WallpaperScaleMode.FIT_BLUR, R.string.scale_fit_blur, R.string.scale_fit_blur_desc),
        Triple(WallpaperScaleMode.FIT_SOLID, R.string.scale_fit_solid, R.string.scale_fit_solid_desc)
    ).forEach { (mode, title, desc) ->
        ChoiceRow(
            title = stringResource(title),
            subtitle = stringResource(desc),
            selected = selected == mode,
            onClick = { onSelect(mode) },
            modifier = Modifier.testTag("scale_${mode.name.lowercase()}")
        )
    }
}

/** Darkens the photo so icons and the clock stay readable. */
@Composable
fun DimSlider(value: Float, onChange: (Float) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = stringResource(R.string.label_scrim_dim_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(R.string.dim_amount_percent, (value * 100f).roundToInt()),
                style = MaterialTheme.typography.labelLarge.copy(fontFamily = TimerMonoFamily),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..0.45f,
            modifier = Modifier.fillMaxWidth().testTag("dim_amount_slider")
        )
    }
}

/**
 * Zooms photos that are shown whole, from the whole photo (0) to filling the screen (1). Photos
 * that already fill the screen are not affected.
 */
@Composable
fun FillSlider(value: Float, onChange: (Float) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Text(
            text = stringResource(R.string.fill_amount_desc),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = 0f..1f,
            modifier = Modifier.fillMaxWidth().testTag("fill_amount_slider")
        )
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = stringResource(R.string.fill_amount_whole),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = stringResource(R.string.fill_amount_fill),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Small round icon used to lead a row. */
@Composable
fun RowIcon(icon: ImageVector) {
    Icon(imageVector = icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(24.dp))
}

/** Title row with a back arrow, for the pages under the main screen. */
@Composable
fun BackTitleBar(title: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        androidx.compose.material3.IconButton(onClick = onBack, modifier = Modifier.testTag("back_button")) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.cd_back)
            )
        }
        Text(text = title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
    }
}
