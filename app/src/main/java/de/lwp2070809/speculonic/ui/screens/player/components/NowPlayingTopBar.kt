package de.lwp2070809.speculonic.ui.screens.player.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.playback.SleepTimerMode
import de.lwp2070809.speculonic.util.FormatUtils
import kotlinx.coroutines.flow.StateFlow

/**
 * 正在播放页面的通用无状态顶部工具栏。
 * 包含左侧折叠箭头、视觉居中的队列/来源标题以及右侧睡眠定时器入口（未开启为图标，运行中切换为紧凑胶囊）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingTopBar(
    title: String?,
    isSleepTimerRunning: Boolean,
    sleepTimerMode: SleepTimerMode,
    sleepTimerRemainingMillisFlow: StateFlow<Long>,
    sleepTimerSongsRemaining: Int,
    onCollapse: () -> Unit,
    onShowSleepTimer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val activeTimer = isSleepTimerRunning && sleepTimerMode != SleepTimerMode.OFF

    Layout(
        modifier = modifier.fillMaxWidth(),
        content = {
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                tooltip = { PlainTooltip { Text(stringResource(R.string.close)) } },
                state = rememberTooltipState()
            ) {
                IconButton(onClick = onCollapse) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = stringResource(R.string.close),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )

            Box(contentAlignment = Alignment.CenterEnd) {
                AnimatedContent(
                    targetState = activeTimer,
                    transitionSpec = {
                        fadeIn(tween(180)) togetherWith fadeOut(tween(180))
                    },
                    label = "SleepTimerPillTransition"
                ) { running ->
                    if (running) {
                        SleepTimerCompactPill(
                            sleepTimerMode = sleepTimerMode,
                            remainingMillisFlow = sleepTimerRemainingMillisFlow,
                            songsRemaining = sleepTimerSongsRemaining,
                            onClick = onShowSleepTimer
                        )
                    } else {
                        TooltipBox(
                            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
                            tooltip = { PlainTooltip { Text(stringResource(R.string.sleep_timer)) } },
                            state = rememberTooltipState()
                        ) {
                            IconButton(onClick = onShowSleepTimer) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_symbol_timer_outlined),
                                    contentDescription = stringResource(R.string.sleep_timer),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { measurables, constraints ->
        val looseConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val leftPlaceable = measurables[0].measure(looseConstraints)
        val rightPlaceable = measurables[2].measure(looseConstraints)

        val gapPx = 8.dp.roundToPx()
        val maxCenterWidth = (constraints.maxWidth - leftPlaceable.width - rightPlaceable.width - gapPx * 2)
            .coerceAtLeast(0)
        val centerPlaceable = measurables[1].measure(
            looseConstraints.copy(maxWidth = maxCenterWidth)
        )

        val minBarHeight = 48.dp.roundToPx()
        val barHeight = maxOf(minBarHeight, leftPlaceable.height, centerPlaceable.height, rightPlaceable.height)
        val layoutWidth = if (constraints.hasBoundedWidth) constraints.maxWidth else {
            leftPlaceable.width + centerPlaceable.width + rightPlaceable.width + gapPx * 2
        }

        val rightX = (layoutWidth - rightPlaceable.width).coerceAtLeast(0)
        val idealCenterX = (layoutWidth - centerPlaceable.width) / 2
        val minCenterX = leftPlaceable.width + gapPx
        val maxCenterX = (rightX - gapPx - centerPlaceable.width).coerceAtLeast(minCenterX)
        val centerX = idealCenterX.coerceIn(minCenterX, maxCenterX)

        layout(layoutWidth, barHeight) {
            leftPlaceable.placeRelative(0, (barHeight - leftPlaceable.height) / 2)
            centerPlaceable.placeRelative(centerX, (barHeight - centerPlaceable.height) / 2)
            rightPlaceable.placeRelative(rightX, (barHeight - rightPlaceable.height) / 2)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SleepTimerCompactPill(
    sleepTimerMode: SleepTimerMode,
    remainingMillisFlow: StateFlow<Long>,
    songsRemaining: Int,
    onClick: () -> Unit
) {
    val compactLabel = when (sleepTimerMode) {
        SleepTimerMode.TIME -> {
            val remainingMillis by remainingMillisFlow.collectAsStateWithLifecycle()
            FormatUtils.formatDuration(remainingMillis)
        }
        SleepTimerMode.SONG_COUNT -> pluralStringResource(
            R.plurals.sleep_timer_compact_songs,
            songsRemaining,
            songsRemaining
        )
        SleepTimerMode.END_OF_PLAYLIST -> stringResource(R.string.sleep_timer_compact_queue_end)
        SleepTimerMode.OFF -> ""
    }
    val statusDescription = stringResource(R.string.cd_sleep_timer_status, compactLabel)

    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
        tooltip = { PlainTooltip { Text(stringResource(R.string.sleep_timer)) } },
        state = rememberTooltipState()
    ) {
        Surface(
            onClick = onClick,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.78f),
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            modifier = Modifier.semantics { contentDescription = statusDescription }
        ) {
            Row(
                modifier = Modifier
                    .heightIn(min = 32.dp)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_symbol_timer),
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = compactLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}
