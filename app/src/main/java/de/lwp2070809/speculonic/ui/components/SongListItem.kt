package de.lwp2070809.speculonic.ui.components

import android.content.Context
import android.widget.Toast
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.network.model.PlaylistAddResult
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.ui.composition.CoverArtRequester
import de.lwp2070809.speculonic.ui.composition.LocalCoverArtRequester
import de.lwp2070809.speculonic.ui.composition.buildRequest
import de.lwp2070809.speculonic.util.FormatUtils
import de.lwp2070809.speculonic.util.MediaFormatUtils

/**
 * 在列表父级作用域中缓存并记忆常用的歌曲列表项文本，实现整表复用。
 */
@Composable
fun rememberSongListItemStrings(): SongListItemStrings {
    val resources = LocalResources.current
    val configuration = LocalConfiguration.current
    return remember(resources, configuration) {
        SongListItemStrings(
            successMsg = resources.getString(R.string.add_to_playlist_success),
            existsMsg = resources.getString(R.string.song_already_in_playlist),
            errorMsg = resources.getString(R.string.add_to_playlist_error),
            cdDownloaded = resources.getString(R.string.cd_downloaded),
            cdStar = resources.getString(R.string.cd_star),
            moreOptions = resources.getString(R.string.more_options),
            download = resources.getString(R.string.download),
            removeDownload = resources.getString(R.string.remove_download),
            songDetails = resources.getString(R.string.song_details),
            addToPlaylist = resources.getString(R.string.add_to_playlist),
            removeFromPlaylist = resources.getString(R.string.remove_from_playlist),
            incompatibleDownloadedTemplate = resources.getString(R.string.incompatible_downloaded_hint),
            unsupportedFormatTemplate = resources.getString(R.string.unsupported_format_hint)
        )
    }
}

