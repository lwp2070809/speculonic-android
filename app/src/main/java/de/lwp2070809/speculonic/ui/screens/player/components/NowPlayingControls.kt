package de.lwp2070809.speculonic.ui.screens.player.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.playback.PlaybackController
import de.lwp2070809.speculonic.playback.PlaybackState
import de.lwp2070809.speculonic.ui.components.longPressAction

@Composable
fun SongInfo(
    playbackState: PlaybackState,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null
) {
    val detailLabel = stringResource(R.string.song_details)
    val canOpenDetail = onLongClick != null && playbackState.currentSongId.isNotEmpty()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .longPressAction(
                longClickLabel = detailLabel,
                enabled = canOpenDetail,
                onLongPress = { onLongClick?.invoke() }
            )
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = playbackState.currentSongTitle.ifEmpty {
                stringResource(R.string.not_playing)
            },
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = playbackState.currentArtist.ifEmpty {
                stringResource(R.string.not_playing_artist)
            },
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.secondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainControls(
    playbackState: PlaybackState,
    playbackController: PlaybackController,
    isStarred: Boolean,
    isEffectivelyOnline: Boolean,
    onToggleFavorite: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text(stringResource(R.string.playback_mode)) } },
            state = rememberTooltipState()
        ) {
            IconButton(
                onClick = { playbackController.togglePlaybackMode() }
            ) {
                val icon = when {
                    playbackState.shuffleModeEnabled -> painterResource(id = R.drawable.ic_symbol_shuffle)
                    playbackState.repeatMode == Player.REPEAT_MODE_ONE -> painterResource(id = R.drawable.ic_symbol_repeat_one)
                    else -> painterResource(id = R.drawable.ic_symbol_repeat)
                }
                Icon(
                    painter = icon,
                    contentDescription = stringResource(R.string.playback_mode),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            IconButton(onClick = { playbackController.skipToPrevious() }) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_symbol_skip_previous),
                    contentDescription = stringResource(R.string.cd_previous),
                    modifier = Modifier.size(36.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            FloatingActionButton(
                onClick = { playbackController.togglePlayPause() },
                shape = CircleShape,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(72.dp)
            ) {
                Icon(
                    painter = if (playbackState.showPauseButton) {
                        painterResource(id = R.drawable.ic_symbol_pause)
                    } else {
                        rememberVectorPainter(Icons.Default.PlayArrow)
                    },
                    contentDescription = stringResource(
                        if (playbackState.showPauseButton) R.string.content_description_pause else R.string.play
                    ),
                    modifier = Modifier.size(40.dp)
                )
            }

            IconButton(onClick = { playbackController.skipToNext() }) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_symbol_skip_next),
                    contentDescription = stringResource(R.string.cd_next),
                    modifier = Modifier.size(36.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        val favoriteEnabled = isEffectivelyOnline && playbackState.currentSongId.isNotEmpty()
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text(stringResource(R.string.favorite)) } },
            state = rememberTooltipState()
        ) {
            IconButton(
                onClick = onToggleFavorite,
                enabled = favoriteEnabled,
                modifier = Modifier.alpha(if (favoriteEnabled) 1.0f else 0.38f)
            ) {
                Icon(
                    imageVector = if (isStarred) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = stringResource(R.string.favorite),
                    tint = if (isStarred) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

/**
 * 手机端底部音乐队列触发行：
 * 以轻量分割线隔出贴底 Dock 区域，居中展示队列图标与向上指示箭头，整行响应点击并支持指针悬停与 Tooltip 提示。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueDockRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dockRowHeight = 56.dp
    val queueIconSize = 32.dp
    val arrowIconSize = 30.dp
    val iconSpacing = 16.dp

    Column(modifier = modifier.fillMaxWidth()) {
        HorizontalDivider(
            modifier = Modifier.padding(horizontal = 24.dp),
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)
        )
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text(stringResource(R.string.open_queue_hint)) } },
            state = rememberTooltipState()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(dockRowHeight)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = onClick),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(iconSpacing)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_symbol_playlist_play),
                        contentDescription = stringResource(R.string.queue),
                        modifier = Modifier.size(queueIconSize),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = null,
                        modifier = Modifier.size(arrowIconSize),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}
