package com.nirvaan.chordmind.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.nirvaan.chordmind.audio.AudioDecoder
import com.nirvaan.chordmind.audio.AudioDecodingException
import com.nirvaan.chordmind.audio.PlaybackState
import com.nirvaan.chordmind.audio.SongPlayer
import com.nirvaan.chordmind.chords.CapoAdvisor
import com.nirvaan.chordmind.chords.Chord
import com.nirvaan.chordmind.chords.ChordModel
import com.nirvaan.chordmind.chords.ChordSegment
import com.nirvaan.chordmind.chords.withFix
import com.nirvaan.chordmind.library.SavedSong
import com.nirvaan.chordmind.library.SongLibrary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

/** Everything the chord screen can be showing. */
sealed interface AnalysisUiState {
    data object NoFileChosen : AnalysisUiState
    data class Analyzing(val fileName: String) : AnalysisUiState
    /** [detectedSegments] are the chords as first detected; [segments] include the user's fixes. */
    data class Done(
        val uri: String,
        val fileName: String,
        val durationSeconds: Double,
        val segments: List<ChordSegment>,
        val detectedSegments: List<ChordSegment>,
    ) : AnalysisUiState {
        val hasFixes: Boolean get() = segments != detectedSegments
    }
    data class Failed(val fileName: String, val message: String) : AnalysisUiState
}

/** The user's capo choices: which fret the capo is on (0 = none) and whether to steer away from barre chords. */
data class CapoSettings(val selectedFret: Int = 0, val avoidBarreChords: Boolean = true)

/**
 * Holds the screen's state and does the slow work (decoding + the chord model) off the main thread,
 * so the app stays responsive. Lives across screen rotations, unlike the composables.
 */
class ChordAnalysisViewModel(application: Application) : AndroidViewModel(application) {
    private val decoder = AudioDecoder(application)
    private val chordModelLoader = lazy { ChordModel.load(application) } // loaded on first use, off the main thread
    private val chordModel by chordModelLoader
    private val player = SongPlayer(application, viewModelScope)
    private val analysis = ReplaceableJob(viewModelScope)

    private val _uiState = MutableStateFlow<AnalysisUiState>(AnalysisUiState.NoFileChosen)
    val uiState: StateFlow<AnalysisUiState> = _uiState.asStateFlow()

    private val _capoSettings = MutableStateFlow(CapoSettings())
    val capoSettings: StateFlow<CapoSettings> = _capoSettings.asStateFlow()

    val playback: StateFlow<PlaybackState> = player.state

    /** Library reads and writes happen one at a time, off the main thread. */
    private val libraryThread = Dispatchers.IO.limitedParallelism(1)
    private val library by lazy { SongLibrary(File(application.filesDir, LIBRARY_FILE)) }
    private val _songs = MutableStateFlow<List<SavedSong>>(emptyList())
    val songs: StateFlow<List<SavedSong>> = _songs.asStateFlow()

    init {
        changeLibrary { }
    }

    fun selectCapoFret(fret: Int) {
        _capoSettings.value = _capoSettings.value.copy(selectedFret = fret)
        val done = _uiState.value as? AnalysisUiState.Done ?: return
        changeLibrary { it.update(done.uri) { song -> song.copy(capoFret = fret) } }
    }

    fun setFavourite(uri: String, isFavourite: Boolean) = changeLibrary { it.setFavourite(uri, isFavourite) }

