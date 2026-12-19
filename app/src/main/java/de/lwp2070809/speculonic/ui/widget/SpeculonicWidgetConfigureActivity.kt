package de.lwp2070809.speculonic.ui.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.ui.theme.SpeculonicTheme
import de.lwp2070809.speculonic.util.LogManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal data class WidgetPreviewSnapshot(
    val title: String? = null,
    val subtitle: String? = null,
    val coverBitmap: Bitmap? = null
)

internal class WidgetConfigureViewModel(
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    val alpha: StateFlow<Float> = savedStateHandle.getStateFlow(
        KEY_ALPHA,
        WidgetStateKeys.DEFAULT_BACKGROUND_ALPHA
    )

    private val _preview = MutableStateFlow(WidgetPreviewSnapshot())
    val preview: StateFlow<WidgetPreviewSnapshot> = _preview.asStateFlow()

    private var hasLoadedPreviewInMemory = false

    private var hasLoadedInitialState: Boolean
        get() = savedStateHandle[KEY_LOADED] ?: false
        set(value) {
            savedStateHandle[KEY_LOADED] = value
        }

    fun updateAlpha(value: Float) {
        hasLoadedInitialState = true
        savedStateHandle[KEY_ALPHA] = value
    }

    fun ensureInitialStateLoaded(appContext: Context, appWidgetId: Int) {
        if (hasLoadedPreviewInMemory) return
        hasLoadedPreviewInMemory = true
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return

        viewModelScope.launch {
            loadInitialWidgetState(appContext.applicationContext, appWidgetId)
        }
    }

    private suspend fun loadInitialWidgetState(appContext: Context, appWidgetId: Int) {
        try {
            val glanceId = GlanceAppWidgetManager(appContext).getGlanceIdBy(appWidgetId)
            val prefs = withContext(Dispatchers.IO) {
                getAppWidgetState(appContext, PreferencesGlanceStateDefinition, glanceId)
            }
            val loadedAlpha = prefs[WidgetStateKeys.KEY_BACKGROUND_ALPHA] ?: WidgetStateKeys.DEFAULT_BACKGROUND_ALPHA
            if (!hasLoadedInitialState) {
                savedStateHandle[KEY_ALPHA] = loadedAlpha
                hasLoadedInitialState = true
            }

            val hasTrack = prefs[WidgetStateKeys.KEY_HAS_TRACK] ?: false
            if (!hasTrack) {
                _preview.value = WidgetPreviewSnapshot()
                return
            }

            val songId = prefs[WidgetStateKeys.KEY_SONG_ID].orEmpty()
            val artworkUri = prefs[WidgetStateKeys.KEY_ARTWORK_URI].orEmpty()
            val artist = prefs[WidgetStateKeys.KEY_ARTIST].orEmpty()
            val album = prefs[WidgetStateKeys.KEY_ALBUM].orEmpty()
            val cachedCover = WidgetCoverLoader.getCoverFromCache(songId, artworkUri)

            _preview.value = WidgetPreviewSnapshot(
                title = prefs[WidgetStateKeys.KEY_TITLE],
                subtitle = listOf(artist, album).filter(String::isNotEmpty).joinToString(" • "),
                coverBitmap = cachedCover
            )

            if (cachedCover == null && (songId.isNotEmpty() || artworkUri.isNotEmpty())) {
                val loadedCover = WidgetCoverLoader.loadCover(appContext, artworkUri, songId)
                if (loadedCover != null) {
                    _preview.update { it.copy(coverBitmap = loadedCover) }
                }
            }
        } catch (e: Exception) {
            LogManager.w("Failed to read initial widget state: ${e.message}")
        }
    }

    private companion object {
        const val KEY_ALPHA = "widget_configure_alpha"
        const val KEY_LOADED = "widget_configure_loaded"
    }
}

/**
 * 壁纸穿透式桌面微件配置与长按重配置 Activity，在真实桌面壁纸上方实时预览透明度
 */
