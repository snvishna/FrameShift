package io.github.snvishna.frameshift.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.preferences.IntervalUnit
import io.github.snvishna.frameshift.data.preferences.LockMode
import io.github.snvishna.frameshift.data.preferences.Screen
import io.github.snvishna.frameshift.data.preferences.WallpaperScaleMode
import io.github.snvishna.frameshift.ui.FrameShiftUiState
import io.github.snvishna.frameshift.ui.components.BackTitleBar
import io.github.snvishna.frameshift.ui.components.ChoiceRow
import io.github.snvishna.frameshift.ui.components.DimSlider
import io.github.snvishna.frameshift.ui.components.FillSlider
import io.github.snvishna.frameshift.ui.components.IntervalPicker
import io.github.snvishna.frameshift.ui.components.PhonePreview
import io.github.snvishna.frameshift.ui.components.ScaleModeChooser
import io.github.snvishna.frameshift.ui.components.SettingsSection
import io.github.snvishna.frameshift.ui.components.SettingsToggleRow
import java.io.File

/** Everything about one screen: whether FrameShift changes it, which photos, how often, fit and dim. */
@Composable
fun ScreenSettingsScreen(
    screen: Screen,
    uiState: FrameShiftUiState,
    onBack: () -> Unit,
    onSetHomeEnabled: (Boolean) -> Unit,
    onSetLockMode: (LockMode) -> Unit,
    onSelectAlbum: (Long) -> Unit,
    onSetInterval: (Int, IntervalUnit) -> Unit,
    onSetScaleMode: (WallpaperScaleMode) -> Unit,
    onSetDimAmount: (Float) -> Unit,
    onAddPhotos: () -> Unit,
    onManageAlbums: () -> Unit,
    modifier: Modifier = Modifier,
    onSetFillAmount: (Float) -> Unit = {}
) {
    val settings = uiState.settings
    val config = settings.screen(screen)
    val ownSettings = when (screen) {
        Screen.HOME -> settings.homeEnabled
        Screen.LOCK -> settings.lockMode == LockMode.OWN
    }
    val currentPhoto = if (screen == Screen.HOME) uiState.currentHomePhoto else uiState.currentLockPhoto
    val previewConfig = if (screen == Screen.LOCK && settings.lockMode == LockMode.SAME_AS_HOME) settings.home else config
    val untouched = (screen == Screen.HOME && !settings.homeEnabled) || (screen == Screen.LOCK && settings.lockMode == LockMode.OFF)

    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
      Column(modifier = Modifier.fillMaxWidth().widthIn(max = 680.dp)) {
        // The title and preview stay in place, so fit, zoom and dimming changes show while scrolling.
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BackTitleBar(
                title = stringResource(if (screen == Screen.HOME) R.string.screen_home else R.string.screen_lock),
                onBack = onBack
            )

            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                PhonePreview(
                    photoPath = currentPhoto?.localFilePath
                        ?: uiState.albums.firstOrNull { it.id == (previewConfig.albumId ?: settings.activeAlbumId) }?.coverFilePath,
                    isLockScreen = screen == Screen.LOCK,
                    scaleMode = previewConfig.scaleMode,
                    systemThemeMode = settings.systemThemeMode,
                    dimAmount = previewConfig.dimAmount,
                    fillAmount = previewConfig.fillAmount,
                    untouchedLabel = if (untouched) stringResource(R.string.screen_not_changed) else null,
                    modifier = Modifier.width(120.dp)
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            when (screen) {
                Screen.HOME -> SettingsSection(title = stringResource(R.string.section_screen_show)) {
                    SettingsToggleRow(
                        icon = Icons.Filled.Home,
                        title = stringResource(R.string.home_change_toggle),
                        subtitle = stringResource(R.string.home_change_toggle_desc),
                        checked = settings.homeEnabled,
                        onCheckedChange = onSetHomeEnabled,
                        testTag = "home_enabled_switch"
                    )
                }
                Screen.LOCK -> SettingsSection(title = stringResource(R.string.section_screen_show)) {
                    listOf(
                        Triple(LockMode.SAME_AS_HOME, R.string.lock_same_as_home, R.string.lock_same_as_home_desc),
                        Triple(LockMode.OWN, R.string.lock_own, R.string.lock_own_desc),
                        Triple(LockMode.OFF, R.string.lock_off, R.string.lock_off_desc)
                    ).forEach { (mode, title, desc) ->
                        ChoiceRow(
                            title = stringResource(title),
                            subtitle = stringResource(desc),
                            selected = settings.lockMode == mode,
                            onClick = { onSetLockMode(mode) },
                            modifier = Modifier.testTag("lock_mode_${mode.name.lowercase()}")
                        )
                    }
                }
            }

            if (ownSettings) {
                SettingsSection(title = stringResource(R.string.section_photos)) {
                    uiState.albums.forEach { album ->
                        ChoiceRow(
                            title = album.name,
                            subtitle = pluralStringResource(R.plurals.photo_count, album.photoCount, album.photoCount),
                            selected = config.albumId == album.id,
                            onClick = { onSelectAlbum(album.id) },
                            modifier = Modifier.testTag("choose_album_${album.id}"),
                            leading = { AlbumThumb(album) }
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TextButton(onClick = onAddPhotos, modifier = Modifier.testTag("screen_add_photos")) {
                            Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_add_photos_cta))
                        }
                        TextButton(onClick = onManageAlbums, modifier = Modifier.testTag("screen_manage_albums")) {
                            Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.action_manage_albums))
                        }
                    }
                }

                SettingsSection(title = stringResource(R.string.section_frequency)) {
                    IntervalPicker(
                        value = config.intervalValue,
                        unit = config.intervalUnit,
                        onChange = onSetInterval
                    )
                }

                SettingsSection(title = stringResource(R.string.section_framing)) {
                    ScaleModeChooser(selected = config.scaleMode, onSelect = onSetScaleMode)
                    if (config.scaleMode != WallpaperScaleMode.FILL_CROP) {
                        FillSlider(value = config.fillAmount, onChange = onSetFillAmount)
                    }
                }

                SettingsSection(title = stringResource(R.string.label_scrim_dim)) {
                    DimSlider(value = config.dimAmount, onChange = onSetDimAmount)
                }
            }

            Spacer(Modifier.height(8.dp))
        }
      }
    }
}

@Composable
private fun AlbumThumb(album: AlbumWithCount) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.size(44.dp)
    ) {
        val cover = album.coverFilePath?.let { File(it) }?.takeIf { it.exists() }
        if (cover != null) {
            AsyncImage(
                model = cover,
                contentDescription = stringResource(R.string.cd_album_cover),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp))
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
