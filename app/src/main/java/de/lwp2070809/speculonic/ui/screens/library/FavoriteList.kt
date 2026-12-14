package de.lwp2070809.speculonic.ui.screens.library

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.ui.components.SongCollectionActionBar
import de.lwp2070809.speculonic.ui.components.SongListItem
import de.lwp2070809.speculonic.ui.components.filterPlayableSongs
import de.lwp2070809.speculonic.ui.components.playSongFromList
import de.lwp2070809.speculonic.ui.components.rememberSongListItemStrings
import de.lwp2070809.speculonic.ui.components.showOfflineRefreshToast
import de.lwp2070809.speculonic.ui.composition.LocalCoverArtRequester
import de.lwp2070809.speculonic.ui.composition.LocalDownloadController
import de.lwp2070809.speculonic.ui.composition.LocalIsDualPane
import de.lwp2070809.speculonic.ui.composition.LocalMediaItemConverter
import de.lwp2070809.speculonic.ui.composition.LocalMiniPlayerBottomInset
import de.lwp2070809.speculonic.ui.composition.LocalNavigator
import de.lwp2070809.speculonic.ui.composition.LocalPlaybackController
import de.lwp2070809.speculonic.ui.navigation.AppRoute

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FavoriteList(
    songs: List<Song>,
    isEffectivelyOnline: Boolean,
    isStreamingAllowed: Boolean,
    transcodeIncompatible: Boolean,
    activeDownloads: Set<String>,
    downloadedIds: Set<String>,
    onRefresh: () -> Unit,
    isRefreshing: Boolean,
    onDownloadAllClick: () -> Unit,
    onStarClick: (String, Boolean, (Boolean) -> Unit) -> Unit = { _, _, _ -> }
) {
    val mediaItemConverter = LocalMediaItemConverter.current
    val downloadController = LocalDownloadController.current
    val playbackController = LocalPlaybackController.current
    val playbackStateState = playbackController.playbackState.collectAsStateWithLifecycle()
    val currentSongIdState = remember { computedStateOf { playbackStateState.value.currentSongId } }
    val failedMessage = stringResource(R.string.failed_to_fetch_remote)
    val favoriteQueueTitle = stringResource(R.string.favorite)
    val context = LocalContext.current
    val isDualPane = LocalIsDualPane.current
    val navigator = LocalNavigator.current
    val songStrings = rememberSongListItemStrings()
    val coverRequester = LocalCoverArtRequester.current
    val playableSongs = remember(songs, transcodeIncompatible, isStreamingAllowed) {
        songs.filterPlayableSongs(transcodeIncompatible, isStreamingAllowed)
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { if (isEffectivelyOnline) onRefresh() else context.showOfflineRefreshToast() },
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 340.dp),
            modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp + LocalMiniPlayerBottomInset.current),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (songs.isNotEmpty()) {
                item(
                    key = "favorite_count_header",
                    contentType = "header",
                    span = { GridItemSpan(maxLineSpan) }
                ) {
                    Text(
                        text = pluralStringResource(R.plurals.songs_count, songs.size, songs.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
                    )
                }
                item(
                    key = "favorite_action_bar",
                    contentType = "action_bar",
                    span = { GridItemSpan(maxLineSpan) }
                ) {
                    SongCollectionActionBar(
                        songs = songs,
                        playableSongs = playableSongs,
                        queueTitle = favoriteQueueTitle,
                        isStreamingAllowed = isStreamingAllowed,
                        activeDownloads = activeDownloads,
                        downloadedIds = downloadedIds,
                        onDownloadAll = onDownloadAllClick
                    )
                }
            } else {
                item(
                    key = "favorite_empty_state",
                    contentType = "empty",
                    span = { GridItemSpan(maxLineSpan) }
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.no_content_available),
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            itemsIndexed(
                items = songs,
                key = { _, song -> song.id },
                contentType = { _, _ -> "song" }
            ) { _, song ->
                SongListItem(
                    song = song,
                    isCurrentProvider = { song.id == currentSongIdState.value },
                    isEffectivelyOnline = isEffectivelyOnline,
                    isStreamingAllowed = isStreamingAllowed,
                    transcodeIncompatible = transcodeIncompatible,
                    onClick = {
                        if (isDualPane) {
                            song.albumId?.takeIf { it.isNotBlank() }?.let { albumId ->
                                navigator?.navigate(AppRoute.AlbumDetail(albumId))
                            }
                        }
                        playbackController.playSongFromList(playableSongs, song.id, mediaItemConverter, favoriteQueueTitle)
                    },
                    onStarClick = { star ->
                        onStarClick(song.id, star) { success ->
                            if (!success) {
                                Toast.makeText(context, failedMessage, Toast.LENGTH_SHORT).show()
                                onRefresh()
                            }
                        }
                    },
                    onDownloadClick = { downloadController.downloadSong(song) },
                    onRemoveDownloadClick = { downloadController.removeDownload(song.id) },
                    strings = songStrings,
                    coverRequester = coverRequester,
                    context = context
                )
            }
        }
    }
}
