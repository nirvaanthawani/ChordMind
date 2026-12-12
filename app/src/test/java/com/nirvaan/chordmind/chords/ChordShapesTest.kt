package com.nirvaan.chordmind.chords

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChordShapesTest {
    private val allChords = ChordQuality.entries.flatMap { quality -> (0..11).map { Chord(it, quality) } }

    @Test
    fun everyChordPlaysOnlyItsOwnNotesWithTheRootInTheBass() {
        for (chord in allChords) {
            val sounded = ChordShapes.fingeringFor(chord).soundedPitchClasses

            assertTrue("$chord plays a note outside the chord: $sounded", chord.pitchClasses.containsAll(sounded))
            assertEquals("$chord should have its root as the lowest note", chord.root, sounded.first())
        }
    }

    @Test
    fun everyChordIncludesItsThirdAndAnySeventh() {
        for (chord in allChords) {
            val sounded = ChordShapes.fingeringFor(chord).soundedPitchClasses.toSet()
            val third = chord.pitchClasses[1]

            assertTrue("$chord is missing its 3rd", third in sounded)
            if (!chord.quality.isTriad) assertTrue("$chord is missing its 7th", chord.pitchClasses[3] in sounded)
        }
    }

    @Test
    fun beginnerChordsAreOpenAndOthersAreBarres() {
        assertEquals(listOf(3, 2, 0, 0, 0, 3), ChordShapes.fingeringFor(Chord(7, ChordQuality.MAJOR)).frets) // G
        assertNull(ChordShapes.fingeringFor(Chord(9, ChordQuality.MINOR)).barreFret) // Am

        val f = ChordShapes.fingeringFor(Chord(5, ChordQuality.MAJOR)) // F: E shape at fret 1
        assertEquals(1, f.barreFret)
        assertEquals(listOf(1, 3, 3, 2, 1, 1), f.frets)

        val bm = ChordShapes.fingeringFor(Chord(11, ChordQuality.MINOR)) // Bm: A shape at fret 2
        assertEquals(2, bm.barreFret)
        assertEquals(listOf(-1, 2, 4, 4, 3, 2), bm.frets)
    }
}
