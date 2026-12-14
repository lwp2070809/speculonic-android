package de.lwp2070809.speculonic.ui.screens.player.components

import android.net.Uri
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import de.lwp2070809.speculonic.data.PlayerBackgroundMode
import kotlin.math.abs
import kotlin.math.roundToInt

private enum class LockedVerticalDirection {
    UP,
    DOWN
}

@Immutable
data class NowPlayingDragModifiers(
    val collapseOnly: Modifier,
    val bidirectional: Modifier
)

/**
 * 正在播放页面的统一外壳容器。
 * 采用基于 touchSlop 的单一垂直手势方向锁定仲裁：
 * - 初始向下（dy > 0）：触发页面跟手下拉折叠位移，超过阈值 150.dp 后收起播放器；
 * - 初始向上（dy < 0）：触发上划拉出音乐队列回调。
 */
@Composable
fun NowPlayingScaffold(
    artworkId: String?,
    artworkUri: Uri?,
    playerBackgroundMode: PlayerBackgroundMode,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
    isVisible: Boolean = true,
    canOpenQueue: Boolean = true,
    contentAlphaProvider: () -> Float = { 1f },
    onQueueDragStart: () -> Unit = {},
    onQueueDrag: (Float) -> Unit = {},
    onQueueDragEnd: (dragUpPx: Float, velocityY: Float) -> Unit = { _, _ -> },
    onQueueDragCancel: () -> Unit = {},
    content: @Composable (dragModifiers: NowPlayingDragModifiers) -> Unit
) {
    val surfaceColor = MaterialTheme.colorScheme.surface
    val primaryColor = MaterialTheme.colorScheme.primary

    val gradientBrush = remember(primaryColor, surfaceColor) {
        Brush.verticalGradient(
            colors = listOf(
                primaryColor.copy(alpha = 0.18f),
                primaryColor.copy(alpha = 0.06f),
                surfaceColor
            )
        )
    }

    var dragOffset by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }

    LaunchedEffect(isVisible) {
        if (isVisible) {
            // 仅在重新展开进入时归零，避免退场动画窗内重开残留此前下拉位移
            isDragging = false
            dragOffset = 0f
        }
    }

    val animatedOffset by animateFloatAsState(
        targetValue = dragOffset,
        animationSpec = if (isDragging) tween(0) else spring(),
        label = "dragOffset"
    )

    val currentOnCollapse by rememberUpdatedState(onCollapse)
    val currentCanOpenQueue by rememberUpdatedState(canOpenQueue)
    val currentOnQueueDragStart by rememberUpdatedState(onQueueDragStart)
    val currentOnQueueDrag by rememberUpdatedState(onQueueDrag)
    val currentOnQueueDragEnd by rememberUpdatedState(onQueueDragEnd)
    val currentOnQueueDragCancel by rememberUpdatedState(onQueueDragCancel)
    val density = LocalDensity.current

    fun createDragModifier(allowUp: Boolean): Modifier {
        val collapseThresholdPx = with(density) { 150.dp.toPx() }
        return Modifier.pointerInput(allowUp, collapseThresholdPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                var totalDx = 0f
                var totalDy = 0f
                var lockedDirection: LockedVerticalDirection? = null
                val touchSlop = viewConfiguration.touchSlop

                var searching = true
                while (searching) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id }
                    if (change == null || !change.pressed || change.isConsumed) {
                        searching = false
                    } else {
                        val delta = change.positionChange()
                        totalDx += delta.x
                        totalDy += delta.y

                        if (abs(totalDx) > touchSlop && abs(totalDx) > abs(totalDy)) {
                            searching = false
                        } else if (abs(totalDy) > touchSlop) {
                            val candidate = if (totalDy > 0f) LockedVerticalDirection.DOWN else LockedVerticalDirection.UP
                            if (candidate == LockedVerticalDirection.DOWN || (allowUp && currentCanOpenQueue)) {
                                lockedDirection = candidate
                                change.consume()
                            }
                            searching = false
                        }
                    }
                }

                when (lockedDirection) {
                    LockedVerticalDirection.DOWN -> {
                        isDragging = true
                        dragOffset = totalDy.coerceAtLeast(0f)
                        var completed = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    completed = true
                                    break
                                }
                                val dy = change.positionChange().y
                                dragOffset = (dragOffset + dy).coerceAtLeast(0f)
                                change.consume()
                            }
                        } finally {
                            isDragging = false
                            if (completed && dragOffset > collapseThresholdPx) {
                                // 保持拖拽末位位移至容器退场动画结束，避免提前清零引发顶部闪烁回跳
                                currentOnCollapse()
                            } else {
                                dragOffset = 0f
                            }
                        }
                    }

                    LockedVerticalDirection.UP -> {
                        val velocityTracker = VelocityTracker()
                        var dragUpPx = (-totalDy).coerceAtLeast(0f)
                        currentOnQueueDragStart()
                        currentOnQueueDrag(dragUpPx)
                        var completed = false
                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                if (change == null || !change.pressed) {
                                    completed = true
                                    break
                                }
                                val dy = change.positionChange().y
                                dragUpPx = (dragUpPx - dy).coerceAtLeast(0f)
                                velocityTracker.addPosition(change.uptimeMillis, Offset(0f, -dragUpPx))
                                currentOnQueueDrag(dragUpPx)
                                change.consume()
                            }
                        } finally {
                            if (completed) {
                                val velocityY = velocityTracker.calculateVelocity().y
                                currentOnQueueDragEnd(dragUpPx, velocityY)
                            } else {
                                currentOnQueueDragCancel()
                            }
                        }
                    }

                    null -> Unit
                }
            }
        }
    }

    val dragModifiers = remember(density) {
        NowPlayingDragModifiers(
            collapseOnly = createDragModifier(allowUp = false),
            bidirectional = createDragModifier(allowUp = true)
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .offset { IntOffset(0, animatedOffset.roundToInt()) }
            .background(surfaceColor)
    ) {
        // 1. 高斯模糊背景
        PlayerBlurBackground(
            artworkId = artworkId,
            artworkUri = artworkUri,
            playerBackgroundMode = playerBackgroundMode
        )

        // 2. 主题渐变蒙层
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(gradientBrush)
        )

        // 3. 页面内容架构（含顶部胶囊指示条与内容插槽）
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .graphicsLayer { alpha = contentAlphaProvider() }
        ) {
            // 遵循 M3 模态规范的顶部居中拖拽把手
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp, bottom = 4.dp)
                    .then(dragModifiers.collapseOnly),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp, 4.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                        .clickable { onCollapse() }
                )
            }

            // 内容插槽区，分发单向/双向垂直手势修饰符
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                content(dragModifiers)
            }
        }
    }
}
