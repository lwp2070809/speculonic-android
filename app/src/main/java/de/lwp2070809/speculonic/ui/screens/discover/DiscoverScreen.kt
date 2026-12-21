package de.lwp2070809.speculonic.ui.screens.discover

import android.widget.Toast
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.network.model.Album
import de.lwp2070809.speculonic.ui.components.EmptyStateView
import de.lwp2070809.speculonic.ui.components.showOfflineRefreshToast
import de.lwp2070809.speculonic.ui.composition.LocalIsDualPane
import de.lwp2070809.speculonic.ui.composition.LocalMiniPlayerBottomInset
import de.lwp2070809.speculonic.ui.composition.LocalNavigator
import de.lwp2070809.speculonic.ui.navigation.AppRoute
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverScreen(
    viewModel: DiscoverViewModel, 
    isOnline: Boolean,
    isEffectivelyOnline: Boolean,
    isStreamingAllowed: Boolean,
    onViewAllFavoriteSongs: () -> Unit = {},
    onViewAllFavoriteAlbums: () -> Unit = {},
    onAlbumClick: (String) -> Unit = {},
    onPlaylistClick: (String) -> Unit = {},
    onConfigureServerClick: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val isDualPane = LocalIsDualPane.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current

    val errorText = uiState.errorMessage ?: uiState.errorResId?.let { stringResource(it) }
    LaunchedEffect(errorText) {
        if (errorText != null) {
            Toast.makeText(context, errorText, Toast.LENGTH_SHORT).show()
            viewModel.clearError()
        }
    }
    val transcodeIncompatible = uiState.transcodeIncompatible

    val isEmpty = uiState.pinnedPlaylists.isEmpty() &&
            uiState.recentlyAdded.isEmpty() &&
            uiState.randomAlbums.isEmpty() &&
            uiState.mostPlayed.isEmpty() &&
            uiState.favoriteSongs.isEmpty() &&
            uiState.favoriteAlbums.isEmpty()

    var forceShowOfflineMessage by remember { mutableStateOf(false) }

    LaunchedEffect(isOnline) {
        if (!isOnline && !uiState.isInitialLoadComplete) {
            forceShowOfflineMessage = true
            delay(1000)
            forceShowOfflineMessage = false
        } else if (isOnline) {
            forceShowOfflineMessage = false
        }
    }

    val showEmptyState = isEmpty && !uiState.isLoading && uiState.isInitialLoadComplete

    PullToRefreshBox(
        isRefreshing = uiState.isRefreshing,
        onRefresh = {
            if (isEffectivelyOnline) viewModel.refreshData()
            else context.showOfflineRefreshToast()
        },
        modifier = Modifier.fillMaxSize()
    ) {
        val showOffline = forceShowOfflineMessage || (!isOnline && showEmptyState && isEmpty)
        
        if (showOffline) {
            EmptyStateView(
                message = stringResource(R.string.offline_mode),
                modifier = Modifier.fillMaxSize(),
                icon = painterResource(R.drawable.ic_symbol_wifi_off)
            )
        } else if (isEmpty && uiState.isLoading) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(
                    color = MaterialTheme.colorScheme.primary,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = stringResource(R.string.first_sync_loading),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }
        } else if (showEmptyState && isEmpty) {
            EmptyStateView(
                message = stringResource(R.string.no_content_available),
                modifier = Modifier.fillMaxSize(),
                icon = painterResource(R.drawable.ic_symbol_library_music),
                iconSize = 72.dp,
                iconTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
            ) {
                Spacer(modifier = Modifier.height(24.dp))
                Button(
                    onClick = { viewModel.refreshData() },
                    modifier = Modifier.fillMaxWidth(0.7f),
                    enabled = isEffectivelyOnline
                ) {
                    Text(stringResource(R.string.sync_now))
                }
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onConfigureServerClick,
                    modifier = Modifier.fillMaxWidth(0.7f)
                ) {
                    Text(stringResource(R.string.settings))
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background),
                contentPadding = PaddingValues(top = 16.dp, bottom = 16.dp + LocalMiniPlayerBottomInset.current),
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                if (uiState.pinnedPlaylists.isNotEmpty()) {
                    item(key = "pinned_playlists", contentType = "playlist_row") {
                        SectionHeader(title = stringResource(R.string.pinned_playlists))
                        PlaylistRow(
                            playlists = uiState.pinnedPlaylists,
                            onPlaylistClick = onPlaylistClick
                        )
                    }
                }

                if (uiState.favoriteSongs.isNotEmpty()) {
                    item(key = "favorite_songs", contentType = "favorite_songs_section") {
                        SectionHeader(
                            title = stringResource(R.string.favorite_songs),
                            onViewAllClick = onViewAllFavoriteSongs
                        )
                        FavoriteSongsRow(
                            songs = uiState.favoriteSongs,
                            isEffectivelyOnline = isEffectivelyOnline,
                            isStreamingAllowed = isStreamingAllowed,
                            transcodeIncompatible = transcodeIncompatible,
                            onSongClick = { song ->
                                if (isDualPane) {
                                    song.albumId?.takeIf { it.isNotBlank() }?.let { albumId ->
                                        navigator?.navigate(AppRoute.AlbumDetail(albumId))
                                    }
                                }
                                viewModel.playFavoriteSong(song, isStreamingAllowed = isStreamingAllowed)
                            },
                            onStarClick = viewModel::toggleStarSong
                        )
                    }
                }

                albumSection("favorite_albums", R.string.favorite_albums, uiState.favoriteAlbums, onAlbumClick, onViewAllFavoriteAlbums)
                albumSection("recently_added", R.string.recently_added, uiState.recentlyAdded, onAlbumClick)
                albumSection("random_albums", R.string.random_albums, uiState.randomAlbums, onAlbumClick)
                albumSection("most_played", R.string.most_played, uiState.mostPlayed, onAlbumClick)
            }
        }
    }
}

private fun LazyListScope.albumSection(
    key: String,
    @StringRes titleRes: Int,
    albums: List<Album>,
    onAlbumClick: (String) -> Unit,
    onViewAllClick: (() -> Unit)? = null
) {
    if (albums.isEmpty()) return
    item(key = key, contentType = "album_row") {
        SectionHeader(title = stringResource(titleRes), onViewAllClick = onViewAllClick)
        AlbumRow(albums = albums, onAlbumClick = { onAlbumClick(it.id) })
    }
}

