package de.lwp2070809.speculonic.ui.components.songdetail

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.lwp2070809.speculonic.R
import de.lwp2070809.speculonic.data.db.entities.SongEntity
import de.lwp2070809.speculonic.network.model.Song
import de.lwp2070809.speculonic.ui.components.Sha1State
import de.lwp2070809.speculonic.ui.components.longPressAction
import de.lwp2070809.speculonic.util.CopyLimit
import de.lwp2070809.speculonic.util.FormatUtils
import de.lwp2070809.speculonic.util.SongAudioMetadataExtractor

@Composable
fun LocalDbTab(
    songEntity: SongEntity?,
    sha1: Sha1State,
    onCalculate: () -> Unit,
    onAlbumClick: ((String) -> Unit)? = null,
    onArtistClick: ((String) -> Unit)? = null,
    onCopy: ((String, String) -> Unit)? = null,
    copyActionLabel: String? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (songEntity == null) {
            Text(stringResource(R.string.loading_local_data))
            return@Column
        }
        DetailItem(
            label = stringResource(R.string.title),
            value = songEntity.title,
            onCopy = onCopy,
            copyActionLabel = copyActionLabel,
            copyable = songEntity.title.isNotBlank()
        )

        val artistId = songEntity.artistId
        val hasArtistId = !artistId.isNullOrBlank()
        DetailItem(
            label = stringResource(R.string.artist),
            value = songEntity.artist ?: "-",
            onClick = if (hasArtistId && onArtistClick != null) { { onArtistClick(artistId) } } else null,
            onCopy = onCopy,
            copyActionLabel = copyActionLabel,
            copyable = !songEntity.artist.isNullOrBlank()
        )

        val albumId = songEntity.albumId
        val hasAlbumId = !albumId.isNullOrBlank()
        DetailItem(
            label = stringResource(R.string.album),
            value = songEntity.album ?: "-",
            onClick = if (hasAlbumId && onAlbumClick != null) { { onAlbumClick(albumId) } } else null,
            onCopy = onCopy,
            copyActionLabel = copyActionLabel,
            copyable = !songEntity.album.isNullOrBlank()
        )

        DetailItem(
            stringResource(R.string.disc),
            songEntity.discNumber?.toString() ?: "-",
            onCopy = onCopy,
            copyActionLabel = copyActionLabel
        )
        DetailItem(stringResource(R.string.track), songEntity.track?.toString() ?: "-", onCopy = onCopy, copyActionLabel = copyActionLabel)
        DetailItem(stringResource(R.string.year), songEntity.year?.toString() ?: "-", onCopy = onCopy, copyActionLabel = copyActionLabel)
        DetailItem(stringResource(R.string.genre), songEntity.genre ?: "-", onCopy = onCopy, copyActionLabel = copyActionLabel)
        DetailItem(
            stringResource(R.string.duration),
            FormatUtils.formatDuration(songEntity.duration ?: 0),
            onCopy = onCopy,
            copyActionLabel = copyActionLabel
        )
        DetailItem(
            stringResource(R.string.file_format),
            songEntity.suffix?.uppercase() ?: "-",
            onCopy = onCopy,
            copyActionLabel = copyActionLabel
        )
        DetailItem(
            stringResource(R.string.bitrate),
            songEntity.bitRate?.let { "$it kbps" } ?: "-",
            onCopy = onCopy,
            copyActionLabel = copyActionLabel
        )
        DetailItem(
            stringResource(R.string.file_size),
            FormatUtils.formatSize(songEntity.size ?: 0),
            onCopy = onCopy,
            copyActionLabel = copyActionLabel
        )
        DetailItem(stringResource(R.string.path), songEntity.path ?: "-", onCopy = onCopy, copyActionLabel = copyActionLabel)
        DetailItem(
            stringResource(R.string.content_type),
            songEntity.contentType ?: "-",
            onCopy = onCopy,
            copyActionLabel = copyActionLabel
        )
        DetailItem(
            stringResource(R.string.starred_status),
            stringResource(if (songEntity.starred) R.string.yes else R.string.no),
            onCopy = onCopy,
            copyActionLabel = copyActionLabel
        )

        DetailItem(
            label = stringResource(R.string.id),
            value = songEntity.id,
            onCopy = onCopy,
            copyActionLabel = copyActionLabel,
            copyable = songEntity.id.isNotBlank()
        )
        DetailItem(stringResource(R.string.artist_id), songEntity.artistId ?: "-", onCopy = onCopy, copyActionLabel = copyActionLabel)
        DetailItem(stringResource(R.string.album_id), songEntity.albumId ?: "-", onCopy = onCopy, copyActionLabel = copyActionLabel)

        HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))

        val displayUri = songEntity.localUri?.let { FormatUtils.getFullPhysicalPath(it) }
        DetailItem(
            label = stringResource(R.string.physical_path),
            value = displayUri ?: stringResource(R.string.not_available_not_cached),
            onCopy = if (displayUri != null) onCopy else null,
            copyActionLabel = copyActionLabel,
            copyable = !displayUri.isNullOrBlank()
        )
        val label = stringResource(R.string.sha_1)
        if (!songEntity.isFullyCached || songEntity.localUri == null) {
            DetailItem(label, stringResource(R.string.not_available_not_cached))
        } else when (sha1) {
            is Sha1State.Digest -> DetailItem(
                label = label,
                value = sha1.value,
                onCopy = onCopy,
                copyActionLabel = copyActionLabel,
                copyable = sha1.value.isNotBlank()
            )
            Sha1State.Reading -> DetailItem(label, stringResource(R.string.calculating))
            Sha1State.Ready, Sha1State.Failed -> {
                if (sha1 == Sha1State.Failed) DetailItem(label, stringResource(R.string.sha1_failed))
                TextButton(onClick = onCalculate) { Text(stringResource(R.string.calculate_sha1)) }
            }
        }
    }
}

