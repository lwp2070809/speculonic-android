package de.lwp2070809.speculonic.data.db

import androidx.room.AutoMigration
import androidx.room.Database
import androidx.room.DeleteColumn
import androidx.room.RoomDatabase
import androidx.room.migration.AutoMigrationSpec
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import de.lwp2070809.speculonic.data.db.dao.MusicDao
import de.lwp2070809.speculonic.data.db.entities.AlbumEntity
import de.lwp2070809.speculonic.data.db.entities.AlbumListItemEntity
import de.lwp2070809.speculonic.data.db.entities.ArtistAlbumCrossRef
import de.lwp2070809.speculonic.data.db.entities.ArtistEntity
import de.lwp2070809.speculonic.data.db.entities.PlaybackQueueEntity
import de.lwp2070809.speculonic.data.db.entities.PlaylistEntity
import de.lwp2070809.speculonic.data.db.entities.PlaylistSongCrossRef
import de.lwp2070809.speculonic.data.db.entities.SongEntity
import de.lwp2070809.speculonic.data.db.entities.SyncTempIdEntity

@Database(
    entities = [
        ArtistEntity::class,
        AlbumEntity::class,
        ArtistAlbumCrossRef::class,
        AlbumListItemEntity::class,
        SongEntity::class,
        PlaylistEntity::class,
        PlaylistSongCrossRef::class,
        PlaybackQueueEntity::class,
        SyncTempIdEntity::class
    ],
    version = 29,
    exportSchema = true,
    autoMigrations = [
        AutoMigration(from = 27, to = 28, spec = AppDatabase.MigrationSpec27To28::class)
    ]
)
abstract class AppDatabase : RoomDatabase() {
    @DeleteColumn.Entries(
        DeleteColumn(tableName = "songs", columnName = "parent"),
        DeleteColumn(tableName = "songs", columnName = "isDir")
    )
    class MigrationSpec27To28 : AutoMigrationSpec

    abstract fun musicDao(): MusicDao

