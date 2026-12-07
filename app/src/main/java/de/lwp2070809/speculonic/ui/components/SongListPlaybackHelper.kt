package de.lwp2070809.speculonic.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.playback.PlaybackController
import de.lwp2070809.speculonic.ui.composition.LocalMediaItemConverter
import de.lwp2070809.speculonic.ui.composition.LocalPlaybackController
import de.lwp2070809.speculonic.ui.composition.MediaItemConverter
import de.lwp2070809.speculonic.util.MediaFormatUtils

fun List<Song>.filterPlayableSongs(
    transcodeIncompatible: Boolean,
    isStreamingAllowed: Boolean
): List<Song> = filter { song ->
    MediaFormatUtils.isSongPlayable(song, transcodeIncompatible, isStreamingAllowed)
}

fun PlaybackController.playSongFromList(
    songs: List<Song>,
    targetSongId: String,
    converter: MediaItemConverter,
    queueTitle: String? = null
) {
    val targetIndex = songs.indexOfFirst { it.id == targetSongId }
    if (targetIndex != -1) {
        val mediaItems = songs.map { converter.toMediaItem(it) }
        if (mediaItems.isNotEmpty()) {
            play(mediaItems, targetIndex, queueTitle = queueTitle)
        }
    }
}

@Composable
fun SongCollectionActionBar(
    songs: List<Song>,
    playableSongs: List<Song>,
    queueTitle: String?,
    isStreamingAllowed: Boolean,
    activeDownloads: Set<String>,
    downloadedIds: Set<String>,
    onDownloadAll: () -> Unit,
    onBeforePlay: () -> Unit = {}
) {
    val playbackController = LocalPlaybackController.current
    val mediaItemConverter = LocalMediaItemConverter.current
    val isDownloading = remember(songs, activeDownloads) { songs.any { it.id in activeDownloads } }
    val isAllDownloaded = remember(songs, downloadedIds) { songs.isNotEmpty() && songs.all { it.isFullyCached } }
    val isPlayActionsEnabled = remember(playableSongs, downloadedIds, isStreamingAllowed) {
        playableSongs.isNotEmpty() && (isStreamingAllowed || playableSongs.any { it.isFullyCached })
    }
    ActionButtonsRow(
        onPlayAll = {
            onBeforePlay()
            val mediaItems = playableSongs.map { mediaItemConverter.toMediaItem(it) }
            if (mediaItems.isNotEmpty()) {
                playbackController.play(mediaItems, 0, shuffle = false, queueTitle = queueTitle)
            }
        },
        onShuffle = {
            onBeforePlay()
            val mediaItems = playableSongs.map { mediaItemConverter.toMediaItem(it) }
            if (mediaItems.isNotEmpty()) {
                playbackController.play(mediaItems, mediaItems.indices.random(), shuffle = true, queueTitle = queueTitle)
            }
        },
        onDownloadAll = onDownloadAll,
        isStreamingAllowed = isStreamingAllowed,
        isDownloading = isDownloading,
        isDownloadEnabled = !isAllDownloaded,
        isPlayAllEnabled = isPlayActionsEnabled,
        isShuffleEnabled = isPlayActionsEnabled
    )
}