@Composable
fun Id3Tab(
    id3Metadata: Map<String, String>?,
    isCached: Boolean,
    limit: CopyLimit?,
    onCopy: ((String, String) -> Unit)? = null,
    copyActionLabel: String? = null
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (!isCached) {
            Text(
                text = stringResource(R.string.metadata_not_cached_warning),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium
            )
            return@Column
        }
        if (limit != null) {
            Text(stringResource(if (limit == CopyLimit.FILE_SIZE) R.string.id3_copy_limit else R.string.id3_copy_space))
            return@Column
        }
        if (id3Metadata == null) {
            Text(stringResource(R.string.reading_metadata))
            return@Column
        }
        if (id3Metadata.isEmpty()) {
            Text(stringResource(R.string.no_metadata_found))
            return@Column
        }
        id3Metadata.forEach { (key, value) ->
            if (key != SongAudioMetadataExtractor.KEY_FORMAT_INFO) {
                DetailItem(
                    label = key,
                    value = value,
                    onCopy = onCopy,
                    copyActionLabel = copyActionLabel,
                    copyable = value.isNotBlank(),
                    maxLines = if (key == SongAudioMetadataExtractor.KEY_LYRICS_PARSED) 3 else Int.MAX_VALUE
                )
            }
        }

        val formatInfo = id3Metadata[SongAudioMetadataExtractor.KEY_FORMAT_INFO]
        if (formatInfo != null) {
            val formatLabel = stringResource(R.string.container_format_and_version)
            HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
            Text(
                text = "$formatLabel: $formatInfo",
                color = MaterialTheme.colorScheme.secondary,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .fillMaxWidth()
                    .longPressCopy(
                        label = formatLabel,
                        value = formatInfo,
                        onCopy = onCopy,
                        copyActionLabel = copyActionLabel,
                        copyable = formatInfo.isNotBlank()
                    )
                    .padding(vertical = 4.dp)
            )
        }
    }
}