class SpeculonicWidgetConfigureActivity : ComponentActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private val viewModel: WidgetConfigureViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        val cancelResult = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(Activity.RESULT_CANCELED, cancelResult)

        viewModel.ensureInitialStateLoaded(applicationContext, appWidgetId)

        setContent {
            SpeculonicTheme {
                WidgetConfigureOverlay()
            }
        }
    }

    @Composable
    private fun WidgetConfigureOverlay() {
        val alphaState = viewModel.alpha.collectAsStateWithLifecycle()
        val preview by viewModel.preview.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()

        Column(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectTapGestures { finish() }
                    }
                    .statusBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth()
                        .pointerInput(Unit) {
                            detectTapGestures {}
                        }
                ) {
                    WidgetWallpaperPreviewCard(
                        alphaProvider = { alphaState.value },
                        preview = preview
                    )
                }
            }

            Surface(
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .widthIn(max = 600.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.widget_opacity),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = stringResource(R.string.widget_opacity_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        AlphaPercentLabel(alphaState = alphaState)
                    }

                    AlphaSliderControl(
                        alphaState = alphaState,
                        onAlphaChange = viewModel::updateAlpha
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        OutlinedButton(
                            onClick = { finish() },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text(text = stringResource(R.string.cancel))
                        }
                        Button(
                            onClick = { scope.launch { saveWidgetConfig(viewModel.alpha.value) } },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.action_save),
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun AlphaPercentLabel(alphaState: State<Float>) {
        Text(
            text = "${(alphaState.value * 100).roundToInt()}%",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.primary
        )
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun AlphaSliderControl(
        alphaState: State<Float>,
        onAlphaChange: (Float) -> Unit
    ) {
        val currentAlpha = alphaState.value
        val sliderState = remember {
            SliderState(
                value = currentAlpha,
                trackRange = 0.10f..1.0f
            )
        }
        LaunchedEffect(currentAlpha) {
            if (sliderState.value != currentAlpha) {
                sliderState.value = currentAlpha
            }
        }
        Slider(
            state = sliderState,
            onValueChange = {
                sliderState.value = it
                onAlphaChange(it)
            },
            modifier = Modifier.fillMaxWidth()
        )
    }

    @Composable
    private fun WidgetWallpaperPreviewCard(
        alphaProvider: () -> Float,
        preview: WidgetPreviewSnapshot
    ) {
        val widgetCornerRadius = dimensionResource(android.R.dimen.system_app_widget_background_radius)
        val displayTitle = preview.title?.takeIf { it.isNotBlank() } ?: stringResource(R.string.widget_preview_title)
        val displaySubtitle = preview.subtitle?.takeIf { it.isNotBlank() } ?: stringResource(R.string.widget_preview_subtitle)
        val coverImageBitmap = remember(preview.coverBitmap) { preview.coverBitmap?.asImageBitmap() }
        val baseContainerColor = MaterialTheme.colorScheme.surfaceContainerHighest

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(72.dp)
                .clip(RoundedCornerShape(widgetCornerRadius))
                .drawBehind { drawRect(baseContainerColor.copy(alpha = alphaProvider())) }
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (coverImageBitmap != null) {
                    Image(
                        bitmap = coverImageBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(12.dp))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_symbol_music_note),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(10.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayTitle,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = displaySubtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.secondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    PreviewControlIcon(R.drawable.ic_symbol_skip_previous, MaterialTheme.colorScheme.onSurfaceVariant, 22.dp)
                    PreviewControlIcon(R.drawable.ic_symbol_pause, MaterialTheme.colorScheme.primary, 24.dp)
                    PreviewControlIcon(R.drawable.ic_symbol_skip_next, MaterialTheme.colorScheme.onSurfaceVariant, 22.dp)
                }
            }
        }
    }

    @Composable
    private fun PreviewControlIcon(iconRes: Int, tint: Color, iconSize: Dp) {
        Box(modifier = Modifier.size(36.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
            Icon(painter = painterResource(iconRes), contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
        }
    }

    private fun resolveGlanceId(): GlanceId? =
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) null else GlanceAppWidgetManager(this).getGlanceIdBy(appWidgetId)

    private suspend fun saveWidgetConfig(selectedAlpha: Float) {
        try {
            resolveGlanceId()?.let { glanceId ->
                updateAppWidgetState(this, glanceId) { it[WidgetStateKeys.KEY_BACKGROUND_ALPHA] = selectedAlpha }
                SpeculonicMusicWidget().update(this, glanceId)
                // 补全新增微件即时数据拉取与填充，对齐官方配置 Activity 必须主动请求初始刷新的规范
                SpeculonicWidgetUpdater.enqueueUpdate(this)
            }
        } catch (e: Exception) {
            LogManager.w("Failed to save widget config: ${e.message}")
        }
        setResult(Activity.RESULT_OK, Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId))
        finish()
    }
}
