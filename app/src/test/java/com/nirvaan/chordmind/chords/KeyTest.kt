package com.nirvaan.chordmind.chords

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyTest {
    /** Back-to-back 2-second chords, then [last] held for [lastSeconds]. */
    private fun song(vararg chords: Chord, last: Chord? = null, lastSeconds: Double = 0.0): List<ChordSegment> {
        val segments = chords.mapIndexed { i, chord -> ChordSegment(chord, i * 2.0, i * 2.0 + 2.0) }.toMutableList()
        if (last != null) segments += ChordSegment(last, chords.size * 2.0, chords.size * 2.0 + lastSeconds)
        return segments
    }

    private fun major(root: Int) = Chord(root, ChordQuality.MAJOR)
    private fun minor(root: Int) = Chord(root, ChordQuality.MINOR)

    @Test
    fun rollingInTheDeepIsInCMinor() {
        // Cm, Gm, Bb, Ab: Eb major's chords, spending longer on Cm than on Eb.
        val key = Key.of(song(minor(0), minor(7), major(10), major(8), minor(0)))

        assertEquals("C minor", key?.name)
        assertEquals("Bb", key?.nameOf(major(10)))
    }

    @Test
    fun sharpKeysSpellWithSharps() {
        val eMajor = Key.of(song(major(4), major(9), major(11), minor(1), last = major(4), lastSeconds = 4.0))

        assertEquals("E major", eMajor?.name)
        assertEquals("G#m", eMajor?.nameOf(minor(8))) // the usual spelling would be Abm
        assertEquals("D#m", Key(11, isMinor = false).nameOf(minor(3))) // B major's iii, not Ebm
    }

    @Test
    fun flatKeysSpellWithFlats() {
        assertEquals("Db", Key(10, isMinor = true).nameOf(major(1))) // Bb minor's III, not C#
        assertEquals("Ab major", Key(8, isMinor = false).name)
    }

    @Test
    fun seventhsCountAsTheirPlainChord() {
        val key = Key.of(song(Chord(9, ChordQuality.MINOR_7), Chord(2, ChordQuality.MINOR_7), Chord(4, ChordQuality.MINOR_7), minor(9)))

        assertEquals("A minor", key?.name)
    }

    @Test
    fun aCapoMovesTheKeyOfTheShapes() {
        // An Eb major song with a capo on fret 1 is played with D major shapes, which are spelled with sharps.
        val shapes = Key(3, isMinor = false).transposed(-1)

        assertEquals("D major", shapes.name)
        assertEquals("F#m", minor(6).nameIn(shapes))
    }

    @Test
    fun noChordsMeansNoKey() {
        assertNull(Key.of(emptyList()))
        assertEquals("Ab", major(8).nameIn(null))
    }
}
