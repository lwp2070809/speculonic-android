package de.lwp2070809.speculonic.util

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.UnstableApi
import de.lwp2070809.speculonic.data.db.entities.SongEntity
import de.lwp2070809.speculonic.domain.repository.EntityMapper
import de.lwp2070809.speculonic.domain.repository.SubsonicRepository
import de.lwp2070809.speculonic.network.model.Song

private const val DURATION_MILLIS_FACTOR = 1000L

@OptIn(UnstableApi::class)
fun Song.toMediaItem(repository: SubsonicRepository): MediaItem {
    val rawDuration = duration?.toLong() ?: 0L
    val durationMs = if (rawDuration <= 0L) C.TIME_UNSET else rawDuration * DURATION_MILLIS_FACTOR
    val extras = Bundle().apply {
        putString("coverArtId", coverArt)
        putString("realTitle", title)
        putString("realArtist", artist)
        if (durationMs > 0L && durationMs != C.TIME_UNSET) putLong("durationMs", durationMs)
    }
    val metadata = MediaMetadata.Builder()
        .setTitle(title)
        .setArtist(artist)
        .setAlbumTitle(album)
        .setDurationMs(durationMs)
        .setArtworkUri(coverArt?.let { repository.buildCoverArtUrl(it).toUri() })
        .setExtras(extras)
        .setIsBrowsable(false)
        .setIsPlayable(true)
        .build()
    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(repository.buildStreamUrl(id, suffix).toUri())
        .setCustomCacheKey(id)
        .setMediaMetadata(metadata)
        .build()
}

@OptIn(UnstableApi::class)
fun SongEntity.toMediaItem(repository: SubsonicRepository): MediaItem =
    EntityMapper.toSong(this).toMediaItem(repository)
