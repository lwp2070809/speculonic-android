package de.lwp2070809.speculonic.ui.screens.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.data.ColorMode
import de.lwp2070809.speculonic.data.PlayerBackgroundMode
import de.lwp2070809.speculonic.data.ThemeMode
import de.lwp2070809.speculonic.ui.components.TopBarState
import de.lwp2070809.speculonic.ui.screens.settings.components.BindSettingsTopBar
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsDropdown
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsPageColumn

@Composable
fun AppearanceSettings(viewModel: GeneralSettingsViewModel, topBarState: TopBarState) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshLanguage() }
    BindSettingsTopBar(topBarState = topBarState, title = stringResource(R.string.appearance))

    SettingsPageColumn(horizontalPadding = SettingsConstants.PAGE_PADDING) {
        SettingsDropdown(
            label = stringResource(R.string.theme_mode),
            selectedOption = uiState.themeMode,
            options = listOf(
                ThemeMode.LIGHT to stringResource(R.string.light),
                ThemeMode.DARK to stringResource(R.string.dark),
                ThemeMode.SYSTEM to stringResource(R.string.system)
            ),
            onOptionSelected = viewModel::updateThemeMode
        )

        Spacer(modifier = Modifier.height(SettingsConstants.SPACER_HEIGHT_LARGE))

        SettingsDropdown(
            label = stringResource(R.string.color_mode),
            selectedOption = uiState.colorMode,
            options = listOf(
                ColorMode.ALBUM_COVER to stringResource(R.string.album_cover),
                ColorMode.SYSTEM_COLOR to stringResource(R.string.system_color)
            ),
            onOptionSelected = viewModel::updateColorMode
        )

        Spacer(modifier = Modifier.height(SettingsConstants.SPACER_HEIGHT_LARGE))

        val systemDefault = stringResource(R.string.system_default)
        SettingsDropdown(
            label = stringResource(R.string.language),
            selectedOption = uiState.language,
            options = listOf(
                LanguageOption.SYSTEM to systemDefault,
                LanguageOption.EN to stringResource(R.string.english),
                LanguageOption.ZH to stringResource(R.string.chinese)
            ),
            onOptionSelected = viewModel::setLanguage,
            fallbackLabel = systemDefault
        )

        Spacer(modifier = Modifier.height(SettingsConstants.SPACER_HEIGHT_LARGE))

        SettingsDropdown(
            label = stringResource(R.string.player_background_mode),
            selectedOption = uiState.playerBackgroundMode,
            options = listOf(
                PlayerBackgroundMode.GAUSSIAN_BLUR to stringResource(R.string.player_background_mode_gaussian_blur),
                PlayerBackgroundMode.GLOW_GRADIENT to stringResource(R.string.player_background_mode_glow_gradient)
            ),
            onOptionSelected = viewModel::updatePlayerBackgroundMode
        )
    }
}
