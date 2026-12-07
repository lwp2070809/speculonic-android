package de.lwp2070809.speculonic.playback

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.video.VideoRendererEventListener
import androidx.media3.extractor.DefaultExtractorsFactory
import de.lwp2070809.speculonic.data.PlaybackBuffer
import de.lwp2070809.speculonic.data.db.dao.MusicDao
import de.lwp2070809.speculonic.di.NetworkModule

@UnstableApi
class PlayerBuilder(
    private val context: Context,
    private val musicDao: MusicDao
) {
    fun build(
        playbackCache: Cache,
        downloadCache: Cache,
        handleAudioFocus: Boolean = true,
        checkRestriction: () -> Boolean
    ): ExoPlayer {
        val httpDataSourceFactory = OkHttpDataSource.Factory(NetworkModule.provideStreamOkHttpClient(context))
        val restrictedFactory = DataSource.Factory {
            NetworkRestrictedDataSource(httpDataSourceFactory.createDataSource(), checkRestriction)
        }
        val playbackDataSourceFactory = PlaybackBuffer.playerFactory(playbackCache, restrictedFactory)
        val persistentDataSourceFactory = CacheDataSource.Factory()
            .setCache(downloadCache)
            .setUpstreamDataSourceFactory(playbackDataSourceFactory)
            .setCacheWriteDataSinkFactory(null)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        val fallbackDataSourceFactory = DataSource.Factory {
            LocalFallbackDataSource(context, persistentDataSourceFactory.createDataSource(), musicDao)
        }

        val mediaSourceFactory = ProgressiveMediaSource.Factory(fallbackDataSourceFactory, DefaultExtractorsFactory())
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(MIN_BUFFER_MS, MAX_BUFFER_MS, PLAY_BUFFER_MS, REBUFFER_MS)
            .build()

        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildVideoRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: MediaCodecSelector,
                enableDecoderFallback: Boolean,
                eventHandler: Handler,
                eventListener: VideoRendererEventListener,
                allowedVideoJoiningTimeMs: Long,
                out: ArrayList<Renderer>
            ) = Unit

            override fun buildTextRenderers(
                context: Context,
                output: TextOutput,
                outputLooper: Looper,
                extensionRendererMode: Int,
                out: ArrayList<Renderer>
            ) = Unit
        }

        return ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, handleAudioFocus)
            .setLoadControl(loadControl)
            .setDeviceVolumeControlEnabled(true)
            .build()
    }

    private companion object {
        const val MIN_BUFFER_MS = 15_000
        const val MAX_BUFFER_MS = 30_000
        const val PLAY_BUFFER_MS = 1_500
        const val REBUFFER_MS = 2_500
    }
}
