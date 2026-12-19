package com.ptbaby.controller.audio

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.ptbaby.controller.data.AudioTrack
import com.ptbaby.controller.data.RepeatModeOption
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlaybackUiState(
    val isConnected: Boolean = false,
    val isPlaying: Boolean = false,
    val currentIndex: Int = -1,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val repeatMode: RepeatModeOption = RepeatModeOption.ALL,
    val shuffleEnabled: Boolean = false,
    val errorMessage: String? = null
)

class PlayerController(
    context: Context,
    private val scope: CoroutineScope
) {
    private val appContext = context.applicationContext
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var progressJob: Job? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var baseVolume = 0.7f
    private var fadeMultiplier = 1.0f
    private var pendingTracks: List<AudioTrack>? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncState()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            syncState()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncState()
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            syncState()
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            syncState()
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.value = _state.value.copy(errorMessage = "Playback error: ${error.errorCodeName}")
        }
    }

    fun connect(initialTracks: List<AudioTrack>, initialVolume: Float) {
        baseVolume = initialVolume.coerceIn(0f, 1f)
        pendingTracks = initialTracks

        val sessionToken = SessionToken(
            appContext,
            ComponentName(appContext, LullabyPlaybackService::class.java)
        )
        val future = MediaController.Builder(appContext, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                try {
                    val mc = future.get()
                    controller = mc
                    mc.addListener(playerListener)
                    mc.repeatMode = Player.REPEAT_MODE_ALL
                    applyEffectiveVolume()

                    val tracksToLoad = pendingTracks
                    if (mc.mediaItemCount == 0 && !tracksToLoad.isNullOrEmpty()) {
                        setPlaylist(tracksToLoad, startIndex = 0, playImmediately = false)
                    }
                    syncState()
                    startProgressPolling()
                } catch (e: Exception) {
                    _state.value = _state.value.copy(errorMessage = "Player service error: ${e.message}")
                }
            },
            ContextCompat.getMainExecutor(appContext)
        )
    }

    fun setPlaylist(tracks: List<AudioTrack>, startIndex: Int = 0, playImmediately: Boolean = false) {
        pendingTracks = tracks
        val mc = controller ?: return
        val items = tracks.map { track ->
            MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(Uri.parse(track.uriString))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(track.title)
                        .setArtist("PT-Baby Lullabies")
                        .build()
                )
                .build()
        }
        val currentIdx = mc.currentMediaItemIndex
        val currentPos = mc.currentPosition
        val wasPlaying = mc.isPlaying

        if (items.isEmpty()) {
            mc.stop()
            mc.clearMediaItems()
        } else {
            val safeIdx = startIndex.coerceIn(0, items.lastIndex)
            mc.setMediaItems(items, safeIdx, if (!playImmediately && safeIdx == currentIdx) currentPos else 0L)
            mc.prepare()
            if (playImmediately || wasPlaying) {
                mc.play()
            }
        }
        syncState()
    }

    fun playTrackAt(index: Int, tracks: List<AudioTrack>) {
        val mc = controller ?: return
        if (mc.mediaItemCount != tracks.size) {
            setPlaylist(tracks, startIndex = index, playImmediately = true)
            return
        }
        if (index in 0 until mc.mediaItemCount) {
            mc.seekTo(index, 0L)
            mc.prepare()
            mc.play()
            syncState()
        }
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (mc.mediaItemCount == 0) return
        if (mc.isPlaying) {
            mc.pause()
        } else {
            mc.prepare()
            mc.play()
        }
        syncState()
    }

    fun pause() {
        controller?.pause()
        syncState()
    }

    fun skipNext() {
        val mc = controller ?: return
        if (mc.hasNextMediaItem()) {
            mc.seekToNextMediaItem()
        } else if (mc.mediaItemCount > 0) {
            mc.seekTo(0, 0L)
        }
        syncState()
    }

    fun skipPrevious() {
        val mc = controller ?: return
        if (mc.currentPosition > 3000L) {
            mc.seekTo(0L)
        } else if (mc.hasPreviousMediaItem()) {
            mc.seekToPreviousMediaItem()
        } else if (mc.mediaItemCount > 0) {
            mc.seekTo(mc.mediaItemCount - 1, 0L)
        }
        syncState()
    }

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
        syncState()
    }

    fun cycleRepeatMode() {
        val mc = controller ?: return
        mc.repeatMode = when (mc.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        syncState()
    }

    fun toggleShuffle() {
        val mc = controller ?: return
        mc.shuffleModeEnabled = !mc.shuffleModeEnabled
        syncState()
    }

    fun setBaseVolume(volume: Float) {
        baseVolume = volume.coerceIn(0f, 1f)
        applyEffectiveVolume()
    }

    fun setFadeMultiplier(multiplier: Float) {
        fadeMultiplier = multiplier.coerceIn(0f, 1f)
        applyEffectiveVolume()
    }

    fun clearError() {
        _state.value = _state.value.copy(errorMessage = null)
    }

    private fun applyEffectiveVolume() {
        controller?.volume = (baseVolume * fadeMultiplier).coerceIn(0f, 1f)
    }

    private fun syncState() {
        val mc = controller
        if (mc == null) {
            _state.value = PlaybackUiState()
            return
        }
        val repeatOption = when (mc.repeatMode) {
            Player.REPEAT_MODE_ONE -> RepeatModeOption.ONE
            Player.REPEAT_MODE_ALL -> RepeatModeOption.ALL
            else -> RepeatModeOption.OFF
        }
        _state.value = _state.value.copy(
            isConnected = true,
            isPlaying = mc.isPlaying,
            currentIndex = if (mc.mediaItemCount > 0) mc.currentMediaItemIndex else -1,
            currentPositionMs = mc.currentPosition.coerceAtLeast(0L),
            durationMs = mc.duration.coerceAtLeast(0L),
            repeatMode = repeatOption,
            shuffleEnabled = mc.shuffleModeEnabled
        )
    }

    private fun startProgressPolling() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (isActive) {
                val mc = controller
                if (mc != null && mc.isPlaying) {
                    _state.value = _state.value.copy(
                        currentPositionMs = mc.currentPosition.coerceAtLeast(0L),
                        durationMs = mc.duration.coerceAtLeast(0L)
                    )
                }
                delay(500)
            }
        }
    }

    fun release() {
        progressJob?.cancel()
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        controller = null
    }
}
