package de.lwp2070809.speculonic.network.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import retrofit2.HttpException
import java.io.IOException
import java.net.HttpURLConnection.HTTP_FORBIDDEN
import java.net.HttpURLConnection.HTTP_UNAUTHORIZED

@Serializable
data class SubsonicResponse<T>(
    @SerialName("subsonic-response")
    val response: T
)

/**
 * 当 Subsonic API 返回 status != "ok" 时抛出的业务异常，携带服务端错误码和描述信息
 */
class SubsonicApiException(
    val code: Int?,
    message: String?
) : IOException("Subsonic API error code ${code ?: "unknown"}: ${message ?: "Unknown error"}")

private val SUBSONIC_AUTH_ERROR_CODES = setOf(40, 41, 42, 43, 44, 50)

internal fun Exception.isSubsonicAuthError(): Boolean = when (this) {
    is HttpException -> code() == HTTP_UNAUTHORIZED || code() == HTTP_FORBIDDEN
    is SubsonicApiException -> code in SUBSONIC_AUTH_ERROR_CODES
    else -> false
}

/**
 * 校验响应状态，若 status 不为 "ok" 则抛出 SubsonicApiException，杜绝空响应被误判为空数据
 */
fun SubsonicPayload.ensureOk(): SubsonicPayload {
    if (status != "ok") {
        throw SubsonicApiException(error?.code, error?.message)
    }
    return this
}

@Serializable
data class SubsonicPayload(
    val status: String,
    val version: String,
    val type: String? = null,
    val serverVersion: String? = null,
    val openSubsonic: Boolean? = null,
    val error: Error? = null,
    val albumList2: AlbumList2Response? = null,
    val album: Album? = null,
    val song: Song? = null,
    val artist: Artist? = null,
    val artists: ArtistsResponse? = null,
    val playlists: PlaylistsResponse? = null,
    val playlist: Playlist? = null,
    val starred2: Starred2Response? = null,
    val lyrics: Lyrics? = null,
    val indexes: Indexes? = null,
    val searchResult3: SearchResult3? = null,
    val openSubsonicExtensions: List<OpenSubsonicExtension> = emptyList(),
    val lyricsList: LyricsListResponse? = null
)

@Serializable
data class Error(
    val code: Int? = null,
    val message: String? = null
)
