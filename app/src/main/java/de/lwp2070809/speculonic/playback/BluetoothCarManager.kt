@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package de.lwp2070809.speculonic.playback

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.DeviceInfo
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.session.MediaSession
import de.lwp2070809.speculonic.domain.repository.SubsonicRepository
import de.lwp2070809.speculonic.util.LogManager
import kotlinx.coroutines.CoroutineScope
import java.util.concurrent.ConcurrentHashMap

internal fun Player.unwrapCarDisguise(): Player =
    (this as? BluetoothCarManager.CarDisguisePlayer)?.wrappedPlayer ?: this

internal fun MediaSession.updateExtras(block: Bundle.() -> Unit) {
    sessionExtras = Bundle(sessionExtras).apply(block)
}

internal fun resolveEffectiveDuration(rawDuration: Long, item: MediaItem?, fallback: Long = 0L): Long {
    if (rawDuration > 0L && rawDuration != C.TIME_UNSET) return rawDuration
    val metaDuration = item?.mediaMetadata?.durationMs
    if (metaDuration != null && metaDuration > 0L && metaDuration != C.TIME_UNSET) return metaDuration
    val extrasDuration = item?.mediaMetadata?.extras?.getLong("durationMs", 0L) ?: 0L
    return if (extrasDuration > 0L) extrasDuration else fallback
}

internal val MediaMetadata?.realTitle: String
    get() = this?.extras?.getString("realTitle") ?: this?.title?.toString() ?: ""

internal val MediaMetadata?.realArtist: String
    get() = this?.extras?.getString("realArtist") ?: this?.artist?.toString() ?: ""

