package de.lwp2070809.speculonic.data

import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import de.lwp2070809.speculonic.data.db.entities.SongCleanupTarget
import de.lwp2070809.speculonic.util.LogManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 全库同步确认删歌后的物理缓存清理。
 * 仅清理应用私有导出目录及其伴生歌词和 Media3 内部缓存区块，
 * 绝不在服务端元数据同步时删除用户外部 SAF 目录中的文件。
 */
@OptIn(UnstableApi::class)
@Singleton
class CacheCleanupHelper @Inject constructor(
    private val cacheManager: CacheManager,
    private val downloadManagerHelper: DownloadManagerHelper,
    private val downloadTracker: DownloadTracker
) {

    suspend fun purgeRemovedSongs(targets: List<SongCleanupTarget>) {
        if (targets.isEmpty()) return

        val managerRemovalIds = withContext(Dispatchers.IO) {
            val downloadCache = runCatching { cacheManager.acquireDownloadCache() }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()
            val playbackCache = runCatching { cacheManager.acquirePlaybackCache() }
                .onFailure { if (it is CancellationException) throw it }
                .getOrNull()

            val downloadIds = downloadTracker.allDownloadsFlow.value.mapTo(HashSet()) { it.task.request.id }
            val privateDirCanonicalPath = runCatching { cacheManager.privateExportDir().canonicalPath }.getOrNull()
            var removedPrivateFiles = 0
            val activeIds = mutableListOf<String>()

            targets.forEach { target ->
                if (
                    cacheManager.deletePrivateAudioWithLrc(
                        uriString = target.localUri,
                        logTag = "CacheCleanupHelper",
                        restrictToPrivateDir = true,
                        privateDirCanonicalPath = privateDirCanonicalPath
                    )
                ) {
                    removedPrivateFiles++
                }
                if (!cacheManager.isReleasing) {
                    if (target.id in downloadIds) activeIds.add(target.id)
                    runCatching { downloadCache?.removeResource(target.id) }
                    runCatching { playbackCache?.let { PlaybackBuffer.remove(it, target.id) } }
                }
            }

            if (removedPrivateFiles > 0) {
                LogManager.i("CacheCleanupHelper: Purged $removedPrivateFiles private file(s) across ${targets.size} removed songs")
            }
            activeIds
        }

        if (managerRemovalIds.isNotEmpty() && !cacheManager.isReleasing) {
            val downloadManager = runCatching { downloadManagerHelper.getDownloadManagerSuspend() }.getOrNull()
            if (downloadManager != null) {
                withContext(Dispatchers.Main.immediate) {
                    managerRemovalIds.forEach { songId -> runCatching { downloadManager.removeDownload(songId) } }
                }
            }
        }
    }
}
