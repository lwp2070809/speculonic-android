package de.lwp2070809.speculonic.ui.screens.search

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fitInside
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.WindowInsetsRulers
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.ui.components.EmptyStateView
import de.lwp2070809.speculonic.ui.components.SongListItem
import de.lwp2070809.speculonic.ui.components.filterPlayableSongs
import de.lwp2070809.speculonic.ui.components.playSongFromList
import de.lwp2070809.speculonic.ui.components.rememberSongListItemStrings
import de.lwp2070809.speculonic.ui.composition.CoverArtRequester
import de.lwp2070809.speculonic.ui.composition.LocalCoverArtRequester
import de.lwp2070809.speculonic.ui.composition.LocalDownloadController
import de.lwp2070809.speculonic.ui.composition.LocalMediaItemConverter
import de.lwp2070809.speculonic.ui.composition.LocalMiniPlayerBottomInset
import de.lwp2070809.speculonic.ui.composition.LocalPlaybackController
import de.lwp2070809.speculonic.ui.composition.buildRequest

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchScreen(
    viewModel: SearchViewModel,
    isEffectivelyOnline: Boolean,
    isStreamingAllowed: Boolean,
    onAlbumClick: (String) -> Unit,
    onArtistClick: (String) -> Unit,
    onSongClick: (Song) -> Unit = {},
    onClose: () -> Unit
) {
    val mediaItemConverter = LocalMediaItemConverter.current
    val downloadController = LocalDownloadController.current
    val playbackController = LocalPlaybackController.current
    val playbackStateState = playbackController.playbackState.collectAsStateWithLifecycle()
    val currentSongIdState = remember { computedStateOf { playbackStateState.value.currentSongId } }

    val context = LocalContext.current
    val coverRequester = LocalCoverArtRequester.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val resultIds = remember(uiState.results.song) { uiState.results.song.map { it.id }.distinct() }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(viewModel, resultIds, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.observeResultMetadata(resultIds) }
    }
    val transcodeIncompatible = uiState.transcodeIncompatible
    val songStrings = rememberSongListItemStrings()
    
    LaunchedEffect(uiState.error) {
        val error = uiState.error
        if (error != null) {
            Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
            viewModel.clearError()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            modifier = Modifier
                .statusBarsPadding()
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.cd_back))
            }
            OutlinedTextField(
                value = uiState.query,
                onValueChange = { viewModel.onQueryChange(it) },
                placeholder = {
                    val hintRes = if (isEffectivelyOnline) {
                        R.string.search_hint
                    } else {
                        R.string.search_offline_hint
                    }
                    Text(text = stringResource(hintRes))
                },
                modifier = Modifier.weight(1f),
                singleLine = true,
                trailingIcon = {
                    if (uiState.query.isNotEmpty()) {
                        IconButton(onClick = { viewModel.onQueryChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = stringResource(R.string.cd_clear))
                        }
                    }
                }
            )
        }

        Box(modifier = Modifier.fillMaxSize()) {
            val hasNoResults = uiState.results.song.isEmpty() &&
                uiState.results.album.isEmpty() &&
                uiState.results.artist.isEmpty()
            val showOfflineEmptyGuide = !isEffectivelyOnline && uiState.query.isBlank()
            val showNoMatchEmpty = uiState.query.isNotBlank() && !uiState.isLoading && hasNoResults
            val localBannerRes = when {
                !isEffectivelyOnline -> R.string.search_offline_local_tip
                uiState.isLocalFallback -> R.string.search_online_failed_fallback_local
                else -> null
            }

            when {
                showOfflineEmptyGuide -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .fitInside(WindowInsetsRulers.Ime.current),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyStateView(
                            message = stringResource(R.string.search_offline_local_tip),
                            icon = painterResource(R.drawable.ic_symbol_wifi_off)
                        )
                    }
                }
                showNoMatchEmpty -> {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .fitInside(WindowInsetsRulers.Ime.current),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (localBannerRes != null) {
                                Text(
                                    text = stringResource(localBannerRes),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 24.dp)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                            Text(
                                text = stringResource(R.string.search_no_results),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            )
                        }
                    }
                }
                else -> {
                    val density = LocalDensity.current
                    val navigationBarsInsets = WindowInsets.navigationBars
                    val imeInsets = WindowInsets.ime
                    val miniPlayerInset = LocalMiniPlayerBottomInset.current
                    val listContentPadding = remember(density, navigationBarsInsets, imeInsets, miniPlayerInset) {
                        object : PaddingValues {
                            override fun calculateLeftPadding(layoutDirection: LayoutDirection) = 0.dp
                            override fun calculateTopPadding() = 0.dp
                            override fun calculateRightPadding(layoutDirection: LayoutDirection) = 0.dp
                            override fun calculateBottomPadding(): Dp {
                                val navBottom = with(density) { navigationBarsInsets.getBottom(this).toDp() }
                                val imeBottom = with(density) { imeInsets.getBottom(this).toDp() }
                                return maxOf(
                                    navBottom + 80.dp,
                                    16.dp + miniPlayerInset,
                                    imeBottom + 16.dp
                                )
                            }
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = listContentPadding
                    ) {
                        if (localBannerRes != null && uiState.query.isNotBlank()) {
                            item(key = "local_search_notice", contentType = "search_notice") {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        text = stringResource(localBannerRes),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        }

                        if (uiState.results.artist.isNotEmpty()) {
                            item(key = "header_artists", contentType = "section_header") {
                                SectionHeader(stringResource(R.string.artists))
                            }
                            items(
                                items = uiState.results.artist,
                                key = { "artist_${it.id}" },
                                contentType = { "artist_item" }
                            ) { artist ->
                                SearchResultRow(
                                    title = artist.name,
                                    coverArt = artist.coverArt,
                                    cornerRadius = 20.dp,
                                    coverRequester = coverRequester,
                                    onClick = { onArtistClick(artist.id) }
                                )
                            }
                        }

                        if (uiState.results.album.isNotEmpty()) {
                            item(key = "header_albums", contentType = "section_header") {
                                SectionHeader(stringResource(R.string.albums))
                            }
                            items(
                                items = uiState.results.album,
                                key = { "album_${it.id}" },
                                contentType = { "album_item" }
                            ) { album ->
                                SearchResultRow(
                                    title = album.name,
                                    subtitle = album.artist.orEmpty(),
                                    coverArt = album.coverArt,
                                    cornerRadius = 4.dp,
                                    coverRequester = coverRequester,
                                    onClick = { onAlbumClick(album.id) }
                                )
                            }
                        }

                        if (uiState.results.song.isNotEmpty()) {
                            item(key = "header_songs", contentType = "section_header") {
                                SectionHeader(stringResource(R.string.songs))
                            }
                            items(
                                items = uiState.results.song,
                                key = { "song_${it.id}" },
                                contentType = { "song_item" }
                            ) { song ->
                                SongListItem(
                                    song = song,
                                    isCurrentProvider = { song.id == currentSongIdState.value },
                                    isEffectivelyOnline = isEffectivelyOnline,
                                    isStreamingAllowed = isStreamingAllowed,
                                    transcodeIncompatible = transcodeIncompatible,
                                    onClick = {
                                        val playable = uiState.results.song.filterPlayableSongs(
                                            transcodeIncompatible = transcodeIncompatible,
                                            isStreamingAllowed = isStreamingAllowed
                                        )
                                        playbackController.playSongFromList(playable, song.id, mediaItemConverter)
                                        onSongClick(song)
                                    },
                                    onStarClick = { viewModel.toggleStarSong(song.id, it) },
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
            }

            if (uiState.isLoading) {
                CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
            }
        }
    }
}

@Composable
fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(16.dp)
    )
}

@Composable
private fun SearchResultRow(
    title: String,
    coverArt: String?,
    cornerRadius: Dp,
    onClick: () -> Unit,
    subtitle: String? = null,
    coverRequester: CoverArtRequester = LocalCoverArtRequester.current
) {
    val model = remember(coverRequester, coverArt) { coverRequester.buildRequest(coverArt, preferLocal = true, size = 200) }
    ListItem(
        supportingContent = subtitle?.let { { Text(it) } },
        leadingContent = {
            AsyncImage(
                model = model,
                contentDescription = null,
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(cornerRadius)),
                contentScale = ContentScale.Crop
            )
        },
        modifier = Modifier.clickable(onClick = onClick)
    ) { Text(title) }
}
