package de.lwp2070809.speculonic.domain.repository

import androidx.room.withTransaction
import de.lwp2070809.speculonic.data.db.AppDatabase
import de.lwp2070809.speculonic.data.db.entities.AlbumEntity
import de.lwp2070809.speculonic.data.db.entities.AlbumListItemEntity
import de.lwp2070809.speculonic.network.api.SubsonicService
import de.lwp2070809.speculonic.network.model.Album
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.network.model.Starred2Response
import de.lwp2070809.speculonic.network.model.ensureOk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class UserActionRepository(
    private val api: SubsonicService,
    private val database: AppDatabase,
    private val authManager: AuthManager
) {
    private val musicDao = database.musicDao()

    // 对同曲目/同专辑的收藏/取消收藏请求按 id 分片串行化，防止快速双击时慢请求反向覆盖最新状态
    private val songStarMutexes = Array(64) { Mutex() }
    private val albumStarMutexes = Array(32) { Mutex() }

    private fun songStarMutex(id: String): Mutex =
        songStarMutexes[(id.hashCode() and Int.MAX_VALUE) % songStarMutexes.size]

    private fun albumStarMutex(id: String): Mutex =
        albumStarMutexes[(id.hashCode() and Int.MAX_VALUE) % albumStarMutexes.size]

    suspend fun getStarred(forceRefresh: Boolean = false): List<Song> = getStarredData(forceRefresh).song

    suspend fun refreshStarredData(forceRefresh: Boolean = false): Starred2Response = getStarredData(forceRefresh)

    private suspend fun getStarredData(forceRefresh: Boolean = false): Starred2Response {
        val cachedSongs = musicDao.getStarredSongs()
        val cachedAlbums = musicDao.getStarredAlbums()
        if (!forceRefresh && (cachedSongs.isNotEmpty() || cachedAlbums.isNotEmpty())) {
            return Starred2Response(
                song = cachedSongs.map(EntityMapper::toSong),
                album = cachedAlbums.map { EntityMapper.toAlbum(it) }
            )
        }

        val (u, t, s) = authManager.getAuthParams(forceRefresh = forceRefresh)
        return try {
            val response = api.getStarred2(u, t, s)
            response.response.ensureOk()
            val starred2 = response.response.starred2 ?: Starred2Response()

            database.withTransaction {
                val starredSongs = starred2.song.distinctBy { it.id }
                val starredOrderById = starredSongs.withIndex().associate { (index, song) -> song.id to index }
                val songEntities = EntityMapper.mergeSongsPreservingLocal(
                    songs = starredSongs,
                    musicDao = musicDao,
                    forceStarred = true,
                    starredOrderById = starredOrderById
                )
                val (albumEntities, listItems) = buildStarredAlbumsPayload(starred2.album.distinctBy { it.id })
                musicDao.syncStarredData(songEntities, albumEntities, listItems)
            }

            Starred2Response(
                song = musicDao.getStarredSongs().map(EntityMapper::toSong),
                album = musicDao.getStarredAlbums().map { EntityMapper.toAlbum(it) }
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (forceRefresh) throw e
            Starred2Response(
                song = cachedSongs.map(EntityMapper::toSong),
                album = cachedAlbums.map { EntityMapper.toAlbum(it) }
            )
        }
    }

    private suspend fun buildStarredAlbumsPayload(
        albums: List<Album>
    ): Pair<List<AlbumEntity>, List<AlbumListItemEntity>> {
        if (albums.isEmpty()) return emptyList<AlbumEntity>() to emptyList()
        val albumEntities = mutableListOf<AlbumEntity>()
        val listItems = mutableListOf<AlbumListItemEntity>()
        val currentTime = System.currentTimeMillis()

        albums.chunked(500).forEachIndexed { chunkIndex, chunk ->
            val existingAlbumsMap = musicDao.getAlbumsByIds(chunk.map { it.id }).associateBy { it.id }
            chunk.forEachIndexed { index, album ->
                val existing = existingAlbumsMap[album.id]
                val entity = EntityMapper.albumToEntity(album, existing = existing, isStarred = true)
                val updatedEntity = if (album.starred == null && (existing?.lastUpdated ?: 0L) > 0L) {
                    entity.copy(lastUpdated = currentTime)
                } else {
                    entity
                }
                albumEntities.add(updatedEntity)
                listItems.add(AlbumListItemEntity("starred", album.id, chunkIndex * 500 + index))
            }
        }
        return albumEntities to listItems
    }

    suspend fun starSong(id: String, star: Boolean): Boolean = songStarMutex(id).withLock {
        val existing = musicDao.getSongById(id)
        val rollbackStar = existing?.starred ?: !star
        val rollbackOrder = existing?.starredOrder
        val rollbackLastUpdated = existing?.lastUpdated ?: System.currentTimeMillis()
        executeOptimisticStar(
            id = id,
            star = star,
            applyLocal = { musicDao.setSongStarredStatus(id, star, System.currentTimeMillis()) },
            rollbackLocal = { musicDao.updateSongStarred(id, rollbackStar, rollbackOrder, rollbackLastUpdated) }
        )
    }

    suspend fun starAlbum(id: String, star: Boolean): Boolean = albumStarMutex(id).withLock {
        val existing = musicDao.getAlbumById(id)
        val rollbackStar = existing?.starred ?: !star
        val rollbackOrder = musicDao.getStarredAlbumOrder(id)
        val rollbackLastUpdated = existing?.lastUpdated ?: System.currentTimeMillis()
        val currentTime = System.currentTimeMillis()
        executeOptimisticStar(
            id = id,
            star = star,
            applyLocal = { musicDao.setAlbumStarredStatus(id, star, currentTime) },
            rollbackLocal = { musicDao.restoreAlbumStarredStatus(id, rollbackStar, rollbackOrder, rollbackLastUpdated) }
        )
    }

    private suspend fun executeOptimisticStar(
        id: String,
        star: Boolean,
        applyLocal: suspend () -> Unit,
        rollbackLocal: suspend () -> Unit
    ): Boolean {
        val (u, t, s) = authManager.getAuthParams()
        applyLocal()
        return try {
            val response = if (star) api.star(id, u, t, s) else api.unstar(id, u, t, s)
            val ok = response.response.status == "ok"
            if (!ok) rollbackLocal()
            ok
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                runCatching { rollbackLocal() }
            }
            throw e
        } catch (_: Exception) {
            rollbackLocal()
            false
        }
    }

    fun getStarredFlow(): Flow<List<Song>> =
        musicDao.getStarredSongsFlow().mapItemsDistinct(EntityMapper::toSong)

    fun getStarredAlbumsFlow(): Flow<List<Album>> =
        musicDao.getStarredAlbumsFlow().mapItemsDistinct(EntityMapper::toAlbum)
}
