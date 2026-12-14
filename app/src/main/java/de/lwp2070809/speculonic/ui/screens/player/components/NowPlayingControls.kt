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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.playback.PlaybackController
import de.lwp2070809.speculonic.playback.PlaybackState
import de.lwp2070809.speculonic.ui.components.longPressAction

private val SongInfoShape = RoundedCornerShape(12.dp)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongInfo(
    playbackState: PlaybackState,
    currentSong: Song?,
    isEffectivelyOnline: Boolean,
    isStreamingAllowed: Boolean,
    onAddToPlaylist: () -> Unit,
    onDownloadClick: () -> Unit,
    onRemoveDownloadClick: () -> Unit,
    onNavigateToAlbum: (String) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onShowSongInfo: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null
) {
    val detailLabel = stringResource(R.string.song_details)
    val hasSong = playbackState.currentSongId.isNotEmpty()
    val canOpenDetail = onLongClick != null && currentSong != null
    var showMenu by rememberSaveable(playbackState.currentSongId) { mutableStateOf(false) }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        // 对称保留左右 48.dp 空间，使单行歌名相对容器严格视觉居中而不受右侧菜单按钮挤压偏移
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 48.dp)
                .clip(SongInfoShape)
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

        Box(modifier = Modifier.align(Alignment.CenterEnd)) {
            TooltipBox(
                positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                tooltip = { PlainTooltip { Text(stringResource(R.string.more_options)) } },
                state = rememberTooltipState()
            ) {
                IconButton(
                    onClick = { showMenu = true },
                    enabled = hasSong,
                    modifier = Modifier.alpha(if (hasSong) 1.0f else 0.38f)
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.more_options),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            NowPlayingSongMenu(
                expanded = showMenu,
                currentSong = currentSong,
                isEffectivelyOnline = isEffectivelyOnline,
                isStreamingAllowed = isStreamingAllowed,
                onDismissRequest = { showMenu = false },
                onAddToPlaylist = onAddToPlaylist,
                onDownloadClick = onDownloadClick,
                onRemoveDownloadClick = onRemoveDownloadClick,
                onNavigateToAlbum = onNavigateToAlbum,
                onNavigateToArtist = onNavigateToArtist,
                onShowSongInfo = onShowSongInfo
            )
        }
    }
}

@Composable
private fun NowPlayingSongMenu(
    expanded: Boolean,
    currentSong: Song?,
    isEffectivelyOnline: Boolean,
    isStreamingAllowed: Boolean,
    onDismissRequest: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onDownloadClick: () -> Unit,
    onRemoveDownloadClick: () -> Unit,
    onNavigateToAlbum: (String) -> Unit,
    onNavigateToArtist: (String) -> Unit,
    onShowSongInfo: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.add_to_playlist)) },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_symbol_playlist_add),
                    contentDescription = null
                )
            },
            enabled = isEffectivelyOnline && currentSong != null,
            onClick = {
                onDismissRequest()
                onAddToPlaylist()
            }
        )

        if (currentSong?.isFullyCached == true) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.remove_download)) },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_symbol_delete),
                        contentDescription = null
                    )
                },
                onClick = {
                    onDismissRequest()
                    onRemoveDownloadClick()
                }
            )
        } else {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.download)) },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_symbol_download),
                        contentDescription = null
                    )
                },
                enabled = isStreamingAllowed && currentSong != null,
                onClick = {
                    onDismissRequest()
                    onDownloadClick()
                }
            )
        }

        val albumId = currentSong?.albumId?.takeIf { it.isNotBlank() }
        if (albumId != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.go_to_album)) },
                leadingIcon = {
                    Icon(
                        painter = painterResource(R.drawable.ic_symbol_album),
                        contentDescription = null
                    )
                },
                onClick = {
                    onDismissRequest()
                    onNavigateToAlbum(albumId)
                }
            )
        }

        val artistId = currentSong?.artistId?.takeIf { it.isNotBlank() }
        if (artistId != null) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.go_to_artist)) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null
                    )
                },
                onClick = {
                    onDismissRequest()
                    onNavigateToArtist(artistId)
                }
            )
        }

        DropdownMenuItem(
            text = { Text(stringResource(R.string.song_details)) },
            leadingIcon = {
                Icon(
                    painter = painterResource(R.drawable.ic_symbol_info),
                    contentDescription = null
                )
            },
            enabled = currentSong != null,
            onClick = {
                onDismissRequest()
                onShowSongInfo()
            }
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
                val isModeHighlighted = playbackState.shuffleModeEnabled ||
                    playbackState.repeatMode == Player.REPEAT_MODE_ONE
                Icon(
                    painter = icon,
                    contentDescription = stringResource(R.string.playback_mode),
                    tint = if (isModeHighlighted) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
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
 * 以轻量分割线隔出贴底 Dock 区域，居中展示精简队列图标、实时曲目序号文案与轻巧上箭头，整行响应点击并支持指针悬停与 Tooltip 提示。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueDockRow(
    currentIndex: Int,
    queueSize: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val dockRowHeight = 56.dp
    val queueIconSize = 20.dp
    val arrowIconSize = 18.dp
    val queueLabel = if (queueSize > 0 && currentIndex in 0 until queueSize) {
        stringResource(R.string.queue_dock_progress, currentIndex + 1, queueSize)
    } else {
        stringResource(R.string.queue)
    }
    val primaryDockColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
    val arrowDockColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.56f)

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
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        painter = painterResource(id = R.drawable.ic_symbol_playlist_play),
                        contentDescription = null,
                        modifier = Modifier.size(queueIconSize),
                        tint = primaryDockColor
                    )
                    Text(
                        text = queueLabel,
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = primaryDockColor,
                        maxLines = 1
                    )
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = null,
                        modifier = Modifier.size(arrowIconSize),
                        tint = arrowDockColor
                    )
                }
            }
        }
    }
}
