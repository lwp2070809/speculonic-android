package de.lwp2070809.speculonic.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import coil3.compose.AsyncImage
import de.lwp2070809.speculonic.R

internal object LogEasterEggWallpaper {
    const val isAvailable: Boolean = true
    const val UNSET_INDEX: Int = -1

    private val wallpapers = listOf(
        R.drawable.kaguya_bg_1,
        R.drawable.kaguya_bg_2,
        R.drawable.yachiyo_bg_1,
        R.drawable.yachiyo_bg_2
    )

    fun pickRandomIndex(): Int = wallpapers.indices.random()

    fun resolveResId(index: Int): Int? = wallpapers.getOrNull(index)
}

private const val DARK_SCRIM_ALPHA = 0.65f
private const val LIGHT_SCRIM_ALPHA = 0.55f

@Composable
internal fun LogEasterEggBackground(
    wallpaperRes: Int,
    isSystemDark: Boolean,
    modifier: Modifier = Modifier
) {
    val baseColor = if (isSystemDark) Color.Black else Color.White
    val scrimColor = if (isSystemDark) {
        Color.Black.copy(alpha = DARK_SCRIM_ALPHA)
    } else {
        Color.White.copy(alpha = LIGHT_SCRIM_ALPHA)
    }
    AsyncImage(
        model = wallpaperRes,
        contentDescription = null,
        modifier = modifier
            .fillMaxSize()
            .background(baseColor)
            .drawWithContent {
                drawContent()
                drawRect(scrimColor)
            },
        contentScale = ContentScale.Crop,
        alignment = Alignment.BottomCenter
    )
}
