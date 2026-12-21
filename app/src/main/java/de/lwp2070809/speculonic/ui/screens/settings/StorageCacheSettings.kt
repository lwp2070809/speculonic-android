package de.lwp2070809.speculonic.ui.screens.settings

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.ui.components.ConfirmDialog
import de.lwp2070809.speculonic.ui.components.SpinningIcon
import de.lwp2070809.speculonic.ui.components.TopBarState
import de.lwp2070809.speculonic.ui.screens.settings.components.BindSettingsTopBar
import de.lwp2070809.speculonic.ui.screens.settings.components.ClearCacheConfirmDialog
import de.lwp2070809.speculonic.ui.screens.settings.components.InteractiveScanningDialog
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsDropdown
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsPageColumn
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsSectionHeader
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsSwitchItem
import de.lwp2070809.speculonic.ui.screens.settings.components.StorageDashboardCard
import de.lwp2070809.speculonic.util.FormatUtils
import de.lwp2070809.speculonic.util.LogManager

@Composable
fun StorageCacheSettings(
    viewModel: StorageCacheViewModel,
    topBarState: TopBarState,
    isEffectivelyOnline: Boolean
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    BindSettingsTopBar(topBarState = topBarState, title = stringResource(R.string.storage_cache_settings))

    LaunchedEffect(Unit) { viewModel.refreshCacheSize() }

    val context = LocalContext.current
    val safPermissionPersistFailedMsg = stringResource(R.string.saf_permission_persist_failed)
    val directoryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            try {
                context.contentResolver.takePersistableUriPermission(it, takeFlags)
                viewModel.updateCacheLocation(it.toString())
            } catch (e: Exception) {
                LogManager.e("StorageCacheSettings: Failed to take persistable URI permission", e)
                Toast.makeText(
                    context,
                    safPermissionPersistFailedMsg,
                    Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    val sectionPadding = PaddingValues(
        start = SettingsConstants.PAGE_PADDING,
        end = SettingsConstants.PAGE_PADDING,
        bottom = SettingsConstants.SPACER_HEIGHT_MEDIUM
    )

    SettingsPageColumn(topPadding = 0.dp) {
        StorageDashboardCard(
            playbackBytes = uiState.playbackCacheBytes,
            coverArtBytes = uiState.coverArtCacheBytes,
            songBytes = uiState.songCacheBytes,
            totalSpaceBytes = uiState.totalSpaceBytes,
            maxCoverBytes = uiState.maxCoverCacheSize,
            isCoverOverQuota = uiState.isCoverOverQuota,
            isSafEnabled = uiState.cacheLocation.isNotEmpty(),
            playbackSizeLabel = uiState.playbackCacheSize,
            coverArtSizeLabel = uiState.coverArtCacheSize,
            songSizeLabel = uiState.songCacheSize,
            otherSizeLabel = uiState.otherCacheSize,
            onClearPlaybackClick = { viewModel.requestClearCache(CacheClearTarget.PLAYBACK) },
            onClearCoverArtClick = { viewModel.requestClearCache(CacheClearTarget.COVER_ART) },
            onClearSongsClick = { viewModel.requestClearCache(CacheClearTarget.SONGS) },
            modifier = Modifier.padding(
                start = SettingsConstants.PAGE_PADDING,
                end = SettingsConstants.PAGE_PADDING,
                top = SettingsConstants.PAGE_PADDING
            )
        )

        Spacer(modifier = Modifier.height(SettingsConstants.SPACER_HEIGHT_EXTRA_LARGE))
        SettingsSectionHeader(stringResource(R.string.playback_cache), padding = sectionPadding)

        val cacheSizes = listOf(
            256L * 1024 * 1024 to "256 MB",
            512L * 1024 * 1024 to "512 MB",
            1024L * 1024 * 1024 to "1 GB",
            2048L * 1024 * 1024 to "2 GB",
            5L * 1024 * 1024 * 1024 to stringResource(R.string.unlimited)
        )
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = SettingsConstants.SPACER_HEIGHT_MEDIUM)) {
            SettingsDropdown(
                label = stringResource(R.string.max_cover_cache),
                selectedOption = uiState.maxCoverCacheSize,
                options = cacheSizes,
                onOptionSelected = viewModel::updateMaxCoverCacheSize,
                fallbackLabel = "${uiState.maxCoverCacheSize / (1024 * 1024)} MB",
                modifier = Modifier.padding(horizontal = SettingsConstants.PAGE_PADDING)
            )
            Text(
                text = stringResource(R.string.cover_cache_restart_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                modifier = Modifier.padding(horizontal = SettingsConstants.PAGE_PADDING + 4.dp, vertical = 6.dp)
            )
        }

        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            supportingContent = { Text(stringResource(R.string.used_space, uiState.internalCacheSize)) },
            trailingContent = {
                TextButton(
                    onClick = { viewModel.requestClearCache(CacheClearTarget.ALL) },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text(stringResource(R.string.clear)) }
            }
        ) { Text(stringResource(R.string.clear_internal_cache)) }

        HorizontalDivider(modifier = Modifier.padding(vertical = SettingsConstants.SPACER_HEIGHT_MEDIUM))
        SettingsSectionHeader(stringResource(R.string.persistent_storage), padding = sectionPadding)

        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            supportingContent = {
                Text(
                    text = if (uiState.cacheLocation.isEmpty()) {
                        stringResource(R.string.not_configured)
                    } else {
                        FormatUtils.simplifySafUri(uiState.cacheLocation)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            },
            trailingContent = {
                Row {
                    if (uiState.cacheLocation.isNotEmpty()) {
                        IconButton(onClick = { viewModel.updateCacheLocation("") }) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = stringResource(R.string.reset),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    IconButton(onClick = { directoryLauncher.launch(null) }) {
                        Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.configure_saf))
                    }
                }
            }
        ) { Text(stringResource(R.string.persistent_storage_saf)) }

        SettingsSwitchItem(
            title = stringResource(R.string.silent_cache),
            description = stringResource(R.string.silent_cache_description),
            checked = uiState.silentCacheEnabled,
            onCheckedChange = viewModel::updateSilentCacheEnabled
        )

        HorizontalDivider(modifier = Modifier.padding(vertical = SettingsConstants.SPACER_HEIGHT_MEDIUM))
        SettingsSectionHeader(stringResource(R.string.maintenance_tools), padding = sectionPadding)

        if (uiState.cacheLocation.isNotEmpty()) {
            MaintenanceActionItem(
                title = stringResource(R.string.scan_local_files),
                description = stringResource(R.string.external_usage, uiState.externalCacheSize),
                icon = rememberVectorPainter(Icons.Default.Search),
                isRunning = uiState.isScanning,
                progressText = uiState.syncProgress?.let { "$it (${uiState.syncPercentage ?: 0}%)" },
                progressFraction = (uiState.syncPercentage ?: 0) / 100f,
                enabled = !uiState.isScanning,
                onClick = viewModel::scanLocalFiles
            )
        }

        MaintenanceActionItem(
            title = stringResource(R.string.verify_cache),
            description = stringResource(R.string.verify_description),
            icon = painterResource(R.drawable.ic_symbol_sync),
            isRunning = uiState.isInteractiveScanning,
            progressText = uiState.interactiveScanStatus.takeIf { it.isNotBlank() }
                ?.let { "$it (${uiState.interactiveScanProgress}%)" },
            progressFraction = uiState.interactiveScanProgress / 100f,
            enabled = !uiState.isInteractiveScanning && isEffectivelyOnline,
            dimmed = !isEffectivelyOnline,
            onClick = viewModel::requestSyncWithServer
        )
    }

    uiState.pendingClearCacheTarget?.let { target ->
        ClearCacheConfirmDialog(target = target, onConfirm = viewModel::confirmClearCache, onDismiss = viewModel::cancelClearCache)
    }

    if (uiState.showSilentCacheConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.silent_cache_warning_title),
            message = stringResource(R.string.silent_cache_warning_message),
            isDestructive = true,
            onConfirm = viewModel::confirmDisableSilentCache,
            onDismiss = viewModel::cancelDisableSilentCache
        )
    }

    if (uiState.showMobileSyncConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.mobile_data_warning),
            message = stringResource(R.string.mobile_verify_confirm),
            confirmText = stringResource(R.string.verify_anyway),
            onConfirm = viewModel::syncWithServer,
            onDismiss = viewModel::cancelMobileSync
        )
    }

    if (uiState.isInteractiveScanning) {
        InteractiveScanningDialog(progress = uiState.interactiveScanProgress, statusText = uiState.interactiveScanStatus)
    }

    uiState.storageError?.let { error ->
        val titleRes = if (error.source == StorageErrorSource.SCAN) R.string.scan_local_files else R.string.verify_cache
        ConfirmDialog(
            title = stringResource(titleRes),
            message = error.message,
            confirmText = stringResource(if (error.showConfigureSafAction) R.string.configure_saf else R.string.close),
            dismissText = if (error.showConfigureSafAction) stringResource(R.string.cancel) else null,
            onConfirm = {
                viewModel.dismissInconsistencyDialog()
                if (error.showConfigureSafAction) directoryLauncher.launch(null)
            },
            onDismiss = viewModel::dismissInconsistencyDialog
        )
    }

    if (uiState.showInconsistencyDialog) {
        InconsistencyDialog(
            inconsistentItems = uiState.inconsistentItems,
            isResolving = uiState.isResolving,
            resolutionMessage = uiState.resolutionMessage,
            onDismissRequest = viewModel::dismissInconsistencyDialog,
            onResolve = viewModel::resolveInconsistencies
        )
    }

    if (uiState.safetyGuardConfirmations.isNotEmpty()) {
        ConfirmDialog(
            title = stringResource(R.string.safety_guard_title),
            message = uiState.safetyGuardMessage ?: stringResource(R.string.safety_guard_message),
            onConfirm = viewModel::confirmSafetyGuard,
            onDismiss = viewModel::cancelSafetyGuard
        )
    }
}

@Composable
private fun MaintenanceActionItem(
    title: String,
    description: String,
    icon: Painter,
    isRunning: Boolean,
    progressText: String?,
    progressFraction: Float,
    enabled: Boolean,
    dimmed: Boolean = false,
    onClick: () -> Unit
) {
    ListItem(
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        supportingContent = {
            Column {
                Text(description)
                if (isRunning && progressText != null) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = progressText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        },
        leadingContent = {
            if (isRunning) SpinningIcon() else Icon(painter = icon, contentDescription = null)
        },
        trailingContent = if (isRunning) {
            {
                CircularProgressIndicator(
                    progress = { progressFraction },
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp
                )
            }
        } else {
            null
        },
        modifier = Modifier
            .alpha(if (dimmed) 0.38f else 1.0f)
            .clickable(enabled = enabled, onClick = onClick)
    ) { Text(title) }
}
