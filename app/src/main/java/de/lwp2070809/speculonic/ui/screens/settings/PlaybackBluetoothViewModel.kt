package de.lwp2070809.speculonic.ui.screens.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import de.lwp2070809.speculonic.data.PreferencesManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

data class PlaybackBluetoothUiState(
    val pauseOnVolumeZero: Boolean = false,
    val skipSilenceEnabled: Boolean = false,
    val duckOnTransientFocusLoss: Boolean = true,
    val pauseOnAudioFocusLoss: Boolean = true,
    val transcodeIncompatibleFormats: Boolean = false,
    val targetTranscodeFormat: String = "mp3",
    val carBluetoothEnabled: Boolean = false,
    val syncPlaybackState: Boolean = false,
    val bluetoothLyricsEnabled: Boolean = false,
    val bluetoothLyricsHideProgressBar: Boolean = false,
    val bluetoothCarDeviceNames: Set<String> = emptySet(),
    val showBluetoothPermissionRequest: Boolean = false
)

@HiltViewModel
class PlaybackBluetoothViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesManager: PreferencesManager
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        PlaybackBluetoothUiState(
            transcodeIncompatibleFormats = preferencesManager.getCachedTranscodeIncompatibleFormats()
        )
    )
    val uiState: StateFlow<PlaybackBluetoothUiState> = _uiState.asStateFlow()

    init {
        observePlaybackPrefs()
        observeBluetoothPrefs()
    }

    private fun observePlaybackPrefs() {
        combine(
            preferencesManager.skipSilenceEnabled,
            preferencesManager.duckOnTransientFocusLoss,
            preferencesManager.pauseOnAudioFocusLoss,
            preferencesManager.transcodeIncompatibleFormats,
            preferencesManager.targetTranscodeFormat
        ) { skip, duck, pause, transcode, targetFmt ->
            _uiState.update {
                it.copy(
                    skipSilenceEnabled = skip,
                    duckOnTransientFocusLoss = duck,
                    pauseOnAudioFocusLoss = pause,
                    transcodeIncompatibleFormats = transcode,
                    targetTranscodeFormat = targetFmt
                )
            }
        }.launchIn(viewModelScope)
        preferencesManager.pauseOnVolumeZero
            .onEach { pauseZero -> _uiState.update { it.copy(pauseOnVolumeZero = pauseZero) } }
            .launchIn(viewModelScope)
    }

    private fun observeBluetoothPrefs() {
        combine(
            preferencesManager.carBluetoothEnabled,
            preferencesManager.syncPlaybackState,
            preferencesManager.bluetoothLyricsEnabled,
            preferencesManager.bluetoothLyricsHideProgressBar,
            preferencesManager.bluetoothCarDeviceNames
        ) { carEnabled, syncState, lyricsEnabled, hideProgress, deviceNames ->
            _uiState.update {
                it.copy(
                    carBluetoothEnabled = carEnabled,
                    syncPlaybackState = syncState,
                    bluetoothLyricsEnabled = lyricsEnabled,
                    bluetoothLyricsHideProgressBar = hideProgress,
                    bluetoothCarDeviceNames = deviceNames
                )
            }
        }.launchIn(viewModelScope)
    }

    private fun launchSave(block: suspend () -> Unit) {
        viewModelScope.launch { block() }
    }

    fun updatePauseOnVolumeZero(enabled: Boolean) = launchSave { preferencesManager.savePauseOnVolumeZero(enabled) }

    fun updateSkipSilenceEnabled(enabled: Boolean) = launchSave { preferencesManager.saveSkipSilenceEnabled(enabled) }

    fun updateDuckOnTransientFocusLoss(enabled: Boolean) =
        launchSave { preferencesManager.saveDuckOnTransientFocusLoss(enabled) }

    fun updatePauseOnAudioFocusLoss(enabled: Boolean) =
        launchSave { preferencesManager.savePauseOnAudioFocusLoss(enabled) }

    fun updateTranscodeIncompatibleFormats(enabled: Boolean) =
        launchSave { preferencesManager.saveTranscodeIncompatibleFormats(enabled) }

    fun updateTargetTranscodeFormat(format: String) = launchSave { preferencesManager.saveTargetTranscodeFormat(format) }

    fun updateCarBluetoothEnabled(enabled: Boolean) {
        if (enabled && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            _uiState.update { it.copy(showBluetoothPermissionRequest = true) }
            return
        }
        launchSave { preferencesManager.saveCarBluetoothEnabled(enabled) }
    }

    fun updateSyncPlaybackState(enabled: Boolean) = launchSave { preferencesManager.saveSyncPlaybackState(enabled) }

    fun updateBluetoothLyricsEnabled(enabled: Boolean) =
        launchSave { preferencesManager.saveBluetoothLyricsEnabled(enabled) }

    fun updateBluetoothLyricsHideProgressBar(enabled: Boolean) =
        launchSave { preferencesManager.saveBluetoothLyricsHideProgressBar(enabled) }

    fun addBluetoothCarDeviceName(name: String) {
        if (name.isNotBlank()) launchSave { preferencesManager.addBluetoothCarDeviceName(name) }
    }

    fun removeBluetoothCarDeviceName(name: String) = launchSave { preferencesManager.removeBluetoothCarDeviceName(name) }

    fun consumeBluetoothPermissionRequest() {
        _uiState.update { it.copy(showBluetoothPermissionRequest = false) }
    }

    fun onBluetoothPermissionResult(granted: Boolean) {
        _uiState.update { it.copy(showBluetoothPermissionRequest = false) }
        if (granted) launchSave { preferencesManager.saveCarBluetoothEnabled(true) }
    }
}
