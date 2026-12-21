package de.lwp2070809.speculonic.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

// F-Droid distribution keeps text easter eggs while omitting all wallpaper image assets.
internal object LogEasterEggWallpaper {
    const val isAvailable: Boolean = false
    const val UNSET_INDEX: Int = -1

    fun pickRandomIndex(): Int = UNSET_INDEX

    @Suppress("UNUSED_PARAMETER")
    fun resolveResId(index: Int): Int? = null
}

@Suppress("UNUSED_PARAMETER")
@Composable
internal fun LogEasterEggBackground(
    wallpaperRes: Int,
    isSystemDark: Boolean,
    modifier: Modifier = Modifier
) = Unit
