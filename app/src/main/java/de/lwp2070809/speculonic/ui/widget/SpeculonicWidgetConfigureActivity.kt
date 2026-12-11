package de.lwp2070809.speculonic.ui.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal class WidgetConfigureViewModel(
    private val savedStateHandle: SavedStateHandle
) : ViewModel() {

    val alpha: StateFlow<Float> = savedStateHandle.getStateFlow(
        KEY_ALPHA,
        WidgetStateKeys.DEFAULT_BACKGROUND_ALPHA
    )

    private var hasLoadedInitialAlpha: Boolean
        get() = savedStateHandle[KEY_LOADED] ?: false
        set(value) {
            savedStateHandle[KEY_LOADED] = value
        }

    fun updateAlpha(value: Float) {
        hasLoadedInitialAlpha = true
        savedStateHandle[KEY_ALPHA] = value
    }

    fun ensureInitialAlphaLoaded(loader: suspend () -> Float) {
        if (hasLoadedInitialAlpha) return
        viewModelScope.launch {
            val loaded = loader()
            if (!hasLoadedInitialAlpha) {
                savedStateHandle[KEY_ALPHA] = loaded
                hasLoadedInitialAlpha = true
            }
        }
    }

    private companion object {
        const val KEY_ALPHA = "widget_configure_alpha"
        const val KEY_LOADED = "widget_configure_loaded"
    }
}

/**
 * 桌面微件配置与长按重配置 Activity，提供卡片透明度调节与实时预览
 */
class SpeculonicWidgetConfigureActivity : ComponentActivity() {

    private var appWidgetId = AppWidgetManager.INVALID_APPWIDGET_ID
    private val viewModel: WidgetConfigureViewModel by viewModels()

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        // 默认设置为 CANCELED，用户中途退出时不保存无效配置
        val cancelResult = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        setResult(Activity.RESULT_CANCELED, cancelResult)

        viewModel.ensureInitialAlphaLoaded { loadInitialWidgetAlpha() }

        setContent {
            SpeculonicTheme {
                WidgetConfigureScreen()
            }
        }
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun WidgetConfigureScreen() {
        val alpha by viewModel.alpha.collectAsStateWithLifecycle()
        val scope = rememberCoroutineScope()

        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.widget_settings_title),
                            fontWeight = FontWeight.Bold
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = { finish() }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = stringResource(R.string.cd_back)
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            },
            containerColor = MaterialTheme.colorScheme.surface
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .consumeWindowInsets(innerPadding),
                contentAlignment = Alignment.TopCenter
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxSize()
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(24.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.widget_preview),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        WidgetPreviewBox(alpha = alpha)

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            text = stringResource(R.string.widget_opacity),
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = stringResource(R.string.widget_opacity_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = "${(alpha * 100).roundToInt()}%",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }

                                Spacer(modifier = Modifier.height(16.dp))

                                val sliderState = remember {
                                    SliderState(
                                        value = alpha,
                                        trackRange = 0.10f..1.0f
                                    )
                                }
                                LaunchedEffect(alpha) {
                                    if (sliderState.value != alpha) sliderState.value = alpha
                                }
                                Slider(
                                    state = sliderState,
                                    onValueChange = {
                                        viewModel.updateAlpha(it)
                                        sliderState.value = it
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Button(
                        onClick = { scope.launch { saveWidgetConfig(alpha) } },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(26.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.action_save),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }

    private fun resolveGlanceId(): GlanceId? =
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) null else GlanceAppWidgetManager(this).getGlanceIdBy(appWidgetId)

    private suspend fun loadInitialWidgetAlpha(): Float = try {
        val glanceId = resolveGlanceId() ?: return WidgetStateKeys.DEFAULT_BACKGROUND_ALPHA
        val prefs = withContext(Dispatchers.IO) {
            getAppWidgetState(this@SpeculonicWidgetConfigureActivity, PreferencesGlanceStateDefinition, glanceId)
        }
        prefs[WidgetStateKeys.KEY_BACKGROUND_ALPHA] ?: WidgetStateKeys.DEFAULT_BACKGROUND_ALPHA
    } catch (e: Exception) {
        LogManager.w("Failed to read initial widget alpha: ${e.message}")
        WidgetStateKeys.DEFAULT_BACKGROUND_ALPHA
    }

    @Composable
    private fun WidgetPreviewBox(alpha: Float) {
        val widgetCornerRadius = dimensionResource(android.R.dimen.system_app_widget_background_radius)
        // 模拟桌面壁纸环境底色
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(colors = listOf(Color(0xFF2E3440), Color(0xFF4C566A), Color(0xFF3B4252)))
                ),
            contentAlignment = Alignment.Center
        ) {
            // 模拟当前微件渲染，接入与 MiniPlayer 完全一致的 MaterialTheme 配色体系
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.92f)
                    .height(64.dp)
                    .clip(RoundedCornerShape(widgetCornerRadius))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = alpha))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_symbol_music_note),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(10.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.widget_preview_title),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = stringResource(R.string.widget_preview_subtitle),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        PreviewControlIcon(R.drawable.ic_symbol_pause, MaterialTheme.colorScheme.primary, 24.dp)
                        PreviewControlIcon(R.drawable.ic_symbol_skip_next, MaterialTheme.colorScheme.onSurfaceVariant, 22.dp)
                    }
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
