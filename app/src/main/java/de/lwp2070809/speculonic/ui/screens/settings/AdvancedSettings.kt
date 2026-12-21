package de.lwp2070809.speculonic.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.FileProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.ui.components.TopBarState
import de.lwp2070809.speculonic.ui.composition.LocalIsDualPane
import de.lwp2070809.speculonic.ui.composition.LocalMiniPlayerBottomInset
import de.lwp2070809.speculonic.ui.screens.settings.components.BindSettingsTopBar
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsDropdown
import de.lwp2070809.speculonic.util.LogLevel
import de.lwp2070809.speculonic.util.LogManager
import de.lwp2070809.speculonic.util.LogTag
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class LogLevelOption(
    val level: LogLevel,
    val easterEggEnabled: Boolean,
    val label: String
)

private val LogLevelOptions: List<LogLevelOption> = buildList {
    LogLevel.entries.forEach { add(LogLevelOption(it, false, it.name)) }
    add(LogLevelOption(LogLevel.INFO, true, LogEasterEggDecorator.OPTION_LABEL))
}

private val LogLevelDropdownOptions: List<Pair<LogLevelOption, String>> =
    LogLevelOptions.map { it to it.label }

private fun resolveLogLevelOption(level: LogLevel, easterEggEnabled: Boolean): LogLevelOption {
    if (easterEggEnabled) {
        return LogLevelOptions.first { it.easterEggEnabled }
    }
    return LogLevelOptions.first { !it.easterEggEnabled && it.level == level }
}

private fun logLevelColor(level: LogLevel, colorScheme: ColorScheme): Color = when (level) {
    LogLevel.ERROR -> colorScheme.error
    LogLevel.WARN -> colorScheme.tertiary
    LogLevel.INFO -> colorScheme.primary
    LogLevel.DEBUG -> colorScheme.onSurfaceVariant
}

private val LogLevelSaver = Saver<LogLevel?, String>(
    save = { it?.name.orEmpty() },
    restore = { name -> name.takeIf { it.isNotEmpty() }?.let { runCatching { LogLevel.valueOf(it) }.getOrNull() } }
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdvancedSettings(viewModel: GeneralSettingsViewModel, topBarState: TopBarState) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showLogViewer by rememberSaveable { mutableStateOf(false) }
    var filterLevel by rememberSaveable(stateSaver = LogLevelSaver) { mutableStateOf<LogLevel?>(null) }
    var filterTag by rememberSaveable { mutableStateOf<String?>(null) }
    val logListState = rememberLazyListState()
    val isDualPane = LocalIsDualPane.current
    val title = stringResource(R.string.advanced)

    BindSettingsTopBar(topBarState = topBarState, title = title)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(
                start = SettingsConstants.PAGE_PADDING,
                end = SettingsConstants.PAGE_PADDING,
                top = SettingsConstants.PAGE_PADDING,
                bottom = SettingsConstants.PAGE_PADDING + LocalMiniPlayerBottomInset.current
            )
    ) {
        val currentSelection = resolveLogLevelOption(uiState.logLevel, uiState.kaguyaEasterEggEnabled)
        SettingsDropdown(
            label = stringResource(R.string.log_level),
            selectedOption = currentSelection,
            options = LogLevelDropdownOptions,
            onOptionSelected = { selection ->
                viewModel.updateLogConfig(selection.level, selection.easterEggEnabled)
            }
        )

        Spacer(modifier = Modifier.height(SettingsConstants.SPACER_HEIGHT_EXTRA_LARGE))

        OutlinedButton(
            onClick = { showLogViewer = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(stringResource(R.string.view_logs))
        }
    }

    if (showLogViewer) {
        LogViewerDialog(
            isEasterEggEnabled = uiState.kaguyaEasterEggEnabled,
            isExpandedDialog = isDualPane,
            filterLevel = filterLevel,
            onFilterLevelChange = { filterLevel = it },
            filterTag = filterTag,
            onFilterTagChange = { filterTag = it },
            listState = logListState,
            onDismiss = { showLogViewer = false }
        )
    }
}

