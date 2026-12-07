package de.lwp2070809.speculonic.playback

import android.app.Notification
import android.content.Intent
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.Download
import androidx.media3.exoplayer.scheduler.Scheduler
import dagger.hilt.android.AndroidEntryPoint
import de.lwp2070809.speculonic.data.CacheManager
import de.lwp2070809.speculonic.data.DownloadManagerHelper
import javax.inject.Inject

@UnstableApi
@AndroidEntryPoint
class SilentDownloadService : BaseDownloadService(
    foregroundNotificationId = FOREGROUND_NOTIFICATION_ID_NONE,
    foregroundNotificationUpdateInterval = DEFAULT_FOREGROUND_NOTIFICATION_UPDATE_INTERVAL,
    channelId = null,
    channelNameResourceId = 0,
    channelDescriptionResourceId = 0
) {
    override val serviceLogTag = "SilentDownloadService"

    @Inject
    override lateinit var downloadManagerHelper: DownloadManagerHelper

    @Inject
    override lateinit var cacheManager: CacheManager

    override fun getScheduler(): Scheduler? = null // 静默下载随播放运行，无需后台 Job 调度

    override fun getForegroundNotification(downloads: List<Download>, notMetRequirements: Int): Notification {
        throw UnsupportedOperationException("SilentDownloadService should not show notifications")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int =
        runStartCommandGuarded(intent, flags, startId)
}
