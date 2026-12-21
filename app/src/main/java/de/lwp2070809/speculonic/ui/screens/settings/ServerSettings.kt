package de.lwp2070809.speculonic.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.ui.components.ConfirmDialog
import de.lwp2070809.speculonic.ui.components.SpinningIcon
import de.lwp2070809.speculonic.ui.components.TopBarState
import de.lwp2070809.speculonic.ui.screens.settings.components.BindSettingsTopBar
import de.lwp2070809.speculonic.ui.screens.settings.components.DashboardItem
import de.lwp2070809.speculonic.ui.screens.settings.components.OpenSubsonicBadge
import de.lwp2070809.speculonic.ui.screens.settings.components.ServerConfigDialog
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsPageColumn
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsSectionHeader
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsSwitchItem

@Composable
fun ServerSettings(
    viewModel: ServerSyncViewModel,
    topBarState: TopBarState,
    isEffectivelyOnline: Boolean
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showEditDialog by rememberSaveable { mutableStateOf(false) }
    var showDeleteConfirm by rememberSaveable { mutableStateOf(false) }
    BindSettingsTopBar(topBarState = topBarState, title = stringResource(R.string.server))

    SettingsPageColumn {
        if (uiState.serverUrl.isBlank()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(200.dp)
                    .padding(horizontal = SettingsConstants.PAGE_PADDING)
                    .alpha(if (isEffectivelyOnline) 1.0f else 0.38f),
                contentAlignment = Alignment.Center
            ) {
                Button(onClick = { showEditDialog = true }, enabled = isEffectivelyOnline) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.width(SettingsConstants.SPACER_HEIGHT_MEDIUM))
                    Text(stringResource(R.string.setup_server))
                }
            }
        } else {
            Card(
                modifier = Modifier.fillMaxWidth().padding(horizontal = SettingsConstants.PAGE_PADDING),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(R.drawable.ic_symbol_dns),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                        Spacer(modifier = Modifier.width(16.dp))
                        Column {
                            Text(
                                text = uiState.serverUrl,
                                style = MaterialTheme.typography.titleMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = uiState.username,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.alpha(if (isEffectivelyOnline) 1.0f else 0.38f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(onClick = { showEditDialog = true }, enabled = isEffectivelyOnline) {
                            Icon(Icons.Default.Edit, contentDescription = stringResource(R.string.cd_edit))
                        }
                        IconButton(onClick = { showDeleteConfirm = true }, enabled = isEffectivelyOnline) {
                            Icon(
                                Icons.Default.Delete,
                                contentDescription = stringResource(R.string.delete),
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            SettingsSectionHeader(
                text = stringResource(R.string.server_dashboard_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Card(modifier = Modifier.fillMaxWidth().padding(horizontal = SettingsConstants.PAGE_PADDING)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    val caps = uiState.serverCapabilities
                    val unknown = stringResource(R.string.unknown_val)
                    val dividerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

                    DashboardItem(
                        icon = painterResource(R.drawable.ic_symbol_storage),
                        label = stringResource(R.string.server_type),
                        value = caps?.type ?: unknown
                    )
                    HorizontalDivider(color = dividerColor)
                    DashboardItem(
                        icon = rememberVectorPainter(Icons.Default.Info),
                        label = stringResource(R.string.server_version),
                        value = caps?.serverVersion ?: unknown
                    )
                    HorizontalDivider(color = dividerColor)
                    DashboardItem(
                        icon = painterResource(R.drawable.ic_symbol_code),
                        label = stringResource(R.string.subsonic_api_version),
                        value = caps?.subsonicApiVersion ?: unknown
                    )
                    HorizontalDivider(color = dividerColor)
                    DashboardItem(
                        icon = painterResource(R.drawable.ic_symbol_done_all),
                        label = stringResource(R.string.opensubsonic_support),
                        trailingContent = { OpenSubsonicBadge(supported = caps?.isOpenSubsonic == true) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            SettingsSectionHeader(
                text = stringResource(R.string.metadata_sync),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            SettingsSwitchItem(
                title = stringResource(R.string.background_sync),
                description = stringResource(R.string.background_sync_description),
                checked = uiState.backgroundSyncEnabled,
                onCheckedChange = viewModel::updateBackgroundSyncEnabled
            )

            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                supportingContent = { Text(stringResource(R.string.force_full_sync_description)) },
                trailingContent = {
                    IconButton(
                        onClick = viewModel::requestForceSync,
                        enabled = !uiState.isSyncing && isEffectivelyOnline
                    ) {
                        if (uiState.isSyncing) {
                            SpinningIcon(contentDescription = stringResource(R.string.force_full_sync))
                        } else {
                            Icon(
                                painter = painterResource(R.drawable.ic_symbol_sync),
                                contentDescription = stringResource(R.string.force_full_sync)
                            )
                        }
                    }
                },
                modifier = Modifier.alpha(if (isEffectivelyOnline) 1.0f else 0.38f)
            ) { Text(stringResource(R.string.force_full_sync)) }

            SettingsSwitchItem(
                title = stringResource(R.string.sync_cover_art_option_title),
                description = stringResource(R.string.sync_cover_art_option_desc),
                checked = uiState.syncCoverArtOnForce,
                isSubItem = true,
                onCheckedChange = viewModel::updateSyncCoverArtOnForce
            )

            if (uiState.isSyncing && uiState.syncProgress != null) {
                Spacer(modifier = Modifier.height(SettingsConstants.SPACER_HEIGHT_LARGE))
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = SettingsConstants.PAGE_PADDING,
                            end = SettingsConstants.PAGE_PADDING,
                            bottom = SettingsConstants.PAGE_PADDING
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SpinningIcon(modifier = Modifier.size(24.dp), tint = MaterialTheme.colorScheme.primary)
                        Text(
                            text = uiState.syncProgress ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showEditDialog) {
        ServerConfigDialog(
            initialUrl = uiState.serverUrl,
            initialUser = uiState.username,
            initialPass = uiState.password,
            initialAllowInsecure = uiState.allowInsecureConnections,
            viewModel = viewModel,
            onDismiss = { showEditDialog = false },
            onSaved = { showEditDialog = false }
        )
    }

    if (showDeleteConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.delete_server),
            message = stringResource(R.string.confirm_delete_server),
            confirmText = stringResource(R.string.delete),
            isDestructive = true,
            onConfirm = {
                viewModel.deleteServerSettings()
                showDeleteConfirm = false
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    if (uiState.showForceSyncConfirm) {
        ConfirmDialog(
            title = stringResource(R.string.confirm_force_sync_title),
            message = stringResource(R.string.confirm_force_sync_message),
            onConfirm = viewModel::confirmForceSync,
            onDismiss = viewModel::cancelForceSync
        )
    }
}
