package de.lwp2070809.speculonic.ui.navigation

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.layout.PaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.NavMetadataKey
import androidx.navigation3.runtime.contains
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.metadata
import androidx.navigation3.ui.NavDisplay
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.ui.components.TopBarState
import de.lwp2070809.speculonic.ui.components.showOfflineRefreshToast
import de.lwp2070809.speculonic.ui.composition.LocalDetailContainerColor
import de.lwp2070809.speculonic.ui.composition.LocalDownloadController
import de.lwp2070809.speculonic.ui.composition.LocalIsDualPane
import de.lwp2070809.speculonic.util.LogManager
import de.lwp2070809.speculonic.ui.screens.details.AlbumDetailScreen
import de.lwp2070809.speculonic.ui.screens.details.AlbumDetailViewModel
import de.lwp2070809.speculonic.ui.screens.details.ArtistDetailScreen
import de.lwp2070809.speculonic.ui.screens.details.ArtistDetailViewModel
import de.lwp2070809.speculonic.ui.screens.details.PlaylistDetailScreen
import de.lwp2070809.speculonic.ui.screens.details.PlaylistDetailViewModel
import de.lwp2070809.speculonic.ui.screens.discover.DiscoverScreen
import de.lwp2070809.speculonic.ui.screens.discover.DiscoverViewModel
import de.lwp2070809.speculonic.ui.screens.download.DownloadManagerScreen
import de.lwp2070809.speculonic.ui.screens.download.DownloadManagerViewModel
import de.lwp2070809.speculonic.ui.screens.library.AlbumGrid
import de.lwp2070809.speculonic.ui.screens.library.FavoriteList
import de.lwp2070809.speculonic.ui.screens.library.LibraryScreen
import de.lwp2070809.speculonic.ui.screens.library.LibraryViewModel
import de.lwp2070809.speculonic.ui.screens.settings.AboutSettings
import de.lwp2070809.speculonic.ui.screens.settings.AdvancedSettings
import de.lwp2070809.speculonic.ui.screens.settings.AppearanceSettings
import de.lwp2070809.speculonic.ui.screens.settings.BluetoothSettings
import de.lwp2070809.speculonic.ui.screens.settings.GeneralSettingsViewModel
import de.lwp2070809.speculonic.ui.screens.settings.NetworkSettings
import de.lwp2070809.speculonic.ui.screens.settings.PlaybackBluetoothViewModel
import de.lwp2070809.speculonic.ui.screens.settings.PlaybackSettings
import de.lwp2070809.speculonic.ui.screens.settings.ServerSettings
import de.lwp2070809.speculonic.ui.screens.settings.ServerSyncViewModel
import de.lwp2070809.speculonic.ui.screens.settings.SettingsScreen
import de.lwp2070809.speculonic.ui.screens.settings.StorageCacheSettings
import de.lwp2070809.speculonic.ui.screens.settings.StorageCacheViewModel

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun AppNavDisplay(
    navigator: Navigator,
    navigationState: NavigationState,
    topBarState: TopBarState,
    isOnline: Boolean,
    isEffectivelyOnline: Boolean,
    isStreamingAllowed: Boolean,
    serverSyncViewModel: ServerSyncViewModel,
    downloadPageVisible: Boolean,
    directive: PaneScaffoldDirective,
    modifier: Modifier = Modifier
) {
    val discoverViewModel: DiscoverViewModel = hiltViewModel()
    val libraryViewModel: LibraryViewModel = hiltViewModel()
    val context = LocalContext.current
    val listDetailStrategy = rememberListDetailSceneStrategy<NavKey>(directive = directive)

    val homeListMetadata = listPaneMetadata(
        titleRes = R.string.placeholder_detail_title,
        subtitleRes = R.string.placeholder_detail_subtitle
    ) {
        Icon(Icons.Default.Home, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
    }

    val entryProvider: (NavKey) -> NavEntry<NavKey> = entryProvider {
        entry<AppRoute.Discover>(metadata = homeListMetadata) {
            DiscoverScreen(
                viewModel = discoverViewModel,
                isOnline = isOnline,
                isEffectivelyOnline = isEffectivelyOnline,
                isStreamingAllowed = isStreamingAllowed,
                onViewAllFavoriteSongs = { navigator.navigate(AppRoute.FavoriteSongs) },
                onViewAllFavoriteAlbums = { navigator.navigate(AppRoute.FavoriteAlbums) },
                onAlbumClick = { navigator.navigate(AppRoute.AlbumDetail(it)) },
                onPlaylistClick = { navigator.navigate(AppRoute.PlaylistDetail(it)) },
                onConfigureServerClick = { navigator.navigate(AppRoute.Settings) }
            )
        }

        entry<AppRoute.FavoriteSongs>(metadata = homeListMetadata) {
            val uiState by libraryViewModel.uiState.collectAsStateWithLifecycle()
            val downloadController = LocalDownloadController.current
            FavoriteList(
                songs = uiState.favorites,
                isEffectivelyOnline = isEffectivelyOnline,
                isStreamingAllowed = isStreamingAllowed,
                transcodeIncompatible = uiState.transcodeIncompatible,
                activeDownloads = uiState.activeDownloads,
                downloadedIds = uiState.downloadedIds,
                onRefresh = { libraryViewModel.refreshFavorites() },
                isRefreshing = uiState.isRefreshing,
                onDownloadAllClick = {
                    uiState.favorites.filterNot { it.isFullyCached }.forEach(downloadController::downloadSong)
                },
                onStarClick = libraryViewModel::toggleStarSong
            )
        }

        entry<AppRoute.FavoriteAlbums>(metadata = homeListMetadata) {
            val uiState by discoverViewModel.uiState.collectAsStateWithLifecycle()
            AlbumGrid(
                albums = uiState.allFavoriteAlbums,
                onAlbumClick = { navigator.navigate(AppRoute.AlbumDetail(it)) },
                isLoading = uiState.isLoading,
                onRefresh = {
                    if (isEffectivelyOnline) discoverViewModel.refreshFavoriteAlbums()
                    else context.showOfflineRefreshToast()
                }
            )
        }

        entry<AppRoute.Library>(
            metadata = listPaneMetadata(R.string.placeholder_detail_title, R.string.placeholder_detail_subtitle) {
                Icon(
                    painterResource(R.drawable.ic_symbol_library_music),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                )
            }
        ) {
            LibraryScreen(
                viewModel = libraryViewModel,
                isEffectivelyOnline = isEffectivelyOnline,
                isStreamingAllowed = isStreamingAllowed,
                onAlbumClick = { navigator.navigate(AppRoute.AlbumDetail(it)) },
                onArtistClick = { navigator.navigate(AppRoute.ArtistDetail(it)) },
                onPlaylistClick = { navigator.navigate(AppRoute.PlaylistDetail(it)) }
            )
        }

        entry<AppRoute.Settings>(
            metadata = listPaneMetadata(R.string.placeholder_settings_title, R.string.placeholder_settings_subtitle) {
                Icon(
                    Icons.Default.Settings,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(36.dp)
                )
            }
        ) {
            SettingsScreen(onNavigate = { navigator.navigate(it) })
        }

        entry<AppRoute.SettingsServer>(metadata = DetailPaneMetadata) {
            ServerSettings(viewModel = serverSyncViewModel, topBarState = topBarState, isEffectivelyOnline = isEffectivelyOnline)
        }
        entry<AppRoute.SettingsPlayback>(metadata = DetailPaneMetadata) {
            PlaybackSettings(viewModel = hiltViewModel<PlaybackBluetoothViewModel>(), topBarState = topBarState)
        }
        entry<AppRoute.SettingsAppearance>(metadata = DetailPaneMetadata) {
            AppearanceSettings(viewModel = hiltViewModel<GeneralSettingsViewModel>(), topBarState = topBarState)
        }
        entry<AppRoute.StorageCacheSettings>(metadata = DetailPaneMetadata) {
            StorageCacheSettings(
                viewModel = hiltViewModel<StorageCacheViewModel>(),
                topBarState = topBarState,
                isEffectivelyOnline = isEffectivelyOnline
            )
        }
        entry<AppRoute.DownloadManager>(metadata = DetailPaneMetadata) {
            DownloadManagerScreen(
                isVisible = downloadPageVisible,
                topBarState = topBarState,
                viewModel = hiltViewModel<DownloadManagerViewModel>()
            )
        }
        entry<AppRoute.SettingsNetwork>(metadata = DetailPaneMetadata) {
            NetworkSettings(viewModel = hiltViewModel<GeneralSettingsViewModel>(), topBarState = topBarState)
        }
        entry<AppRoute.SettingsAdvanced>(metadata = DetailPaneMetadata) {
            AdvancedSettings(viewModel = hiltViewModel<GeneralSettingsViewModel>(), topBarState = topBarState)
        }
        entry<AppRoute.SettingsBluetooth>(metadata = DetailPaneMetadata) {
            BluetoothSettings(viewModel = hiltViewModel<PlaybackBluetoothViewModel>(), topBarState = topBarState)
        }
        entry<AppRoute.SettingsAbout>(metadata = DetailPaneMetadata) {
            AboutSettings(
                viewModel = hiltViewModel<GeneralSettingsViewModel>(),
                topBarState = topBarState,
                isEffectivelyOnline = isEffectivelyOnline
            )
        }
        entry<AppRoute.AlbumDetail>(metadata = DetailPaneMetadata) { route ->
            AlbumDetailScreen(
                viewModel = hiltViewModel<AlbumDetailViewModel, AlbumDetailViewModel.Factory>(
                    key = "album_${route.albumId}",
                    creationCallback = { it.create(route.albumId) }
                ),
                topBarState = topBarState,
                isEffectivelyOnline = isEffectivelyOnline,
                isStreamingAllowed = isStreamingAllowed,
                onBackClick = { navigator.goBack() }
            )
        }
        entry<AppRoute.ArtistDetail>(metadata = DetailPaneMetadata) { route ->
            ArtistDetailScreen(
                viewModel = hiltViewModel<ArtistDetailViewModel, ArtistDetailViewModel.Factory>(
                    key = "artist_${route.artistId}",
                    creationCallback = { it.create(route.artistId) }
                ),
                topBarState = topBarState,
                isEffectivelyOnline = isEffectivelyOnline,
                onAlbumClick = { navigator.navigate(AppRoute.AlbumDetail(it)) },
                onBackClick = { navigator.goBack() }
            )
        }
        entry<AppRoute.PlaylistDetail>(metadata = DetailPaneMetadata) { route ->
            PlaylistDetailScreen(
                viewModel = hiltViewModel<PlaylistDetailViewModel, PlaylistDetailViewModel.Factory>(
                    key = "playlist_${route.playlistId}",
                    creationCallback = { it.create(route.playlistId) }
                ),
                topBarState = topBarState,
                isEffectivelyOnline = isEffectivelyOnline,
                isStreamingAllowed = isStreamingAllowed,
                onBackClick = { navigator.goBack() }
            )
        }
    }

    val safeEntryProvider: (NavKey) -> NavEntry<NavKey> = { key ->
        try {
            entryProvider(key)
        } catch (e: Exception) {
            LogManager.w("AppNavDisplay: Route entry resolution failed for key=$key", e)
            NavEntry(key) { _ ->
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.route_not_found, key))
                }
            }
        }
    }

    val isDualPane = directive.maxHorizontalPartitions > 1
    val decoratedEntries = navigationState.toDecoratedEntries(entryProvider = safeEntryProvider)

    CompositionLocalProvider(LocalIsDualPane provides isDualPane) {
        NavDisplay(
            entries = decoratedEntries,
            onBack = { navigator.goBack() },
            sceneStrategies = listOf(listDetailStrategy),
            modifier = modifier.fillMaxSize(),
            transitionSpec = {
                if (isDualPane) {
                    dualPaneEnterTransition()
                } else {
                    slideFadeTransition(AnimatedContentTransitionScope.SlideDirection.Start)
                }
            },
            popTransitionSpec = {
                if (isDualPane) {
                    dualPaneExitTransition()
                } else {
                    slideFadeTransition(AnimatedContentTransitionScope.SlideDirection.End)
                }
            },
            predictivePopTransitionSpec = {
                if (isDualPane) {
                    dualPaneExitTransition()
                } else {
                    slideFadeTransition(AnimatedContentTransitionScope.SlideDirection.End)
                }
            }
        )
    }
}

