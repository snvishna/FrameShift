package io.github.snvishna.frameshift.data.local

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
    val localTreeUri: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val lastSyncedAt: Long = System.currentTimeMillis(),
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
    val captureDate: Int? = null
)

data class PhotoToScan(
    val id: Long,
    val localFilePath: String,
    val fileName: String
)

data class AlbumWithCount(
    val id: Long,
    val name: String,
    val sourceType: String,
    val localTreeUri: String?,
    val createdAt: Long,
    val lastSyncedAt: Long,
    val coverFilePath: String?,
    val photoCount: Int
) {
    val isOnlineGoogleAlbum: Boolean
        get() = sourceType == AlbumSourceType.GOOGLE_PHOTOS_API.name

    val isLocalFolderSynced: Boolean
        get() = sourceType == AlbumSourceType.LOCAL_FOLDER_SYNC.name && !localTreeUri.isNullOrBlank()
}
