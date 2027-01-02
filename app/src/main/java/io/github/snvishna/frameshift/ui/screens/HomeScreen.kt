package io.github.snvishna.frameshift.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.photos.pixelLocation
import io.github.snvishna.frameshift.data.preferences.LockMode
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.data.preferences.Screen
import io.github.snvishna.frameshift.intervalText
import io.github.snvishna.frameshift.ui.FrameShiftUiState
import io.github.snvishna.frameshift.ui.KeepRunningCard
import io.github.snvishna.frameshift.ui.KeepRunningStatus
import io.github.snvishna.frameshift.ui.ReviewCard
import io.github.snvishna.frameshift.ui.components.PhonePreview
import io.github.snvishna.frameshift.ui.shouldShowKeepRunningCard
import kotlinx.coroutines.delay
import java.util.Locale

/**
 * The main screen: the home and lock screens side by side, each opening its own settings, with
 * one control to pause or resume. Albums and general settings sit in the top bar.
 */
@Composable
fun HomeScreen(
    uiState: FrameShiftUiState,
    onToggleRotation: () -> Unit,
    onChangeNow: (Screen) -> Unit,
    onOpenScreen: (Screen) -> Unit,
    onOpenAlbums: () -> Unit,
    onOpenSettings: () -> Unit,
    onPickPhotos: () -> Unit,
    onChooseFolder: () -> Unit,
    modifier: Modifier = Modifier,
    keepRunning: KeepRunningStatus? = null,
    onOpenBatterySettings: () -> Unit = {},
    onOpenPauseIfUnusedSettings: () -> Unit = {},
    onDismissKeepRunning: () -> Unit = {},
    askForReview: Boolean = false,
    onReview: () -> Unit = {},
    onDismissReview: () -> Unit = {},
    onToggleFavorite: (PhotoEntity) -> Unit = {},
    onShowPrevious: (Screen) -> Unit = {}
) {
    val settings = uiState.settings

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(settings.isRotationEnabled) {
        while (settings.isRotationEnabled) {
            nowMillis = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(R.drawable.ic_brand_mark),
                    contentDescription = null,
                    modifier = Modifier.size(32.dp)
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f).padding(start = 10.dp)
                )
                IconButton(onClick = onOpenAlbums, modifier = Modifier.testTag("open_albums")) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = stringResource(R.string.albums_title))
                }
                IconButton(onClick = onOpenSettings, modifier = Modifier.testTag("open_settings")) {
                    Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                }
            }

            if (uiState.albums.isEmpty()) {
                WelcomeCard(onPickPhotos = onPickPhotos, onChooseFolder = onChooseFolder)
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Screen.entries.forEach { screen ->
                        ScreenCard(
                            screen = screen,
                            uiState = uiState,
                            nowMillis = nowMillis,
                            onOpen = { onOpenScreen(screen) },
                            onChangeNow = { onChangeNow(screen) },
                            onShowPrevious = { onShowPrevious(screen) },
                            onToggleFavorite = onToggleFavorite,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                PlayPauseButton(
                    isRotationEnabled = settings.isRotationEnabled,
                    enabled = settings.hasSomethingToRotate,
                    onClick = onToggleRotation
                )
            }

            // Asked once the wallpaper has started changing, when the reason is obvious, and
            // only while at least one of the two settings still needs attention.
            if (keepRunning != null && shouldShowKeepRunningCard(settings, keepRunning)) {
                KeepRunningCard(
                    status = keepRunning,
                    onOpenBatterySettings = onOpenBatterySettings,
                    onOpenPauseIfUnusedSettings = onOpenPauseIfUnusedSettings,
                    onDismiss = onDismissKeepRunning,
                    modifier = Modifier.testTag("keep_running_card")
                )
            } else if (askForReview) {
                // Never next to the card above: one request at a time.
                ReviewCard(onReview = onReview, onDismiss = onDismissReview, modifier = Modifier.testTag("review_card"))
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

/** "Family", or "Family + 2 more" when a screen mixes several albums. */
private fun albumNames(ids: List<Long>, albumsById: Map<Long, AlbumWithCount>): AlbumLabel? {
    val names = ids.mapNotNull { albumsById[it]?.name }
    return names.firstOrNull()?.let { AlbumLabel(it, names.size - 1) }
}

/** The first album's name and how many more albums the screen mixes in. */
private data class AlbumLabel(val first: String, val more: Int)

/** What a screen card shows, worked out from the settings. */
private data class ScreenCardModel(
    val title: Int,
    val photoPath: String?,
    val untouched: Boolean,
    val followsHome: Boolean,
    val scheduled: Boolean,
    val albumName: AlbumLabel?,
    val intervalValue: Int,
    val nextAtMillis: Long
)

private fun cardModel(screen: Screen, state: FrameShiftUiState): ScreenCardModel {
    val s: RotationSettings = state.settings
    val albumsById = state.albums.associateBy { it.id }
    return when (screen) {
        Screen.HOME -> ScreenCardModel(
            title = R.string.album_used_on_home,
            photoPath = state.currentHomePhoto?.pixelLocation ?: albumsById[s.activeAlbumId]?.coverFilePath,
            untouched = !s.homeEnabled,
            followsHome = false,
            scheduled = Screen.HOME in s.scheduledScreens,
            albumName = albumNames(s.homeAlbumIds, albumsById),
            intervalValue = s.intervalValue,
            nextAtMillis = s.nextRotationAtMillis
        )
        Screen.LOCK -> {
            val followsHome = s.lockMode == LockMode.SAME_AS_HOME
            val albumIds = if (followsHome) s.homeAlbumIds else s.lockAlbumIds
            val albumId = albumIds.firstOrNull()
            ScreenCardModel(
                title = R.string.album_used_on_lock,
                photoPath = state.currentLockPhoto?.pixelLocation
                    ?: (if (followsHome) state.currentHomePhoto?.pixelLocation else null)
                    ?: albumsById[albumId]?.coverFilePath,
                untouched = s.lockMode == LockMode.OFF,
                followsHome = followsHome,
                scheduled = Screen.LOCK in s.scheduledScreens,
                albumName = albumNames(albumIds, albumsById),
                intervalValue = s.lockIntervalValue,
                nextAtMillis = s.lockNextRotationAtMillis
            )
        }
    }
}

@Composable
private fun ScreenCard(
    screen: Screen,
    uiState: FrameShiftUiState,
    nowMillis: Long,
    onOpen: () -> Unit,
    onChangeNow: () -> Unit,
    onShowPrevious: () -> Unit,
    onToggleFavorite: (PhotoEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val settings = uiState.settings
    // The photo on this screen now, which the star keeps from being removed to make room.
    val shownPhoto = when (screen) {
        Screen.HOME -> uiState.currentHomePhoto.takeIf { settings.homeEnabled }
        Screen.LOCK -> when (settings.lockMode) {
            LockMode.OFF -> null
            LockMode.SAME_AS_HOME -> uiState.currentLockPhoto ?: uiState.currentHomePhoto
            else -> uiState.currentLockPhoto
        }
    }
    val model = cardModel(screen, uiState)
    val config = if (model.followsHome) settings.home else settings.screen(screen)
    val tag = screen.name.lowercase()

    Card(
        onClick = onOpen,
        modifier = modifier.testTag("screen_card_$tag"),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (screen == Screen.HOME) Icons.Filled.Home else Icons.Filled.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = stringResource(model.title),
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (shownPhoto != null) {
                    FavoriteToggle(
                        starred = shownPhoto.isFavorite,
                        onToggle = { onToggleFavorite(shownPhoto) },
                        onImage = false,
                        modifier = Modifier.size(32.dp).testTag("keep_photo_$tag")
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            PhonePreview(
                photoPath = model.photoPath,
                isLockScreen = screen == Screen.LOCK,
                scaleMode = config.scaleMode,
                systemThemeMode = settings.systemThemeMode,
                dimAmount = config.dimAmount,
                fillAmount = config.fillAmount,
                untouchedLabel = if (model.untouched) stringResource(R.string.screen_not_changed) else null
            )

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = when {
                        model.untouched -> stringResource(R.string.screen_off_short)
                        model.followsHome -> stringResource(R.string.lock_same_as_home)
                        else -> model.albumName?.let { label ->
                            if (label.more == 0) {
                                label.first
                            } else {
                                pluralStringResource(R.plurals.album_names_more, label.more, label.first, label.more)
                            }
                        } ?: stringResource(R.string.screen_choose_photos)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = statusLine(model, config.intervalUnit, settings.isRotationEnabled, nowMillis),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.testTag("screen_status_$tag")
                )
            }

            if (model.scheduled) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = onShowPrevious,
                        enabled = !uiState.isRotatingNow && config.pastPhotoIds.isNotEmpty(),
                        modifier = Modifier.testTag("show_previous_$tag")
                    ) {
                        Icon(
                            Icons.Filled.SkipPrevious,
                            contentDescription = stringResource(R.string.cd_previous_photo),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    FilledTonalButton(
                        onClick = onChangeNow,
                        enabled = !uiState.isRotatingNow,
                        modifier = Modifier.weight(1f).testTag("change_now_$tag"),
                        contentPadding = PaddingValues(horizontal = 8.dp)
                    ) {
                        if (uiState.isRotatingNow) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.SkipNext, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.action_next_photo), maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun statusLine(
    model: ScreenCardModel,
    unit: io.github.snvishna.frameshift.data.preferences.IntervalUnit,
    isRotationEnabled: Boolean,
    nowMillis: Long
): String {
    if (model.untouched) return stringResource(R.string.screen_not_changed_short)
    if (model.followsHome) return stringResource(R.string.lock_same_as_home_status)
    if (!model.scheduled) return stringResource(R.string.screen_choose_photos_status)
    val every = stringResource(R.string.every_interval, intervalText(model.intervalValue, unit).asString())
    if (!isRotationEnabled) return stringResource(R.string.screen_status_paused, every)
    val remaining = ((model.nextAtMillis - nowMillis) / 1000L).coerceAtLeast(0L)
    return if (model.nextAtMillis > 0L) stringResource(R.string.screen_status_next_in, formatCountdown(remaining)) else every
}

@Composable
private fun PlayPauseButton(isRotationEnabled: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled || isRotationEnabled,
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .testTag("toggle_rotation_button"),
        shape = MaterialTheme.shapes.large,
        colors = if (isRotationEnabled) {
            ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
            )
        } else {
            ButtonDefaults.buttonColors()
        }
    ) {
        Icon(
            imageVector = if (isRotationEnabled) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            contentDescription = null
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = stringResource(if (isRotationEnabled) R.string.action_pause_shuffle else R.string.action_start_shuffle),
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun WelcomeCard(onPickPhotos: () -> Unit, onChooseFolder: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Box(modifier = Modifier.fillMaxWidth().height(150.dp)) {
            Image(
                painter = painterResource(R.drawable.img_empty_gallery),
                contentDescription = stringResource(R.string.cd_empty_gallery),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, MaterialTheme.colorScheme.surface)))
            )
        }
        Column(
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(stringResource(R.string.empty_studio_title), style = MaterialTheme.typography.headlineSmall)
            Text(
                stringResource(R.string.empty_studio_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(
                onClick = onChooseFolder,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("empty_link_local_button")
            ) {
                Icon(Icons.Filled.FolderCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.add_option_folder))
            }
            OutlinedButton(
                onClick = onPickPhotos,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("empty_pick_photos_button")
            ) {
                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.add_option_pick))
            }
        }
    }
}

internal fun formatCountdown(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return when {
        hours >= 24 -> String.format(Locale.getDefault(), "%dd %dh", hours / 24, hours % 24)
        hours > 0 -> String.format(Locale.US, "%d:%02d:%02d", hours, minutes, secs)
        else -> String.format(Locale.US, "%d:%02d", minutes, secs)
    }
}