class BluetoothCarManager(
    private val context: Context,
    private val serviceScope: CoroutineScope,
    private val mediaSessionProvider: () -> MediaSession?,
    private val repositoryProvider: () -> SubsonicRepository?
) {
    val deviceDetector: BluetoothCarDeviceDetector = BluetoothCarDeviceDetector(
        context = context,
        serviceScope = serviceScope,
        onCarConnected = {
            syncCarStateOnConnect()
            if (bluetoothLyricsEnabled && deviceDetector.isCarBluetoothConnected()) {
                mediaSessionProvider()?.player?.currentMediaItem?.let(::loadLyricsForBluetooth)
            }
        },
        onCarDisconnected = {
            lyricsManager.release()
            updateMediaSessionMetadata(null)
            (mediaSessionProvider()?.player as? CarDisguisePlayer)?.clearCarSyncState()
        }
    )

    val lyricsManager = BluetoothLyricsManager(
        context = context,
        serviceScope = serviceScope,
        mediaSessionProvider = mediaSessionProvider,
        repositoryProvider = repositoryProvider,
        carConnectionState = deviceDetector.carConnectionState,
        isCarEnabled = { deviceDetector.carBluetoothEnabled },
        isLyricsEnabled = { bluetoothLyricsEnabled }
    )

    var carBluetoothEnabled: Boolean
        get() = deviceDetector.carBluetoothEnabled
        set(value) { deviceDetector.carBluetoothEnabled = value }

    var syncPlaybackState: Boolean = false

    var bluetoothCarDeviceNames: Set<String>
        get() = deviceDetector.bluetoothCarDeviceNames
        set(value) { deviceDetector.bluetoothCarDeviceNames = value }

    var bluetoothLyricsEnabled = false
    var bluetoothLyricsHideProgressBar = false

    fun init() = deviceDetector.init()

    fun release(notifyDisconnect: Boolean = true) {
        try {
            deviceDetector.release(notifyDisconnect)
            if (!notifyDisconnect) {
                (mediaSessionProvider()?.player as? CarDisguisePlayer)?.clearCarSyncState(notifyListeners = false)
            }
        } finally {
            lyricsManager.release()
        }
    }

    fun isCarBluetoothConnected(): Boolean = deviceDetector.isCarBluetoothConnected()

    fun syncCarStateOnConnect() {
        if (!carBluetoothEnabled || !deviceDetector.isCarBluetoothConnected()) return
        val sessionPlayer = mediaSessionProvider()?.player as? CarDisguisePlayer ?: return
        if (!sessionPlayer.playWhenReady && !syncPlaybackState) return
        sessionPlayer.syncCarState()
    }

    fun loadLyricsForBluetooth(mediaItem: MediaItem) = lyricsManager.loadLyricsForBluetooth(mediaItem)
    fun startBluetoothLyricsUpdate() = lyricsManager.startBluetoothLyricsUpdate()
    fun stopBluetoothLyricsUpdate() = lyricsManager.stopBluetoothLyricsUpdate()
    fun updateMediaSessionMetadata(lyricLine: String?) = lyricsManager.updateMediaSessionMetadata(lyricLine)

    inner class CarDisguisePlayer(player: Player) : ForwardingPlayer(player) {
        private val listenerMap = ConcurrentHashMap<Player.Listener, Player.Listener>()
        private val stateLock = Any()
        private var currentLyricTitle: String? = null
        private var currentLyricArtist: String? = null
        private var carSyncTimestamp: Long = 0L
        private var lastSyncedMediaId: String? = null
        private var lastSyncElapsedRealtime: Long = 0L

        val isLyricsDisguiseActive: Boolean
            get() = synchronized(stateLock) { currentLyricTitle != null }

        private fun isCarConnectedAndEnabled(): Boolean =
            carBluetoothEnabled && deviceDetector.carConnectionState.value

        private fun resolveDisguisedArtworkUri(originalUri: Uri?): Uri? {
            if (originalUri == null) return null
            if (!isCarConnectedAndEnabled() || carSyncTimestamp <= 0L) return originalUri
            val uriStr = originalUri.toString()
            val separator = if (uriStr.contains("?")) "&" else "?"
            return "$uriStr${separator}bt_sync_ts=$carSyncTimestamp".toUri()
        }

        private fun resolveDisguisedStation(original: MediaMetadata): CharSequence? {
            if (original.artworkUri != null) return original.station
            if (!isCarConnectedAndEnabled() || carSyncTimestamp <= 0L) return original.station
            return "bt_sync_$carSyncTimestamp"
        }

        private fun buildDisguisedMetadata(original: MediaMetadata): MediaMetadata = synchronized(stateLock) {
            val consistentArtworkUri = resolveDisguisedArtworkUri(original.artworkUri)
            val disguisedStation = resolveDisguisedStation(original)
            if (currentLyricTitle != null) {
                return original.buildUpon()
                    .setTitle(currentLyricTitle)
                    .setArtist(currentLyricArtist ?: original.artist)
                    // 显式剥离音频流内嵌的 ID3 原始封面字节数组，强制复用已缓存的 URI 位图
                    .setArtworkData(null, null)
                    .setArtworkUri(consistentArtworkUri)
                    .setStation(disguisedStation)
                    .build()
            }

            var builder = original.buildUpon()
            var changed = false
            // 仅当存在可用的封面 URI 时才剥离内嵌字节数组，兼顾服务端无 coverArt ID 但音频流内嵌封面的极端曲目
            if (original.artworkData != null && consistentArtworkUri != null) {
                builder = builder.setArtworkData(null, null)
                changed = true
            }
            if (consistentArtworkUri != original.artworkUri) {
                builder = builder.setArtworkUri(consistentArtworkUri)
                changed = true
            }
            if (disguisedStation != original.station) {
                builder = builder.setStation(disguisedStation)
                changed = true
            }
            if (changed) builder.build() else original
        }

        override fun addListener(listener: Player.Listener) {
            val wrapped = DisguisedPlayerListener(this, listener)
            listenerMap[listener] = wrapped
            super.addListener(wrapped)
        }

        override fun removeListener(listener: Player.Listener) {
            super.removeListener(listenerMap.remove(listener) ?: listener)
        }

        override fun getMediaMetadata(): MediaMetadata = buildDisguisedMetadata(super.getMediaMetadata())

        override fun getCurrentMediaItem(): MediaItem? {
            val original = super.getCurrentMediaItem() ?: return null
            val disguisedMeta = buildDisguisedMetadata(original.mediaMetadata)
            return if (disguisedMeta === original.mediaMetadata) {
                original
            } else {
                original.buildUpon().setMediaMetadata(disguisedMeta).build()
            }
        }

        fun updateBluetoothLyrics(title: String?, artist: String?) {
            synchronized(stateLock) {
                currentLyricTitle = title
                currentLyricArtist = artist
            }
            val newMetadata = mediaMetadata
            listenerMap.keys.forEach { it.onMediaMetadataChanged(newMetadata) }
        }

        fun syncCarState() {
            if (!isCarConnectedAndEnabled() || playbackState == Player.STATE_IDLE) return
            val currentMediaId = super.getCurrentMediaItem()?.mediaId
            val now = SystemClock.elapsedRealtime()
            val hasArtworkUri: Boolean
            synchronized(stateLock) {
                if (currentMediaId == lastSyncedMediaId &&
                    lastSyncElapsedRealtime > 0L &&
                    now - lastSyncElapsedRealtime < MIN_CAR_SYNC_INTERVAL_MS
                ) return
                lastSyncedMediaId = currentMediaId
                lastSyncElapsedRealtime = now
                carSyncTimestamp = System.currentTimeMillis()
                hasArtworkUri = super.getMediaMetadata().artworkUri != null
            }
            val meta = mediaMetadata
            listenerMap.keys.forEach { it.onMediaMetadataChanged(meta) }
            if (!hasArtworkUri) {
                val state = playbackState
                listenerMap.keys
                    .filter { it !is PlaybackServiceListener }
                    .forEach { it.onPlaybackStateChanged(state) }
            }
            LogManager.i("BluetoothCarManager: Synced MediaSession state to connected car Bluetooth.")
        }

        fun clearCarSyncState(notifyListeners: Boolean = true) {
            val hadSync = synchronized(stateLock) {
                val prev = carSyncTimestamp > 0L
                carSyncTimestamp = 0L
                lastSyncedMediaId = null
                lastSyncElapsedRealtime = 0L
                prev
            }
            if (notifyListeners && hadSync && playbackState != Player.STATE_IDLE) {
                val meta = mediaMetadata
                listenerMap.keys.forEach { it.onMediaMetadataChanged(meta) }
            }
        }

        private fun isHideProgressBarActive(): Boolean =
            isCarConnectedAndEnabled() && bluetoothLyricsEnabled && bluetoothLyricsHideProgressBar

        override fun getDuration(): Long {
            if (isHideProgressBarActive()) return C.TIME_UNSET
            val realDuration = super.getDuration()
            return resolveEffectiveDuration(realDuration, super.getCurrentMediaItem(), fallback = realDuration)
        }

        override fun isCurrentMediaItemSeekable(): Boolean {
            if (isHideProgressBarActive()) return false
            if (super.isCurrentMediaItemSeekable()) return true
            return (super.getCurrentMediaItem()?.mediaMetadata?.durationMs ?: 0L) > 0
        }

        override fun isCurrentMediaItemLive(): Boolean =
            if (isHideProgressBarActive()) true else super.isCurrentMediaItemLive()

        override fun isCurrentMediaItemDynamic(): Boolean =
            if (isHideProgressBarActive()) true else super.isCurrentMediaItemDynamic()
    }

    private companion object {
        const val MIN_CAR_SYNC_INTERVAL_MS = 2000L
    }
}

