package de.lwp2070809.speculonic.playback

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.DownloadService as Media3DownloadService
import dagger.hilt.android.qualifiers.ApplicationContext
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.data.DownloadTracker
import de.lwp2070809.speculonic.domain.repository.SubsonicRepository
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.playback.DownloadService as AppDownloadService
import de.lwp2070809.speculonic.util.LogManager
import de.lwp2070809.speculonic.util.LogTag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@OptIn(UnstableApi::class)
@Singleton
class DownloadController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: dagger.Lazy<SubsonicRepository>,
    private val downloadTracker: DownloadTracker,
    private val playbackController: dagger.Lazy<PlaybackController>
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val recentlyRequested = ConcurrentHashMap.newKeySet<String>()

    companion object {
        private const val RECENT_REQUEST_DEBOUNCE_MS = 2000L
        private val _permissionRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val permissionRequests = _permissionRequests

        fun requestNotificationPermission() {
            _permissionRequests.tryEmit(Unit)
        }
    }

    fun downloadSong(song: Song, isSilent: Boolean = false) {
        ensureNotificationPermissionIfNeeded(isSilent)
        val activeIds = downloadTracker.activeDownloadIds.value
        val downloadedIds = downloadTracker.downloadedSongIds.value
        if (song.id in activeIds || song.id in downloadedIds || !recentlyRequested.add(song.id)) {
            LogManager.d("DownloadController: Song ${song.title} is already active or downloaded. Skipping AddRequest.")
            return
        }
        scheduleRecentRequestClear(song.id)
        try {
            enqueueDownloadRequest(song, isSilent)
        } catch (e: Exception) {
            recentlyRequested.remove(song.id)
            LogManager.e("DownloadController: Failed to enqueue download", e)
        }
    }

    fun enqueueReplacementDownload(song: Song, isSilent: Boolean = false) {
        ensureNotificationPermissionIfNeeded(isSilent)
        enqueueDownloadRequest(song, isSilent)
        recentlyRequested.add(song.id)
        scheduleRecentRequestClear(song.id)
    }

    private fun ensureNotificationPermissionIfNeeded(isSilent: Boolean) {
        if (isSilent) return
        val hasPermission = context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasPermission) requestNotificationPermission()
    }

    private fun scheduleRecentRequestClear(songId: String) {
        scope.launch {
            delay(RECENT_REQUEST_DEBOUNCE_MS)
            recentlyRequested.remove(songId)
        }
    }

    private fun enqueueDownloadRequest(song: Song, isSilent: Boolean) {
        if (!isSilent && playbackController.get().playbackState.value.currentSongId == song.id) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(context, context.getString(R.string.download_server_limit_toast), Toast.LENGTH_LONG).show()
            }
        }

        val streamUrl = repository.get().buildDownloadUrl(song.id, song.suffix)
        val isTranscodedDownload = streamUrl.contains("format=") && !streamUrl.contains("format=raw")
        val targetFormat = if (isTranscodedDownload) streamUrl.toUri().getQueryParameter("format")?.lowercase() else null
        LogManager.i(
            LogTag.CACHE,
            "DownloadController: Enqueued download for '${song.title}' " +
                "(id=${song.id}, silent=$isSilent, transcoded=$isTranscodedDownload, format=$targetFormat)"
        )

        val dataJson = JSONObject().apply {
            put("title", song.title)
            put("artist", song.artist)
            put("isSilent", isSilent)
            put("isTranscoded", isTranscodedDownload)
            targetFormat?.let { put("targetFormat", it) }
        }
        val downloadRequest = DownloadRequest.Builder(song.id, streamUrl.toUri())
            .setCustomCacheKey(song.id)
            .setData(Util.getUtf8Bytes(dataJson.toString()))
            .build()

        val serviceClass = if (isSilent) SilentDownloadService::class.java else AppDownloadService::class.java
        try {
            Media3DownloadService.sendAddDownload(context, serviceClass, downloadRequest, false)
            LogManager.i("DownloadController: Download added via ${serviceClass.simpleName} for ${song.id}")
        } catch (e: Exception) {
            recentlyRequested.remove(song.id)
            LogManager.e("DownloadController: Failed to send AddDownload via ${serviceClass.simpleName} for ${song.id}", e)
        }
    }

    private fun setDownloadStopReason(songId: String, reason: Int, label: String) {
        try {
            Media3DownloadService.sendSetStopReason(context, AppDownloadService::class.java, songId, reason, false)
            LogManager.i("DownloadController: Sent SetStopReason=$reason ($label) for $songId")
        } catch (e: Exception) {
            LogManager.e("DownloadController: Failed to send $label intent", e)
        }
    }

    fun pauseDownload(songId: String) = setDownloadStopReason(songId, 1, "Pause")

    fun resumeDownload(songId: String) = setDownloadStopReason(songId, 0, "Resume")

    fun removeDownload(songId: String) {
        LogManager.i("DownloadController: Requesting removal of download for $songId")
        if (downloadTracker.hasDownload(songId)) {
            downloadTracker.markForFileDeletion(songId)
            cancelDownloadTaskOnly(songId)
        } else {
            scope.launch {
                LogManager.i("DownloadController: Standalone file cleanup for $songId (task was not in Media3)")
                downloadTracker.deleteExportedSongAndCache(songId)
            }
        }
    }

    fun cancelDownloadTaskOnly(songId: String) {
        try {
            Media3DownloadService.sendRemoveDownload(context, AppDownloadService::class.java, songId, false)
        } catch (e: Exception) {
            LogManager.e("DownloadController: Failed to send RemoveDownload intent", e)
        }
    }
}
