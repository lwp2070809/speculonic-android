package de.lwp2070809.speculonic.ui.screens.details

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import de.lwp2070809.speculonic.data.DownloadTracker
import de.lwp2070809.speculonic.data.PreferencesManager
import de.lwp2070809.speculonic.domain.repository.SubsonicRepository
import de.lwp2070809.speculonic.network.model.Album
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.util.LogManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class AlbumDetailUiState(
    val isLoading: Boolean = false,
    val isRefreshing: Boolean = false,
    val album: Album? = null,
    val songs: List<Song> = emptyList(),
    val transcodeIncompatible: Boolean = false,
    val activeDownloads: Set<String> = emptySet(),
    val downloadedIds: Set<String> = emptySet(),
    val error: String? = null
)

@HiltViewModel(assistedFactory = AlbumDetailViewModel.Factory::class)
class AlbumDetailViewModel @AssistedInject constructor(
    private val repository: SubsonicRepository,
    private val preferencesManager: PreferencesManager,
    private val downloadTracker: DownloadTracker,
    @Assisted private val albumId: String
) : ViewModel() {

    @AssistedFactory
    interface Factory {
        fun create(albumId: String): AlbumDetailViewModel
    }

    private val _uiState = MutableStateFlow(
        AlbumDetailUiState(transcodeIncompatible = preferencesManager.getCachedTranscodeIncompatibleFormats())
    )
    val uiState: StateFlow<AlbumDetailUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.observeSongListDependencies(
            preferencesManager = preferencesManager,
            downloadTracker = downloadTracker,
            onTranscodeChanged = { enabled -> _uiState.update { it.copy(transcodeIncompatible = enabled) } },
            onActiveDownloadsChanged = { ids -> _uiState.update { it.copy(activeDownloads = ids) } },
            onDownloadedIdsChanged = { ids -> _uiState.update { it.copy(downloadedIds = ids) } }
        )
        viewModelScope.launch {
            repository.getAlbumByIdFlow(albumId).collectLatest { album -> _uiState.update { it.copy(album = album) } }
        }
        viewModelScope.launch {
            repository.getSongsByAlbumFlow(albumId).collectLatest { songs -> _uiState.update { it.copy(songs = songs) } }
        }
        loadAlbumDetails(forceRefresh = false)
    }

    fun loadAlbumDetails(forceRefresh: Boolean = false, isManualRefresh: Boolean = false) {
        viewModelScope.launch {
            if (isManualRefresh) _uiState.update { it.copy(isRefreshing = true) }
            try {
                val cachedAlbum = if (!forceRefresh) repository.getCachedAlbum(albumId) else null
                if (cachedAlbum != null) {
                    _uiState.update {
                        it.copy(
                            album = cachedAlbum,
                            songs = cachedAlbum.song.ifEmpty { it.songs },
                            isLoading = false,
                            isRefreshing = false,
                            error = null
                        )
                    }
                    if (cachedAlbum.song.isEmpty()) {
                        try {
                            repository.getAlbum(albumId, forceRefresh = true)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            LogManager.e("AlbumDetailViewModel: fetch songs failed for $albumId", e)
                        }
                    }
                } else {
                    if (!isManualRefresh) _uiState.update { it.copy(isLoading = true) }
                    repository.getAlbum(albumId, forceRefresh = true)
                    _uiState.update { it.copy(isLoading = false, isRefreshing = false, error = null) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogManager.e("AlbumDetailViewModel: loadAlbumDetails failed", e)
                _uiState.update { it.copy(error = if (it.album == null || isManualRefresh) e.message else null) }
            } finally {
                _uiState.update { it.copy(isLoading = false, isRefreshing = false) }
            }
        }
    }

    fun toggleStar() {
        val currentAlbum = _uiState.value.album ?: return
        viewModelScope.launch { repository.starAlbum(albumId, currentAlbum.starred == null) }
    }

    fun toggleStarSong(songId: String, star: Boolean) =
        viewModelScope.launchStarSong("AlbumDetailViewModel", repository, songId, star)

    fun clearError() = _uiState.update { it.copy(error = null) }
}
