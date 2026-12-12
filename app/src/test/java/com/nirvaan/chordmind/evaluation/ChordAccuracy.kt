package com.nirvaan.chordmind.evaluation

import com.nirvaan.chordmind.chords.Chord
import com.nirvaan.chordmind.chords.ChordSegment

/** A labelled stretch of a recording from a dataset: the correct chord from [startSeconds] to [endSeconds]. */
data class ReferenceSegment(val label: String, val startSeconds: Double, val endSeconds: Double)

/** How much of a recording was scored, and how much of that the detector got right. */
data class AccuracyResult(val correctSeconds: Double, val scoredSeconds: Double) {
    val accuracy: Double get() = if (scoredSeconds == 0.0) 0.0 else correctSeconds / scoredSeconds

    operator fun plus(other: AccuracyResult) =
        AccuracyResult(correctSeconds + other.correctSeconds, scoredSeconds + other.scoredSeconds)

    companion object {
        val ZERO = AccuracyResult(0.0, 0.0)
    }
}

/**
 * Weighted chord symbol recall, the standard chord-recognition score: check the detected and the correct
 * chord every [STEP_SECONDS] and report the fraction of (scorable) time where they match.
 */
object ChordAccuracy {
    private const val STEP_SECONDS = 0.01

    /** With [rootOnly], a chord counts as right if its root note is right, whatever its quality. */
    fun score(
        detected: List<ChordSegment>,
        reference: List<ReferenceSegment>,
        scoring: Scoring = Scoring.MAJ_MIN,
        rootOnly: Boolean = false,
    ): AccuracyResult {
        var correct = 0.0
        var scored = 0.0
        for (segment in reference) {
            val expected = ChordLabel.toReference(segment.label, scoring)
            if (expected == ChordLabel.Reference.Unscored) continue
            var time = segment.startSeconds + STEP_SECONDS / 2
            while (time < segment.endSeconds) {
                val actual = detected.firstOrNull { time >= it.startSeconds && time < it.endSeconds }?.chord
                scored += STEP_SECONDS
                if (matches(expected, actual, scoring, rootOnly)) correct += STEP_SECONDS
                time += STEP_SECONDS
            }
        }
        return AccuracyResult(correct, scored)
    }

    private fun matches(expected: ChordLabel.Reference, actual: Chord?, scoring: Scoring, rootOnly: Boolean) = when (expected) {
        is ChordLabel.Reference.Expected -> when {
            rootOnly -> expected.chord.root == actual?.root
            scoring == Scoring.MAJ_MIN -> expected.chord == actual?.triad
            else -> expected.chord == actual
        }
        ChordLabel.Reference.NoChord -> actual == null
        ChordLabel.Reference.Unscored -> false
    }
}
