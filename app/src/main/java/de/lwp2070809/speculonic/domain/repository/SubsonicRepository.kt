package de.lwp2070809.speculonic.domain.repository

import android.content.Context
import android.net.Uri
import androidx.paging.PagingData
import androidx.room.withTransaction
import coil3.request.ImageRequest
import dagger.hilt.android.qualifiers.ApplicationContext
import de.lwp2070809.speculonic.data.CacheCleanupHelper
import de.lwp2070809.speculonic.data.PreferencesManager
import de.lwp2070809.speculonic.data.db.AppDatabase
import de.lwp2070809.speculonic.data.db.dao.MusicDao
import de.lwp2070809.speculonic.data.db.entities.SongCleanupTarget
import de.lwp2070809.speculonic.di.NetworkModule
import de.lwp2070809.speculonic.network.ServerReachableManager
import de.lwp2070809.speculonic.network.api.SubsonicService
import de.lwp2070809.speculonic.network.model.Album
import de.lwp2070809.speculonic.network.model.Artist
import de.lwp2070809.speculonic.network.model.Playlist
import de.lwp2070809.speculonic.network.model.SearchResult3
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.network.model.Starred2Response
import de.lwp2070809.speculonic.network.model.SubsonicPayload
import de.lwp2070809.speculonic.util.LocalLyricsProvider
import de.lwp2070809.speculonic.util.LogManager
import de.lwp2070809.speculonic.util.LyricLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

