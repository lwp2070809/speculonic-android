package de.lwp2070809.speculonic.data.db.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "artists")
data class ArtistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val coverArt: String? = null,
    val albumCount: Int = 0,
    val lastUpdated: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "albums",
    indices = [
        Index(value = ["artistId"])
    ]
)
data class AlbumEntity(
    @PrimaryKey val id: String,
    val name: String,
    val artist: String? = null,
    val artistId: String? = null,
    val coverArt: String? = null,
    val songCount: Int = 0,
    val duration: Long = 0,
    val year: Int? = null,
    val genre: String? = null,
    val starred: Boolean = false,
    val created: String? = null,
    val discTitlesJson: String? = null,
    val lastUpdated: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "artist_album_cross_ref",
    primaryKeys = ["artistId", "albumId"],
    foreignKeys = [
        ForeignKey(
            entity = ArtistEntity::class,
            parentColumns = ["id"],
            childColumns = ["artistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = AlbumEntity::class,
            parentColumns = ["id"],
            childColumns = ["albumId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["albumId"])]
)
data class ArtistAlbumCrossRef(
    val artistId: String,
    val albumId: String
)

@Entity(
    tableName = "album_list_items",
    primaryKeys = ["listType", "albumId"],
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
data class AlbumListItemEntity(
    val listType: String, 
    val albumId: String,
    val orderIndex: Int
)

@Entity(
    tableName = "songs",
    indices = [
        Index(value = ["albumId", "discNumber", "track"]),
        Index(value = ["artistId", "title"]),
        Index(value = ["starred", "starredOrder"]),
        Index(value = ["coverArt"]),
        Index(value = ["isFullyCached"]),
        Index(value = ["title"])
    ]
)
data class SongEntity(
    @PrimaryKey val id: String,
    val albumId: String? = null,
    val artistId: String? = null,
    val title: String,
    val album: String? = null,
    val artist: String? = null,
    val discNumber: Int? = null,
    val track: Int? = null,
    val year: Int? = null,
    val genre: String? = null,
    val coverArt: String? = null,
    val size: Long? = null,
    val suffix: String? = null,
    val contentType: String? = null,
    val duration: Int? = null,
    val bitRate: Int? = null,
    val path: String? = null,
    val md5: String? = null,
    val isVideo: Boolean = false,
    val starred: Boolean = false,
    val starredOrder: Int? = null,
    val localUri: String? = null, 
    val isFullyCached: Boolean = false,
    val isTranscoded: Boolean = false,
    val lastUpdated: Long = System.currentTimeMillis()
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val comment: String? = null,
    val owner: String? = null,
    val `public`: Boolean = false,
    val songCount: Int = 0,
    val duration: Long = 0,
    val coverArt: String? = null,
    val pinned: Boolean = false,
    val lastUpdated: Long = System.currentTimeMillis()
)


@Entity(
    tableName = "playlist_song_cross_ref",
    primaryKeys = ["playlistId", "songId", "order"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["playlistId", "order"]),
        Index(value = ["songId"])
    ]
)
data class PlaylistSongCrossRef(
    val playlistId: String,
    val songId: String,
    val order: Int
)

@Entity(
    tableName = "playback_queue",
    foreignKeys = [
        ForeignKey(
            entity = SongEntity::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["songId"])]
)
data class PlaybackQueueEntity(
    @PrimaryKey val orderIndex: Int,
    val songId: String
)

@Entity(tableName = "sync_temp_ids", primaryKeys = ["id", "type"])
data class SyncTempIdEntity(
    val id: String,
    val type: String 
)

data class SongMetadata(
    val id: String,
    val localUri: String?,
    val isFullyCached: Boolean,
    val isTranscoded: Boolean = false,
    val starred: Boolean,
    val lastUpdated: Long,
    val starredOrder: Int? = null
)

data class SearchSongState(
    val id: String,
    val localUri: String?,
    val isFullyCached: Boolean,
    val isTranscoded: Boolean,
    val starred: Boolean
)

data class SongCleanupTarget(
    val id: String,
    val localUri: String?
)
