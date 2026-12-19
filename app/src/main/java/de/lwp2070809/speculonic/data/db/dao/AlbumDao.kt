package de.lwp2070809.speculonic.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import de.lwp2070809.speculonic.data.db.entities.AlbumEntity
import de.lwp2070809.speculonic.data.db.entities.AlbumListItemEntity
import de.lwp2070809.speculonic.data.db.entities.ArtistAlbumCrossRef
import kotlinx.coroutines.flow.Flow

@Dao
interface AlbumDao {
    @Upsert
    suspend fun insertAlbums(albums: List<AlbumEntity>)

    @Query("SELECT * FROM albums ORDER BY name ASC")
    fun getAllAlbumsFlow(): Flow<List<AlbumEntity>>

    @Query("SELECT * FROM albums WHERE id IN (:ids)")
    suspend fun getAlbumsByIdsBatch(ids: List<String>): List<AlbumEntity>

    suspend fun getAlbumsByIds(ids: List<String>): List<AlbumEntity> {
        if (ids.isEmpty()) return emptyList()
        return ids.chunked(SQLITE_IN_CHUNK_SIZE).flatMap { getAlbumsByIdsBatch(it) }
    }

    @Upsert
    suspend fun insertAlbumListItems(items: List<AlbumListItemEntity>)

    @Query("DELETE FROM album_list_items WHERE listType = :listType")
    suspend fun deleteAlbumListItems(listType: String)

    @Transaction
    suspend fun updateAlbumList(listType: String, albums: List<AlbumEntity>, items: List<AlbumListItemEntity>) {
        albums.chunked(500).forEach { insertAlbums(it) }
        deleteAlbumListItems(listType)
        items.chunked(500).forEach { insertAlbumListItems(it) }
    }

    @Query("""
        SELECT albums.* FROM albums 
        INNER JOIN album_list_items ON albums.id = album_list_items.albumId 
        WHERE album_list_items.listType = :listType 
        ORDER BY album_list_items.orderIndex ASC
    """)
    suspend fun getAlbumsByListType(listType: String): List<AlbumEntity>

    @Query("""
        SELECT albums.* FROM albums 
        INNER JOIN album_list_items ON albums.id = album_list_items.albumId 
        WHERE album_list_items.listType = :listType 
        ORDER BY album_list_items.orderIndex ASC
    """)
    fun getAlbumsByListTypeFlow(listType: String): Flow<List<AlbumEntity>>

    @Query("""
        SELECT albums.* FROM albums 
        LEFT JOIN album_list_items ON albums.id = album_list_items.albumId AND album_list_items.listType = 'starred' 
        WHERE albums.starred = 1 
        ORDER BY CASE WHEN album_list_items.orderIndex IS NULL THEN 1 ELSE 0 END ASC,
                 album_list_items.orderIndex ASC,
                 albums.lastUpdated DESC,
                 albums.id ASC
    """)
    suspend fun getStarredAlbums(): List<AlbumEntity>

    @Query("""
        SELECT albums.* FROM albums 
        LEFT JOIN album_list_items ON albums.id = album_list_items.albumId AND album_list_items.listType = 'starred' 
        WHERE albums.starred = 1 
        ORDER BY CASE WHEN album_list_items.orderIndex IS NULL THEN 1 ELSE 0 END ASC,
                 album_list_items.orderIndex ASC,
                 albums.lastUpdated DESC,
                 albums.id ASC
    """)
    fun getStarredAlbumsFlow(): Flow<List<AlbumEntity>>

    @Query("SELECT id FROM albums WHERE id IN (:ids) AND NOT EXISTS (SELECT 1 FROM songs WHERE songs.albumId = albums.id)")
    suspend fun getAlbumsWithoutSongsBatch(ids: List<String>): List<String>

    suspend fun getAlbumsWithoutSongs(ids: List<String>): List<String> {
        if (ids.isEmpty()) return emptyList()
        return ids.chunked(SQLITE_IN_CHUNK_SIZE).flatMap { getAlbumsWithoutSongsBatch(it) }
    }

    @Query("SELECT id FROM albums WHERE starred = 1")
    suspend fun getStarredAlbumIds(): List<String>

    @Query("UPDATE albums SET starred = 0 WHERE id IN (:ids)")
    suspend fun unstarAlbumsByIdsBatch(ids: List<String>)

    @Transaction
    suspend fun unstarAlbumsByIds(ids: List<String>) {
        if (ids.isEmpty()) return
        ids.chunked(SQLITE_IN_CHUNK_SIZE).forEach { unstarAlbumsByIdsBatch(it) }
    }

    @Transaction
    suspend fun unstarAlbumsNotIn(ids: List<String>) {
        val currentStarred = getStarredAlbumIds()
        val toUnstar = currentStarred.toSet() - ids.toSet()
        if (toUnstar.isNotEmpty()) {
            unstarAlbumsByIds(toUnstar.toList())
        }
    }

