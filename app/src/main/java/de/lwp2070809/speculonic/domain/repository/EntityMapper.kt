package de.lwp2070809.speculonic.domain.repository

import de.lwp2070809.speculonic.data.db.dao.MusicDao
import de.lwp2070809.speculonic.data.db.entities.AlbumEntity
import de.lwp2070809.speculonic.data.db.entities.ArtistEntity
import de.lwp2070809.speculonic.data.db.entities.PlaylistEntity
import de.lwp2070809.speculonic.data.db.entities.SongEntity
import de.lwp2070809.speculonic.data.db.entities.SongMetadata
import de.lwp2070809.speculonic.network.model.Album
import de.lwp2070809.speculonic.network.model.Artist
import de.lwp2070809.speculonic.network.model.DiscTitle
import de.lwp2070809.speculonic.network.model.Playlist
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.util.LogManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

data class SongEntityOverrides(
    val albumId: String? = null,
    val artistId: String? = null,
    val localUri: String? = null,
    val isCached: Boolean = false,
    val isTranscoded: Boolean? = null,
    val isStarred: Boolean? = null,
    val starredOrder: Int? = null,
    val lastUpdated: Long? = null
)

internal fun <T, R> Flow<List<T>>.mapItemsDistinct(transform: (T) -> R): Flow<List<R>> =
    map { list -> list.map(transform) }.distinctUntilChanged()

object EntityMapper {
    private val isoFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    fun toArtist(entity: ArtistEntity): Artist =
        Artist(id = entity.id, name = entity.name, coverArt = entity.coverArt, albumCount = entity.albumCount)

    fun artistToEntity(artist: Artist, fallbackAlbumCount: Int = 0): ArtistEntity =
        ArtistEntity(
            id = artist.id,
            name = artist.name,
            coverArt = artist.coverArt,
            albumCount = artist.albumCount ?: fallbackAlbumCount
        )

    fun songToEntity(
        song: Song,
        overrides: SongEntityOverrides = SongEntityOverrides()
    ): SongEntity {
        require(song.id.isNotBlank()) { "Song ID cannot be blank" }
        val serverStarredTime = song.starred?.let { parseIsoTime(it) }
        val finalStarred = overrides.isStarred ?: (song.starred != null)

        return SongEntity(
            id = song.id,
            albumId = overrides.albumId ?: song.albumId,
            artistId = overrides.artistId ?: song.artistId,
            title = song.title,
            album = song.album,
            artist = song.artist,
            discNumber = song.discNumber,
            track = song.track,
            year = song.year,
            genre = song.genre,
            coverArt = song.coverArt,
            size = song.size,
            suffix = song.suffix,
            contentType = song.contentType,
            duration = song.duration,
            bitRate = song.bitRate,
            path = song.path,
            md5 = song.md5,
            isVideo = song.isVideo ?: false,
            starred = finalStarred,
            starredOrder = if (finalStarred) overrides.starredOrder else null,
            localUri = overrides.localUri,
            isFullyCached = overrides.isCached,
            isTranscoded = overrides.isTranscoded ?: song.isTranscoded,
            lastUpdated = overrides.lastUpdated ?: serverStarredTime ?: System.currentTimeMillis()
        )
    }

    internal fun mergeSyncSong(song: Song, local: SongMetadata?, fallbackAlbumId: String? = null): SongEntity =
        songToEntity(
            song,
            SongEntityOverrides(
                albumId = song.albumId ?: fallbackAlbumId,
                localUri = local?.localUri,
                isCached = local?.isFullyCached ?: false,
                isTranscoded = local?.isTranscoded ?: false,
                starredOrder = local?.starredOrder,
                lastUpdated = if (song.starred != null && local?.starred != true) null else local?.lastUpdated
            )
        )

    internal suspend fun mergeSongsPreservingLocal(
        songs: List<Song>,
        musicDao: MusicDao,
        albumIdOverride: String? = null,
        forceStarred: Boolean = false,
        starredOrderById: Map<String, Int>? = null
    ): List<SongEntity> {
        if (songs.isEmpty()) return emptyList()
        val existingMap = songs.map { it.id }
            .chunked(500)
            .flatMap { musicDao.getSongsByIds(it) }
            .associateBy { it.id }
        return songs.map { song ->
            val local = existingMap[song.id]
            val isStarred = forceStarred || song.starred != null || local?.starred == true
            val starredOrder = when {
                !isStarred -> null
                starredOrderById != null -> starredOrderById[song.id]
                else -> local?.starredOrder
            }
            val lastUpdated = if (isStarred && local?.starred != true) null else local?.lastUpdated
            songToEntity(
                song = song,
                overrides = SongEntityOverrides(
                    albumId = albumIdOverride ?: song.albumId ?: local?.albumId,
                    artistId = song.artistId ?: local?.artistId,
                    localUri = local?.localUri,
                    isCached = local?.isFullyCached ?: false,
                    isTranscoded = local?.isTranscoded ?: false,
                    isStarred = isStarred,
                    starredOrder = starredOrder,
                    lastUpdated = lastUpdated
                )
            )
        }
    }

