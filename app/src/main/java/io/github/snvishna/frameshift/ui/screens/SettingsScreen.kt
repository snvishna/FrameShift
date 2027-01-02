package io.github.snvishna.frameshift.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatterySaver
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.ui.KeepRunningCard
import io.github.snvishna.frameshift.ui.KeepRunningStatus
import io.github.snvishna.frameshift.ui.components.BackTitleBar
import io.github.snvishna.frameshift.ui.components.ChoiceRow
import io.github.snvishna.frameshift.ui.components.SettingsSection
import io.github.snvishna.frameshift.ui.components.SettingsToggleRow
import io.github.snvishna.frameshift.ui.components.StorageSection
import io.github.snvishna.frameshift.ui.components.StorageUiState

/** Settings that apply to both screens, grouped by what they are about. */
@Composable
fun SettingsScreen(
    settings: RotationSettings,
    onBack: () -> Unit,
    onToggleShuffle: (Boolean) -> Unit,
    onToggleOnThisDay: (Boolean) -> Unit,
    onToggleAutoSyncLocalFolders: (Boolean) -> Unit,
    onTogglePauseWhenScreenOff: (Boolean) -> Unit,
    onToggleRespectBatterySaver: (Boolean) -> Unit,
    onUpdateSystemThemeMode: (SystemThemeMode) -> Unit,
    modifier: Modifier = Modifier,
    versionName: String = "",
    keepRunning: KeepRunningStatus? = null,
    onOpenBatterySettings: () -> Unit = {},
    onOpenPauseIfUnusedSettings: () -> Unit = {},
    onRunSetup: (() -> Unit)? = null,
    /** Opens FrameShift on Google Play; null when it was not installed from there. */
    onReview: (() -> Unit)? = null,
    storage: StorageUiState? = null,
    onPreviewStorageLimit: suspend (Int) -> Int = { 0 },
    onSetStorageLimit: (Int) -> Unit = {},
    onToggleKeepOriginalPhotos: (Boolean) -> Unit = {}
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            BackTitleBar(title = stringResource(R.string.settings_title), onBack = onBack)

            if (keepRunning != null) {
                KeepRunningCard(
                    status = keepRunning,
                    onOpenBatterySettings = onOpenBatterySettings,
                    onOpenPauseIfUnusedSettings = onOpenPauseIfUnusedSettings,
                    title = stringResource(R.string.section_keep_running),
                    modifier = Modifier.testTag("keep_running_section")
                )
            }

            SettingsSection(title = stringResource(R.string.section_photos)) {
                SettingsToggleRow(
                    icon = Icons.Filled.Shuffle,
                    title = stringResource(R.string.toggle_shuffle_bag),
                    subtitle = stringResource(R.string.toggle_shuffle_bag_desc),
                    checked = settings.shuffleEnabled,
                    onCheckedChange = onToggleShuffle,
                    testTag = "shuffle_toggle_switch"
                )
                SettingsToggleRow(
                    icon = Icons.Filled.History,
                    title = stringResource(R.string.toggle_on_this_day),
                    subtitle = stringResource(R.string.toggle_on_this_day_desc),
                    checked = settings.onThisDayEnabled,
                    onCheckedChange = onToggleOnThisDay,
                    testTag = "toggle_on_this_day"
                )
                SettingsToggleRow(
                    icon = Icons.Filled.FolderCopy,
                    title = stringResource(R.string.toggle_auto_sync_folders),
                    subtitle = stringResource(R.string.toggle_auto_sync_folders_desc),
                    checked = settings.autoSyncLocalFolders,
                    onCheckedChange = onToggleAutoSyncLocalFolders,
                    testTag = "toggle_auto_sync_folders"
                )
            }

            if (storage != null) {
                StorageSection(
                    state = storage,
                    onPreviewLimit = onPreviewStorageLimit,
                    onSetLimit = onSetStorageLimit,
                    onToggleKeepOriginals = onToggleKeepOriginalPhotos
                )
            }

            SettingsSection(title = stringResource(R.string.section_battery)) {
                SettingsToggleRow(
                    icon = Icons.Filled.PhoneAndroid,
                    title = stringResource(R.string.toggle_pause_screen_off),
                    subtitle = stringResource(R.string.toggle_pause_screen_off_desc),
                    checked = settings.pauseWhenScreenOff,
                    onCheckedChange = onTogglePauseWhenScreenOff,
                    testTag = "toggle_pause_screen_off"
                )
                SettingsToggleRow(
                    icon = Icons.Filled.BatterySaver,
                    title = stringResource(R.string.toggle_respect_battery_saver),
                    subtitle = stringResource(R.string.toggle_respect_battery_saver_desc),
                    checked = settings.respectBatterySaver,
                    onCheckedChange = onToggleRespectBatterySaver,
                    testTag = "toggle_respect_battery_saver"
                )
            }

            SettingsSection(title = stringResource(R.string.section_theme)) {
                listOf(
                    Triple(SystemThemeMode.ADAPT_SYSTEM, R.string.theme_adapt_system, R.string.theme_adapt_system_desc),
                    Triple(SystemThemeMode.SYSTEM_ACCENT_HARMONY, R.string.theme_accent_harmony, R.string.theme_accent_harmony_desc),
                    Triple(SystemThemeMode.ORIGINAL, R.string.theme_original, R.string.theme_original_desc)
                ).forEach { (mode, title, desc) ->
                    ChoiceRow(
                        title = stringResource(title),
                        subtitle = stringResource(desc),
                        selected = settings.systemThemeMode == mode,
                        onClick = { onUpdateSystemThemeMode(mode) },
                        modifier = Modifier.testTag("theme_${mode.name.lowercase()}")
                    )
                }
            }

            if (onRunSetup != null) {
                TextButton(onClick = onRunSetup, modifier = Modifier.testTag("run_setup_again")) {
                    Text(stringResource(R.string.settings_run_setup))
                }
            }
            if (onReview != null) {
                TextButton(onClick = onReview, modifier = Modifier.testTag("rate_on_play")) {
                    Text(stringResource(R.string.review_open))
                }
            }
            val uriHandler = LocalUriHandler.current
            val privacyUrl = stringResource(R.string.privacy_policy_url)
            TextButton(
                // No browser installed: nothing to open it with.
                onClick = { runCatching { uriHandler.openUri(privacyUrl) } },
                modifier = Modifier.testTag("open_privacy_policy")
            ) {
                Text(stringResource(R.string.settings_privacy))
            }
            if (versionName.isNotBlank()) {
                Text(
                    text = stringResource(R.string.settings_version, versionName),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