private const val NAV_TRANSITION_DURATION_MS = 300
private const val DUAL_PANE_TRANSITION_DURATION_MS = 150

private fun AnimatedContentTransitionScope<*>.dualPaneEnterTransition(): ContentTransform =
    fadeIn(animationSpec = tween(DUAL_PANE_TRANSITION_DURATION_MS)) togetherWith
        ExitTransition.KeepUntilTransitionsFinished

private fun dualPaneExitTransition(): ContentTransform =
    EnterTransition.None togetherWith
        fadeOut(animationSpec = tween(DUAL_PANE_TRANSITION_DURATION_MS))

private fun AnimatedContentTransitionScope<*>.slideFadeTransition(
    direction: AnimatedContentTransitionScope.SlideDirection
): ContentTransform = slideIntoContainer(towards = direction, animationSpec = tween(NAV_TRANSITION_DURATION_MS)) +
    fadeIn(animationSpec = tween(NAV_TRANSITION_DURATION_MS)) togetherWith
    slideOutOfContainer(towards = direction, animationSpec = tween(NAV_TRANSITION_DURATION_MS)) +
    fadeOut(animationSpec = tween(NAV_TRANSITION_DURATION_MS))

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
private fun listPaneMetadata(
    @StringRes titleRes: Int,
    @StringRes subtitleRes: Int,
    icon: @Composable () -> Unit
) = ListDetailSceneStrategy.listPane(
    detailPlaceholder = {
        DualPaneDetailCard {
            PanePlaceholder(
                icon = icon,
                title = stringResource(titleRes),
                subtitle = stringResource(subtitleRes)
            )
        }
    }
)

