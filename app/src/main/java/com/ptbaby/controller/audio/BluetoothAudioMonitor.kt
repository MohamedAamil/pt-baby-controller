package com.ptbaby.controller.audio

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import com.ptbaby.controller.data.AudioDeviceStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class BluetoothAudioMonitor(context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val _status = MutableStateFlow(readCurrentStatus())
    val status: StateFlow<AudioDeviceStatus> = _status.asStateFlow()

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>?) {
            _status.value = readCurrentStatus()
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>?) {
            _status.value = readCurrentStatus()
        }
    }

    fun start() {
        _status.value = readCurrentStatus()
        audioManager.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
    }

    fun refresh() {
        _status.value = readCurrentStatus()
    }

    fun stop() {
        audioManager.unregisterAudioDeviceCallback(callback)
    }

    private fun readCurrentStatus(): AudioDeviceStatus {
        val outputs = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val btDevices = outputs.filter { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        if (btDevices.isEmpty()) {
            return AudioDeviceStatus()
        }
        val ptBaby = btDevices.firstOrNull {
            it.productName?.toString()?.contains("pt-baby", ignoreCase = true) == true
        }
        val chosen = ptBaby ?: btDevices.first()
        return AudioDeviceStatus(
            isBtAudioConnected = true,
            isPtBabyConnected = ptBaby != null,
            connectedDeviceName = chosen.productName?.toString().orEmpty().ifBlank { "Bluetooth Audio" }
        )
    }
}
