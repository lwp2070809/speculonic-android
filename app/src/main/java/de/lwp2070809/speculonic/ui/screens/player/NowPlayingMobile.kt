package de.lwp2070809.speculonic.ui.screens.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.playback.PlaybackController
import de.lwp2070809.speculonic.playback.PlaybackState
import de.lwp2070809.speculonic.ui.screens.player.components.MainControls
import de.lwp2070809.speculonic.ui.screens.player.components.NowPlayingDragModifiers
import de.lwp2070809.speculonic.ui.screens.player.components.NowPlayingTopBar
import de.lwp2070809.speculonic.ui.screens.player.components.PlaybackSeekBar
import de.lwp2070809.speculonic.ui.screens.player.components.QueueDockRow
import de.lwp2070809.speculonic.ui.screens.player.components.SongInfo
import de.lwp2070809.speculonic.ui.screens.player.components.SquareArtworkCard

/**
 * 手机移动端（窄屏）沉浸式播放器单栏布局。
 * 垂直流式排版：顶部工具栏（含睡眠定时器胶囊）、封面/歌词切换区、长按看详情的歌曲信息、
 * 进度条、含收藏的主控区以及贴底音乐队列触发 Dock 行。
 */
@Composable
fun NowPlayingMobile(
    playbackState: PlaybackState,
    uiState: NowPlayingUiState,
    playbackController: PlaybackController,
    viewModel: NowPlayingViewModel,
    showLyrics: Boolean,
    onToggleLyrics: () -> Unit,
    isEffectivelyOnline: Boolean,
    isStreamingAllowed: Boolean,
    currentSong: Song?,
    onCollapse: () -> Unit,
    onShowQueue: () -> Unit,
    onShowSleepTimer: () -> Unit,
    onShowSongInfo: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownloadClick: () -> Unit,
    onRemoveDownloadClick: () -> Unit,
    onNavigateToAlbum: (String) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    dragModifiers: NowPlayingDragModifiers,
    modifier: Modifier = Modifier
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val scrimBrush = remember(surfaceColor) {
        Brush.verticalGradient(
            colors = listOf(
                Color.Transparent,
                surfaceColor.copy(alpha = 0.3f),
                surfaceColor.copy(alpha = 0.7f),
                surfaceColor
            )
        )
    }

    Column(modifier = modifier.fillMaxSize()) {
        // 1. 上半部分（占 2f）：顶部栏、大封面/歌词及歌曲基础信息
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(2f)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                NowPlayingTopBar(
                    title = playbackState.queueTitle,
                    isSleepTimerRunning = playbackState.isSleepTimerRunning,
                    sleepTimerMode = playbackState.sleepTimerMode,
                    sleepTimerRemainingMillisFlow = playbackController.sleepTimerRemainingMillis,
                    sleepTimerSongsRemaining = playbackState.sleepTimerSongsRemaining,
                    onCollapse = onCollapse,
                    onShowSleepTimer = onShowSleepTimer,
                    modifier = dragModifiers.collapseOnly
                )

                Spacer(modifier = Modifier.height(16.dp))

                // 封面与歌词切换双向过渡区：保持 State 对象并在 graphicsLayer 内读取，避免动画期间逐帧重组
                val lyricsProgressState = animateFloatAsState(
                    targetValue = if (showLyrics) 1f else 0f,
                    animationSpec = tween(durationMillis = 250),
                    label = "LyricsTransition"
                )
                val showArtwork by remember { computedStateOf { lyricsProgressState.value < 1f } }
                val showLyricsLayer by remember { computedStateOf { lyricsProgressState.value > 0f } }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .then(if (!showLyrics) dragModifiers.bidirectional else Modifier),
                    contentAlignment = Alignment.Center
                ) {
                    if (showArtwork) {
                        SquareArtworkCard(
                            artworkId = playbackState.artworkId,
                            artworkUri = playbackState.artworkUri,
                            isPlaying = playbackState.showPauseButton,
                            transitionProgressProvider = { 1f - lyricsProgressState.value },
                            onClick = onToggleLyrics
                        )
                    }

                    if (showLyricsLayer) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val progress = lyricsProgressState.value
                                    val lyricsScale = 0.92f + 0.08f * progress
                                    alpha = progress
                                    scaleX = lyricsScale
                                    scaleY = lyricsScale
                                }
                                .clip(RoundedCornerShape(24.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                        ) {
                            LyricsView(
                                lyricsLines = uiState.lyricsLines,
                                rawLyrics = uiState.rawLyrics,
                                currentPositionFlow = playbackController.currentPosition,
                                isLoading = uiState.isLoadingLyrics,
                                onSeek = { playbackController.seekTo(it) },
                                onClick = onToggleLyrics,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                SongInfo(
                    playbackState = playbackState,
                    currentSong = currentSong,
                    isEffectivelyOnline = isEffectivelyOnline,
                    isStreamingAllowed = isStreamingAllowed,
                    onAddToPlaylist = onAddToPlaylist,
                    onDownloadClick = onDownloadClick,
                    onRemoveDownloadClick = onRemoveDownloadClick,
                    onNavigateToAlbum = onNavigateToAlbum,
                    onNavigateToArtist = onNavigateToArtist,
                    onShowSongInfo = onShowSongInfo,
                    onLongClick = onShowSongInfo,
                    modifier = dragModifiers.bidirectional
                )
            }
        }

        // 2. 下半部分（占 1f）：进度条、主播放按钮组及贴底音乐队列 Dock 行
        Box(
            modifier = Modifier
                .navigationBarsPadding()
                .fillMaxWidth()
                .weight(1f)
                .background(scrimBrush)
                .then(dragModifiers.bidirectional)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.SpaceEvenly
                ) {
                    PlaybackSeekBar(playbackState, playbackController)
                    MainControls(
                        playbackState = playbackState,
                        playbackController = playbackController,
                        isStarred = uiState.isStarred,
                        isEffectivelyOnline = isEffectivelyOnline,
                        onToggleFavorite = { viewModel.toggleFavorite() }
                    )
                }

                QueueDockRow(
                    currentIndex = playbackState.currentIndex,
                    queueSize = playbackState.currentQueue.size,
                    onClick = onShowQueue
                )
            }
        }
    }
}