@Suppress("DEPRECATION", "OVERRIDE_DEPRECATION")
private class DisguisedPlayerListener(
    private val player: Player,
    private val target: Player.Listener
) : Player.Listener {
    override fun onMediaMetadataChanged(mediaMetadata: MediaMetadata) {
        target.onMediaMetadataChanged(player.mediaMetadata)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        target.onMediaItemTransition(player.currentMediaItem, reason)
    }

    override fun onEvents(p: Player, events: Player.Events) {
        target.onEvents(player, events)
    }

    // Player.Listener has Java default methods, so Kotlin delegation would silently drop these events.
    override fun onTimelineChanged(timeline: Timeline, reason: Int) = target.onTimelineChanged(timeline, reason)
    override fun onTracksChanged(tracks: Tracks) = target.onTracksChanged(tracks)
    override fun onTrackSelectionParametersChanged(parameters: TrackSelectionParameters) =
        target.onTrackSelectionParametersChanged(parameters)
    override fun onPlaylistMetadataChanged(mediaMetadata: MediaMetadata) = target.onPlaylistMetadataChanged(mediaMetadata)
    override fun onIsLoadingChanged(isLoading: Boolean) = target.onIsLoadingChanged(isLoading)
    override fun onLoadingChanged(isLoading: Boolean) = target.onLoadingChanged(isLoading)
    override fun onAvailableCommandsChanged(availableCommands: Player.Commands) =
        target.onAvailableCommandsChanged(availableCommands)
    override fun onPlayerStateChanged(playWhenReady: Boolean, playbackState: Int) =
        target.onPlayerStateChanged(playWhenReady, playbackState)
    override fun onPlaybackStateChanged(playbackState: Int) = target.onPlaybackStateChanged(playbackState)
    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) =
        target.onPlayWhenReadyChanged(playWhenReady, reason)
    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) =
        target.onPlaybackSuppressionReasonChanged(playbackSuppressionReason)
    override fun onIsPlayingChanged(isPlaying: Boolean) = target.onIsPlayingChanged(isPlaying)
    override fun onRepeatModeChanged(repeatMode: Int) = target.onRepeatModeChanged(repeatMode)
    override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) =
        target.onShuffleModeEnabledChanged(shuffleModeEnabled)
    override fun onPlayerError(error: PlaybackException) = target.onPlayerError(error)
    override fun onPlayerErrorChanged(error: PlaybackException?) = target.onPlayerErrorChanged(error)
    override fun onPositionDiscontinuity(reason: Int) = target.onPositionDiscontinuity(reason)
    override fun onPositionDiscontinuity(oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int) =
        target.onPositionDiscontinuity(oldPosition, newPosition, reason)
    override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) =
        target.onPlaybackParametersChanged(playbackParameters)
    override fun onSeekBackIncrementChanged(seekBackIncrementMs: Long) = target.onSeekBackIncrementChanged(seekBackIncrementMs)
    override fun onSeekForwardIncrementChanged(seekForwardIncrementMs: Long) =
        target.onSeekForwardIncrementChanged(seekForwardIncrementMs)
    override fun onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs: Long) =
        target.onMaxSeekToPreviousPositionChanged(maxSeekToPreviousPositionMs)
    override fun onAudioSessionIdChanged(audioSessionId: Int) = target.onAudioSessionIdChanged(audioSessionId)
    override fun onAudioAttributesChanged(audioAttributes: AudioAttributes) = target.onAudioAttributesChanged(audioAttributes)
    override fun onVolumeChanged(volume: Float) = target.onVolumeChanged(volume)
    override fun onSkipSilenceEnabledChanged(skipSilenceEnabled: Boolean) = target.onSkipSilenceEnabledChanged(skipSilenceEnabled)
    override fun onDeviceInfoChanged(deviceInfo: DeviceInfo) = target.onDeviceInfoChanged(deviceInfo)
    override fun onDeviceVolumeChanged(volume: Int, muted: Boolean) = target.onDeviceVolumeChanged(volume, muted)
    override fun onVideoSizeChanged(videoSize: VideoSize) = target.onVideoSizeChanged(videoSize)
    override fun onSurfaceSizeChanged(width: Int, height: Int) = target.onSurfaceSizeChanged(width, height)
    override fun onRenderedFirstFrame() = target.onRenderedFirstFrame()
    override fun onCues(cues: List<Cue>) = target.onCues(cues)
    override fun onCues(cueGroup: CueGroup) = target.onCues(cueGroup)
    override fun onMetadata(metadata: Metadata) = target.onMetadata(metadata)

    override fun equals(other: Any?): Boolean =
        this === other || (other is DisguisedPlayerListener && target == other.target)

    override fun hashCode(): Int = target.hashCode()

    override fun toString(): String = "DisguisedPlayerListener($target)"
}
