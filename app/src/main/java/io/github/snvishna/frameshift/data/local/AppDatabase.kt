package io.github.snvishna.frameshift.data.local

import android.content.Context
import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [AlbumEntity::class, PhotoEntity::class, AlbumFolderEntity::class],
    version = 4,
    exportSchema = true,
    autoMigrations = [
        // 2: photos.captureDate for On This Day
        AutoMigration(from = 1, to = 2),
        // 4: storage limit, stars, duplicate detection and in-place (reference) photos
        AutoMigration(from = 3, to = 4)
    ]
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun albumDao(): AlbumDao

    companion object {
        /** 3: albums can link several phone folders (album_folders), replacing albums.localTreeUri. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `album_folders` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`albumId` INTEGER NOT NULL, `treeUri` TEXT NOT NULL, `addedAt` INTEGER NOT NULL, " +
                        "FOREIGN KEY(`albumId`) REFERENCES `albums`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )"
                )
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS `index_album_folders_albumId_treeUri` " +
                        "ON `album_folders` (`albumId`, `treeUri`)"
                )
                db.execSQL(
                    "INSERT OR IGNORE INTO `album_folders` (`albumId`, `treeUri`, `addedAt`) " +
                        "SELECT `id`, `localTreeUri`, `createdAt` FROM `albums` " +
                        "WHERE `sourceType` = 'LOCAL_FOLDER_SYNC' AND `localTreeUri` IS NOT NULL AND `localTreeUri` != ''"
                )
            }
        }

        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "frameshift_gallery.db"
                )
                    .addMigrations(MIGRATION_2_3)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
