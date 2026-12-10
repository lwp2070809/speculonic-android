package de.lwp2070809.speculonic.ui.screens.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.network.model.Album
import de.lwp2070809.speculonic.ui.components.MediaCoverCard
import de.lwp2070809.speculonic.ui.composition.LocalCoverArtRequester
import de.lwp2070809.speculonic.ui.composition.LocalMiniPlayerBottomInset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumGrid(
    albums: List<Album>,
    onAlbumClick: (String) -> Unit,
    isLoading: Boolean = false,
    onRefresh: (() -> Unit)? = null
) {
    val coverRequester = LocalCoverArtRequester.current
    val content = @Composable {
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
            modifier = Modifier.fillMaxSize()
        ) {
            item(
                key = "albums_count_header",
                span = { GridItemSpan(maxLineSpan) },
                contentType = { "albums_count_header" }
            ) {
                Text(
                    text = pluralStringResource(R.plurals.albums_count, albums.size, albums.size),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(albums, key = { it.id }, contentType = { "album_card" }) { album ->
                MediaCoverCard(
                    title = album.name,
                    subtitle = album.artist.orEmpty(),
                    coverArtId = album.coverArt,
                    onClick = { onAlbumClick(album.id) },
                    modifier = Modifier.fillMaxWidth(),
                    crossfade = false,
                    coverRequester = coverRequester
                )
            }
        }
    }

    if (onRefresh != null) {
        PullToRefreshBox(isRefreshing = isLoading, onRefresh = onRefresh, modifier = Modifier.fillMaxSize()) {
            content()
        }
    } else {
        content()
    }
}
