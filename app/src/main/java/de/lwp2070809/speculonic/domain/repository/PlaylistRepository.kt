package de.lwp2070809.speculonic.domain.repository

import androidx.room.withTransaction
import de.lwp2070809.speculonic.data.db.AppDatabase
import de.lwp2070809.speculonic.data.db.entities.PlaylistEntity
import de.lwp2070809.speculonic.data.db.entities.PlaylistSongCrossRef
import de.lwp2070809.speculonic.network.api.SubsonicService
import de.lwp2070809.speculonic.network.model.Playlist
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.network.model.ensureOk
import de.lwp2070809.speculonic.util.LogManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class PlaylistRepository(
    private val api: SubsonicService,
    private val database: AppDatabase,
    private val authManager: AuthManager
) {
    private val musicDao = database.musicDao()
    private val mutex = Mutex()

    enum class PlaylistRemovalOutcome {
        REMOVED,
        CONFLICT_REFRESHED,
        NOT_FOUND,
        FAILED
    }

    suspend fun getPlaylists(forceRefresh: Boolean = false, hasLocalData: Boolean): List<Playlist> {
        val cached = musicDao.getPlaylists()
        val shouldRefresh = forceRefresh || (cached.isEmpty() && !hasLocalData)
        if (!shouldRefresh && cached.isNotEmpty()) {
            return cached.map(EntityMapper::toPlaylist)
        }

        val (u, t, s) = authManager.getAuthParams(forceRefresh = forceRefresh)
        return try {
            val response = api.getPlaylists(u, t, s)
            response.response.ensureOk()
            persistSyncedPlaylists(response.response.playlists?.playlist ?: emptyList(), cached)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (forceRefresh) throw e
            cached.map(EntityMapper::toPlaylist)
        }
    }

    private suspend fun persistSyncedPlaylists(
        list: List<Playlist>,
        cached: List<PlaylistEntity>
    ): List<Playlist> {
        if (list.isNotEmpty()) {
            val cachedMap = cached.associateBy { it.id }
            list.chunked(BATCH_CHUNK_SIZE).forEach { chunk ->
                musicDao.insertPlaylists(chunk.map { EntityMapper.playlistToEntity(it, cachedMap[it.id]) })
            }
        }
        val serverIds = list.map { it.id }
        if (serverIds.isEmpty()) musicDao.clearAllPlaylists() else musicDao.deletePlaylistsNotIn(serverIds)
        return musicDao.getPlaylists().map(EntityMapper::toPlaylist)
    }

    suspend fun getPlaylist(id: String, forceRefresh: Boolean = false): List<Song> {
        val cached = musicDao.getSongsByPlaylist(id)
        if (!forceRefresh && cached.isNotEmpty()) {
            return cached.map(EntityMapper::toSong)
        }
        return try {
            persistRemotePlaylist(id, fetchRemotePlaylist(id, forceRefresh))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (e is PlaylistNotFoundException) {
                LogManager.w("PlaylistRepository: playlist id=$id not found on server (cleaned locally)")
            } else {
                LogManager.e("PlaylistRepository: getPlaylist failed for id=$id", e)
            }
            throw e
        }
    }

    private suspend fun persistRemotePlaylist(id: String, playlistInfo: Playlist): List<Song> =
        database.withTransaction {
            val finalPlaylistEntity = EntityMapper.playlistToEntity(
                playlist = playlistInfo,
                local = musicDao.getPlaylistById(id),
                songCountOverride = playlistInfo.entry.size
            )
            // getPlaylist 条目可能省略 starred，取消收藏仅以权威 getStarred2 同步为准
            val entities = EntityMapper.mergeSongsPreservingLocal(playlistInfo.entry, musicDao)
            val refs = playlistInfo.entry.mapIndexed { index, song ->
                PlaylistSongCrossRef(playlistId = id, songId = song.id, order = index)
            }
            musicDao.syncPlaylistWithSongs(playlist = finalPlaylistEntity, songs = entities, refs = refs)
            entities.map(EntityMapper::toSong)
        }

    private suspend fun fetchRemotePlaylist(id: String, forceRefresh: Boolean): Playlist {
        val (u, t, s) = authManager.getAuthParams(forceRefresh = forceRefresh)
        val response = api.getPlaylist(id, u, t, s)
        if (response.response.status != "ok") {
            val err = response.response.error
            if (err?.code == SUBSONIC_ERROR_NOT_FOUND) {
                musicDao.deletePlaylistWithSongs(id)
                throw PlaylistNotFoundException(id, err.message)
            }
            error(err?.message ?: "Subsonic server returned status: ${response.response.status}")
        }
        return response.response.playlist ?: error("Playlist data is missing in server response")
    }

    fun getPlaylistsFlow(): Flow<List<Playlist>> =
        musicDao.getPlaylistsFlow().map { it.map(EntityMapper::toPlaylist) }

    fun getPinnedPlaylistsFlow(): Flow<List<Playlist>> =
        musicDao.getPinnedPlaylistsFlow().map { it.map(EntityMapper::toPlaylist) }

    fun getPlaylistByIdFlow(id: String): Flow<Playlist?> =
        musicDao.getPlaylistByIdFlow(id).map { it?.let(EntityMapper::toPlaylist) }

    suspend fun getCachedPlaylist(id: String): Playlist? =
        musicDao.getPlaylistById(id)?.let(EntityMapper::toPlaylist)

    suspend fun getCachedPlaylistSongs(id: String): List<Song> =
        musicDao.getSongsByPlaylist(id).map(EntityMapper::toSong)

    suspend fun togglePlaylistPinned(playlistId: String, pinned: Boolean) =
        musicDao.updatePlaylistPinned(playlistId, pinned)

    suspend fun createPlaylist(name: String, songIds: List<String>? = null, hasLocalData: Boolean): Boolean {
        val safeName = name.trim().take(100).replace(Regex("[\\p{Cntrl}]"), "")
        if (safeName.isEmpty()) return false
        val (u, t, s) = authManager.getAuthParams()
        return try {
            val response = api.createPlaylist(safeName, songIds, u, t, s)
            val success = response.response.status == "ok"
            if (success) {
                val playlist = response.response.playlist
                if (playlist != null) {
                    musicDao.insertPlaylists(listOf(EntityMapper.playlistToEntity(playlist)))
                } else {
                    getPlaylists(forceRefresh = true, hasLocalData = hasLocalData)
                }
            }
            success
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            false
        }
    }

    suspend fun deletePlaylist(id: String): Boolean {
        val (u, t, s) = authManager.getAuthParams()
        return try {
            val response = api.deletePlaylist(id, u, t, s)
            val success = response.response.status == "ok"
            if (success) musicDao.deletePlaylistWithSongs(id)
            success
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            false
        }
    }

    suspend fun addToPlaylist(playlistId: String, songId: String, hasLocalData: Boolean): Boolean = mutex.withLock {
        val (u, t, s) = authManager.getAuthParams()
        return try {
            val response = api.updatePlaylist(playlistId, u, t, s, songIdToAdd = songId)
            val success = response.response.status == "ok"
            if (success) {
                getPlaylist(playlistId, forceRefresh = true)
                getPlaylists(forceRefresh = true, hasLocalData = hasLocalData)
            }
            success
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            false
        }
    }

    suspend fun removeFromPlaylist(
        playlistId: String,
        songId: String,
        fallbackIndex: Int,
        selectedSongs: List<Song>,
        hasLocalData: Boolean
    ): PlaylistRemovalOutcome = mutex.withLock {
        return try {
            val remotePlaylist = fetchRemotePlaylist(playlistId, forceRefresh = true)
            val actualIndex = resolvePlaylistRemoval(selectedSongs, remotePlaylist.entry, songId, fallbackIndex)
            if (actualIndex == null) {
                persistRemotePlaylist(playlistId, remotePlaylist)
                return@withLock PlaylistRemovalOutcome.CONFLICT_REFRESHED
            }
            val (u, t, s) = authManager.getAuthParams()
            // Subsonic updatePlaylist only accepts an index for removal, with no track ID
            // or revision precondition. Another client can still change the order after our read.
            val response = api.updatePlaylist(playlistId, u, t, s, songIndexToRemove = actualIndex)
            if (response.response.status == "ok") {
                getPlaylist(playlistId, forceRefresh = true)
                getPlaylists(forceRefresh = true, hasLocalData = hasLocalData)
                PlaylistRemovalOutcome.REMOVED
            } else {
                PlaylistRemovalOutcome.FAILED
            }
        } catch (e: PlaylistNotFoundException) {
            LogManager.w("PlaylistRepository: playlist id=$playlistId not found during removal", e)
            PlaylistRemovalOutcome.NOT_FOUND
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            LogManager.e("PlaylistRepository: removeFromPlaylist failed for id=$playlistId", e)
            PlaylistRemovalOutcome.FAILED
        }
    }

    internal companion object {
        const val SUBSONIC_ERROR_NOT_FOUND = 70
        const val BATCH_CHUNK_SIZE = 500

        internal fun resolvePlaylistRemoval(
            selectedSongs: List<Song>,
            currentSongs: List<Song>,
            songId: String,
            index: Int
        ): Int? {
            if (currentSongs.getOrNull(index)?.id == songId &&
                selectedSongs.size == currentSongs.size &&
                selectedSongs.indices.all { selectedSongs[it].id == currentSongs[it].id }
            ) return index
            return currentSongs.indices.singleOrNull { currentSongs[it].id == songId }
        }
    }
}
