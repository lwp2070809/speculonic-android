package de.lwp2070809.speculonic.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.ui.components.TopBarState
import de.lwp2070809.speculonic.ui.screens.settings.components.BindSettingsTopBar
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsPageColumn
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsSwitchItem

@Composable
fun NetworkSettings(viewModel: GeneralSettingsViewModel, topBarState: TopBarState) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    BindSettingsTopBar(topBarState = topBarState, title = stringResource(R.string.network))

    SettingsPageColumn {
        SettingsSwitchItem(
            title = stringResource(R.string.mobile_play_allowed),
            checked = uiState.mobilePlayAllowed,
            onCheckedChange = viewModel::updateMobilePlayAllowed
        )
        SettingsSwitchItem(
            title = stringResource(R.string.pref_auto_offline_on_metered_title),
            description = stringResource(R.string.pref_auto_offline_on_metered_summary),
            checked = uiState.autoOfflineOnMetered,
            onCheckedChange = viewModel::updateAutoOfflineOnMetered
        )
        SettingsSwitchItem(
            title = stringResource(R.string.pref_show_offline_toast_title),
            description = stringResource(R.string.pref_show_offline_toast_summary),
            checked = uiState.showOfflineToast,
            onCheckedChange = viewModel::updateShowOfflineToast
        )
    }
}
