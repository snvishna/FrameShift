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
               COALESCE(a.coverFilePath, (SELECT p.localFilePath FROM photos p WHERE p.albumId = a.id ORDER BY p.addedAt ASC LIMIT 1)) AS coverFilePath,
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

    @Query("SELECT id, localFilePath, fileName FROM photos WHERE albumId = :albumId AND captureDate IS NULL")
    suspend fun getPhotosMissingCaptureDate(albumId: Long): List<PhotoToScan>

    @Query("UPDATE photos SET captureDate = :captureDate WHERE id = :photoId")
    suspend fun setCaptureDate(photoId: Long, captureDate: Int)

    @Query("DELETE FROM photos WHERE id = :photoId")
    suspend fun deletePhotoById(photoId: Long)
}
