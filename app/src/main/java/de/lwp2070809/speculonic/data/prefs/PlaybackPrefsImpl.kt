package de.lwp2070809.speculonic.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.media3.common.Player
import de.lwp2070809.speculonic.data.dataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.concurrent.atomic.AtomicBoolean

class PlaybackPrefsImpl(private val context: Context) : PlaybackPrefs {

    companion object {
        private val MOBILE_PLAY_ALLOWED = booleanPreferencesKey("mobile_play_allowed")
        private val LAST_SONG_ID = stringPreferencesKey("last_song_id")
        private val LAST_POSITION = longPreferencesKey("last_position")
        private val LAST_QUEUE_INDEX = intPreferencesKey("last_queue_index")
        private val LAST_QUEUE_TITLE = stringPreferencesKey("last_queue_title")
        private val REPEAT_MODE = intPreferencesKey("repeat_mode")
        private val SHUFFLE_MODE = booleanPreferencesKey("shuffle_mode")
        private val LAST_SLEEP_TIMER_MINUTES = intPreferencesKey("last_sleep_timer_minutes")
        private val LAST_SLEEP_TIMER_SONG_COUNT = intPreferencesKey("last_sleep_timer_song_count")
        private val SKIP_SILENCE_ENABLED = booleanPreferencesKey("skip_silence_enabled")
        private val PAUSE_ON_VOLUME_ZERO = booleanPreferencesKey("pause_on_volume_zero")
        private val DUCK_ON_TRANSIENT_FOCUS_LOSS = booleanPreferencesKey("duck_on_transient_focus_loss")
        private val PAUSE_ON_AUDIO_FOCUS_LOSS = booleanPreferencesKey("pause_on_audio_focus_loss")
        private val SYNC_PLAYBACK_STATE = booleanPreferencesKey("sync_playback_state")
        private val TRANSCODE_INCOMPATIBLE_FORMATS = booleanPreferencesKey("transcode_incompatible_formats")
        private val TARGET_TRANSCODE_FORMAT = stringPreferencesKey("target_transcode_format")
        private const val SYNC_PREFS_NAME = "speculonic_playback_sync_prefs"
        private const val KEY_TRANSCODE_INCOMPATIBLE = "transcode_incompatible_formats"
        private const val DEFAULT_SLEEP_TIMER_MINUTES = 30
        private const val DEFAULT_SLEEP_TIMER_SONG_COUNT = 10

        internal fun clearStoredPlaybackState(prefs: MutablePreferences) {
            prefs.remove(LAST_SONG_ID)
            prefs.remove(LAST_POSITION)
            prefs.remove(LAST_QUEUE_INDEX)
            prefs.remove(LAST_QUEUE_TITLE)
        }
    }

    private val store get() = context.dataStore
    private val syncPrefs by lazy { context.getSharedPreferences(SYNC_PREFS_NAME, Context.MODE_PRIVATE) }
    private val cachedTranscodeIncompatible = AtomicBoolean(
        syncPrefs.getBoolean(KEY_TRANSCODE_INCOMPATIBLE, false)
    )

    override fun getCachedTranscodeIncompatibleFormats(): Boolean = cachedTranscodeIncompatible.get()

