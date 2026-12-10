package de.lwp2070809.speculonic

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.SingletonImageLoader
import dagger.hilt.android.AndroidEntryPoint
import de.lwp2070809.speculonic.data.ThemeMode
import de.lwp2070809.speculonic.playback.DownloadController
import de.lwp2070809.speculonic.playback.DownloadService
import de.lwp2070809.speculonic.playback.PlaybackService
import de.lwp2070809.speculonic.ui.MainScreen
import de.lwp2070809.speculonic.ui.MainViewModel
import de.lwp2070809.speculonic.ui.components.ConfirmDialog
import de.lwp2070809.speculonic.ui.components.UpdateChangelogDialog
import de.lwp2070809.speculonic.ui.theme.SpeculonicTheme
import de.lwp2070809.speculonic.util.LogManager
import de.lwp2070809.speculonic.util.LogTag
import de.lwp2070809.speculonic.util.NetworkUtils

@AndroidEntryPoint
class MainActivity : AppCompatActivity() {

    private val mainViewModel: MainViewModel by viewModels()

    private var showNowPlayingTrigger by mutableStateOf(false)
    private var showCancelDownloadsDialogTrigger by mutableStateOf(false)

    @SuppressLint("UnsafeOptInUsageError")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (AppCompatDelegate.getApplicationLocales().toLanguageTags() == "zh") {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags("zh-Hans"))
        }
        handleIntent(intent)
        enableEdgeToEdge()
        setContent {
            SpeculonicRootContent()
        }
    }

    @Composable
    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun SpeculonicRootContent() {
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current

        val playbackState by mainViewModel.playbackState.collectAsStateWithLifecycle()
        val networkStatus by mainViewModel.networkStatus.collectAsStateWithLifecycle()
        val serverUrlState by mainViewModel.serverUrl.collectAsStateWithLifecycle()
        val themeMode by mainViewModel.themeMode.collectAsStateWithLifecycle()
        val colorMode by mainViewModel.colorMode.collectAsStateWithLifecycle()
        val offlineMode by mainViewModel.offlineMode.collectAsStateWithLifecycle()
        val isEffectivelyOnline by mainViewModel.isEffectivelyOnline.collectAsStateWithLifecycle()
        val isStreamingAllowed by mainViewModel.isStreamingAllowed.collectAsStateWithLifecycle()
        val savedSeedColorLight by mainViewModel.savedSeedColorLight.collectAsStateWithLifecycle()
        val savedSeedColorDark by mainViewModel.savedSeedColorDark.collectAsStateWithLifecycle()
        val activeSeedColor by mainViewModel.activeSeedColor.collectAsStateWithLifecycle()
        val hasEvaluatedColor by mainViewModel.hasEvaluatedColor.collectAsStateWithLifecycle()
        val updateResult by mainViewModel.updateAvailableResult.collectAsStateWithLifecycle()

        var permissionRationaleDialog by remember { mutableStateOf<Triple<String, String, () -> Unit>?>(null) }
        var permissionSettingsDialog by remember { mutableStateOf<Pair<String, String>?>(null) }
        var showCancelDownloadsDialog by remember { mutableStateOf(false) }

        PermissionLaunchers(
            serverUrlState = serverUrlState.orEmpty(),
            onShowRationale = { title, msg, onRetry -> permissionRationaleDialog = Triple(title, msg, onRetry) },
            onShowSettings = { title, msg -> permissionSettingsDialog = title to msg }
        )

        LaunchedEffect(showCancelDownloadsDialogTrigger) {
            if (showCancelDownloadsDialogTrigger) {
                showCancelDownloadsDialog = true
                showCancelDownloadsDialogTrigger = false
            }
        }

        LaunchedEffect(mainViewModel) {
            mainViewModel.toastMessageRes.collect { resId ->
                Toast.makeText(context.applicationContext, resId, Toast.LENGTH_SHORT).show()
            }
        }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                when (event) {
                    Lifecycle.Event.ON_RESUME -> mainViewModel.onAppVisibilityChanged(true)
                    Lifecycle.Event.ON_PAUSE -> mainViewModel.onAppVisibilityChanged(false)
                    else -> Unit
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }

        val hasCurrentSong by remember { computedStateOf { playbackState.currentSongId.isNotEmpty() } }

        val darkTheme = when (themeMode) {
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
            ThemeMode.SYSTEM -> isSystemInDarkTheme()
        }
        val seedColor = if (hasEvaluatedColor) {
            activeSeedColor
        } else {
            val cached = if (darkTheme) savedSeedColorDark else savedSeedColorLight
            cached?.let { Color(it) }
        }

        SpeculonicTheme(darkTheme = darkTheme, seedColor = seedColor) {
            val currentSurfaceColor = MaterialTheme.colorScheme.surface.toArgb()

            LaunchedEffect(playbackState.artworkUri, hasCurrentSong, colorMode, darkTheme) {
                mainViewModel.evaluateSeedColor(
                    artworkUri = playbackState.artworkUri,
                    hasCurrentSong = hasCurrentSong,
                    colorMode = colorMode,
                    darkTheme = darkTheme,
                    fallbackSurfaceColor = currentSurfaceColor,
                    imageLoader = SingletonImageLoader.get(context)
                )
            }

            PermissionAndDownloadDialogs(
                permissionRationaleDialog = permissionRationaleDialog,
                onDismissRationale = { permissionRationaleDialog = null },
                permissionSettingsDialog = permissionSettingsDialog,
                onDismissSettings = { permissionSettingsDialog = null },
                onOpenAppSettings = { openAppSettings() },
                showCancelDownloadsDialog = showCancelDownloadsDialog,
                onDismissCancelDownloads = { showCancelDownloadsDialog = false },
                onConfirmCancelDownloads = {
                    showCancelDownloadsDialog = false
                    context.sendBroadcast(
                        Intent(DownloadService.ACTION_CANCEL_ALL_DOWNLOADS).setPackage(context.packageName)
                    )
                }
            )

            MainScreen(
                mainViewModel = mainViewModel,
                isOnline = networkStatus.isOnline,
                isEffectivelyOnline = isEffectivelyOnline,
                isStreamingAllowed = isStreamingAllowed,
                initialShowNowPlaying = showNowPlayingTrigger,
                onNowPlayingShown = { showNowPlayingTrigger = false },
                offlineMode = offlineMode,
                onToggleOfflineMode = { mainViewModel.toggleOfflineMode() }
            )

            updateResult?.let { result ->
                UpdateChangelogDialog(
                    version = result.version,
                    onUpdateNow = { mainViewModel.openUpdateBrowser(result.url) },
                    onDismiss = { mainViewModel.dismissUpdateDialog() }
                )
            }
        }
    }

    @Composable
    private fun rememberPermissionRequestLauncher(
        permission: String,
        @StringRes titleRes: Int,
        @StringRes rationaleRes: Int,
        @StringRes settingsGuideRes: Int,
        onShowRationale: (String, String, () -> Unit) -> Unit,
        onShowSettings: (String, String) -> Unit,
        onResult: (Boolean) -> Unit = {}
    ): ActivityResultLauncher<String> {
        var launcherRef: ActivityResultLauncher<String>? = null
        val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { isGranted ->
            onResult(isGranted)
            if (!isGranted) {
                if (shouldShowRequestPermissionRationale(permission)) {
                    onShowRationale(getString(titleRes), getString(rationaleRes)) { launcherRef?.launch(permission) }
                } else {
                    onShowSettings(getString(titleRes), getString(settingsGuideRes))
                }
            }
        }
        launcherRef = launcher
        return launcher
    }

    @Composable
    private fun PermissionLaunchers(
        serverUrlState: String,
        onShowRationale: (String, String, () -> Unit) -> Unit,
        onShowSettings: (String, String) -> Unit
    ) {
        val context = LocalContext.current
        val notificationPermissionLauncher = rememberPermissionRequestLauncher(
            permission = Manifest.permission.POST_NOTIFICATIONS,
            titleRes = R.string.permission_notification_title,
            rationaleRes = R.string.permission_notification_rationale,
            settingsGuideRes = R.string.permission_notification_settings_guide,
            onShowRationale = onShowRationale,
            onShowSettings = onShowSettings
        )

        LaunchedEffect(Unit) {
            DownloadController.permissionRequests.collect {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (Build.VERSION.SDK_INT >= LOCAL_NETWORK_MIN_SDK) {
            val localNetworkPermissionLauncher = rememberPermissionRequestLauncher(
                permission = Manifest.permission.ACCESS_LOCAL_NETWORK,
                titleRes = R.string.permission_local_network_title,
                rationaleRes = R.string.permission_local_network_rationale,
                settingsGuideRes = R.string.permission_local_network_settings_guide,
                onShowRationale = onShowRationale,
                onShowSettings = onShowSettings,
                onResult = { LogManager.i(LogTag.APP, "MainActivity: Local network permission granted = $it") }
            )

            LaunchedEffect(serverUrlState) {
                if (serverUrlState.isNotBlank() && NetworkUtils.isLocalNetworkAddress(serverUrlState)) {
                    val granted = context.checkSelfPermission(Manifest.permission.ACCESS_LOCAL_NETWORK) ==
                        PackageManager.PERMISSION_GRANTED
                    if (!granted) localNetworkPermissionLauncher.launch(Manifest.permission.ACCESS_LOCAL_NETWORK)
                }
            }
        }
    }

    @Composable
    private fun PermissionAndDownloadDialogs(
        permissionRationaleDialog: Triple<String, String, () -> Unit>?,
        onDismissRationale: () -> Unit,
        permissionSettingsDialog: Pair<String, String>?,
        onDismissSettings: () -> Unit,
        onOpenAppSettings: () -> Unit,
        showCancelDownloadsDialog: Boolean,
        onDismissCancelDownloads: () -> Unit,
        onConfirmCancelDownloads: () -> Unit
    ) {
        permissionRationaleDialog?.let { (title, message, onRetry) ->
            ConfirmDialog(
                title = title,
                message = message,
                confirmText = stringResource(R.string.action_grant),
                onConfirm = {
                    onDismissRationale()
                    onRetry()
                },
                onDismiss = onDismissRationale
            )
        }

        permissionSettingsDialog?.let { (title, message) ->
            ConfirmDialog(
                title = title,
                message = message,
                confirmText = stringResource(R.string.action_go_to_settings),
                onConfirm = {
                    onDismissSettings()
                    onOpenAppSettings()
                },
                onDismiss = onDismissSettings
            )
        }

        if (showCancelDownloadsDialog) {
            ConfirmDialog(
                title = stringResource(R.string.confirm_cancel_all_downloads_title),
                message = stringResource(R.string.confirm_cancel_all_downloads_message),
                onConfirm = onConfirmCancelDownloads,
                onDismiss = onDismissCancelDownloads
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        when (intent?.action) {
            PlaybackService.ACTION_SHOW_PLAYER -> showNowPlayingTrigger = true
            ACTION_ASK_CANCEL_DOWNLOADS -> showCancelDownloadsDialogTrigger = true
        }
    }

    private companion object {
        const val LOCAL_NETWORK_MIN_SDK = 37
        const val ACTION_ASK_CANCEL_DOWNLOADS = "de.lwp2070809.speculonic.ACTION_ASK_CANCEL_DOWNLOADS"
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

internal fun Context.openAppSettings() {
    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", packageName, null)
        if (findActivity() == null) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    startActivity(intent)
}
