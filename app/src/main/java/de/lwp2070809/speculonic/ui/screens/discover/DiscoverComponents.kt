package de.lwp2070809.speculonic.ui.screens.discover

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.network.model.Album
import de.lwp2070809.speculonic.network.model.Playlist
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.ui.components.MediaCoverCard
import de.lwp2070809.speculonic.ui.components.SongListItem
import de.lwp2070809.speculonic.ui.components.rememberSongListItemStrings
import de.lwp2070809.speculonic.ui.composition.LocalCoverArtRequester
import de.lwp2070809.speculonic.ui.composition.LocalDownloadController
import de.lwp2070809.speculonic.ui.composition.LocalPlaybackController

@Composable
fun SectionHeader(
    title: String,
    onViewAllClick: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
        if (onViewAllClick != null) {
            TextButton(
                onClick = onViewAllClick,
                contentPadding = PaddingValues(horizontal = 8.dp)
            ) {
                Text(stringResource(R.string.view_all))
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
fun FavoriteSongsRow(
    songs: List<Song>,
    isEffectivelyOnline: Boolean,
    isStreamingAllowed: Boolean,
    transcodeIncompatible: Boolean,
    onSongClick: (Song) -> Unit,
    onStarClick: (String, Boolean) -> Unit = { _, _ -> }
) {
    val playbackController = LocalPlaybackController.current
    val playbackStateState = playbackController.playbackState.collectAsStateWithLifecycle()
    val currentSongIdState = remember { computedStateOf { playbackStateState.value.currentSongId } }
    val strings = rememberSongListItemStrings()
    val coverRequester = LocalCoverArtRequester.current
    val context = LocalContext.current

    val downloadController = LocalDownloadController.current
    Column(modifier = Modifier.padding(horizontal = 16.dp)) {
        songs.take(3).forEach { song ->
            key(song.id) {
                SongListItem(
                    song = song,
                    isCurrentProvider = { song.id == currentSongIdState.value },
                    isEffectivelyOnline = isEffectivelyOnline,
                    isStreamingAllowed = isStreamingAllowed,
                    transcodeIncompatible = transcodeIncompatible,
                    onClick = { onSongClick(song) },
                    onStarClick = { star ->
                        onStarClick(song.id, star)
                    },
                    onDownloadClick = { downloadController.downloadSong(song) },
                    onRemoveDownloadClick = { downloadController.removeDownload(song.id) },
                    strings = strings,
                    coverRequester = coverRequester,
                    context = context
                )
            }
        }
    }
}

@Composable
fun AlbumRow(
    albums: List<Album>,
    onAlbumClick: (Album) -> Unit
) {
    val unknownArtistText = stringResource(R.string.unknown_artist)
    val coverRequester = LocalCoverArtRequester.current
    HorizontalMediaRow(
        items = albums,
        key = { it.id },
        contentType = "album_card"
    ) { album ->
        MediaCoverCard(
            title = album.name,
            subtitle = album.artist ?: unknownArtistText,
            coverArtId = album.coverArt,
            onClick = { onAlbumClick(album) },
            modifier = Modifier.width(140.dp),
            clipCard = true,
            titleStyle = MaterialTheme.typography.bodyLarge,
            titleFontWeight = FontWeight.Medium,
            subtitleStyle = MaterialTheme.typography.bodyMedium,
            coverRequester = coverRequester
        )
    }
}

@Composable
fun PlaylistRow(
    playlists: List<Playlist>,
    onPlaylistClick: (String) -> Unit
) {
    val coverRequester = LocalCoverArtRequester.current
    HorizontalMediaRow(
        items = playlists,
        key = { it.id },
        contentType = "playlist_card"
    ) { playlist ->
        MediaCoverCard(
            title = playlist.name,
            subtitle = playlist.owner.orEmpty(),
            coverArtId = playlist.coverArt,
            onClick = { onPlaylistClick(playlist.id) },
            modifier = Modifier.width(140.dp),
            clipCard = true,
            titleStyle = MaterialTheme.typography.bodyLarge,
            titleFontWeight = FontWeight.Medium,
            subtitleStyle = MaterialTheme.typography.bodyMedium,
            coverRequester = coverRequester
        )
    }
}

@Composable
private fun <T> HorizontalMediaRow(
    items: List<T>,
    key: (T) -> Any,
    contentType: String,
    itemContent: @Composable (T) -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(items, key = key, contentType = { contentType }) { itemContent(it) }
    }
}
