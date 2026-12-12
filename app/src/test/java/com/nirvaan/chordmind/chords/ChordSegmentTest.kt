package com.nirvaan.chordmind.chords

import org.junit.Assert.assertEquals
import org.junit.Test

class ChordSegmentTest {
    // G from 0.5 s, D from 4 s, a gap of silence, then Em from 7.5 s to 10 s.
    private val segments = listOf(
        ChordSegment(Chord(7, ChordQuality.MAJOR), 0.5, 4.0),
        ChordSegment(Chord(2, ChordQuality.MAJOR), 4.0, 7.0),
        ChordSegment(Chord(4, ChordQuality.MINOR), 7.5, 10.0),
    )

    @Test
    fun findsTheChordPlayingAtEachMoment() {
        assertEquals(0, segments.indexAt(0.5))
        assertEquals(0, segments.indexAt(3.99))
        assertEquals(1, segments.indexAt(4.0)) // a change belongs to the new chord
        assertEquals(2, segments.indexAt(9.9))
    }

    @Test
    fun noChordBeforeTheFirstInGapsOrAfterTheEnd() {
        assertEquals(-1, segments.indexAt(0.0))
        assertEquals(-1, segments.indexAt(7.2))
        assertEquals(-1, segments.indexAt(10.0))
        assertEquals(-1, emptyList<ChordSegment>().indexAt(1.0))
    }
}
