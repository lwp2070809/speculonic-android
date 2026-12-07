package de.lwp2070809.speculonic.data

import android.content.Context
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.DatabaseProvider
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.offline.DownloadService as Media3DownloadService
import dagger.hilt.android.qualifiers.ApplicationContext
import de.lwp2070809.speculonic.util.FormatUtils
import de.lwp2070809.speculonic.util.LogManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(UnstableApi::class)
@Singleton
class CacheManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val downloadManagerHelper: dagger.Lazy<DownloadManagerHelper>
) {
    private val mutex = Mutex()
    private val releaseMutex = Mutex()
    @Volatile private var playbackCache: Cache? = null
    @Volatile private var downloadCache: Cache? = null
    @Volatile private var databaseProvider: DatabaseProvider? = null
    @Volatile var isReleasing: Boolean = false
        private set

    @Volatile var onRequireCacheRelease: (suspend (preservePlayback: Boolean) -> Unit)? = null
    @Volatile var onCacheRebuild: (() -> Unit)? = null

    internal fun privateExportDir(): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, PRIVATE_EXPORT_DIR_NAME)

    internal fun deletePrivateAudioWithLrc(
        uriString: String?,
        logTag: String,
        restrictToPrivateDir: Boolean = true,
        privateDirCanonicalPath: String? = null
    ): Boolean {
        if (uriString.isNullOrBlank()) return false
        if (!uriString.startsWith("file:") && (!restrictToPrivateDir || !uriString.startsWith("/"))) return false
        return runCatching {
            val path = if (uriString.startsWith("file:")) uriString.toUri().path else uriString
            if (path.isNullOrBlank()) return false
            val file = if (restrictToPrivateDir) File(path).canonicalFile else File(path)
            if (restrictToPrivateDir) {
                val rootPath = privateDirCanonicalPath ?: privateExportDir().canonicalPath
                if (!file.path.startsWith(rootPath + File.separator)) return false
            }
            val deletedAudio = file.isFile && file.delete()
            val lrcFile = File(FormatUtils.replaceExtensionWithLrc(file.absolutePath))
            if (lrcFile.isFile) lrcFile.delete()
            deletedAudio
        }.getOrElse { e ->
            LogManager.w("$logTag: Failed removing private audio file for uri=$uriString: ${e.message}")
            false
        }
    }

    internal suspend fun removeSongCaches(songId: String, logTag: String): Result<Unit> {
        var result = Result.success(Unit)
        try {
            PlaybackBuffer.remove(acquirePlaybackCache(), songId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LogManager.e("$logTag: Failed to clean playback cache for $songId", e)
            result = Result.failure(e)
        }
        try {
            acquireDownloadCache().removeResource(songId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            LogManager.e("$logTag: Failed to clean download cache for $songId", e)
            result.exceptionOrNull()?.let { e.addSuppressed(it) }
            return Result.failure(e)
        }
        return result
    }

    private fun getDatabaseProviderLocked(): DatabaseProvider =
        databaseProvider ?: StandaloneDatabaseProvider(context.applicationContext).also { databaseProvider = it }

    private fun getPlaybackCacheLocked(): Cache {
        if (playbackCache == null) {
            val cacheDir = File(context.cacheDir, "media_playback_buffer").apply { if (!exists()) mkdirs() }
            playbackCache = SimpleCache(cacheDir, LeastRecentlyUsedCacheEvictor(PLAYBACK_CACHE_BYTES), getDatabaseProviderLocked())
            LogManager.i("Playback Stream Buffer initialized at: ${cacheDir.absolutePath}")
        }
        return playbackCache!!
    }

    private fun getDownloadCacheLocked(): Cache {
        if (downloadCache == null) {
            val targetDir = File(context.getExternalFilesDir(null) ?: context.filesDir, "media_persistent_cache")
                .apply { if (!exists()) mkdirs() }
            try {
                File(targetDir, ".nomedia").createNewFile()
            } catch (e: IOException) {
                LogManager.e("Failed to create .nomedia file", e)
            }
            try {
                downloadCache = SimpleCache(
                    targetDir,
                    LeastRecentlyUsedCacheEvictor(DOWNLOAD_CACHE_BYTES),
                    getDatabaseProviderLocked()
                )
                LogManager.i(
                    "Persistent Download Cache (Internal) initialized at: ${targetDir.absolutePath} " +
                        "with size $DOWNLOAD_CACHE_BYTES"
                )
            } catch (e: Exception) {
                LogManager.e("Failed to initialize Download Cache!", e)
                throw e
            }
        }
        return downloadCache!!
    }

    // 挂起获取缓存在清理锁释放前排队等待，避免释放瞬间抛 IllegalStateException 导致业务失败
    suspend fun acquirePlaybackCache(): Cache = mutex.withLock { getPlaybackCacheLocked() }

    suspend fun acquireDownloadCache(): Cache = mutex.withLock { getDownloadCacheLocked() }

    internal suspend fun <T> withDownloadResources(block: (Cache, Cache, DatabaseProvider) -> T): T = mutex.withLock {
        block(getDownloadCacheLocked(), getPlaybackCacheLocked(), getDatabaseProviderLocked())
    }

    suspend fun executeWithCacheReleaseLock(preservePlayback: Boolean = true, block: () -> Unit) {
        releaseMutex.withLock {
            isReleasing = true
            try {
                LogManager.i("CacheManager: Requesting active components to release caches...")
                // 主线程可能正在同步等待下载初始化；回调期间必须允许它取得缓存资源。
                onRequireCacheRelease?.invoke(preservePlayback)
                mutex.withLock {
                    downloadManagerHelper.get().release()
                    clearDownloadManagerHelpers()
                    releaseCaches()
                    block()
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                LogManager.e("CacheManager: Error during cache release & clearance", e)
                throw e
            } finally {
                isReleasing = false
                rebuildCaches()
            }
        }
    }

    private fun clearDownloadManagerHelpers() {
        try {
            Media3DownloadService.clearDownloadManagerHelpers()
            LogManager.i("CacheManager: Cleared Media3 DownloadManagerHelpers static cache.")
        } catch (e: Exception) {
            LogManager.e("CacheManager: Failed to clear DownloadManagerHelpers", e)
        }
    }

    private fun releaseSingleCache(name: String, cache: Cache?, attempt: Int, clearRef: () -> Unit): Boolean {
        if (cache == null) return true
        return try {
            cache.release()
            clearRef()
            true
        } catch (e: Exception) {
            LogManager.w("CacheManager: Failed to release $name (attempt $attempt/$MAX_CACHE_RELEASE_RETRIES)", e)
            false
        }
    }

    private suspend fun releaseCaches() {
        for (attempt in 1..MAX_CACHE_RELEASE_RETRIES) {
            val playbackOk = releaseSingleCache("playbackCache", playbackCache, attempt) { playbackCache = null }
            val downloadOk = releaseSingleCache("downloadCache", downloadCache, attempt) { downloadCache = null }
            if (playbackOk && downloadOk) {
                databaseProvider = null
                LogManager.i("CacheManager: All cache instances and database provider released.")
                return
            }
            if (attempt >= MAX_CACHE_RELEASE_RETRIES) {
                LogManager.e("CacheManager: Some caches failed to release after $attempt retries, forcing clearance.")
                playbackCache = null
                downloadCache = null
                databaseProvider = null
            } else {
                delay(CACHE_RELEASE_RETRY_DELAY_MS)
            }
        }
    }

    private fun rebuildCaches() {
        try {
            onCacheRebuild?.invoke()
        } catch (e: Exception) {
            LogManager.e("CacheManager: Error in onCacheRebuild callback", e)
        }
    }

    companion object {
        internal const val PRIVATE_EXPORT_DIR_NAME = "media_exported_private"
        private const val PLAYBACK_CACHE_BYTES = 100L * 1024 * 1024
        private const val DOWNLOAD_CACHE_BYTES = 900L * 1024 * 1024
        private const val MAX_CACHE_RELEASE_RETRIES = 3
        private const val CACHE_RELEASE_RETRY_DELAY_MS = 100L
    }
}