@Composable
fun LogViewerPane(
    isEasterEggEnabled: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surface,
    applySystemBarInsets: Boolean = false,
    filterLevel: LogLevel? = null,
    onFilterLevelChange: ((LogLevel?) -> Unit)? = null,
    filterTag: String? = null,
    onFilterTagChange: ((String?) -> Unit)? = null,
    listState: LazyListState = rememberLazyListState()
) {
    val logs by LogManager.logs.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val languageCode = configuration.locales[0]?.language ?: "en"
    val coroutineScope = rememberCoroutineScope()
    var localFilterLevel by rememberSaveable(stateSaver = LogLevelSaver) { mutableStateOf<LogLevel?>(null) }
    var localFilterTag by rememberSaveable { mutableStateOf<String?>(null) }
    val activeFilterLevel = if (onFilterLevelChange != null) filterLevel else localFilterLevel
    val setFilterLevel: (LogLevel?) -> Unit = onFilterLevelChange ?: { localFilterLevel = it }
    val activeFilterTag = if (onFilterTagChange != null) filterTag else localFilterTag
    val setFilterTag: (String?) -> Unit = onFilterTagChange ?: { localFilterTag = it }
    var levelMenuExpanded by remember { mutableStateOf(false) }
    var tagMenuExpanded by remember { mutableStateOf(false) }
    var moreMenuExpanded by remember { mutableStateOf(false) }

    val isSystemDark = isSystemInDarkTheme()
    val layoutDirection = LocalLayoutDirection.current
    val headerInsetsModifier = if (applySystemBarInsets) {
        Modifier.windowInsetsPadding(
            WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
        )
    } else {
        Modifier
    }
    val listSafeInsets = if (applySystemBarInsets) {
        WindowInsets.safeDrawing
            .only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
            .asPaddingValues()
    } else {
        PaddingValues(0.dp)
    }

    val wallpaperIndex = rememberSaveable(isEasterEggEnabled) {
        if (isEasterEggEnabled && LogEasterEggWallpaper.isAvailable) {
            LogEasterEggWallpaper.pickRandomIndex()
        } else {
            LogEasterEggWallpaper.UNSET_INDEX
        }
    }
    val wallpaperRes = if (isEasterEggEnabled) {
        LogEasterEggWallpaper.resolveResId(wallpaperIndex)
    } else {
        null
    }
    val hasWallpaperBackground = wallpaperRes != null
    val introTimestamp = rememberSaveable(isEasterEggEnabled) {
        if (isEasterEggEnabled) LogEasterEggDecorator.currentTimestamp() else ""
    }
    val sessionSeed = rememberSaveable(isEasterEggEnabled) {
        if (isEasterEggEnabled) LogEasterEggDecorator.nextSessionSeed() else 0L
    }
    val showEasterEggRows = isEasterEggEnabled && activeFilterLevel == null && activeFilterTag == null
    val cachedCatalog = remember(showEasterEggRows, languageCode) {
        if (showEasterEggRows) LogEasterEggDecorator.getCachedCatalog(languageCode) else EasterEggCatalog.EMPTY
    }
    val easterEggCatalog = if (cachedCatalog != null) {
        cachedCatalog
    } else {
        val appContext = context.applicationContext
        val loaded by produceState(initialValue = EasterEggCatalog.EMPTY, languageCode) {
            value = LogEasterEggDecorator.loadCatalog(appContext, languageCode)
        }
        loaded
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            LogManager.flushIfDirty()
            while (isActive) {
                delay(1000)
                LogManager.flushIfDirty()
            }
        }
    }

    val filteredLogs = remember(logs, activeFilterLevel, activeFilterTag, showEasterEggRows) {
        if (showEasterEggRows) {
            emptyList()
        } else if (activeFilterLevel == null && activeFilterTag == null) {
            logs
        } else {
            logs.filter { entry ->
                (activeFilterLevel == null || entry.level.priority >= activeFilterLevel.priority) &&
                    (activeFilterTag == null || entry.tag == activeFilterTag)
            }
        }
    }
    val decoratedRows = remember(logs, showEasterEggRows, introTimestamp, easterEggCatalog, sessionSeed) {
        if (showEasterEggRows) {
            LogEasterEggDecorator.decorateLogs(logs, introTimestamp, easterEggCatalog, sessionSeed)
        } else {
            emptyList()
        }
    }
    val colorScheme = MaterialTheme.colorScheme

    Surface(
        modifier = modifier,
        color = if (hasWallpaperBackground) Color.Transparent else containerColor
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (wallpaperRes != null) {
                LogEasterEggBackground(wallpaperRes = wallpaperRes, isSystemDark = isSystemDark)
            }

            Column(modifier = Modifier.fillMaxSize().background(Color.Transparent)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(headerInsetsModifier)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        stringResource(R.string.logs),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val levelOptions = buildList<Pair<LogLevel?, String>> {
                            add(null to stringResource(R.string.log_level_all))
                            LogLevel.entries.forEach { add(it to it.name) }
                        }
                        LogFilterMenuButton(
                            iconRes = R.drawable.ic_symbol_filter_list,
                            contentDescription = stringResource(R.string.log_level),
                            selected = activeFilterLevel,
                            options = levelOptions,
                            expanded = levelMenuExpanded,
                            onExpandedChange = { levelMenuExpanded = it },
                            onSelected = setFilterLevel
                        )

                        val tagOptions = listOf(
                            null to stringResource(R.string.log_tag_all),
                            LogTag.PLAYBACK to stringResource(R.string.log_tag_playback),
                            LogTag.NETWORK to stringResource(R.string.log_tag_network),
                            LogTag.SYNC to stringResource(R.string.log_tag_sync),
                            LogTag.CACHE to stringResource(R.string.log_tag_cache),
                            LogTag.APP to stringResource(R.string.log_tag_app)
                        )
                        LogFilterMenuButton(
                            iconRes = R.drawable.ic_symbol_dns,
                            contentDescription = stringResource(R.string.log_tag_all),
                            selected = activeFilterTag,
                            options = tagOptions,
                            expanded = tagMenuExpanded,
                            onExpandedChange = { tagMenuExpanded = it },
                            onSelected = setFilterTag
                        )

                        LogMoreActionsMenu(
                            expanded = moreMenuExpanded,
                            onExpandedChange = { moreMenuExpanded = it },
                            onShare = { shareDiagnosticLogs(context, coroutineScope) },
                            onCopy = { copyLogsToClipboard(context) },
                            onClear = { LogManager.clear() }
                        )

                        IconButton(onClick = onClose) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = stringResource(R.string.close)
                            )
                        }
                    }
                }
                HorizontalDivider()
                val rowCount = if (showEasterEggRows) decoratedRows.size else filteredLogs.size
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Transparent),
                    contentPadding = PaddingValues(
                        start = 8.dp + listSafeInsets.calculateStartPadding(layoutDirection),
                        top = 8.dp,
                        end = 8.dp + listSafeInsets.calculateEndPadding(layoutDirection),
                        bottom = 8.dp + listSafeInsets.calculateBottomPadding()
                    )
                ) {
                    items(
                        count = rowCount,
                        key = { index ->
                            if (showEasterEggRows) decoratedRows[index].key else filteredLogs[index].id
                        },
                        contentType = { "log_item" }
                    ) { index ->
                        val color: Color
                        val text: String
                        if (showEasterEggRows) {
                            val row = decoratedRows[index]
                            color = when (row) {
                                is LogDisplayRow.Decoration -> colorScheme.primary
                                is LogDisplayRow.Standard -> logLevelColor(row.entry.level, colorScheme)
                            }
                            text = LogEasterEggDecorator.formatRow(row, isEasterEggEnabled = true)
                        } else {
                            val entry = filteredLogs[index]
                            color = logLevelColor(entry.level, colorScheme)
                            text = LogEasterEggDecorator.formatEntry(entry, isEasterEggEnabled = isEasterEggEnabled)
                        }
                        Text(
                            text = text,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = color,
                            modifier = Modifier.padding(vertical = 2.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LogMoreActionsMenu(
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onShare: () -> Unit,
    onCopy: () -> Unit,
    onClear: () -> Unit
) {
    Box {
        IconButton(onClick = { onExpandedChange(true) }) {
            Icon(
                Icons.Default.MoreVert,
                contentDescription = stringResource(R.string.more_options)
            )
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { onExpandedChange(false) }
        ) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.share_logs)) },
                leadingIcon = {
                    Icon(painterResource(id = R.drawable.ic_symbol_share), contentDescription = null)
                },
                onClick = {
                    onExpandedChange(false)
                    onShare()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.content_description_copy_all)) },
                leadingIcon = {
                    Icon(painterResource(id = R.drawable.ic_symbol_content_copy), contentDescription = null)
                },
                onClick = {
                    onExpandedChange(false)
                    onCopy()
                }
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.clear_logs)) },
                leadingIcon = {
                    Icon(painterResource(id = R.drawable.ic_symbol_delete), contentDescription = null)
                },
                onClick = {
                    onExpandedChange(false)
                    onClear()
                }
            )
        }
    }
}

