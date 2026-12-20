package io.github.snvishna.frameshift.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.PhotoAlbum
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.snvishna.frameshift.R
import io.github.snvishna.frameshift.data.local.AlbumWithCount

/**
 * Chooses where [photoCount] photos move to: one of [albums] (the other albums), or a new album
 * named in place.
 */
@Composable
fun MovePhotosDialog(
    photoCount: Int,
    albums: List<AlbumWithCount>,
    onMoveTo: (albumId: Long) -> Unit,
    onMoveToNewAlbum: (name: String) -> Unit,
    onDismiss: () -> Unit
) {
    var creating by remember { mutableStateOf(albums.isEmpty()) }
    var newName by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("move_photos_dialog"),
        title = { Text(pluralStringResource(R.plurals.dialog_move_photos_title, photoCount, photoCount)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (albums.isEmpty()) {
                    Text(
                        text = stringResource(R.string.move_no_other_albums),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                        items(albums, key = { it.id }) { album ->
                            AlbumChoice(
                                icon = { Icon(Icons.Outlined.PhotoAlbum, contentDescription = null) },
                                title = album.name,
                                subtitle = pluralStringResource(
                                    R.plurals.photo_count,
                                    album.photoCount,
                                    album.photoCount
                                ),
                                onClick = { onMoveTo(album.id) },
                                modifier = Modifier.testTag("move_target_${album.id}")
                            )
                        }
                    }
                    HorizontalDivider()
                }
                if (creating) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        label = { Text(stringResource(R.string.move_new_album_name_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("move_new_album_name")
                    )
                } else {
                    AlbumChoice(
                        icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                        title = stringResource(R.string.move_new_album),
                        subtitle = null,
                        onClick = { creating = true },
                        modifier = Modifier.testTag("move_new_album")
                    )
                }
            }
        },
        confirmButton = {
            if (creating) {
                FilledTonalButton(
                    onClick = { onMoveToNewAlbum(newName) },
                    modifier = Modifier.testTag("move_new_album_confirm")
                ) { Text(stringResource(R.string.move_new_album_create)) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_cancel)) }
        }
    )
}

@Composable
private fun AlbumChoice(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        icon()
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
