package io.github.snvishna.frameshift.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class AlbumSourceType {
    GOOGLE_PHOTOS_API,
    CLOUD_PHOTO_PICKER,
    LOCAL_FOLDER_SYNC
}

@Entity(tableName = "albums")
data class AlbumEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val sourceType: String = AlbumSourceType.CLOUD_PHOTO_PICKER.name,
    /**
     * Pre-3 single linked folder. Since database version 3 an album's folders live in
     * [AlbumFolderEntity]; this column is only read by the 2 to 3 migration.
     */
    val localTreeUri: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val lastSyncedAt: Long = System.currentTimeMillis(),
    /** The cover photo's pixel location: a file path, or a content URI for a linked-folder photo. */
    val coverFilePath: String? = null
)

@Entity(
    tableName = "photos",
    foreignKeys = [
        ForeignKey(
            entity = AlbumEntity::class,
            parentColumns = ["id"],
            childColumns = ["albumId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["albumId"])]
)
data class PhotoEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val albumId: Long,
    val localFilePath: String,
    val fileName: String,
    val remoteMediaId: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val lastShownAt: Long = 0L,
    val playCount: Int = 0,
    /**
     * Capture date as `yyyyMMdd` (see [io.github.snvishna.frameshift.data.photos.CaptureDates]).
     * `null` means not scanned yet; `0` means scanned and no date was found.
     */
    val captureDate: Int? = null,
    /** Starred photos are never removed to stay under the storage limit. */
    @ColumnInfo(defaultValue = "0") val isFavorite: Boolean = false,
    /** Bytes this photo uses in app storage (0 for [PhotoStorage.REFERENCE] photos). */
    @ColumnInfo(defaultValue = "0") val byteSize: Long = 0L,
    /** SHA-256 (hex) of the source bytes, used to skip duplicates. `null` for older rows. */
    val contentHash: String? = null,
    /** [PhotoStorage] name: whether FrameShift owns a copy or reads the photo where it is. */
    @ColumnInfo(defaultValue = "OWNED") val storage: String = PhotoStorage.OWNED.name,
    /** For [PhotoStorage.REFERENCE] photos, the content URI the photo is read from. */
    val sourceUri: String? = null,
    /** Pixel size of the stored image (0 when unknown). */
    @ColumnInfo(defaultValue = "0") val width: Int = 0,
    @ColumnInfo(defaultValue = "0") val height: Int = 0
)

/** Where a photo's pixels live. */
enum class PhotoStorage {
    /** A copy in app-private storage at [PhotoEntity.localFilePath]; counts toward the storage limit. */
    OWNED,

    /** Read in place from [PhotoEntity.sourceUri] (a linked folder); uses no app storage. */
    REFERENCE
}

/**
 * A phone folder (Storage Access Framework tree) that feeds an album. An album can have several,
 * and keeps its picked photos too, so it holds everything from all of them.
 */
@Entity(
    tableName = "album_folders",
    foreignKeys = [
        ForeignKey(
            entity = AlbumEntity::class,
            parentColumns = ["id"],
            childColumns = ["albumId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["albumId", "treeUri"], unique = true)]
)
data class AlbumFolderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val albumId: Long,
    val treeUri: String,
    val addedAt: Long = System.currentTimeMillis()
)

data class PhotoToScan(
    val id: Long,
    val localFilePath: String,
    val fileName: String,
    val storage: String = PhotoStorage.OWNED.name,
    val sourceUri: String? = null
)

data class AlbumWithCount(
    val id: Long,
    val name: String,
    val sourceType: String,
    val createdAt: Long,
    val lastSyncedAt: Long,
    val coverFilePath: String?,
    val photoCount: Int,
    /** How many phone folders feed this album. */
    val folderCount: Int = 0
) {
    val isLocalFolderSynced: Boolean
        get() = folderCount > 0
}