private fun shareDiagnosticLogs(
    context: Context,
    coroutineScope: kotlinx.coroutines.CoroutineScope
) {
    val shareLogsTitle = context.getString(R.string.share_logs)
    coroutineScope.launch(Dispatchers.IO) {
        try {
            val file = de.lwp2070809.speculonic.util.exportLogsToFile(context)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, shareLogsTitle).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            withContext(Dispatchers.Main) {
                context.startActivity(chooser)
            }
        } catch (e: Exception) {
            val errorText = context.applicationContext.getString(R.string.export_logs_failed, e.message ?: "")
            withContext(Dispatchers.Main) {
                Toast.makeText(context, errorText, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

private fun copyLogsToClipboard(context: Context) {
    val (text, isTruncated) = LogManager.getRecentLogsForClipboard()
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newPlainText("Speculonic Logs", text))
    val msgRes = if (isTruncated) R.string.logs_copied_truncated_to_clipboard else R.string.logs_copied_to_clipboard
    Toast.makeText(context, msgRes, Toast.LENGTH_SHORT).show()
}

@Composable
private fun <T> LogFilterMenuButton(
    iconRes: Int,
    contentDescription: String,
    selected: T,
    options: List<Pair<T, String>>,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    onSelected: (T) -> Unit
) {
    Box {
        IconButton(onClick = { onExpandedChange(true) }) {
            Icon(
                painterResource(id = iconRes),
                contentDescription = contentDescription,
                tint = if (selected != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { onExpandedChange(false) }) {
            options.forEach { (value, label) ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = label,
                            color = if (selected == value) MaterialTheme.colorScheme.primary else Color.Unspecified
                        )
                    },
                    onClick = {
                        onSelected(value)
                        onExpandedChange(false)
                    }
                )
            }
        }
    }
}

@Composable
fun LogViewerDialog(
    isEasterEggEnabled: Boolean,
    onDismiss: () -> Unit,
    isExpandedDialog: Boolean = false,
    filterLevel: LogLevel? = null,
    onFilterLevelChange: ((LogLevel?) -> Unit)? = null,
    filterTag: String? = null,
    onFilterTagChange: ((String?) -> Unit)? = null,
    listState: LazyListState = rememberLazyListState()
) {
    if (isExpandedDialog) {
        val windowSize = LocalWindowInfo.current.containerSize
        val density = LocalDensity.current
        val containerWidth = with(density) { windowSize.width.toDp() }
        val containerHeight = with(density) { windowSize.height.toDp() }
        val dialogHeight = containerHeight * 0.90f
        val dialogWidth = (dialogHeight * 0.54f)
            .coerceIn(340.dp, 460.dp)
            .coerceAtMost(containerWidth * 0.90f)

        Dialog(
            onDismissRequest = onDismiss,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.size(width = dialogWidth, height = dialogHeight),
                shape = MaterialTheme.shapes.extraLarge,
                tonalElevation = SettingsConstants.DIALOG_TONAL_ELEVATION
            ) {
                LogViewerPane(
                    isEasterEggEnabled = isEasterEggEnabled,
                    onClose = onDismiss,
                    applySystemBarInsets = false,
                    filterLevel = filterLevel,
                    onFilterLevelChange = onFilterLevelChange,
                    filterTag = filterTag,
                    onFilterTagChange = onFilterTagChange,
                    listState = listState,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
        return
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        val view = LocalView.current
        val isSystemDark = isSystemInDarkTheme()
        val isLightSurface = if (isEasterEggEnabled && LogEasterEggWallpaper.isAvailable) {
            !isSystemDark
        } else {
            MaterialTheme.colorScheme.surface.luminance() > 0.5f
        }

        if (!view.isInEditMode) {
            SideEffect {
                val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = isLightSurface
                controller.isAppearanceLightNavigationBars = isLightSurface
                window.isNavigationBarContrastEnforced = false
            }
        }

        LogViewerPane(
            isEasterEggEnabled = isEasterEggEnabled,
            onClose = onDismiss,
            applySystemBarInsets = true,
            filterLevel = filterLevel,
            onFilterLevelChange = onFilterLevelChange,
            filterTag = filterTag,
            onFilterTagChange = onFilterTagChange,
            listState = listState,
            modifier = Modifier.fillMaxSize()
        )
    }
}
