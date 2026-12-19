package com.ptbaby.controller.ui

import android.app.Application
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ptbaby.controller.audio.BluetoothAudioMonitor
import com.ptbaby.controller.audio.PlaybackUiState
import com.ptbaby.controller.audio.PlayerController
import com.ptbaby.controller.ble.PtBabyBleManager
import com.ptbaby.controller.data.AppPreferences
import com.ptbaby.controller.data.AudioDeviceStatus
import com.ptbaby.controller.data.AudioTrack
import com.ptbaby.controller.data.BleCommandPreset
import com.ptbaby.controller.data.BleConnectionState
import com.ptbaby.controller.data.BleLogEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = AppPreferences(application)
    private val btAudioMonitor = BluetoothAudioMonitor(application)
    private val playerController = PlayerController(application, viewModelScope)
    val bleManager = PtBabyBleManager(application)

    private val _tracks = MutableStateFlow(prefs.loadTracks())
    val tracks: StateFlow<List<AudioTrack>> = _tracks.asStateFlow()

    private val _presets = MutableStateFlow(prefs.loadPresets())
    val presets: StateFlow<List<BleCommandPreset>> = _presets.asStateFlow()

    private val _volume = MutableStateFlow(prefs.loadVolume())
    val volume: StateFlow<Float> = _volume.asStateFlow()

    private val _babyVolumeCap = MutableStateFlow(prefs.loadBabyVolumeCap())
    val babyVolumeCap: StateFlow<Boolean> = _babyVolumeCap.asStateFlow()

    private val _fadeOutSeconds = MutableStateFlow(prefs.loadFadeOutSeconds())
    val fadeOutSeconds: StateFlow<Int> = _fadeOutSeconds.asStateFlow()

    private val _sleepRemainingSeconds = MutableStateFlow<Int?>(null)
    val sleepRemainingSeconds: StateFlow<Int?> = _sleepRemainingSeconds.asStateFlow()

    private val _isFadingOut = MutableStateFlow(false)
    val isFadingOut: StateFlow<Boolean> = _isFadingOut.asStateFlow()

    val playbackState: StateFlow<PlaybackUiState> = playerController.state
    val audioDeviceStatus: StateFlow<AudioDeviceStatus> = btAudioMonitor.status
    val bleState: StateFlow<BleConnectionState> = bleManager.connectionState
    val bleDeviceLabel: StateFlow<String> = bleManager.connectedDeviceLabel
    val bleDiscovered: StateFlow<List<Pair<String, String>>> = bleManager.discoveredDevices
    val bleLogs: StateFlow<List<BleLogEntry>> = bleManager.logs

    private var sleepTimerJob: Job? = null

    init {
        btAudioMonitor.start()
        val effectiveVol = cappedVolume(_volume.value, _babyVolumeCap.value)
        playerController.connect(_tracks.value, effectiveVol)
    }

    private fun cappedVolume(raw: Float, capEnabled: Boolean): Float =
        if (capEnabled) raw.coerceAtMost(BABY_SAFE_CAP) else raw

    fun refreshAudioDevices() {
        btAudioMonitor.refresh()
    }

    fun addAudioFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val resolver = getApplication<Application>().contentResolver
            val imported = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    runCatching {
                        resolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    buildTrackFromUri(uri)
                }
            }
            appendTracks(imported)
        }
    }

    fun addAudioFolder(treeUri: Uri) {
        viewModelScope.launch {
            val resolver = getApplication<Application>().contentResolver
            runCatching {
                resolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val imported = withContext(Dispatchers.IO) {
                val root = DocumentFile.fromTreeUri(getApplication(), treeUri) ?: return@withContext emptyList()
                val collected = mutableListOf<AudioTrack>()
                collectAudioDocs(root, collected, depth = 0)
                collected
            }
            appendTracks(imported)
        }
    }

    private fun collectAudioDocs(dir: DocumentFile, out: MutableList<AudioTrack>, depth: Int) {
        if (depth > 3 || out.size >= 200) return
        dir.listFiles().sortedBy { it.name?.lowercase() }.forEach { doc ->
            if (doc.isDirectory) {
                collectAudioDocs(doc, out, depth + 1)
            } else if (doc.isFile && isAudioDocument(doc)) {
                val title = doc.name?.substringBeforeLast('.') ?: "Audio Track"
                val duration = extractDurationMs(doc.uri)
                out.add(
                    AudioTrack(
                        id = UUID.randomUUID().toString(),
                        title = title,
                        uriString = doc.uri.toString(),
                        durationMs = duration
                    )
                )
            }
        }
    }

    private fun isAudioDocument(doc: DocumentFile): Boolean {
        val mime = doc.type.orEmpty()
        if (mime.startsWith("audio/")) return true
        val name = doc.name.orEmpty().lowercase()
        return AUDIO_EXTENSIONS.any { name.endsWith(it) }
    }

    private fun buildTrackFromUri(uri: Uri): AudioTrack {
        val displayName = queryDisplayName(uri)
            ?.substringBeforeLast('.')
            ?.ifBlank { null }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
            ?: "Lullaby"
        val duration = extractDurationMs(uri)
        return AudioTrack(
            id = UUID.randomUUID().toString(),
            title = displayName,
            uriString = uri.toString(),
            durationMs = duration
        )
    }

    private fun queryDisplayName(uri: Uri): String? {
        val resolver = getApplication<Application>().contentResolver
        return runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    private fun extractDurationMs(uri: Uri): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(getApplication(), uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (_: Exception) {
            0L
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun appendTracks(newTracks: List<AudioTrack>) {
        if (newTracks.isEmpty()) return
        val existingUris = _tracks.value.map { it.uriString }.toSet()
        val unique = newTracks.filterNot { it.uriString in existingUris }
        if (unique.isEmpty()) return
        val updated = _tracks.value + unique
        _tracks.value = updated
        prefs.saveTracks(updated)
        playerController.setPlaylist(updated, startIndex = playbackState.value.currentIndex.coerceAtLeast(0), playImmediately = false)
    }

    fun removeTrack(trackId: String) {
        val updated = _tracks.value.filterNot { it.id == trackId }
        _tracks.value = updated
        prefs.saveTracks(updated)
        playerController.setPlaylist(updated, startIndex = 0, playImmediately = false)
    }

    fun clearPlaylist() {
        _tracks.value = emptyList()
        prefs.saveTracks(emptyList())
        playerController.setPlaylist(emptyList())
    }

    fun playTrackAt(index: Int) {
        playerController.playTrackAt(index, _tracks.value)
    }

    fun togglePlayPause() = playerController.togglePlayPause()
    fun skipNext() = playerController.skipNext()
    fun skipPrevious() = playerController.skipPrevious()
    fun seekTo(ms: Long) = playerController.seekTo(ms)
    fun cycleRepeatMode() = playerController.cycleRepeatMode()
    fun toggleShuffle() = playerController.toggleShuffle()
    fun clearPlaybackError() = playerController.clearError()

    fun setVolume(newVol: Float) {
        val clamped = newVol.coerceIn(0f, 1f)
        _volume.value = clamped
        prefs.saveVolume(clamped)
        playerController.setBaseVolume(cappedVolume(clamped, _babyVolumeCap.value))
    }

    fun setBabyVolumeCap(enabled: Boolean) {
        _babyVolumeCap.value = enabled
        prefs.saveBabyVolumeCap(enabled)
        playerController.setBaseVolume(cappedVolume(_volume.value, enabled))
    }

    fun setFadeOutSeconds(seconds: Int) {
        _fadeOutSeconds.value = seconds.coerceIn(0, 300)
        prefs.saveFadeOutSeconds(_fadeOutSeconds.value)
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _sleepRemainingSeconds.value = null
            _isFadingOut.value = false
            playerController.setFadeMultiplier(1.0f)
            return
        }
        val totalSeconds = minutes * 60
        _sleepRemainingSeconds.value = totalSeconds
        _isFadingOut.value = false
        playerController.setFadeMultiplier(1.0f)

        sleepTimerJob = viewModelScope.launch {
            var remaining = totalSeconds
            while (isActive && remaining > 0) {
                delay(1000L)
                remaining -= 1
                _sleepRemainingSeconds.value = remaining
                val fadeWindow = _fadeOutSeconds.value
                if (fadeWindow > 0 && remaining <= fadeWindow) {
                    _isFadingOut.value = true
                    val factor = (remaining.toFloat() / fadeWindow.toFloat()).coerceIn(0f, 1f)
                    playerController.setFadeMultiplier(factor)
                }
            }
            if (isActive && remaining <= 0) {
                playerController.pause()
                delay(300L)
                playerController.setFadeMultiplier(1.0f)
                _sleepRemainingSeconds.value = null
                _isFadingOut.value = false
            }
        }
    }

    fun cancelSleepTimer() = startSleepTimer(0)

    fun saveBlePreset(label: String, charUuid: String, hexPayload: String) {
        if (label.isBlank() || hexPayload.isBlank()) return
        val preset = BleCommandPreset(
            id = UUID.randomUUID().toString(),
            label = label.trim(),
            characteristicUuid = charUuid,
            hexPayload = hexPayload.trim().uppercase()
        )
        val updated = _presets.value + preset
        _presets.value = updated
        prefs.savePresets(updated)
    }

    fun removeBlePreset(id: String) {
        val updated = _presets.value.filterNot { it.id == id }
        _presets.value = updated
        prefs.savePresets(updated)
    }

    fun connectBlePreferred() {
        bleManager.scanAndConnect(prefs.loadLastBleAddress())
    }

    fun connectBleAddress(address: String) {
        prefs.saveLastBleAddress(address)
        bleManager.connectByAddress(address)
    }

    override fun onCleared() {
        sleepTimerJob?.cancel()
        btAudioMonitor.stop()
        playerController.release()
        bleManager.disconnect()
        super.onCleared()
    }

    companion object {
        private const val BABY_SAFE_CAP = 0.70f
        private val AUDIO_EXTENSIONS = listOf(".mp3", ".m4a", ".wav", ".ogg", ".flac", ".aac", ".opus")
    }
}
