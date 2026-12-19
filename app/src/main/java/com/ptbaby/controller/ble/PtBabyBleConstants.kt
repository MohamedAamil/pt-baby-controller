package com.ptbaby.controller.ble

import java.util.UUID

object PtBabyBleConstants {
    const val CLASSIC_AUDIO_NAME = "PT-BABY"
    const val CLASSIC_AUDIO_ADDRESS = "D3:0F:34:9E:99:D7"

    const val BLE_DEVICE_NAME = "PT-BABY app"
    const val BLE_DEVICE_ADDRESS = "D3:0F:34:4C:74:83"

    val SERVICE_UUID: UUID = UUID.fromString("03b80e5a-ede8-4b33-a751-6ce34ec4c700")
    val CHAR_MIDI_WRITE_NOTIFY_UUID: UUID = UUID.fromString("7772e5db-3868-4112-a1a9-f2669d106bf3")
    val CHAR_ISSC_NOTIFY_UUID: UUID = UUID.fromString("49535343-8841-43f4-a8d4-ecbe34729bb3")
    val CHAR_ISSC_WRITE_UUID: UUID = UUID.fromString("49535343-4c8a-39b3-2f49-511cff073b7e")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    val WRITABLE_CHARS: List<Pair<String, String>> = listOf(
        CHAR_MIDI_WRITE_NOTIFY_UUID.toString() to "7772e5db (Write/Notify)",
        CHAR_ISSC_WRITE_UUID.toString() to "49535343-4c8a (UART Write)"
    )

    fun shortLabel(uuid: UUID?): String = when (uuid) {
        CHAR_MIDI_WRITE_NOTIFY_UUID -> "7772e5db"
        CHAR_ISSC_NOTIFY_UUID -> "49535343-8841"
        CHAR_ISSC_WRITE_UUID -> "49535343-4c8a"
        else -> uuid?.toString()?.take(8) ?: "unknown"
    }

    fun parseHex(input: String): ByteArray? {
        val cleaned = input
            .replace("0x", "", ignoreCase = true)
            .replace(Regex("[\\s,:-]+"), "")
        if (cleaned.isEmpty() || cleaned.length % 2 != 0) return null
        if (!cleaned.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }) return null
        return ByteArray(cleaned.length / 2) { i ->
            cleaned.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }

    fun ByteArray.toPrettyHex(): String =
        joinToString(" ") { b -> "%02X".format(b) }

    fun ByteArray.toPrintableAscii(): String =
        map { b ->
            val c = b.toInt() and 0xFF
            if (c in 32..126) c.toChar() else '.'
        }.joinToString("")
}
