package com.nirvaan.chordmind.library

import com.nirvaan.chordmind.chords.Chord
import com.nirvaan.chordmind.chords.ChordQuality
import com.nirvaan.chordmind.chords.ChordSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SongLibraryTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val file: File get() = File(folder.root, "songs.json")

    private fun song(uri: String, name: String = "Yellow.mp3", seconds: Double = 266.0, opened: Long = 1, chords: String = "G D") = SavedSong(
        uri = uri,
        fileName = name,
        durationSeconds = seconds,
        segments = chords.split(" ").mapIndexed { i, chord ->
            ChordSegment(Chord(if (chord == "G") 7 else 2, ChordQuality.MAJOR), i * 2.0, i * 2.0 + 2, listOf(Chord(4, ChordQuality.MINOR)))
        },
        capoFret = 0,
        isFavourite = false,
        lastOpenedMillis = opened,
        detectedSegments = emptyList(),
    ).let { it.copy(detectedSegments = it.segments) }

    @Test
    fun songsSurviveTheAppClosing() {
        SongLibrary(file).save(song("content://yellow").copy(capoFret = 3))

        val reopened = SongLibrary(file).find("content://yellow")!!

        assertEquals(3, reopened.capoFret)
        assertEquals(listOf("G", "D"), reopened.segments.map { it.chord.name })
        assertEquals(listOf("Em"), reopened.segments[0].alternatives.map { it.name })
    }

    @Test
    fun openingTheSameFileAgainUpdatesItInsteadOfAddingACopy() {
        val library = SongLibrary(file)
        library.save(song("content://yellow", chords = "G D"))
        library.save(song("content://yellow", chords = "D G"))
        library.save(song("content://other-link-to-yellow", seconds = 266.2, chords = "G G")) // same name and length

        assertEquals(1, library.all().size)
        assertEquals("content://other-link-to-yellow", library.all().single().uri)
    }

    @Test
    fun differentSongsWithTheSameNameAreKeptApart() {
        val library = SongLibrary(file)
        library.save(song("content://a", name = "track1.mp3", seconds = 180.0))
        library.save(song("content://b", name = "track1.mp3", seconds = 240.0))

        assertEquals(2, library.all().size)
    }

    @Test
    fun favouritesComeFirstThenTheMostRecentlyOpened() {
        val library = SongLibrary(file)
        library.save(song("content://old", name = "Old.mp3", opened = 1))
        library.save(song("content://new", name = "New.mp3", opened = 3))
        library.save(song("content://fav", name = "Fav.mp3", opened = 2))
        library.setFavourite("content://fav", true)

        assertEquals(listOf("Fav.mp3", "New.mp3", "Old.mp3"), SongLibrary(file).all().map { it.fileName })
    }

    @Test
    fun reanalysingAFavouriteKeepsItAFavourite() {
        val library = SongLibrary(file)
        library.save(song("content://yellow"))
        library.setFavourite("content://yellow", true)

        library.save(song("content://yellow", opened = 5))

        assertTrue(library.find("content://yellow")!!.isFavourite)
    }

    @Test
    fun removedSongsAreGone() {
        val library = SongLibrary(file)
        library.save(song("content://yellow"))
        library.remove("content://yellow")

        assertNull(SongLibrary(file).find("content://yellow"))
    }

    @Test
    fun fixesAndTheOriginalChordsAreBothRemembered() {
        val detected = song("content://yellow", chords = "G D")
        val fixed = detected.copy(segments = song("content://yellow", chords = "G G").segments)
        SongLibrary(file).save(fixed)

        val reopened = SongLibrary(file).find("content://yellow")!!

        assertEquals(listOf("G", "G"), reopened.segments.map { it.chord.name })
        assertEquals(listOf("G", "D"), reopened.detectedSegments.map { it.chord.name })
    }

    @Test
    fun songsSavedBeforeResetExistedAreKeptWithTheirChordsAsTheOriginals() {
        // The save format from before "Reset all fixes": no detectedSegments.
        file.writeText(
            """[{"uri":"content://yellow","fileName":"Yellow.mp3","durationSeconds":266.0,"capoFret":0,""" +
                """"isFavourite":true,"lastOpenedMillis":1,"segments":[""" +
                """{"chord":{"root":7,"quality":"MAJOR"},"startSeconds":0.0,"endSeconds":2.0,"alternatives":[]}]}]""",
        )

        val reopened = SongLibrary(file).find("content://yellow")!!

        assertTrue(reopened.isFavourite)
        assertEquals(listOf("G"), reopened.detectedSegments.map { it.chord.name })
    }

    @Test
    fun aDamagedFileStartsAnEmptyLibraryInsteadOfCrashing() {
        file.writeText("{ this is not a song list")

        assertEquals(emptyList<SavedSong>(), SongLibrary(file).all())
    }
}
