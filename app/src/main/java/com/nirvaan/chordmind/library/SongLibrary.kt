package com.nirvaan.chordmind.library

import com.google.gson.Gson
import com.google.gson.JsonParseException
import com.google.gson.reflect.TypeToken
import com.nirvaan.chordmind.chords.ChordSegment
import java.io.File
import java.io.IOException
import kotlin.math.abs

/**
 * A song the user has opened: a link to the audio file on the phone (the file itself isn't copied), its
 * chords including any fixes, the chords as first detected (so fixes can be reset), and the user's choices.
 */
data class SavedSong(
    val uri: String,
    val fileName: String,
    val durationSeconds: Double,
    val segments: List<ChordSegment>,
    val capoFret: Int,
    val isFavourite: Boolean,
    val lastOpenedMillis: Long,
    val detectedSegments: List<ChordSegment>,
)

/**
 * Every song the user has opened, kept in one JSON file in the app's private storage. A song is the same
 * song if it has the same link, or the same file name and length (the file picker can give the same file a
 * new link), so opening it again updates it rather than adding a copy.
 */
class SongLibrary(private val file: File) {
    private val gson = Gson()
    private var songs: List<SavedSong> = load()

    /** Favourites first, then the most recently opened. */
    fun all(): List<SavedSong> = songs.sortedWith(compareByDescending<SavedSong> { it.isFavourite }.thenByDescending { it.lastOpenedMillis })

    fun find(uri: String): SavedSong? = songs.firstOrNull { it.uri == uri }

    /** The saved copy of a song, matched by link or by name and length. */
    fun findSame(uri: String, fileName: String, durationSeconds: Double): SavedSong? =
        find(uri) ?: songs.firstOrNull { it.isSameFile(fileName, durationSeconds) }

    /** Adds [song], or replaces the saved copy of the same song, keeping it a favourite if it was one. */
    fun save(song: SavedSong) {
        val existing = findSame(song.uri, song.fileName, song.durationSeconds)
        val kept = if (existing != null) song.copy(isFavourite = song.isFavourite || existing.isFavourite) else song
        songs = songs.filterNot { it === existing } + kept
        write()
    }

    fun setFavourite(uri: String, isFavourite: Boolean) = update(uri) { it.copy(isFavourite = isFavourite) }

    fun remove(uri: String) {
        songs = songs.filterNot { it.uri == uri }
        write()
    }

    fun update(uri: String, change: (SavedSong) -> SavedSong) {
        songs = songs.map { if (it.uri == uri) change(it) else it }
        write()
    }

    private fun SavedSong.isSameFile(name: String, seconds: Double) = fileName == name && abs(durationSeconds - seconds) < SAME_LENGTH_SECONDS

    /** An unreadable or damaged file starts an empty library rather than crashing the app. */
    private fun load(): List<SavedSong> = try {
        if (!file.exists()) {
            emptyList()
        } else {
            val type = object : TypeToken<List<SavedSong>>() {}.type
            gson.fromJson<List<SavedSong>>(file.readText(), type).orEmpty().filter { it.isComplete() }.map { it.withDetectedSegments() }
        }
    } catch (e: IOException) {
        emptyList()
    } catch (e: JsonParseException) {
        emptyList()
    }

    /** Gson can leave fields null if the file was edited or damaged; such songs are skipped. */
    @Suppress("SENSELESS_COMPARISON") // Gson ignores Kotlin's null-safety when reading
    private fun SavedSong.isComplete() = uri != null && fileName != null && segments != null && segments.none { it.chord == null }

    /** Songs saved before fixes could be reset have no detected chords; their current chords stand in. */
    @Suppress("SENSELESS_COMPARISON") // as above
    private fun SavedSong.withDetectedSegments() =
        if (detectedSegments == null || detectedSegments.any { it.chord == null }) copy(detectedSegments = segments) else this

    /** Writes to a temporary file first, so a crash mid-write can't leave a half-written library. */
    private fun write() {
        file.parentFile?.mkdirs()
        val temporary = File(file.path + ".tmp")
        temporary.writeText(gson.toJson(songs))
        if (!temporary.renameTo(file)) {
            file.delete()
            temporary.renameTo(file)
        }
    }

    private companion object {
        const val SAME_LENGTH_SECONDS = 0.5
    }
}

/** The songs whose name contains every word of [query], ignoring case and the file extension; all of them for a blank query. */
fun List<SavedSong>.matching(query: String): List<SavedSong> {
    val words = query.trim().split(Regex("""\s+""")).filter { it.isNotEmpty() }
    return filter { song -> words.all { song.fileName.substringBeforeLast('.').contains(it, ignoreCase = true) } }
}
