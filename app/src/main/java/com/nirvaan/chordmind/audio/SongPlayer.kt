package com.nirvaan.chordmind.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.IOException

/** What the play bar shows. [error] is set if the file can't be played (its chords may still be shown). */
data class PlaybackState(
    val isReady: Boolean = false,
    val isPlaying: Boolean = false,
    val positionSeconds: Double = 0.0,
    val durationSeconds: Double = 0.0,
    val error: String? = null,
)

/**
 * Plays the chosen song with Android's built-in MediaPlayer. Call it from the main thread: MediaPlayer
 * reports back (ready, finished, error) on the thread that created it.
 */
class SongPlayer(private val context: Context, private val scope: CoroutineScope) {
    private var player: MediaPlayer? = null
    private var progressUpdates: Job? = null

    private val _state = MutableStateFlow(PlaybackState())
    val state: StateFlow<PlaybackState> = _state.asStateFlow()

    /** Gets [uri] ready to play, replacing any song already loaded. */
    fun load(uri: Uri) {
        release()
        val newPlayer = MediaPlayer()
        player = newPlayer
        newPlayer.setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build(),
        )
        newPlayer.setOnPreparedListener { _state.value = PlaybackState(isReady = true, durationSeconds = it.duration / 1000.0) }
        newPlayer.setOnCompletionListener {
            stopProgressUpdates()
            _state.update { it.copy(isPlaying = false, positionSeconds = it.durationSeconds) }
        }
        newPlayer.setOnErrorListener { _, _, _ ->
            fail()
            true
        }
        try {
            newPlayer.setDataSource(context, uri)
            newPlayer.prepareAsync()
        } catch (e: IOException) {
            fail()
        } catch (e: IllegalArgumentException) {
            fail()
        } catch (e: SecurityException) {
            fail()
        }
    }

    fun togglePlayPause() {
        val current = player ?: return
        if (!_state.value.isReady) return
        if (current.isPlaying) {
            pause()
        } else {
            current.start()
            _state.update { it.copy(isPlaying = true) }
            startProgressUpdates()
        }
    }

    fun pause() {
        val current = player ?: return
        // Before it's ready (still preparing) MediaPlayer can't be asked where it is, and nothing is playing yet.
        if (!_state.value.isReady) return
        if (current.isPlaying) current.pause()
        stopProgressUpdates()
        _state.update { it.copy(isPlaying = false, positionSeconds = current.currentPosition / 1000.0) }
    }

    fun seekTo(seconds: Double) {
        val current = player ?: return
        if (!_state.value.isReady) return
        val clamped = seconds.coerceIn(0.0, _state.value.durationSeconds)
        current.seekTo((clamped * 1000).toInt())
        _state.update { it.copy(positionSeconds = clamped) }
    }

    fun release() {
        stopProgressUpdates()
        player?.release()
        player = null
        _state.value = PlaybackState()
    }

    private fun fail() {
        release()
        _state.value = PlaybackState(error = "This file can't be played here, but its chords are below.")
    }

    /** MediaPlayer doesn't announce its position, so we check it 10 times a second while playing. */
    private fun startProgressUpdates() {
        stopProgressUpdates()
        progressUpdates = scope.launch {
            while (isActive) {
                player?.let { current -> _state.update { it.copy(positionSeconds = current.currentPosition / 1000.0) } }
                delay(PROGRESS_INTERVAL_MILLIS)
            }
        }
    }

    private fun stopProgressUpdates() {
        progressUpdates?.cancel()
        progressUpdates = null
    }

    private companion object {
        const val PROGRESS_INTERVAL_MILLIS = 100L
    }
}