    override val mobilePlayAllowed: Flow<Boolean> = store.observe(MOBILE_PLAY_ALLOWED, true)
    override val lastSongId: Flow<String?> = store.observe(LAST_SONG_ID)
    override val lastPosition: Flow<Long> = store.observe(LAST_POSITION, 0L)
    override val lastQueueIndex: Flow<Int> = store.observe(LAST_QUEUE_INDEX, 0)
    override val lastQueueTitle: Flow<String?> = store.observe(LAST_QUEUE_TITLE)
    override val repeatMode: Flow<Int> = store.data.map {
        val mode = it[REPEAT_MODE] ?: Player.REPEAT_MODE_ALL
        if (mode == Player.REPEAT_MODE_OFF) Player.REPEAT_MODE_ALL else mode
    }.distinctUntilChanged()
    override val shuffleMode: Flow<Boolean> = store.observe(SHUFFLE_MODE, false)
    override val lastSleepTimerMinutes: Flow<Int> = store.observe(LAST_SLEEP_TIMER_MINUTES, DEFAULT_SLEEP_TIMER_MINUTES)
    override val lastSleepTimerSongCount: Flow<Int> =
        store.observe(LAST_SLEEP_TIMER_SONG_COUNT, DEFAULT_SLEEP_TIMER_SONG_COUNT)
    override val skipSilenceEnabled: Flow<Boolean> = store.observe(SKIP_SILENCE_ENABLED, false)
    override val pauseOnVolumeZero: Flow<Boolean> = store.observe(PAUSE_ON_VOLUME_ZERO, false)
    override val duckOnTransientFocusLoss: Flow<Boolean> = store.observe(DUCK_ON_TRANSIENT_FOCUS_LOSS, true)
    override val pauseOnAudioFocusLoss: Flow<Boolean> = store.observe(PAUSE_ON_AUDIO_FOCUS_LOSS, true)
    override val syncPlaybackState: Flow<Boolean> = store.observe(SYNC_PLAYBACK_STATE, false)
    override val transcodeIncompatibleFormats: Flow<Boolean> = store.data.map {
        val enabled = it[TRANSCODE_INCOMPATIBLE_FORMATS] ?: false
        if (cachedTranscodeIncompatible.getAndSet(enabled) != enabled) {
            syncPrefs.edit().putBoolean(KEY_TRANSCODE_INCOMPATIBLE, enabled).apply()
        }
        enabled
    }.distinctUntilChanged()
    override val targetTranscodeFormat: Flow<String> = store.observe(TARGET_TRANSCODE_FORMAT, "mp3")

    override suspend fun saveMobilePlayAllowed(allowed: Boolean) = store.set(MOBILE_PLAY_ALLOWED, allowed)

    override suspend fun savePlaybackState(
        songId: String?,
        position: Long,
        queueIndex: Int,
        queueTitle: String?,
        repeatMode: Int,
        shuffleMode: Boolean
    ) {
        store.edit { preferences ->
            preferences.setOrRemove(LAST_SONG_ID, songId)
            preferences[LAST_POSITION] = position
            preferences[LAST_QUEUE_INDEX] = queueIndex
            preferences.setOrRemove(LAST_QUEUE_TITLE, queueTitle)
            preferences[REPEAT_MODE] = repeatMode
            preferences[SHUFFLE_MODE] = shuffleMode
        }
    }

    override suspend fun saveLastSleepTimerMinutes(minutes: Int) = store.set(LAST_SLEEP_TIMER_MINUTES, minutes)
    override suspend fun saveLastSleepTimerSongCount(count: Int) = store.set(LAST_SLEEP_TIMER_SONG_COUNT, count)
    override suspend fun saveSkipSilenceEnabled(enabled: Boolean) = store.set(SKIP_SILENCE_ENABLED, enabled)
    override suspend fun savePauseOnVolumeZero(enabled: Boolean) = store.set(PAUSE_ON_VOLUME_ZERO, enabled)
    override suspend fun saveDuckOnTransientFocusLoss(enabled: Boolean) =
        store.set(DUCK_ON_TRANSIENT_FOCUS_LOSS, enabled)
    override suspend fun savePauseOnAudioFocusLoss(enabled: Boolean) = store.set(PAUSE_ON_AUDIO_FOCUS_LOSS, enabled)
    override suspend fun saveSyncPlaybackState(enabled: Boolean) = store.set(SYNC_PLAYBACK_STATE, enabled)

    override suspend fun saveTranscodeIncompatibleFormats(enabled: Boolean) {
        cachedTranscodeIncompatible.set(enabled)
        syncPrefs.edit().putBoolean(KEY_TRANSCODE_INCOMPATIBLE, enabled).apply()
        store.set(TRANSCODE_INCOMPATIBLE_FORMATS, enabled)
    }

    override suspend fun saveTargetTranscodeFormat(format: String) = store.set(TARGET_TRANSCODE_FORMAT, format)
}
