package de.lwp2070809.speculonic.playback

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import de.lwp2070809.speculonic.util.LogManager
import de.lwp2070809.speculonic.util.LogTag

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class PlaybackAudioFocusHelper(
    context: Context,
    private val volumeCoordinator: VolumeCoordinator,
    private val getPlayer: () -> Player?
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    var duckOnTransientFocusLoss = true
    var pauseOnAudioFocusLoss = true
    var isDefaultFocusHandling = true

    private var focusRequest: AudioFocusRequest? = null
    var playWhenReadyBeforeLoss = false
        private set
    var isTransientLossActive = false
        private set
    var isDelayedFocusPending = false
        private set
    private var isDucking = false
    private val focusLock = Any()

    fun resetLossState() {
        synchronized(focusLock) {
            isTransientLossActive = false
            playWhenReadyBeforeLoss = false
            isDelayedFocusPending = false
            isDucking = false
        }
        volumeCoordinator.setDucking(false)
    }

    fun setDelayedFocusPending(pending: Boolean) {
        synchronized(focusLock) { isDelayedFocusPending = pending }
    }

    private fun stopDuckingLocked() {
        if (isDucking) {
            volumeCoordinator.setDucking(false)
            isDucking = false
        }
    }

    private fun pauseForTransientLoss(realPlayer: Player) {
        synchronized(focusLock) {
            playWhenReadyBeforeLoss = realPlayer.playWhenReady
            isTransientLossActive = true
            stopDuckingLocked()
        }
        realPlayer.pause()
    }

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        if (isDefaultFocusHandling) return@OnAudioFocusChangeListener
        val realPlayer = getPlayer()?.unwrapCarDisguise() ?: return@OnAudioFocusChangeListener

        val changeStr = when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> "AUDIOFOCUS_LOSS"
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> "AUDIOFOCUS_LOSS_TRANSIENT"
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> "AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK"
            AudioManager.AUDIOFOCUS_GAIN -> "AUDIOFOCUS_GAIN"
            else -> "FOCUS_$focusChange"
        }
        LogManager.i(LogTag.PLAYBACK, "AudioFocus change received -> $changeStr")

        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> if (pauseOnAudioFocusLoss) {
                resetLossState()
                realPlayer.pause()
                abandonAudioFocus()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> pauseForTransientLoss(realPlayer)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> if (duckOnTransientFocusLoss) {
                synchronized(focusLock) { isDucking = true }
                volumeCoordinator.setDucking(true, DUCK_VOLUME_FACTOR)
            } else {
                pauseForTransientLoss(realPlayer)
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                var shouldPlay = false
                synchronized(focusLock) {
                    stopDuckingLocked()
                    if (isTransientLossActive) {
                        isTransientLossActive = false
                        if (playWhenReadyBeforeLoss) {
                            shouldPlay = true
                            playWhenReadyBeforeLoss = false
                        }
                    }
                    if (isDelayedFocusPending) {
                        isDelayedFocusPending = false
                        shouldPlay = true
                    }
                }
                if (shouldPlay) realPlayer.play()
            }
        }
    }

    fun requestAudioFocus(): Int {
        if (focusRequest == null) {
            val playbackAttributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(playbackAttributes)
                .setAcceptsDelayedFocusGain(true)
                .setOnAudioFocusChangeListener(audioFocusChangeListener, Handler(Looper.getMainLooper()))
                .build()
        }
        val result = audioManager.requestAudioFocus(focusRequest!!)
        val resultStr = when (result) {
            AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> "GRANTED"
            AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> "DELAYED"
            else -> "FAILED($result)"
        }
        LogManager.i(LogTag.PLAYBACK, "AudioFocus requested -> $resultStr")
        return result
    }

    fun releaseManualFocus() {
        if (isDefaultFocusHandling) return
        abandonAudioFocus()
        resetLossState()
    }

    fun abandonAudioFocus() {
        focusRequest?.let {
            val result = audioManager.abandonAudioFocusRequest(it)
            LogManager.i(LogTag.PLAYBACK, "AudioFocus abandoned (result=$result)")
        }
    }

    private companion object {
        const val DUCK_VOLUME_FACTOR = 0.2f
    }
}
