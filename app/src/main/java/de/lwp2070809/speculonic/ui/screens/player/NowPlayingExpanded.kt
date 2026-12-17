package de.lwp2070809.speculonic.ui.screens.player

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.playback.PlaybackController
import de.lwp2070809.speculonic.playback.PlaybackState
import de.lwp2070809.speculonic.ui.screens.player.components.MainControls
import de.lwp2070809.speculonic.ui.screens.player.components.NowPlayingDragModifiers
import de.lwp2070809.speculonic.ui.screens.player.components.NowPlayingTopBar
import de.lwp2070809.speculonic.ui.screens.player.components.PlaybackSeekBar
import de.lwp2070809.speculonic.ui.screens.player.components.SongInfo
import de.lwp2070809.speculonic.ui.screens.player.components.SquareArtworkCard
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 平板电脑/横屏宽屏沉浸式播放器双栏布局。
 * 左栏呈现通用顶栏（含睡眠定时器胶囊）、大封面、长按看详情的歌曲信息与完整控制底座；
 * 右栏支持“歌词 / 队列”双态点击与左右滑动手势原地平滑切换，左栏始终常驻同屏。
 */
@Composable
fun NowPlayingExpanded(
    playbackState: PlaybackState,
    uiState: NowPlayingUiState,
    playbackController: PlaybackController,
    viewModel: NowPlayingViewModel,
    showQueue: Boolean,
    onShowQueueChange: (Boolean) -> Unit,
    isEffectivelyOnline: Boolean,
    isStreamingAllowed: Boolean,
    currentSong: Song?,
    onCollapse: () -> Unit,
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
    val pagerState = rememberPagerState(
        initialPage = if (showQueue) 1 else 0,
        pageCount = { 2 }
    )
    val coroutineScope = rememberCoroutineScope()
    val queueListState = rememberLazyListState()
    val currentOnShowQueueChange by rememberUpdatedState(onShowQueueChange)

    val isQueuePageTargeted = showQueue || pagerState.currentPage == 1
    LaunchedEffect(isQueuePageTargeted) {
        if (isQueuePageTargeted && playbackState.currentIndex in playbackState.currentQueue.indices) {
            queueListState.scrollToItem((playbackState.currentIndex - 1).coerceAtLeast(0))
        }
    }

    LaunchedEffect(showQueue) {
        val targetPage = if (showQueue) 1 else 0
        if (pagerState.targetPage != targetPage) {
            pagerState.animateScrollToPage(
                page = targetPage,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            )
        }
    }

    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.settledPage }
            .distinctUntilChanged()
            .collect { settled ->
                currentOnShowQueueChange(settled == 1)
            }
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .navigationBarsPadding()
    ) {
        // 左半栏（1f 权重）：顶栏、大唱片封面及主播放控制（支持下滑折叠）
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(start = 32.dp, end = 24.dp, top = 16.dp, bottom = 16.dp)
                .then(dragModifiers.collapseOnly),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            NowPlayingTopBar(
                title = playbackState.queueTitle,
                isSleepTimerRunning = playbackState.isSleepTimerRunning,
                sleepTimerMode = playbackState.sleepTimerMode,
                sleepTimerRemainingMillisFlow = playbackController.sleepTimerRemainingMillis,
                sleepTimerSongsRemaining = playbackState.sleepTimerSongsRemaining,
                onCollapse = onCollapse,
                onShowSleepTimer = onShowSleepTimer
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                SquareArtworkCard(
                    artworkId = playbackState.artworkId,
                    artworkUri = playbackState.artworkUri,
                    isPlaying = playbackState.showPauseButton
                )
            }

            // 控制底座核心区
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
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
                    onLongClick = onShowSongInfo
                )
                PlaybackSeekBar(playbackState, playbackController)
                MainControls(
                    playbackState = playbackState,
                    playbackController = playbackController,
                    isStarred = uiState.isStarred,
                    isEffectivelyOnline = isEffectivelyOnline,
                    onToggleFavorite = { viewModel.toggleFavorite() }
                )
            }
        }

        // 右半栏（1f 权重）：“歌词 / 队列”双态容器（支持顶部点击与左右滑动切换，保持独立垂直滚动）
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(end = 32.dp, top = 16.dp, bottom = 16.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
        ) {
            ExpandedRightPaneSwitcher(
                showQueue = pagerState.currentPage == 1,
                pageProgressProvider = {
                    (pagerState.currentPage + pagerState.currentPageOffsetFraction).coerceIn(0f, 1f)
                },
                onSelectQueue = { targetQueue ->
                    val targetPage = if (targetQueue) 1 else 0
                    onShowQueueChange(targetQueue)
                    coroutineScope.launch {
                        pagerState.animateScrollToPage(
                            page = targetPage,
                            animationSpec = spring(
                                dampingRatio = Spring.DampingRatioNoBouncy,
                                stiffness = Spring.StiffnessMedium
                            )
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp)
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.2f))

            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) { page ->
                if (page == 0) {
                    LyricsView(
                        lyricsLines = uiState.lyricsLines,
                        rawLyrics = uiState.rawLyrics,
                        currentPositionFlow = playbackController.currentPosition,
                        isLoading = uiState.isLoadingLyrics,
                        onSeek = { playbackController.seekTo(it) },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    NowPlayingQueueContent(
                        queue = playbackState.currentQueue,
                        currentIndex = playbackState.currentIndex,
                        onItemClick = { playbackController.skipToQueueItem(it) },
                        onRemoveItem = { playbackController.removeFromQueue(it) },
                        listState = queueListState,
                        showSummaryRow = true,
                        onClearQueue = { playbackController.clearQueue() },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

@Composable
private fun ExpandedRightPaneSwitcher(
    showQueue: Boolean,
    pageProgressProvider: () -> Float,
    onSelectQueue: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isDark = colorScheme.surface.luminance() < 0.5f
    val trackColor = if (isDark) {
        colorScheme.surfaceContainerLowest.copy(alpha = 0.72f)
    } else {
        colorScheme.surfaceDim.copy(alpha = 0.72f)
    }
    val indicatorColor = if (isDark) {
        lerp(colorScheme.surfaceContainerHighest, colorScheme.onSurface, 0.16f)
    } else {
        colorScheme.surfaceBright.copy(alpha = 0.96f)
    }
    val indicatorBorderColor = if (isDark) {
        colorScheme.onSurface.copy(alpha = 0.14f)
    } else {
        colorScheme.outlineVariant.copy(alpha = 0.4f)
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = trackColor
        ) {
            Layout(
                modifier = Modifier
                    .padding(4.dp)
                    .selectableGroup(),
                content = {
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(indicatorColor)
                            .border(width = 1.dp, color = indicatorBorderColor, shape = CircleShape)
                    )
                    PaneSwitchLabel(
                        label = stringResource(R.string.lyrics),
                        selected = !showQueue,
                        selectionFractionProvider = { 1f - pageProgressProvider() },
                        onClick = { onSelectQueue(false) }
                    )
                    PaneSwitchLabel(
                        label = stringResource(R.string.tab_queue),
                        selected = showQueue,
                        selectionFractionProvider = pageProgressProvider,
                        onClick = { onSelectQueue(true) }
                    )
                }
            ) { measurables, constraints ->
                val gapPx = 4.dp.roundToPx()
                val lyricsMeasurable = measurables[1]
                val queueMeasurable = measurables[2]
                val maxAllowedTabWidth = if (constraints.hasBoundedWidth) {
                    ((constraints.maxWidth - gapPx) / 2).coerceAtLeast(0)
                } else {
                    Int.MAX_VALUE
                }
                val intrinsicWidth = maxOf(
                    lyricsMeasurable.maxIntrinsicWidth(constraints.maxHeight),
                    queueMeasurable.maxIntrinsicWidth(constraints.maxHeight)
                )
                val minTabWidth = (constraints.minWidth / 2).coerceAtMost(maxAllowedTabWidth)
                val pillWidth = intrinsicWidth.coerceIn(minTabWidth, maxAllowedTabWidth)
                val tabConstraints = Constraints(
                    minWidth = pillWidth,
                    maxWidth = pillWidth,
                    minHeight = 0,
                    maxHeight = constraints.maxHeight
                )
                val lyricsPlaceable = lyricsMeasurable.measure(tabConstraints)
                val queuePlaceable = queueMeasurable.measure(tabConstraints)
                val pillHeight = maxOf(lyricsPlaceable.height, queuePlaceable.height)
                val indicatorPlaceable = measurables[0].measure(
                    Constraints.fixed(pillWidth, pillHeight)
                )
                val totalWidth = pillWidth * 2 + gapPx

                layout(totalWidth, pillHeight) {
                    val progress = pageProgressProvider().coerceIn(0f, 1f)
                    val indicatorX = (progress * (pillWidth + gapPx)).roundToInt()
                    indicatorPlaceable.placeRelative(indicatorX, 0)
                    lyricsPlaceable.placeRelative(0, (pillHeight - lyricsPlaceable.height) / 2)
                    queuePlaceable.placeRelative(
                        pillWidth + gapPx,
                        (pillHeight - queuePlaceable.height) / 2
                    )
                }
            }
        }
    }
}

@Composable
private fun PaneSwitchLabel(
    label: String,
    selected: Boolean,
    selectionFractionProvider: () -> Float,
    onClick: () -> Unit
) {
    val selectedColor = MaterialTheme.colorScheme.onSurface
    val unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant
    val labelStyle = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)

    Box(
        modifier = Modifier
            .clip(CircleShape)
            .selectable(
                selected = selected,
                role = Role.Tab,
                onClick = onClick
            )
            .padding(horizontal = 20.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        BasicText(
            text = label,
            style = labelStyle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = ColorProducer {
                lerp(unselectedColor, selectedColor, selectionFractionProvider().coerceIn(0f, 1f))
            }
        )
    }
}
