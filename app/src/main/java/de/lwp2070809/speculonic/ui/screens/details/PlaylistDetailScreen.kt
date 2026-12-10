package de.lwp2070809.speculonic.ui.screens.details

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.domain.repository.PlaylistRepository.PlaylistRemovalOutcome
import de.lwp2070809.speculonic.network.model.Playlist
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.ui.components.BindTopBar
import de.lwp2070809.speculonic.ui.components.EmptyStateView
import de.lwp2070809.speculonic.ui.components.MediaDetailHeader
import de.lwp2070809.speculonic.ui.components.SongCollectionActionBar
import de.lwp2070809.speculonic.ui.components.SongListItem
import de.lwp2070809.speculonic.ui.components.TopBarState
import de.lwp2070809.speculonic.ui.components.rememberSongListItemStrings
import de.lwp2070809.speculonic.ui.composition.LocalCoverArtRequester
import de.lwp2070809.speculonic.ui.composition.LocalDownloadController
import de.lwp2070809.speculonic.ui.composition.LocalMediaItemConverter
import de.lwp2070809.speculonic.ui.composition.LocalMiniPlayerBottomInset
import de.lwp2070809.speculonic.ui.composition.LocalPlaybackController
import de.lwp2070809.speculonic.util.MediaFormatUtils

