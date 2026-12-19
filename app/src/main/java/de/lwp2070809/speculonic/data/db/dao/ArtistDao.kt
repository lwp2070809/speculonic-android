package de.lwp2070809.speculonic.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import de.lwp2070809.speculonic.data.db.entities.ArtistEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ArtistDao {
    @Upsert
    suspend fun insertArtists(artists: List<ArtistEntity>)

    @Query("""
        SELECT id, name, coverArt, lastUpdated,
        (
            SELECT COUNT(*) FROM albums
            WHERE artistId = artists.id
               OR id IN (SELECT albumId FROM artist_album_cross_ref WHERE artistId = artists.id)
        ) AS albumCount
        FROM artists WHERE id = :id
    """)
    suspend fun getArtistById(id: String): ArtistEntity?

    @Query("""
        SELECT id, name, coverArt, lastUpdated,
        (
            SELECT COUNT(*) FROM albums
            WHERE artistId = artists.id
               OR id IN (SELECT albumId FROM artist_album_cross_ref WHERE artistId = artists.id)
        ) AS albumCount
        FROM artists ORDER BY name ASC
    """)
    fun getAllArtistsFlow(): Flow<List<ArtistEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM artists LIMIT 1) OR EXISTS(SELECT 1 FROM albums LIMIT 1)")
    suspend fun hasLocalData(): Boolean

    @Query("""
        UPDATE artists
        SET albumCount = (
            SELECT COUNT(*) FROM albums
            WHERE artistId = artists.id
               OR id IN (SELECT albumId FROM artist_album_cross_ref WHERE artistId = artists.id)
        )
    """)
    suspend fun updateArtistAlbumCounts()

    @Query("""
        SELECT id, name, coverArt, lastUpdated,
        (
            SELECT COUNT(*) FROM albums
            WHERE artistId = artists.id
               OR id IN (SELECT albumId FROM artist_album_cross_ref WHERE artistId = artists.id)
        ) AS albumCount
        FROM artists
        WHERE name LIKE '%' || :escapedQuery || '%' ESCAPE '\' COLLATE NOCASE
        ORDER BY name ASC
        LIMIT :limit
    """)
    suspend fun searchArtistsLocal(escapedQuery: String, limit: Int): List<ArtistEntity>
}
