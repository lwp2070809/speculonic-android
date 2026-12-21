package de.lwp2070809.speculonic.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.annotation.StringRes
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.action.Action
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider as UnitColorProvider
import de.lwp2070809.speculonic.MainActivity
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.playback.PlaybackService
import de.lwp2070809.speculonic.util.LogManager

/**
 * 固定手机 1×4 布局的音乐控制桌面微件：
 * 使用 SizeMode.Single 与固定三键横条布局，规避部分桌面缩放时遗漏尺寸回写或切换异常导致按钮消失。
 */
class SpeculonicMusicWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Single

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        SpeculonicWidgetUpdater.syncWidgetStateInSession(context, id)

        val daySurfaceHighest = dynamicLightColorScheme(context).surfaceContainerHighest
        val nightSurfaceHighest = dynamicDarkColorScheme(context).surfaceContainerHighest
        var cachedCoverKey: String? = null
        var cachedCoverBitmap: Bitmap? = null

        provideContent {
            val currentPrefs = currentState<Preferences>()
            val currentSongId = currentPrefs[WidgetStateKeys.KEY_SONG_ID] ?: ""
            val currentArtworkUri = currentPrefs[WidgetStateKeys.KEY_ARTWORK_URI] ?: ""
            val coverKey = WidgetCoverLoader.buildCacheKey(currentSongId, currentArtworkUri)
            if (coverKey != cachedCoverKey || (cachedCoverBitmap == null && coverKey.isNotEmpty())) {
                cachedCoverKey = coverKey
                cachedCoverBitmap = WidgetCoverLoader.getCoverFromCache(currentSongId, currentArtworkUri)
            }

            WidgetGlanceBody(
                context = context,
                currentPrefs = currentPrefs,
                currentCoverBitmap = cachedCoverBitmap,
                daySurfaceHighest = daySurfaceHighest,
                nightSurfaceHighest = nightSurfaceHighest
            )
        }
    }

    @Composable
    private fun WidgetGlanceBody(
        context: Context,
        currentPrefs: Preferences,
        currentCoverBitmap: Bitmap?,
        daySurfaceHighest: Color,
        nightSurfaceHighest: Color
    ) {
        val isTrackAvailable = currentPrefs[WidgetStateKeys.KEY_HAS_TRACK] ?: false
        val title = currentPrefs[WidgetStateKeys.KEY_TITLE] ?: ""
        val artist = currentPrefs[WidgetStateKeys.KEY_ARTIST] ?: ""
        val album = currentPrefs[WidgetStateKeys.KEY_ALBUM] ?: ""
        val isPlaying = (currentPrefs[WidgetStateKeys.KEY_IS_PLAYING] ?: false) && PlaybackService.isServiceActive
        val backgroundAlpha = (currentPrefs[WidgetStateKeys.KEY_BACKGROUND_ALPHA] ?: WidgetStateKeys.DEFAULT_BACKGROUND_ALPHA)
            .coerceIn(0f, 1f)

        val containerColor = ColorProvider(
            day = daySurfaceHighest.copy(alpha = backgroundAlpha),
            night = nightSurfaceHighest.copy(alpha = backgroundAlpha)
        )

        GlanceTheme {
            val openIntent = Intent(context, MainActivity::class.java).apply {
                action = if (isTrackAvailable) PlaybackService.ACTION_SHOW_PLAYER else Intent.ACTION_MAIN
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            val cardClickAction = actionStartActivity(openIntent)

            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .appWidgetBackground()
                    .background(containerColor)
                    .cornerRadius(android.R.dimen.system_app_widget_background_radius)
                    .clickable(cardClickAction)
                    .padding(horizontal = HORIZONTAL_PADDING_DP.dp, vertical = VERTICAL_PADDING_DP.dp),
                contentAlignment = Alignment.Center
            ) {
                if (!isTrackAvailable) {
                    EmptyWidgetContent(context = context, onCardClick = cardClickAction)
                } else {
                    val subtitle = listOf(artist, album).filter(String::isNotEmpty).joinToString(" • ")
                    HorizontalBarLayout(
                        optimizedCover = currentCoverBitmap,
                        onCardClick = cardClickAction,
                        infoContent = { modifier ->
                            TrackTextBlock(title = title, subtitle = subtitle, modifier = modifier)
                        },
                        controlsContent = {
                            WidgetControlsRow(isPlaying = isPlaying)
                        }
                    )
                }
            }
        }
    }

    @Composable
    private fun EmptyWidgetContent(context: Context, onCardClick: Action) {
        HorizontalBarLayout(
            optimizedCover = null,
            onCardClick = onCardClick,
            infoContent = { modifier ->
                Column(
                    modifier = modifier,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = context.getString(R.string.widget_no_playing),
                        maxLines = 2,
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = TITLE_SIZE_SP.sp)
                    )
                }
            },
            controlsContent = {
                WidgetControlButton(
                    iconRes = R.drawable.ic_symbol_play_arrow,
                    contentDescription = R.string.widget_action_play,
                    onClick = playbackAction(WidgetActionParams.ACTION_PLAY_PAUSE),
                    tintColor = GlanceTheme.colors.primary,
                    buttonSizeDp = PLAY_BUTTON_SIZE_DP
                )
            }
        )
    }

    @Composable
    private fun HorizontalBarLayout(
        optimizedCover: Bitmap?,
        onCardClick: Action,
        infoContent: @Composable (GlanceModifier) -> Unit,
        controlsContent: @Composable () -> Unit
    ) {
        Row(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左侧媒体信息区显式消费点击，避免点击标题穿透误触右侧切歌按钮
            Row(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
                    .clickable(onCardClick),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WidgetCoverArt(optimizedCover = optimizedCover)
                Spacer(modifier = GlanceModifier.width(COVER_GAP_DP.dp))
                infoContent(GlanceModifier.defaultWeight().fillMaxHeight())
            }

            Spacer(modifier = GlanceModifier.width(CONTROLS_SPACER_DP.dp))

            controlsContent()
        }
    }

    @Composable
    private fun TrackTextBlock(
        title: String,
        subtitle: String,
        modifier: GlanceModifier = GlanceModifier
    ) {
        Column(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title.ifEmpty { "..." },
                maxLines = 1,
                style = TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontWeight = FontWeight.Bold,
                    fontSize = TITLE_SIZE_SP.sp
                )
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    maxLines = 1,
                    style = TextStyle(color = GlanceTheme.colors.secondary, fontSize = SUBTITLE_SIZE_SP.sp)
                )
            }
        }
    }

    @Composable
    private fun WidgetControlsRow(isPlaying: Boolean) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            WidgetControlButton(
                iconRes = R.drawable.ic_symbol_skip_previous,
                contentDescription = R.string.widget_action_previous,
                onClick = playbackAction(WidgetActionParams.ACTION_PREVIOUS),
                buttonSizeDp = BUTTON_SIZE_DP
            )
            Spacer(modifier = GlanceModifier.width(BUTTON_SPACING_DP.dp))
            WidgetControlButton(
                iconRes = if (isPlaying) R.drawable.ic_symbol_pause else R.drawable.ic_symbol_play_arrow,
                contentDescription = if (isPlaying) R.string.widget_action_pause else R.string.widget_action_play,
                onClick = playbackAction(WidgetActionParams.ACTION_PLAY_PAUSE),
                tintColor = GlanceTheme.colors.primary,
                buttonSizeDp = PLAY_BUTTON_SIZE_DP
            )
            Spacer(modifier = GlanceModifier.width(BUTTON_SPACING_DP.dp))
            WidgetControlButton(
                iconRes = R.drawable.ic_symbol_skip_next,
                contentDescription = R.string.widget_action_next,
                onClick = playbackAction(WidgetActionParams.ACTION_NEXT),
                buttonSizeDp = BUTTON_SIZE_DP
            )
        }
    }

    @Composable
    private fun WidgetCoverArt(optimizedCover: Bitmap?) {
        if (optimizedCover != null) {
            Image(
                provider = ImageProvider(optimizedCover),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = GlanceModifier.size(COVER_SIZE_DP.dp).cornerRadius(COVER_CORNER_RADIUS_DP.dp)
            )
        } else {
            Box(
                modifier = GlanceModifier
                    .size(COVER_SIZE_DP.dp)
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(COVER_CORNER_RADIUS_DP.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_symbol_music_note),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(PLACEHOLDER_ICON_DP.dp)
                )
            }
        }
    }

    @Composable
    private fun WidgetControlButton(
        iconRes: Int,
        @StringRes contentDescription: Int,
        onClick: Action,
        tintColor: UnitColorProvider = GlanceTheme.colors.onSurfaceVariant,
        buttonSizeDp: Int = BUTTON_SIZE_DP
    ) {
        val context = LocalContext.current
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = context.getString(contentDescription),
            colorFilter = ColorFilter.tint(tintColor),
            modifier = GlanceModifier
                .size(buttonSizeDp.dp)
                .cornerRadius((buttonSizeDp / 2).dp)
                .clickable(onClick)
                .padding(ICON_PADDING_DP.dp)
        )
    }

    private fun playbackAction(name: String): Action = actionRunCallback<WidgetPlaybackAction>(
        actionParametersOf(WidgetActionParams.PARAM_ACTION_NAME to name)
    )

    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable
    ) {
        LogManager.e("SpeculonicMusicWidget: Composition error on widget #$appWidgetId", throwable)
        val fallback = RemoteViews(context.packageName, android.R.layout.simple_list_item_1).apply {
            setTextViewText(android.R.id.text1, context.getString(R.string.widget_name))
            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                appWidgetId,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setOnClickPendingIntent(android.R.id.text1, pendingIntent)
        }
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, fallback)
    }

    companion object {
        private const val HORIZONTAL_PADDING_DP = 10
        private const val VERTICAL_PADDING_DP = 6
        private const val COVER_SIZE_DP = 64
        private const val PLACEHOLDER_ICON_DP = 32
        private const val COVER_CORNER_RADIUS_DP = 14
        private const val COVER_GAP_DP = 10
        private const val CONTROLS_SPACER_DP = 6
        private const val TITLE_SIZE_SP = 15
        private const val SUBTITLE_SIZE_SP = 13
        private const val BUTTON_SIZE_DP = 36
        private const val PLAY_BUTTON_SIZE_DP = 40
        private const val ICON_PADDING_DP = 6
        private const val BUTTON_SPACING_DP = 2
    }
}
