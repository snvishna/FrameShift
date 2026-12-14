package io.github.snvishna.frameshift.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Smartphone
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.intervalText
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.preferences.SystemThemeMode
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.data.preferences.WallpaperTarget
import io.github.snvishna.frameshift.ui.FrameShiftUiState
import io.github.snvishna.frameshift.ui.KeepRunningCard
import io.github.snvishna.frameshift.ui.KeepRunningStatus
import io.github.snvishna.frameshift.ui.shouldShowKeepRunningCard
import io.github.snvishna.frameshift.ui.theme.TimerMonoFamily
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun StudioScreen(
    uiState: FrameShiftUiState,
    onToggleRotation: () -> Unit,
    onShuffleNow: () -> Unit,
    onNavigateToAlbums: () -> Unit,
    onNavigateToSchedule: () -> Unit,
    onQuickConnectGoogle: () -> Unit,
    onQuickLinkLocalFolder: () -> Unit,
    modifier: Modifier = Modifier,
    keepRunning: KeepRunningStatus? = null,
    onOpenBatterySettings: () -> Unit = {},
    onOpenPauseIfUnusedSettings: () -> Unit = {},
    onDismissKeepRunning: () -> Unit = {}
) {
    val settings = uiState.settings
    val activeAlbum = uiState.activeAlbum
    var previewLockScreen by rememberSaveable {
        mutableStateOf(settings.wallpaperTarget == WallpaperTarget.LOCK)
    }

    LaunchedEffect(settings.wallpaperTarget) {
        if (settings.wallpaperTarget == WallpaperTarget.LOCK) {
            previewLockScreen = true
        } else if (settings.wallpaperTarget == WallpaperTarget.HOME) {
            previewLockScreen = false
        }
    }

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(settings.isRotationEnabled, settings.nextRotationAtMillis) {
        while (settings.isRotationEnabled) {
            nowMillis = System.currentTimeMillis()
            delay(1_000L)
        }
    }

    val remainingSeconds = if (settings.isRotationEnabled && settings.nextRotationAtMillis > nowMillis) {
        ((settings.nextRotationAtMillis - nowMillis) / 1000L).coerceAtLeast(0L)
    } else {
        0L
    }

    val scrollState = rememberScrollState()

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
            StudioHeader(
                isRotationEnabled = settings.isRotationEnabled,
                hasActiveAlbum = activeAlbum != null && activeAlbum.photoCount > 0,
                remainingSeconds = remainingSeconds
            )

            val canRotate = activeAlbum != null && activeAlbum.photoCount > 0

            // First run: adding photos is the only useful action, so it comes first and the
            // rotation controls stay hidden until there is something to rotate.
            if (uiState.albums.isEmpty()) {
                EmptyGalleryWelcomeCard(
                    onPickPhotos = onQuickConnectGoogle,
                    onLinkLocalFolder = onQuickLinkLocalFolder
                )
            }

            LivePhoneStageCard(
                homePhoto = uiState.currentHomePhoto,
                lockPhoto = uiState.currentLockPhoto,
                activeAlbum = activeAlbum,
                wallpaperTarget = settings.wallpaperTarget,
                scaleMode = settings.scaleMode,
                systemThemeMode = settings.systemThemeMode,
                dimAmount = settings.dimAmount,
                isRotationEnabled = settings.isRotationEnabled,
                isRotatingNow = uiState.isRotatingNow,
                previewLockScreen = previewLockScreen,
                onSelectPreviewMode = { previewLockScreen = it },
                showControls = canRotate,
                onToggleRotation = onToggleRotation,
                onShuffleNow = onShuffleNow
            )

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
            }

            if (uiState.albums.isNotEmpty()) {
                QuickSummaryGrid(
                    activeAlbum = activeAlbum,
                    intervalLabel = intervalText(settings.intervalValue, settings.intervalUnit).asString(),
                    targetLabel = targetShortLabel(settings.wallpaperTarget),
                    totalShifts = settings.totalSwitchesCount,
                    scaleLabel = scaleShortLabel(settings.scaleMode),
                    themeLabel = themeShortLabel(settings.systemThemeMode),
                    onOpenAlbums = onNavigateToAlbums,
                    onOpenSchedule = onNavigateToSchedule
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun StudioHeader(
    isRotationEnabled: Boolean,
    hasActiveAlbum: Boolean,
    remainingSeconds: Long
) {
    val pulseTransition = rememberInfiniteTransition(label = "live_pulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column {
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = stringResource(R.string.studio_tagline),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        val badgeColor by animateColorAsState(
            targetValue = when {
                isRotationEnabled -> MaterialTheme.colorScheme.secondaryContainer
                hasActiveAlbum -> MaterialTheme.colorScheme.surfaceVariant
                else -> MaterialTheme.colorScheme.tertiaryContainer
            },
            label = "status_bg"
        )
        val badgeTextColor by animateColorAsState(
            targetValue = when {
                isRotationEnabled -> MaterialTheme.colorScheme.onSecondaryContainer
                hasActiveAlbum -> MaterialTheme.colorScheme.onSurfaceVariant
                else -> MaterialTheme.colorScheme.onTertiaryContainer
            },
            label = "status_fg"
        )

        Surface(
            color = badgeColor,
            shape = CircleShape,
            modifier = Modifier.testTag("studio_status_pill")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .alpha(if (isRotationEnabled) pulseAlpha else 0.7f)
                        .clip(CircleShape)
                        .background(
                            if (isRotationEnabled) MaterialTheme.colorScheme.secondary
                            else MaterialTheme.colorScheme.outline
                        )
                )
                Text(
                    text = when {
                        isRotationEnabled -> formatCountdown(remainingSeconds)
                        hasActiveAlbum -> stringResource(R.string.status_paused)
                        else -> stringResource(R.string.status_no_album)
                    },
                    style = if (isRotationEnabled) {
                        MaterialTheme.typography.labelSmall.copy(
                            fontFamily = TimerMonoFamily,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    } else {
                        MaterialTheme.typography.labelMedium
                    },
                    color = badgeTextColor
                )
            }
        }
    }
}

@Composable
private fun LivePhoneStageCard(
    homePhoto: PhotoEntity?,
    lockPhoto: PhotoEntity?,
    activeAlbum: AlbumWithCount?,
    wallpaperTarget: WallpaperTarget,
    scaleMode: WallpaperScaleMode,
    systemThemeMode: SystemThemeMode,
    dimAmount: Float,
    isRotationEnabled: Boolean,
    isRotatingNow: Boolean,
    previewLockScreen: Boolean,
    onSelectPreviewMode: (Boolean) -> Unit,
    showControls: Boolean,
    onToggleRotation: () -> Unit,
    onShuffleNow: () -> Unit
) {
    val isDark = isSystemInDarkTheme()
    val isCurrentTabUntouched = (!previewLockScreen && wallpaperTarget == WallpaperTarget.LOCK) ||
        (previewLockScreen && wallpaperTarget == WallpaperTarget.HOME)

    val displayedPhoto = if (previewLockScreen) lockPhoto else homePhoto
    val validFile = displayedPhoto?.localFilePath?.let { File(it) }?.takeIf { it.exists() }
    val fallbackCover = if (!isCurrentTabUntouched) {
        activeAlbum?.coverFilePath?.let { File(it) }?.takeIf { it.exists() }
    } else null
    val previewFile = if (isCurrentTabUntouched) null else (validFile ?: fallbackCover)

    val themeColorFilter = remember(systemThemeMode, isDark) {
        if (systemThemeMode == SystemThemeMode.ORIGINAL) {
            null
        } else {
            val m = ColorMatrix()
            if (isDark) {
                m.set(
                    ColorMatrix(
                        floatArrayOf(
                            0.84f, 0f, 0f, 0f, -6f,
                            0f, 0.84f, 0f, 0f, -6f,
                            0f, 0f, 0.86f, 0f, -6f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            } else {
                m.set(
                    ColorMatrix(
                        floatArrayOf(
                            1.04f, 0f, 0f, 0f, 8f,
                            0f, 1.04f, 0f, 0f, 8f,
                            0f, 0f, 1.04f, 0f, 8f,
                            0f, 0f, 0f, 1f, 0f
                        )
                    )
                )
            }
            ColorFilter.colorMatrix(m)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f),
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                PreviewModeChip(
                    label = stringResource(R.string.preview_home_tab),
                    icon = Icons.Filled.Home,
                    selected = !previewLockScreen,
                    onClick = { onSelectPreviewMode(false) },
                    modifier = Modifier.testTag("preview_mode_home")
                )
                PreviewModeChip(
                    label = stringResource(R.string.preview_lock_tab),
                    icon = Icons.Filled.Lock,
                    selected = previewLockScreen,
                    onClick = { onSelectPreviewMode(true) },
                    modifier = Modifier.testTag("preview_mode_lock")
                )
            }

            Box(
                modifier = Modifier
                    .width(214.dp)
                    .aspectRatio(9f / 17.5f)
                    .clip(RoundedCornerShape(34.dp))
                    .border(
                        width = 5.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(34.dp)
                    )
                    .background(if (isDark) Color(0xFF0A0C10) else Color(0xFFEBE7E0))
            ) {
                if (isCurrentTabUntouched) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (previewLockScreen) Icons.Filled.Lock else Icons.Filled.Home,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = if (previewLockScreen) {
                                    stringResource(R.string.studio_lock_untouched)
                                } else {
                                    stringResource(R.string.studio_home_untouched)
                                },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = if (previewLockScreen) {
                                    stringResource(R.string.studio_only_home_rotates)
                                } else {
                                    stringResource(R.string.studio_only_lock_rotates)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                } else {
                    AnimatedContent(
                        targetState = previewFile?.absolutePath ?: "placeholder",
                        label = "wallpaper_preview_transition",
                        modifier = Modifier.fillMaxSize()
                    ) { path ->
                        if (path == "placeholder") {
                            Image(
                                painter = painterResource(R.drawable.img_wallpaper_placeholder),
                                contentDescription = stringResource(R.string.cd_phone_preview),
                                contentScale = ContentScale.Crop,
                                colorFilter = themeColorFilter,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            val showAmbientFit = scaleMode == WallpaperScaleMode.FIT_BLUR ||
                                scaleMode == WallpaperScaleMode.FIT_SOLID ||
                                scaleMode == WallpaperScaleMode.SMART_FIT

                            Box(modifier = Modifier.fillMaxSize()) {
                                if (scaleMode == WallpaperScaleMode.FIT_BLUR || scaleMode == WallpaperScaleMode.SMART_FIT) {
                                    AsyncImage(
                                        model = File(path),
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .blur(18.dp)
                                            .alpha(0.65f)
                                    )
                                }
                                AsyncImage(
                                    model = File(path),
                                    contentDescription = stringResource(R.string.cd_phone_preview),
                                    contentScale = if (showAmbientFit) ContentScale.Fit else ContentScale.Crop,
                                    colorFilter = themeColorFilter,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }

                    if (systemThemeMode == SystemThemeMode.SYSTEM_ACCENT_HARMONY) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = if (isDark) 0.14f else 0.10f))
                        )
                    }

                    if (dimAmount > 0.01f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = dimAmount))
                        )
                    }

                    if (previewLockScreen) {
                        LockScreenOverlay(modifier = Modifier.fillMaxSize())
                    } else {
                        HomeScreenOverlay(modifier = Modifier.fillMaxSize())
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = 12.dp)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.85f))
                )
            }

            Text(
                text = when {
                    isCurrentTabUntouched -> stringResource(R.string.studio_protected_caption, targetShortLabel(wallpaperTarget))
                    displayedPhoto != null -> displayedPhoto.fileName
                    activeAlbum != null -> pluralStringResource(
                        R.plurals.studio_ready_to_shuffle,
                        activeAlbum.photoCount,
                        activeAlbum.name,
                        activeAlbum.photoCount
                    )
                    else -> stringResource(R.string.studio_preview_placeholder_caption)
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            if (showControls) Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = onToggleRotation,
                    modifier = Modifier
                        .weight(1.45f)
                        .height(54.dp)
                        .testTag("toggle_rotation_button"),
                    shape = MaterialTheme.shapes.large,
                    colors = if (isRotationEnabled) {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    } else {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    }
                ) {
                    Icon(
                        imageVector = if (isRotationEnabled) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isRotationEnabled) {
                            stringResource(R.string.action_pause_shuffle)
                        } else {
                            stringResource(R.string.action_start_shuffle)
                        },
                        style = MaterialTheme.typography.labelLarge
                    )
                }

                FilledTonalButton(
                    onClick = onShuffleNow,
                    enabled = !isRotatingNow,
                    modifier = Modifier
                        .weight(1f)
                        .height(54.dp)
                        .testTag("shuffle_now_button"),
                    shape = MaterialTheme.shapes.large,
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    if (isRotatingNow) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Shuffle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.action_shuffle_now),
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewModeChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(36.dp),
        shape = CircleShape,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(15.dp))
            Text(text = label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun LockScreenOverlay(modifier: Modifier = Modifier) {
    val timeText = remember {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    }
    val dateText = remember {
        SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date())
    }
    Box(modifier = modifier.padding(top = 42.dp, bottom = 18.dp)) {
        Column(
            modifier = Modifier.align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Filled.Lock,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.85f),
                modifier = Modifier.size(14.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = timeText,
                style = MaterialTheme.typography.displaySmall.copy(
                    fontFamily = TimerMonoFamily,
                    fontSize = 36.sp,
                    fontWeight = FontWeight.SemiBold
                ),
                color = Color.White
            )
            Text(
                text = dateText,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.88f)
            )
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .width(64.dp)
                .height(4.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.72f))
        )
    }
}