@Composable
fun SongListItem(
    song: Song,
    isCurrentProvider: () -> Boolean,
    isEffectivelyOnline: Boolean,
    isStreamingAllowed: Boolean,
    onClick: () -> Unit,
    onStarClick: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onDownloadClick: () -> Unit = {},
    onRemoveDownloadClick: () -> Unit = {},
    transcodeIncompatible: Boolean = false,
    onRemoveFromPlaylistClick: (() -> Unit)? = null,
    isRemoveFromPlaylistEnabled: Boolean = true,
    trailingContentOverride: @Composable (() -> Unit)? = null,
    trackNumberDisplay: String? = null,
    strings: SongListItemStrings = rememberSongListItemStrings(),
    coverRequester: CoverArtRequester = LocalCoverArtRequester.current,
    context: Context = LocalContext.current
) {
    val isCurrent by remember(song.id, isCurrentProvider) {
        computedStateOf { isCurrentProvider() }
    }

    val isStarred = song.starred != null
    val isDownloaded = song.isFullyCached
    
    val isPlayable = MediaFormatUtils.isSongPlayable(
        song = song,
        transcodeIncompatible = transcodeIncompatible,
        isStreamingAllowed = isStreamingAllowed
    )

    val isEnabled = isPlayable && (isDownloaded || isStreamingAllowed)
    val alpha = if (isEnabled) 1.0f else 0.38f

    var showMenu by remember { mutableStateOf(false) }
    var showDetailDialog by rememberSaveable { mutableStateOf(false) }
    var showAddToPlaylistDialog by rememberSaveable { mutableStateOf(false) }

    if (showDetailDialog) {
        SongDetailDialog(song = song, onDismiss = { showDetailDialog = false })
    }

    if (showAddToPlaylistDialog) {
        AddToPlaylistDialog(
            song = song,
            onDismiss = { showAddToPlaylistDialog = false },
            onResult = { result ->
                val message = when (result) {
                    PlaylistAddResult.SUCCESS -> strings.successMsg
                    PlaylistAddResult.ALREADY_EXISTS -> strings.existsMsg
                    PlaylistAddResult.ERROR -> strings.errorMsg
                }
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        )
    }

    ListItem(
        colors = ListItemDefaults.colors(
            containerColor = if (isCurrent) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
            } else {
                Color.Transparent
            }
        ),
        supportingContent = { 
            Text(
                text = "${song.artist ?: ""} • ${FormatUtils.formatDuration(song.duration ?: 0)}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alpha(alpha)
            ) 
        },
        leadingContent = {
            if (trackNumberDisplay != null) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .alpha(alpha),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = trackNumberDisplay,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
            val model = remember(coverRequester, song.coverArt) {
                coverRequester.buildRequest(song.coverArt, preferLocal = true, size = 200)
            }
            AsyncImage(
                model = model,
                contentDescription = null,
                modifier = Modifier
                    .alpha(alpha)
                    .size(40.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .then(
                        if (isCurrent) {
                            Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
                        } else {
                            Modifier
                        }
                    )
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentScale = ContentScale.Crop
            )
        }
    },
        trailingContent = {
            if (trailingContentOverride != null) {
                Box(modifier = Modifier.alpha(alpha)) {
                    trailingContentOverride()
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            onStarClick(!isStarred)
                        },
                        enabled = isEffectivelyOnline,
                        modifier = Modifier.alpha(if (isEffectivelyOnline) 1.0f else 0.38f)
                    ) {
                        Icon(
                            painter = if (isStarred) {
                                rememberVectorPainter(Icons.Default.Favorite)
                            } else {
                                painterResource(R.drawable.ic_symbol_favorite_border)
                            },
                            contentDescription = strings.cdStar,
                            tint = if (isStarred) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = strings.moreOptions)
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            if (isDownloaded) {
                                SongMenuActionItem(strings.removeDownload, R.drawable.ic_symbol_delete) {
                                    onRemoveDownloadClick()
                                    showMenu = false
                                }
                            } else {
                                SongMenuActionItem(strings.download, R.drawable.ic_symbol_download, enabled = isStreamingAllowed) {
                                    onDownloadClick()
                                    showMenu = false
                                }
                            }
                            SongMenuActionItem(strings.songDetails, R.drawable.ic_symbol_info) {
                                showDetailDialog = true
                                showMenu = false
                            }
                            SongMenuActionItem(strings.addToPlaylist, R.drawable.ic_symbol_playlist_add, enabled = isEffectivelyOnline) {
                                showAddToPlaylistDialog = true
                                showMenu = false
                            }
                            if (onRemoveFromPlaylistClick != null) {
                                HorizontalDivider()
                                SongMenuActionItem(
                                    text = strings.removeFromPlaylist,
                                    iconRes = R.drawable.ic_symbol_remove_circle_outline,
                                    enabled = isRemoveFromPlaylistEnabled
                                ) {
                                    showMenu = false
                                    onRemoveFromPlaylistClick()
                                }
                            }
                        }
                    }
                }
            }
        },
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable {
                if (!isPlayable) {
                    val suffixText = (song.suffix ?: "UNKNOWN").uppercase()
                    val isDirectSupported = MediaFormatUtils.isDirectPlaybackSupported(song.suffix)
                    val isRawIncompatibleCached = song.isFullyCached && !song.isTranscoded && !isDirectSupported

                    val toastText = if (isRawIncompatibleCached) {
                        strings.formatIncompatibleDownloaded(suffixText)
                    } else {
                        strings.formatUnsupportedFormat(suffixText)
                    }
                    Toast.makeText(context, toastText, Toast.LENGTH_SHORT).show()
                } else if (isDownloaded || isStreamingAllowed) {
                    onClick()
                }
            }
    ) {
        Row(
            modifier = Modifier.alpha(alpha),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = song.title,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
                color = if (isCurrent) MaterialTheme.colorScheme.primary else Color.Unspecified,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal
            )
            if (isDownloaded) {
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = strings.cdDownloaded,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun SongMenuActionItem(
    text: String,
    @DrawableRes iconRes: Int,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    DropdownMenuItem(
        text = { Text(text) },
        leadingIcon = { Icon(painterResource(iconRes), contentDescription = null) },
        onClick = onClick,
        enabled = enabled
    )
}
