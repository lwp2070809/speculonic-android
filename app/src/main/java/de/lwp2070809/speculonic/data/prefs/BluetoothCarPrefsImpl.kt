package de.lwp2070809.speculonic.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import de.lwp2070809.speculonic.data.dataStore
import kotlinx.coroutines.flow.Flow

class BluetoothCarPrefsImpl(private val context: Context) : BluetoothCarPrefs {

    companion object {
        private val CAR_BLUETOOTH_ENABLED = booleanPreferencesKey("car_bluetooth_enabled")
        private val BLUETOOTH_LYRICS_ENABLED = booleanPreferencesKey("bluetooth_lyrics_enabled")
        private val BLUETOOTH_LYRICS_HIDE_PROGRESS_BAR = booleanPreferencesKey("bluetooth_lyrics_hide_progress_bar")
        private val BLUETOOTH_CAR_DEVICE_NAMES = stringSetPreferencesKey("bluetooth_car_device_names")
    }

    private val store get() = context.dataStore

    override val carBluetoothEnabled: Flow<Boolean> = store.observe(CAR_BLUETOOTH_ENABLED, false)
    override val bluetoothLyricsEnabled: Flow<Boolean> = store.observe(BLUETOOTH_LYRICS_ENABLED, false)
    override val bluetoothLyricsHideProgressBar: Flow<Boolean> = store.observe(BLUETOOTH_LYRICS_HIDE_PROGRESS_BAR, false)
    override val bluetoothCarDeviceNames: Flow<Set<String>> = store.observe(BLUETOOTH_CAR_DEVICE_NAMES, emptySet())

    override suspend fun saveCarBluetoothEnabled(enabled: Boolean) = store.set(CAR_BLUETOOTH_ENABLED, enabled)
    override suspend fun saveBluetoothLyricsEnabled(enabled: Boolean) = store.set(BLUETOOTH_LYRICS_ENABLED, enabled)
    override suspend fun saveBluetoothLyricsHideProgressBar(enabled: Boolean) =
        store.set(BLUETOOTH_LYRICS_HIDE_PROGRESS_BAR, enabled)

    override suspend fun addBluetoothCarDeviceName(name: String) = updateDeviceNames { it + name }
    override suspend fun removeBluetoothCarDeviceName(name: String) = updateDeviceNames { it - name }

    private suspend fun updateDeviceNames(transform: (Set<String>) -> Set<String>) {
        store.edit { prefs ->
            val current = prefs[BLUETOOTH_CAR_DEVICE_NAMES] ?: emptySet()
            val updated = transform(current)
            if (updated != current) prefs[BLUETOOTH_CAR_DEVICE_NAMES] = updated
        }
    }
}
