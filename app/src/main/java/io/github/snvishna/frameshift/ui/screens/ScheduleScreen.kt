package io.github.snvishna.frameshift.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Brightness6
import androidx.compose.material.icons.filled.BrightnessLow
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.filled.ViewCarousel
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.intervalText
import io.github.snvishna.frameshift.data.preferences.IntervalUnit
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.data.preferences.WallpaperTarget
import io.github.snvishna.frameshift.ui.KeepRunningCard
import io.github.snvishna.frameshift.ui.KeepRunningStatus
import io.github.snvishna.frameshift.ui.theme.TimerMonoFamily
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ScheduleScreen(
    settings: RotationSettings,
    onUpdateInterval: (Int, IntervalUnit) -> Unit,
    onUpdateTarget: (WallpaperTarget) -> Unit,
    onUpdateScaleMode: (WallpaperScaleMode) -> Unit,
    onUpdateSystemThemeMode: (SystemThemeMode) -> Unit,
    onToggleShuffle: (Boolean) -> Unit,
    onUpdateDimAmount: (Float) -> Unit,
    onTogglePauseWhenScreenOff: (Boolean) -> Unit,
    onToggleRespectBatterySaver: (Boolean) -> Unit,
    onToggleAutoSyncLocalFolders: (Boolean) -> Unit,
    onToggleOnThisDay: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    keepRunning: KeepRunningStatus? = null,
    onOpenBatterySettings: () -> Unit = {},
    onOpenPauseIfUnusedSettings: () -> Unit = {}
) {
    val scrollState = rememberScrollState()
    var customInputText by remember(settings.intervalValue, settings.intervalUnit) {
        mutableStateOf(settings.intervalValue.toString())
    }

    val minVal = if (settings.intervalUnit == IntervalUnit.SECONDS) 5 else 1

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .verticalScroll(scrollState)
                .padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.schedule_title),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = stringResource(R.string.schedule_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Section 1: Switch Frequency
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.section_frequency),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.large)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IntervalUnit.entries.forEach { unit ->
                            val selected = settings.intervalUnit == unit
                            val label = when (unit) {
                                IntervalUnit.SECONDS -> stringResource(R.string.unit_seconds)
                                IntervalUnit.MINUTES -> stringResource(R.string.unit_minutes)
                                IntervalUnit.HOURS -> stringResource(R.string.unit_hours)
                                IntervalUnit.DAYS -> stringResource(R.string.unit_days)
                            }
                            Surface(
                                onClick = {
                                    val defaultVal = when (unit) {
                                        IntervalUnit.SECONDS -> 30
                                        IntervalUnit.MINUTES -> 5
                                        IntervalUnit.HOURS -> 1
                                        IntervalUnit.DAYS -> 1
                                    }
                                    onUpdateInterval(defaultVal, unit)
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .height(42.dp)
                                    .testTag("unit_${unit.name.lowercase()}"),
                                shape = MaterialTheme.shapes.medium,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(text = label, style = MaterialTheme.typography.labelLarge)
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        IconButton(
                            onClick = {
                                val step = if (settings.intervalUnit == IntervalUnit.SECONDS) 5 else 1
                                onUpdateInterval((settings.intervalValue - step).coerceAtLeast(minVal), settings.intervalUnit)
                            },
                            modifier = Modifier
                                .size(50.dp)
                                .testTag("interval_decrement_button"),
                            colors = IconButtonDefaults.filledTonalIconButtonColors()
                        ) {
                            Icon(imageVector = Icons.Filled.Remove, contentDescription = stringResource(R.string.cd_decrease_interval))
                        }

                        OutlinedTextField(
                            value = customInputText,
                            onValueChange = { raw ->
                                val digits = raw.filter { it.isDigit() }.take(4)
                                customInputText = digits
                                digits.toIntOrNull()?.let { parsed ->
                                    if (parsed >= minVal) {
                                        onUpdateInterval(parsed, settings.intervalUnit)
                                    }
                                }
                            },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.headlineMedium.copy(
                                fontFamily = TimerMonoFamily,
                                textAlign = TextAlign.Center
                            ),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            suffix = {
                                Text(
                                    text = when (settings.intervalUnit) {
                                        IntervalUnit.SECONDS -> stringResource(R.string.interval_suffix_seconds)
                                        IntervalUnit.MINUTES -> stringResource(R.string.interval_suffix_minutes)
                                        IntervalUnit.HOURS -> stringResource(R.string.interval_suffix_hours)
                                        IntervalUnit.DAYS -> stringResource(R.string.interval_suffix_days)
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("interval_custom_input")
                        )

                        IconButton(
                            onClick = {
                                val step = if (settings.intervalUnit == IntervalUnit.SECONDS) 5 else 1
                                onUpdateInterval(settings.intervalValue + step, settings.intervalUnit)
                            },
                            modifier = Modifier
                                .size(50.dp)
                                .testTag("interval_increment_button"),
                            colors = IconButtonDefaults.filledTonalIconButtonColors()
                        ) {
                            Icon(imageVector = Icons.Filled.Add, contentDescription = stringResource(R.string.cd_increase_interval))
                        }
                    }

                    // Quick picks span every unit, so long intervals are one tap away whichever
                    // unit is selected. A pick is highlighted when it equals the current interval
                    // (60 min counts as 1 h).
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        INTERVAL_QUICK_PICKS.forEach { pick ->
                            val label = intervalPickLabel(pick)
                            val description = stringResource(R.string.cd_interval_preset, intervalText(pick.value, pick.unit).asString())
                            FilterChip(
                                selected = settings.intervalMillis == pick.millis,
                                onClick = { onUpdateInterval(pick.value, pick.unit) },
                                label = {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = TimerMonoFamily)
                                    )
                                },
                                modifier = Modifier
                                    .semantics { contentDescription = description }
                                    .testTag("preset_${pick.tag}")
                            )
                        }
                    }

                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (settings.usesForegroundTimer) Icons.Filled.Bolt else Icons.Filled.BatteryChargingFull,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = if (settings.usesForegroundTimer) {
                                    stringResource(R.string.engine_live_timer_note)
                                } else {
                                    stringResource(R.string.engine_battery_saver_note)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // Section 2: Target Display
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.section_target),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )

                SelectableOptionCard(
                    title = stringResource(R.string.target_both),
                    subtitle = stringResource(R.string.target_both_desc),
                    icon = Icons.Filled.Smartphone,
                    selected = settings.wallpaperTarget == WallpaperTarget.BOTH,
                    onClick = { onUpdateTarget(WallpaperTarget.BOTH) },
                    modifier = Modifier.testTag("target_both")
                )
                SelectableOptionCard(
                    title = stringResource(R.string.target_independent),
                    subtitle = stringResource(R.string.target_independent_desc),
                    icon = Icons.Filled.ViewCarousel,
                    selected = settings.wallpaperTarget == WallpaperTarget.INDEPENDENT_BOTH,
                    onClick = { onUpdateTarget(WallpaperTarget.INDEPENDENT_BOTH) },
                    modifier = Modifier.testTag("target_independent")
                )
                SelectableOptionCard(
                    title = stringResource(R.string.target_home),
                    subtitle = stringResource(R.string.target_home_desc),
                    icon = Icons.Filled.Home,
                    selected = settings.wallpaperTarget == WallpaperTarget.HOME,
                    onClick = { onUpdateTarget(WallpaperTarget.HOME) },
                    modifier = Modifier.testTag("target_home")
                )
                SelectableOptionCard(
                    title = stringResource(R.string.target_lock),
                    subtitle = stringResource(R.string.target_lock_desc),
                    icon = Icons.Filled.Lock,
                    selected = settings.wallpaperTarget == WallpaperTarget.LOCK,
                    onClick = { onUpdateTarget(WallpaperTarget.LOCK) },
                    modifier = Modifier.testTag("target_lock")
                )
            }

            // Section 3: Smart Image Positioning & Scaling
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.section_framing),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )

                SelectableOptionCard(
                    title = stringResource(R.string.scale_smart_fit),
                    subtitle = stringResource(R.string.scale_smart_fit_desc),
                    icon = Icons.Filled.AutoAwesome,
                    selected = settings.scaleMode == WallpaperScaleMode.SMART_FIT,
                    onClick = { onUpdateScaleMode(WallpaperScaleMode.SMART_FIT) },
                    modifier = Modifier.testTag("scale_smart_fit")
                )
                SelectableOptionCard(
                    title = stringResource(R.string.scale_fit_blur),
                    subtitle = stringResource(R.string.scale_fit_blur_desc),
                    icon = Icons.Filled.BlurOn,
                    selected = settings.scaleMode == WallpaperScaleMode.FIT_BLUR,
                    onClick = { onUpdateScaleMode(WallpaperScaleMode.FIT_BLUR) },
                    modifier = Modifier.testTag("scale_fit_blur")
                )
                SelectableOptionCard(
                    title = stringResource(R.string.scale_fit_solid),
                    subtitle = stringResource(R.string.scale_fit_solid_desc),
                    icon = Icons.Filled.AspectRatio,
                    selected = settings.scaleMode == WallpaperScaleMode.FIT_SOLID,
                    onClick = { onUpdateScaleMode(WallpaperScaleMode.FIT_SOLID) },
                    modifier = Modifier.testTag("scale_fit_solid")
                )
                SelectableOptionCard(
                    title = stringResource(R.string.scale_fill_crop),
                    subtitle = stringResource(R.string.scale_fill_crop_desc),
                    icon = Icons.Filled.Crop,
                    selected = settings.scaleMode == WallpaperScaleMode.FILL_CROP,
                    onClick = { onUpdateScaleMode(WallpaperScaleMode.FILL_CROP) },
                    modifier = Modifier.testTag("scale_fill_crop")
                )
            }

            // Section 4: System Default Theme Adaptation
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = stringResource(R.string.section_theme),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )

                SelectableOptionCard(
                    title = stringResource(R.string.theme_adapt_system),
                    subtitle = stringResource(R.string.theme_adapt_system_desc),
                    icon = Icons.Filled.Brightness6,
                    selected = settings.systemThemeMode == SystemThemeMode.ADAPT_SYSTEM,
                    onClick = { onUpdateSystemThemeMode(SystemThemeMode.ADAPT_SYSTEM) },
                    modifier = Modifier.testTag("theme_adapt_system")
                )
                SelectableOptionCard(
                    title = stringResource(R.string.theme_accent_harmony),
                    subtitle = stringResource(R.string.theme_accent_harmony_desc),
                    icon = Icons.Filled.Palette,
                    selected = settings.systemThemeMode == SystemThemeMode.SYSTEM_ACCENT_HARMONY,
                    onClick = { onUpdateSystemThemeMode(SystemThemeMode.SYSTEM_ACCENT_HARMONY) },
                    modifier = Modifier.testTag("theme_dynamic_harmony")
                )
                SelectableOptionCard(
                    title = stringResource(R.string.theme_original),
                    subtitle = stringResource(R.string.theme_original_desc),
                    icon = Icons.Filled.Image,
                    selected = settings.systemThemeMode == SystemThemeMode.ORIGINAL,
                    onClick = { onUpdateSystemThemeMode(SystemThemeMode.ORIGINAL) },
                    modifier = Modifier.testTag("theme_original")
                )
            }

            // Section 5: Android settings that keep background changes running
            if (keepRunning != null) {
                KeepRunningCard(
                    status = keepRunning,
                    onOpenBatterySettings = onOpenBatterySettings,
                    onOpenPauseIfUnusedSettings = onOpenPauseIfUnusedSettings,
                    title = stringResource(R.string.section_keep_running),
                    modifier = Modifier.testTag("keep_running_section")
                )
            }

            // Section 6: Battery Protection, Auto-Sync & Shuffle Polish
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge,
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text(
                        text = stringResource(R.string.section_battery_playback),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    SettingsToggleRow(
                        icon = Icons.Filled.PhoneAndroid,
                        title = stringResource(R.string.toggle_pause_screen_off),
                        subtitle = stringResource(R.string.toggle_pause_screen_off_desc),
                        checked = settings.pauseWhenScreenOff,
                        onCheckedChange = onTogglePauseWhenScreenOff,
                        testTag = "toggle_pause_screen_off"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SettingsToggleRow(
                        icon = Icons.Filled.BatterySaver,
                        title = stringResource(R.string.toggle_respect_battery_saver),
                        subtitle = stringResource(R.string.toggle_respect_battery_saver_desc),
                        checked = settings.respectBatterySaver,
                        onCheckedChange = onToggleRespectBatterySaver,
                        testTag = "toggle_respect_battery_saver"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SettingsToggleRow(
                        icon = Icons.Filled.FolderCopy,
                        title = stringResource(R.string.toggle_auto_sync_folders),
                        subtitle = stringResource(R.string.toggle_auto_sync_folders_desc),
                        checked = settings.autoSyncLocalFolders,
                        onCheckedChange = onToggleAutoSyncLocalFolders,
                        testTag = "toggle_auto_sync_folders"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SettingsToggleRow(
                        icon = Icons.Filled.History,
                        title = stringResource(R.string.toggle_on_this_day),
                        subtitle = stringResource(R.string.toggle_on_this_day_desc),
                        checked = settings.onThisDayEnabled,
                        onCheckedChange = onToggleOnThisDay,
                        testTag = "toggle_on_this_day"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SettingsToggleRow(
                        icon = Icons.Filled.Shuffle,
                        title = stringResource(R.string.toggle_shuffle_bag),
                        subtitle = stringResource(R.string.toggle_shuffle_bag_desc),
                        checked = settings.shuffleEnabled,
                        onCheckedChange = onToggleShuffle,
                        testTag = "shuffle_toggle_switch"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.BrightnessLow,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = stringResource(R.string.label_scrim_dim),
                                    style = MaterialTheme.typography.titleSmall
                                )
                            }
                            Text(
                                text = stringResource(R.string.dim_amount_percent, (settings.dimAmount * 100f).roundToInt()),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = TimerMonoFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 14.sp
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = stringResource(R.string.label_scrim_dim_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = settings.dimAmount,
                            onValueChange = onUpdateDimAmount,
                            valueRange = 0f..0.45f,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dim_amount_slider")
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

private data class IntervalPick(val value: Int, val unit: IntervalUnit, val tag: String) {
    val millis: Long get() = value * unit.secondsMultiplier * 1000L
}

private val INTERVAL_QUICK_PICKS = listOf(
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

@Composable
private fun SettingsToggleRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun SelectableOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        ),
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = stringResource(R.string.cd_selected),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