    @Transaction
    suspend fun syncStarredAlbums(listType: String, albums: List<AlbumEntity>, items: List<AlbumListItemEntity>) {
        if (albums.isEmpty()) {
            clearAllAlbumStarredFlags()
            deleteAlbumListItems(listType)
        } else {
            unstarAlbumsNotIn(albums.map { it.id })
            updateAlbumList(listType, albums, items)
        }
    }

    @Query("SELECT MIN(orderIndex) FROM album_list_items WHERE listType = 'starred'")
    suspend fun getMinStarredAlbumOrder(): Int?

    @Query("SELECT orderIndex FROM album_list_items WHERE listType = 'starred' AND albumId = :albumId")
    suspend fun getStarredAlbumOrder(albumId: String): Int?

    @Query("DELETE FROM album_list_items WHERE listType = 'starred' AND albumId = :albumId")
    suspend fun deleteStarredAlbumListItem(albumId: String)

    @Query("SELECT EXISTS(SELECT 1 FROM albums WHERE id = :albumId)")
    suspend fun albumExists(albumId: String): Boolean

    @Upsert
    suspend fun insertAlbumListItem(item: AlbumListItemEntity)

    @Transaction
    suspend fun setAlbumStarredStatus(albumId: String, starred: Boolean, lastUpdated: Long) {
        updateAlbumStarred(albumId, starred, lastUpdated)
        if (starred && albumExists(albumId)) {
            val existingOrder = getStarredAlbumOrder(albumId)
            val nextOrder = existingOrder ?: ((getMinStarredAlbumOrder()?.coerceAtMost(0) ?: 0) - 1)
            insertAlbumListItem(AlbumListItemEntity("starred", albumId, nextOrder))
        } else if (!starred) {
            deleteStarredAlbumListItem(albumId)
        }
    }

    @Transaction
    suspend fun restoreAlbumStarredStatus(
        albumId: String,
        starred: Boolean,
        orderIndex: Int?,
        lastUpdated: Long
    ) {
        updateAlbumStarred(albumId, starred, lastUpdated)
        if (starred && albumExists(albumId) && orderIndex != null) {
            insertAlbumListItem(AlbumListItemEntity("starred", albumId, orderIndex))
        } else {
            deleteStarredAlbumListItem(albumId)
        }
    }

    @Upsert
    suspend fun insertArtistAlbumCrossRefs(refs: List<ArtistAlbumCrossRef>)

    @Query("DELETE FROM artist_album_cross_ref WHERE artistId = :artistId")
    suspend fun deleteArtistAlbumCrossRefs(artistId: String)

    @Transaction
    suspend fun replaceArtistAlbumCrossRefs(artistId: String, albumIds: List<String>) {
        deleteArtistAlbumCrossRefs(artistId)
        val refs = albumIds.distinct().map { ArtistAlbumCrossRef(artistId = artistId, albumId = it) }
        refs.chunked(500).forEach { insertArtistAlbumCrossRefs(it) }
    }

    @Query("UPDATE albums SET starred = 0")
    suspend fun clearAllAlbumStarredFlags()

    @Query("""
        SELECT * FROM albums
        WHERE artistId = :artistId
           OR id IN (SELECT albumId FROM artist_album_cross_ref WHERE artistId = :artistId)
        ORDER BY year DESC, name ASC, id ASC
    """)
    suspend fun getAlbumsByArtist(artistId: String): List<AlbumEntity>

    @Query("SELECT * FROM albums WHERE id = :id")
    suspend fun getAlbumById(id: String): AlbumEntity?

    @Query("SELECT * FROM albums WHERE id = :id")
    fun getAlbumByIdFlow(id: String): Flow<AlbumEntity?>

    @Query("UPDATE albums SET starred = :starred, lastUpdated = :lastUpdated WHERE id = :albumId")
    suspend fun updateAlbumStarred(albumId: String, starred: Boolean, lastUpdated: Long)

    @Query("""
        DELETE FROM albums 
        WHERE starred = 0 
        AND id NOT IN (SELECT DISTINCT albumId FROM songs WHERE albumId IS NOT NULL) 
        AND id NOT IN (SELECT DISTINCT albumId FROM album_list_items)
    """)
    suspend fun deleteOrphanedAlbums()

    @Query("""
        UPDATE albums 
        SET artistId = (SELECT artistId FROM songs WHERE albumId = albums.id AND artistId IS NOT NULL LIMIT 1)
        WHERE (artistId IS NULL OR artistId = '')
    """)
    suspend fun repairAlbumArtistIds()

    @Query("""
        SELECT * FROM albums
        WHERE name LIKE '%' || :escapedQuery || '%' ESCAPE '\' COLLATE NOCASE
           OR artist LIKE '%' || :escapedQuery || '%' ESCAPE '\' COLLATE NOCASE
        ORDER BY name ASC
        LIMIT :limit
    """)
    suspend fun searchAlbumsLocal(escapedQuery: String, limit: Int): List<AlbumEntity>
}
