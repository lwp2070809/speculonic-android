package de.lwp2070809.speculonic.network.api

import de.lwp2070809.speculonic.network.model.SubsonicPayload
import de.lwp2070809.speculonic.network.model.SubsonicResponse
import okhttp3.ResponseBody
import retrofit2.http.GET
import retrofit2.http.Query

interface SubsonicService {
    @GET("rest/ping")
    suspend fun ping(
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/getAlbumList2")
    suspend fun getAlbumList2(
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String,
        @Query("type") type: String = "newest",
        @Query("size") size: Int = 20,
        @Query("offset") offset: Int = 0
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/getAlbum")
    suspend fun getAlbum(
        @Query("id") id: String,
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/getSong")
    suspend fun getSong(
        @Query("id") id: String,
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/getArtist")
    suspend fun getArtist(
        @Query("id") id: String,
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/getArtists")
    suspend fun getArtists(
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/getPlaylists")
    suspend fun getPlaylists(
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/getPlaylist")
    suspend fun getPlaylist(
        @Query("id") id: String,
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/getStarred2")
    suspend fun getStarred2(
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/star")
    suspend fun star(
        @Query("id") id: String,
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/unstar")
    suspend fun unstar(
        @Query("id") id: String,
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/getLyrics")
    suspend fun getLyrics(
        @Query("artist") artist: String?,
        @Query("title") title: String?,
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/getIndexes")
    suspend fun getIndexes(
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String,
        @Query("ifModifiedSince") ifModifiedSince: Long? = null
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/search3")
    suspend fun search3(
        @Query("query") query: String,
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String,
        @Query("artistCount") artistCount: Int = 20,
        @Query("albumCount") albumCount: Int = 20,
        @Query("songCount") songCount: Int = 100
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/search3")
    suspend fun search3Stream(
        @Query("query") query: String,
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String,
        @Query("artistCount") artistCount: Int = 20,
        @Query("artistOffset") artistOffset: Int = 0,
        @Query("albumCount") albumCount: Int = 20,
        @Query("albumOffset") albumOffset: Int = 0,
        @Query("songCount") songCount: Int = 100,
        @Query("songOffset") songOffset: Int = 0
    ): ResponseBody

    @GET("rest/createPlaylist")
    suspend fun createPlaylist(
        @Query("name") name: String,
        @Query("songId") songId: List<String>? = null,
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/deletePlaylist")
    suspend fun deletePlaylist(
        @Query("id") id: String,
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/updatePlaylist")
    suspend fun updatePlaylist(
        @Query("playlistId") playlistId: String,
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String,
        @Query("songIdToAdd") songIdToAdd: String? = null,
        @Query("songIndexToRemove") songIndexToRemove: Int? = null
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/getOpenSubsonicExtensions")
    suspend fun getOpenSubsonicExtensions(
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String
    ): SubsonicResponse<SubsonicPayload>

    @GET("rest/getLyricsBySongId")
    suspend fun getLyricsBySongId(
        @Query("id") id: String,
        @Query("u") u: String,
        @Query("t") t: String,
        @Query("s") s: String
    ): SubsonicResponse<SubsonicPayload>
}
