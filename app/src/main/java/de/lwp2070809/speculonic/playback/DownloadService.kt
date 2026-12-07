package de.lwp2070809.speculonic.playback

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.core.app.NotificationCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.offline.DownloadManager
import androidx.media3.exoplayer.offline.DownloadService as Media3DownloadService
import androidx.media3.exoplayer.scheduler.PlatformScheduler
import androidx.media3.exoplayer.scheduler.Scheduler
import dagger.hilt.android.AndroidEntryPoint
import de.lwp2070809.speculonic.MainActivity
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.data.CacheManager
import de.lwp2070809.speculonic.data.DownloadManagerHelper
import de.lwp2070809.speculonic.data.DownloadTracker
import de.lwp2070809.speculonic.util.LogManager
import javax.inject.Inject

@UnstableApi
// Hilt rewrites subclass super calls; keep this constructor free of Kotlin default arguments.
abstract class BaseDownloadService(
    foregroundNotificationId: Int,
    foregroundNotificationUpdateInterval: Long,
    channelId: String?,
    @StringRes channelNameResourceId: Int,
    @StringRes channelDescriptionResourceId: Int
) : Media3DownloadService(
    foregroundNotificationId,
    foregroundNotificationUpdateInterval,
    channelId,
    channelNameResourceId,
    channelDescriptionResourceId
) {
    protected abstract val serviceLogTag: String
    abstract val downloadManagerHelper: DownloadManagerHelper
    abstract val cacheManager: CacheManager

    override fun getDownloadManager(): DownloadManager = downloadManagerHelper.getDownloadManager()

    protected open fun ensureForegroundBeforeEarlyStop(intent: Intent?) = Unit

    protected fun runStartCommandGuarded(
        intent: Intent?,
        flags: Int,
        startId: Int,
        shouldIntercept: () -> Boolean = { false }
    ): Int {
        if (cacheManager.isReleasing) {
            LogManager.w("$serviceLogTag: Cache is being released, stopping service.")
            ensureForegroundBeforeEarlyStop(intent)
            stopSelf()
            return START_NOT_STICKY
        }
        return try {
            if (shouldIntercept()) {
                ensureForegroundBeforeEarlyStop(intent)
                stopSelf()
                return START_NOT_STICKY
            }
            super.onStartCommand(intent, flags, startId)
        } catch (e: IllegalStateException) {
            val isExpectedShutdownError = e.message.isNullOrBlank() ||
                e.message?.contains("dead thread") == true ||
                e.message?.contains("while cache is being released") == true
            if (isExpectedShutdownError) {
                LogManager.e("$serviceLogTag: Caught IllegalStateException (${e.message}), stopping self.")
                ensureForegroundBeforeEarlyStop(intent)
                stopSelf()
                START_NOT_STICKY
            } else {
                throw e
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.VANILLA_ICE_CREAM)
    override fun onTimeout(startId: Int, fgsType: Int) {
        LogManager.w(
            "$serviceLogTag: Foreground service timed out (fgsType=$fgsType, startId=$startId). Stopping service gracefully."
        )
        try {
            downloadManagerHelper.getDownloadManagerOnlyIfInitialized()?.pauseDownloads()
        } catch (e: Exception) {
            LogManager.e("$serviceLogTag: Failed to pause downloads on timeout", e)
        }
        stopSelf(startId)
    }
}

@UnstableApi
@AndroidEntryPoint
class DownloadService : BaseDownloadService(
    foregroundNotificationId = FOREGROUND_NOTIFICATION_ID,
    foregroundNotificationUpdateInterval = DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
    channelId = CHANNEL_ID,
    channelNameResourceId = R.string.download_channel_name,
    channelDescriptionResourceId = R.string.download_channel_description
) {
    override val serviceLogTag = "DownloadService"

    @Inject
    override lateinit var downloadManagerHelper: DownloadManagerHelper

    @Inject
    override lateinit var cacheManager: CacheManager

    private val cancelReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == ACTION_CANCEL_ALL_DOWNLOADS) cancelAllManualDownloads()
        }
    }

    private fun cancelAllManualDownloads() {
        LogManager.i("DownloadService: User cancelled all manual downloads from notification.")
        if (cacheManager.isReleasing) return
        val manager = downloadManagerHelper.getDownloadManagerOnlyIfInitialized() ?: return

        isCancellingAll = true
        var removedCount = 0
        try {
            for (download in collectActiveDownloads(manager)) {
                if (!DownloadTracker.isSilentDownload(download) && isActiveState(download.state)) {
                    manager.removeDownload(download.request.id)
                    removedCount++
                }
            }
            if (removedCount == 0) isCancellingAll = false
        } catch (e: Exception) {
            isCancellingAll = false
            LogManager.e("DownloadService: Failed to cancel downloads in cancelReceiver", e)
        }
    }

    private val downloadListener = object : DownloadManager.Listener {
        override fun onDownloadChanged(downloadManager: DownloadManager, download: Download, finalException: Exception?) =
            syncCancellingFlagAndCheckSilent(downloadManager)

        override fun onDownloadRemoved(downloadManager: DownloadManager, download: Download) =
            syncCancellingFlagAndCheckSilent(downloadManager)

        override fun onIdle(downloadManager: DownloadManager) {
            isCancellingAll = false
        }
    }

    private fun isActiveState(state: Int): Boolean =
        state == Download.STATE_DOWNLOADING || state == Download.STATE_QUEUED || state == Download.STATE_RESTARTING

    private fun collectActiveDownloads(manager: DownloadManager): List<Download> {
        if (manager.isInitialized) return manager.currentDownloads
        return buildList {
            manager.downloadIndex.getDownloads(
                Download.STATE_DOWNLOADING,
                Download.STATE_QUEUED,
                Download.STATE_RESTARTING,
                Download.STATE_REMOVING
            ).use { cursor ->
                while (cursor.moveToNext()) add(cursor.download)
            }
        }
    }

    private fun syncCancellingFlagAndCheckSilent(downloadManager: DownloadManager) {
        val hasManualPendingOrRemoving = downloadManager.currentDownloads.any {
            !DownloadTracker.isSilentDownload(it) && (isActiveState(it.state) || it.state == Download.STATE_REMOVING)
        }
        if (!hasManualPendingOrRemoving) isCancellingAll = false
        if (isSilentOnly()) {
            LogManager.i("DownloadService: Only silent downloads active. Stopping service.")
            stopSelf()
        }
    }

    private fun isSilentOnly(): Boolean {
        if (cacheManager.isReleasing) return false
        val manager = downloadManagerHelper.getDownloadManagerOnlyIfInitialized() ?: return false
        return try {
            val activeOrRemoving = collectActiveDownloads(manager)
                .filter { isActiveState(it.state) || it.state == Download.STATE_REMOVING }
            activeOrRemoving.isNotEmpty() && activeOrRemoving.all(DownloadTracker::isSilentDownload)
        } catch (e: Exception) {
            LogManager.e("DownloadService: Failed to get downloads", e)
            false
        }
    }

    override fun onCreate() {
        LogManager.i("DownloadService: onCreate")
        super.onCreate()
        createNotificationChannels()
        registerReceiver(cancelReceiver, IntentFilter(ACTION_CANCEL_ALL_DOWNLOADS), RECEIVER_NOT_EXPORTED)
        try {
            if (!cacheManager.isReleasing) getDownloadManager().addListener(downloadListener)
        } catch (e: Exception) {
            LogManager.w("DownloadService: Failed to attach listener in onCreate: ${e.message}")
        }
    }

    override fun ensureForegroundBeforeEarlyStop(intent: Intent?) {
        val action = intent?.action
        val isForegroundStart = intent?.getBooleanExtra(KEY_FOREGROUND, false) == true ||
            action == MEDIA3_ACTION_RESTART
        if (!isForegroundStart) return
        runCatching {
            createNotificationChannels()
            val notification = baseNotificationBuilder(R.string.caching_in_background)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .build()
            startForeground(FOREGROUND_NOTIFICATION_ID, notification)
        }.onFailure {
            LogManager.w("DownloadService: Failed to startForeground before early stop: ${it.message}")
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val action = intent?.action
        LogManager.i("DownloadService: onStartCommand action=$action flags=$flags startId=$startId")
        // 不在 onStartCommand 同步调用 checkAndStopIfSilent()，避免抢在 DownloadManager 异步处理前读取陈旧状态
        return runStartCommandGuarded(intent, flags, startId) {
            val isSilentInitRestart = intent == null ||
                action == ACTION_INIT ||
                action == MEDIA3_ACTION_RESTART
            val intercept = isSilentOnly() && isSilentInitRestart
            if (intercept) LogManager.i("DownloadService: Intercepted silent download INIT action. Stopping service.")
            intercept
        }
    }

    override fun onDestroy() {
        LogManager.i("DownloadService: onDestroy")
        isCancellingAll = false
        runCatching { downloadManagerHelper.getDownloadManagerOnlyIfInitialized()?.removeListener(downloadListener) }
            .onFailure { LogManager.w("DownloadService: Failed to remove download listener", it) }
        runCatching { unregisterReceiver(cancelReceiver) }
            .onFailure { LogManager.w("DownloadService: Failed to unregister cancel receiver", it) }
        super.onDestroy()
    }

    override fun getScheduler(): Scheduler = PlatformScheduler(this, JOB_ID)

    override fun getForegroundNotification(downloads: List<Download>, notMetRequirements: Int): Notification {
        if (isCancellingAll) return baseNotificationBuilder(R.string.cancel_downloads).build()

        if (downloads.any { isActiveState(it.state) }) {
            val clickIntent = PendingIntent.getActivity(
                this,
                0,
                Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val cancelPendingIntent = PendingIntent.getBroadcast(
                this,
                CANCEL_REQUEST_CODE,
                Intent(ACTION_CANCEL_ALL_DOWNLOADS).setPackage(packageName),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            return baseNotificationBuilder(R.string.preparing_offline_content)
                .setContentIntent(clickIntent)
                .addAction(0, getString(R.string.cancel_downloads), cancelPendingIntent)
                .build()
        }

        return baseNotificationBuilder(R.string.caching_in_background)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    private fun baseNotificationBuilder(@StringRes textRes: Int): NotificationCompat.Builder =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(textRes))
            .setSilent(true)
            .setOngoing(true)

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.download_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply { setShowBadge(false) }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        @Volatile
        var isCancellingAll = false
        private const val JOB_ID = 1001
        private const val CANCEL_REQUEST_CODE = 1002
        const val ACTION_CANCEL_ALL_DOWNLOADS = "de.lwp2070809.speculonic.ACTION_CANCEL_ALL_DOWNLOADS"
        private const val FOREGROUND_NOTIFICATION_ID = 2001
        private const val CHANNEL_ID = "speculonic_download_channel"
        private const val MEDIA3_ACTION_RESTART = "androidx.media3.exoplayer.downloadService.action.RESTART"
    }
}
