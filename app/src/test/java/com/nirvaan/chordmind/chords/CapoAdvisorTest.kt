package com.nirvaan.chordmind.chords

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CapoAdvisorTest {
    @Test
    fun songInAFlatSuggestsCapoOneWithGShapes() {
        // The app spells Db as C#.
        val best = CapoAdvisor.options(song("Ab", "Fm", "C#", "Eb"), avoidBarreChords = true).first()

        assertEquals(1, best.fret)
        assertEquals(listOf("G", "Em", "C", "D"), best.shapes.map { it.name })
        assertEquals(0, best.barreChordCount)
    }

    @Test
    fun songThatIsAlreadyEasyNeedsNoCapo() {
        val best = CapoAdvisor.options(song("G", "D", "Em", "C"), avoidBarreChords = true).first()

        assertEquals(0, best.fret)
        assertEquals(listOf("G", "D", "Em", "C"), best.shapes.map { it.name })
    }

    @Test
    fun avoidingBarreChordsChangesTheSuggestion() {
        val chords = song("F", "C", "G", "Am")

        val comfortableWithBarres = CapoAdvisor.options(chords, avoidBarreChords = false).first()
        val avoidingBarres = CapoAdvisor.options(chords, avoidBarreChords = true).first()

        assertEquals("F is fine, so no capo", 0, comfortableWithBarres.fret)
        assertEquals(5, avoidingBarres.fret)
        assertEquals(listOf("C", "G", "D", "Em"), avoidingBarres.shapes.map { it.name })
    }

    @Test
    fun chordsPlayedLongerCountMore() {
        // Mostly Bb: capo 1 makes Bb an open A shape (the short C becomes a barre B, which matters less).
        val mostlyBFlat = listOf(segment("Bb", 0.0, 20.0), segment("C", 20.0, 21.0))
        // Mostly C: it's already open, so no capo, even though the short Bb stays a barre chord.
        val mostlyC = listOf(segment("C", 0.0, 20.0), segment("Bb", 20.0, 21.0))

        assertEquals(1, CapoAdvisor.options(mostlyBFlat, avoidBarreChords = true).first().fret)
        assertEquals(0, CapoAdvisor.options(mostlyC, avoidBarreChords = true).first().fret)
    }

    @Test
    fun everyCapoPositionIsOfferedOnce() {
        val frets = CapoAdvisor.options(song("G", "D"), avoidBarreChords = true).map { it.fret }

        assertEquals((0..CapoAdvisor.MAX_CAPO_FRET).toSet(), frets.toSet())
        assertEquals(frets.size, frets.toSet().size)
    }

    @Test
    fun noChordsMeansNoSuggestions() {
        assertTrue(CapoAdvisor.options(emptyList(), avoidBarreChords = true).isEmpty())
    }

    @Test
    fun songsStartOnTheStarredEasiestCapo() {
        assertEquals(1, CapoAdvisor.easiestFret(song("Ab", "Fm", "C#", "Eb"), avoidBarreChords = true))
        assertEquals(0, CapoAdvisor.easiestFret(song("G", "D", "Em", "C"), avoidBarreChords = true))
        assertEquals(0, CapoAdvisor.easiestFret(emptyList(), avoidBarreChords = true))
    }

    private companion object {
        /** Each chord played for 4 seconds, in order. */
        fun song(vararg names: String) = names.mapIndexed { i, name -> segment(name, i * 4.0, i * 4.0 + 4.0) }

        fun segment(name: String, start: Double, end: Double) = ChordSegment(parseChord(name), start, end)

        fun parseChord(name: String): Chord {
            val isMinor = name.endsWith("m")
            val root = NOTE_NAMES.indexOf(name.removeSuffix("m"))
            require(root >= 0) { "unknown chord $name" }
            return Chord(root, if (isMinor) ChordQuality.MINOR else ChordQuality.MAJOR)
        }
    }
}
