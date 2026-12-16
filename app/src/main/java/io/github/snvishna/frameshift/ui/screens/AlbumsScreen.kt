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
import io.github.snvishna.frameshift.data.preferences.LockMode
import io.github.snvishna.frameshift.data.preferences.RotationSettings
import io.github.snvishna.frameshift.ui.FrameShiftUiState
import io.github.snvishna.frameshift.ui.components.BackTitleBar
import java.io.File

@Composable
fun AlbumsScreen(
    uiState: FrameShiftUiState,
    onOpenSystemPhotoPicker: (albumName: String, existingAlbumId: Long?) -> Unit,
    onLinkLocalFolder: (customAlbumName: String?, existingAlbumId: Long?) -> Unit,
    onSyncLocalFolder: (albumId: Long) -> Unit,
    onOpenAlbumDetail: (albumId: Long) -> Unit,
    onDeleteAlbum: (albumId: Long) -> Unit,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    openAddSheet: Boolean = false
) {
    var showAddSheet by rememberSaveable { mutableStateOf(openAddSheet) }
    // After choosing how to add (pick or folder), which album the photos go to.
    var chooseAlbumFor by rememberSaveable { mutableStateOf<AddKind?>(null) }
    var albumToDelete by remember { mutableStateOf<AlbumWithCount?>(null) }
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
                    if (onBack != null) {
                        BackTitleBar(title = stringResource(R.string.albums_title), onBack = onBack)
                    } else {
                        Text(
                            text = stringResource(R.string.albums_title),
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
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
                    val usedOn = albumUsage(uiState.settings, album.id)
                    val isSyncing = uiState.syncingAlbumId == album.id
                    AlbumListCard(
                        album = album,
                        usedOn = usedOn,
                        isSyncing = isSyncing,
                        autoSyncEnabled = uiState.settings.autoSyncLocalFolders,
                        onViewPhotos = { onOpenAlbumDetail(album.id) },
                        onSync = { onSyncLocalFolder(album.id) },
                        onAddMore = { onOpenSystemPhotoPicker(album.name, album.id) },
                        onLinkFolder = { onLinkLocalFolder(album.name, album.id) },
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
                if (uiState.albums.isEmpty()) onLinkLocalFolder(null, null) else chooseAlbumFor = AddKind.FOLDER
            },
            onPickPhotos = {
                showAddSheet = false
                if (uiState.albums.isEmpty()) {
                    onOpenSystemPhotoPicker(defaultSelectionAlbumName, null)
                } else {
                    chooseAlbumFor = AddKind.PICK
                }
            }
        )
    }

    chooseAlbumFor?.let { kind ->
        ChooseAlbumSheet(
            kind = kind,
            albums = uiState.albums,
            onDismiss = { chooseAlbumFor = null },
            onChoose = { album ->
                chooseAlbumFor = null
                when (kind) {
                    AddKind.PICK -> onOpenSystemPhotoPicker(album?.name ?: defaultSelectionAlbumName, album?.id)
                    AddKind.FOLDER -> onLinkLocalFolder(album?.name, album?.id)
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

/** How photos are being added: picked one by one, or a whole phone folder. */
internal enum class AddKind { PICK, FOLDER }

/**
 * Asks which album new photos go to: a new album, or one that already exists. Picking again into
 * the same album lets it grow past one pick, and linking several folders makes one album that
 * holds all of them.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChooseAlbumSheet(
    kind: AddKind,
    albums: List<AlbumWithCount>,
    onDismiss: () -> Unit,
    onChoose: (AlbumWithCount?) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
                .testTag("choose_album_sheet"),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = stringResource(if (kind == AddKind.PICK) R.string.choose_album_title_pick else R.string.choose_album_title_folder),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(if (kind == AddKind.PICK) R.string.choose_album_body_pick else R.string.choose_album_body_folder),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            ChooseAlbumRow(
                title = stringResource(R.string.choose_album_new),
                subtitle = null,
                coverPath = null,
                icon = Icons.Filled.Add,
                onClick = { onChoose(null) },
                testTag = "choose_album_new"
            )
            albums.forEach { album ->
                ChooseAlbumRow(
                    title = album.name,
                    subtitle = pluralStringResource(R.plurals.photo_count, album.photoCount, album.photoCount),
                    coverPath = album.coverFilePath,
                    icon = if (album.isLocalFolderSynced) Icons.Filled.FolderCopy else Icons.Filled.PhotoLibrary,
                    onClick = { onChoose(album) },
                    testTag = "choose_album_${album.id}"
                )
            }
        }
    }
}

@Composable
private fun ChooseAlbumRow(
    title: String,
    subtitle: String?,
    coverPath: String?,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .testTag(testTag),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                val cover = coverPath?.let { File(it) }?.takeIf { it.exists() }
                if (cover != null) {
                    AsyncImage(
                        model = cover,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (subtitle != null) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddPhotosSheet(
    onDismiss: () -> Unit,
    onChooseFolder: () -> Unit,
    onPickPhotos: () -> Unit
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
            // The photo picker cannot take a whole Google Photos album, so point people at the
            // folder route instead of letting them hunt for it.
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
private fun AlbumListCard(
    album: AlbumWithCount,
    usedOn: String?,
    isSyncing: Boolean,
    autoSyncEnabled: Boolean,
    onViewPhotos: () -> Unit,
    onSync: () -> Unit,
    onAddMore: () -> Unit,
    onLinkFolder: () -> Unit,
    onDelete: () -> Unit
) {
    val sourceBadge = when {
        album.folderCount > 1 && autoSyncEnabled ->
            pluralStringResource(R.plurals.source_badge_auto_sync_folders, album.folderCount, album.folderCount)
        album.isLocalFolderSynced && autoSyncEnabled -> stringResource(R.string.source_badge_auto_sync_folder)
        album.isLocalFolderSynced -> stringResource(R.string.source_badge_linked_folder)
        album.sourceType == AlbumSourceType.GOOGLE_PHOTOS_API.name -> stringResource(R.string.source_badge_google_photos_api)
        else -> stringResource(R.string.source_badge_manual_selection)
    }
    var menuOpen by remember { mutableStateOf(false) }

    // Tapping a card opens its photos. Which screen uses an album is chosen on that screen's
    // page, so here the card only says where the album is in use.
    Card(
        onClick = onViewPhotos,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("album_card_${album.id}"),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (usedOn != null) 1.5.dp else 1.dp,
            color = if (usedOn != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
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

                if (usedOn != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.testTag("album_used_on_${album.id}")
                    ) {
                        Text(
                            text = usedOn,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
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
                        if (album.isLocalFolderSynced) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.action_sync_now)) },
                                leadingIcon = { Icon(Icons.Filled.Sync, contentDescription = null) },
                                enabled = !isSyncing,
                                onClick = { menuOpen = false; onSync() },
                                modifier = Modifier.testTag("sync_album_${album.id}")
                            )
                        }
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_add_photos)) },
                            leadingIcon = { Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null) },
                            onClick = { menuOpen = false; onAddMore() },
                            modifier = Modifier.testTag("add_photos_album_${album.id}")
                        )
                        // Linking keeps what the album already has, so an album can gather
                        // picked photos and several folders.
                        DropdownMenuItem(
                            text = {
                                Text(
                                    stringResource(
                                        if (album.isLocalFolderSynced) R.string.action_link_another_folder else R.string.action_auto_sync
                                    )
                                )
                            },
                            leadingIcon = { Icon(Icons.Filled.Link, contentDescription = null) },
                            onClick = { menuOpen = false; onLinkFolder() },
                            modifier = Modifier.testTag("link_folder_album_${album.id}")
                        )
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.action_delete_album)) },
                            leadingIcon = { Icon(Icons.Filled.DeleteOutline, contentDescription = null) },
                            onClick = { menuOpen = false; onDelete() },
                            modifier = Modifier.testTag("delete_album_${album.id}")
                        )
                    }
                }
            }

            // Any album can grow by picking again (one pick is capped), folder albums included,
            // so keep that action one tap away instead of inside the menu.
            TextButton(
                onClick = onAddMore,
                modifier = Modifier.testTag("add_more_album_${album.id}")
            ) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(stringResource(R.string.action_add_more_photos))
            }

            if (isSyncing) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

/** "Home", "Lock" or "Home · Lock" when a screen shows photos from this album, else null. */
@Composable
private fun albumUsage(settings: RotationSettings, albumId: Long): String? {
    val home = settings.homeEnabled && settings.activeAlbumId == albumId
    val lock = when (settings.lockMode) {
        LockMode.SAME_AS_HOME -> settings.homeEnabled && settings.activeAlbumId == albumId
        LockMode.OWN -> settings.lockAlbumId == albumId
        LockMode.OFF -> false
    }
    return when {
        home && lock -> stringResource(R.string.album_used_on_both)
        home -> stringResource(R.string.album_used_on_home)
        lock -> stringResource(R.string.album_used_on_lock)
        else -> null
    }
}
