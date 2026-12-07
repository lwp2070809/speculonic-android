package de.lwp2070809.speculonic.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import de.lwp2070809.speculonic.data.dataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.util.concurrent.atomic.AtomicLong

class CacheSyncPrefsImpl(private val context: Context) : CacheSyncPrefs {

    companion object {
        private val CACHE_LOCATION = stringPreferencesKey("cache_location")
        private val MAX_COVER_CACHE_SIZE = longPreferencesKey("max_cover_cache_size")
        private val SILENT_CACHE_ENABLED = booleanPreferencesKey("silent_cache_enabled")
        private val LAST_SYNC_TIME = longPreferencesKey("last_sync_time")
        private val LAST_FULL_SYNC_TIME = longPreferencesKey("last_full_sync_time")
        private val CLEANUP_RETRY_PENDING = booleanPreferencesKey("cleanup_retry_pending")
        private val SERVER_LAST_MODIFIED = longPreferencesKey("server_last_modified")
        private val IS_SYNCING = booleanPreferencesKey("is_syncing")
        private val SYNC_PROGRESS = stringPreferencesKey("sync_progress")
        private val SYNC_ERROR = stringPreferencesKey("sync_error")
        private val BACKGROUND_SYNC_ENABLED = booleanPreferencesKey("background_sync_enabled")
        private val LAST_CACHE_SCAN_TIME = longPreferencesKey("last_cache_scan_time")
        private val SYNC_COVER_ART_ON_FORCE = booleanPreferencesKey("sync_cover_art_on_force")
        private const val PREFS_NAME = "speculonic_cache_sync_prefs"
        private const val KEY_MAX_COVER_CACHE_SIZE = "max_cover_cache_size"
        private const val DEFAULT_MAX_COVER_CACHE_SIZE = 512L * 1024 * 1024

        internal fun clearAccountState(prefs: MutablePreferences) {
            prefs.remove(CACHE_LOCATION)
            prefs.remove(LAST_CACHE_SCAN_TIME)
            prefs.remove(LAST_SYNC_TIME)
            prefs.remove(LAST_FULL_SYNC_TIME)
            prefs.remove(SERVER_LAST_MODIFIED)
            prefs.remove(CLEANUP_RETRY_PENDING)
            prefs.remove(IS_SYNCING)
            prefs.remove(SYNC_PROGRESS)
            prefs.remove(SYNC_ERROR)
        }
    }

    private val store get() = context.dataStore
    private val syncPrefs by lazy { context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE) }
    private val cachedMaxCoverCacheSize = AtomicLong(
        syncPrefs.getLong(KEY_MAX_COVER_CACHE_SIZE, DEFAULT_MAX_COVER_CACHE_SIZE)
    )

    override fun getCachedMaxCoverCacheSize(): Long = cachedMaxCoverCacheSize.get()

    override val cacheLocation: Flow<String> = store.observe(CACHE_LOCATION, "")
    override val maxCoverCacheSize: Flow<Long> = store.data.map {
        val size = it[MAX_COVER_CACHE_SIZE] ?: DEFAULT_MAX_COVER_CACHE_SIZE
        if (cachedMaxCoverCacheSize.getAndSet(size) != size) {
            syncPrefs.edit().putLong(KEY_MAX_COVER_CACHE_SIZE, size).apply()
        }
        size
    }.distinctUntilChanged()
    override val silentCacheEnabled: Flow<Boolean> = store.observe(SILENT_CACHE_ENABLED, true)
    override val lastSyncTime: Flow<Long> = store.observe(LAST_SYNC_TIME, 0L)
    override val lastFullSyncTime: Flow<Long> = store.observe(LAST_FULL_SYNC_TIME, 0L)
    override val serverLastModified: Flow<Long> = store.observe(SERVER_LAST_MODIFIED, 0L)
    override val cleanupRetryPending: Flow<Boolean> = store.observe(CLEANUP_RETRY_PENDING, false)
    override val isSyncing: Flow<Boolean> = store.observe(IS_SYNCING, false)
    override val syncProgress: Flow<String?> = store.observe(SYNC_PROGRESS)
    override val syncError: Flow<String?> = store.observe(SYNC_ERROR)
    override val backgroundSyncEnabled: Flow<Boolean> = store.observe(BACKGROUND_SYNC_ENABLED, false)
    override val lastCacheScanTime: Flow<Long> = store.observe(LAST_CACHE_SCAN_TIME, 0L)
    override val syncCoverArtOnForce: Flow<Boolean> = store.observe(SYNC_COVER_ART_ON_FORCE, false)

    override suspend fun saveCacheLocation(location: String) = store.set(CACHE_LOCATION, location)

    override suspend fun saveMaxCoverCacheSize(size: Long) {
        cachedMaxCoverCacheSize.set(size)
        syncPrefs.edit().putLong(KEY_MAX_COVER_CACHE_SIZE, size).apply()
        store.set(MAX_COVER_CACHE_SIZE, size)
    }

    override suspend fun saveSilentCacheEnabled(enabled: Boolean) = store.set(SILENT_CACHE_ENABLED, enabled)
    override suspend fun saveLastSyncTime(time: Long) = store.set(LAST_SYNC_TIME, time)
    override suspend fun saveLastFullSyncTime(time: Long) = store.set(LAST_FULL_SYNC_TIME, time)

    override suspend fun recordLibrarySync(time: Long, serverLastModified: Long, cleanupPending: Boolean) {
        store.edit { prefs ->
            prefs[LAST_SYNC_TIME] = time
            prefs[SERVER_LAST_MODIFIED] = serverLastModified
            prefs[CLEANUP_RETRY_PENDING] = cleanupPending
        }
    }

    override suspend fun saveServerLastModified(time: Long) = store.set(SERVER_LAST_MODIFIED, time)
    override suspend fun saveIsSyncing(syncing: Boolean) = store.set(IS_SYNCING, syncing)
    override suspend fun saveSyncProgress(progress: String?) = store.set(SYNC_PROGRESS, progress)
    override suspend fun saveSyncError(error: String?) = store.set(SYNC_ERROR, error)
    override suspend fun saveBackgroundSyncEnabled(enabled: Boolean) = store.set(BACKGROUND_SYNC_ENABLED, enabled)
    override suspend fun saveLastCacheScanTime(time: Long) = store.set(LAST_CACHE_SCAN_TIME, time)
    override suspend fun saveSyncCoverArtOnForce(enabled: Boolean) = store.set(SYNC_COVER_ART_ON_FORCE, enabled)
}
