package de.lwp2070809.speculonic.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import dagger.hilt.android.qualifiers.ApplicationContext
import de.lwp2070809.speculonic.data.PreferencesManager
import de.lwp2070809.speculonic.data.db.AppDatabase
import de.lwp2070809.speculonic.domain.repository.SubsonicRepository
import de.lwp2070809.speculonic.ui.widget.SpeculonicWidgetUpdater
import de.lwp2070809.speculonic.util.CoverArtKeyUtils
import de.lwp2070809.speculonic.util.LogManager
import de.lwp2070809.speculonic.util.toMediaItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

internal fun Player.showsPauseButton() = playWhenReady &&
    (playbackState == Player.STATE_BUFFERING || playbackState == Player.STATE_READY)

internal fun Player.toggleCurrentItem() {
    if (showsPauseButton()) {
        pause()
    } else {
        if (playbackState == Player.STATE_ENDED) seekTo(0L)
        if (playbackState == Player.STATE_IDLE) prepare()
        play()
    }
}

data class PlaybackState(
    val currentSongId: String = "",
    val currentSongTitle: String = "",
    val currentArtist: String = "",
    val artworkUri: Uri? = null,
    val artworkId: String? = null,
    val isPlaying: Boolean = false,
    val showPauseButton: Boolean = false,
    val currentPosition: Long = 0L,
    val duration: Long = 0L,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffleModeEnabled: Boolean = false,
    val currentQueue: List<MediaItem> = emptyList(),
    val currentIndex: Int = -1,
    val sleepTimerRemainingMillis: Long = 0L,
    val isSleepTimerRunning: Boolean = false,
    val queueTitle: String? = null,
    val sleepTimerMode: SleepTimerMode = SleepTimerMode.OFF,
    val sleepTimerSongsRemaining: Int = 0
)

private data class WidgetStateSnapshot(
    val songId: String,
    val title: String,
    val artist: String,
    val artworkUri: Uri?,
    val isPlaying: Boolean,
    val showPauseButton: Boolean
)

