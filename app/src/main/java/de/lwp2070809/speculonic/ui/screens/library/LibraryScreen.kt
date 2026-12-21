package de.lwp2070809.speculonic.ui.screens.library

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.paging.compose.collectAsLazyPagingItems
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.ui.components.EmptyStateView
import de.lwp2070809.speculonic.ui.components.showOfflineRefreshToast

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    viewModel: LibraryViewModel,
    isEffectivelyOnline: Boolean,
    isStreamingAllowed: Boolean,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (String) -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val errorText = uiState.errorMessage ?: uiState.errorResId?.let { stringResource(it) }
    LaunchedEffect(errorText) {
        if (errorText != null) {
            Toast.makeText(context, errorText, Toast.LENGTH_SHORT).show()
            viewModel.clearError()
        }
    }
    val selectedTabIndex = uiState.selectedTabIndex
    
    val tabs = listOf(
        R.string.albums,
        R.string.playlists,
        R.string.songs,
        R.string.artists
    )

    val pagerState = rememberPagerState(
        initialPage = selectedTabIndex,
        pageCount = { tabs.size }
    )

    val allSongsPaged = viewModel.allSongsPaged.collectAsLazyPagingItems()

    LaunchedEffect(selectedTabIndex) {
        if (selectedTabIndex != pagerState.currentPage) {
            pagerState.animateScrollToPage(selectedTabIndex)
        }
    }

    LaunchedEffect(pagerState.currentPage, pagerState.isScrollInProgress) {
        if (!pagerState.isScrollInProgress && pagerState.currentPage != selectedTabIndex) {
            viewModel.setSelectedTabIndex(pagerState.currentPage)
        }
    }

    val isLibraryEmpty = uiState.albums.isEmpty() && 
                         uiState.artists.isEmpty() && 
                         uiState.playlists.isEmpty()

    val showEmptyState = isLibraryEmpty &&
        !uiState.isRefreshing &&
        !uiState.isLoading &&
        !uiState.isSyncing &&
        uiState.isInitialLoadComplete

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryScrollableTabRow(
            selectedTabIndex = pagerState.currentPage,
            edgePadding = 16.dp,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary,
            divider = {}
        ) {
            tabs.forEachIndexed { index, titleRes ->
                Tab(
                    selected = pagerState.currentPage == index,
                    onClick = { viewModel.setSelectedTabIndex(index) },
                    text = { Text(text = stringResource(titleRes)) }
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = uiState.isRefreshing,
            onRefresh = {
                if (isEffectivelyOnline) {
                    when (selectedTabIndex) {
                        0 -> viewModel.refreshAlbums()
                        1 -> viewModel.refreshPlaylists()
                        2 -> viewModel.refreshQuickly()
                        3 -> viewModel.refreshArtists()
                        else -> viewModel.refreshQuickly()
                    }
                } else {
                    context.showOfflineRefreshToast()
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            if (showEmptyState) {
                EmptyStateView(
                    message = stringResource(R.string.no_content_available),
                    modifier = Modifier.fillMaxSize(),
                    icon = painterResource(R.drawable.ic_symbol_library_music),
                    iconSize = 72.dp,
                    iconTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                ) {
                    Spacer(modifier = Modifier.height(24.dp))
                    Button(
                        onClick = { viewModel.refreshQuickly() },
                        modifier = Modifier.fillMaxWidth(0.7f)
                    ) {
                        Text(stringResource(R.string.sync_now))
                    }
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 1
                ) { page ->
                    when (page) {
                        0 -> AlbumGrid(albums = uiState.albums, onAlbumClick = onAlbumClick)
                        1 -> PlaylistList(
                            playlists = uiState.playlists,
                            onPlaylistClick = onPlaylistClick,
                            onCreatePlaylist = viewModel::createPlaylist,
                            onDeletePlaylist = viewModel::deletePlaylist,
                            isEffectivelyOnline = isEffectivelyOnline,
                            isInitialLoadComplete = uiState.isInitialLoadComplete
                        )
                        2 -> AllSongsList(
                            songsPaged = allSongsPaged,
                            isEffectivelyOnline = isEffectivelyOnline,
                            isStreamingAllowed = isStreamingAllowed,
                            transcodeIncompatible = uiState.transcodeIncompatible,
                            onStarClick = viewModel::toggleStarSong
                        )
                        3 -> ArtistsList(artists = uiState.artists, onArtistClick = { onArtistClick(it.id) })
                    }
                }
            }
        }
    }
}
