package io.github.snvishna.frameshift.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.DriveFileMove
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.snvishna.frameshift.R
import android.net.Uri
import android.provider.DocumentsContract
import io.github.snvishna.frameshift.data.local.AlbumFolderEntity
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import io.github.snvishna.frameshift.data.local.PhotoStorage
import io.github.snvishna.frameshift.ui.components.MovePhotosDialog
import io.github.snvishna.frameshift.data.local.PhotoEntity
import io.github.snvishna.frameshift.data.photos.imageModel

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun AlbumDetailScreen(
    album: AlbumWithCount?,
    photos: List<PhotoEntity>,
    currentHomePhotoId: Long?,
    currentLockPhotoId: Long?,
    onBack: () -> Unit,
    onApplyPhotoNow: (PhotoEntity) -> Unit,
    onRemovePhoto: (PhotoEntity) -> Unit,
    onAddPhotos: () -> Unit,
    onSyncFolders: () -> Unit,
    onRenameAlbum: (String) -> Unit,
    modifier: Modifier = Modifier,
    folders: List<AlbumFolderEntity> = emptyList(),
    onLinkFolder: () -> Unit = {},
    onUnlinkFolder: (treeUri: String) -> Unit = {},
    onToggleFavorite: (PhotoEntity) -> Unit = {},
    /** The albums photos can be moved to (every album but this one). */
    otherAlbums: List<AlbumWithCount> = emptyList(),
    onMovePhotos: (photoIds: List<Long>, targetAlbumId: Long) -> Unit = { _, _ -> },
    onMovePhotosToNewAlbum: (photoIds: List<Long>, name: String) -> Unit = { _, _ -> },
    /** A linked-folder photo was long-pressed; it cannot be moved. */
    onFolderPhotoLongPress: () -> Unit = {}
) {
    // Long-press starts selecting; photos from linked folders cannot be selected (they belong
    // to their folder, whose next sync would bring them back).
    var selectedIds by remember { mutableStateOf(emptySet<Long>()) }
    // Drop ids of photos that left (moved, removed) while selected.
    val liveSelection = selectedIds.filterTo(LinkedHashSet()) { id -> photos.any { it.id == id } }
    val selecting = liveSelection.isNotEmpty()
    var photosToMove by remember { mutableStateOf<List<Long>?>(null) }
    BackHandler(enabled = selecting) { selectedIds = emptySet() }
    val movableIds = photos.filter { it.isMovable }.map { it.id }

    var inspectedPhoto by remember { mutableStateOf<PhotoEntity?>(null) }
    var folderToUnlink by remember { mutableStateOf<AlbumFolderEntity?>(null) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var renameText by remember(album?.name) { mutableStateOf(album?.name.orEmpty()) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    if (selecting) {
                        IconButton(
                            onClick = { selectedIds = emptySet() },
                            modifier = Modifier.testTag("clear_selection_button")
                        ) {
                            Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.cd_clear_selection))
                        }
                    } else {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("album_detail_back")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back)
                            )
                        }
                    }
                },
                title = {
                    if (selecting) {
                        Text(
                            text = pluralStringResource(R.plurals.selection_count, liveSelection.size, liveSelection.size),
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.testTag("selection_title")
                        )
                    } else Column {
                        Text(
                            text = album?.name ?: stringResource(R.string.album_detail_fallback_title),
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = pluralStringResource(R.plurals.album_detail_cached_photos, photos.size, photos.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (selecting) {
                        if (liveSelection.size < movableIds.size) {
                            IconButton(
                                onClick = { selectedIds = movableIds.toSet() },
                                modifier = Modifier.testTag("select_all_button")
                            ) {
                                Icon(Icons.Filled.SelectAll, contentDescription = stringResource(R.string.action_select_all))
                            }
                        }
                        TextButton(
                            onClick = { photosToMove = liveSelection.toList() },
                            modifier = Modifier.testTag("move_selected_button")
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.DriveFileMove,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_move))
                        }
                        return@TopAppBar
                    }
                    IconButton(
                        onClick = { showRenameDialog = true },
                        modifier = Modifier.testTag("rename_album_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = stringResource(R.string.action_rename)
                        )
                    }
                    if (folders.isNotEmpty()) {
                        IconButton(
                            onClick = onSyncFolders,
                            modifier = Modifier.testTag("detail_sync_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Sync,
                                contentDescription = stringResource(R.string.action_sync_now)
                            )
                        }
                    }
                    IconButton(
                        onClick = onAddPhotos,
                        modifier = Modifier.testTag("detail_add_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddPhotoAlternate,
                            contentDescription = stringResource(R.string.action_add_photos)
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 112.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
                item(key = "sources", span = { GridItemSpan(maxLineSpan) }) {
                    AlbumSources(
                        folders = folders,
                        onAddPhotos = onAddPhotos,
                        onLinkFolder = onLinkFolder,
                        onUnlink = { folderToUnlink = it }
                    )
                }
                if (photos.isEmpty()) {
                    item(key = "empty", span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            text = stringResource(R.string.album_detail_empty),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp)
                        )
                    }
                }
                items(photos, key = { it.id }) { photo ->
                    val isCurrent = photo.id == currentHomePhotoId || photo.id == currentLockPhotoId
                    val isSelected = photo.id in liveSelection
                    val toggleSelection = {
                        if (photo.isMovable) {
                            selectedIds = if (isSelected) liveSelection - photo.id else liveSelection + photo.id
                        } else {
                            onFolderPhotoLongPress()
                        }
                    }
                    val tileShape = RoundedCornerShape(14.dp)
                    Box(
                        modifier = Modifier
                            .aspectRatio(3f / 4f)
                            .clip(tileShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant)
                            .then(
                                if (isSelected) {
                                    Modifier.border(3.dp, MaterialTheme.colorScheme.primary, tileShape)
                                } else Modifier
                            )
                            .combinedClickable(
                                onClick = {
                                    when {
                                        !selecting -> inspectedPhoto = photo
                                        photo.isMovable -> toggleSelection()
                                    }
                                },
                                onLongClick = toggleSelection
                            )
                            .testTag("photo_tile_${photo.id}")
                    ) {
                        AsyncImage(
                            model = photo.imageModel(),
                            contentDescription = stringResource(R.string.cd_photo_thumbnail),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        FavoriteToggle(
                            starred = photo.isFavorite,
                            onToggle = { onToggleFavorite(photo) },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .testTag("star_photo_${photo.id}")
                        )
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = stringResource(R.string.cd_photo_selected),
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .padding(6.dp)
                                    .background(MaterialTheme.colorScheme.surface, CircleShape)
                                    .size(22.dp)
                                    .testTag("selected_mark_${photo.id}")
                            )
                        }
                        if (isCurrent) {
                            Surface(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(6.dp),
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Check,
                                    contentDescription = stringResource(R.string.cd_active_wallpaper),
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier
                                        .padding(4.dp)
                                        .size(14.dp)
                                )
                            }
                        }
                    }
                }
        }
    }

    folderToUnlink?.let { folder ->
        AlertDialog(
            onDismissRequest = { folderToUnlink = null },
            title = { Text(stringResource(R.string.dialog_unlink_folder_title, folderLabel(folder.treeUri))) },
            text = { Text(stringResource(R.string.dialog_unlink_folder_body)) },
            confirmButton = {
                Button(
                    onClick = {
                        onUnlinkFolder(folder.treeUri)
                        folderToUnlink = null
                    },
                    modifier = Modifier.testTag("confirm_unlink_folder_button")
                ) { Text(stringResource(R.string.action_unlink)) }
            },
            dismissButton = {
                TextButton(onClick = { folderToUnlink = null }) { Text(stringResource(R.string.action_cancel)) }
            }
        )
    }

    // Photo Inspect & Quick Apply Dialog
    inspectedPhoto?.let { inspected ->
        // The live row, so starring from the dialog shows straight away.
        val photo = photos.firstOrNull { it.id == inspected.id } ?: inspected
        AlertDialog(
            onDismissRequest = { inspectedPhoto = null },
            title = {
                Text(
                    text = photo.fileName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        AsyncImage(
                            model = photo.imageModel(),
                            contentDescription = stringResource(R.string.cd_photo_thumbnail),
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(3f / 4f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = {
                                onApplyPhotoNow(photo)
                                inspectedPhoto = null
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("apply_single_photo_button")
                        ) {
                            Icon(Icons.Filled.Wallpaper, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_apply_now))
                        }
                        FavoriteToggle(
                            starred = photo.isFavorite,
                            onToggle = { onToggleFavorite(photo) },
                            onImage = false,
                            modifier = Modifier.testTag("star_single_photo_button")
                        )
                        if (photo.isMovable) {
                            IconButton(
                                onClick = {
                                    photosToMove = listOf(photo.id)
                                    inspectedPhoto = null
                                },
                                modifier = Modifier.testTag("move_single_photo_button")
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.DriveFileMove,
                                    contentDescription = stringResource(R.string.action_move_to_album)
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                onRemovePhoto(photo)
                                inspectedPhoto = null
                            },
                            modifier = Modifier.testTag("remove_single_photo_button")
                        ) {
                            Icon(Icons.Filled.DeleteOutline, contentDescription = stringResource(R.string.cd_remove_photo), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectedPhoto = null }) {
                    Text(stringResource(R.string.action_close))
                }
            }
        )
    }

    photosToMove?.let { ids ->
        MovePhotosDialog(
            photoCount = ids.size,
            albums = otherAlbums,
            onMoveTo = { target ->
                onMovePhotos(ids, target)
                photosToMove = null
                selectedIds = emptySet()
            },
            onMoveToNewAlbum = { name ->
                onMovePhotosToNewAlbum(ids, name)
                photosToMove = null
                selectedIds = emptySet()
            },
            onDismiss = { photosToMove = null }
        )
    }

    // Rename Album Dialog
    if (showRenameDialog) {
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text(stringResource(R.string.dialog_rename_album_title)) },
            text = {
                OutlinedTextField(
                    value = renameText,
                    onValueChange = { renameText = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                FilledTonalButton(
                    onClick = {
                        onRenameAlbum(renameText)
                        showRenameDialog = false
                    }
                ) {
                    Text(stringResource(R.string.action_save))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }
}

/**
 * Where this album's photos come from: its linked phone folders (each can be unlinked), plus
 * buttons to pick more photos or link another folder. Picked photos and every folder's photos
 * all rotate together.
 */
@Composable
private fun AlbumSources(
    folders: List<AlbumFolderEntity>,
    onAddPhotos: () -> Unit,
    onLinkFolder: () -> Unit,
    onUnlink: (AlbumFolderEntity) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (folders.isNotEmpty()) {
            Text(
                text = stringResource(R.string.album_detail_folders_title),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            folders.forEach { folder ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("album_folder_${folder.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Filled.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                    Text(
                        text = folderLabel(folder.treeUri),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = { onUnlink(folder) },
                        modifier = Modifier.testTag("unlink_folder_${folder.id}")
                    ) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cd_unlink_folder, folderLabel(folder.treeUri)),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = onAddPhotos, modifier = Modifier.testTag("detail_add_more_photos")) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.action_add_more_photos))
            }
            TextButton(onClick = onLinkFolder, modifier = Modifier.testTag("detail_link_folder")) {
                Icon(Icons.Filled.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(if (folders.isEmpty()) R.string.action_auto_sync else R.string.action_link_another_folder))
            }
        }
    }
}

