package de.lwp2070809.speculonic.ui.screens.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import de.lwp2070809.speculonic.data.PlayerBackgroundMode
import de.lwp2070809.speculonic.data.PreferencesManager
import de.lwp2070809.speculonic.domain.repository.SubsonicRepository
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.util.LogManager
import de.lwp2070809.speculonic.util.LyricLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class NowPlayingUiState(
    val lyricsLines: List<LyricLine> = emptyList(),
    val rawLyrics: String? = null,
    val isLoadingLyrics: Boolean = false,
    val isStarred: Boolean = false,
    val currentSong: Song? = null,
    val lastSleepTimerMinutes: Int = 30,
    val lastSleepTimerSongCount: Int = 10,
    val playerBackgroundMode: PlayerBackgroundMode = PlayerBackgroundMode.GAUSSIAN_BLUR
)

@HiltViewModel
class NowPlayingViewModel @Inject constructor(
    private val repository: SubsonicRepository,
    private val preferencesManager: PreferencesManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(NowPlayingUiState())
    val uiState: StateFlow<NowPlayingUiState> = _uiState.asStateFlow()

    @Volatile
    private var currentSongId: String? = null
    private var starObservationJob: Job? = null
    private var lyricsJob: Job? = null

    init {
        combine(
            preferencesManager.playerBackgroundMode,
            preferencesManager.lastSleepTimerMinutes,
            preferencesManager.lastSleepTimerSongCount
        ) { mode, minutes, songCount ->
            _uiState.update {
                it.copy(
                    playerBackgroundMode = mode,
                    lastSleepTimerMinutes = minutes,
                    lastSleepTimerSongCount = songCount
                )
            }
        }.launchIn(viewModelScope)
    }

    fun updateSleepTimerPreferences(minutes: Int? = null, songCount: Int? = null) {
        viewModelScope.launch {
            minutes?.let { preferencesManager.saveLastSleepTimerMinutes(it) }
            songCount?.let { preferencesManager.saveLastSleepTimerSongCount(it) }
        }
    }

    fun updateCurrentSongId(songId: String) {
        if (currentSongId == songId) return
        currentSongId = songId

        starObservationJob?.cancel()
        starObservationJob = viewModelScope.launch {
            var hasObservedInitial = false
            var previousLocalUri: String? = null
            repository.getSongByIdFlow(songId).collectLatest { song ->
                _uiState.update { it.copy(isStarred = song?.starred != null, currentSong = song) }
                val currentLocalUri = song?.localUri
                if (hasObservedInitial && previousLocalUri == null && currentLocalUri != null) {
                    val currentState = _uiState.value
                    if (!currentState.isLoadingLyrics && currentState.lyricsLines.isEmpty() && currentState.rawLyrics.isNullOrBlank()) {
                        LogManager.d("NowPlayingViewModel: Song $songId finished caching, triggering lyrics reload")
                        lyricsSongId = null
                        loadLyrics(song.artist.orEmpty(), song.title, song.id)
                    }
                }
                hasObservedInitial = true
                previousLocalUri = currentLocalUri
            }
        }
    }

    private var lyricsSongId: String? = null

    fun loadLyrics(artist: String, title: String, songId: String) {
        updateCurrentSongId(songId)
        
        if (lyricsSongId == songId) return 
        lyricsSongId = songId
        
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isLoadingLyrics = true,
                    lyricsLines = emptyList(),
                    rawLyrics = null
                )
            }
            try {
                val (raw, lines) = repository.getLyricsData(songId, artist, title)
                _uiState.update {
                    it.copy(
                        rawLyrics = raw,
                        lyricsLines = lines,
                        isLoadingLyrics = false
                    )
                }
                LogManager.d("NowPlayingViewModel: Loaded ${lines.size} lyric lines for $title")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                LogManager.e("NowPlayingViewModel: Failed to load lyrics", e)
                _uiState.update {
                    it.copy(
                        isLoadingLyrics = false,
                        lyricsLines = emptyList(),
                        rawLyrics = null
                    )
                }
            }
        }
    }

    fun clearCurrentSong() {
        if (currentSongId == null && lyricsSongId == null) return
        currentSongId = null
        lyricsSongId = null
        starObservationJob?.cancel()
        lyricsJob?.cancel()
        _uiState.update {
            it.copy(
                lyricsLines = emptyList(),
                rawLyrics = null,
                isLoadingLyrics = false,
                isStarred = false,
                currentSong = null
            )
        }
    }

    fun toggleFavorite() {
        val id = currentSongId ?: return
        val currentState = _uiState.value.isStarred
        viewModelScope.launch {
            repository.starSong(id, !currentState)
        }
    }
}
