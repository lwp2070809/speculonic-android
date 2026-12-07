package de.lwp2070809.speculonic.ui.screens.details

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import de.lwp2070809.speculonic.ui.components.showOfflineRefreshToast

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreenScaffold(
    isLoading: Boolean,
    isRefreshing: Boolean,
    hasContent: Boolean,
    error: String?,
    isEffectivelyOnline: Boolean,
    onRefresh: () -> Unit,
    onClearError: () -> Unit,
    showErrorToast: Boolean = hasContent,
    customState: @Composable (BoxScope.() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val context = LocalContext.current
    val latestOnClearError by rememberUpdatedState(onClearError)
    LaunchedEffect(error, showErrorToast) {
        if (error != null && showErrorToast) {
            Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
            latestOnClearError()
        }
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { if (isEffectivelyOnline) onRefresh() else context.showOfflineRefreshToast() },
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            when {
                isLoading && !hasContent -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                customState != null -> customState()
                error != null && !hasContent -> Text(
                    text = error,
                    modifier = Modifier.align(Alignment.Center),
                    color = MaterialTheme.colorScheme.error
                )
                hasContent -> content()
            }
        }
    }
}
