package de.lwp2070809.speculonic.domain.repository

import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.map
import androidx.room.withTransaction
import de.lwp2070809.speculonic.data.db.AppDatabase
import de.lwp2070809.speculonic.data.db.dao.MusicDao
import de.lwp2070809.speculonic.data.db.entities.AlbumEntity
import de.lwp2070809.speculonic.network.api.SubsonicService
import de.lwp2070809.speculonic.network.model.Album
import de.lwp2070809.speculonic.network.model.Artist
import de.lwp2070809.speculonic.network.model.SearchResult3
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.network.model.ensureOk
import de.lwp2070809.speculonic.util.LogManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

class MediaRepository(
    private val api: SubsonicService,
    private val musicDao: MusicDao,
    private val authManager: AuthManager,
    private val database: AppDatabase
) {
    private val albumListHelper = AlbumListSyncHelper(
        api = api,
        musicDao = musicDao,
        authManager = authManager,
        runInTransaction = { block -> database.withTransaction { block() } }
    )

    fun getArtistsFlow(): Flow<List<Artist>> =
        musicDao.getAllArtistsFlow().mapItemsDistinct(EntityMapper::toArtist)

    suspend fun getArtistDetails(id: String, forceRefresh: Boolean = false): Pair<Artist?, List<Album>> {
        val artistEntity = musicDao.getArtistById(id)
        val albums = musicDao.getAlbumsByArtist(id).map { EntityMapper.toAlbum(it) }
        if (forceRefresh || (artistEntity == null && albums.isEmpty())) {
            fetchAndPersistArtistDetails(id, forceRefresh, albums)?.let { return it }
        }
        return Pair(artistEntity?.let(EntityMapper::toArtist), albums)
    }

    private suspend fun fetchAndPersistArtistDetails(
        id: String,
        forceRefresh: Boolean,
        fallbackAlbums: List<Album>
    ): Pair<Artist?, List<Album>>? {
        val (u, t, s) = authManager.getAuthParams(forceRefresh = forceRefresh)
        return try {
            val response = api.getArtist(id, u, t, s)
            response.response.ensureOk()
            val artist = response.response.artist ?: return null
            val resolvedAlbumCount = artist.album.ifEmpty { fallbackAlbums }.size
            persistArtistAndAlbums(artist, resolvedAlbumCount)
            val persistedArtist = musicDao.getArtistById(id)?.let(EntityMapper::toArtist) ?: artist
            val persistedAlbums = musicDao.getAlbumsByArtist(id).map(EntityMapper::toAlbum)
            Pair(persistedArtist, persistedAlbums)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            LogManager.e("MediaRepository: getArtist failed", e)
            if (forceRefresh) throw e
            null
        }
    }

    private suspend fun persistArtistAndAlbums(artist: Artist, resolvedAlbumCount: Int) {
        val distinctAlbums = artist.album.distinctBy { it.id }
        database.withTransaction {
            musicDao.insertArtists(listOf(EntityMapper.artistToEntity(artist, resolvedAlbumCount)))
            if (distinctAlbums.isNotEmpty()) {
                val existingMap = musicDao.getAlbumsByIds(distinctAlbums.map { it.id }).associateBy { it.id }
                val albumEntities = distinctAlbums.map { album ->
                    val existing = existingMap[album.id]
                    val resolvedAlbum = if (album.artistId.isNullOrBlank()) {
                        album.copy(artistId = existing?.artistId?.takeIf { it.isNotBlank() } ?: artist.id)
                    } else {
                        album
                    }
                    EntityMapper.albumToEntity(resolvedAlbum, existing = existing)
                }
                albumEntities.chunked(500).forEach { musicDao.insertAlbums(it) }
                musicDao.replaceArtistAlbumCrossRefs(artist.id, distinctAlbums.map { it.id })
            } else if (artist.albumCount == 0) {
                musicDao.deleteArtistAlbumCrossRefs(artist.id)
            }
        }
    }

    suspend fun getCachedArtistDetails(id: String): Pair<Artist?, List<Album>> {
        val artistEntity = musicDao.getArtistById(id)
        val albums = musicDao.getAlbumsByArtist(id).map { EntityMapper.toAlbum(it) }
        return Pair(artistEntity?.let(EntityMapper::toArtist), albums)
    }

    fun getAlbumsByListTypeFlow(type: String): Flow<List<Album>> =
        musicDao.getAlbumsByListTypeFlow(type).mapItemsDistinct(EntityMapper::toAlbum)

    suspend fun getAlbumList(
        type: String = "newest",
        size: Int = 20,
        offset: Int = 0,
        forceRefresh: Boolean = false,
        hasLocalData: Boolean
    ): List<Album> {
        if (forceRefresh) return refreshAlbumList(type, size, offset)
        val cached = musicDao.getAlbumsByListType(type)
        if (cached.size > offset) {
            return cached.drop(offset).take(size).map { EntityMapper.toAlbum(it) }
        }
        if (offset > 0 || !hasLocalData || type == "random") {
            return refreshAlbumList(type, size, offset)
        }
        return emptyList()
    }

    suspend fun refreshAlbumList(type: String = "newest", size: Int = 20, offset: Int = 0): List<Album> = try {
        albumListHelper.fetchAndPersistPage(type, size, offset)
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        LogManager.e("MediaRepository: refreshAlbumList failed for $type", e)
        throw e
    }

    suspend fun refreshAllAlbums(): List<String> = try {
        albumListHelper.syncAllAlbums(type = "alphabeticalByName", persistListItems = false)
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        LogManager.e("MediaRepository: refreshAllAlbums failed", e)
        throw e
    }

    suspend fun getAlbumsWithoutSongs(albumIds: List<String>): List<String> = musicDao.getAlbumsWithoutSongs(albumIds)

    suspend fun getAlbum(id: String, forceRefresh: Boolean = false): Album? {
        val cachedSongs = musicDao.getSongsByAlbum(id)
        val albumEntity = musicDao.getAlbumById(id)
        val shouldRefresh = forceRefresh || cachedSongs.isEmpty() || albumEntity == null
        if (!shouldRefresh) {
            return EntityMapper.toAlbum(albumEntity, cachedSongs.map(EntityMapper::toSong))
        }

        val (u, t, s) = authManager.getAuthParams(forceRefresh = forceRefresh)
        return try {
            val response = api.getAlbum(id, u, t, s)
            response.response.ensureOk()
            val album = response.response.album
            if (album != null) {
                check(album.id == id) { "Mismatched album response for $id" }
                val completeness = evaluateAlbumCompleteness(album.songCount, album.song)
                check(!(forceRefresh && cachedSongs.isNotEmpty() && completeness.isKnownIncomplete)) {
                    "Incomplete album response for $id"
                }
                database.withTransaction {
                    persistFetchedAlbum(
                        albumId = id,
                        album = album,
                        existingAlbum = musicDao.getAlbumById(id),
                        detachRemoved = forceRefresh && completeness.canDetachRemoved
                    )
                }
            }
            album
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (forceRefresh) throw e
            albumEntity?.let { EntityMapper.toAlbum(it, cachedSongs.map(EntityMapper::toSong)) }
        }
    }

    private suspend fun persistFetchedAlbum(
        albumId: String,
        album: Album,
        existingAlbum: AlbumEntity?,
        detachRemoved: Boolean
    ) {
        musicDao.insertAlbums(
            listOf(EntityMapper.albumToEntity(album, existing = existingAlbum))
        )
        val entities = EntityMapper.mergeSongsPreservingLocal(album.song, musicDao, albumIdOverride = albumId)
        if (detachRemoved) {
            val removedIds = musicDao.getSongIdsByAlbum(albumId) - album.song.mapTo(HashSet()) { it.id }
            removedIds.chunked(500).forEach { musicDao.detachAlbumSongs(albumId, it) }
        }
        entities.chunked(500).forEach { musicDao.insertSongs(it) }
    }

    suspend fun getCachedAlbum(id: String): Album? {
        val albumEntity = musicDao.getAlbumById(id) ?: return null
        val cachedSongs = musicDao.getSongsByAlbum(id)
        return EntityMapper.toAlbum(albumEntity, cachedSongs.map(EntityMapper::toSong))
    }

    suspend fun refreshArtists() {
        val (u, t, s) = authManager.getAuthParams(forceRefresh = true)
        try {
            val response = api.getArtists(u, t, s)
            val artists = response.response.ensureOk().artists ?: return
            val allArtists = artists.index.flatMap { it.artist }.distinctBy { it.id }
            if (allArtists.isNotEmpty()) {
                allArtists.chunked(500).forEach { chunk ->
                    musicDao.insertArtists(chunk.map { EntityMapper.artistToEntity(it) })
                }
                musicDao.repairAndCount()
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            LogManager.e("MediaRepository: refreshArtists failed", e)
            throw e
        }
    }

    fun getAllAlbumsFlow(): Flow<List<Album>> =
        musicDao.getAllAlbumsFlow().mapItemsDistinct(EntityMapper::toAlbum)

    fun getSongsByAlbumFlow(albumId: String): Flow<List<Song>> =
        musicDao.getSongsByAlbumFlow(albumId).mapItemsDistinct(EntityMapper::toSong)

    fun getSongsByPlaylistFlow(playlistId: String): Flow<List<Song>> =
        musicDao.getSongsByPlaylistFlow(playlistId).mapItemsDistinct(EntityMapper::toSong)

    fun getSongByIdFlow(songId: String): Flow<Song?> =
        musicDao.getSongByIdFlow(songId).map { it?.let(EntityMapper::toSong) }.distinctUntilChanged()

    fun getAlbumByIdFlow(albumId: String): Flow<Album?> =
        musicDao.getAlbumByIdFlow(albumId).map { it?.let(EntityMapper::toAlbum) }.distinctUntilChanged()

    fun getAllSongsPaged(): Flow<PagingData<Song>> = Pager(
        config = PagingConfig(pageSize = 50, enablePlaceholders = false)
    ) {
        musicDao.getAllSongsPagingSource()
    }.flow.map { pagingData -> pagingData.map(EntityMapper::toSong) }

    suspend fun search(query: String): SearchResult3 {
        val (u, t, s) = authManager.getAuthParams()
        return try {
            val response = api.search3(query, u = u, t = t, s = s)
            response.response.ensureOk()
            val results = response.response.searchResult3 ?: SearchResult3()
            val existingMap = results.song.map { it.id }.distinct()
                .chunked(500)
                .flatMap { musicDao.getSearchSongMetadata(it) }
                .associateBy { it.id }
            results.copy(song = results.song.map { song ->
                val local = existingMap[song.id]
                song.copy(
                    localUri = local?.localUri,
                    isFullyCached = local?.isFullyCached ?: false,
                    isTranscoded = local?.isTranscoded ?: false
                )
            })
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            LogManager.e("MediaRepository: search failed for query '$query'", e)
            throw e
        }
    }

    suspend fun searchLocal(query: String): SearchResult3 {
        val normalized = query.trim()
        if (normalized.isEmpty()) return SearchResult3()
        val escaped = normalized.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
        return withContext(Dispatchers.IO) {
            coroutineScope {
                val artistsDeferred = async {
                    musicDao.searchArtistsLocal(escaped, SEARCH_ARTIST_LIMIT).map(EntityMapper::toArtist)
                }
                val albumsDeferred = async {
                    musicDao.searchAlbumsLocal(escaped, SEARCH_ALBUM_LIMIT).map { EntityMapper.toAlbum(it) }
                }
                val songsDeferred = async {
                    musicDao.searchSongsLocal(escaped, SEARCH_SONG_LIMIT).map(EntityMapper::toSong)
                }
                SearchResult3(
                    artist = artistsDeferred.await(),
                    album = albumsDeferred.await(),
                    song = songsDeferred.await()
                )
            }
        }
    }

    internal data class AlbumCompleteness(
        val isKnownIncomplete: Boolean,
        val canDetachRemoved: Boolean
    )

    internal companion object {
        const val SEARCH_ARTIST_LIMIT = 20
        const val SEARCH_ALBUM_LIMIT = 20
        const val SEARCH_SONG_LIMIT = 100

        internal fun evaluateAlbumCompleteness(songCount: Int?, songs: List<Song>): AlbumCompleteness {
            val distinctSize = songs.distinctBy { it.id }.size
            return AlbumCompleteness(
                isKnownIncomplete = songCount != null && distinctSize < songCount,
                canDetachRemoved = songCount != null && distinctSize >= songCount
            )
        }
    }
}
