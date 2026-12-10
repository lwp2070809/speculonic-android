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
import androidx.compose.ui.unit.DpSize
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
import androidx.glance.LocalSize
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
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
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
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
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
 * 满足 Android 17 (API 37) RemoteViews 位图内存限制的多端自适应音乐控制桌面微件
 * 支持手机与平板横纵向缩放，提供零穿透的显式媒体信息点击与精准播控
 */
class SpeculonicMusicWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Responsive(RESPONSIVE_BUCKETS)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val initialPrefs = getAppWidgetState(context, PreferencesGlanceStateDefinition, id)
        // 若进程曾被强杀导致持久化的播放标志位残留为 true，在首次渲染前自愈修正为暂停态
        if ((initialPrefs[WidgetStateKeys.KEY_IS_PLAYING] ?: false) && !PlaybackService.isServiceActive) {
            updateAppWidgetState(context, id) { it[WidgetStateKeys.KEY_IS_PLAYING] = false }
        }
        val initialArtworkUri = initialPrefs[WidgetStateKeys.KEY_ARTWORK_URI] ?: ""
        val initialSongId = initialPrefs[WidgetStateKeys.KEY_SONG_ID] ?: ""

        if (initialSongId.isNotEmpty() || initialArtworkUri.isNotEmpty()) {
            WidgetCoverLoader.loadCover(
                context = context,
                uriString = initialArtworkUri,
                songId = initialSongId,
                targetDp = WidgetStateKeys.COVER_PRELOAD_DP
            )
        }

        // 在 provideContent 之外单次解析动态色值，避免响应式多尺寸组合重复构造 ColorScheme
        val daySurfaceHighest = dynamicLightColorScheme(context).surfaceContainerHighest
        val nightSurfaceHighest = dynamicDarkColorScheme(context).surfaceContainerHighest

        provideContent {
            WidgetGlanceBody(
                context = context,
                daySurfaceHighest = daySurfaceHighest,
                nightSurfaceHighest = nightSurfaceHighest
            )
        }
    }

    @Composable
    private fun WidgetGlanceBody(
        context: Context,
        daySurfaceHighest: Color,
        nightSurfaceHighest: Color
    ) {
        val currentPrefs = currentState<Preferences>()
        val isTrackAvailable = currentPrefs[WidgetStateKeys.KEY_HAS_TRACK] ?: false
        val title = currentPrefs[WidgetStateKeys.KEY_TITLE] ?: ""
        val artist = currentPrefs[WidgetStateKeys.KEY_ARTIST] ?: ""
        val album = currentPrefs[WidgetStateKeys.KEY_ALBUM] ?: ""
        val isPlaying = (currentPrefs[WidgetStateKeys.KEY_IS_PLAYING] ?: false) && PlaybackService.isServiceActive
        val currentSongId = currentPrefs[WidgetStateKeys.KEY_SONG_ID] ?: ""
        val currentArtworkUri = currentPrefs[WidgetStateKeys.KEY_ARTWORK_URI] ?: ""
        val backgroundAlpha =
            currentPrefs[WidgetStateKeys.KEY_BACKGROUND_ALPHA] ?: WidgetStateKeys.DEFAULT_BACKGROUND_ALPHA
        val layoutSpec = resolveLayoutSpec(LocalSize.current)

        // 纯内存 O(1) 瞬时查询，杜绝 Compose 组合期间的阻塞 IO 与外部状态变异
        val currentCoverBitmap = WidgetCoverLoader.getCoverFromCache(currentSongId, currentArtworkUri)
        val containerColor = ColorProvider(
            day = daySurfaceHighest.copy(alpha = backgroundAlpha),
            night = nightSurfaceHighest.copy(alpha = backgroundAlpha)
        )

        GlanceTheme {
            // 遵循官方规范直接使用 actionStartActivity，杜绝经过广播 Trampoline 转发产生串线与延迟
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
                    .padding(
                        horizontal = layoutSpec.horizontalPaddingDp.dp,
                        vertical = layoutSpec.verticalPaddingDp.dp
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (!isTrackAvailable) {
                    EmptyWidgetContent(context, layoutSpec, cardClickAction)
                } else {
                    TrackWidgetContent(
                        optimizedCover = currentCoverBitmap,
                        title = title,
                        artist = artist,
                        album = album,
                        isPlaying = isPlaying,
                        spec = layoutSpec,
                        onCardClick = cardClickAction
                    )
                }
            }
        }
    }

    @Composable
    private fun TrackWidgetContent(
        optimizedCover: Bitmap?,
        title: String,
        artist: String,
        album: String,
        isPlaying: Boolean,
        spec: WidgetLayoutSpec,
        onCardClick: Action
    ) {
        val subtitle = if (spec.includeAlbumInSubtitle) {
            listOf(artist, album).filter(String::isNotEmpty).joinToString(" • ")
        } else {
            artist
        }

        WidgetAdaptiveScaffold(
            optimizedCover = optimizedCover,
            spec = spec,
            onCardClick = onCardClick,
            infoContent = { modifier ->
                if (spec.mode == WidgetLayoutMode.TALL_WIDE_CARD) {
                    TallWideTextBlock(title = title, artist = artist, album = album, spec = spec, modifier = modifier)
                } else {
                    val maxLines = if (spec.mode == WidgetLayoutMode.TALL_COMPACT_CARD) 2 else 1
                    TrackTextBlock(
                        title = title,
                        subtitle = subtitle,
                        spec = spec,
                        maxTitleLines = maxLines,
                        maxSubtitleLines = maxLines,
                        modifier = modifier
                    )
                }
            },
            controlsContent = {
                WidgetControlsRow(isPlaying = isPlaying, spec = spec)
            }
        )
    }

    @Composable
    private fun EmptyWidgetContent(context: Context, spec: WidgetLayoutSpec, onCardClick: Action) {
        val maxLines = if (spec.mode == WidgetLayoutMode.TALL_COMPACT_CARD) 3 else 2
        WidgetAdaptiveScaffold(
            optimizedCover = null,
            spec = spec,
            onCardClick = onCardClick,
            infoContent = { modifier ->
                Column(
                    modifier = modifier,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = context.getString(R.string.widget_no_playing),
                        maxLines = maxLines,
                        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = spec.titleSizeSp.sp)
                    )
                }
            },
            controlsContent = {
                WidgetControlButton(
                    iconRes = R.drawable.ic_symbol_play_arrow,
                    contentDescription = R.string.widget_action_play,
                    onClick = playbackAction(WidgetActionParams.ACTION_PLAY_PAUSE),
                    tintColor = GlanceTheme.colors.primary,
                    buttonSizeDp = spec.playButtonSizeDp,
                    iconPaddingDp = spec.iconPaddingDp
                )
            }
        )
    }

    @Composable
    private fun WidgetAdaptiveScaffold(
        optimizedCover: Bitmap?,
        spec: WidgetLayoutSpec,
        onCardClick: Action,
        infoContent: @Composable (GlanceModifier) -> Unit,
        controlsContent: @Composable () -> Unit
    ) {
        when (spec.mode) {
            WidgetLayoutMode.HORIZONTAL_BAR -> HorizontalBarLayout(
                optimizedCover = optimizedCover,
                spec = spec,
                onCardClick = onCardClick,
                infoContent = infoContent,
                controlsContent = controlsContent
            )
            WidgetLayoutMode.TWO_TIER_COMPACT -> TwoTierLayout(
                optimizedCover = optimizedCover,
                spec = spec,
                onCardClick = onCardClick,
                infoContent = infoContent,
                controlsContent = controlsContent
            )
            WidgetLayoutMode.TALL_COMPACT_CARD -> TallCompactLayout(
                optimizedCover = optimizedCover,
                spec = spec,
                onCardClick = onCardClick,
                infoContent = infoContent,
                controlsContent = controlsContent
            )
            WidgetLayoutMode.TALL_WIDE_CARD -> TallWideLayout(
                optimizedCover = optimizedCover,
                spec = spec,
                onCardClick = onCardClick,
                infoContent = infoContent,
                controlsContent = controlsContent
            )
        }
    }

    @Composable
    private fun HorizontalBarLayout(
        optimizedCover: Bitmap?,
        spec: WidgetLayoutSpec,
        onCardClick: Action,
        infoContent: @Composable (GlanceModifier) -> Unit,
        controlsContent: @Composable () -> Unit
    ) {
        Row(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 左侧媒体信息区显式绑定 onCardClick，直接消费点击事件，彻底根除点击标题误触切歌的穿透 Bug
            Row(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxHeight()
                    .clickable(onCardClick),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WidgetCoverArt(
                    optimizedCover = optimizedCover,
                    sizeDp = spec.coverSizeDp,
                    cornerRadiusDp = spec.coverCornerRadiusDp
                )
                Spacer(modifier = GlanceModifier.width(spec.coverGapDp.dp))
                infoContent(GlanceModifier.defaultWeight().fillMaxHeight())
            }

            Spacer(modifier = GlanceModifier.width(8.dp))

            controlsContent()
        }
    }

    @Composable
    private fun TwoTierLayout(
        optimizedCover: Bitmap?,
        spec: WidgetLayoutSpec,
        onCardClick: Action,
        infoContent: @Composable (GlanceModifier) -> Unit,
        controlsContent: @Composable () -> Unit
    ) {
        Row(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = GlanceModifier
                    .size(spec.coverSizeDp.dp)
                    .clickable(onCardClick)
            ) {
                WidgetCoverArt(
                    optimizedCover = optimizedCover,
                    sizeDp = spec.coverSizeDp,
                    cornerRadiusDp = spec.coverCornerRadiusDp
                )
            }
            Spacer(modifier = GlanceModifier.width(spec.coverGapDp.dp))
            Column(
                modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                infoContent(GlanceModifier.fillMaxWidth().clickable(onCardClick))
                Spacer(modifier = GlanceModifier.height(4.dp))
                controlsContent()
            }
        }
    }

    @Composable
    private fun TallCompactLayout(
        optimizedCover: Bitmap?,
        spec: WidgetLayoutSpec,
        onCardClick: Action,
        infoContent: @Composable (GlanceModifier) -> Unit,
        controlsContent: @Composable () -> Unit
    ) {
        Column(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxWidth()
                    .clickable(onCardClick),
                verticalAlignment = Alignment.CenterVertically
            ) {
                WidgetCoverArt(
                    optimizedCover = optimizedCover,
                    sizeDp = spec.coverSizeDp,
                    cornerRadiusDp = spec.coverCornerRadiusDp
                )
                Spacer(modifier = GlanceModifier.width(spec.coverGapDp.dp))
                infoContent(GlanceModifier.defaultWeight().fillMaxHeight())
            }
            Spacer(modifier = GlanceModifier.height(8.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically
            ) {
                controlsContent()
            }
        }
    }

    @Composable
    private fun TallWideLayout(
        optimizedCover: Bitmap?,
        spec: WidgetLayoutSpec,
        onCardClick: Action,
        infoContent: @Composable (GlanceModifier) -> Unit,
        controlsContent: @Composable () -> Unit
    ) {
        Row(
            modifier = GlanceModifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = GlanceModifier
                    .size(spec.coverSizeDp.dp)
                    .clickable(onCardClick)
            ) {
                WidgetCoverArt(
                    optimizedCover = optimizedCover,
                    sizeDp = spec.coverSizeDp,
                    cornerRadiusDp = spec.coverCornerRadiusDp
                )
            }
            Spacer(modifier = GlanceModifier.width(spec.coverGapDp.dp))
            Column(
                modifier = GlanceModifier.defaultWeight().fillMaxHeight(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                infoContent(GlanceModifier.fillMaxWidth().clickable(onCardClick))
                Spacer(modifier = GlanceModifier.height(8.dp))
                controlsContent()
            }
        }
    }

    @Composable
    private fun TallWideTextBlock(
        title: String,
        artist: String,
        album: String,
        spec: WidgetLayoutSpec,
        modifier: GlanceModifier = GlanceModifier
    ) {
        Column(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title.ifEmpty { "..." },
                maxLines = 2,
                style = TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontWeight = FontWeight.Bold,
                    fontSize = spec.titleSizeSp.sp
                )
            )
            if (artist.isNotEmpty()) {
                Spacer(modifier = GlanceModifier.height(2.dp))
                Text(
                    text = artist,
                    maxLines = 1,
                    style = TextStyle(color = GlanceTheme.colors.secondary, fontSize = spec.subtitleSizeSp.sp)
                )
            }
            if (album.isNotEmpty()) {
                Text(
                    text = album,
                    maxLines = 1,
                    style = TextStyle(
                        color = GlanceTheme.colors.onSurfaceVariant,
                        fontSize = (spec.subtitleSizeSp - 1).sp
                    )
                )
            }
        }
    }

    @Composable
    private fun TrackTextBlock(
        title: String,
        subtitle: String,
        spec: WidgetLayoutSpec,
        maxTitleLines: Int,
        maxSubtitleLines: Int,
        modifier: GlanceModifier = GlanceModifier
    ) {
        Column(
            modifier = modifier,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title.ifEmpty { "..." },
                maxLines = maxTitleLines,
                style = TextStyle(
                    color = GlanceTheme.colors.primary,
                    fontWeight = FontWeight.Bold,
                    fontSize = spec.titleSizeSp.sp
                )
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    maxLines = maxSubtitleLines,
                    style = TextStyle(color = GlanceTheme.colors.secondary, fontSize = spec.subtitleSizeSp.sp)
                )
            }
        }
    }

    @Composable
    private fun WidgetControlsRow(
        isPlaying: Boolean,
        spec: WidgetLayoutSpec
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (spec.showPrevious) {
                WidgetControlButton(
                    iconRes = R.drawable.ic_symbol_skip_previous,
                    contentDescription = R.string.widget_action_previous,
                    onClick = playbackAction(WidgetActionParams.ACTION_PREVIOUS),
                    buttonSizeDp = spec.buttonSizeDp,
                    iconPaddingDp = spec.iconPaddingDp
                )
                Spacer(modifier = GlanceModifier.width(spec.buttonSpacingDp.dp))
            }
            WidgetControlButton(
                iconRes = if (isPlaying) R.drawable.ic_symbol_pause else R.drawable.ic_symbol_play_arrow,
                contentDescription = if (isPlaying) R.string.widget_action_pause else R.string.widget_action_play,
                onClick = playbackAction(WidgetActionParams.ACTION_PLAY_PAUSE),
                tintColor = GlanceTheme.colors.primary,
                buttonSizeDp = spec.playButtonSizeDp,
                iconPaddingDp = spec.iconPaddingDp
            )
            Spacer(modifier = GlanceModifier.width(spec.buttonSpacingDp.dp))
            WidgetControlButton(
                iconRes = R.drawable.ic_symbol_skip_next,
                contentDescription = R.string.widget_action_next,
                onClick = playbackAction(WidgetActionParams.ACTION_NEXT),
                buttonSizeDp = spec.buttonSizeDp,
                iconPaddingDp = spec.iconPaddingDp
            )
        }
    }

    @Composable
    private fun WidgetCoverArt(
        optimizedCover: Bitmap?,
        sizeDp: Int,
        cornerRadiusDp: Int = 8,
        placeholderIconDp: Int = sizeDp / 2
    ) {
        if (optimizedCover != null) {
            Image(
                provider = ImageProvider(optimizedCover),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = GlanceModifier.size(sizeDp.dp).cornerRadius(cornerRadiusDp.dp)
            )
        } else {
            Box(
                modifier = GlanceModifier
                    .size(sizeDp.dp)
                    .background(GlanceTheme.colors.surfaceVariant)
                    .cornerRadius(cornerRadiusDp.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    provider = ImageProvider(R.drawable.ic_symbol_music_note),
                    contentDescription = null,
                    colorFilter = ColorFilter.tint(GlanceTheme.colors.onSurfaceVariant),
                    modifier = GlanceModifier.size(placeholderIconDp.dp)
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
        buttonSizeDp: Int = 36,
        iconPaddingDp: Int = 6
    ) {
        val context = LocalContext.current
        // 设置可点击外层尺寸并注入无障碍语义，内部 padding 提供视觉留白与舒适触摸热区
        Image(
            provider = ImageProvider(iconRes),
            contentDescription = context.getString(contentDescription),
            colorFilter = ColorFilter.tint(tintColor),
            modifier = GlanceModifier
                .size(buttonSizeDp.dp)
                .cornerRadius((buttonSizeDp / 2).dp)
                .clickable(onClick)
                .padding(iconPaddingDp.dp)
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

    private enum class WidgetLayoutMode {
        HORIZONTAL_BAR,
        TWO_TIER_COMPACT,
        TALL_COMPACT_CARD,
        TALL_WIDE_CARD
    }

    private data class WidgetLayoutSpec(
        val mode: WidgetLayoutMode,
        val horizontalPaddingDp: Int,
        val verticalPaddingDp: Int,
        val coverSizeDp: Int,
        val coverCornerRadiusDp: Int,
        val coverGapDp: Int,
        val titleSizeSp: Int,
        val subtitleSizeSp: Int,
        val buttonSizeDp: Int,
        val playButtonSizeDp: Int,
        val iconPaddingDp: Int,
        val buttonSpacingDp: Int,
        val showPrevious: Boolean,
        val includeAlbumInSubtitle: Boolean
    )

    private fun resolveLayoutSpec(size: DpSize): WidgetLayoutSpec = when {
        size.height >= TALL_LAYOUT_MIN_HEIGHT_DP.dp -> when {
            size.width >= WIDE_LAYOUT_MIN_WIDTH_DP.dp -> TABLET_TALL_WIDE_SPEC
            size.width >= EXPANDED_LAYOUT_MIN_WIDTH_DP.dp -> TALL_WIDE_SPEC
            else -> TALL_COMPACT_SPEC
        }
        size.height >= TABLET_ROW_MIN_HEIGHT_DP.dp -> when {
            size.width >= WIDE_LAYOUT_MIN_WIDTH_DP.dp -> TABLET_WIDE_SPEC
            size.width >= EXPANDED_LAYOUT_MIN_WIDTH_DP.dp -> TWO_TIER_EXPANDED_SPEC
            else -> TWO_TIER_COMPACT_SPEC
        }
        size.width >= EXPANDED_LAYOUT_MIN_WIDTH_DP.dp -> PHONE_EXPANDED_SPEC
        else -> PHONE_COMPACT_SPEC
    }

    companion object {
        private const val EXPANDED_LAYOUT_MIN_WIDTH_DP = 270
        private const val TABLET_ROW_MIN_HEIGHT_DP = 96
        private const val WIDE_LAYOUT_MIN_WIDTH_DP = 400
        private const val TALL_LAYOUT_MIN_HEIGHT_DP = 180

        val RESPONSIVE_BUCKETS = setOf(
            DpSize(180.dp, 56.dp),
            DpSize(270.dp, 56.dp),
            DpSize(180.dp, 96.dp),
            DpSize(270.dp, 96.dp),
            DpSize(400.dp, 96.dp),
            DpSize(180.dp, 180.dp),
            DpSize(270.dp, 180.dp),
            DpSize(400.dp, 180.dp)
        )

        private val PHONE_COMPACT_SPEC = WidgetLayoutSpec(
            mode = WidgetLayoutMode.HORIZONTAL_BAR,
            horizontalPaddingDp = 8,
            verticalPaddingDp = 6,
            coverSizeDp = 44,
            coverCornerRadiusDp = 8,
            coverGapDp = 8,
            titleSizeSp = 14,
            subtitleSizeSp = 12,
            buttonSizeDp = 36,
            playButtonSizeDp = 36,
            iconPaddingDp = 6,
            buttonSpacingDp = 2,
            showPrevious = false,
            includeAlbumInSubtitle = false
        )

        private val PHONE_EXPANDED_SPEC = WidgetLayoutSpec(
            mode = WidgetLayoutMode.HORIZONTAL_BAR,
            horizontalPaddingDp = 10,
            verticalPaddingDp = 6,
            coverSizeDp = 44,
            coverCornerRadiusDp = 8,
            coverGapDp = 10,
            titleSizeSp = 14,
            subtitleSizeSp = 12,
            buttonSizeDp = 36,
            playButtonSizeDp = 36,
            iconPaddingDp = 6,
            buttonSpacingDp = 4,
            showPrevious = true,
            includeAlbumInSubtitle = true
        )

        private val TWO_TIER_COMPACT_SPEC = WidgetLayoutSpec(
            mode = WidgetLayoutMode.TWO_TIER_COMPACT,
            horizontalPaddingDp = 10,
            verticalPaddingDp = 8,
            coverSizeDp = 60,
            coverCornerRadiusDp = 12,
            coverGapDp = 10,
            titleSizeSp = 14,
            subtitleSizeSp = 12,
            buttonSizeDp = 34,
            playButtonSizeDp = 34,
            iconPaddingDp = 5,
            buttonSpacingDp = 6,
            showPrevious = false,
            includeAlbumInSubtitle = false
        )

        private val TWO_TIER_EXPANDED_SPEC = WidgetLayoutSpec(
            mode = WidgetLayoutMode.TWO_TIER_COMPACT,
            horizontalPaddingDp = 12,
            verticalPaddingDp = 8,
            coverSizeDp = 72,
            coverCornerRadiusDp = 12,
            coverGapDp = 12,
            titleSizeSp = 14,
            subtitleSizeSp = 12,
            buttonSizeDp = 34,
            playButtonSizeDp = 36,
            iconPaddingDp = 5,
            buttonSpacingDp = 8,
            showPrevious = true,
            includeAlbumInSubtitle = true
        )

        private val TABLET_WIDE_SPEC = WidgetLayoutSpec(
            mode = WidgetLayoutMode.HORIZONTAL_BAR,
            horizontalPaddingDp = 16,
            verticalPaddingDp = 10,
            coverSizeDp = 76,
            coverCornerRadiusDp = 14,
            coverGapDp = 14,
            titleSizeSp = 16,
            subtitleSizeSp = 13,
            buttonSizeDp = 42,
            playButtonSizeDp = 44,
            iconPaddingDp = 7,
            buttonSpacingDp = 6,
            showPrevious = true,
            includeAlbumInSubtitle = true
        )

        private val TALL_COMPACT_SPEC = WidgetLayoutSpec(
            mode = WidgetLayoutMode.TALL_COMPACT_CARD,
            horizontalPaddingDp = 14,
            verticalPaddingDp = 14,
            coverSizeDp = 72,
            coverCornerRadiusDp = 14,
            coverGapDp = 10,
            titleSizeSp = 15,
            subtitleSizeSp = 12,
            buttonSizeDp = 42,
            playButtonSizeDp = 46,
            iconPaddingDp = 7,
            buttonSpacingDp = 8,
            showPrevious = true,
            includeAlbumInSubtitle = true
        )

        private val TALL_WIDE_SPEC = WidgetLayoutSpec(
            mode = WidgetLayoutMode.TALL_WIDE_CARD,
            horizontalPaddingDp = 14,
            verticalPaddingDp = 14,
            coverSizeDp = 104,
            coverCornerRadiusDp = 14,
            coverGapDp = 12,
            titleSizeSp = 16,
            subtitleSizeSp = 12,
            buttonSizeDp = 36,
            playButtonSizeDp = 40,
            iconPaddingDp = 6,
            buttonSpacingDp = 4,
            showPrevious = true,
            includeAlbumInSubtitle = true
        )

        private val TABLET_TALL_WIDE_SPEC = WidgetLayoutSpec(
            mode = WidgetLayoutMode.TALL_WIDE_CARD,
            horizontalPaddingDp = 18,
            verticalPaddingDp = 14,
            coverSizeDp = 144,
            coverCornerRadiusDp = 16,
            coverGapDp = 18,
            titleSizeSp = 17,
            subtitleSizeSp = 13,
            buttonSizeDp = 44,
            playButtonSizeDp = 48,
            iconPaddingDp = 7,
            buttonSpacingDp = 10,
            showPrevious = true,
            includeAlbumInSubtitle = true
        )
    }
}
