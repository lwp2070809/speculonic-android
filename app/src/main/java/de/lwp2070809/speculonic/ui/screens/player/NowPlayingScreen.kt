package de.lwp2070809.speculonic.ui.screens.player

import android.widget.Toast
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.dp
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.playback.SleepTimerMode
import de.lwp2070809.speculonic.ui.components.SongDetailDialog
import de.lwp2070809.speculonic.ui.composition.LocalNavigator
import de.lwp2070809.speculonic.ui.composition.LocalPlaybackController
import de.lwp2070809.speculonic.ui.navigation.AppRoute
import de.lwp2070809.speculonic.ui.screens.player.components.NowPlayingScaffold

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    viewModel: NowPlayingViewModel,
    isExpanded: Boolean = false,
    isEffectivelyOnline: Boolean,
    isVisible: Boolean = true,
    onCollapse: () -> Unit
) {
    val playbackController = LocalPlaybackController.current
    val navigator = LocalNavigator.current
    val playbackState by playbackController.playbackState.collectAsStateWithLifecycle()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    
    var showLyricsMobile by rememberSaveable { mutableStateOf(false) }
    var showQueue by rememberSaveable { mutableStateOf(false) }
    var showSleepTimerSheet by rememberSaveable { mutableStateOf(false) }
    var showSleepTimerTimeDialog by rememberSaveable { mutableStateOf(false) }
    var showSleepTimerSongsDialog by rememberSaveable { mutableStateOf(false) }

    val queueSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )
    val sleepTimerSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded)
    )

    var showSongInfo by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(playbackState.currentSongId, playbackState.currentSongTitle, playbackState.currentArtist) {
        if (playbackState.currentSongId.isNotEmpty()) {
            viewModel.loadLyrics(
                artist = playbackState.currentArtist,
                title = playbackState.currentSongTitle,
                songId = playbackState.currentSongId
            )
        }
    }

    NowPlayingScaffold(
        artworkId = playbackState.artworkId,
        artworkUri = playbackState.artworkUri,
        playerBackgroundMode = uiState.playerBackgroundMode,
        isVisible = isVisible,
        onCollapse = onCollapse,
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures { }
            }
    ) { dragModifier ->
        if (isExpanded) {
            NowPlayingExpanded(
                playbackState = playbackState,
                uiState = uiState,
                playbackController = playbackController,
                viewModel = viewModel,
                isEffectivelyOnline = isEffectivelyOnline,
                onCollapse = onCollapse,
                onShowQueue = { showQueue = true },
                onShowSleepTimer = { showSleepTimerSheet = true },
                onShowSongInfo = { showSongInfo = true },
                dragModifier = dragModifier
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
                onCollapse = onCollapse,
                onShowQueue = { showQueue = true },
                onShowSleepTimer = { showSleepTimerSheet = true },
                onShowSongInfo = { showSongInfo = true },
                dragModifier = dragModifier
            )
        }
    }

    
    if (showQueue) {
        ModalBottomSheet(
            onDismissRequest = { showQueue = false },
            sheetState = queueSheetState
        ) {
            QueueView(
                queue = playbackState.currentQueue,
                currentIndex = playbackState.currentIndex,
                onItemClick = { 
                    playbackController.skipToQueueItem(it)
                    showQueue = false
                },
                onRemoveItem = { playbackController.removeFromQueue(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.8f)
                    .padding(16.dp),
                applyMiniPlayerInset = false
            )
        }
    }

    
    if (showSleepTimerSheet) {
        val context = LocalContext.current
        val resources = LocalResources.current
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
                remainingMillis = playbackState.sleepTimerRemainingMillis,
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

    uiState.currentSong?.let { song ->
        if (showSongInfo) {
            SongDetailDialog(
                song = song,
                onDismiss = { showSongInfo = false },
                onNavigateToAlbum = { albumId ->
                    showSongInfo = false
                    onCollapse()
                    navigator?.navigate(AppRoute.AlbumDetail(albumId))
                },
                onNavigateToArtist = { artistId ->
                    showSongInfo = false
                    onCollapse()
                    navigator?.navigate(AppRoute.ArtistDetail(artistId))
                }
            )
        }
    }
}