@Composable
fun RemoteTab(
    localSong: SongEntity?,
    remoteSong: Song?,
    isLoading: Boolean,
    error: String?
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.CenterHorizontally))
            return@Column
        }
        if (error != null) {
            val displayError = if (error == "OFFLINE") {
                stringResource(R.string.cloud_compare_offline_error)
            } else {
                error
            }
            Text(text = displayError, color = MaterialTheme.colorScheme.error)
            return@Column
        }
        if (remoteSong == null || localSong == null) {
            Text(stringResource(R.string.no_remote_data))
            return@Column
        }

        val context = LocalContext.current
        val diffs = remember(localSong, remoteSong) { compareSongs(context, localSong, remoteSong) }
        if (diffs.isEmpty()) {
            Text(
                text = stringResource(R.string.data_synchronized),
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        } else {
            Text(
                text = stringResource(R.string.differences_found),
                color = MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.Bold
            )
            diffs.forEach { diff ->
                Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Text(diff.field, style = MaterialTheme.typography.labelMedium)
                    Row(modifier = Modifier.fillMaxWidth()) {
                        DiffValueColumn(
                            label = stringResource(R.string.local_label),
                            value = diff.localValue,
                            containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f),
                            contentColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        DiffValueColumn(
                            label = stringResource(R.string.remote_label),
                            value = diff.remoteValue,
                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
        }
    }
}

data class DiffItem(val field: String, val localValue: String, val remoteValue: String)

fun compareSongs(
    context: Context,
    local: SongEntity,
    remote: Song
): List<DiffItem> {
    val diffs = mutableListOf<DiffItem>()
    fun check(field: String, l: Any?, r: Any?) {
        val ls = l?.toString() ?: "-"
        val rs = r?.toString() ?: "-"
        if (ls != rs) diffs.add(DiffItem(field, ls, rs))
    }

    check(context.getString(R.string.title), local.title, remote.title)
    check(context.getString(R.string.artist), local.artist, remote.artist)
    check(context.getString(R.string.album), local.album, remote.album)
    check(context.getString(R.string.disc), local.discNumber, remote.discNumber)
    check(context.getString(R.string.track), local.track, remote.track)
    check(context.getString(R.string.duration), local.duration, remote.duration)
    check(context.getString(R.string.suffix_label), local.suffix, remote.suffix)
    check(context.getString(R.string.bitrate), local.bitRate, remote.bitRate)
    check(context.getString(R.string.file_size), local.size, remote.size)
    check(context.getString(R.string.path), local.path, remote.path)

    return diffs
}

@Composable
private fun RowScope.DiffValueColumn(
    label: String,
    value: String,
    containerColor: Color,
    contentColor: Color
) {
    Column(
        modifier = Modifier
            .weight(1f)
            .background(containerColor)
            .padding(4.dp)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = contentColor)
        Text(value, style = MaterialTheme.typography.bodySmall, color = contentColor)
    }
}

private val DetailItemClipShape = RoundedCornerShape(8.dp)

private fun String.isCopyableDetailValue(): Boolean = isNotBlank() && this != "-"

private fun Modifier.longPressCopy(
    label: String,
    value: String,
    onCopy: ((String, String) -> Unit)?,
    copyActionLabel: String?,
    copyable: Boolean = value.isCopyableDetailValue()
): Modifier = if (onCopy != null && copyable) {
    clip(DetailItemClipShape).longPressAction(
        longClickLabel = copyActionLabel,
        onLongPress = { onCopy(label, value) }
    )
} else {
    this
}

@Composable
fun DetailItem(
    label: String,
    value: String,
    onClick: (() -> Unit)? = null,
    onCopy: ((String, String) -> Unit)? = null,
    copyActionLabel: String? = null,
    copyable: Boolean = value.isCopyableDetailValue(),
    maxLines: Int = Int.MAX_VALUE
) {
    val isClickable = onClick != null
    val activeOnCopy = if (copyable) onCopy else null
    val interactionModifier = when {
        isClickable && activeOnCopy != null -> Modifier
            .fillMaxWidth()
            .clip(DetailItemClipShape)
            .combinedClickable(
                onLongClickLabel = copyActionLabel,
                onLongClick = remember(activeOnCopy, label, value) { { activeOnCopy(label, value) } },
                onClick = onClick
            )
        isClickable -> Modifier
            .fillMaxWidth()
            .clip(DetailItemClipShape)
            .clickable(onClick = onClick)
        else -> Modifier
            .fillMaxWidth()
            .longPressCopy(
                label = label,
                value = value,
                onCopy = activeOnCopy,
                copyActionLabel = copyActionLabel,
                copyable = copyable
            )
    }
    Column(
        modifier = interactionModifier.padding(vertical = 2.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
            color = if (isClickable) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface,
            textDecoration = if (isClickable) TextDecoration.Underline else TextDecoration.None
        )
    }
}
