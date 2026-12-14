package io.github.snvishna.frameshift.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.filled.Lightbulb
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
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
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
    var showAddSheet by rememberSaveable { mutableStateOf(false) }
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
                Button(
                    onClick = { showAddSheet = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("add_photos_button"),
                    shape = MaterialTheme.shapes.medium
                ) {
                    Icon(imageVector = Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(text = stringResource(R.string.action_add_photos_cta), style = MaterialTheme.typography.labelLarge)
                }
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
                        onViewPhotos = { onOpenAlbumDetail(album.id) },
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

    if (showAddSheet) {
        AddPhotosSheet(
            onDismiss = { showAddSheet = false },
            onChooseFolder = {
                showAddSheet = false
                onLinkLocalFolder(null, null)
            },
            onPickPhotos = {
                showAddSheet = false
                onOpenSystemPhotoPicker(defaultSelectionAlbumName, null)
            },
            onGooglePhotosAlbums = {
                showAddSheet = false
                onConnectGooglePhotosApi(defaultGoogleAlbumName, null)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddPhotosSheet(
    onDismiss: () -> Unit,
    onChooseFolder: () -> Unit,
    onPickPhotos: () -> Unit,
    onGooglePhotosAlbums: () -> Unit
) {
    // Open fully: the album tip sits below the options and must not hide under a half-open sheet.
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.add_sheet_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            AddPhotosOption(
                icon = Icons.Filled.FolderCopy,
                title = stringResource(R.string.add_option_folder),
                description = stringResource(R.string.add_option_folder_desc),
                emphasized = true,
                onClick = onChooseFolder,
                testTag = "add_option_folder"
            )
            AddPhotosOption(
                icon = Icons.Filled.PhotoLibrary,
                title = stringResource(R.string.add_option_pick),
                description = stringResource(R.string.add_option_pick_desc),
                emphasized = false,
                onClick = onPickPhotos,
                testTag = "add_option_pick"
            )
            AddPhotosOption(
                icon = Icons.Filled.CloudSync,
                title = stringResource(R.string.add_option_google_api),
                description = stringResource(R.string.add_option_google_api_desc),
                emphasized = false,
                onClick = onGooglePhotosAlbums,
                testTag = "add_option_google_api"
            )
            // Neither the Android photo picker nor Google's APIs let an app take a whole Google
            // Photos album, so point people at the folder route instead of letting them hunt for it.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .testTag("add_sheet_album_tip"),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(
                    imageVector = Icons.Filled.Lightbulb,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = stringResource(R.string.add_sheet_album_tip),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun AddPhotosOption(
    icon: ImageVector,
    title: String,
    description: String,
    emphasized: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = MaterialTheme.shapes.large,
        color = if (emphasized) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (emphasized) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (emphasized) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (emphasized) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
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
    onViewPhotos: () -> Unit,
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
    var menuOpen by remember { mutableStateOf(false) }

    // Tapping a card is the one primary action: use this album for the wallpaper. Everything
    // else (view, sync, link a folder, delete) lives in the overflow menu.
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = isActive, onClick = onSetActive, role = Role.RadioButton)
            .testTag("album_card_${album.id}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = if (isActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f) else MaterialTheme.colorScheme.surface
        ),
        border = BorderStroke(
            width = if (isActive) 2.dp else 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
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
                            imageVector = if (album.isLocalFolderSynced) Icons.Filled.FolderCopy else Icons.Filled.PhotoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = album.name,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = pluralStringResource(R.plurals.photo_count, album.photoCount, album.photoCount) + " · " + sourceBadge,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (isActive) {
                    Icon(
                        imageVector = Icons.Filled.CheckCircle,
                        contentDescription = stringResource(R.string.cd_in_use),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                Box {
                    IconButton(
                        onClick = { menuOpen = true },
                        modifier = Modifier.testTag("album_menu_${album.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.cd_album_options, album.name),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_view_photos)) },
                            leadingIcon = { Icon(Icons.Filled.PhotoLibrary, contentDescription = null) },
                            onClick = { menuOpen = false; onViewPhotos() },
                            modifier = Modifier.testTag("view_album_${album.id}")
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    when {
                                        album.isLocalFolderSynced -> stringResource(R.string.action_sync_now)
                                        album.isOnlineGoogleAlbum -> stringResource(R.string.action_sync_google)
                                        else -> stringResource(R.string.action_add_photos)
                                    }
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    if (album.isLocalFolderSynced || album.isOnlineGoogleAlbum) Icons.Filled.Sync else Icons.Filled.AddPhotoAlternate,
                                    contentDescription = null
                                )
                            },
                            enabled = !isSyncing,
                            onClick = { menuOpen = false; onSyncOrAdd() },
                            modifier = Modifier.testTag("sync_album_${album.id}")
                        )
                        if (!album.isLocalFolderSynced && !album.isOnlineGoogleAlbum) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_auto_sync)) },
                                leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) },
                                onClick = { menuOpen = false; onUpgradeToAutoSyncFolder() },
                                modifier = Modifier.testTag("link_folder_album_${album.id}")
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_delete_album)) },
                            leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null) },
                            onClick = { menuOpen = false; onDelete() },
                            modifier = Modifier.testTag("delete_album_${album.id}")
                        )
                    }
                }
            }

            // Picked albums can only grow by picking again (the photo picker caps one pick at
            // 100), so keep that action one tap away instead of inside the menu.
            if (!album.isLocalFolderSynced && !album.isOnlineGoogleAlbum) {
                TextButton(
                    onClick = onSyncOrAdd,
                    enabled = !isSyncing,
                    modifier = Modifier.testTag("add_more_album_${album.id}")
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_add_more_photos))
                }
            }

            if (isSyncing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}