@Composable
private fun HomeScreenOverlay(modifier: Modifier = Modifier) {
    Box(modifier = modifier.padding(horizontal = 16.dp, vertical = 18.dp)) {
        Surface(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 24.dp),
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.28f)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier.size(11.dp)
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                    color = Color.White.copy(alpha = 0.92f)
                )
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color.Black.copy(alpha = 0.30f))
                .padding(horizontal = 12.dp, vertical = 9.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            repeat(4) {
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = 0.42f))
                )
            }
        }
    }
}

@Composable
private fun EmptyGalleryWelcomeCard(
    onPickPhotos: () -> Unit,
    onLinkLocalFolder: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(144.dp)
            ) {
                Image(
                    painter = painterResource(R.drawable.img_empty_gallery),
                    contentDescription = stringResource(R.string.cd_empty_gallery),
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, MaterialTheme.colorScheme.surface)
                            )
                        )
                )
            }

            Column(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = stringResource(R.string.empty_studio_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = stringResource(R.string.empty_studio_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onLinkLocalFolder,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("empty_link_local_button"),
                        shape = MaterialTheme.shapes.medium,
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderCopy,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.action_local_folder), maxLines = 1, style = MaterialTheme.typography.labelLarge)
                    }

                    OutlinedButton(
                        onClick = onPickPhotos,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("empty_connect_google_button"),
                        shape = MaterialTheme.shapes.medium,
                        contentPadding = PaddingValues(horizontal = 12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.add_option_pick), maxLines = 1, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickSummaryGrid(
    activeAlbum: AlbumWithCount?,
    intervalLabel: String,
    targetLabel: String,
    totalShifts: Int,
    scaleLabel: String,
    themeLabel: String,
    onOpenAlbums: () -> Unit,
    onOpenSchedule: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SummaryMetricCard(
                label = stringResource(R.string.label_active_album),
                value = activeAlbum?.name ?: stringResource(R.string.summary_no_album_selected),
                supporting = activeAlbum?.let {
                    val src = if (it.isLocalFolderSynced) {
                        stringResource(R.string.source_badge_auto_sync_folder)
                    } else {
                        stringResource(R.string.source_google_photos)
                    }
                    pluralStringResource(R.plurals.summary_album_photos_source, it.photoCount, it.photoCount, src)
                } ?: stringResource(R.string.summary_tap_to_choose),
                icon = Icons.Filled.PhotoLibrary,
                onClick = onOpenAlbums,
                modifier = Modifier
                    .weight(1f)
                    .testTag("summary_album_card")
            )
            SummaryMetricCard(
                label = stringResource(R.string.label_interval),
                value = intervalLabel,
                supporting = stringResource(R.string.summary_interval_supporting),
                icon = Icons.Filled.Schedule,
                onClick = onOpenSchedule,
                useMonoValue = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("summary_interval_card")
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SummaryMetricCard(
                label = stringResource(R.string.label_target_screen),
                value = targetLabel,
                supporting = stringResource(R.string.summary_scale_theme, scaleLabel, themeLabel),
                icon = Icons.Filled.Smartphone,
                onClick = onOpenSchedule,
                modifier = Modifier
                    .weight(1f)
                    .testTag("summary_target_card")
            )
            SummaryMetricCard(
                label = stringResource(R.string.label_total_shifts),
                value = totalShifts.toString(),
                supporting = stringResource(R.string.summary_shifts_supporting),
                icon = Icons.Filled.Shuffle,
                onClick = onOpenSchedule,
                useMonoValue = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("summary_shifts_card")
            )
        }
    }
}

