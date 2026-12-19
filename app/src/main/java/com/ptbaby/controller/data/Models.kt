package com.ptbaby.controller.data

data class AudioTrack(
    val id: String,
    val title: String,
    val uriString: String,
    val durationMs: Long = 0L
)

data class BleCommandPreset(
    val id: String,
    val label: String,
    val characteristicUuid: String,
    val hexPayload: String
)

data class BleLogEntry(
    val timestamp: String,
    val direction: String, // "RX", "TX", "INFO", "ERR"
    val characteristic: String,
    val message: String
)

data class AudioDeviceStatus(
    val isBtAudioConnected: Boolean = false,
    val isPtBabyConnected: Boolean = false,
    val connectedDeviceName: String = ""
)

enum class BleConnectionState {
    DISCONNECTED,
    SCANNING,
    CONNECTING,
    CONNECTED,
    DISCOVERING_SERVICES,
    READY
}

enum class RepeatModeOption(val label: String) {
    OFF("Off"),
    ALL("Loop All"),
    ONE("Loop One")
}
