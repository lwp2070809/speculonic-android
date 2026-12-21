package de.lwp2070809.speculonic.ui.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.SizeF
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
import androidx.glance.appwidget.GlanceAppWidgetManager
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
 * 手机仅支持 1×3 / 1×4 单行横条，平板仅支持 1×2 / 1×3 布局，并确保播放控件在紧凑高度与大字体下不被裁剪
 */
class SpeculonicMusicWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        SpeculonicWidgetUpdater.syncWidgetStateInSession(context, id)

        // 在 provideContent 之外单次解析动态色值与维护活跃会话期位图缓存，避免响应式尺寸桶重复查询与构造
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
                glanceId = id,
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
        glanceId: GlanceId,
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
        val backgroundAlpha =
            currentPrefs[WidgetStateKeys.KEY_BACKGROUND_ALPHA] ?: WidgetStateKeys.DEFAULT_BACKGROUND_ALPHA
        val currentContext = LocalContext.current
        val currentSize = LocalSize.current
        val smallestScreenWidthDp = currentContext.resources.configuration.smallestScreenWidthDp
        val isTablet = smallestScreenWidthDp >= TABLET_SMALLEST_WIDTH_DP
        val portraitWidthDp = if (isTablet) {
            currentSize.width.value.toInt()
        } else {
            resolvePortraitWidthDp(currentContext, glanceId, currentSize.width.value.toInt())
        }
        val layoutSpec = resolveLayoutSpec(
            size = currentSize,
            isTablet = isTablet,
            smallestScreenWidthDp = smallestScreenWidthDp,
            portraitWidthDp = portraitWidthDp
        )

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
                TrackTextBlock(
                    title = title,
                    subtitle = subtitle,
                    spec = spec,
                    modifier = modifier
                )
            },
            controlsContent = {
                WidgetControlsRow(isPlaying = isPlaying, spec = spec)
            }
        )
    }

    @Composable
    private fun EmptyWidgetContent(context: Context, spec: WidgetLayoutSpec, onCardClick: Action) {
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
                        maxLines = 2,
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

            Spacer(modifier = GlanceModifier.width(6.dp))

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
                // 文本区使用 defaultWeight 先保障底部播控行完整测量，避免大字体或较矮网格将按钮挤出裁剪区
                infoContent(GlanceModifier.fillMaxWidth().defaultWeight().clickable(onCardClick))
                Spacer(modifier = GlanceModifier.height(4.dp))
                controlsContent()
            }
        }
    }

    @Composable
    private fun TrackTextBlock(
        title: String,
        subtitle: String,
        spec: WidgetLayoutSpec,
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
                    fontSize = spec.titleSizeSp.sp
                )
            )
            if (subtitle.isNotEmpty()) {
                Text(
                    text = subtitle,
                    maxLines = 1,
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

    internal enum class WidgetLayoutMode {
        HORIZONTAL_BAR,
        TWO_TIER_COMPACT
    }

    internal data class WidgetLayoutSpec(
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

    companion object {
        private const val TABLET_SMALLEST_WIDTH_DP = 600
        private const val DEFAULT_PHONE_SCREEN_WIDTH_DP = 412
        private const val PHONE_EXPANDED_WIDTH_RATIO = 0.70f
        private const val EXPANDED_LAYOUT_MIN_WIDTH_DP = 270
        private const val PHONE_WIDE_LAYOUT_MIN_WIDTH_DP = 340
        private const val COMPACT_ROW_MAX_HEIGHT_DP = 72
        private const val TABLET_ROW_MIN_HEIGHT_DP = 96
        private const val WIDE_LAYOUT_MIN_WIDTH_DP = 400

        private const val MIN_COVER_DP = 48
        private const val MIN_COMPACT_COVER_DP = 36
        private const val PHONE_MAX_COVER_DP = 76
        private const val TABLET_MAX_COVER_DP = 88
        private const val MIN_HORIZONTAL_TEXT_WIDTH_DP = 56
        private const val MIN_TWO_TIER_RIGHT_WIDTH_DP = 84
        private const val HORIZONTAL_CONTROLS_SPACER_DP = 6
        private const val MIN_COVER_RADIUS_DP = 10
        private const val MAX_COVER_RADIUS_DP = 18
        private const val COVER_RADIUS_DIVISOR = 4
        private const val VERTICAL_PADDING_COMPACT_DP = 4
        private const val VERTICAL_PADDING_REGULAR_DP = 6
        private const val HORIZONTAL_PADDING_COMPACT_DP = 8
        private const val HORIZONTAL_PADDING_EXPANDED_DP = 10
        private const val HORIZONTAL_PADDING_WIDE_DP = 12
        private const val COVER_GAP_COMPACT_DP = 6
        private const val COVER_GAP_EXPANDED_DP = 8
        private const val COVER_GAP_TWO_TIER_DP = 10
        private const val COVER_GAP_WIDE_DP = 14
        private const val TITLE_SIZE_COMPACT_SP = 14
        private const val TITLE_SIZE_EXPANDED_SP = 15
        private const val TITLE_SIZE_WIDE_SP = 17
        private const val SUBTITLE_SIZE_REGULAR_SP = 12
        private const val SUBTITLE_SIZE_LARGE_SP = 13
        private const val SUBTITLE_SIZE_WIDE_SP = 14
        private const val BUTTON_SIZE_COMPACT_DP = 34
        private const val BUTTON_SIZE_REGULAR_DP = 36
        private const val BUTTON_SIZE_WIDE_DP = 44
        private const val PLAY_BUTTON_SIZE_COMPACT_DP = 36
        private const val PLAY_BUTTON_SIZE_REGULAR_DP = 40
        private const val PLAY_BUTTON_SIZE_WIDE_DP = 48
        private const val ICON_PADDING_COMPACT_DP = 5
        private const val ICON_PADDING_REGULAR_DP = 6
        private const val ICON_PADDING_WIDE_DP = 7
        private const val BUTTON_SPACING_COMPACT_DP = 2
        private const val BUTTON_SPACING_REGULAR_DP = 4
        private const val BUTTON_SPACING_WIDE_DP = 8

        private enum class LayoutTier(
            val titleSizeSp: Int,
            val subtitleSizeSp: Int,
            val buttonSizeDp: Int,
            val playButtonSizeDp: Int,
            val iconPaddingDp: Int
        ) {
            COMPACT(
                titleSizeSp = TITLE_SIZE_COMPACT_SP,
                subtitleSizeSp = SUBTITLE_SIZE_REGULAR_SP,
                buttonSizeDp = BUTTON_SIZE_COMPACT_DP,
                playButtonSizeDp = PLAY_BUTTON_SIZE_COMPACT_DP,
                iconPaddingDp = ICON_PADDING_COMPACT_DP
            ),
            REGULAR(
                titleSizeSp = TITLE_SIZE_EXPANDED_SP,
                subtitleSizeSp = SUBTITLE_SIZE_LARGE_SP,
                buttonSizeDp = BUTTON_SIZE_REGULAR_DP,
                playButtonSizeDp = PLAY_BUTTON_SIZE_REGULAR_DP,
                iconPaddingDp = ICON_PADDING_REGULAR_DP
            ),
            TABLET_WIDE(
                titleSizeSp = TITLE_SIZE_WIDE_SP,
                subtitleSizeSp = SUBTITLE_SIZE_WIDE_SP,
                buttonSizeDp = BUTTON_SIZE_WIDE_DP,
                playButtonSizeDp = PLAY_BUTTON_SIZE_WIDE_DP,
                iconPaddingDp = ICON_PADDING_WIDE_DP
            )
        }

        internal fun resolveLayoutSpec(
            size: DpSize,
            isTablet: Boolean,
            smallestScreenWidthDp: Int = DEFAULT_PHONE_SCREEN_WIDTH_DP,
            portraitWidthDp: Int = size.width.value.toInt()
        ): WidgetLayoutSpec {
            val widthDp = size.width.value.toInt()
            val heightDp = size.height.value.toInt()
            val isTwoTier = isTablet && heightDp >= TABLET_ROW_MIN_HEIGHT_DP && widthDp < WIDE_LAYOUT_MIN_WIDTH_DP
            val isTabletWide = isTablet && widthDp >= WIDE_LAYOUT_MIN_WIDTH_DP
            val showExpandedControls = shouldShowExpandedControls(
                isTablet = isTablet,
                widthDp = widthDp,
                portraitWidthDp = portraitWidthDp,
                smallestScreenWidthDp = smallestScreenWidthDp
            )
            val isWidePhone = isWidePhoneLayout(isTablet, showExpandedControls, widthDp, heightDp)

            val verticalPaddingDp = if (heightDp < COMPACT_ROW_MAX_HEIGHT_DP) {
                VERTICAL_PADDING_COMPACT_DP
            } else {
                VERTICAL_PADDING_REGULAR_DP
            }
            val availableHeightDp = (heightDp - verticalPaddingDp * 2).coerceAtLeast(MIN_COMPACT_COVER_DP)
            val tier = resolveTier(isTabletWide, isTwoTier, isWidePhone, availableHeightDp)
            val horizontalPaddingDp = resolveHorizontalPadding(isTabletWide, showExpandedControls || isTwoTier)
            val coverGapDp = resolveCoverGap(isTabletWide, isTwoTier || isWidePhone, showExpandedControls)
            val buttonSpacingDp = resolveButtonSpacing(isTabletWide || isTwoTier, isWidePhone)
            val coverSizeDp = resolveCoverSize(
                widthDp = widthDp,
                availableHeightDp = availableHeightDp,
                isTablet = isTablet,
                isTwoTier = isTwoTier,
                horizontalPaddingDp = horizontalPaddingDp,
                coverGapDp = coverGapDp,
                controlsWidthDp = computeControlsWidth(tier, buttonSpacingDp, showExpandedControls)
            )
            val coverCornerRadiusDp = (coverSizeDp / COVER_RADIUS_DIVISOR)
                .coerceIn(MIN_COVER_RADIUS_DP, MAX_COVER_RADIUS_DP)
            val subtitleSizeSp = if (isTwoTier && !showExpandedControls) SUBTITLE_SIZE_REGULAR_SP else tier.subtitleSizeSp

            return WidgetLayoutSpec(
                mode = if (isTwoTier) WidgetLayoutMode.TWO_TIER_COMPACT else WidgetLayoutMode.HORIZONTAL_BAR,
                horizontalPaddingDp = horizontalPaddingDp,
                verticalPaddingDp = verticalPaddingDp,
                coverSizeDp = coverSizeDp,
                coverCornerRadiusDp = coverCornerRadiusDp,
                coverGapDp = coverGapDp,
                titleSizeSp = tier.titleSizeSp,
                subtitleSizeSp = subtitleSizeSp,
                buttonSizeDp = tier.buttonSizeDp,
                playButtonSizeDp = tier.playButtonSizeDp,
                iconPaddingDp = tier.iconPaddingDp,
                buttonSpacingDp = buttonSpacingDp,
                showPrevious = showExpandedControls,
                includeAlbumInSubtitle = showExpandedControls
            )
        }

        private fun shouldShowExpandedControls(
            isTablet: Boolean,
            widthDp: Int,
            portraitWidthDp: Int,
            smallestScreenWidthDp: Int
        ): Boolean = when {
            isTablet -> widthDp >= EXPANDED_LAYOUT_MIN_WIDTH_DP
            smallestScreenWidthDp <= 0 -> portraitWidthDp >= EXPANDED_LAYOUT_MIN_WIDTH_DP
            else -> portraitWidthDp.toFloat() / smallestScreenWidthDp.toFloat() >= PHONE_EXPANDED_WIDTH_RATIO
        }

        private fun isWidePhoneLayout(
            isTablet: Boolean,
            showExpandedControls: Boolean,
            widthDp: Int,
            heightDp: Int
        ): Boolean = !isTablet &&
            showExpandedControls &&
            widthDp >= PHONE_WIDE_LAYOUT_MIN_WIDTH_DP &&
            heightDp >= COMPACT_ROW_MAX_HEIGHT_DP

        private fun resolvePortraitWidthDp(context: Context, glanceId: GlanceId, fallbackWidthDp: Int): Int = try {
            val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(glanceId)
            val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId)
            val sizes = options.getParcelableArrayList(AppWidgetManager.OPTION_APPWIDGET_SIZES, SizeF::class.java)
            sizes?.map { it.width.toInt() }?.filter { it > 0 }?.minOrNull()
                ?: options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH).takeIf { it > 0 }
                ?: fallbackWidthDp
        } catch (e: Exception) {
            LogManager.w("SpeculonicMusicWidget: Failed to read widget options width: ${e.message}")
            fallbackWidthDp
        }

        private fun resolveTier(
            isTabletWide: Boolean,
            isTwoTier: Boolean,
            isWidePhone: Boolean,
            availableHeightDp: Int
        ): LayoutTier {
            val baseTier = when {
                isTabletWide -> LayoutTier.TABLET_WIDE
                isTwoTier || isWidePhone -> LayoutTier.REGULAR
                else -> LayoutTier.COMPACT
            }
            if (isTwoTier) return baseTier
            return when {
                baseTier == LayoutTier.TABLET_WIDE && availableHeightDp < PLAY_BUTTON_SIZE_WIDE_DP ->
                    if (availableHeightDp < PLAY_BUTTON_SIZE_REGULAR_DP) LayoutTier.COMPACT else LayoutTier.REGULAR
                baseTier == LayoutTier.REGULAR && availableHeightDp < PLAY_BUTTON_SIZE_REGULAR_DP ->
                    LayoutTier.COMPACT
                else -> baseTier
            }
        }

        private fun computeControlsWidth(
            tier: LayoutTier,
            buttonSpacingDp: Int,
            showPrevious: Boolean
        ): Int {
            val sideButtons = if (showPrevious) 2 else 1
            return tier.playButtonSizeDp + tier.buttonSizeDp * sideButtons + buttonSpacingDp * sideButtons
        }

        private fun resolveCoverSize(
            widthDp: Int,
            availableHeightDp: Int,
            isTablet: Boolean,
            isTwoTier: Boolean,
            horizontalPaddingDp: Int,
            coverGapDp: Int,
            controlsWidthDp: Int
        ): Int {
            val maxCoverByHeight = availableHeightDp.coerceAtMost(
                if (isTablet) TABLET_MAX_COVER_DP else PHONE_MAX_COVER_DP
            )
            val maxCoverByWidth = if (isTwoTier) {
                widthDp - horizontalPaddingDp * 2 - coverGapDp - maxOf(controlsWidthDp, MIN_TWO_TIER_RIGHT_WIDTH_DP)
            } else {
                widthDp - horizontalPaddingDp * 2 - coverGapDp -
                    HORIZONTAL_CONTROLS_SPACER_DP - controlsWidthDp - MIN_HORIZONTAL_TEXT_WIDTH_DP
            }
            val boundedMax = maxCoverByWidth.coerceAtLeast(MIN_COMPACT_COVER_DP)
            return if (boundedMax >= MIN_COVER_DP) {
                maxCoverByHeight.coerceIn(MIN_COVER_DP, boundedMax)
            } else {
                maxCoverByHeight.coerceIn(MIN_COMPACT_COVER_DP, boundedMax)
            }
        }

        private fun resolveHorizontalPadding(isTabletWide: Boolean, isRoomy: Boolean): Int = when {
            isTabletWide -> HORIZONTAL_PADDING_WIDE_DP
            isRoomy -> HORIZONTAL_PADDING_EXPANDED_DP
            else -> HORIZONTAL_PADDING_COMPACT_DP
        }

        private fun resolveCoverGap(isTabletWide: Boolean, isMedium: Boolean, showExpanded: Boolean): Int = when {
            isTabletWide -> COVER_GAP_WIDE_DP
            isMedium -> COVER_GAP_TWO_TIER_DP
            showExpanded -> COVER_GAP_EXPANDED_DP
            else -> COVER_GAP_COMPACT_DP
        }

        private fun resolveButtonSpacing(isWideSpacing: Boolean, isRegularSpacing: Boolean): Int = when {
            isWideSpacing -> BUTTON_SPACING_WIDE_DP
            isRegularSpacing -> BUTTON_SPACING_REGULAR_DP
            else -> BUTTON_SPACING_COMPACT_DP
        }
    }
}
