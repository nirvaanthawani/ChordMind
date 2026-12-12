package com.nirvaan.chordmind.evaluation

import com.nirvaan.chordmind.chords.Chord
import com.nirvaan.chordmind.chords.ChordQuality
import com.nirvaan.chordmind.chords.ChordSegment
import org.junit.Assert.assertEquals
import org.junit.Test

class ChordAccuracyTest {
    @Test
    fun majMinLabelsReduceToTriads() {
        assertEquals(expected(3, ChordQuality.MAJOR), ChordLabel.toReference("Eb:maj", Scoring.MAJ_MIN))
        assertEquals(expected(0, ChordQuality.MINOR), ChordLabel.toReference("C:min7", Scoring.MAJ_MIN))
        assertEquals(expected(7, ChordQuality.MAJOR), ChordLabel.toReference("G:7", Scoring.MAJ_MIN))
        assertEquals(expected(1, ChordQuality.MAJOR), ChordLabel.toReference("C#:maj/3", Scoring.MAJ_MIN))
        assertEquals(expected(9, ChordQuality.MAJOR), ChordLabel.toReference("A", Scoring.MAJ_MIN))
        assertEquals(ChordLabel.Reference.Unscored, ChordLabel.toReference("A:hdim7", Scoring.MAJ_MIN))
        assertEquals(ChordLabel.Reference.Unscored, ChordLabel.toReference("D:sus4", Scoring.MAJ_MIN))
        assertEquals(ChordLabel.Reference.NoChord, ChordLabel.toReference("N", Scoring.MAJ_MIN))
    }

    @Test
    fun seventhsLabelsKeepTheSeventh() {
        assertEquals(expected(7, ChordQuality.DOMINANT_7), ChordLabel.toReference("G:7", Scoring.SEVENTHS))
        assertEquals(expected(0, ChordQuality.MINOR_7), ChordLabel.toReference("C:min7", Scoring.SEVENTHS))
        assertEquals(expected(5, ChordQuality.MAJOR_7), ChordLabel.toReference("F:maj7", Scoring.SEVENTHS))
        assertEquals(ChordLabel.Reference.Unscored, ChordLabel.toReference("D:9", Scoring.SEVENTHS))
    }

    @Test
    fun accuracyIsTheFractionOfTimeWithTheRightChord() {
        val reference = listOf(ReferenceSegment("G:maj", 0.0, 4.0), ReferenceSegment("D:maj", 4.0, 8.0))
        // Right for G, but switches to D one second late.
        val detected = listOf(segment(7, ChordQuality.MAJOR, 0.0, 5.0), segment(2, ChordQuality.MAJOR, 5.0, 8.0))

        val result = ChordAccuracy.score(detected, reference)

        assertEquals(8.0, result.scoredSeconds, 0.02)
        assertEquals(7.0 / 8.0, result.accuracy, 0.01)
    }

    @Test
    fun seventhsScoringNeedsTheRightSeventh() {
        val reference = listOf(ReferenceSegment("G:7", 0.0, 4.0))
        val detectedPlainG = listOf(segment(7, ChordQuality.MAJOR, 0.0, 4.0))
        val detectedG7 = listOf(segment(7, ChordQuality.DOMINANT_7, 0.0, 4.0))

        assertEquals(1.0, ChordAccuracy.score(detectedPlainG, reference, Scoring.MAJ_MIN).accuracy, 0.01)
        assertEquals(0.0, ChordAccuracy.score(detectedPlainG, reference, Scoring.SEVENTHS).accuracy, 0.01)
        assertEquals(1.0, ChordAccuracy.score(detectedG7, reference, Scoring.SEVENTHS).accuracy, 0.01)
    }

    @Test
    fun unscoredChordsAreLeftOut() {
        val reference = listOf(ReferenceSegment("B:dim", 0.0, 2.0), ReferenceSegment("C:maj", 2.0, 4.0))
        val detected = listOf(segment(0, ChordQuality.MAJOR, 0.0, 4.0))

        val result = ChordAccuracy.score(detected, reference)

        assertEquals(2.0, result.scoredSeconds, 0.02)
        assertEquals(1.0, result.accuracy, 0.01)
    }

    private fun expected(root: Int, quality: ChordQuality) = ChordLabel.Reference.Expected(Chord(root, quality))

    private fun segment(root: Int, quality: ChordQuality, start: Double, end: Double) =
        ChordSegment(Chord(root, quality), start, end)
}
