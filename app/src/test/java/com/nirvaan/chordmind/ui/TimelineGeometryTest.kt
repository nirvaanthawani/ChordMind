package com.nirvaan.chordmind.ui

import com.nirvaan.chordmind.chords.Chord
import com.nirvaan.chordmind.chords.ChordQuality
import com.nirvaan.chordmind.chords.ChordSegment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimelineGeometryTest {
    // A 1000 px strip at 100 px per second: the now line is at 250 px, showing 2.5 s behind and 7.5 s ahead.
    private val geometry = TimelineGeometry(stripPx = 1000f, pxPerSecond = 100f)
    private fun chord(start: Double, end: Double) = ChordSegment(Chord(7, ChordQuality.MAJOR), start, end)

    @Test
    fun theChordStartingNowSitsOnTheNowLine() {
        assertEquals(250.0, geometry.leftEdgePx(chord(10.0, 12.0), songSeconds = 10.0), 1e-9)
    }

    @Test
    fun chordsSlideLeftAsTheSongPlays() {
        val g = chord(10.0, 12.0)

        assertEquals(450.0, geometry.leftEdgePx(g, songSeconds = 8.0), 1e-9) // 2 s away: 200 px to the right
        assertEquals(150.0, geometry.leftEdgePx(g, songSeconds = 11.0), 1e-9) // 1 s in: 100 px past the line
    }

    @Test
    fun onlyChordsNearTheScreenAreDrawn() {
        val now = 20.0

        assertTrue(geometry.isNearScreen(chord(19.0, 21.0), now)) // playing now
        assertTrue(geometry.isNearScreen(chord(27.0, 28.0), now)) // just coming in on the right
        assertTrue(geometry.isNearScreen(chord(15.0, 16.0), now)) // just gone off the left, within the margin
        assertFalse(geometry.isNearScreen(chord(30.0, 32.0), now)) // 10 s ahead
        assertFalse(geometry.isNearScreen(chord(5.0, 10.0), now)) // long gone
    }
}