@Composable
private fun SummaryMetricCard(
    label: String,
    value: String,
    supporting: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    useMonoValue: Boolean = false
) {
    Card(
        modifier = modifier.clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = value,
                style = if (useMonoValue) {
                    MaterialTheme.typography.titleLarge.copy(fontFamily = TimerMonoFamily)
                } else {
                    MaterialTheme.typography.titleMedium
                },
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun targetShortLabel(target: WallpaperTarget): String = stringResource(
    when (target) {
        WallpaperTarget.HOME -> R.string.target_short_home
        WallpaperTarget.LOCK -> R.string.target_short_lock
        WallpaperTarget.BOTH -> R.string.target_short_both
        WallpaperTarget.INDEPENDENT_BOTH -> R.string.target_short_independent
    }
)

@Composable
private fun scaleShortLabel(mode: WallpaperScaleMode): String = stringResource(
    when (mode) {
        WallpaperScaleMode.SMART_FIT -> R.string.scale_short_smart_fit
        WallpaperScaleMode.FILL_CROP -> R.string.scale_short_fill_crop
        WallpaperScaleMode.FIT_BLUR -> R.string.scale_short_fit_blur
        WallpaperScaleMode.FIT_SOLID -> R.string.scale_short_fit_solid
    }
)

@Composable
private fun themeShortLabel(mode: SystemThemeMode): String = stringResource(
    when (mode) {
        SystemThemeMode.ADAPT_SYSTEM -> R.string.theme_short_adapt_system
        SystemThemeMode.SYSTEM_ACCENT_HARMONY -> R.string.theme_short_accent_harmony
        SystemThemeMode.ORIGINAL -> R.string.theme_short_original
    }
)

private fun formatCountdown(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val secs = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", minutes, secs)
    }
}
