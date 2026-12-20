package io.github.snvishna.frameshift.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AlbumDao {

    @Query(
        """
        SELECT a.id, a.name, a.sourceType, a.createdAt, a.lastSyncedAt,
               COALESCE(a.coverFilePath, (SELECT CASE WHEN p.storage = 'REFERENCE' THEN p.sourceUri ELSE p.localFilePath END FROM photos p WHERE p.albumId = a.id ORDER BY p.addedAt ASC LIMIT 1)) AS coverFilePath,
               COUNT(p.id) AS photoCount,
               (SELECT COUNT(*) FROM album_folders f WHERE f.albumId = a.id) AS folderCount
        FROM albums a
        LEFT JOIN photos p ON a.id = p.albumId
        GROUP BY a.id
        ORDER BY a.lastSyncedAt DESC
        """
    )
    fun observeAlbumsWithCount(): Flow<List<AlbumWithCount>>

    @Query("SELECT * FROM albums WHERE id = :albumId LIMIT 1")
    suspend fun getAlbumById(albumId: Long): AlbumEntity?

    @Query("SELECT * FROM albums WHERE id = :albumId LIMIT 1")
    fun observeAlbumById(albumId: Long): Flow<AlbumEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAlbum(album: AlbumEntity): Long

    /** Albums fed by at least one phone folder. */
    @Query("SELECT * FROM albums WHERE id IN (SELECT DISTINCT albumId FROM album_folders)")
    suspend fun getLocalSyncedAlbums(): List<AlbumEntity>

    @Query("UPDATE albums SET sourceType = 'LOCAL_FOLDER_SYNC', lastSyncedAt = :timestamp WHERE id = :albumId")
    suspend fun markFolderSynced(albumId: Long, timestamp: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertFolder(folder: AlbumFolderEntity): Long

    @Query("SELECT * FROM album_folders WHERE albumId = :albumId ORDER BY addedAt ASC, id ASC")
    suspend fun getFolders(albumId: Long): List<AlbumFolderEntity>

    @Query("SELECT * FROM album_folders WHERE albumId = :albumId ORDER BY addedAt ASC, id ASC")
    fun observeFolders(albumId: Long): Flow<List<AlbumFolderEntity>>

    @Query("SELECT * FROM album_folders WHERE treeUri = :treeUri ORDER BY addedAt ASC, id ASC")
    suspend fun getFoldersByTreeUri(treeUri: String): List<AlbumFolderEntity>

    @Query("DELETE FROM album_folders WHERE albumId = :albumId AND treeUri = :treeUri")
    suspend fun deleteFolder(albumId: Long, treeUri: String)

    @Query("UPDATE albums SET name = :newName WHERE id = :albumId")
    suspend fun renameAlbum(albumId: Long, newName: String)

    @Query("UPDATE albums SET lastSyncedAt = :timestamp, coverFilePath = COALESCE(:coverPath, coverFilePath) WHERE id = :albumId")
    suspend fun updateAlbumSync(albumId: Long, timestamp: Long, coverPath: String?)

    @Query("UPDATE albums SET coverFilePath = :coverPath WHERE id = :albumId")
    suspend fun updateAlbumCover(albumId: Long, coverPath: String?)

    @Query("DELETE FROM albums WHERE id = :albumId")
    suspend fun deleteAlbumById(albumId: Long)

    @Query("SELECT * FROM photos WHERE albumId = :albumId ORDER BY addedAt DESC")
    fun observePhotosInAlbum(albumId: Long): Flow<List<PhotoEntity>>

    @Query("SELECT * FROM photos WHERE albumId = :albumId ORDER BY id ASC")
    suspend fun getPhotosInAlbum(albumId: Long): List<PhotoEntity>

    @Query("SELECT * FROM photos WHERE id = :photoId LIMIT 1")
    suspend fun getPhotoById(photoId: Long): PhotoEntity?

    @Query("SELECT * FROM photos WHERE id = :photoId LIMIT 1")
    fun observePhotoById(photoId: Long): Flow<PhotoEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPhotos(photos: List<PhotoEntity>): List<Long>

    @Query("UPDATE photos SET lastShownAt = :timestamp, playCount = playCount + 1 WHERE id = :photoId")
    suspend fun markPhotoShown(photoId: Long, timestamp: Long)

    @Query("SELECT id, localFilePath, fileName, storage, sourceUri FROM photos WHERE albumId = :albumId AND captureDate IS NULL")
    suspend fun getPhotosMissingCaptureDate(albumId: Long): List<PhotoToScan>

    @Query("UPDATE photos SET captureDate = :captureDate WHERE id = :photoId")
    suspend fun setCaptureDate(photoId: Long, captureDate: Int)

    @Query("DELETE FROM photos WHERE id = :photoId")
    suspend fun deletePhotoById(photoId: Long)

    // --- Storage (4+) ---------------------------------------------------------------------------

    @Query("UPDATE photos SET isFavorite = :favorite WHERE id = :photoId")
    suspend fun setFavorite(photoId: Long, favorite: Boolean)

    @Query("SELECT * FROM photos WHERE albumId = :albumId AND contentHash = :hash LIMIT 1")
    suspend fun findPhotoByHash(albumId: Long, hash: String): PhotoEntity?

    /** Every photo FrameShift keeps a copy of. */
    @Query("SELECT * FROM photos WHERE storage = 'OWNED' ORDER BY addedAt ASC, id ASC")
    suspend fun getOwnedPhotos(): List<PhotoEntity>

    /** Bytes used by owned copies (a file shared by several rows is counted once per row). */
    @Query("SELECT COALESCE(SUM(byteSize), 0) FROM photos WHERE storage = 'OWNED'")
    fun observeOwnedBytes(): Flow<Long>

    @Query("SELECT COUNT(*) FROM photos WHERE storage = 'OWNED'")
    fun observeOwnedCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM photos WHERE isFavorite = 1")
    fun observeFavoriteCount(): Flow<Int>

    @Query("SELECT COALESCE(SUM(byteSize), 0) FROM photos WHERE storage = 'OWNED' AND isFavorite = 1")
    fun observeFavoriteBytes(): Flow<Long>

    /** Owned, unstarred photos, oldest added first: the order they are removed to free space. */
    @Query("SELECT * FROM photos WHERE storage = 'OWNED' AND isFavorite = 0 ORDER BY addedAt ASC, id ASC")
    suspend fun getEvictionCandidates(): List<PhotoEntity>

    @Query(
        "UPDATE photos SET localFilePath = :path, byteSize = :byteSize, width = :width, height = :height, " +
            "storage = :storage, sourceUri = :sourceUri WHERE id = :photoId"
    )
    suspend fun updatePhotoStorage(
        photoId: Long,
        path: String,
        byteSize: Long,
        width: Int,
        height: Int,
        storage: String,
        sourceUri: String?
    )

    @Query("UPDATE photos SET contentHash = :hash WHERE id = :photoId")
    suspend fun setContentHash(photoId: Long, hash: String)

    /** Moves a photo row to [albumId], pointing it at [path] (its file in that album's folder). */
    @Query("UPDATE photos SET albumId = :albumId, localFilePath = :path WHERE id = :photoId")
    suspend fun movePhoto(photoId: Long, albumId: Long, path: String): Int

    @Query("SELECT COUNT(*) FROM photos WHERE localFilePath = :path")
    suspend fun countPhotosWithPath(path: String): Int
}
