package de.lwp2070809.speculonic.ui.widget

import android.content.Context
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.components.SingletonComponent
import de.lwp2070809.speculonic.data.PreferencesManager
import de.lwp2070809.speculonic.data.db.AppDatabase
import de.lwp2070809.speculonic.domain.repository.SubsonicRepository
import de.lwp2070809.speculonic.playback.PlaybackController
import de.lwp2070809.speculonic.playback.toggleCurrentItem
import de.lwp2070809.speculonic.util.LogManager

@EntryPoint
@InstallIn(SingletonComponent::class)
interface WidgetEntryPoint {
    fun subsonicRepository(): SubsonicRepository
    fun playbackController(): PlaybackController
    fun appDatabase(): AppDatabase
    fun preferencesManager(): PreferencesManager
}

/**
 * 微件动作统一来源参数键，用于为每个 PendingIntent 生成互不相同的 Extras，杜绝系统底层 filterEquals 碰撞
 */
object WidgetActionParams {
    val PARAM_ACTION_NAME = ActionParameters.Key<String>("widget_action_name")
    const val ACTION_PLAY_PAUSE = "play_pause"
    const val ACTION_NEXT = "next"
    const val ACTION_PREVIOUS = "previous"
}

internal fun widgetEntryPoint(context: Context): WidgetEntryPoint =
    EntryPointAccessors.fromApplication(context.applicationContext, WidgetEntryPoint::class.java)

/**
 * 统一微件播控动作回调（播放/暂停、上一首、下一首），冷启动播放时自愈加载完整持久化队列
 */
class WidgetPlaybackAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val actionName = parameters[WidgetActionParams.PARAM_ACTION_NAME] ?: WidgetActionParams.ACTION_PLAY_PAUSE
        executeWidgetPlaybackAction(context, actionName)
    }
}

// 兼容升级前桌面 Launcher 持久化的旧微件 PendingIntent 类名，避免在下次刷新前点击触发 ClassNotFoundException
class WidgetPlayPauseAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        executeWidgetPlaybackAction(context, WidgetActionParams.ACTION_PLAY_PAUSE)
    }
}

class WidgetNextAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        executeWidgetPlaybackAction(context, WidgetActionParams.ACTION_NEXT)
    }
}

class WidgetPreviousAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        executeWidgetPlaybackAction(context, WidgetActionParams.ACTION_PREVIOUS)
    }
}

private suspend fun executeWidgetPlaybackAction(context: Context, actionName: String) {
    LogManager.i("SpeculonicWidgetAction: WidgetPlaybackAction triggered ($actionName)")
    val controller = widgetEntryPoint(context).playbackController()
    var needsAutoRestore = false
    controller.executeOnControllerAsync { ctrl ->
        when (actionName) {
            WidgetActionParams.ACTION_NEXT -> if (ctrl.mediaItemCount > 0) {
                ctrl.seekToNext()
                if (!ctrl.playWhenReady) ctrl.play()
            }
            WidgetActionParams.ACTION_PREVIOUS -> if (ctrl.mediaItemCount > 0) {
                ctrl.seekToPrevious()
                if (!ctrl.playWhenReady) ctrl.play()
            }
            else -> if (ctrl.mediaItemCount > 0) {
                ctrl.toggleCurrentItem()
            } else {
                needsAutoRestore = true
            }
        }
    }
    if (needsAutoRestore) controller.restoreQueueAndPlay(playWhenReady = true)
    SpeculonicWidgetUpdater.enqueueUpdate(context)
}
