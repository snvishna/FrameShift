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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.preferences.IntervalUnit
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.data.preferences.WallpaperTarget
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
    modifier: Modifier = Modifier
) {
    val scrollState = rememberScrollState()
    var customInputText by remember(settings.intervalValue, settings.intervalUnit) {
        mutableStateOf(settings.intervalValue.toString())
    }

    val presets = when (settings.intervalUnit) {
        IntervalUnit.SECONDS -> listOf(10, 15, 30, 45, 60)
        IntervalUnit.MINUTES -> listOf(1, 5, 15, 30, 60)
        IntervalUnit.HOURS -> listOf(1, 2, 6, 12, 24)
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
                            }
                            Surface(
                                onClick = {
                                    val defaultVal = when (unit) {
                                        IntervalUnit.SECONDS -> 30
                                        IntervalUnit.MINUTES -> 5
                                        IntervalUnit.HOURS -> 1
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
                            Icon(imageVector = Icons.Filled.Remove, contentDescription = "Decrease interval")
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
                                        IntervalUnit.SECONDS -> "sec"
                                        IntervalUnit.MINUTES -> "min"
                                        IntervalUnit.HOURS -> "hr"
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
                            Icon(imageVector = Icons.Filled.Add, contentDescription = "Increase interval")
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        presets.forEach { preset ->
                            val suffix = when (settings.intervalUnit) {
                                IntervalUnit.SECONDS -> "s"
                                IntervalUnit.MINUTES -> "m"
                                IntervalUnit.HOURS -> "h"
                            }
                            FilterChip(
                                selected = settings.intervalValue == preset,
                                onClick = { onUpdateInterval(preset, settings.intervalUnit) },
                                label = {
                                    Text(
                                        text = "$preset$suffix",
                                        style = MaterialTheme.typography.labelMedium.copy(fontFamily = TimerMonoFamily)
                                    )
                                },
                                modifier = Modifier.testTag("preset_${preset}$suffix")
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
                                    "Screen-aware live timer: pauses completely while screen is off so battery stays protected."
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
                    title = stringResource(R.string.target_lock),
                    subtitle = "Updates ONLY the lock screen; your home wallpaper stays untouched.",
                    icon = Icons.Filled.Lock,
                    selected = settings.wallpaperTarget == WallpaperTarget.LOCK,
                    onClick = { onUpdateTarget(WallpaperTarget.LOCK) },
                    modifier = Modifier.testTag("target_lock")
                )
                SelectableOptionCard(
                    title = stringResource(R.string.target_home),
                    subtitle = "Updates ONLY the home screen; your lock screen stays untouched.",
                    icon = Icons.Filled.Home,
                    selected = settings.wallpaperTarget == WallpaperTarget.HOME,
                    onClick = { onUpdateTarget(WallpaperTarget.HOME) },
                    modifier = Modifier.testTag("target_home")
                )
                SelectableOptionCard(
                    title = stringResource(R.string.target_both),
                    subtitle = "Apply the same shuffled photo to both Home and Lock screens.",
                    icon = Icons.Filled.Smartphone,
                    selected = settings.wallpaperTarget == WallpaperTarget.BOTH,
                    onClick = { onUpdateTarget(WallpaperTarget.BOTH) },
                    modifier = Modifier.testTag("target_both")
                )
                SelectableOptionCard(
                    title = stringResource(R.string.target_independent),
                    subtitle = "Pick two different shuffled photos — one for Home, one for Lock.",
                    icon = Icons.Filled.ViewCarousel,
                    selected = settings.wallpaperTarget == WallpaperTarget.INDEPENDENT_BOTH,
                    onClick = { onUpdateTarget(WallpaperTarget.INDEPENDENT_BOTH) },
                    modifier = Modifier.testTag("target_independent")
                )
            }

            // Section 3: Smart Image Positioning & Scaling
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Image Framing & Scaling",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )

                SelectableOptionCard(
                    title = "Smart Fit (Recommended)",
                    subtitle = "Auto-detects each photo's aspect ratio: frames wide shots over a soft ambient blur so nothing zooms in, and smartly frames portrait shots.",
                    icon = Icons.Filled.AutoAwesome,
                    selected = settings.scaleMode == WallpaperScaleMode.SMART_FIT,
                    onClick = { onUpdateScaleMode(WallpaperScaleMode.SMART_FIT) },
                    modifier = Modifier.testTag("scale_smart_fit")
                )
                SelectableOptionCard(
                    title = "Fit Entire Photo (Blur Backdrop)",
                    subtitle = "Always shows 100% of every photo uncropped over a matching blurred backdrop.",
                    icon = Icons.Filled.BlurOn,
                    selected = settings.scaleMode == WallpaperScaleMode.FIT_BLUR,
                    onClick = { onUpdateScaleMode(WallpaperScaleMode.FIT_BLUR) },
                    modifier = Modifier.testTag("scale_fit_blur")
                )
                SelectableOptionCard(
                    title = "Fit Entire Photo (Theme Canvas)",
                    subtitle = "Shows 100% of each photo centered on a clean system-themed solid canvas.",
                    icon = Icons.Filled.AspectRatio,
                    selected = settings.scaleMode == WallpaperScaleMode.FIT_SOLID,
                    onClick = { onUpdateScaleMode(WallpaperScaleMode.FIT_SOLID) },
                    modifier = Modifier.testTag("scale_fit_solid")
                )
                SelectableOptionCard(
                    title = "Fill Screen (Smart Crop)",
                    subtitle = "Edge-to-edge fill with upper-third focus so faces and subjects stay centered.",
                    icon = Icons.Filled.Crop,
                    selected = settings.scaleMode == WallpaperScaleMode.FILL_CROP,
                    onClick = { onUpdateScaleMode(WallpaperScaleMode.FILL_CROP) },
                    modifier = Modifier.testTag("scale_fill_crop")
                )
            }

            // Section 4: System Default Theme Adaptation
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "System Theme Styling",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )

                SelectableOptionCard(
                    title = "Adapt to System Dark / Light",
                    subtitle = "Automatically tones down harsh highlights in Dark Mode and brightens shadows in Light Mode.",
                    icon = Icons.Filled.Brightness6,
                    selected = settings.systemThemeMode == SystemThemeMode.ADAPT_SYSTEM,
                    onClick = { onUpdateSystemThemeMode(SystemThemeMode.ADAPT_SYSTEM) },
                    modifier = Modifier.testTag("theme_adapt_system")
                )
                SelectableOptionCard(
                    title = "System Dynamic Accent Harmony",
                    subtitle = "Adapts to Dark/Light AND subtly harmonizes photos and app colors with your phone's Material You theme.",
                    icon = Icons.Filled.Palette,
                    selected = settings.systemThemeMode == SystemThemeMode.SYSTEM_ACCENT_HARMONY,
                    onClick = { onUpdateSystemThemeMode(SystemThemeMode.SYSTEM_ACCENT_HARMONY) },
                    modifier = Modifier.testTag("theme_dynamic_harmony")
                )
                SelectableOptionCard(
                    title = "Original Photo Colors",
                    subtitle = "Keep original colors untouched regardless of system theme.",
                    icon = Icons.Filled.Image,
                    selected = settings.systemThemeMode == SystemThemeMode.ORIGINAL,
                    onClick = { onUpdateSystemThemeMode(SystemThemeMode.ORIGINAL) },
                    modifier = Modifier.testTag("theme_original")
                )
            }

            // Section 5: Battery Protection, Auto-Sync & Shuffle Polish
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
                        text = "Battery, Auto-Sync & Playback",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    SettingsToggleRow(
                        icon = Icons.Filled.PhoneAndroid,
                        title = "Pause When Screen Is Off",
                        subtitle = "Zero wakeups or decoding in your pocket. Resumes cleanly when your screen turns on.",
                        checked = settings.pauseWhenScreenOff,
                        onCheckedChange = onTogglePauseWhenScreenOff,
                        testTag = "toggle_pause_screen_off"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SettingsToggleRow(
                        icon = Icons.Filled.BatterySaver,
                        title = "Respect Battery Saver",
                        subtitle = "Automatically pauses shuffling when Battery Saver is active or battery drops below 15%.",
                        checked = settings.respectBatterySaver,
                        onCheckedChange = onToggleRespectBatterySaver,
                        testTag = "toggle_respect_battery_saver"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    SettingsToggleRow(
                        icon = Icons.Filled.FolderCopy,
                        title = "Auto-Sync Linked Local Folders",
                        subtitle = "Automatically watches linked phone folders and adds new pictures to your shuffle.",
                        checked = settings.autoSyncLocalFolders,
                        onCheckedChange = onToggleAutoSyncLocalFolders,
                        testTag = "toggle_auto_sync_folders"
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
                                text = "${(settings.dimAmount * 100f).roundToInt()}%",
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
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
