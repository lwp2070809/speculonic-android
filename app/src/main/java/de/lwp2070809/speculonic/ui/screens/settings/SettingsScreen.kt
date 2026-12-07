package de.lwp2070809.speculonic.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.ui.navigation.AppRoute
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsPageColumn

@Composable
fun SettingsScreen(onNavigate: (AppRoute) -> Unit) {
    val entries = listOf(
        Triple(R.string.server, painterResource(R.drawable.ic_symbol_dns), AppRoute.SettingsServer),
        Triple(R.string.play, rememberVectorPainter(Icons.Default.PlayArrow), AppRoute.SettingsPlayback),
        Triple(R.string.bluetooth_audio, painterResource(R.drawable.ic_symbol_bluetooth), AppRoute.SettingsBluetooth),
        Triple(R.string.appearance, painterResource(R.drawable.ic_symbol_palette), AppRoute.SettingsAppearance),
        Triple(R.string.storage_cache_settings, painterResource(R.drawable.ic_symbol_storage), AppRoute.StorageCacheSettings),
        Triple(R.string.network, painterResource(R.drawable.ic_symbol_network_check), AppRoute.SettingsNetwork),
        Triple(R.string.advanced, painterResource(R.drawable.ic_symbol_terminal), AppRoute.SettingsAdvanced),
        Triple(R.string.about, rememberVectorPainter(Icons.Default.Info), AppRoute.SettingsAbout)
    )
    SettingsPageColumn(topPadding = 0.dp) {
        entries.forEach { (titleRes, icon, route) ->
            SettingsCategoryItem(
                title = stringResource(titleRes),
                icon = icon,
                onClick = { onNavigate(route) }
            )
        }
    }
}

@Composable
fun SettingsCategoryItem(title: String, icon: Painter, onClick: () -> Unit) {
    ListItem(
        leadingContent = { Icon(icon, contentDescription = null) },
        modifier = Modifier.clickable(onClick = onClick)
    ) { Text(title) }
}
