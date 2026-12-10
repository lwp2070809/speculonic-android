package de.lwp2070809.speculonic.ui.screens.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.network.model.Artist
import de.lwp2070809.speculonic.ui.components.BindTopBar
import de.lwp2070809.speculonic.ui.components.MediaCoverCard
import de.lwp2070809.speculonic.ui.components.MediaDetailHeader
import de.lwp2070809.speculonic.ui.components.TopBarState
import de.lwp2070809.speculonic.ui.composition.LocalCoverArtRequester
import de.lwp2070809.speculonic.ui.composition.LocalMiniPlayerBottomInset

@Composable
fun ArtistDetailScreen(
    viewModel: ArtistDetailViewModel,
    topBarState: TopBarState,
    isEffectivelyOnline: Boolean,
    onAlbumClick: (String) -> Unit,
    onBackClick: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val coverRequester = LocalCoverArtRequester.current

    BindTopBar(
        topBarState = topBarState,
        title = uiState.artist?.name.orEmpty(),
        onBackClickOverride = onBackClick,
        showSearch = true
    )

    DetailScreenScaffold(
        isLoading = uiState.isLoading,
        isRefreshing = uiState.isRefreshing,
        hasContent = uiState.artist != null,
        error = uiState.error,
        isEffectivelyOnline = isEffectivelyOnline,
        onRefresh = { viewModel.loadArtistDetails(forceRefresh = true, isManualRefresh = true) },
        onClearError = viewModel::clearError
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 140.dp),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 0.dp,
                bottom = 16.dp + LocalMiniPlayerBottomInset.current
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            item(
                key = "artist_header",
                span = { GridItemSpan(maxLineSpan) },
                contentType = { "artist_header" }
            ) {
                ArtistHeader(artist = uiState.artist)
            }

            items(
                items = uiState.albums,
                key = { it.id },
                contentType = { "album_item" }
            ) { album ->
                MediaCoverCard(
                    title = album.name,
                    subtitle = album.year?.toString(),
                    coverArtId = album.coverArt,
                    onClick = { onAlbumClick(album.id) },
                    modifier = Modifier.fillMaxWidth(),
                    coverRequester = coverRequester
                )
            }
        }
    }
}

@Composable
fun ArtistHeader(artist: Artist?) {
    val albumCount = artist?.albumCount ?: 0
    MediaDetailHeader(
        coverArtId = artist?.coverArt,
        title = artist?.name.orEmpty(),
        metaText = pluralStringResource(R.plurals.albums_count, albumCount, albumCount),
        contentPadding = PaddingValues(vertical = 16.dp)
    )
}
