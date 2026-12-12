package com.nirvaan.chordmind.chords

import org.junit.Assert.assertEquals
import org.junit.Test

class ChordFixTest {
    private val am = Chord(9, ChordQuality.MINOR)
    private val d = Chord(2, ChordQuality.MAJOR)
    private val dm = Chord(2, ChordQuality.MINOR)
    private val g = Chord(7, ChordQuality.MAJOR)

    /** Am D G, Am D G, with a short gap of silence after each G. */
    private val song = listOf(
        ChordSegment(am, 0.0, 2.0), ChordSegment(d, 2.0, 4.0, alternatives = listOf(dm, g)), ChordSegment(g, 4.0, 6.0),
        ChordSegment(am, 7.0, 9.0), ChordSegment(d, 9.0, 11.0), ChordSegment(g, 11.0, 13.0),
    )

    private fun names(segments: List<ChordSegment>) = segments.map { it.chord.name }

    @Test
    fun fixingOneChangesOnlyThatChord() {
        val fixed = song.withFix(1, dm, everywhere = false)

        assertEquals(listOf("Am", "Dm", "G", "Am", "D", "G"), names(fixed))
    }

    @Test
    fun fixingAllChangesEveryCopyOfThatChord() {
        val fixed = song.withFix(1, dm, everywhere = true)

        assertEquals(listOf("Am", "Dm", "G", "Am", "Dm", "G"), names(fixed))
        assertEquals(2, song.countSameAs(1))
    }

    @Test
    fun theOldChordIsOfferedFirstSoAFixCanBeUndone() {
        val fixed = song.withFix(1, dm, everywhere = false)

        assertEquals(listOf(d, g), fixed[1].alternatives)
        assertEquals(names(song), names(fixed.withFix(1, d, everywhere = false)))
    }

    @Test
    fun aFixThatMatchesItsNeighbourJoinsThemButNotAcrossSilence() {
        val fixed = song.withFix(1, am, everywhere = true) // Am Am G | Am Am G

        assertEquals(listOf("Am", "G", "Am", "G"), names(fixed))
        assertEquals(0.0 to 4.0, fixed[0].startSeconds to fixed[0].endSeconds)
        assertEquals(7.0 to 11.0, fixed[2].startSeconds to fixed[2].endSeconds)
    }
}