@Composable
fun PlaylistDetailScreen(
    viewModel: PlaylistDetailViewModel,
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
    val displayedSongs = uiState.songs
    val context = LocalContext.current
    val coverRequester = LocalCoverArtRequester.current
    val songStrings = rememberSongListItemStrings()
    val removeSuccessMsg = stringResource(R.string.remove_from_playlist_success)
    val removeConflictMsg = stringResource(R.string.remove_from_playlist_conflict)
    val removeErrorMsg = stringResource(R.string.remove_from_playlist_error)
    val playlistNotFoundMsg = stringResource(R.string.playlist_not_found)
    var removalSongId by rememberSaveable { mutableStateOf<String?>(null) }
    var removalIndex by rememberSaveable { mutableStateOf<Int?>(null) }

    val removal = remember(removalSongId, removalIndex, displayedSongs) {
        val idx = removalIndex
        val targetId = removalSongId
        if (idx != null && targetId != null && displayedSongs.getOrNull(idx)?.id == targetId) {
            PlaylistRemovalSelection(displayedSongs, idx)
        } else {
            null
        }
    }

    removal?.let { selection ->
        PlaylistRemovalDialog(
            songTitle = selection.songs[selection.index].title,
            canConfirm = isEffectivelyOnline && !uiState.isModifying && !uiState.isDeleted,
            onDismiss = {
                removalSongId = null
                removalIndex = null
            },
            onConfirm = {
                removalSongId = null
                removalIndex = null
                val song = selection.songs[selection.index]
                viewModel.removeFromPlaylist(song.id, selection.index, selection.songs) { outcome ->
                    val msg = when (outcome) {
                        PlaylistRemovalOutcome.REMOVED -> removeSuccessMsg
                        PlaylistRemovalOutcome.CONFLICT_REFRESHED -> removeConflictMsg
                        PlaylistRemovalOutcome.FAILED -> removeErrorMsg
                        PlaylistRemovalOutcome.NOT_FOUND -> null
                    }
                    if (msg != null) Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    val transcodeIncompatible = uiState.transcodeIncompatible
    val playableIndices = remember(uiState.songs, transcodeIncompatible, isStreamingAllowed) {
        uiState.songs.indices.filter { index ->
            MediaFormatUtils.isSongPlayable(uiState.songs[index], transcodeIncompatible, isStreamingAllowed)
        }
    }
    val playableSongs = remember(uiState.songs, playableIndices) { playableIndices.map(uiState.songs::get) }

    var isNavigatingBack by remember { mutableStateOf(false) }
    val safeBackClick: () -> Unit = remember(onBackClick) {
        {
            if (!isNavigatingBack) {
                isNavigatingBack = true
                onBackClick()
            }
        }
    }

    BindTopBar(
        topBarState = topBarState,
        title = uiState.playlist?.name.orEmpty(),
        onBackClickOverride = safeBackClick,
        showSearch = true
    )

    LaunchedEffect(uiState.isDeleted, uiState.shouldAutoExit) {
        if (uiState.isDeleted && uiState.shouldAutoExit) {
            Toast.makeText(context, playlistNotFoundMsg, Toast.LENGTH_SHORT).show()
            safeBackClick()
        }
    }

    val terminalStatusState: (@Composable androidx.compose.foundation.layout.BoxScope.() -> Unit)? = when {
        uiState.isDeleted -> ({
            EmptyStateView(
                message = stringResource(R.string.playlist_not_found),
                icon = rememberVectorPainter(Icons.Default.Info),
                messageStyle = MaterialTheme.typography.bodyLarge
            ) {
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = safeBackClick) { Text(stringResource(R.string.back_to_playlists)) }
            }
        })
        uiState.error != null && uiState.playlist == null -> ({
            EmptyStateView(
                message = uiState.error.orEmpty(),
                messageStyle = MaterialTheme.typography.bodyLarge,
                messageColor = MaterialTheme.colorScheme.error
            ) {
                Spacer(modifier = Modifier.height(16.dp))
                Button(onClick = safeBackClick) { Text(stringResource(R.string.back_to_playlists)) }
            }
        })
        else -> null
    }

    DetailScreenScaffold(
        isLoading = uiState.isLoading,
        isRefreshing = uiState.isRefreshing,
        hasContent = uiState.playlist != null,
        error = uiState.error,
        isEffectivelyOnline = isEffectivelyOnline,
        onRefresh = { viewModel.loadPlaylistDetails(forceRefresh = true, isManualRefresh = true) },
        onClearError = viewModel::clearError,
        showErrorToast = uiState.playlist != null && !uiState.isDeleted,
        customState = terminalStatusState
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentPadding = PaddingValues(bottom = 16.dp + LocalMiniPlayerBottomInset.current)
        ) {
            item(key = "playlist_header", contentType = "header") {
                PlaylistHeader(
                    playlist = uiState.playlist,
                    songCountOverride = uiState.songs.size,
                    onTogglePinned = { viewModel.togglePinned() }
                )
            }

            if (uiState.songs.isNotEmpty()) {
                item(key = "action_row", contentType = "action_row") {
                    SongCollectionActionBar(
                        songs = uiState.songs,
                        playableSongs = playableSongs,
                        queueTitle = uiState.playlist?.name,
                        isStreamingAllowed = isStreamingAllowed,
                        activeDownloads = uiState.activeDownloads,
                        downloadedIds = uiState.downloadedIds,
                        onDownloadAll = {
                            uiState.songs.filterNot { it.isFullyCached }.forEach(downloadController::downloadSong)
                        }
                    )
                }
            } else {
                item(key = "empty_content", contentType = "empty_content") {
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
                items = displayedSongs,
                key = { index, song -> "${song.id}_$index" },
                contentType = { _, _ -> "song_item" }
            ) { index, song ->
                SongListItem(
                    song = song,
                    isCurrentProvider = { song.id == currentSongIdState.value },
                    isEffectivelyOnline = isEffectivelyOnline,
                    isStreamingAllowed = isStreamingAllowed,
                    transcodeIncompatible = transcodeIncompatible,
                    strings = songStrings,
                    coverRequester = coverRequester,
                    context = context,
                    onClick = {
                        val playIndex = playableIndices.binarySearch(index)
                        if (playIndex >= 0) {
                            val mediaItems = playableSongs.map { mediaItemConverter.toMediaItem(it) }
                            playbackController.play(mediaItems, playIndex, queueTitle = uiState.playlist?.name)
                        }
                    },
                    onStarClick = { viewModel.toggleStarSong(song.id, it) },
                    onDownloadClick = { downloadController.downloadSong(song) },
                    onRemoveDownloadClick = { downloadController.removeDownload(song.id) },
                    onRemoveFromPlaylistClick = {
                        removalSongId = song.id
                        removalIndex = index
                    },
                    isRemoveFromPlaylistEnabled = isEffectivelyOnline && !uiState.isModifying
                )
            }
        }
    }
}

private data class PlaylistRemovalSelection(val songs: List<Song>, val index: Int)

@Composable
private fun PlaylistRemovalDialog(
    songTitle: String,
    canConfirm: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.remove_from_playlist)) },
        text = { Text(stringResource(R.string.remove_from_playlist_confirm, songTitle)) },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
        confirmButton = {
            TextButton(onClick = onConfirm, enabled = canConfirm) { Text(stringResource(R.string.confirm)) }
        }
    )
}

@Composable
fun PlaylistHeader(
    playlist: Playlist?,
    songCountOverride: Int = 0,
    onTogglePinned: () -> Unit = {}
) {
    val songCount = if ((playlist?.songCount ?: 0) == 0 && songCountOverride > 0) {
        songCountOverride
    } else {
        playlist?.songCount ?: 0
    }
    val pinned = playlist?.pinned == true
    MediaDetailHeader(
        coverArtId = playlist?.coverArt,
        title = playlist?.name.orEmpty(),
        subtitle = playlist?.owner.orEmpty(),
        metaText = pluralStringResource(R.plurals.songs_count, songCount, songCount),
        trailingContent = {
            IconButton(onClick = onTogglePinned) {
                Icon(
                    painter = painterResource(if (pinned) R.drawable.ic_symbol_push_pin_filled else R.drawable.ic_symbol_push_pin),
                    contentDescription = stringResource(
                        if (pinned) R.string.content_description_unpin_playlist else R.string.content_description_pin_playlist
                    ),
                    tint = if (pinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    )
}
