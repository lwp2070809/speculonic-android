package de.lwp2070809.speculonic.data

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import de.lwp2070809.speculonic.util.MediaFormatUtils

@UnstableApi
internal object PlaybackBuffer : CacheKeyFactory {
    private fun key(songId: String, format: String) = "playback-v1:$format:$songId"

    override fun buildCacheKey(dataSpec: DataSpec): String {
        val id = dataSpec.key ?: return dataSpec.uri.toString()
        val format = dataSpec.uri.getQueryParameter("format")
        return if (format != null && dataSpec.uri.getQueryParameter("id") == id) key(id, format) else id
    }

    fun remove(cache: Cache, songId: String) {
        cache.removeResource(songId)
        cache.removeResource(key(songId, "raw"))
        for (format in MediaFormatUtils.SUPPORTED_TRANSCODE_FORMATS) {
            cache.removeResource(key(songId, format))
        }
    }

    fun playerFactory(cache: Cache, upstreamFactory: DataSource.Factory): DataSource.Factory =
        CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setCacheKeyFactory(this)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
}