    companion object {
        private fun migration(from: Int, to: Int, vararg sql: String) = object : Migration(from, to) {
            override fun migrate(db: SupportSQLiteDatabase) {
                sql.forEach(db::execSQL)
            }
        }

        @Suppress("MagicNumber")
        val ALL_MIGRATIONS = arrayOf(
            migration(
                14, 15,
                "CREATE TABLE IF NOT EXISTS playlist_song_cross_ref_new (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, playlistId TEXT NOT NULL, " +
                    "songId TEXT NOT NULL, `order` INTEGER NOT NULL)",
                "INSERT INTO playlist_song_cross_ref_new (playlistId, songId, `order`) " +
                    "SELECT playlistId, songId, `order` FROM playlist_song_cross_ref",
                "DROP TABLE playlist_song_cross_ref",
                "ALTER TABLE playlist_song_cross_ref_new RENAME TO playlist_song_cross_ref",
                "CREATE INDEX IF NOT EXISTS index_playlist_song_cross_ref_playlistId_songId_order " +
                    "ON playlist_song_cross_ref (playlistId, songId, `order`)"
            ),
            migration(
                15, 16,
                "CREATE TABLE IF NOT EXISTS `song_interaction_stats` (`songId` TEXT NOT NULL, " +
                    "`clickCount` INTEGER NOT NULL, `skipCount` INTEGER NOT NULL, " +
                    "`completeCount` INTEGER NOT NULL, `lastInteractionTime` INTEGER NOT NULL, PRIMARY KEY(`songId`))"
            ),
            migration(16, 17, "DROP TABLE IF EXISTS `song_interaction_stats`"),
            migration(17, 18, "ALTER TABLE playlists ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0"),
            migration(18, 19, "ALTER TABLE playlists ADD COLUMN `public` INTEGER NOT NULL DEFAULT 0"),
            migration(
                19, 20,
                "CREATE INDEX IF NOT EXISTS `index_songs_albumId_track` ON `songs` (`albumId`, `track`)",
                "CREATE INDEX IF NOT EXISTS `index_songs_artistId_title` ON `songs` (`artistId`, `title`)",
                "CREATE INDEX IF NOT EXISTS `index_songs_starred` ON `songs` (`starred`)"
            ),
            migration(
                20, 21,
                "CREATE TABLE IF NOT EXISTS playlist_song_cross_ref_new (" +
                    "playlistId TEXT NOT NULL, songId TEXT NOT NULL, `order` INTEGER NOT NULL, " +
                    "PRIMARY KEY(playlistId, songId, `order`))",
                "INSERT INTO playlist_song_cross_ref_new (playlistId, songId, `order`) " +
                    "SELECT playlistId, songId, `order` FROM playlist_song_cross_ref " +
                    "GROUP BY playlistId, songId, `order`",
                "DROP TABLE playlist_song_cross_ref",
                "ALTER TABLE playlist_song_cross_ref_new RENAME TO playlist_song_cross_ref",
                "CREATE INDEX IF NOT EXISTS index_playlist_song_cross_ref_playlistId_songId_order " +
                    "ON playlist_song_cross_ref (playlistId, songId, `order`)"
            ),
            // Schema-only version bump; no DDL changes required.
            migration(21, 22),
            migration(22, 23, "ALTER TABLE songs ADD COLUMN isTranscoded INTEGER NOT NULL DEFAULT 0"),
            migration(23, 24, "CREATE INDEX IF NOT EXISTS `index_albums_artistId` ON `albums` (`artistId`)"),
            migration(
                24, 25,
                "ALTER TABLE songs ADD COLUMN discNumber INTEGER DEFAULT NULL",
                "CREATE INDEX IF NOT EXISTS `index_songs_albumId_discNumber_track` " +
                    "ON `songs` (`albumId`, `discNumber`, `track`)",
                "ALTER TABLE albums ADD COLUMN discTitlesJson TEXT DEFAULT NULL"
            ),
            migration(
                25, 26,
                // 启用外键约束前先剔除历史孤儿行，避免迁移期重插触发 CONSTRAINT 异常
                "DELETE FROM `album_list_items` WHERE `albumId` NOT IN (SELECT `id` FROM `albums`)",
                "DELETE FROM `playlist_song_cross_ref` " +
                    "WHERE `playlistId` NOT IN (SELECT `id` FROM `playlists`) OR `songId` NOT IN (SELECT `id` FROM `songs`)",
                "DELETE FROM `playback_queue` WHERE `songId` NOT IN (SELECT `id` FROM `songs`)",
                "CREATE TABLE IF NOT EXISTS `album_list_items_new` (" +
                    "`listType` TEXT NOT NULL, `albumId` TEXT NOT NULL, `orderIndex` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`listType`, `albumId`), " +
                    "FOREIGN KEY(`albumId`) REFERENCES `albums`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                "INSERT INTO `album_list_items_new` (`listType`, `albumId`, `orderIndex`) " +
                    "SELECT `listType`, `albumId`, `orderIndex` FROM `album_list_items`",
                "DROP TABLE `album_list_items`",
                "ALTER TABLE `album_list_items_new` RENAME TO `album_list_items`",
                "CREATE INDEX IF NOT EXISTS `index_album_list_items_albumId` ON `album_list_items` (`albumId`)",
                "CREATE TABLE IF NOT EXISTS `playlist_song_cross_ref_new` (" +
                    "`playlistId` TEXT NOT NULL, `songId` TEXT NOT NULL, `order` INTEGER NOT NULL, " +
                    "PRIMARY KEY(`playlistId`, `songId`, `order`), " +
                    "FOREIGN KEY(`playlistId`) REFERENCES `playlists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                    "FOREIGN KEY(`songId`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                "INSERT INTO `playlist_song_cross_ref_new` (`playlistId`, `songId`, `order`) " +
                    "SELECT `playlistId`, `songId`, `order` FROM `playlist_song_cross_ref`",
                "DROP TABLE `playlist_song_cross_ref`",
                "ALTER TABLE `playlist_song_cross_ref_new` RENAME TO `playlist_song_cross_ref`",
                "CREATE INDEX IF NOT EXISTS `index_playlist_song_cross_ref_playlistId_songId_order` " +
                    "ON `playlist_song_cross_ref` (`playlistId`, `songId`, `order`)",
                "CREATE INDEX IF NOT EXISTS `index_playlist_song_cross_ref_songId` ON `playlist_song_cross_ref` (`songId`)",
                "CREATE TABLE IF NOT EXISTS `playback_queue_new` (" +
                    "`orderIndex` INTEGER NOT NULL, `songId` TEXT NOT NULL, PRIMARY KEY(`orderIndex`), " +
                    "FOREIGN KEY(`songId`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                "INSERT INTO `playback_queue_new` (`orderIndex`, `songId`) " +
                    "SELECT `orderIndex`, `songId` FROM `playback_queue`",
                "DROP TABLE `playback_queue`",
                "ALTER TABLE `playback_queue_new` RENAME TO `playback_queue`",
                "CREATE INDEX IF NOT EXISTS `index_playback_queue_songId` ON `playback_queue` (`songId`)"
            ),
            migration(
                26, 27,
                "DROP INDEX IF EXISTS `index_songs_albumId_track`",
                "CREATE INDEX IF NOT EXISTS `index_songs_coverArt` ON `songs` (`coverArt`)",
                "CREATE INDEX IF NOT EXISTS `index_songs_parent` ON `songs` (`parent`)",
                "CREATE INDEX IF NOT EXISTS `index_songs_isFullyCached` ON `songs` (`isFullyCached`)",
                "CREATE INDEX IF NOT EXISTS `index_songs_title` ON `songs` (`title`)",
                "DROP INDEX IF EXISTS `index_playlist_song_cross_ref_playlistId_songId_order`",
                "CREATE INDEX IF NOT EXISTS `index_playlist_song_cross_ref_playlistId_order` " +
                    "ON `playlist_song_cross_ref` (`playlistId`, `order`)"
            ),
            migration(
                28, 29,
                "ALTER TABLE `songs` ADD COLUMN `starredOrder` INTEGER DEFAULT NULL",
                "DROP INDEX IF EXISTS `index_songs_starred`",
                "CREATE INDEX IF NOT EXISTS `index_songs_starred_starredOrder` ON `songs` (`starred`, `starredOrder`)",
                "CREATE TABLE IF NOT EXISTS `artist_album_cross_ref` (" +
                    "`artistId` TEXT NOT NULL, `albumId` TEXT NOT NULL, " +
                    "PRIMARY KEY(`artistId`, `albumId`), " +
                    "FOREIGN KEY(`artistId`) REFERENCES `artists`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE , " +
                    "FOREIGN KEY(`albumId`) REFERENCES `albums`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
                "CREATE INDEX IF NOT EXISTS `index_artist_album_cross_ref_albumId` " +
                    "ON `artist_album_cross_ref` (`albumId`)"
            )
        )
    }
}
