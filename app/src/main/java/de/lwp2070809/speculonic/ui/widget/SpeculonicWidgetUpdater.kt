package de.lwp2070809.speculonic.ui.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.updateAppWidgetState
import de.lwp2070809.speculonic.data.PreferencesManager
import de.lwp2070809.speculonic.data.db.AppDatabase
import de.lwp2070809.speculonic.domain.repository.SubsonicRepository
import de.lwp2070809.speculonic.playback.PlaybackService
import de.lwp2070809.speculonic.util.LogManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 桌面微件更新同步器，采用并发安全 Channel.CONFLATED 队列实现 300ms 防抖与冷启动状态自愈
 */
object SpeculonicWidgetUpdater {
    private const val UPDATE_DEBOUNCE_MS = 300L

    private val scope = CoroutineScope(Dispatchers.Default + SupervisorJob())
    private val updateChannel = Channel<Context>(Channel.CONFLATED)
    private val updateMutex = Mutex()

    private data class WidgetTrackPayload(
        val songId: String,
        val title: String,
        val artist: String,
        val album: String = "",
        val artworkUri: String = "",
        val isPlaying: Boolean = false,
        val hasTrack: Boolean = true
    )

    @Volatile
    private var serviceTrackOverride: WidgetTrackPayload? = null

    init {
        scope.launch {
            for (context in updateChannel) {
                delay(UPDATE_DEBOUNCE_MS)
                var latestContext = context
                while (true) {
                    latestContext = updateChannel.tryReceive().getOrNull() ?: break
                }
                updateWidgetsInternal(latestContext)
            }
        }
    }

    fun updateFromService(
        context: Context,
        songId: String,
        title: String,
        artist: String,
        artworkUri: String,
        isPlaying: Boolean
    ) {
        serviceTrackOverride = WidgetTrackPayload(
            songId = songId,
            title = title,
            artist = artist,
            artworkUri = artworkUri,
            isPlaying = isPlaying
        )
        enqueueUpdate(context)
    }

    fun clearServiceTrackOverride() {
        serviceTrackOverride = null
    }

    fun enqueueUpdate(context: Context) {
        updateChannel.trySend(context.applicationContext)
    }

    /** 服务销毁或状态异常时立即强制将桌面微件重置为暂停态（跳过 300ms 防抖） */
    suspend fun resetPlayingStateImmediate(context: Context) {
        clearServiceTrackOverride()
        clearStalePlayingIfInactive(
            context = context,
            drainPendingUpdates = true,
            checkControllerActive = false,
            errorPrefix = "reset playing state immediately"
        )
    }

    /** 应用冷启动时自愈：若进程曾被强杀导致持久化状态仍停留在播放中，立即修正为暂停态 */
    suspend fun reconcileStalePlayingState(context: Context) = clearStalePlayingIfInactive(
        context = context,
        drainPendingUpdates = false,
        checkControllerActive = true,
        errorPrefix = "reconcile stale playing state"
    )

    private fun isServiceActivelyPlaying(): Boolean =
        PlaybackService.isServiceActive && (PlaybackService.isPlayerPlaying || PlaybackService.isPlaybackIntended)

