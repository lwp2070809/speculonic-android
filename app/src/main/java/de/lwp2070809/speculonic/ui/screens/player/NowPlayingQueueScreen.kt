package de.lwp2070809.speculonic.ui.screens.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import coil3.compose.AsyncImage
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.playback.realArtist
import de.lwp2070809.speculonic.playback.realTitle
import de.lwp2070809.speculonic.playback.resolveEffectiveDuration
import de.lwp2070809.speculonic.ui.components.ConfirmDialog
import de.lwp2070809.speculonic.ui.components.EmptyStateView
import de.lwp2070809.speculonic.ui.composition.CoverArtRequester
import de.lwp2070809.speculonic.ui.composition.LocalCoverArtRequester
import de.lwp2070809.speculonic.ui.composition.buildRequest
import de.lwp2070809.speculonic.util.CoverArtKeyUtils
import de.lwp2070809.speculonic.util.FormatUtils
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive

private val QueueRowShape = RoundedCornerShape(12.dp)
private val QueueThumbShape = RoundedCornerShape(8.dp)

private data class QueueRowDisplayData(
    val title: String,
    val subtitle: String,
    val coverArtId: String?,
    val fallbackUri: Uri?
)

private class QueuePullDownNestedScroll(
    private val listState: LazyListState,
    private val onStart: () -> Unit,
    private val onDelta: (Float) -> Unit,
    private val onEnd: (Float) -> Unit,
    private val onCancel: () -> Unit
) : NestedScrollConnection {
    private var accumulatedPullDown = 0f
    private var hasActivePullDown = false

    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
        if (source != NestedScrollSource.UserInput || !hasActivePullDown) return Offset.Zero
        if (available.y >= 0f || accumulatedPullDown <= 0f) return Offset.Zero

        val consumedY = available.y.coerceAtLeast(-accumulatedPullDown)
        accumulatedPullDown += consumedY
        onDelta(consumedY)
        return Offset(0f, consumedY)
    }

    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource
    ): Offset {
        val atTop = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset == 0
        if (source == NestedScrollSource.UserInput && atTop && available.y > 0f) {
            if (!hasActivePullDown) {
                hasActivePullDown = true
                onStart()
            }
            accumulatedPullDown += available.y
            onDelta(available.y)
            return Offset(0f, available.y)
        }
        return Offset.Zero
    }

    override suspend fun onPreFling(available: Velocity): Velocity {
        if (hasActivePullDown) {
            hasActivePullDown = false
            accumulatedPullDown = 0f
            onEnd(available.y)
            return available
        }
        return Velocity.Zero
    }

    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
        if (hasActivePullDown) {
            hasActivePullDown = false
            accumulatedPullDown = 0f
            onEnd(available.y)
        }
        return Velocity.Zero
    }

    fun cancelIfActive() {
        if (hasActivePullDown) {
            hasActivePullDown = false
            accumulatedPullDown = 0f
            onCancel()
        }
    }
}

/**
 * 移动端及窄屏分屏态下的独立全屏歌曲音乐队列页面。
 * 支持顶部拖拽把手及列表顶部的下拉收起手势、明确关闭按钮、限宽 640dp 居中排版与 Edge-to-Edge 避让。
 */
