package io.github.snvishna.frameshift.ui.share

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.FolderCopy
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.local.AlbumWithCount
import java.io.File

/**
 * The share sheet: "Add N photos to…" with the shared photos, the albums (recently shared to
 * first) and a new album; then a short progress state while the photos are copied.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShareSheet(
    state: ShareUiState,
    onChooseAlbum: (AlbumWithCount) -> Unit,
    onCreateAlbum: (String) -> Unit,
    onCancel: () -> Unit
) {
    if (state.step == ShareStep.Loading || state.step == ShareStep.Done) return
    val busy by rememberUpdatedState(state.step is ShareStep.Preparing)
    val sheetState = rememberModalBottomSheetState(
        skipPartiallyExpanded = true,
        // Leaving while the photos are copied would lose them.
        confirmValueChange = { it != SheetValue.Hidden || !busy }
    )
    ModalBottomSheet(
        onDismissRequest = { if (!busy) onCancel() },
        sheetState = sheetState
    ) {
        when (val step = state.step) {
            is ShareStep.Preparing -> PreparingContent(step)
            else -> ChooserContent(state, onChooseAlbum, onCreateAlbum, onCancel)
        }
    }
}

@Composable
private fun ChooserContent(
    state: ShareUiState,
    onChooseAlbum: (AlbumWithCount) -> Unit,
    onCreateAlbum: (String) -> Unit,
    onCancel: () -> Unit
) {
    var naming by rememberSaveable { mutableStateOf(false) }
    var newName by rememberSaveable { mutableStateOf(state.defaultNewAlbumName) }
    val count = state.images.size

    LazyColumn(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("share_sheet"),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 20.dp, end = 20.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Text(
                text = pluralStringResource(R.plurals.share_title, count, count),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        item { ThumbnailStrip(state.images) }
        item {
            if (naming) {
                NewAlbumField(
                    name = newName,
                    onNameChange = { newName = it },
                    onCreate = { onCreateAlbum(newName) }
                )
            } else {
                AlbumRow(
                    title = stringResource(R.string.share_new_album),
                    subtitle = null,
                    coverPath = null,
                    icon = Icons.Filled.Add,
                    onClick = { naming = true },
                    testTag = "share_new_album"
                )
            }
        }
        items(state.albums, key = { it.id }) { album ->
            AlbumRow(
                title = album.name,
                subtitle = pluralStringResource(R.plurals.photo_count, album.photoCount, album.photoCount),
                coverPath = album.coverFilePath,
                icon = if (album.isLocalFolderSynced) Icons.Filled.FolderCopy else Icons.Filled.PhotoLibrary,
                onClick = { onChooseAlbum(album) },
                testTag = "share_album_${album.id}"
            )
        }
        item {
            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                TextButton(onClick = onCancel, modifier = Modifier.testTag("share_cancel")) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        }
    }
}

@Composable
private fun ThumbnailStrip(images: List<Uri>) {
    LazyRow(
        modifier = Modifier.padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(images) { uri ->
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant)
            ) {
                AsyncImage(
                    model = uri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun NewAlbumField(name: String, onNameChange: (String) -> Unit, onCreate: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = onNameChange,
                label = { Text(stringResource(R.string.share_new_album_name_label)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { if (name.isNotBlank()) onCreate() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("share_new_album_name")
            )
            Button(
                onClick = onCreate,
                enabled = name.isNotBlank(),
                modifier = Modifier
                    .align(Alignment.End)
                    .testTag("share_new_album_create")
            ) {
                Text(stringResource(R.string.share_new_album_create))
            }
        }
    }
}

@Composable
private fun AlbumRow(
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

@Composable
private fun PreparingContent(step: ShareStep.Preparing) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 120.dp)
            .padding(start = 20.dp, end = 20.dp, bottom = 28.dp)
            .testTag("share_preparing"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = stringResource(R.string.share_preparing_title, step.albumName),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        LinearProgressIndicator(
            progress = { if (step.total > 0) step.done.toFloat() / step.total else 0f },
            modifier = Modifier.fillMaxWidth()
        )
        Text(
            text = stringResource(R.string.share_preparing_body, step.done, step.total),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