    fun removeSong(uri: String) {
        changeLibrary { it.remove(uri) }
        // Android only keeps a few hundred of these per app, so give back the ones we no longer need.
        try {
            getApplication<Application>().contentResolver.releasePersistableUriPermission(uri.toUri(), Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            // We never got lasting access to this file, so there's nothing to give back.
        }
    }

    /** Goes back to the song list. */
    fun closeSong() {
        analysis.cancel()
        player.release()
        _uiState.value = AnalysisUiState.NoFileChosen
    }

    /** Opens a song from the library with its saved chords and capo, straight away. */
    fun openSaved(song: SavedSong) {
        analysis.cancel()
        player.load(song.uri.toUri())
        _capoSettings.value = _capoSettings.value.copy(selectedFret = song.capoFret)
        _uiState.value = AnalysisUiState.Done(song.uri, song.fileName, song.durationSeconds, song.segments, song.detectedSegments)
        changeLibrary { it.update(song.uri) { saved -> saved.copy(lastOpenedMillis = System.currentTimeMillis()) } }
    }

    /**
     * Runs [change] on the library off the main thread, then refreshes the song list. If the file can't be
     * written (say the phone is full) the change still shows for now and is saved with the next one.
     */
    private fun changeLibrary(change: (SongLibrary) -> Unit) {
        viewModelScope.launch {
            _songs.value = withContext(libraryThread) {
                try {
                    change(library)
                } catch (e: IOException) {
                    // Keep going: the library in memory already has the change.
                }
                library.all()
            }
        }
    }

    fun setAvoidBarreChords(avoid: Boolean) {
        _capoSettings.value = _capoSettings.value.copy(avoidBarreChords = avoid)
    }

    fun togglePlayback() = player.togglePlayPause()

    fun seekTo(seconds: Double) = player.seekTo(seconds)

    /** Changes the chord at [index] (or, if [everywhere], every chord the same as it) to [replacement]. */
    fun fixChord(index: Int, replacement: Chord, everywhere: Boolean) {
        val done = _uiState.value as? AnalysisUiState.Done ?: return
        if (index !in done.segments.indices) return
        val fixed = done.segments.withFix(index, replacement, everywhere)
        _uiState.value = done.copy(segments = fixed)
        changeLibrary { it.update(done.uri) { song -> song.copy(segments = fixed) } }
    }

    /** Puts back the chords as first detected, undoing every fix to this song. */
    fun resetFixes() {
        val done = _uiState.value as? AnalysisUiState.Done ?: return
        _uiState.value = done.copy(segments = done.detectedSegments)
        changeLibrary { it.update(done.uri) { song -> song.copy(segments = done.detectedSegments) } }
    }

    fun pausePlayback() = player.pause()

    /**
     * Opens a file the user picked: from the library if it's already there, otherwise works out its chords
     * and saves them. Asks to keep permission to read the file, so the library can play it after a restart.
     */
    fun analyze(uri: Uri) {
        keepPermission(uri)
        analysis.launch {
            val saved = withContext(libraryThread) { library.find(uri.toString()) }
            if (saved != null) openSaved(saved) else analyzeNew(uri)
        }
    }

    private fun analyzeNew(uri: Uri) {
        val fileName = displayName(uri)
        _capoSettings.value = _capoSettings.value.copy(selectedFret = 0)
        _uiState.value = AnalysisUiState.Analyzing(fileName)
        player.load(uri) // gets ready to play while the chords are worked out
        analysis.launch {
            _uiState.value = try {
                val (audio, segments) = withContext(Dispatchers.Default) {
                    val audio = decoder.decode(uri)
                    audio to chordModel.detect(audio.samples, audio.sampleRate)
                }
                // Start on the starred easiest capo; after this the choice is the user's.
                val easiestFret = CapoAdvisor.easiestFret(segments, _capoSettings.value.avoidBarreChords)
                _capoSettings.value = _capoSettings.value.copy(selectedFret = easiestFret)
                val song = SavedSong(
                    uri.toString(), fileName, audio.durationSeconds, segments, easiestFret,
                    isFavourite = false, lastOpenedMillis = System.currentTimeMillis(), detectedSegments = segments,
                )
                changeLibrary { it.save(song) }
                AnalysisUiState.Done(song.uri, fileName, audio.durationSeconds, segments, segments)
            } catch (e: AudioDecodingException) {
                player.release()
                AnalysisUiState.Failed(fileName, e.message ?: "Couldn't read this file.")
            } catch (e: OutOfMemoryError) {
                player.release()
                AnalysisUiState.Failed(fileName, "This file is too big to analyze. Try a shorter one.")
            } catch (e: CancellationException) {
                throw e // the user left this song; stop quietly
            } catch (e: Exception) {
                // Anything else (a decoder giving up halfway, a damaged file) shows as an error, not a crash.
                player.release()
                AnalysisUiState.Failed(fileName, "Something went wrong reading this file.")
            }
        }
    }

    override fun onCleared() {
        player.release()
        if (chordModelLoader.isInitialized()) chordModel.close()
    }

    private fun keepPermission(uri: Uri) {
        try {
            getApplication<Application>().contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            // Some file providers don't offer lasting access; the song still works until the app closes.
        }
    }

    private fun displayName(uri: Uri): String {
        val resolver = getApplication<Application>().contentResolver
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0)?.let { return it }
        }
        return uri.lastPathSegment ?: "Audio file"
    }

    private companion object {
        const val LIBRARY_FILE = "songs.json"
    }
}