@OptIn(ExperimentalCoroutinesApi::class)
@Singleton
class PlaybackController @Inject constructor(
    @ApplicationContext context: Context,
    private val preferencesManager: PreferencesManager,
    private val database: AppDatabase,
    private val repository: dagger.Lazy<SubsonicRepository>
) {
    private val appContext = context.applicationContext
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val musicDao = database.musicDao()
    
    private val controller: MediaController? get() {
        val future = controllerFuture ?: return null
        if (!future.isDone) return null
        return try {
            future.get()
        } catch (e: Exception) {
            LogManager.w("PlaybackController: MediaController connection failed: ${e.message}")
            null
        } catch (e: Error) {
            LogManager.e("PlaybackController: Fatal error getting controller", e)
            null
        }
    }

    private val _playbackState = MutableStateFlow(PlaybackState())
    val playbackState = _playbackState.asStateFlow()

    private val _currentPosition = MutableStateFlow(0L)
    val currentPosition = _currentPosition.asStateFlow()

    private val _sleepTimerRemainingMillis = MutableStateFlow(0L)
    val sleepTimerRemainingMillis = _sleepTimerRemainingMillis.asStateFlow()

    private val _isSessionReady = MutableStateFlow(false)

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var progressJob: Job? = null
    private var sleepTimerDeadlineRealtime: Long = 0L
    
    private var isAppVisible = true
    private val pendingActions = java.util.concurrent.CopyOnWriteArrayList<(MediaController) -> Unit>()

    init {
        scope.launch {
            playbackState
                .map { state ->
                    WidgetStateSnapshot(
                        songId = state.currentSongId,
                        title = state.currentSongTitle,
                        artist = state.currentArtist,
                        artworkUri = state.artworkUri,
                        isPlaying = state.isPlaying,
                        showPauseButton = state.showPauseButton
                    )
                }
                .distinctUntilChanged()
                .collect {
                SpeculonicWidgetUpdater.enqueueUpdate(appContext)
            }
        }
    }

    private fun executeWhenReady(action: (MediaController) -> Unit) {
        ensureController()
        val ctrl = controller
        if (ctrl != null && _isSessionReady.value) {
            if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
                action(ctrl)
            } else {
                scope.launch { action(ctrl) }
            }
        } else {
            LogManager.i("PlaybackController: Session not ready (ctrl=${ctrl != null}, ready=${_isSessionReady.value}), queueing action")
            pendingActions.add(action)
        }
    }

    private fun flushPendingActionsIfReady(ctrl: MediaController) {
        if (!_isSessionReady.value || pendingActions.isEmpty()) return
        val actionsToRun = pendingActions.toList()
        pendingActions.clear()
        LogManager.i("PlaybackController: Executing ${actionsToRun.size} pending actions")
        actionsToRun.forEach { it(ctrl) }
    }

    /**
     * 供微件 ActionCallback 或后台任务调用的异步安全执行，挂起至 MediaController 就绪且 PlaybackService 真实 Player 与队列恢复完毕后在主线程执行
     */
    suspend fun executeOnControllerAsync(action: (MediaController) -> Unit) {
        withContext(Dispatchers.Main) {
            ensureController()
            val ctrl = controller
            if (ctrl != null && _isSessionReady.value) {
                action(ctrl)
                return@withContext
            }

            val readyCtrl = try {
                kotlinx.coroutines.withTimeoutOrNull(CONTROLLER_READY_TIMEOUT_MS) {
                    val resolvedController = ctrl ?: awaitControllerInstance() ?: return@withTimeoutOrNull null
                    val readyFromExtras = resolvedController.sessionExtras.getBoolean(
                        PlaybackService.EXTRA_KEY_SESSION_READY,
                        false
                    )
                    if (_isSessionReady.value || readyFromExtras) {
                        _isSessionReady.value = true
                        resolvedController
                    } else {
                        _isSessionReady.first { it }
                        resolvedController
                    }
                }
            } catch (e: Exception) {
                LogManager.w("PlaybackController: Error awaiting ready controller: ${e.message}")
                null
            }

            if (readyCtrl != null) {
                action(readyCtrl)
            } else {
                LogManager.w("PlaybackController: Timed out awaiting session ready, aborting action to prevent memory leak")
            }
        }
    }

    private suspend fun awaitControllerInstance(): MediaController? {
        val future = controllerFuture ?: return null
        if (future.isDone) {
            return try {
                future.get()
            } catch (e: Exception) {
                LogManager.w("PlaybackController: Controller future completed with error", e)
                null
            }
        }
        return kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            future.addListener({
                try {
                    val resolved = if (future.isDone) future.get() else null
                    if (continuation.isActive) {
                        continuation.resume(resolved)
                    }
                } catch (e: Exception) {
                    LogManager.w("PlaybackController: Controller future listener failed", e)
                    if (continuation.isActive) {
                        continuation.resume(null)
                    }
                }
            }, androidx.core.content.ContextCompat.getMainExecutor(appContext))
        }
    }

    fun ensureController() {
        val currentFuture = controllerFuture
        if (currentFuture != null) {
            if (!currentFuture.isDone) return
            try {
                currentFuture.get()
                return
            } catch (e: Exception) {
                LogManager.w("PlaybackController: Current controller future is in error state, re-initializing...", e)
                val failedFuture = controllerFuture
                controllerFuture = null
                failedFuture?.let { MediaController.releaseFuture(it) }
            }
        }
        
        LogManager.i("PlaybackController: Initializing MediaController...")
        val sessionToken = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        val newFuture = MediaController.Builder(appContext, sessionToken)
            .setListener(object : MediaController.Listener {
                override fun onExtrasChanged(
                    controller: MediaController,
                    extras: android.os.Bundle
                ) {
                    super.onExtrasChanged(controller, extras)
                    val ready = extras.getBoolean(PlaybackService.EXTRA_KEY_SESSION_READY, false)
                    _isSessionReady.value = ready
                    if (ready) {
                        flushPendingActionsIfReady(controller)
                    }
                    updateState(refreshQueue = false)
                }

                override fun onDisconnected(controller: MediaController) {
                    super.onDisconnected(controller)
                    _isSessionReady.value = false
                    _playbackState.value = _playbackState.value.copy(isPlaying = false, showPauseButton = false)
                    handleProgressTicker()
                    LogManager.w("PlaybackController: MediaController disconnected")
                }
            })
            .buildAsync()
        controllerFuture = newFuture
        newFuture.addListener({
            try {
                setupController()
            } catch (e: Throwable) {
                LogManager.e("PlaybackController: Failed to setup controller after connection", e)
                MediaController.releaseFuture(newFuture)
                controllerFuture = null
            }
        }, androidx.core.content.ContextCompat.getMainExecutor(appContext))
    }

    private fun setupController() {
        val controller = controller ?: return
        _isSessionReady.value = controller.sessionExtras.getBoolean(PlaybackService.EXTRA_KEY_SESSION_READY, false)
        controller.addListener(object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) {
                updateState(events)
                if (events.contains(Player.EVENT_IS_PLAYING_CHANGED) || 
                    events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED)) {
                    handleProgressTicker()
                }
            }
        })
        
        updateState()
        handleProgressTicker()

        flushPendingActionsIfReady(controller)
    }

    fun onAppVisibilityChanged(visible: Boolean) {
        isAppVisible = visible
        handleProgressTicker()
    }

    private fun handleProgressTicker() {
        progressJob?.cancel()
        val controller = controller ?: return
        
        if (controller.isPlaying && isAppVisible) {
            progressJob = scope.launch {
                while (isActive) {
                    updatePosition()
                    delay(PROGRESS_TICK_INTERVAL_MS)
                }
            }
        }
    }

    private fun MediaController.sendAction(action: String, args: android.os.Bundle = android.os.Bundle.EMPTY) {
        sendCustomCommand(androidx.media3.session.SessionCommand(action, android.os.Bundle.EMPTY), args)
    }

    private fun updatePosition() {
        val controller = controller ?: return
        val pos = controller.currentPosition
        _currentPosition.value = pos

        val currentState = _playbackState.value
        val isTimerRunning = currentState.isSleepTimerRunning &&
            currentState.sleepTimerMode == SleepTimerMode.TIME &&
            sleepTimerDeadlineRealtime > 0L
        val remainingMillis = if (isTimerRunning) {
            (sleepTimerDeadlineRealtime - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        } else {
            _sleepTimerRemainingMillis.value
        }

        val timerChanged = kotlin.math.abs(remainingMillis - _sleepTimerRemainingMillis.value) >= 1000L ||
            (remainingMillis == 0L && _sleepTimerRemainingMillis.value != 0L)
        if (timerChanged) {
            _sleepTimerRemainingMillis.value = remainingMillis
        }
        val effectiveDur = resolveEffectiveDuration(controller.duration, controller.currentMediaItem)
        val durationChanged = effectiveDur > 0L && effectiveDur != currentState.duration
        if (durationChanged) {
            _playbackState.value = currentState.copy(
                currentPosition = pos,
                duration = effectiveDur
            )
        }
    }

    private fun updateState(
        events: Player.Events? = null,
        refreshQueue: Boolean = events == null || events.contains(Player.EVENT_TIMELINE_CHANGED)
    ) {
        val controller = controller ?: return
        val currentMediaItem = controller.currentMediaItem

        val queue = if (refreshQueue || _playbackState.value.currentQueue.size != controller.mediaItemCount) {
            List(controller.mediaItemCount, controller::getMediaItemAt)
        } else {
            _playbackState.value.currentQueue
        }

        val metadata = currentMediaItem?.mediaMetadata
        val artworkId = metadata?.extras?.getString("coverArtId")
        val sessionExtras = controller.sessionExtras
        val queueTitle = sessionExtras.getString("queueTitle")

        val timerModeStr = sessionExtras.getString("sleepTimerMode", SleepTimerMode.OFF.name)
        val isTimerRunning = sessionExtras.getBoolean("isSleepTimerRunning", false)
        val deadlineRealtime = sessionExtras.getLong("sleepTimerDeadlineRealtime", 0L)
        val songsRemaining = sessionExtras.getInt("sleepTimerSongsRemaining", 0)
        val timerMode = SleepTimerMode.fromName(timerModeStr)
        sleepTimerDeadlineRealtime = if (timerMode == SleepTimerMode.TIME && deadlineRealtime > 0L) deadlineRealtime else 0L
        val remainingMillis = if (timerMode == SleepTimerMode.TIME && sleepTimerDeadlineRealtime > 0L) {
            (sleepTimerDeadlineRealtime - android.os.SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        } else {
            sessionExtras.getLong("sleepTimerRemainingMillis", 0L)
        }

        val pos = controller.currentPosition
        _currentPosition.value = pos
        _sleepTimerRemainingMillis.value = remainingMillis

        _playbackState.value = _playbackState.value.copy(
            currentSongId = currentMediaItem?.mediaId ?: "",
            currentSongTitle = metadata.realTitle,
            currentArtist = metadata.realArtist,
            artworkUri = CoverArtKeyUtils.stripVolatileParams(metadata?.artworkUri),
            artworkId = artworkId,
            isPlaying = controller.isPlaying,
            showPauseButton = controller.showsPauseButton(),
            currentPosition = pos,
            duration = resolveEffectiveDuration(controller.duration, currentMediaItem),
            repeatMode = controller.repeatMode,
            shuffleModeEnabled = controller.shuffleModeEnabled,
            currentQueue = queue,
            currentIndex = controller.currentMediaItemIndex,
            queueTitle = queueTitle,
            sleepTimerRemainingMillis = remainingMillis,
            isSleepTimerRunning = isTimerRunning,
            sleepTimerMode = timerMode,
            sleepTimerSongsRemaining = songsRemaining
        )
    }

    fun play(mediaItems: List<MediaItem>, startIndex: Int = 0, shuffle: Boolean? = null, queueTitle: String? = null) {
        _playbackState.value = _playbackState.value.copy(queueTitle = queueTitle)
        executeWhenReady { controller ->
            scope.launch {
                controller.sendAction(
                    "SET_QUEUE_TITLE",
                    android.os.Bundle().apply { putString("queueTitle", queueTitle) }
                )

                when (shuffle) {
                    true -> {
                        // 显式指定随机播放：进入随机播放模式，强制重置 repeatMode 为 REPEAT_MODE_ALL，杜绝单曲循环冲突
                        controller.repeatMode = Player.REPEAT_MODE_ALL
                        controller.shuffleModeEnabled = true
                    }
                    false -> {
                        // 显式指定顺序播放全部：进入列表顺序循环模式，关闭随机
                        controller.repeatMode = Player.REPEAT_MODE_ALL
                        controller.shuffleModeEnabled = false
                    }
                    null -> {
                        // 未显式指定（如点击单曲项）：按需读取并保持现有的播放模式
                        val isReady = controller.playbackState != Player.STATE_IDLE
                        val effectiveShuffleMode = if (isReady) {
                            controller.shuffleModeEnabled
                        } else {
                            preferencesManager.shuffleMode.first()
                        }
                        val effectiveRepeatMode = if (effectiveShuffleMode) {
                            Player.REPEAT_MODE_ALL
                        } else {
                            val rawRepeatMode = if (isReady && controller.repeatMode != Player.REPEAT_MODE_OFF) {
                                controller.repeatMode
                            } else {
                                preferencesManager.repeatMode.first()
                            }
                            if (rawRepeatMode == Player.REPEAT_MODE_OFF) Player.REPEAT_MODE_ALL else rawRepeatMode
                        }
                        controller.repeatMode = effectiveRepeatMode
                        controller.shuffleModeEnabled = effectiveShuffleMode
                    }
                }

                controller.setMediaItems(mediaItems, startIndex, 0L)
                controller.prepare()
                controller.play()
            }
        }
    }

    fun togglePlayPause() {
        executeWhenReady { controller ->
            if (controller.mediaItemCount > 0) controller.toggleCurrentItem()
            else scope.launch { restoreQueueAndPlay() }
        }
    }

    /**
     * 恢复完整持久化播放队列并开始播放，仅当队列历史为空时回退恢复最后一首单曲。
     */
    suspend fun restoreQueueAndPlay(playWhenReady: Boolean = true): Boolean = try {
        val repo = repository.get()
        repo.ensureConfigured()
        val loaded = loadRestoredPlaybackQueue(musicDao, preferencesManager, repo, fallbackToLastSong = true)
        if (loaded.mediaItems.isEmpty()) {
            false
        } else {
            var restored = false
            executeOnControllerAsync { ctrl ->
                if (ctrl.mediaItemCount == 0) {
                    ctrl.sendAction(
                        "SET_QUEUE_TITLE",
                        android.os.Bundle().apply { putString("queueTitle", loaded.queueTitle) }
                    )
                    ctrl.repeatMode = loaded.repeatMode
                    ctrl.shuffleModeEnabled = loaded.shuffleMode
                    ctrl.setMediaItems(loaded.mediaItems, loaded.startIndex, loaded.startPosition)
                    ctrl.prepare()
                }
                if (playWhenReady) ctrl.play()
                restored = true
            }
            restored
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        LogManager.w("PlaybackController: restoreQueueAndPlay failed: ${e.message}", e)
        false
    }

    private fun skipTrack(seek: (MediaController) -> Unit) {
        executeWhenReady { controller ->
            seek(controller)
            if (controller.playbackState == Player.STATE_IDLE) {
                controller.prepare()
                controller.play()
            }
        }
    }

    fun skipToNext() = skipTrack { it.seekToNext() }

    fun skipToPrevious() = skipTrack { it.seekToPrevious() }
    
    fun seekTo(position: Long) {
        executeWhenReady { controller ->
            controller.seekTo(position)
            updatePosition()
        }
    }

    fun togglePlaybackMode() {
        executeWhenReady { controller ->
            when {
                !controller.shuffleModeEnabled &&
                    (controller.repeatMode == Player.REPEAT_MODE_ALL || controller.repeatMode == Player.REPEAT_MODE_OFF) -> {
                    controller.repeatMode = Player.REPEAT_MODE_ONE
                    controller.shuffleModeEnabled = false
                }
                !controller.shuffleModeEnabled && controller.repeatMode == Player.REPEAT_MODE_ONE -> {
                    controller.repeatMode = Player.REPEAT_MODE_ALL
                    controller.shuffleModeEnabled = true
                }
                else -> {
                    controller.repeatMode = Player.REPEAT_MODE_ALL
                    controller.shuffleModeEnabled = false
                }
            }
        }
    }

    fun setSleepTimer(mode: SleepTimerMode, minutes: Int = 0, songCount: Int = 0) {
        val totalMillis = minutes * 60 * 1000L
        sleepTimerDeadlineRealtime = if (mode == SleepTimerMode.TIME) {
            android.os.SystemClock.elapsedRealtime() + totalMillis
        } else 0L

        _sleepTimerRemainingMillis.value = totalMillis
        _playbackState.value = _playbackState.value.copy(
            sleepTimerRemainingMillis = totalMillis,
            isSleepTimerRunning = mode != SleepTimerMode.OFF,
            sleepTimerMode = mode,
            sleepTimerSongsRemaining = songCount
        )

        executeWhenReady { controller ->
            controller.sendAction(
                "SET_SLEEP_TIMER",
                android.os.Bundle().apply {
                    putString("mode", mode.name)
                    putInt("minutes", minutes)
                    putInt("songCount", songCount)
                }
            )
        }
    }

    fun cancelSleepTimer() {
        sleepTimerDeadlineRealtime = 0L
        _sleepTimerRemainingMillis.value = 0L
        _playbackState.value = _playbackState.value.copy(
            sleepTimerRemainingMillis = 0L,
            isSleepTimerRunning = false,
            sleepTimerMode = SleepTimerMode.OFF,
            sleepTimerSongsRemaining = 0
        )
        executeWhenReady { it.sendAction("CANCEL_SLEEP_TIMER") }
    }

    fun skipToQueueItem(index: Int) {
        executeWhenReady { controller ->
            if (index >= 0 && index < controller.mediaItemCount) {
                controller.seekTo(index, 0L)
                controller.play()
            } else {
                LogManager.w("PlaybackController: skipToQueueItem out of bounds ($index), ignoring.")
            }
        }
    }

    fun removeFromQueue(index: Int) {
        executeWhenReady { controller ->
            if (index in 0 until controller.mediaItemCount) {
                if (controller.mediaItemCount == 1) {
                    controller.stop()
                    controller.clearMediaItems()
                } else {
                    controller.removeMediaItem(index)
                }
            }
        }
    }

    fun clearQueue() {
        executeWhenReady { controller ->
            if (controller.mediaItemCount > 0) {
                controller.stop()
                controller.clearMediaItems()
            }
        }
    }

    private companion object {
        const val CONTROLLER_READY_TIMEOUT_MS = 5000L
        const val PROGRESS_TICK_INTERVAL_MS = 250L
    }
}
