package io.github.snvishna.frameshift.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudQueue
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.local.AlbumSourceType
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.repository.PickerSessionProgress
import io.github.snvishna.frameshift.ui.FrameShiftUiState
import java.io.File

private enum class AlbumSourceTab {
    LOCAL_PHONE,
    ONLINE_GOOGLE
}

@Composable
fun AlbumsScreen(
    uiState: FrameShiftUiState,
    onConnectGooglePhotosApi: (albumName: String, existingAlbumId: Long?) -> Unit,
    onOpenSystemPhotoPicker: (albumName: String, existingAlbumId: Long?) -> Unit,
    onLinkLocalFolder: (customAlbumName: String?, existingAlbumId: Long?) -> Unit,
    onSyncLocalFolder: (albumId: Long) -> Unit,
    onSetActiveAlbum: (albumId: Long) -> Unit,
    onOpenAlbumDetail: (albumId: Long) -> Unit,
    onDeleteAlbum: (albumId: Long) -> Unit,
    onCancelGoogleSession: () -> Unit,
    onDismissGoogleStatus: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSourceTab by rememberSaveable { mutableStateOf(AlbumSourceTab.LOCAL_PHONE) }
    var nameDialogMode by remember { mutableStateOf<String?>(null) }
    var albumNameInput by remember { mutableStateOf("") }
    var albumToDelete by remember { mutableStateOf<AlbumWithCount?>(null) }
    val defaultGoogleAlbumName = stringResource(R.string.default_album_name_google_photos)
    val defaultSelectionAlbumName = stringResource(R.string.default_album_name_google_selection)

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 680.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = stringResource(R.string.albums_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = stringResource(R.string.albums_header_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item {
                SourceConnectCard(
                    selectedTab = selectedSourceTab,
                    autoSyncEnabled = uiState.settings.autoSyncLocalFolders,
                    onSelectTab = { selectedSourceTab = it },
                    onStartGoogleApi = {
                        albumNameInput = defaultGoogleAlbumName
                        nameDialogMode = "google_api"
                    },
                    onStartCloudPhotoPicker = {
                        albumNameInput = defaultSelectionAlbumName
                        nameDialogMode = "system_picker"
                    },
                    onStartLocalFolderLink = {
                        albumNameInput = ""
                        nameDialogMode = "local_folder"
                    }
                )
            }

            if (uiState.pickerProgress !is PickerSessionProgress.Idle) {
                item {
                    PickerProgressCard(
                        progress = uiState.pickerProgress,
                        onCancel = onCancelGoogleSession,
                        onDismiss = onDismissGoogleStatus
                    )
                }
            }

            if (uiState.isImportingLocal) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = uiState.localImportProgressText?.asString()
                                    ?: stringResource(R.string.albums_syncing_album),
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }

            if (uiState.albums.isNotEmpty()) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = stringResource(R.string.albums_connected_count, uiState.albums.size),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = stringResource(R.string.albums_tap_to_inspect),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                items(uiState.albums, key = { it.id }) { album ->
                    val isActive = uiState.settings.activeAlbumId == album.id
                    val isSyncing = uiState.syncingAlbumId == album.id
                    AlbumListCard(
                        album = album,
                        isActive = isActive,
                        isSyncing = isSyncing,
                        autoSyncEnabled = uiState.settings.autoSyncLocalFolders,
                        onOpen = { onOpenAlbumDetail(album.id) },
                        onSetActive = { onSetActiveAlbum(album.id) },
                        onSyncOrAdd = {
                            when {
                                album.isLocalFolderSynced -> onSyncLocalFolder(album.id)
                                album.isOnlineGoogleAlbum -> onConnectGooglePhotosApi(album.name, album.id)
                                else -> onOpenSystemPhotoPicker(album.name, album.id)
                            }
                        },
                        onUpgradeToAutoSyncFolder = {
                            onLinkLocalFolder(album.name, album.id)
                        },
                        onDelete = { albumToDelete = album }
                    )
                }
            } else {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Collections,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                            Text(
                                text = stringResource(R.string.albums_empty_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.albums_empty_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (nameDialogMode != null) {
        val isLocalFolder = nameDialogMode == "local_folder"
        AlertDialog(
            onDismissRequest = { nameDialogMode = null },
            title = {
                Text(
                    text = if (isLocalFolder) stringResource(R.string.action_link_auto_sync_folder) else stringResource(R.string.dialog_album_name_title)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (isLocalFolder) {
                            stringResource(R.string.dialog_local_folder_name_body)
                        } else {
                            stringResource(R.string.dialog_album_name_body)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = albumNameInput,
                        onValueChange = { albumNameInput = it },
                        singleLine = true,
                        placeholder = {
                            Text(
                                if (isLocalFolder) stringResource(R.string.dialog_local_folder_name_hint)
                                else stringResource(R.string.dialog_album_name_hint)
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("album_name_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val mode = nameDialogMode
                        val label = albumNameInput.trim()
                        nameDialogMode = null
                        when (mode) {
                            "google_api" -> onConnectGooglePhotosApi(label.ifBlank { defaultGoogleAlbumName }, null)
                            "system_picker" -> onOpenSystemPhotoPicker(label.ifBlank { defaultGoogleAlbumName }, null)
                            "local_folder" -> onLinkLocalFolder(label.ifBlank { null }, null)
                        }
                    },
                    modifier = Modifier.testTag("confirm_album_name_button")
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { nameDialogMode = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    albumToDelete?.let { album ->
        AlertDialog(
            onDismissRequest = { albumToDelete = null },
            title = { Text(stringResource(R.string.dialog_delete_album_title, album.name)) },
            text = {
                Text(stringResource(R.string.dialog_delete_album_body))
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteAlbum(album.id)
                        albumToDelete = null
                    },
                    modifier = Modifier.testTag("confirm_delete_album_button")
                ) {
                    Text(stringResource(R.string.action_delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { albumToDelete = null }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

@Composable
private fun SourceConnectCard(
    selectedTab: AlbumSourceTab,
    autoSyncEnabled: Boolean,
    onSelectTab: (AlbumSourceTab) -> Unit,
    onStartGoogleApi: () -> Unit,
    onStartCloudPhotoPicker: () -> Unit,
    onStartLocalFolderLink: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.large)
                    .background(MaterialTheme.colorScheme.surfaceVariant)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                SourceTabButton(
                    label = stringResource(R.string.source_tab_local_folder),
                    icon = Icons.Filled.FolderCopy,
                    selected = selectedTab == AlbumSourceTab.LOCAL_PHONE,
                    onClick = { onSelectTab(AlbumSourceTab.LOCAL_PHONE) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("source_tab_local")
                )
                SourceTabButton(
                    label = stringResource(R.string.source_google_photos),
                    icon = Icons.Filled.CloudQueue,
                    selected = selectedTab == AlbumSourceTab.ONLINE_GOOGLE,
                    onClick = { onSelectTab(AlbumSourceTab.ONLINE_GOOGLE) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("source_tab_google")
                )
            }

            if (selectedTab == AlbumSourceTab.LOCAL_PHONE) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = if (autoSyncEnabled) {
                            stringResource(R.string.source_local_body_auto_sync)
                        } else {
                            stringResource(R.string.source_local_body_manual)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = onStartLocalFolderLink,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("link_local_folder_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderCopy,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_link_auto_sync_folder),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    OutlinedButton(
                        onClick = onStartCloudPhotoPicker,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("pick_local_photos_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_pick_photos_manually),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = stringResource(R.string.source_google_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = onStartCloudPhotoPicker,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("connect_system_google_picker_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddPhotoAlternate,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_browse_google_photos),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    OutlinedButton(
                        onClick = onStartGoogleApi,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("connect_google_photos_api_button"),
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CloudSync,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.action_cloud_picker_api),
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceTabButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(44.dp),
        shape = MaterialTheme.shapes.medium,
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun PickerProgressCard(
    progress: PickerSessionProgress,
    onCancel: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            when (progress) {
                is PickerSessionProgress.CreatingSession -> {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                        Text(stringResource(R.string.picker_connecting), style = MaterialTheme.typography.titleSmall)
                    }
                }
                is PickerSessionProgress.AwaitingUserSelection -> {
                    Text(
                        text = stringResource(R.string.picker_waiting_title),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = stringResource(R.string.picker_waiting_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    TextButton(onClick = onCancel) {
                        Text(stringResource(R.string.action_cancel_session))
                    }
                }
                is PickerSessionProgress.DownloadingPhotos -> {
                    Text(
                        text = pluralStringResource(
                            R.plurals.picker_downloading_progress,
                            progress.total,
                            progress.completed,
                            progress.total
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    val fraction = if (progress.total > 0) progress.completed.toFloat() / progress.total else 0f
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                is PickerSessionProgress.Completed -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.picker_synced_count,
                                progress.importedCount,
                                progress.importedCount
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_done)) }
                    }
                }
                is PickerSessionProgress.Failed -> {
                    Text(
                        text = progress.message.asString(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_dismiss)) }
                }
                PickerSessionProgress.Idle -> Unit
            }
        }
    }
}

@Composable
private fun AlbumListCard(
    album: AlbumWithCount,
    isActive: Boolean,
    isSyncing: Boolean,
    autoSyncEnabled: Boolean,
    onOpen: () -> Unit,
    onSetActive: () -> Unit,
    onSyncOrAdd: () -> Unit,
    onUpgradeToAutoSyncFolder: () -> Unit,
    onDelete: () -> Unit
) {
    val sourceBadge = when {
        album.isLocalFolderSynced && autoSyncEnabled -> stringResource(R.string.source_badge_auto_sync_folder)
        album.isLocalFolderSynced -> stringResource(R.string.source_badge_linked_folder)
        album.sourceType == AlbumSourceType.GOOGLE_PHOTOS_API.name -> stringResource(R.string.source_badge_google_photos_api)
        else -> stringResource(R.string.source_badge_manual_selection)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .testTag("album_card_${album.id}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    val coverFile = album.coverFilePath?.let { File(it) }?.takeIf { it.exists() }
                    if (coverFile != null) {
                        AsyncImage(
                            model = coverFile,
                            contentDescription = stringResource(R.string.cd_album_cover),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = if (album.isLocalFolderSynced) Icons.Filled.FolderCopy else Icons.Filled.CloudQueue,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = album.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isActive) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = stringResource(R.string.label_active_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Text(
                        text = pluralStringResource(R.plurals.photo_count, album.photoCount, album.photoCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Surface(
                        shape = CircleShape,
                        color = if (album.isLocalFolderSynced && autoSyncEnabled) {
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (album.isLocalFolderSynced) Icons.Filled.Sync else Icons.Filled.CloudQueue,
                                contentDescription = null,
                                tint = if (album.isLocalFolderSynced && autoSyncEnabled) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = sourceBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.testTag("delete_album_${album.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = stringResource(R.string.action_delete_album),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            val showUseButton = !isActive
            val showLinkButton = !album.isLocalFolderSynced && !album.isOnlineGoogleAlbum
            val useButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                Button(
                    onClick = onSetActive,
                    modifier = buttonModifier
                        .height(44.dp)
                        .testTag("use_album_${album.id}"),
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.action_set_active), maxLines = 1)
                }
            }
            val syncButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                FilledTonalButton(
                    onClick = onSyncOrAdd,
                    enabled = !isSyncing,
                    modifier = buttonModifier
                        .height(44.dp)
                        .testTag("sync_album_${album.id}"),
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(horizontal = 12.dp)
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = if (album.isLocalFolderSynced) Icons.Filled.Sync else Icons.Filled.AddPhotoAlternate,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = when {
                            isSyncing -> stringResource(R.string.action_syncing)
                            album.isLocalFolderSynced -> stringResource(R.string.action_sync_now)
                            album.isOnlineGoogleAlbum -> stringResource(R.string.action_sync_google)
                            else -> stringResource(R.string.action_add_photos)
                        },
                        maxLines = 1
                    )
                }
            }
            val linkButton: @Composable (Modifier) -> Unit = { buttonModifier ->
                OutlinedButton(
                    onClick = onUpgradeToAutoSyncFolder,
                    modifier = buttonModifier
                        .height(44.dp)
                        .testTag("link_folder_album_${album.id}"),
                    shape = MaterialTheme.shapes.medium,
                    contentPadding = PaddingValues(horizontal = 10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Link,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(stringResource(R.string.action_auto_sync), maxLines = 1)
                }
            }

            // Three equal-width buttons truncate their labels on typical phone widths, so the primary
            // "Use for Shuffle" action gets its own row when all three are shown.
            if (showUseButton && showLinkButton) {
                useButton(Modifier.fillMaxWidth())
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (showUseButton && !showLinkButton) useButton(Modifier.weight(1f))
                syncButton(Modifier.weight(1f))
                if (showLinkButton) linkButton(Modifier.weight(1f))
            }
        }
    }
}