private object DualPaneDetailKey : NavMetadataKey<Boolean>

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
private val DetailPaneMetadata = ListDetailSceneStrategy.detailPane() + metadata {
    put(DualPaneDetailKey, true)
}

@Composable
private fun DualPaneDetailCard(
    modifier: Modifier = Modifier,
    isDualPaneCard: Boolean = true,
    content: @Composable () -> Unit
) {
    val backgroundColor = MaterialTheme.colorScheme.background
    val containerColor = if (isDualPaneCard) MaterialTheme.colorScheme.surfaceContainerLow else backgroundColor
    val providedContainerColor = if (isDualPaneCard) containerColor else Color.Unspecified
    val outerModifier = Modifier
        .fillMaxSize()
        .background(backgroundColor)
        .let { base ->
            if (isDualPaneCard) {
                base
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.End))
                    .padding(start = 16.dp, end = 16.dp)
            } else {
                base
            }
        }

    Box(modifier = outerModifier) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .then(modifier),
            color = containerColor
        ) {
            CompositionLocalProvider(LocalDetailContainerColor provides providedContainerColor) {
                content()
            }
        }
    }
}

@Composable
private fun PanePlaceholder(
    icon: @Composable () -> Unit,
    title: String,
    subtitle: String
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                icon()
            }
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    }
}

internal class ClickBlockerNavEntryDecorator<T : Any> : NavEntryDecorator<T>(
    decorate = { entry ->
        val lifecycleOwner = LocalLifecycleOwner.current
        val lifecycleState by lifecycleOwner.lifecycle.currentStateFlow.collectAsState(initial = lifecycleOwner.lifecycle.currentState)
        val isTransitioning = lifecycleState < Lifecycle.State.RESUMED
        val blockerModifier = if (isTransitioning) {
            Modifier
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val currentState = lifecycleOwner.lifecycle.currentState
                            if (currentState < Lifecycle.State.RESUMED && event.type == PointerEventType.Press) {
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
                }
                .semantics {
                    onClick(action = { true })
                }
        } else {
            Modifier
        }
        val isDualPane = LocalIsDualPane.current
        val isDetailPane = entry.metadata.contains(DualPaneDetailKey)
        // Keep a single content call site across single/dual-pane switches so rememberSaveable
        // keys inside detail screens stay identical when rotating or folding/unfolding.
        DualPaneDetailCard(
            modifier = blockerModifier,
            isDualPaneCard = isDualPane && isDetailPane
        ) {
            entry.Content()
        }
    }
)
