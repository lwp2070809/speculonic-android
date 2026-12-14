package de.lwp2070809.speculonic.ui.screens.library

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.ui.components.SongListItem
import de.lwp2070809.speculonic.ui.components.filterPlayableSongs
import de.lwp2070809.speculonic.ui.components.rememberSongListItemStrings
import de.lwp2070809.speculonic.ui.composition.LocalCoverArtRequester
import de.lwp2070809.speculonic.ui.composition.LocalDownloadController
import de.lwp2070809.speculonic.ui.composition.LocalIsDualPane
import de.lwp2070809.speculonic.ui.composition.LocalMediaItemConverter
import de.lwp2070809.speculonic.ui.composition.LocalMiniPlayerBottomInset
import de.lwp2070809.speculonic.ui.composition.LocalNavigator
import de.lwp2070809.speculonic.ui.composition.LocalPlaybackController
import de.lwp2070809.speculonic.ui.navigation.AppRoute
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun AllSongsList(
    songsPaged: LazyPagingItems<Song>,
    isEffectivelyOnline: Boolean,
    isStreamingAllowed: Boolean,
    transcodeIncompatible: Boolean,
    onStarClick: (String, Boolean) -> Unit = { _, _ -> }
) {
    val mediaItemConverter = LocalMediaItemConverter.current
    val downloadController = LocalDownloadController.current
    val playbackController = LocalPlaybackController.current
    val playbackStateState = playbackController.playbackState.collectAsStateWithLifecycle()
    val currentSongIdState = remember { computedStateOf { playbackStateState.value.currentSongId } }
    val scope = rememberCoroutineScope()
    val allSongsTitle = stringResource(R.string.all_songs)
    val isDualPane = LocalIsDualPane.current
    val navigator = LocalNavigator.current
    val songStrings = rememberSongListItemStrings()
    val coverRequester = LocalCoverArtRequester.current
    val context = LocalContext.current

    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 340.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 8.dp, end = 8.dp, bottom = 16.dp + LocalMiniPlayerBottomInset.current),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(
            count = songsPaged.itemCount,
            key = { index -> songsPaged.peek(index)?.id ?: "placeholder_index_$index" },
            contentType = { "song" }
        ) { index ->
            val song = songsPaged[index]
            if (song != null) {
                SongListItem(
                    song = song,
                    isCurrentProvider = { song.id == currentSongIdState.value },
                    isEffectivelyOnline = isEffectivelyOnline,
                    isStreamingAllowed = isStreamingAllowed,
                    transcodeIncompatible = transcodeIncompatible,
                    coverRequester = coverRequester,
                    context = context,
                    onClick = {
                        if (isDualPane) {
                            song.albumId?.takeIf { it.isNotBlank() }?.let { albumId ->
                                navigator?.navigate(AppRoute.AlbumDetail(albumId))
                            }
                        }
                        scope.launch {
                            val totalCount = songsPaged.itemCount
                            val windowSize = 100
                            val windowStart = if (totalCount <= windowSize) 0 else (index - 50).coerceIn(0, totalCount - windowSize)
                            val windowEnd = minOf(windowStart + windowSize, totalCount)
                            val playableSongs = (windowStart until windowEnd)
                                .mapNotNull { songsPaged.peek(it) }
                                .filterPlayableSongs(transcodeIncompatible, isStreamingAllowed)
                            val targetSong = songsPaged.peek(index)
                            val startIndex = playableSongs.indexOfFirst { it.id == targetSong?.id }
                            if (startIndex != -1) {
                                val mediaItems = withContext(Dispatchers.Default) {
                                    playableSongs.map { mediaItemConverter.toMediaItem(it) }
                                }
                                if (mediaItems.isNotEmpty()) {
                                    playbackController.play(mediaItems, startIndex, queueTitle = allSongsTitle)
                                }
                            }
                        }
                    },
                    onStarClick = { onStarClick(song.id, it) },
                    onDownloadClick = { downloadController.downloadSong(song) },
                    onRemoveDownloadClick = { downloadController.removeDownload(song.id) },
                    strings = songStrings
                )
            } else {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f), shape = MaterialTheme.shapes.small)
                )
            }
        }

        val loadingModifier = when {
            songsPaged.loadState.refresh is LoadState.Loading -> Modifier.fillMaxWidth().height(240.dp)
            songsPaged.loadState.append is LoadState.Loading -> Modifier.fillMaxWidth().padding(16.dp)
            else -> null
        }
        if (loadingModifier != null) {
            item(
                key = "all_songs_loading",
                contentType = "loading",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Box(modifier = loadingModifier, contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        }
    }
}
