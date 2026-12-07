package de.lwp2070809.speculonic.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import de.lwp2070809.speculonic.data.prefs.BluetoothCarPrefs
import de.lwp2070809.speculonic.data.prefs.BluetoothCarPrefsImpl
import de.lwp2070809.speculonic.data.prefs.CacheSyncPrefs
import de.lwp2070809.speculonic.data.prefs.CacheSyncPrefsImpl
import de.lwp2070809.speculonic.data.prefs.ConnectionPrefs
import de.lwp2070809.speculonic.data.prefs.ConnectionPrefsImpl
import de.lwp2070809.speculonic.data.prefs.GeneralSystemPrefs
import de.lwp2070809.speculonic.data.prefs.GeneralSystemPrefsImpl
import de.lwp2070809.speculonic.data.prefs.PlaybackPrefs
import de.lwp2070809.speculonic.data.prefs.PlaybackPrefsImpl
import javax.inject.Inject
import javax.inject.Singleton

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(
    name = "settings",
    corruptionHandler = ReplaceFileCorruptionHandler { emptyPreferences() }
)

enum class ThemeMode {
    LIGHT, DARK, SYSTEM
}

enum class ColorMode {
    ALBUM_COVER, SYSTEM_COLOR
}

enum class PlayerBackgroundMode {
    GLOW_GRADIENT, GAUSSIAN_BLUR
}

enum class UpdateCheckInterval {
    STARTUP, DAILY, WEEKLY, DISABLED
}

@Singleton
class PreferencesManager private constructor(
    connectionPrefs: ConnectionPrefs,
    playbackPrefs: PlaybackPrefs,
    bluetoothCarPrefs: BluetoothCarPrefs,
    cacheSyncPrefs: CacheSyncPrefs,
    generalSystemPrefs: GeneralSystemPrefs
) : ConnectionPrefs by connectionPrefs,
    PlaybackPrefs by playbackPrefs,
    BluetoothCarPrefs by bluetoothCarPrefs,
    CacheSyncPrefs by cacheSyncPrefs,
    GeneralSystemPrefs by generalSystemPrefs {

    @Inject
    constructor(@ApplicationContext context: Context) : this(
        ConnectionPrefsImpl(context.applicationContext),
        PlaybackPrefsImpl(context.applicationContext),
        BluetoothCarPrefsImpl(context.applicationContext),
        CacheSyncPrefsImpl(context.applicationContext),
        GeneralSystemPrefsImpl(context.applicationContext)
    )
}