    private suspend fun clearStalePlayingIfInactive(
        context: Context,
        drainPendingUpdates: Boolean,
        checkControllerActive: Boolean,
        errorPrefix: String
    ) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        updateMutex.withLock {
            try {
                if (drainPendingUpdates) {
                    while (updateChannel.tryReceive().isSuccess) {
                        // 清空排队中的旧触发，避免后续防抖刷新覆盖刚写入的暂停态
                    }
                }
                if (isServiceActivelyPlaying()) return@withLock
                if (checkControllerActive && widgetEntryPoint(appContext).playbackController().playbackState.value.showPauseButton) {
                    return@withLock
                }
                clearStalePlayingFlagLocked(appContext)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogManager.w("SpeculonicWidgetUpdater: Failed to $errorPrefix: ${e.message}")
            }
        }
    }

    private suspend fun clearStalePlayingFlagLocked(context: Context) {
        val glanceIds = GlanceAppWidgetManager(context).getGlanceIds(SpeculonicMusicWidget::class.java)
        if (glanceIds.isEmpty()) return

        val widget = SpeculonicMusicWidget()
        for (glanceId in glanceIds) {
            var wasPlaying = false
            updateAppWidgetState(context, glanceId) { prefs ->
                wasPlaying = prefs[WidgetStateKeys.KEY_IS_PLAYING] ?: false
                if (wasPlaying) prefs[WidgetStateKeys.KEY_IS_PLAYING] = false
            }
            if (wasPlaying) widget.update(context, glanceId)
        }
    }

    /**
     * 在 Glance 自身持有的长生命周期会话（如 provideGlance）中同步状态：
     * 仅执行快速本地状态落库以确保首帧立即渲染；若封面未命中内存缓存则交由后台防抖队列异步预热刷新，
     * 避免网络拉图阻塞首帧或死循环重入 update()。
     */
    suspend fun syncWidgetStateInSession(context: Context, glanceId: GlanceId) = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        var needsAsyncCoverPreload = false
        updateMutex.withLock {
            try {
                val payload = resolveWidgetTrackPayload(widgetEntryPoint(appContext))
                writePayloadToWidget(appContext, glanceId, payload)
                val hasCoverKey = payload.hasTrack && (payload.artworkUri.isNotEmpty() || payload.songId.isNotEmpty())
                needsAsyncCoverPreload = hasCoverKey &&
                    WidgetCoverLoader.getCoverFromCache(payload.songId, payload.artworkUri) == null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogManager.w("SpeculonicWidgetUpdater: Failed to sync widget in session: ${e.message}")
            }
        }
        if (needsAsyncCoverPreload) {
            enqueueUpdate(appContext)
        }
    }

    private suspend fun updateWidgetsInternal(context: Context) = withContext(Dispatchers.IO) {
        updateMutex.withLock {
            try {
                val glanceIds = GlanceAppWidgetManager(context).getGlanceIds(SpeculonicMusicWidget::class.java)
                if (glanceIds.isEmpty()) return@withLock

                val payload = resolveWidgetTrackPayload(widgetEntryPoint(context))
                val hasCoverKey = payload.hasTrack && (payload.artworkUri.isNotEmpty() || payload.songId.isNotEmpty())
                val hadCoverBefore = hasCoverKey &&
                    WidgetCoverLoader.getCoverFromCache(payload.songId, payload.artworkUri) != null
                preloadWidgetCoverArt(context, payload)
                val coverJustLoaded = hasCoverKey && !hadCoverBefore &&
                    WidgetCoverLoader.getCoverFromCache(payload.songId, payload.artworkUri) != null
                writePayloadToWidgets(context, glanceIds, payload, forceUpdate = coverJustLoaded)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogManager.w("SpeculonicWidgetUpdater: Failed to update widgets: ${e.message}")
            }
        }
    }

    private suspend fun resolveWidgetTrackPayload(entryPoint: WidgetEntryPoint): WidgetTrackPayload {
        val playbackState = entryPoint.playbackController().playbackState.value
        val db = entryPoint.appDatabase()
        val repo = entryPoint.subsonicRepository()
        val prefs = entryPoint.preferencesManager()

        val activeOverride = if (PlaybackService.isServiceActive) {
            serviceTrackOverride?.takeIf { it.songId.isNotEmpty() }
        } else {
            null
        }
        val initialSongId = activeOverride?.songId ?: playbackState.currentSongId
        val cleanedArtworkUri = activeOverride?.artworkUri?.takeIf { it.isNotEmpty() }
            ?: playbackState.artworkUri?.toString()
            ?: ""
        val isPlaying = PlaybackService.isServiceActive &&
            (activeOverride?.isPlaying ?: PlaybackService.isPlaybackIntended)

        // 冷启动或无当前播放曲目时，自愈尝试从持久化历史中加载最后播放的一首歌
        if (initialSongId.isEmpty()) {
            return resolveLastPlayedWidgetPayload(db, repo, prefs, isPlaying)
        }

        val currentSong = db.musicDao().getSongById(initialSongId)
        val resolvedArtwork = cleanedArtworkUri.ifEmpty {
            currentSong?.coverArt?.let(repo::buildCoverArtUrl) ?: ""
        }
        return WidgetTrackPayload(
            songId = initialSongId,
            title = activeOverride?.title ?: playbackState.currentSongTitle,
            artist = activeOverride?.artist ?: playbackState.currentArtist,
            album = currentSong?.album ?: "",
            artworkUri = resolvedArtwork,
            isPlaying = isPlaying,
            hasTrack = true
        )
    }

    private suspend fun resolveLastPlayedWidgetPayload(
        db: AppDatabase,
        repo: SubsonicRepository,
        prefs: PreferencesManager,
        isPlaying: Boolean
    ): WidgetTrackPayload {
        val lastId = prefs.lastSongId.first().orEmpty()
        val lastSong = lastId.takeIf { it.isNotEmpty() }?.let { db.musicDao().getSongById(it) }
            ?: return WidgetTrackPayload("", "", "", isPlaying = isPlaying, hasTrack = false)
        return WidgetTrackPayload(
            songId = lastSong.id,
            title = lastSong.title,
            artist = lastSong.artist ?: "",
            album = lastSong.album ?: "",
            artworkUri = lastSong.coverArt?.let(repo::buildCoverArtUrl) ?: "",
            isPlaying = isPlaying,
            hasTrack = true
        )
    }

    private suspend fun preloadWidgetCoverArt(context: Context, payload: WidgetTrackPayload) {
        if (!payload.hasTrack || (payload.artworkUri.isEmpty() && payload.songId.isEmpty())) return
        try {
            WidgetCoverLoader.loadCover(context, payload.artworkUri, payload.songId, WidgetStateKeys.COVER_PRELOAD_DP)
        } catch (coverEx: Exception) {
            LogManager.w("SpeculonicWidgetUpdater: Pre-caching cover failed: ${coverEx.message}")
        }
    }

    private suspend fun writePayloadToWidgets(
        context: Context,
        glanceIds: List<GlanceId>,
        payload: WidgetTrackPayload,
        forceUpdate: Boolean = false
    ) {
        val widget = SpeculonicMusicWidget()
        for (glanceId in glanceIds) {
            if (writePayloadToWidget(context, glanceId, payload) || forceUpdate) {
                widget.update(context, glanceId)
            }
        }
    }

    private suspend fun writePayloadToWidget(
        context: Context,
        glanceId: GlanceId,
        payload: WidgetTrackPayload
    ): Boolean {
        var changed = false
        updateAppWidgetState(context, glanceId) { prefs ->
            val alreadyMatches =
                prefs[WidgetStateKeys.KEY_SONG_ID] == payload.songId &&
                prefs[WidgetStateKeys.KEY_TITLE] == payload.title &&
                prefs[WidgetStateKeys.KEY_ARTIST] == payload.artist &&
                prefs[WidgetStateKeys.KEY_ALBUM] == payload.album &&
                prefs[WidgetStateKeys.KEY_ARTWORK_URI] == payload.artworkUri &&
                prefs[WidgetStateKeys.KEY_IS_PLAYING] == payload.isPlaying &&
                prefs[WidgetStateKeys.KEY_HAS_TRACK] == payload.hasTrack
            if (!alreadyMatches) {
                changed = true
                prefs[WidgetStateKeys.KEY_SONG_ID] = payload.songId
                prefs[WidgetStateKeys.KEY_TITLE] = payload.title
                prefs[WidgetStateKeys.KEY_ARTIST] = payload.artist
                prefs[WidgetStateKeys.KEY_ALBUM] = payload.album
                prefs[WidgetStateKeys.KEY_ARTWORK_URI] = payload.artworkUri
                prefs[WidgetStateKeys.KEY_IS_PLAYING] = payload.isPlaying
                prefs[WidgetStateKeys.KEY_HAS_TRACK] = payload.hasTrack
            }
        }
        return changed
    }
}