/**
 * Stars a photo so it is never removed to make room. On a photo tile it sits on a dark scrim, so
 * it reads on any picture; a starred photo shows a filled star.
 */
@Composable
internal fun FavoriteToggle(
    starred: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    onImage: Boolean = true
) {
    IconToggleButton(checked = starred, onCheckedChange = { onToggle() }, modifier = modifier) {
        val icon = if (starred) Icons.Filled.Star else Icons.Outlined.StarBorder
        val description = stringResource(if (starred) R.string.cd_unstar_photo else R.string.cd_star_photo)
        if (onImage) {
            Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.45f)) {
                Icon(
                    imageVector = icon,
                    contentDescription = description,
                    tint = if (starred) StarColor else Color.White,
                    modifier = Modifier.padding(4.dp).size(16.dp)
                )
            }
        } else {
            Icon(
                imageVector = icon,
                contentDescription = description,
                tint = if (starred) StarColor else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Stored photos can move between albums; linked-folder photos belong to their folder. */
private val PhotoEntity.isMovable: Boolean
    get() = storage != PhotoStorage.REFERENCE.name

/** Gold, for starred photos on any background. */
internal val StarColor = Color(0xFFFFC107)

/** A readable name for a linked folder, e.g. "Pictures/Wallpapers". */
internal fun folderLabel(treeUri: String): String {
    val docId = runCatching { DocumentsContract.getTreeDocumentId(Uri.parse(treeUri)) }.getOrNull()
        ?: return Uri.decode(treeUri.substringAfterLast('/'))
    val path = docId.substringAfter(':', docId)
    return path.ifBlank { docId.substringBefore(':') }
}
