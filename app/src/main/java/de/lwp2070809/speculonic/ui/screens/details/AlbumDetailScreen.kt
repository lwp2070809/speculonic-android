package de.lwp2070809.speculonic.ui.screens.details

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.network.model.Album
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.ui.components.BindTopBar
import de.lwp2070809.speculonic.ui.components.MediaDetailHeader
import de.lwp2070809.speculonic.ui.components.SongCollectionActionBar
import de.lwp2070809.speculonic.ui.components.SongListItem
import de.lwp2070809.speculonic.ui.components.TopBarState
import de.lwp2070809.speculonic.ui.components.filterPlayableSongs
import de.lwp2070809.speculonic.ui.components.playSongFromList
import de.lwp2070809.speculonic.ui.components.rememberSongListItemStrings
import de.lwp2070809.speculonic.ui.composition.LocalCoverArtRequester
import de.lwp2070809.speculonic.ui.composition.LocalDownloadController
import de.lwp2070809.speculonic.ui.composition.LocalMediaItemConverter
import de.lwp2070809.speculonic.ui.composition.LocalMiniPlayerBottomInset
import de.lwp2070809.speculonic.ui.composition.LocalPlaybackController
import de.lwp2070809.speculonic.util.FormatUtils

@Composable
fun AlbumDetailScreen(
    viewModel: AlbumDetailViewModel,
    topBarState: TopBarState,
    isEffectivelyOnline: Boolean,
    isStreamingAllowed: Boolean,
    onBackClick: () -> Unit
) {
    val mediaItemConverter = LocalMediaItemConverter.current
    val downloadController = LocalDownloadController.current
    val playbackController = LocalPlaybackController.current
    val playbackStateState = playbackController.playbackState.collectAsStateWithLifecycle()
    val currentSongIdState = remember { computedStateOf { playbackStateState.value.currentSongId } }
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val songStrings = rememberSongListItemStrings()
    val coverRequester = LocalCoverArtRequester.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val transcodeIncompatible = uiState.transcodeIncompatible

    BindTopBar(
        topBarState = topBarState,
        title = uiState.album?.name.orEmpty(),
        onBackClickOverride = onBackClick,
        showSearch = true,
        actions = {
            val canStar = isEffectivelyOnline && uiState.album != null
            IconButton(
                onClick = { viewModel.toggleStar() },
                enabled = canStar,
                modifier = Modifier.alpha(if (canStar) 1.0f else 0.38f)
            ) {
                val isStarred = uiState.album?.starred != null
                Icon(
                    painter = if (isStarred) {
                        rememberVectorPainter(Icons.Default.Star)
                    } else {
                        painterResource(R.drawable.ic_symbol_star_border)
                    },
                    contentDescription = stringResource(R.string.cd_star),
                    tint = if (isStarred) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )

    val playableSongs = remember(uiState.songs, transcodeIncompatible, isStreamingAllowed) {
        uiState.songs.filterPlayableSongs(transcodeIncompatible, isStreamingAllowed)
    }
    val discGroups = remember(uiState.songs) { uiState.songs.groupBy { it.discNumber ?: 1 }.toSortedMap() }
    val isMultiDisc = discGroups.size > 1

    DetailScreenScaffold(
        isLoading = uiState.isLoading,
        isRefreshing = uiState.isRefreshing,
        hasContent = uiState.album != null,
        error = uiState.error,
        isEffectivelyOnline = isEffectivelyOnline,
        onRefresh = { viewModel.loadAlbumDetails(forceRefresh = true, isManualRefresh = true) },
        onClearError = viewModel::clearError
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 16.dp + LocalMiniPlayerBottomInset.current)
        ) {
            item(key = "album_header", contentType = "header") {
                AlbumHeader(album = uiState.album)
            }

            if (uiState.songs.isNotEmpty()) {
                item(key = "action_row", contentType = "action_row") {
                    SongCollectionActionBar(
                        songs = uiState.songs,
                        playableSongs = playableSongs,
                        queueTitle = uiState.album?.name,
                        isStreamingAllowed = isStreamingAllowed,
                        activeDownloads = uiState.activeDownloads,
                        downloadedIds = uiState.downloadedIds,
                        onDownloadAll = {
                            uiState.songs.filterNot { it.isFullyCached }.forEach(downloadController::downloadSong)
                        }
                    )
                }
            }

            discGroups.forEach { (discNum, songsInDisc) ->
                if (isMultiDisc) {
                    item(key = "disc_header_$discNum", contentType = "disc_header") {
                        DiscSectionHeader(
                            discNumber = discNum,
                            discTitle = uiState.album?.discTitles?.find { it.disc == discNum }?.title,
                            songs = songsInDisc,
                            isStreamingAllowed = isStreamingAllowed,
                            transcodeIncompatible = transcodeIncompatible,
                            onPlayDisc = {
                                val discPlayable = songsInDisc.filterPlayableSongs(transcodeIncompatible, isStreamingAllowed)
                                val mediaItems = discPlayable.map { mediaItemConverter.toMediaItem(it) }
                                if (mediaItems.isNotEmpty()) {
                                    val queueTitle = uiState.album?.let { album ->
                                        val discName = album.discTitles.find { it.disc == discNum }?.title
                                        val discLabel = if (!discName.isNullOrBlank()) {
                                            resources.getString(R.string.disc_named_format, discNum, discName)
                                        } else {
                                            resources.getString(R.string.disc_format, discNum)
                                        }
                                        "${album.name} • $discLabel"
                                    }
                                    playbackController.play(mediaItems, 0, shuffle = false, queueTitle = queueTitle)
                                }
                            }
                        )
                    }
                }

                itemsIndexed(
                    items = songsInDisc,
                    key = { _, song -> song.id },
                    contentType = { _, _ -> "song_item" }
                ) { index, song ->
                    SongListItem(
                        song = song,
                        isCurrentProvider = { song.id == currentSongIdState.value },
                        isEffectivelyOnline = isEffectivelyOnline,
                        isStreamingAllowed = isStreamingAllowed,
                        transcodeIncompatible = transcodeIncompatible,
                        trackNumberDisplay = (song.track ?: (index + 1)).toString(),
                        strings = songStrings,
                        coverRequester = coverRequester,
                        context = context,
                        onClick = {
                            playbackController.playSongFromList(playableSongs, song.id, mediaItemConverter, uiState.album?.name)
                        },
                        onStarClick = { viewModel.toggleStarSong(song.id, it) },
                        onDownloadClick = { downloadController.downloadSong(song) },
                        onRemoveDownloadClick = { downloadController.removeDownload(song.id) }
                    )
                }
            }
        }
    }
}


@Composable
fun AlbumHeader(album: Album?) {
    val songCount = album?.songCount ?: 0
    MediaDetailHeader(
        coverArtId = album?.coverArt,
        title = album?.name ?: "",
        subtitle = album?.artist ?: stringResource(R.string.unknown_artist),
        metaText = "${pluralStringResource(R.plurals.songs_count, songCount, songCount)} • " +
            FormatUtils.formatDuration(album?.duration ?: 0)
    )
}

@Composable
fun DiscSectionHeader(
    discNumber: Int,
    discTitle: String?,
    songs: List<Song>,
    isStreamingAllowed: Boolean,
    transcodeIncompatible: Boolean,
    onPlayDisc: () -> Unit
) {
    val playableSongs = remember(songs, transcodeIncompatible, isStreamingAllowed) {
        songs.filterPlayableSongs(transcodeIncompatible, isStreamingAllowed)
    }
    val isPlayEnabled = remember(playableSongs, isStreamingAllowed) {
        playableSongs.isNotEmpty() && (isStreamingAllowed || playableSongs.any { it.isFullyCached })
    }
    val totalDuration = remember(songs) { songs.sumOf { it.duration ?: 0 } }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 8.dp, top = 16.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = if (!discTitle.isNullOrBlank()) {
                    stringResource(R.string.disc_named_format, discNumber, discTitle)
                } else {
                    stringResource(R.string.disc_format, discNumber)
                },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = pluralStringResource(
                    R.plurals.disc_summary_format,
                    songs.size,
                    songs.size,
                    FormatUtils.formatDuration(totalDuration)
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        IconButton(
            onClick = onPlayDisc,
            enabled = isPlayEnabled,
            modifier = Modifier.alpha(if (isPlayEnabled) 1.0f else 0.38f)
        ) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = stringResource(R.string.cd_play_disc),
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}
