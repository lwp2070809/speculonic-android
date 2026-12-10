package de.lwp2070809.speculonic.ui.widget

import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver

/**
 * Speculonic 桌面微件广播接收器
 */
class SpeculonicMusicWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = SpeculonicMusicWidget()

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetCoverLoader.clearCache()
    }
}
