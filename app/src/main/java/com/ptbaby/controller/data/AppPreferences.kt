package com.ptbaby.controller.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

class AppPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadTracks(): List<AudioTrack> {
        val raw = prefs.getString(KEY_TRACKS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        AudioTrack(
                            id = obj.getString("id"),
                            title = obj.getString("title"),
                            uriString = obj.getString("uri"),
                            durationMs = obj.optLong("durationMs", 0L)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveTracks(tracks: List<AudioTrack>) {
        val arr = JSONArray()
        tracks.forEach { t ->
            arr.put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("uri", t.uriString)
                    .put("durationMs", t.durationMs)
            )
        }
        prefs.edit().putString(KEY_TRACKS, arr.toString()).apply()
    }

    fun loadPresets(): List<BleCommandPreset> {
        val raw = prefs.getString(KEY_BLE_PRESETS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    add(
                        BleCommandPreset(
                            id = obj.getString("id"),
                            label = obj.getString("label"),
                            characteristicUuid = obj.getString("charUuid"),
                            hexPayload = obj.getString("hex")
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun savePresets(presets: List<BleCommandPreset>) {
        val arr = JSONArray()
        presets.forEach { p ->
            arr.put(
                JSONObject()
                    .put("id", p.id)
                    .put("label", p.label)
                    .put("charUuid", p.characteristicUuid)
                    .put("hex", p.hexPayload)
            )
        }
        prefs.edit().putString(KEY_BLE_PRESETS, arr.toString()).apply()
    }

    fun loadVolume(): Float = prefs.getFloat(KEY_VOLUME, 0.7f).coerceIn(0f, 1f)
    fun saveVolume(volume: Float) = prefs.edit().putFloat(KEY_VOLUME, volume.coerceIn(0f, 1f)).apply()

    fun loadBabyVolumeCap(): Boolean = prefs.getBoolean(KEY_VOLUME_CAP, true)
    fun saveBabyVolumeCap(enabled: Boolean) = prefs.edit().putBoolean(KEY_VOLUME_CAP, enabled).apply()

    fun loadFadeOutSeconds(): Int = prefs.getInt(KEY_FADE_SECONDS, 60)
    fun saveFadeOutSeconds(seconds: Int) = prefs.edit().putInt(KEY_FADE_SECONDS, seconds).apply()

    fun loadLastBleAddress(): String = prefs.getString(KEY_LAST_BLE_ADDR, DEFAULT_BLE_MAC) ?: DEFAULT_BLE_MAC
    fun saveLastBleAddress(address: String) = prefs.edit().putString(KEY_LAST_BLE_ADDR, address).apply()

    companion object {
        private const val PREFS_NAME = "pt_baby_controller_prefs"
        private const val KEY_TRACKS = "saved_tracks"
        private const val KEY_BLE_PRESETS = "ble_command_presets"
        private const val KEY_VOLUME = "player_volume"
        private const val KEY_VOLUME_CAP = "baby_volume_cap"
        private const val KEY_FADE_SECONDS = "fade_out_seconds"
        private const val KEY_LAST_BLE_ADDR = "last_ble_addr"
        const val DEFAULT_BLE_MAC = "D3:0F:34:4C:74:83"
    }
}
