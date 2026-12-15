package io.github.snvishna.frameshift.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.HourglassDisabled
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.preferences.IntervalUnit
import io.github.snvishna.frameshift.data.preferences.LockMode
import io.github.snvishna.frameshift.ui.FrameShiftUiState
import io.github.snvishna.frameshift.ui.KeepRunningRow
import io.github.snvishna.frameshift.ui.KeepRunningStatus
import io.github.snvishna.frameshift.ui.components.ChoiceRow
import io.github.snvishna.frameshift.ui.components.IntervalPicker
import io.github.snvishna.frameshift.ui.components.SettingsSection

private enum class OnboardingPage { WELCOME, PHOTOS, SCHEDULE, PERMISSIONS, DONE }

/**
 * First-run setup: welcome, add photos, how often and the lock screen, the Android permissions
 * that keep rotation on time, then Done. Every step can be skipped; all of it can be changed later.
 *
 * [notificationsAllowed] is null where no notification permission exists (Android 12 and older).
 */
@Composable
fun OnboardingScreen(
    uiState: FrameShiftUiState,
    keepRunning: KeepRunningStatus,
    notificationsAllowed: Boolean?,
    onChooseFolder: () -> Unit,
    onPickPhotos: () -> Unit,
    onSetInterval: (Int, IntervalUnit) -> Unit,
    onSetLockMode: (LockMode) -> Unit,
    onAllowNotifications: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onOpenPauseIfUnusedSettings: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    initialPage: Int = 0
) {
    var pageIndex by rememberSaveable { mutableIntStateOf(initialPage) }
    val pages = OnboardingPage.entries
    val page = pages[pageIndex]
    val settings = uiState.settings

    BackHandler(enabled = pageIndex > 0) { pageIndex-- }

    Column(modifier = modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        StepDots(current = pageIndex, total = pages.size)

        AnimatedContent(
            targetState = page,
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                (slideInHorizontally { if (forward) it / 3 else -it / 3 } + fadeIn()) togetherWith
                    (slideOutHorizontally { if (forward) -it / 3 else it / 3 } + fadeOut())
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "onboarding_page"
        ) { current ->
            Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(top = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                when (current) {
                    OnboardingPage.WELCOME -> WelcomePage()
                    OnboardingPage.PHOTOS -> PhotosPage(uiState, onChooseFolder, onPickPhotos)
                    OnboardingPage.SCHEDULE -> {
                        PageTitle(stringResource(R.string.onboarding_schedule_title))
                        SettingsSection(title = stringResource(R.string.section_frequency)) {
                            IntervalPicker(
                                value = settings.home.intervalValue,
                                unit = settings.home.intervalUnit,
                                onChange = onSetInterval
                            )
                        }
                        SettingsSection(title = stringResource(R.string.screen_lock)) {
                            LockChoice(LockMode.SAME_AS_HOME, settings.lockMode, onSetLockMode, R.string.lock_same_as_home, R.string.lock_same_as_home_desc)
                            LockChoice(LockMode.OWN, settings.lockMode, onSetLockMode, R.string.lock_own, R.string.lock_own_desc)
                            LockChoice(LockMode.OFF, settings.lockMode, onSetLockMode, R.string.lock_off, R.string.lock_off_desc)
                        }
                        if (settings.lockMode == LockMode.OWN) {
                            Text(
                                stringResource(R.string.onboarding_lock_own_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    OnboardingPage.PERMISSIONS -> {
                        PageTitle(stringResource(R.string.onboarding_permissions_title))
                        Text(
                            stringResource(R.string.keep_running_body),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (notificationsAllowed != null) {
                            KeepRunningRow(
                                icon = Icons.Filled.Notifications,
                                title = stringResource(R.string.onboarding_notifications_title),
                                description = stringResource(R.string.onboarding_notifications_desc),
                                done = notificationsAllowed,
                                onOpen = onAllowNotifications,
                                testTag = "onboarding_notifications",
                                actionLabel = stringResource(R.string.onboarding_allow)
                            )
                        }
                        KeepRunningRow(
                            icon = Icons.Filled.BatteryChargingFull,
                            title = stringResource(R.string.keep_running_battery_title),
                            description = stringResource(R.string.keep_running_battery_desc),
                            done = keepRunning.batteryUnrestricted,
                            onOpen = onOpenBatterySettings,
                            testTag = "onboarding_battery",
                            actionLabel = stringResource(R.string.onboarding_allow)
                        )
                        KeepRunningRow(
                            icon = Icons.Filled.HourglassDisabled,
                            title = stringResource(R.string.keep_running_unused_title),
                            description = stringResource(R.string.keep_running_unused_desc),
                            done = keepRunning.pauseIfUnusedOff,
                            onOpen = onOpenPauseIfUnusedSettings,
                            testTag = "onboarding_unused"
                        )
                        Text(
                            stringResource(R.string.keep_running_brand_tip),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OnboardingPage.DONE -> {
                        Spacer(Modifier.height(32.dp))
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(72.dp).align(Alignment.CenterHorizontally)
                        )
                        Text(
                            stringResource(R.string.onboarding_done_title),
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            stringResource(
                                if (uiState.albums.any { it.photoCount > 0 }) R.string.onboarding_done_body
                                else R.string.onboarding_done_body_no_photos
                            ),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            when (page) {
                OnboardingPage.WELCOME -> TextButton(onClick = onFinish, modifier = Modifier.testTag("onboarding_skip")) {
                    Text(stringResource(R.string.onboarding_skip))
                }
                OnboardingPage.DONE -> Unit
                else -> TextButton(onClick = { pageIndex-- }, modifier = Modifier.testTag("onboarding_back")) {
                    Text(stringResource(R.string.onboarding_back))
                }
            }
            Spacer(Modifier.weight(1f))
            if (page == OnboardingPage.DONE) {
                Button(onClick = onFinish, modifier = Modifier.height(48.dp).testTag("onboarding_done")) {
                    Text(stringResource(R.string.onboarding_done))
                }
            } else {
                Button(onClick = { pageIndex++ }, modifier = Modifier.height(48.dp).testTag("onboarding_next")) {
                    Text(
                        stringResource(
                            if (page == OnboardingPage.WELCOME) R.string.onboarding_get_started else R.string.onboarding_next
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun StepDots(current: Int, total: Int) {
    val description = stringResource(R.string.onboarding_step, current + 1, total)
    Row(
        modifier = Modifier.fillMaxWidth().semantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        repeat(total) { i ->
            Box(
                modifier = Modifier
                    .size(width = if (i == current) 24.dp else 8.dp, height = 8.dp)
                    .clip(CircleShape)
                    .background(
                        if (i <= current) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    )
            )
        }
    }
}

@Composable
private fun PageTitle(text: String) {
    Text(text, style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
}

@Composable
private fun ColumnScope.WelcomePage() {
    Image(
        painter = painterResource(R.drawable.img_empty_gallery),
        contentDescription = stringResource(R.string.cd_empty_gallery),
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxWidth().height(240.dp).clip(MaterialTheme.shapes.extraLarge)
    )
    PageTitle(stringResource(R.string.onboarding_welcome_title))
    Text(
        stringResource(R.string.onboarding_welcome_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun PhotosPage(uiState: FrameShiftUiState, onChooseFolder: () -> Unit, onPickPhotos: () -> Unit) {
    PageTitle(stringResource(R.string.onboarding_photos_title))
    Text(
        stringResource(R.string.onboarding_photos_body),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Button(
        onClick = onChooseFolder,
        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("onboarding_choose_folder")
    ) {
        Icon(Icons.Filled.FolderCopy, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.add_option_folder))
    }
    OutlinedButton(
        onClick = onPickPhotos,
        modifier = Modifier.fillMaxWidth().height(52.dp).testTag("onboarding_pick_photos")
    ) {
        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(stringResource(R.string.add_option_pick))
    }
    uiState.localImportProgressText?.let { progress ->
        Text(
            progress.asString(),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
    uiState.albums.forEach { album ->
        Row(
            modifier = Modifier.fillMaxWidth().testTag("onboarding_album_${album.id}"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Column(modifier = Modifier.weight(1f)) {
                Text(album.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    pluralStringResource(R.plurals.photo_count, album.photoCount, album.photoCount),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun LockChoice(
    mode: LockMode,
    selected: LockMode,
    onSelect: (LockMode) -> Unit,
    titleRes: Int,
    descRes: Int
) {
    ChoiceRow(
        title = stringResource(titleRes),
        subtitle = stringResource(descRes),
        selected = mode == selected,
        onClick = { onSelect(mode) },
        modifier = Modifier.testTag("onboarding_lock_${mode.name.lowercase()}")
    )
}
