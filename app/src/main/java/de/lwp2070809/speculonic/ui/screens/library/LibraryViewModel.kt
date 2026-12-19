package de.lwp2070809.speculonic.ui.screens.library

import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingData
import androidx.paging.cachedIn
import dagger.hilt.android.lifecycle.HiltViewModel
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.data.DownloadTracker
import de.lwp2070809.speculonic.data.PreferencesManager
import de.lwp2070809.speculonic.domain.repository.IncompletePaginationException
import de.lwp2070809.speculonic.domain.repository.SubsonicRepository
import de.lwp2070809.speculonic.network.model.Album
import de.lwp2070809.speculonic.network.model.Artist
import de.lwp2070809.speculonic.network.model.Playlist
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.util.LogManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class LibraryUiState(
    val isRefreshing: Boolean = false,
    val isLoading: Boolean = false,
    val isSyncing: Boolean = false,
    val isInitialLoadComplete: Boolean = false,
    val syncProgress: String? = null,
    val artists: List<Artist> = emptyList(),
    val albums: List<Album> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
    val favorites: List<Song> = emptyList(),
    val selectedTabIndex: Int = 0,
    val transcodeIncompatible: Boolean = false,
    val activeDownloads: Set<String> = emptySet(),
    val downloadedIds: Set<String> = emptySet(),
    val errorMessage: String? = null,
    @StringRes val errorResId: Int? = null
)

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val repository: SubsonicRepository,
    preferencesManager: PreferencesManager,
    downloadTracker: DownloadTracker
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        LibraryUiState(transcodeIncompatible = preferencesManager.getCachedTranscodeIncompatibleFormats())
    )
    
    val allSongsPaged: Flow<PagingData<Song>> = repository.getAllSongsPaged().cachedIn(viewModelScope)
    
    @OptIn(kotlinx.coroutines.FlowPreview::class)
    val uiState: StateFlow<LibraryUiState> = combine(
        _uiState,
        repository.isSyncingFlow(),
        repository.syncProgressFlow(),
        repository.getAllAlbumsFlow().debounceExceptFirst(500),
        repository.getArtistsFlow().debounceExceptFirst(500),
        repository.getStarredFlow(),
        repository.getPlaylistsFlow(),
        preferencesManager.transcodeIncompatibleFormats,
        downloadTracker.activeDownloadIds,
        downloadTracker.downloadedSongIds
    ) { args: Array<Any?> ->
        val state = args[0] as LibraryUiState
        @Suppress("UNCHECKED_CAST")
        state.copy(
            isSyncing = args[1] as Boolean,
            syncProgress = args[2] as String?,
            albums = args[3] as List<Album>,
            artists = args[4] as List<Artist>,
            favorites = args[5] as List<Song>,
            playlists = args[6] as List<Playlist>,
            transcodeIncompatible = args[7] as Boolean,
            activeDownloads = args[8] as Set<String>,
            downloadedIds = args[9] as Set<String>,
            isInitialLoadComplete = true
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = LibraryUiState(
            transcodeIncompatible = preferencesManager.getCachedTranscodeIncompatibleFormats()
        )
    )

    init {
        loadData()
    }

    fun setSelectedTabIndex(index: Int) = _uiState.update { it.copy(selectedTabIndex = index) }

    fun loadData() {
        viewModelScope.launch {
            if (!repository.isConfigured || repository.hasLocalData()) return@launch
            _uiState.update { it.copy(isLoading = true) }
            launch {
                try {
                    repository.getPlaylists(forceRefresh = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    LogManager.e("LibraryViewModel: Initial playlist fetch failed", e)
                } finally {
                    _uiState.update { it.copy(isLoading = false) }
                }
            }
            launchAction("Initial starred fetch") { repository.getStarred(forceRefresh = true) }
        }
    }

    private fun launchRefresh(tag: String, action: suspend () -> Unit) {
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true, errorMessage = null, errorResId = null) }
            try {
                action()
                _uiState.update { it.copy(isRefreshing = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogManager.e("LibraryViewModel: $tag failed", e)
                val (errorMessage, errorResId) = mapRefreshError(e)
                _uiState.update {
                    it.copy(isRefreshing = false, errorMessage = errorMessage, errorResId = errorResId)
                }
            }
        }
    }

    private fun launchAction(tag: String, action: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                action()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogManager.e("LibraryViewModel: $tag failed", e)
            }
        }
    }

    fun refreshAlbums() = launchRefresh("refreshAlbums") {
        repository.refreshAllAlbums()
    }

    fun refreshArtists() = launchRefresh("refreshArtists") { repository.refreshArtists() }

    fun refreshQuickly() = launchRefresh("refreshQuickly") { repository.quickSync() }

    fun refreshFavorites() = launchRefresh("refreshFavorites") { repository.getStarred(forceRefresh = true) }

    fun refreshPlaylists() = launchRefresh("refreshPlaylists") { repository.getPlaylists(forceRefresh = true) }

    fun clearError() = _uiState.update { it.copy(errorMessage = null, errorResId = null) }

    fun createPlaylist(name: String) = launchAction("createPlaylist") { repository.createPlaylist(name) }

    fun deletePlaylist(id: String) = launchAction("deletePlaylist") { repository.deletePlaylist(id) }

    fun toggleStarSong(songId: String, star: Boolean, onResult: (Boolean) -> Unit = {}) {
        viewModelScope.launch {
            val success = try {
                repository.starSong(songId, star)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogManager.e("LibraryViewModel: toggleStarSong failed", e)
                false
            }
            onResult(success)
        }
    }

    internal companion object {
        internal fun mapRefreshError(e: Exception): Pair<String?, Int?> = when (e) {
            is IncompletePaginationException -> null to R.string.refresh_incomplete_pagination
            is IllegalStateException -> null to R.string.refresh_failed
            else -> {
                val msg = e.localizedMessage?.takeIf { it.isNotBlank() }
                if (msg != null) msg to null else null to R.string.refresh_failed
            }
        }
    }
}


private fun <T> Flow<T>.debounceExceptFirst(timeoutMillis: Long): Flow<T> = channelFlow {
    var lastEmissionTime = 0L
    var pendingJob: kotlinx.coroutines.Job? = null
    collect { value ->
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastEmissionTime > timeoutMillis) {
            pendingJob?.cancel()
            lastEmissionTime = now
            send(value)
        } else {
            pendingJob?.cancel()
            pendingJob = launch {
                delay(timeoutMillis)
                lastEmissionTime = android.os.SystemClock.elapsedRealtime()
                send(value)
            }
        }
    }
}
