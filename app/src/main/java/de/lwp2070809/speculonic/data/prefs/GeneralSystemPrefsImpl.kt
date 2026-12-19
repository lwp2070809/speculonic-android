package de.lwp2070809.speculonic.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import de.lwp2070809.speculonic.BuildConfig
import de.lwp2070809.speculonic.data.ColorMode
import de.lwp2070809.speculonic.data.PlayerBackgroundMode
import de.lwp2070809.speculonic.data.ThemeMode
import de.lwp2070809.speculonic.data.UpdateCheckInterval
import de.lwp2070809.speculonic.data.dataStore
import de.lwp2070809.speculonic.util.LogLevel
import kotlinx.coroutines.flow.Flow

class GeneralSystemPrefsImpl(private val context: Context) : GeneralSystemPrefs {

    companion object {
        private val LOG_LEVEL = stringPreferencesKey("log_level")
        private val KAGUYA_EASTER_EGG = booleanPreferencesKey("kaguya_easter_egg")
        private val THEME_MODE = stringPreferencesKey("theme_mode")
        private val COLOR_MODE = stringPreferencesKey("color_mode")
        private val PLAYER_BACKGROUND_MODE = stringPreferencesKey("player_background_mode")
        private val LAST_SEED_COLOR_LIGHT = intPreferencesKey("last_seed_color_light")
        private val LAST_SEED_COLOR_DARK = intPreferencesKey("last_seed_color_dark")
        private val SHOW_OFFLINE_TOAST = booleanPreferencesKey("show_offline_toast")
        private val UPDATE_CHECK_INTERVAL = stringPreferencesKey("update_check_interval")
        private val LAST_UPDATE_CHECK_TIME = longPreferencesKey("last_update_check_time")
    }

    private val store get() = context.dataStore

    override val logLevel: Flow<LogLevel> = store.observeEnum(LOG_LEVEL, LogLevel.INFO)
    override val kaguyaEasterEggEnabled: Flow<Boolean> = store.observe(KAGUYA_EASTER_EGG, false)
    override val themeMode: Flow<ThemeMode> = store.observeEnum(THEME_MODE, ThemeMode.SYSTEM)
    override val colorMode: Flow<ColorMode> = store.observeEnum(COLOR_MODE, ColorMode.ALBUM_COVER)
    override val playerBackgroundMode: Flow<PlayerBackgroundMode> =
        store.observeEnum(PLAYER_BACKGROUND_MODE, PlayerBackgroundMode.GAUSSIAN_BLUR)
    override val lastSeedColorLight: Flow<Int?> = store.observe(LAST_SEED_COLOR_LIGHT)
    override val lastSeedColorDark: Flow<Int?> = store.observe(LAST_SEED_COLOR_DARK)
    override val showOfflineToast: Flow<Boolean> = store.observe(SHOW_OFFLINE_TOAST, true)
    override val updateCheckInterval: Flow<UpdateCheckInterval> = store.observeEnum(
        UPDATE_CHECK_INTERVAL,
        if (BuildConfig.UPDATE_CHECK_ENABLED) UpdateCheckInterval.WEEKLY else UpdateCheckInterval.DISABLED
    )
    override val lastUpdateCheckTime: Flow<Long> = store.observe(LAST_UPDATE_CHECK_TIME, 0L)

    override suspend fun saveLogConfig(level: LogLevel, kaguyaEasterEggEnabled: Boolean) {
        store.edit { prefs ->
            prefs[LOG_LEVEL] = level.name
            prefs[KAGUYA_EASTER_EGG] = kaguyaEasterEggEnabled
        }
    }

    override suspend fun saveThemeMode(mode: ThemeMode) = store.set(THEME_MODE, mode.name)
    override suspend fun saveColorMode(mode: ColorMode) = store.set(COLOR_MODE, mode.name)
    override suspend fun savePlayerBackgroundMode(mode: PlayerBackgroundMode) =
        store.set(PLAYER_BACKGROUND_MODE, mode.name)

    override suspend fun saveLastSeedColor(color: Int?, isDark: Boolean) =
        store.set(if (isDark) LAST_SEED_COLOR_DARK else LAST_SEED_COLOR_LIGHT, color)

    override suspend fun saveShowOfflineToast(show: Boolean) = store.set(SHOW_OFFLINE_TOAST, show)
    override suspend fun saveUpdateCheckInterval(interval: UpdateCheckInterval) =
        store.set(UPDATE_CHECK_INTERVAL, interval.name)
    override suspend fun saveLastUpdateCheckTime(time: Long) = store.set(LAST_UPDATE_CHECK_TIME, time)
}
