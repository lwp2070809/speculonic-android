package de.lwp2070809.speculonic.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.ui.components.TopBarState
import de.lwp2070809.speculonic.ui.screens.settings.components.BindSettingsTopBar
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsPageColumn
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsSectionHeader
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsSwitchItem
import de.lwp2070809.speculonic.util.MediaFormatUtils

@Composable
private fun formatTranscodeLabel(format: String): String = when (format.lowercase()) {
    "mp3" -> stringResource(R.string.format_mp3)
    "flac" -> stringResource(R.string.format_flac)
    "opus" -> stringResource(R.string.format_opus)
    else -> format.uppercase()
}

@Composable
fun PlaybackSettings(viewModel: PlaybackBluetoothViewModel, topBarState: TopBarState) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showFormatDialog by rememberSaveable { mutableStateOf(false) }
    BindSettingsTopBar(topBarState = topBarState, title = stringResource(R.string.play))

    SettingsPageColumn {
        SettingsSectionHeader(stringResource(R.string.transient_focus_change))
        SettingsSwitchItem(
            title = stringResource(R.string.duck_on_transient),
            description = stringResource(R.string.duck_on_transient_description),
            checked = uiState.duckOnTransientFocusLoss,
            onCheckedChange = viewModel::updateDuckOnTransientFocusLoss
        )

        Spacer(modifier = Modifier.height(SettingsConstants.SPACER_HEIGHT_LARGE))
        SettingsSectionHeader(stringResource(R.string.permanent_focus_change))
        SettingsSwitchItem(
            title = stringResource(R.string.pause_on_loss),
            description = stringResource(R.string.pause_on_loss_description),
            checked = uiState.pauseOnAudioFocusLoss,
            onCheckedChange = viewModel::updatePauseOnAudioFocusLoss
        )

        Spacer(modifier = Modifier.height(SettingsConstants.SPACER_HEIGHT_LARGE))
        SettingsSectionHeader(stringResource(R.string.playback_other))
        SettingsSwitchItem(
            title = stringResource(R.string.pause_on_volume_zero),
            description = stringResource(R.string.pause_on_volume_zero_description),
            checked = uiState.pauseOnVolumeZero,
            onCheckedChange = viewModel::updatePauseOnVolumeZero
        )
        SettingsSwitchItem(
            title = stringResource(R.string.skip_silence),
            description = stringResource(R.string.skip_silence_description),
            checked = uiState.skipSilenceEnabled,
            onCheckedChange = viewModel::updateSkipSilenceEnabled
        )

        if (uiState.transcodeIncompatibleFormats) {
            ListItem(
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                supportingContent = { Text(formatTranscodeLabel(uiState.targetTranscodeFormat)) },
                modifier = Modifier.clickable { showFormatDialog = true }
            ) { Text(stringResource(R.string.target_transcode_format)) }

            if (showFormatDialog) {
                AlertDialog(
                    onDismissRequest = { showFormatDialog = false },
                    title = { Text(stringResource(R.string.target_transcode_format)) },
                    text = {
                        Column {
                            MediaFormatUtils.SUPPORTED_TRANSCODE_FORMATS.forEach { format ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            viewModel.updateTargetTranscodeFormat(format)
                                            showFormatDialog = false
                                        }
                                        .padding(vertical = 8.dp, horizontal = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    RadioButton(
                                        selected = uiState.targetTranscodeFormat.equals(format, ignoreCase = true),
                                        onClick = null
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(formatTranscodeLabel(format), style = MaterialTheme.typography.bodyLarge)
                                }
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { showFormatDialog = false }) { Text(stringResource(R.string.close)) }
                    }
                )
            }
        }

        SettingsSwitchItem(
            title = stringResource(R.string.transcode_incompatible_formats),
            description = stringResource(R.string.transcode_incompatible_formats_description),
            checked = uiState.transcodeIncompatibleFormats,
            onCheckedChange = { enabled ->
                if (!enabled) showFormatDialog = false
                viewModel.updateTranscodeIncompatibleFormats(enabled)
            }
        )
    }
}
