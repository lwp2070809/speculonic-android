package de.lwp2070809.speculonic.ui.screens.player

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.NavigationEventTransitionState
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.network.model.PlaylistAddResult
import de.lwp2070809.speculonic.playback.SleepTimerMode
import de.lwp2070809.speculonic.ui.components.AddToPlaylistDialog
import de.lwp2070809.speculonic.ui.components.SongDetailDialog
import de.lwp2070809.speculonic.ui.composition.LocalDownloadController
import de.lwp2070809.speculonic.ui.composition.LocalNavigator
import de.lwp2070809.speculonic.ui.composition.LocalPlaybackController
import de.lwp2070809.speculonic.ui.navigation.AppRoute
import de.lwp2070809.speculonic.ui.screens.player.components.NowPlayingScaffold
import kotlinx.coroutines.launch

private const val QUEUE_FLING_VELOCITY_THRESHOLD = 800f
private const val QUEUE_OPEN_ANIM_DURATION_MS = 280
private const val QUEUE_CLOSE_ANIM_DURATION_MS = 240

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    viewModel: NowPlayingViewModel,
    isExpanded: Boolean = false,
    isEffectivelyOnline: Boolean,
    isStreamingAllowed: Boolean,
    isVisible: Boolean = true,
    onCollapse: () -> Unit
) {
    val playbackController = LocalPlaybackController.current
    val downloadController = LocalDownloadController.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val playbackState by playbackController.playbackState.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    var showLyricsMobile by rememberSaveable { mutableStateOf(false) }
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showSleepTimerSheet by rememberSaveable { mutableStateOf(false) }
    var showSleepTimerTimeDialog by rememberSaveable { mutableStateOf(false) }
    var showSleepTimerSongsDialog by rememberSaveable { mutableStateOf(false) }
    var songInfoTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var addToPlaylistTargetId by rememberSaveable { mutableStateOf<String?>(null) }

    val alignedCurrentSong = uiState.currentSong?.takeIf { it.id == playbackState.currentSongId }

    LaunchedEffect(playbackState.currentSongId, alignedCurrentSong?.id, songInfoTargetId, addToPlaylistTargetId) {
        if (songInfoTargetId != null && alignedCurrentSong?.id != songInfoTargetId) {
            songInfoTargetId = null
        }
        if (addToPlaylistTargetId != null && alignedCurrentSong?.id != addToPlaylistTargetId) {
            addToPlaylistTargetId = null
        }
    }

    val sleepTimerSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val openThresholdPx = remember(density) { with(density) { 100.dp.toPx() } }
    val closeThresholdPx = remember(density) { with(density) { 120.dp.toPx() } }
    var containerHeightPx by remember { mutableFloatStateOf(0f) }
    var isDraggingQueue by remember { mutableStateOf(false) }
    var dragQueueProgress by remember { mutableFloatStateOf(0f) }
    var pendingSnapProgress by remember { mutableStateOf<Float?>(null) }
    var useSpringTransition by remember { mutableStateOf(false) }
    var settleRequestId by remember { mutableIntStateOf(0) }
    val queueOpenProgress = remember { Animatable(if (showQueue && !isExpanded) 1f else 0f) }

    fun currentQueueProgressValue(): Float = if (isDraggingQueue) {
        dragQueueProgress
    } else {
        pendingSnapProgress ?: queueOpenProgress.value
    }

    fun settleQueueDrag(targetOpen: Boolean) {
        pendingSnapProgress = dragQueueProgress
        useSpringTransition = true
        isDraggingQueue = false
        showQueue = targetOpen
        settleRequestId++
    }

    LaunchedEffect(isVisible) {
        if (!isVisible) {
            showQueue = false
            isDraggingQueue = false
            dragQueueProgress = 0f
            pendingSnapProgress = null
            useSpringTransition = false
            queueOpenProgress.snapTo(0f)
        }
    }

    LaunchedEffect(showQueue, isExpanded, settleRequestId) {
        if (isExpanded) {
            isDraggingQueue = false
            pendingSnapProgress = null
            useSpringTransition = false
            queueOpenProgress.snapTo(0f)
            return@LaunchedEffect
        }
        if (isDraggingQueue) return@LaunchedEffect

        pendingSnapProgress?.let { snap ->
            pendingSnapProgress = null
            queueOpenProgress.snapTo(snap)
        }

        val target = if (showQueue) 1f else 0f
        if (queueOpenProgress.value != target) {
            val spec: androidx.compose.animation.core.AnimationSpec<Float> = if (useSpringTransition) {
                spring(stiffness = Spring.StiffnessMediumLow)
            } else {
                tween(
                    durationMillis = if (showQueue) QUEUE_OPEN_ANIM_DURATION_MS else QUEUE_CLOSE_ANIM_DURATION_MS,
                    easing = FastOutSlowInEasing
                )
            }
            useSpringTransition = false
            queueOpenProgress.animateTo(targetValue = target, animationSpec = spec)
        } else {
            useSpringTransition = false
        }
    }

    // 独立歌曲音乐队列页面的二级系统返回隔离：展开时仅关闭队列页，不影响外层正在播放页面
    val queueNavEventState = rememberNavigationEventState(currentInfo = NavigationEventInfo.None)
    LaunchedEffect(showQueue, isExpanded, isVisible) {
        if (isVisible && showQueue && !isExpanded) {
            snapshotFlow { queueNavEventState.transitionState }
                .collect { transitionState ->
                    if (transitionState is NavigationEventTransitionState.InProgress) {
                        isDraggingQueue = false
                        pendingSnapProgress = null
                        queueOpenProgress.snapTo((1f - transitionState.latestEvent.progress).coerceIn(0f, 1f))
                    }
                }
        }
    }

    NavigationBackHandler(
        state = queueNavEventState,
        isBackEnabled = isVisible && showQueue && !isExpanded,
        onBackCancelled = {
            scope.launch {
                queueOpenProgress.animateTo(1f, tween(durationMillis = 180))
            }
        },
        onBackCompleted = {
            isDraggingQueue = false
            pendingSnapProgress = null
            useSpringTransition = false
            showQueue = false
        }
    )

    LaunchedEffect(playbackState.currentSongId, playbackState.currentSongTitle, playbackState.currentArtist) {
        if (playbackState.currentSongId.isNotEmpty()) {
            viewModel.loadLyrics(
                artist = playbackState.currentArtist,
                title = playbackState.currentSongTitle,
                songId = playbackState.currentSongId
            )
        } else {
            viewModel.clearCurrentSong()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size ->
                if (size.height > 0) {
                    containerHeightPx = size.height.toFloat()
                }
            }
    ) {
        NowPlayingScaffold(
            artworkId = playbackState.artworkId,
            artworkUri = playbackState.artworkUri,
            playerBackgroundMode = uiState.playerBackgroundMode,
            isVisible = isVisible,
            onCollapse = onCollapse,
            canOpenQueue = !isExpanded && !showQueue,
            contentAlphaProvider = {
                if (isExpanded) 1f else (1f - currentQueueProgressValue() * 2f).coerceIn(0f, 1f)
            },
            onQueueDragStart = {
                if (!isExpanded) {
                    dragQueueProgress = 0f
                    isDraggingQueue = true
                }
            },
            onQueueDrag = { dragUpPx ->
                if (!isExpanded && containerHeightPx > 0f) {
                    dragQueueProgress = (dragUpPx / containerHeightPx).coerceIn(0f, 1f)
                }
            },
            onQueueDragEnd = { dragUpPx, velocityY ->
                if (!isExpanded) {
                    val shouldOpen = dragUpPx > openThresholdPx || velocityY < -QUEUE_FLING_VELOCITY_THRESHOLD
                    settleQueueDrag(shouldOpen)
                }
            },
            onQueueDragCancel = {
                if (!isExpanded) {
                    settleQueueDrag(showQueue)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { }
                }
        ) { dragModifiers ->
            if (isExpanded) {
                NowPlayingExpanded(
                    playbackState = playbackState,
                    uiState = uiState,
                    playbackController = playbackController,
                    viewModel = viewModel,
                    showQueue = showQueue,
                    onShowQueueChange = { showQueue = it },
                    isEffectivelyOnline = isEffectivelyOnline,
                    isStreamingAllowed = isStreamingAllowed,
                    currentSong = alignedCurrentSong,
                    onCollapse = onCollapse,
                    onShowSleepTimer = { showSleepTimerSheet = true },
                    onShowSongInfo = { alignedCurrentSong?.let { songInfoTargetId = it.id } },
                    onAddToPlaylist = { alignedCurrentSong?.let { addToPlaylistTargetId = it.id } },
                    onDownloadClick = { alignedCurrentSong?.let(downloadController::downloadSong) },
                    onRemoveDownloadClick = { alignedCurrentSong?.let { downloadController.removeDownload(it.id) } },
                    onNavigateToAlbum = { albumId ->
                        onCollapse()
                        navigator?.navigate(AppRoute.AlbumDetail(albumId))
                    },
                    onNavigateToArtist = { artistId ->
                        onCollapse()
                        navigator?.navigate(AppRoute.ArtistDetail(artistId))
                    },
                    dragModifiers = dragModifiers
                )
            } else {
                NowPlayingMobile(
                    playbackState = playbackState,
                    uiState = uiState,
                    playbackController = playbackController,
                    viewModel = viewModel,
                    showLyrics = showLyricsMobile,
                    onToggleLyrics = { showLyricsMobile = !showLyricsMobile },
                    isEffectivelyOnline = isEffectivelyOnline,
                    isStreamingAllowed = isStreamingAllowed,
                    currentSong = alignedCurrentSong,
                    onCollapse = onCollapse,
                    onShowQueue = { showQueue = true },
                    onShowSleepTimer = { showSleepTimerSheet = true },
                    onShowSongInfo = { alignedCurrentSong?.let { songInfoTargetId = it.id } },
                    onAddToPlaylist = { alignedCurrentSong?.let { addToPlaylistTargetId = it.id } },
                    onDownloadClick = { alignedCurrentSong?.let(downloadController::downloadSong) },
                    onRemoveDownloadClick = { alignedCurrentSong?.let { downloadController.removeDownload(it.id) } },
                    onNavigateToAlbum = { albumId ->
                        onCollapse()
                        navigator?.navigate(AppRoute.AlbumDetail(albumId))
                    },
                    onNavigateToArtist = { artistId ->
                        onCollapse()
                        navigator?.navigate(AppRoute.ArtistDetail(artistId))
                    },
                    dragModifiers = dragModifiers
                )
            }
        }

        val isMobileQueueActive by remember(isExpanded) {
            computedStateOf { !isExpanded && (showQueue || currentQueueProgressValue() > 0f) }
        }
        if (isMobileQueueActive) {
            NowPlayingQueueScreen(
                queue = playbackState.currentQueue,
                currentIndex = playbackState.currentIndex,
                queueTitle = playbackState.queueTitle,
                onItemClick = { playbackController.skipToQueueItem(it) },
                onRemoveItem = { playbackController.removeFromQueue(it) },
                onClearQueue = { playbackController.clearQueue() },
                onClose = {
                    isDraggingQueue = false
                    pendingSnapProgress = null
                    useSpringTransition = false
                    showQueue = false
                },
                onDragDownStart = {
                    dragQueueProgress = pendingSnapProgress ?: queueOpenProgress.value
                    isDraggingQueue = true
                },
                onDragDownDelta = { dy ->
                    if (containerHeightPx > 0f) {
                        isDraggingQueue = true
                        dragQueueProgress = (dragQueueProgress - dy / containerHeightPx).coerceIn(0f, 1f)
                    }
                },
                onDragDownEnd = { velocityY ->
                    val draggedDownPx = (1f - dragQueueProgress) * containerHeightPx
                    val shouldClose = velocityY > QUEUE_FLING_VELOCITY_THRESHOLD ||
                        (draggedDownPx > closeThresholdPx && velocityY >= -QUEUE_FLING_VELOCITY_THRESHOLD)
                    settleQueueDrag(!shouldClose)
                },
                onDragDownCancel = {
                    settleQueueDrag(showQueue)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationY = (1f - currentQueueProgressValue()) * size.height
                    }
                    .pointerInput(Unit) {
                        detectTapGestures { }
                    }
            )
        }
    }

    if (showSleepTimerSheet) {
        val sleepTimerRemainingMillis by playbackController.sleepTimerRemainingMillis.collectAsStateWithLifecycle()
        ModalBottomSheet(
            onDismissRequest = {
                showSleepTimerTimeDialog = false
                showSleepTimerSongsDialog = false
                showSleepTimerSheet = false
            },
            sheetState = sleepTimerSheetState
        ) {
            SleepTimerOptionsView(
                currentMode = playbackState.sleepTimerMode,
                lastMinutes = uiState.lastSleepTimerMinutes,
                lastSongCount = uiState.lastSleepTimerSongCount,
                isTimerRunning = playbackState.isSleepTimerRunning,
                remainingMillis = sleepTimerRemainingMillis,
                songsRemaining = playbackState.sleepTimerSongsRemaining,
                showTimeDialog = showSleepTimerTimeDialog,
                onShowTimeDialogChange = { showSleepTimerTimeDialog = it },
                showSongsDialog = showSleepTimerSongsDialog,
                onShowSongsDialogChange = { showSleepTimerSongsDialog = it },
                onModeSelected = { mode, minutes, songCount ->
                    val message = when (mode) {
                        SleepTimerMode.TIME -> resources.getQuantityString(R.plurals.timer_stops_after_minutes, minutes, minutes)
                        SleepTimerMode.SONG_COUNT -> resources.getQuantityString(R.plurals.timer_stops_after_songs, songCount, songCount)
                        SleepTimerMode.END_OF_PLAYLIST -> resources.getString(R.string.timer_stops_at_queue_end)
                        SleepTimerMode.OFF -> return@SleepTimerOptionsView
                    }
                    playbackController.setSleepTimer(mode, minutes, songCount)
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                    if (mode == SleepTimerMode.TIME) {
                        viewModel.updateSleepTimerPreferences(minutes = minutes)
                    } else if (mode == SleepTimerMode.SONG_COUNT) {
                        viewModel.updateSleepTimerPreferences(songCount = songCount)
                    }
                    showSleepTimerTimeDialog = false
                    showSleepTimerSongsDialog = false
                    showSleepTimerSheet = false
                },
                onCancelTimer = {
                    playbackController.cancelSleepTimer()
                    showSleepTimerTimeDialog = false
                    showSleepTimerSongsDialog = false
                    showSleepTimerSheet = false
                }
            )
        }
    }

    alignedCurrentSong?.let { song ->
        if (songInfoTargetId == song.id) {
            SongDetailDialog(
                song = song,
                onDismiss = { songInfoTargetId = null },
                onNavigateToAlbum = { albumId ->
                    songInfoTargetId = null
                    onCollapse()
                    navigator?.navigate(AppRoute.AlbumDetail(albumId))
                },
                onNavigateToArtist = { artistId ->
                    songInfoTargetId = null
                    onCollapse()
                    navigator?.navigate(AppRoute.ArtistDetail(artistId))
                }
            )
        }
        if (addToPlaylistTargetId == song.id) {
            AddToPlaylistDialog(
                song = song,
                onDismiss = { addToPlaylistTargetId = null },
                onResult = { result ->
                    val message = when (result) {
                        PlaylistAddResult.SUCCESS -> resources.getString(R.string.add_to_playlist_success)
                        PlaylistAddResult.ALREADY_EXISTS -> resources.getString(R.string.song_already_in_playlist)
                        PlaylistAddResult.ERROR -> resources.getString(R.string.add_to_playlist_error)
                    }
                    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
                }
            )
        }
    }
}