    fun toSong(entity: SongEntity): Song = Song(
        id = entity.id,
        title = entity.title,
        album = entity.album,
        artist = entity.artist,
        albumId = entity.albumId,
        artistId = entity.artistId,
        track = entity.track,
        discNumber = entity.discNumber,
        year = entity.year,
        genre = entity.genre,
        coverArt = entity.coverArt,
        size = entity.size,
        suffix = entity.suffix,
        contentType = entity.contentType,
        duration = entity.duration,
        bitRate = entity.bitRate,
        path = entity.path,
        md5 = entity.md5,
        isVideo = entity.isVideo,
        starred = if (entity.starred) formatIsoTime(entity.lastUpdated) else null,
        localUri = entity.localUri,
        isFullyCached = entity.isFullyCached,
        isTranscoded = entity.isTranscoded
    )

    fun albumToEntity(album: Album, existing: AlbumEntity? = null, isStarred: Boolean? = null): AlbumEntity {
        require(album.id.isNotBlank()) { "Album ID cannot be blank" }
        val serverStarredTime = album.starred?.let { parseIsoTime(it) }
        // 非权威接口可能省略 starred 字段，默认保留本地已收藏标记；取消收藏统一由 getStarred2 权威同步裁决
        val finalStarred = isStarred ?: (album.starred != null || existing?.starred == true)
        val discTitlesJson = encodeDiscTitles(album, existing?.discTitlesJson)

        return AlbumEntity(
            id = album.id,
            name = album.name,
            artist = album.artist,
            artistId = album.artistId,
            coverArt = album.coverArt,
            songCount = album.songCount ?: existing?.songCount ?: 0,
            duration = album.duration?.toLong() ?: existing?.duration ?: 0L,
            year = album.year ?: existing?.year,
            genre = album.genre ?: existing?.genre,
            starred = finalStarred,
            created = album.created ?: existing?.created,
            discTitlesJson = discTitlesJson,
            lastUpdated = serverStarredTime ?: existing?.lastUpdated ?: System.currentTimeMillis()
        )
    }

    private fun encodeDiscTitles(album: Album, fallback: String?): String? {
        if (album.discTitles.isEmpty()) return fallback
        return try {
            json.encodeToString(album.discTitles)
        } catch (e: Exception) {
            LogManager.w("EntityMapper: Failed to encode discTitles for album ${album.id}", e)
            fallback
        }
    }

    fun toAlbum(entity: AlbumEntity, songs: List<Song> = emptyList()): Album {
        val discTitles: List<DiscTitle> = entity.discTitlesJson?.let {
            try {
                json.decodeFromString<List<DiscTitle>>(it)
            } catch (e: Exception) {
                LogManager.w("EntityMapper: Failed to decode discTitles for album ${entity.id}", e)
                emptyList()
            }
        } ?: emptyList()

        return Album(
            id = entity.id,
            name = entity.name,
            artist = entity.artist,
            artistId = entity.artistId,
            coverArt = entity.coverArt,
            songCount = entity.songCount,
            duration = entity.duration.toInt(),
            year = entity.year,
            genre = entity.genre,
            starred = if (entity.starred) formatIsoTime(entity.lastUpdated) else null,
            created = entity.created,
            song = songs,
            discTitles = discTitles
        )
    }

    fun playlistToEntity(
        playlist: Playlist,
        local: PlaylistEntity? = null,
        songCountOverride: Int? = null
    ): PlaylistEntity {
        val serverCount = songCountOverride ?: playlist.songCount ?: 0
        val useLocalCount = songCountOverride == null && serverCount == 0 && (local?.songCount ?: 0) > 0
        val finalCount = if (useLocalCount) local!!.songCount else serverCount
        return PlaylistEntity(
            id = local?.id ?: playlist.id,
            name = playlist.name,
            comment = playlist.comment,
            owner = playlist.owner,
            `public` = playlist.public ?: false,
            songCount = finalCount,
            duration = playlist.duration?.toLong() ?: 0L,
            coverArt = playlist.coverArt,
            pinned = local?.pinned ?: false,
            lastUpdated = System.currentTimeMillis()
        )
    }

    fun toPlaylist(entity: PlaylistEntity): Playlist = Playlist(
        id = entity.id,
        name = entity.name,
        comment = entity.comment,
        owner = entity.owner,
        `public` = entity.`public`,
        songCount = entity.songCount,
        duration = entity.duration.toInt(),
        coverArt = entity.coverArt,
        pinned = entity.pinned
    )

    private fun parseIsoTime(isoString: String): Long? = try {
        OffsetDateTime.parse(isoString, isoFormatter).toInstant().toEpochMilli()
    } catch (e: Exception) {
        LogManager.w("EntityMapper: Failed to parse ISO timestamp: $isoString", e)
        null
    }

    private fun formatIsoTime(millis: Long): String = try {
        OffsetDateTime.ofInstant(Instant.ofEpochMilli(millis), ZoneOffset.UTC).format(isoFormatter)
    } catch (e: Exception) {
        LogManager.w("EntityMapper: Failed to format timestamp: $millis", e)
        "true"
    }
}
