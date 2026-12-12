package com.nirvaan.chordmind.chords

import org.junit.Assert.assertEquals
import org.junit.Test

class ChordPathTest {
    private val gap = 9
    private val isGap = { state: Int -> state == gap }

    /** Scores where every frame prefers [preferred] a little; enough to break ties between neighbours. */
    private fun scoresPreferring(frames: Int, preferred: Int) = Array(frames) { DoubleArray(10) { if (it == preferred) 0.0 else -1.0 } }

    private fun path(vararg runs: Pair<Int, Int>) = runs.flatMap { (state, length) -> List(length) { state } }.toIntArray()

    @Test
    fun aFlickerBetweenTwoChordsGoesToTheNeighbourTheModelPreferred() {
        val flicker = path(1 to 10, 5 to 2, 2 to 10)

        val toTwo = absorbShortChords(flicker, scoresPreferring(flicker.size, preferred = 2), minFrames = 9, isGap)
        val toOne = absorbShortChords(flicker, scoresPreferring(flicker.size, preferred = 1), minFrames = 9, isGap)

        assertEquals(path(1 to 10, 2 to 12).toList(), toTwo.toList())
        assertEquals(path(1 to 12, 2 to 10).toList(), toOne.toList())
    }

    @Test
    fun aShortChordWithSilenceOnBothSidesStays() {
        val alone = path(gap to 5, 3 to 2, gap to 5)

        val result = absorbShortChords(alone, scoresPreferring(alone.size, preferred = 0), minFrames = 9, isGap)

        assertEquals(alone.toList(), result.toList())
    }

    @Test
    fun chordsLongEnoughAreLeftAlone() {
        val steady = path(1 to 9, 2 to 9, gap to 3, 3 to 12)

        val result = absorbShortChords(steady, scoresPreferring(steady.size, preferred = 4), minFrames = 9, isGap)

        assertEquals(steady.toList(), result.toList())
    }
}