@OptIn(UnstableApi::class)
@Composable
fun NowPlayingQueueScreen(
    queue: List<MediaItem>,
    currentIndex: Int,
    queueTitle: String?,
    onItemClick: (Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onClose: () -> Unit,
    onDragDownStart: () -> Unit,
    onDragDownDelta: (Float) -> Unit,
    onDragDownEnd: (Float) -> Unit,
    onDragDownCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val gradientBrush = remember(surfaceColor) {
        Brush.verticalGradient(
            colors = listOf(
                surfaceColor.copy(alpha = 0.55f),
                surfaceColor.copy(alpha = 0.85f),
                surfaceColor.copy(alpha = 0.96f)
            )
        )
    }

    var showClearConfirm by rememberSaveable { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val currentOnDragStart by rememberUpdatedState(onDragDownStart)
    val currentOnDragDelta by rememberUpdatedState(onDragDownDelta)
    val currentOnDragEnd by rememberUpdatedState(onDragDownEnd)
    val currentOnDragCancel by rememberUpdatedState(onDragDownCancel)

    val headerDragModifier = remember {
        Modifier.pointerInput(Unit) {
            val velocityTracker = VelocityTracker()
            var trackedY = 0f
            detectVerticalDragGestures(
                onDragStart = {
                    trackedY = 0f
                    velocityTracker.resetTracking()
                    currentOnDragStart()
                },
                onVerticalDrag = { change, dragAmount ->
                    trackedY += dragAmount
                    velocityTracker.addPosition(change.uptimeMillis, Offset(0f, trackedY))
                    currentOnDragDelta(dragAmount)
                    change.consume()
                },
                onDragEnd = {
                    val velocityY = velocityTracker.calculateVelocity().y
                    currentOnDragEnd(velocityY)
                },
                onDragCancel = { currentOnDragCancel() }
            )
        }
    }

    // 仅当列表已在顶部且向下拉动时，将多余垂直滚动透传为队列页面下滑收起位移
    val listNestedScroll = remember(listState) {
        QueuePullDownNestedScroll(
            listState = listState,
            onStart = { currentOnDragStart() },
            onDelta = { currentOnDragDelta(it) },
            onEnd = { currentOnDragEnd(it) },
            onCancel = { currentOnDragCancel() }
        )
    }

    DisposableEffect(listNestedScroll) {
        onDispose { listNestedScroll.cancelIfActive() }
    }

    if (showClearConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.clear_queue),
            message = stringResource(R.string.confirm_clear_queue),
            confirmText = stringResource(R.string.action_clear),
            isDestructive = true,
            onConfirm = {
                showClearConfirm = false
                onClearQueue()
            },
            onDismiss = { showClearConfirm = false }
        )
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val totalDurationMs = remember(queue) {
        queue.sumOf { item -> resolveEffectiveDuration(C.TIME_UNSET, item).coerceAtLeast(0L) }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(gradientBrush)
    ) {

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
            ) {
                Column(modifier = Modifier.fillMaxWidth().then(headerDragModifier)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 4.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp, 4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                                .clickable(onClick = onClose)
                        )
                    }

                    QueueScreenTopHeader(
                        queueCount = queue.size,
                        totalDurationMs = totalDurationMs,
                        queueTitle = queueTitle,
                        onClose = onClose,
                        onClearClick = if (queue.isNotEmpty()) {
                            { showClearConfirm = true }
                        } else {
                            null
                        }
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))

                NowPlayingQueueContent(
                    queue = queue,
                    currentIndex = currentIndex,
                    onItemClick = onItemClick,
                    onRemoveItem = onRemoveItem,
                    listState = listState,
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 8.dp,
                        bottom = navBarBottom + 16.dp
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .nestedScroll(listNestedScroll)
                        .pointerInput(listNestedScroll) {
                            coroutineScope {
                                while (isActive) {
                                    awaitPointerEventScope {
                                        awaitFirstDown(requireUnconsumed = false)
                                        do {
                                            val event = awaitPointerEvent(PointerEventPass.Final)
                                        } while (event.changes.any { it.pressed })
                                    }
                                    withFrameNanos { }
                                    listNestedScroll.cancelIfActive()
                                }
                            }
                        }
                )
            }
        }
    }
}

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueScreenTopHeader(
    queueCount: Int,
    totalDurationMs: Long,
    queueTitle: String?,
    onClose: () -> Unit,
    onClearClick: (() -> Unit)?
) {
    val countText = pluralStringResource(R.plurals.songs_count, queueCount, queueCount)
    val summaryText = buildString {
        if (!queueTitle.isNullOrBlank()) {
            append(queueTitle)
            append(" · ")
        }
        append(countText)
        if (totalDurationMs > 0L) {
            append(" · ")
            append(FormatUtils.formatDuration(totalDurationMs))
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
            tooltip = { PlainTooltip { Text(stringResource(R.string.close)) } },
            state = rememberTooltipState()
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.close),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 8.dp)
        ) {
            Text(
                text = stringResource(R.string.queue),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = summaryText,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (onClearClick != null) {
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                tooltip = { PlainTooltip { Text(stringResource(R.string.clear_queue)) } },
                state = rememberTooltipState()
            ) {
                IconButton(onClick = onClearClick) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_symbol_clear_all),
                        contentDescription = stringResource(R.string.clear_queue),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * 可复用的音乐队列列表内容组件（同时承接移动端全屏队列页与平板端右栏原地队列模式）。
 */
@OptIn(UnstableApi::class)
@Composable
fun NowPlayingQueueContent(
    queue: List<MediaItem>,
    currentIndex: Int,
    onItemClick: (Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(),
    contentPadding: PaddingValues = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
    showSummaryRow: Boolean = false,
    onClearQueue: (() -> Unit)? = null
) {
    val coverRequester = LocalCoverArtRequester.current
    val unknownTitle = stringResource(R.string.not_playing)
    val unknownArtist = stringResource(R.string.not_playing_artist)
    val removeContentDesc = stringResource(R.string.remove_from_queue)
    var showClearConfirm by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (currentIndex in queue.indices) {
            listState.scrollToItem((currentIndex - 1).coerceAtLeast(0))
        }
    }

    if (showClearConfirm && onClearQueue != null) {
        ConfirmDialog(
            title = stringResource(R.string.clear_queue),
            message = stringResource(R.string.confirm_clear_queue),
            confirmText = stringResource(R.string.action_clear),
            isDestructive = true,
            onConfirm = {
                showClearConfirm = false
                onClearQueue()
            },
            onDismiss = { showClearConfirm = false }
        )
    }

    Column(modifier = modifier) {
        if (showSummaryRow && queue.isNotEmpty()) {
            val totalDurationMs = remember(queue) {
                queue.sumOf { item -> resolveEffectiveDuration(C.TIME_UNSET, item).coerceAtLeast(0L) }
            }
            val countText = pluralStringResource(R.plurals.songs_count, queue.size, queue.size)
            val summaryText = if (totalDurationMs > 0L) {
                "$countText · ${FormatUtils.formatDuration(totalDurationMs)}"
            } else {
                countText
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = summaryText,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (onClearQueue != null) {
                    IconButton(
                        onClick = { showClearConfirm = true },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_symbol_clear_all),
                            contentDescription = stringResource(R.string.clear_queue),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (queue.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                EmptyStateView(
                    message = stringResource(R.string.queue_empty),
                    icon = painterResource(id = R.drawable.ic_symbol_playlist_play)
                )
            }
        } else {
            val itemKeys = remember(queue) {
                val counts = HashMap<String, Int>(queue.size)
                queue.map { item ->
                    val mediaId = item.mediaId
                    val occurrence = counts.getOrDefault(mediaId, 0)
                    counts[mediaId] = occurrence + 1
                    if (occurrence == 0) mediaId else "${mediaId}_$occurrence"
                }
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = contentPadding,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                itemsIndexed(
                    items = queue,
                    key = { index, _ -> itemKeys[index] },
                    contentType = { _, _ -> "queue_item" }
                ) { index, item ->
                    QueueSongRow(
                        item = item,
                        isCurrent = index == currentIndex,
                        unknownTitle = unknownTitle,
                        unknownArtist = unknownArtist,
                        removeContentDesc = removeContentDesc,
                        coverRequester = coverRequester,
                        onClick = { onItemClick(index) },
                        onRemove = { onRemoveItem(index) }
                    )
                }
            }
        }
    }
}

@OptIn(UnstableApi::class)
@Composable
private fun QueueSongRow(
    item: MediaItem,
    isCurrent: Boolean,
    unknownTitle: String,
    unknownArtist: String,
    removeContentDesc: String,
    coverRequester: CoverArtRequester,
    onClick: () -> Unit,
    onRemove: () -> Unit
) {
    val rowData = remember(item, unknownTitle, unknownArtist) {
        val metadata = item.mediaMetadata
        val title = metadata.realTitle.ifEmpty { unknownTitle }
        val artist = metadata.realArtist.ifEmpty { unknownArtist }
        val durationMs = resolveEffectiveDuration(C.TIME_UNSET, item)
        val subtitle = if (durationMs > 0L) {
            "$artist · ${FormatUtils.formatDuration(durationMs)}"
        } else {
            artist
        }
        val coverArtId = metadata.extras?.getString("coverArtId")
        val fallbackUri = CoverArtKeyUtils.stripVolatileParams(metadata.artworkUri)
        QueueRowDisplayData(
            title = title,
            subtitle = subtitle,
            coverArtId = coverArtId,
            fallbackUri = fallbackUri
        )
    }

    val containerColor = if (isCurrent) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f)
    } else {
        Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(QueueRowShape)
            .background(containerColor)
            .clickable(onClick = onClick)
            .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        QueueItemThumbnail(
            coverArtId = rowData.coverArtId,
            fallbackUri = rowData.fallbackUri,
            isCurrent = isCurrent,
            coverRequester = coverRequester
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = rowData.title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = rowData.subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Default.Close,
                contentDescription = removeContentDesc,
                modifier = Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun QueueItemThumbnail(
    coverArtId: String?,
    fallbackUri: Uri?,
    isCurrent: Boolean,
    coverRequester: CoverArtRequester
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(QueueThumbShape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (coverArtId != null || fallbackUri != null) {
            val model = remember(coverArtId, fallbackUri, coverRequester) {
                coverRequester.buildRequest(
                    id = coverArtId,
                    preferLocal = true,
                    size = 160,
                    fallbackUri = fallbackUri
                )
            }
            AsyncImage(
                model = model,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Icon(
                painter = painterResource(id = R.drawable.ic_symbol_music_note),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        }

        if (isCurrent) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_symbol_volume_up),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                    tint = Color.White
                )
            }
        }
    }
}