// Facade encapsulating sub-repositories while keeping ViewModels decoupled from sub-repo wiring
@Singleton
@Suppress("TooManyFunctions")
class SubsonicRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val database: AppDatabase,
    private val musicDao: MusicDao,
    private val preferencesManager: PreferencesManager,
    private val localLyricsProvider: LocalLyricsProvider,
    private val cacheCleanupHelper: CacheCleanupHelper
) {
    private val observationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private data class Components(
        val baseUrl: String,
        val api: SubsonicService,
        val authManager: AuthManager,
        val urlBuilder: UrlBuilder,
        val syncManager: SyncManager,
        val playlistRepository: PlaylistRepository,
        val userActionRepository: UserActionRepository,
        val lyricsRepository: LyricsRepository,
        val mediaRepository: MediaRepository,
        val coverArtSyncManager: CoverArtSyncManager
    )

    @Volatile private lateinit var components: Components

    private val baseUrl: String get() = components.baseUrl
    private val api: SubsonicService get() = components.api
    private val authManager: AuthManager get() = components.authManager
    private val urlBuilder: UrlBuilder get() = components.urlBuilder
    private val syncManager: SyncManager get() = components.syncManager
    private val playlistRepository: PlaylistRepository get() = components.playlistRepository
    private val userActionRepository: UserActionRepository get() = components.userActionRepository
    private val lyricsRepository: LyricsRepository get() = components.lyricsRepository
    private val mediaRepository: MediaRepository get() = components.mediaRepository
    private val coverArtSyncManager: CoverArtSyncManager get() = components.coverArtSyncManager

    @Synchronized
    fun getMediaAuthParams(requestUrl: HttpUrl): Triple<String, String, String>? {
        val current = components
        if (!current.urlBuilder.isMediaEndpoint(requestUrl)) return null
        return current.authManager.getAuthParams()
    }

    @Volatile private var serverCapabilities = ServerCapabilities()
    @Volatile private var transcodeIncompatible: Boolean = false
    @Volatile private var targetTranscodeFormat: String = "mp3"
    @Volatile private var lastConfiguredPassword: String = ""

    init {
        // 同步创建初始安全占位组件，杜绝首屏 ViewModel 订阅本地流时的空指针与初始化竞态
        reconfigure("", "", CharArray(0))
        startObservingPreferences()
    }

    private fun startObservingPreferences() {
        observationScope.launch(Dispatchers.IO) {
            val initialUrl = preferencesManager.getServerUrlSync()
            val initialUser = preferencesManager.getUsernameSync()
            val initialPass = preferencesManager.getPasswordSync()

            hydrateCachedServerCapabilities()

            if (initialUrl.isNotEmpty()) {
                reconfigureIfChanged(initialUrl, initialUser, initialPass, force = true)
            } else {
                lastConfiguredPassword = String(initialPass)
            }

            combine(
                preferencesManager.serverUrl,
                preferencesManager.username,
                preferencesManager.password
            ) { url, username, password -> Triple(url, username, password) }
                .collectLatest { (url, username, password) ->
                    reconfigureIfChanged(url, username, password.toCharArray())
                }
        }

        observationScope.launch(Dispatchers.IO) {
            preferencesManager.transcodeIncompatibleFormats.collectLatest { transcodeIncompatible = it }
        }

        observationScope.launch(Dispatchers.IO) {
            preferencesManager.targetTranscodeFormat.collectLatest { targetTranscodeFormat = it }
        }
    }

    @Synchronized
    private fun reconfigureIfChanged(url: String, user: String, pass: CharArray, force: Boolean = false) {
        val passString = String(pass)
        if (!force && matchesCurrentConfig(url, user, passString)) return
        lastConfiguredPassword = passString
        reconfigure(url, user, pass)
    }

    private fun matchesCurrentConfig(url: String, user: String, passString: String): Boolean {
        if (!::components.isInitialized) return false
        val currentUsername = components.authManager.getAuthParams().first
        return url == baseUrl && user == currentUsername && passString == lastConfiguredPassword
    }

    @Synchronized
    private fun reconfigure(url: String, user: String, pass: CharArray) {
        if (::components.isInitialized) {
            // 仅关闭旧组件资源；不在途销毁共享 pass 数组，避免并发在途请求生成错误 token
            components.lyricsRepository.close()
        }

        val newAuthManager = AuthManager(user, pass)
        val newUrlBuilder = UrlBuilder(url, newAuthManager)
        val newApi = NetworkModule.provideSubsonicService(url)
        val cleanupCallback: suspend (List<SongCleanupTarget>) -> Unit = { targets ->
            cacheCleanupHelper.purgeRemovedSongs(targets)
        }
        val newSyncManager = SyncManager(
            api = newApi,
            musicDao = musicDao,
            authManager = newAuthManager,
            pref = preferencesManager,
            onSongsRemoved = cleanupCallback,
            runInTransaction = { block -> database.withTransaction { block() } }
        )

        components = Components(
            baseUrl = url,
            api = newApi,
            authManager = newAuthManager,
            urlBuilder = newUrlBuilder,
            syncManager = newSyncManager,
            playlistRepository = PlaylistRepository(newApi, database, newAuthManager),
            userActionRepository = UserActionRepository(newApi, database, newAuthManager),
            lyricsRepository = LyricsRepository(newApi, musicDao, newAuthManager, localLyricsProvider),
            mediaRepository = MediaRepository(newApi, musicDao, newAuthManager, database),
            coverArtSyncManager = CoverArtSyncManager(context, url, musicDao, newUrlBuilder)
        )
    }

    val isConfigured: Boolean get() = baseUrl.isNotBlank() && !baseUrl.contains("unconfigured")

    suspend fun ensureConfigured() = withContext(Dispatchers.IO) {
        if (serverCapabilities.subsonicApiVersion == null) {
            hydrateCachedServerCapabilities()
        }
        if (isConfigured) return@withContext
        val url = preferencesManager.getServerUrlSync()
        val user = preferencesManager.getUsernameSync()
        val pass = preferencesManager.getPasswordSync()
        if (url.isNotEmpty()) {
            reconfigureIfChanged(url, user, pass)
        }
    }

    private fun hydrateCachedServerCapabilities() {
        preferencesManager.getServerCapabilitiesSync()?.let { serverCapabilities = it }
    }

    val serverUrlFlow get() = preferencesManager.serverUrl

    fun getSongEntityByIdFlow(id: String) = musicDao.getSongByIdFlow(id)

    suspend fun syncAllData(
        forceRefresh: Boolean = false,
        ignoreLastModified: Boolean = false,
        confirmedGuards: Set<SafetyGuardException.Reason> = emptySet(),
        keepSyncingState: Boolean = false,
        onProgress: (suspend (String) -> Unit)? = null
    ): SyncOutcome {
        if (!isConfigured) {
            LogManager.d("SubsonicRepository: syncAllData skipped because repository is not configured.")
            return SyncOutcome.SKIPPED_NOT_CONFIGURED
        }
        resetReachableIfForced(forceRefresh)
        try {
            ping()
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            LogManager.w("SubsonicRepository: ping failed before sync, proceeding anyway")
        }

        val hasLocal = hasLocalData()
        val outcome = syncManager.syncAllData(
            serverCapabilities = serverCapabilities,
            options = SyncOptions(
                forceRefresh = forceRefresh,
                ignoreLastModified = ignoreLastModified,
                confirmedGuards = confirmedGuards,
                hasLocalData = hasLocal,
                keepSyncingState = keepSyncingState
            ),
            onProgress = onProgress,
            onSyncComplete = ::syncOnCompleteExtras
        )

        if (outcome == SyncOutcome.SYNCED_FULL) {
            preferencesManager.saveLastFullSyncTime(System.currentTimeMillis())
        }
        val didSyncLibrary = outcome == SyncOutcome.SYNCED_FULL || outcome == SyncOutcome.SYNCED_PARTIAL_CLEANUP
        if (didSyncLibrary && (forceRefresh || !hasLocal)) {
            preloadPlaylistsAndSongs()
        }
        return outcome
    }

    private suspend fun syncOnCompleteExtras(result: SyncOutcome) {
        runCancellableSyncTask("starred data") { getStarred(forceRefresh = true) }
        listOf("newest", "frequent", "random").forEach { listType ->
            runCancellableSyncTask("$listType albums") { refreshAlbumList(listType) }
        }
        if (result == SyncOutcome.SYNCED_FULL) {
            musicDao.deleteAlbumListItems(ALPHABETICAL_BY_NAME_LIST_TYPE)
            musicDao.deleteOrphanedAlbums()
        }
    }

    private suspend inline fun runCancellableSyncTask(label: String, block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LogManager.w("SubsonicRepository: Failed to sync $label in onSyncComplete: ${e.message}")
        }
    }

    fun buildStreamUrl(
        id: String,
        suffix: String? = null,
        transcodeIncompatible: Boolean = this.transcodeIncompatible,
        targetFormat: String = this.targetTranscodeFormat
    ): String = urlBuilder.buildStreamUrl(id, suffix, transcodeIncompatible, targetFormat)

    fun buildDownloadUrl(
        id: String,
        suffix: String? = null,
        transcodeIncompatible: Boolean = this.transcodeIncompatible,
        targetFormat: String = this.targetTranscodeFormat
    ): String = urlBuilder.buildDownloadUrl(id, suffix, transcodeIncompatible, targetFormat)

    fun buildCoverArtUrl(id: String): String = urlBuilder.buildCoverArtUrl(id)

    fun buildCoverArtRequest(
        id: String?,
        size: Int? = null,
        crossfade: Boolean = true,
        fallbackUri: Uri? = null
    ): ImageRequest = coverArtSyncManager.buildCoverArtRequest(id, size, crossfade, fallbackUri)

    suspend fun syncAllCoverArt(onProgress: (suspend (String) -> Unit)? = null): String? =
        coverArtSyncManager.syncAllCoverArt(onProgress)

    suspend fun ping(force: Boolean = false): Boolean {
        if (!isConfigured) return false
        val (u, t, s) = authManager.getAuthParams()

        val hasLocal = hasLocalData()
        val lastPing = preferencesManager.getLastPingTimeSync()
        val pingTtlMs = TimeUnit.HOURS.toMillis(PING_CACHE_TTL_HOURS)
        val hasCachedCapabilities = hasLocal &&
            (System.currentTimeMillis() - lastPing) < pingTtlMs &&
            preferencesManager.getServerCapabilitiesSync() != null
        if (!force && hasCachedCapabilities) return true

        return try {
            val response = api.ping(u, t, s)
            if (response.response.status == "ok") {
                updateCapabilities(response.response)
                if (serverCapabilities.isOpenSubsonic) discoverExtensions()
                preferencesManager.saveServerCapabilities(serverCapabilities)
                preferencesManager.saveLastPingTime(System.currentTimeMillis())
                true
            } else {
                false
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            false
        }
    }

    suspend fun hasLocalData(): Boolean = musicDao.hasLocalData()

    fun isSyncingFlow(): Flow<Boolean> = preferencesManager.isSyncing
    fun syncProgressFlow(): Flow<String?> = preferencesManager.syncProgress

    fun getAlbumsByListTypeFlow(type: String): Flow<List<Album>> = mediaRepository.getAlbumsByListTypeFlow(type)

    private fun resetReachableIfForced(forceRefresh: Boolean) {
        if (forceRefresh) ServerReachableManager.reset()
    }

    suspend fun refreshAlbumList(type: String = "newest", size: Int = 20, offset: Int = 0) {
        ServerReachableManager.reset()
        mediaRepository.refreshAlbumList(type, size, offset)
    }

    suspend fun refreshAllAlbums() {
        ServerReachableManager.reset()
        mediaRepository.refreshAllAlbums()
    }

    suspend fun refreshArtists() {
        ServerReachableManager.reset()
        mediaRepository.refreshArtists()
    }

    suspend fun quickSync(onProgress: (suspend (String) -> Unit)? = null) {
        if (!isConfigured) return
        ServerReachableManager.reset()
        syncManager.quickSync(
            onProgress = onProgress,
            onComplete = { currentTime ->
                coroutineScope {
                    awaitAll(
                        async { getStarred(forceRefresh = true) },
                        async { preloadPlaylistsAndSongs() }
                    )
                }
                preferencesManager.saveLastSyncTime(currentTime)
            }
        )
    }

    suspend fun preloadPlaylistsAndSongs() {
        try {
            getPlaylists(forceRefresh = true).forEach { preloadSinglePlaylist(it) }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            LogManager.e("Failed to preload playlists and songs", e)
        }
    }

    private suspend fun preloadSinglePlaylist(playlist: Playlist) {
        try {
            getPlaylist(playlist.id, forceRefresh = true)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            LogManager.w("Failed to preload playlist ${playlist.name} (${playlist.id}): ${e.message}")
        }
    }

    private fun updateCapabilities(response: SubsonicPayload) {
        serverCapabilities = serverCapabilities.copy(
            type = response.type,
            serverVersion = response.serverVersion,
            isOpenSubsonic = response.openSubsonic == true,
            subsonicApiVersion = response.version
        )
    }

    private suspend fun discoverExtensions() {
        try {
            val (u, t, s) = authManager.getAuthParams()
            val response = api.getOpenSubsonicExtensions(u, t, s)
            serverCapabilities = serverCapabilities.copy(
                extensions = response.response.openSubsonicExtensions.map { it.name }
            )
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            LogManager.e("Failed to discover extensions", e)
        }
    }

    fun getArtistsFlow(): Flow<List<Artist>> = mediaRepository.getArtistsFlow()

    suspend fun getArtistDetails(id: String, forceRefresh: Boolean = false): Pair<Artist?, List<Album>> {
        resetReachableIfForced(forceRefresh)
        return mediaRepository.getArtistDetails(id, forceRefresh)
    }

    suspend fun getCachedArtistDetails(id: String): Pair<Artist?, List<Album>> =
        mediaRepository.getCachedArtistDetails(id)

    suspend fun getAlbumList(
        type: String = "newest",
        size: Int = 20,
        offset: Int = 0,
        forceRefresh: Boolean = false
    ): List<Album> {
        resetReachableIfForced(forceRefresh)
        return mediaRepository.getAlbumList(type, size, offset, forceRefresh, hasLocalData())
    }

    suspend fun getSongRemote(id: String): Result<Song> = try {
        val (u, t, s) = authManager.getAuthParams()
        val response = api.getSong(id, u, t, s)
        val song = response.response.song
        if (response.response.status == "ok" && song != null) {
            Result.success(song)
        } else {
            Result.failure(Exception("Failed to get song or song is null"))
        }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Result.failure(e)
    }

    suspend fun getAlbum(id: String, forceRefresh: Boolean = false): Album? {
        resetReachableIfForced(forceRefresh)
        return mediaRepository.getAlbum(id, forceRefresh)
    }

    suspend fun getCachedAlbum(id: String): Album? = mediaRepository.getCachedAlbum(id)

    fun getAlbumByIdFlow(id: String): Flow<Album?> = mediaRepository.getAlbumByIdFlow(id)

    fun getPlaylistByIdFlow(id: String): Flow<Playlist?> = playlistRepository.getPlaylistByIdFlow(id)

    suspend fun getCachedPlaylist(id: String): Playlist? = playlistRepository.getCachedPlaylist(id)

    suspend fun getCachedPlaylistSongs(id: String): List<Song> = playlistRepository.getCachedPlaylistSongs(id)

    fun getAllAlbumsFlow(): Flow<List<Album>> = mediaRepository.getAllAlbumsFlow()

    suspend fun getPlaylists(forceRefresh: Boolean = false): List<Playlist> {
        resetReachableIfForced(forceRefresh)
        return playlistRepository.getPlaylists(forceRefresh, hasLocalData())
    }

    suspend fun getPlaylist(id: String, forceRefresh: Boolean = false): List<Song> {
        resetReachableIfForced(forceRefresh)
        return playlistRepository.getPlaylist(id, forceRefresh)
    }

    fun getPlaylistsFlow(): Flow<List<Playlist>> = playlistRepository.getPlaylistsFlow()

    fun getPinnedPlaylistsFlow(): Flow<List<Playlist>> = playlistRepository.getPinnedPlaylistsFlow()

    suspend fun togglePlaylistPinned(playlistId: String, pinned: Boolean) =
        playlistRepository.togglePlaylistPinned(playlistId, pinned)

    suspend fun createPlaylist(name: String, songIds: List<String>? = null): Boolean =
        playlistRepository.createPlaylist(name, songIds, hasLocalData())

    suspend fun deletePlaylist(id: String): Boolean = playlistRepository.deletePlaylist(id)

    suspend fun addToPlaylist(playlistId: String, songId: String): Boolean =
        playlistRepository.addToPlaylist(playlistId, songId, hasLocalData())

    suspend fun removeFromPlaylist(
        playlistId: String,
        songId: String,
        fallbackIndex: Int,
        selectedSongs: List<Song>
    ): PlaylistRepository.PlaylistRemovalOutcome =
        playlistRepository.removeFromPlaylist(playlistId, songId, fallbackIndex, selectedSongs, hasLocalData())

    suspend fun refreshStarredData(forceRefresh: Boolean = false): Starred2Response {
        resetReachableIfForced(forceRefresh)
        return userActionRepository.refreshStarredData(forceRefresh)
    }

    data class ServerModifiedCheckResult(
        val isModified: Boolean,
        val newLastModified: Long? = null
    )

    suspend fun checkServerModified(): ServerModifiedCheckResult = try {
        val lastServerModified = preferencesManager.serverLastModified.first()
        if (lastServerModified == 0L) {
            ServerModifiedCheckResult(isModified = true)
        } else {
            val (u, t, s) = authManager.getAuthParams(forceRefresh = true)
            val indexesResponse = api.getIndexes(u, t, s, ifModifiedSince = lastServerModified)
            val returnedLastModified = if (indexesResponse.response.status == "ok") {
                indexesResponse.response.indexes?.lastModified
            } else {
                null
            }
            when {
                // 服务端未提供 lastModified 属性或响应异常时，安全降级为可能已修改
                returnedLastModified == null -> ServerModifiedCheckResult(isModified = true)
                returnedLastModified != lastServerModified ->
                    ServerModifiedCheckResult(isModified = true, newLastModified = returnedLastModified)
                else -> ServerModifiedCheckResult(isModified = false)
            }
        }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        LogManager.w("SubsonicRepository: checkServerModified check failed, assuming modified: ${e.message}")
        ServerModifiedCheckResult(isModified = true)
    }

    suspend fun refreshNewestAlbumsAndSyncSongs(windowSize: Int = 20) {
        resetReachableIfForced(true)
        val checkResult = checkServerModified()
        val albums = mediaRepository.refreshAlbumList(type = "newest", size = windowSize, offset = 0)
        if (albums.isEmpty() || !checkResult.isModified) return

        val missingSongAlbumIds = mediaRepository.getAlbumsWithoutSongs(albums.map { it.id })
        if (missingSongAlbumIds.isNotEmpty()) {
            LogManager.i(
                "SubsonicRepository: Found ${missingSongAlbumIds.size} newly added albums without songs, prefetching tracks..."
            )
            coroutineScope {
                val semaphore = Semaphore(3)
                missingSongAlbumIds.map { albumId ->
                    async(Dispatchers.IO) {
                        semaphore.withPermit {
                            try {
                                mediaRepository.getAlbum(albumId, forceRefresh = true)
                            } catch (e: Exception) {
                                if (e is CancellationException) throw e
                                LogManager.w("SubsonicRepository: Failed to prefetch songs for new album $albumId: ${e.message}")
                            }
                        }
                    }
                }.awaitAll()
            }
            LogManager.i("SubsonicRepository: Tracks for new albums prefetched successfully.")
        }
        // 仅在新增专辑及曲目预取成功入库后，才持久化更新服务端指纹
        checkResult.newLastModified?.takeIf { it != 0L }?.let { preferencesManager.saveServerLastModified(it) }
    }

    suspend fun getStarred(forceRefresh: Boolean = false): List<Song> {
        resetReachableIfForced(forceRefresh)
        return userActionRepository.getStarred(forceRefresh)
    }

    fun observeSearchSongMetadata(ids: List<String>) = musicDao.observeSearchSongMetadata(ids)

    fun getStarredFlow(): Flow<List<Song>> = userActionRepository.getStarredFlow()

    fun getStarredAlbumsFlow(): Flow<List<Album>> = userActionRepository.getStarredAlbumsFlow()

    fun getSongsByAlbumFlow(albumId: String): Flow<List<Song>> = mediaRepository.getSongsByAlbumFlow(albumId)

    fun getSongsByPlaylistFlow(playlistId: String): Flow<List<Song>> = mediaRepository.getSongsByPlaylistFlow(playlistId)

    fun getSongByIdFlow(songId: String): Flow<Song?> = mediaRepository.getSongByIdFlow(songId)

    fun getAllSongsPaged(): Flow<PagingData<Song>> = mediaRepository.getAllSongsPaged()

    suspend fun starSong(id: String, star: Boolean): Boolean {
        ensureConfigured()
        return userActionRepository.starSong(id, star)
    }

    suspend fun starAlbum(id: String, star: Boolean): Boolean {
        ensureConfigured()
        return userActionRepository.starAlbum(id, star)
    }

    suspend fun getLyricsData(songId: String, artist: String?, title: String?): Pair<String?, List<LyricLine>> =
        lyricsRepository.getLyricsData(songId, artist, title, serverCapabilities.extensions.contains("songLyrics"))

    suspend fun search(query: String): SearchResult3 = mediaRepository.search(query)

    suspend fun searchLocal(query: String): SearchResult3 = mediaRepository.searchLocal(query)

    companion object {
        private const val PING_CACHE_TTL_HOURS = 12L
        private const val ALPHABETICAL_BY_NAME_LIST_TYPE = "alphabeticalByName"
    }
}
