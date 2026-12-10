package de.lwp2070809.speculonic.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import de.lwp2070809.speculonic.ui.composition.CoverArtRequester
import de.lwp2070809.speculonic.ui.composition.LocalCoverArtRequester
import de.lwp2070809.speculonic.ui.composition.buildRequest

@Composable
fun MediaCoverCard(
    title: String,
    coverArtId: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    cornerRadius: Dp = 12.dp,
    coverSizePx: Int = 400,
    crossfade: Boolean = true,
    clipCard: Boolean = false,
    titleStyle: TextStyle = MaterialTheme.typography.bodyMedium,
    titleFontWeight: FontWeight = FontWeight.Bold,
    subtitleStyle: TextStyle = MaterialTheme.typography.bodySmall,
    coverRequester: CoverArtRequester = LocalCoverArtRequester.current
) {
    val model = remember(coverRequester, coverArtId, coverSizePx, crossfade) {
        coverRequester.buildRequest(coverArtId, preferLocal = true, size = coverSizePx, crossfade = crossfade)
    }
    Column(
        modifier = modifier
            .then(if (clipCard) Modifier.clip(RoundedCornerShape(cornerRadius)) else Modifier)
            .clickable(onClick = onClick)
    ) {
        AsyncImage(
            model = model,
            contentDescription = title,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(cornerRadius))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = title,
            style = titleStyle,
            fontWeight = titleFontWeight,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = subtitleStyle,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
