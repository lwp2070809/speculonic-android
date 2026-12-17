package de.lwp2070809.speculonic.ui.screens.settings

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import de.lwp2070809.speculonic.BuildConfig
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.data.UpdateCheckInterval
import de.lwp2070809.speculonic.ui.components.TopBarState
import de.lwp2070809.speculonic.ui.components.UpdateChangelogDialog
import de.lwp2070809.speculonic.ui.screens.settings.components.BindSettingsTopBar
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsDropdown
import de.lwp2070809.speculonic.ui.screens.settings.components.SettingsPageColumn
import de.lwp2070809.speculonic.util.LogManager

@Composable
fun AboutSettings(
    viewModel: GeneralSettingsViewModel,
    topBarState: TopBarState,
    isEffectivelyOnline: Boolean
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    BindSettingsTopBar(topBarState = topBarState, title = stringResource(R.string.about))

    val versionName = remember {
        try {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            ).versionName
        } catch (e: PackageManager.NameNotFoundException) {
            LogManager.w("AboutSettings: Package info unavailable", e)
            "1.0"
        } ?: "1.0"
    }

    SettingsPageColumn {
        val isGithubUpdateEnabled = BuildConfig.FLAVOR == "github" && BuildConfig.UPDATE_CHECK_ENABLED
        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            supportingContent = { Text(versionName) },
            trailingContent = if (isGithubUpdateEnabled) {
                {
                    TextButton(
                        onClick = viewModel::checkForUpdatesManually,
                        enabled = !uiState.isCheckingUpdate && isEffectivelyOnline,
                        modifier = Modifier.alpha(if (isEffectivelyOnline) 1.0f else 0.38f)
                    ) {
                        if (uiState.isCheckingUpdate) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Text(stringResource(R.string.check_for_updates))
                        }
                    }
                }
            } else {
                null
            }
        ) { Text(stringResource(R.string.version)) }

        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

        if (BuildConfig.UPDATE_CHECK_ENABLED) {
            SettingsDropdown(
                label = stringResource(R.string.check_for_updates),
                selectedOption = uiState.updateCheckInterval,
                options = listOf(
                    UpdateCheckInterval.STARTUP to stringResource(R.string.update_check_startup),
                    UpdateCheckInterval.DAILY to stringResource(R.string.update_check_daily),
                    UpdateCheckInterval.WEEKLY to stringResource(R.string.update_check_weekly),
                    UpdateCheckInterval.DISABLED to stringResource(R.string.update_check_disabled)
                ),
                onOptionSelected = viewModel::updateUpdateCheckInterval,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
            HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
        }

        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            supportingContent = { Text("AGPL-3.0") }
        ) { Text(stringResource(R.string.license)) }
        HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))

        ListItem(
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            supportingContent = { Text("https://github.com/lwp2070809/speculonic-android") },
            modifier = Modifier.clickable {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, "https://github.com/lwp2070809/speculonic-android".toUri()))
                } catch (e: ActivityNotFoundException) {
                    LogManager.w("AboutSettings: No browser available for repository URL", e)
                }
            }
        ) { Text(stringResource(R.string.github_repository)) }
    }

    uiState.manualUpdateResult?.let { result ->
        UpdateChangelogDialog(
            version = result.version,
            onUpdateNow = {
                viewModel.openBrowser(result.url)
                viewModel.dismissManualUpdateDialog()
            },
            onDismiss = viewModel::dismissManualUpdateDialog
        )
    }
}
