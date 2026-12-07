@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package de.lwp2070809.speculonic.playback

import android.Manifest
import android.bluetooth.BluetoothA2dp
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import androidx.annotation.RequiresPermission
import androidx.core.content.ContextCompat
import de.lwp2070809.speculonic.util.LogManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

class BluetoothCarDeviceDetector(
    private val context: Context,
    private val serviceScope: CoroutineScope,
    private val onCarConnected: () -> Unit,
    private val onCarDisconnected: () -> Unit = {}
) {
    private val audioManager by lazy { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    private val bluetoothManager by lazy { context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager }

    @Volatile
    var carBluetoothEnabled = false

    @Volatile
    var bluetoothCarDeviceNames: Set<String> = emptySet()
        set(value) {
            if (field == value) return
            field = value
            serviceScope.launch {
                refreshConnectionState(cancelPending = true, notifyOnAlreadyConnected = false)
            }
        }

    private val _carConnectionState = MutableStateFlow(false)
    val carConnectionState = _carConnectionState.asStateFlow()

    private val isInitialized = AtomicBoolean(false)

    @Volatile
    private var bluetoothA2dp: BluetoothA2dp? = null

    private val bluetoothProfileListener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (profile == BluetoothProfile.A2DP) {
                if (!isInitialized.get()) {
                    runCatching { bluetoothManager.adapter?.closeProfileProxy(BluetoothProfile.A2DP, proxy) }
                    return
                }
                bluetoothA2dp = proxy as BluetoothA2dp
                LogManager.d("BluetoothCarDeviceDetector: A2DP Profile connected.")
                checkConnectionState(notifyOnConnect = true)
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (profile == BluetoothProfile.A2DP) {
                bluetoothA2dp = null
                LogManager.d("BluetoothCarDeviceDetector: A2DP Profile disconnected.")
                checkConnectionState()
            }
        }
    }

    private var audioDeviceCallback: AudioDeviceCallback? = null
    private var audioSettleJob: Job? = null
    private var connectionDebounceJob: Job? = null
    private val stateMutex = Mutex()

    private fun hasBluetoothConnectPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED

    private fun cancelPendingJobs() {
        audioSettleJob?.cancel()
        audioSettleJob = null
        connectionDebounceJob?.cancel()
        connectionDebounceJob = null
    }

    fun init() {
        if (!hasBluetoothConnectPermission()) {
            LogManager.w("BluetoothCarDeviceDetector: Missing BLUETOOTH_CONNECT permission, skipping initialization.")
            return
        }
        if (isInitialized.getAndSet(true)) return
        try {
            bluetoothManager.adapter?.getProfileProxy(context, bluetoothProfileListener, BluetoothProfile.A2DP)
            audioDeviceCallback = object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
                    checkConnectionState()
                    if (addedDevices?.any(::isSupportedBluetoothOutput) != true) return
                    audioSettleJob?.cancel()
                    audioSettleJob = serviceScope.launch {
                        delay(AUDIO_DEVICE_SETTLE_DELAY_MS)
                        refreshConnectionState(
                            cancelPending = false,
                            notifyOnAlreadyConnected = true,
                            logMessage = "BluetoothCarDeviceDetector: Car Bluetooth audio device mounted."
                        )
                    }
                }

                override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) = checkConnectionState()
            }
            audioManager.registerAudioDeviceCallback(audioDeviceCallback, null)
        } catch (e: SecurityException) {
            LogManager.w("BluetoothCarDeviceDetector: init missing permission", e)
            rollbackFailedInit()
        } catch (e: Exception) {
            LogManager.e("BluetoothCarDeviceDetector: Failed to init", e)
            rollbackFailedInit()
        }
    }

    private fun rollbackFailedInit() {
        isInitialized.set(false)
        audioDeviceCallback?.let {
            runCatching { audioManager.unregisterAudioDeviceCallback(it) }
            audioDeviceCallback = null
        }
        bluetoothA2dp?.let {
            runCatching { bluetoothManager.adapter?.closeProfileProxy(BluetoothProfile.A2DP, it) }
            bluetoothA2dp = null
        }
    }

    fun release(notifyDisconnect: Boolean = true) {
        if (!isInitialized.getAndSet(false)) return
        cancelPendingJobs()
        try {
            audioDeviceCallback?.let {
                audioManager.unregisterAudioDeviceCallback(it)
                audioDeviceCallback = null
            }
            bluetoothA2dp?.let {
                bluetoothManager.adapter?.closeProfileProxy(BluetoothProfile.A2DP, it)
            }
        } catch (_: Exception) {
        }
        bluetoothA2dp = null
        val wasConnected = _carConnectionState.value
        _carConnectionState.value = false
        if (notifyDisconnect && wasConnected) onCarDisconnected()
    }

    private suspend fun refreshConnectionState(
        cancelPending: Boolean,
        notifyOnAlreadyConnected: Boolean,
        notifyConnect: Boolean = true,
        logMessage: String? = null
    ) {
        stateMutex.withLock {
            if (cancelPending) cancelPendingJobs()
            if (!isInitialized.get()) return
            val wasConnected = _carConnectionState.value
            val isNowConnected = if (carBluetoothEnabled) probeCarBluetoothConnected() else false
            if (!isInitialized.get()) return
            _carConnectionState.value = isNowConnected
            val shouldNotifyConnect = notifyConnect && carBluetoothEnabled && isNowConnected
            if (shouldNotifyConnect && (notifyOnAlreadyConnected || !wasConnected)) {
                logMessage?.let { LogManager.i(it) }
                onCarConnected()
            } else if (wasConnected && !isNowConnected) {
                onCarDisconnected()
            }
        }
    }

    fun checkConnectionState(notifyOnConnect: Boolean = false) {
        serviceScope.launch {
            stateMutex.withLock {
                if (!isInitialized.get()) return@withLock
                connectionDebounceJob?.cancel()
                val wasConnected = _carConnectionState.value
                val isConnected = probeCarBluetoothConnected()
                if (!isInitialized.get()) return@withLock
                if (isConnected) {
                    _carConnectionState.value = true
                    val canNotify = notifyOnConnect && !wasConnected && carBluetoothEnabled
                    if (canNotify && audioSettleJob?.isActive != true) {
                        onCarConnected()
                    }
                } else {
                    connectionDebounceJob = serviceScope.launch {
                        delay(DISCONNECT_DEBOUNCE_MS)
                        refreshConnectionState(cancelPending = false, notifyOnAlreadyConnected = false, notifyConnect = false)
                    }
                }
            }
        }
    }

    // 热路径统一读取内存状态缓存，避免高频切歌与歌词推送触发跨进程蓝牙 Binder IPC
    fun isCarBluetoothConnected(): Boolean = _carConnectionState.value

    private suspend fun probeCarBluetoothConnected(): Boolean = withContext(Dispatchers.IO) {
        if (!carBluetoothEnabled) return@withContext false
        val a2dp = bluetoothA2dp ?: return@withContext false
        val hasBluetoothOutput = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any(::isSupportedBluetoothOutput)
        if (!hasBluetoothOutput) return@withContext false

        val customNames = bluetoothCarDeviceNames
        try {
            a2dp.connectedDevices.orEmpty().any { device -> device != null && isCarAudioDevice(device, customNames) }
        } catch (_: SecurityException) {
            LogManager.w(
                "BluetoothCarDeviceDetector: SecurityException - Missing " +
                    "android.Manifest.permission.BLUETOOTH_CONNECT permission, car Bluetooth features will be disabled."
            )
            false
        } catch (e: Exception) {
            LogManager.e("BluetoothCarDeviceDetector: Error identifying bluetooth device", e)
            false
        }
    }

    private fun isSupportedBluetoothOutput(device: AudioDeviceInfo): Boolean =
        device.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
            device.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
            device.type == AudioDeviceInfo.TYPE_BLE_SPEAKER

    @RequiresPermission(Manifest.permission.BLUETOOTH_CONNECT)
    private fun isCarAudioDevice(device: BluetoothDevice, customNames: Set<String>): Boolean {
        val name = try { device.name ?: "" } catch (_: Exception) { "" }
        if (name in customNames) return true

        val deviceClass = device.bluetoothClass
        val classInt = deviceClass?.deviceClass ?: -1
        if (classInt == BluetoothClass.Device.AUDIO_VIDEO_CAR_AUDIO) return true

        val majorClassInt = deviceClass?.majorDeviceClass ?: -1
        return majorClassInt == BluetoothClass.Device.Major.AUDIO_VIDEO &&
            classInt in AMBIGUOUS_AUDIO_DEVICE_CLASSES &&
            BluetoothConstants.matchesCarKeyword(name.lowercase())
    }

    private companion object {
        const val AUDIO_DEVICE_SETTLE_DELAY_MS = 1500L
        const val DISCONNECT_DEBOUNCE_MS = 500L
        val AMBIGUOUS_AUDIO_DEVICE_CLASSES = setOf(1052, 1032)
    }
}
