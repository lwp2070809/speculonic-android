package de.lwp2070809.speculonic.ui.screens.settings

import android.Manifest
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.openAppSettings
import de.lwp2070809.speculonic.ui.components.ConfirmDialog
import de.lwp2070809.speculonic.ui.components.TopBarState
import de.lwp2070809.speculonic.ui.screens.settings.components.BindSettingsTopBar
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsPageColumn
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsSectionHeader
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsSwitchItem

@Composable
fun BluetoothSettings(viewModel: PlaybackBluetoothViewModel, topBarState: TopBarState) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showBluetoothNamesDialog by rememberSaveable { mutableStateOf(false) }
    var showBluetoothRationaleDialog by rememberSaveable { mutableStateOf(false) }
    var showBluetoothSettingsDialog by rememberSaveable { mutableStateOf(false) }
    BindSettingsTopBar(topBarState = topBarState, title = stringResource(R.string.bluetooth_audio))

    val context = LocalContext.current
    val activity = context as? ComponentActivity
    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.onBluetoothPermissionResult(isGranted)
        if (!isGranted) {
            val shouldShowRationale = activity?.shouldShowRequestPermissionRationale(Manifest.permission.BLUETOOTH_CONNECT) == true
            if (shouldShowRationale) showBluetoothRationaleDialog = true else showBluetoothSettingsDialog = true
        }
    }

    LaunchedEffect(uiState.showBluetoothPermissionRequest) {
        if (uiState.showBluetoothPermissionRequest) {
            viewModel.consumeBluetoothPermissionRequest()
            bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
        }
    }

    SettingsPageColumn {
        SettingsSectionHeader(
            text = stringResource(R.string.bluetooth_car_audio),
            style = MaterialTheme.typography.labelLarge
        )
        SettingsSwitchItem(
            title = stringResource(R.string.identify_car_bluetooth),
            description = stringResource(R.string.identify_car_bluetooth_description),
            checked = uiState.carBluetoothEnabled,
            onCheckedChange = viewModel::updateCarBluetoothEnabled
        )
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier
                .clickable(enabled = uiState.carBluetoothEnabled) { showBluetoothNamesDialog = true }
                .alpha(if (uiState.carBluetoothEnabled) 1f else 0.38f),
            supportingContent = { Text(stringResource(R.string.bluetooth_car_device_names_description)) }
        ) { Text(stringResource(R.string.bluetooth_car_device_names)) }

        SettingsSwitchItem(
            title = stringResource(R.string.sync_playback_state),
            description = stringResource(R.string.sync_playback_state_description),
            checked = uiState.syncPlaybackState,
            enabled = uiState.carBluetoothEnabled,
            onCheckedChange = viewModel::updateSyncPlaybackState
        )
        SettingsSwitchItem(
            title = stringResource(R.string.bluetooth_lyrics),
            description = stringResource(R.string.bluetooth_lyrics_description),
            checked = uiState.bluetoothLyricsEnabled,
            enabled = uiState.carBluetoothEnabled,
            onCheckedChange = viewModel::updateBluetoothLyricsEnabled
        )
        SettingsSwitchItem(
            title = stringResource(R.string.bluetooth_lyrics_hide_progress_bar),
            description = stringResource(R.string.bluetooth_lyrics_hide_progress_bar_description),
            checked = uiState.bluetoothLyricsHideProgressBar,
            enabled = uiState.carBluetoothEnabled && uiState.bluetoothLyricsEnabled,
            isSubItem = true,
            onCheckedChange = viewModel::updateBluetoothLyricsHideProgressBar
        )
    }

    if (showBluetoothNamesDialog) {
        BluetoothNamesDialog(
            names = uiState.bluetoothCarDeviceNames,
            onDismiss = { showBluetoothNamesDialog = false },
            onAdd = viewModel::addBluetoothCarDeviceName,
            onRemove = viewModel::removeBluetoothCarDeviceName
        )
    }

    if (showBluetoothRationaleDialog) {
        ConfirmDialog(
            title = stringResource(R.string.permission_bluetooth_title),
            message = stringResource(R.string.permission_bluetooth_rationale),
            confirmText = stringResource(R.string.action_grant),
            onConfirm = {
                showBluetoothRationaleDialog = false
                bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
            },
            onDismiss = { showBluetoothRationaleDialog = false }
        )
    }

    if (showBluetoothSettingsDialog) {
        ConfirmDialog(
            title = stringResource(R.string.permission_bluetooth_title),
            message = stringResource(R.string.permission_bluetooth_settings_guide),
            confirmText = stringResource(R.string.action_go_to_settings),
            onConfirm = {
                showBluetoothSettingsDialog = false
                context.openAppSettings()
            },
            onDismiss = { showBluetoothSettingsDialog = false }
        )
    }
}

@Composable
fun BluetoothNamesDialog(
    names: Set<String>,
    onDismiss: () -> Unit,
    onAdd: (String) -> Unit,
    onRemove: (String) -> Unit
) {
    var newName by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.bluetooth_car_device_names)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(SettingsConstants.SPACER_HEIGHT_MEDIUM)) {
                Text(
                    text = stringResource(R.string.bluetooth_car_device_names_description),
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(stringResource(R.string.add_device_name)) },
                    placeholder = { Text(stringResource(R.string.device_name_placeholder)) },
                    modifier = Modifier.fillMaxWidth(),
                    trailingIcon = {
                        IconButton(onClick = {
                            if (newName.isNotBlank()) {
                                onAdd(newName)
                                newName = ""
                            }
                        }) { Icon(Icons.Default.Add, contentDescription = null) }
                    },
                    singleLine = true
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = SettingsConstants.DIALOG_MAX_HEIGHT)
                        .verticalScroll(rememberScrollState())
                ) {
                    names.forEach { name ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(name, modifier = Modifier.weight(1f))
                            IconButton(onClick = { onRemove(name) }) {
                                Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) } }
    )
}
