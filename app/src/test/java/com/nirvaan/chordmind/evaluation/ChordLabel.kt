package com.nirvaan.chordmind.evaluation

import com.nirvaan.chordmind.chords.Chord
import com.nirvaan.chordmind.chords.ChordQuality

/** How strictly to compare chords, following the standard MIREX chord-recognition benchmarks. */
enum class Scoring {
    /** Only major vs. minor matters: G7 counts as G, Em7 as Em. Diminished, sus etc. aren't scored. */
    MAJ_MIN,

    /** The 7th must be right too: G, G7, Gmaj7, Gm and Gm7 are all different. Other chords aren't scored. */
    SEVENTHS,
}

/**
 * Reads chord labels in the format research datasets use (Harte notation), e.g. "Eb:maj", "C:min7",
 * "G:7", "A:hdim7", "D:maj/3", or "N" for no chord.
 */
object ChordLabel {
    /** What a label means for scoring: a chord to match, no chord, or a chord we don't score. */
    sealed interface Reference {
        data class Expected(val chord: Chord) : Reference
        data object NoChord : Reference
        data object Unscored : Reference
    }

    private val NATURAL_ROOTS = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)

    /** For MAJ_MIN, these reduce to their major or minor triad (sixths and ninths included). */
    private val MAJOR_FAMILY = setOf("maj", "7", "maj7", "maj6", "9", "maj9", "11", "13")
    private val MINOR_FAMILY = setOf("min", "min7", "min6", "min9", "minmaj7", "min11", "min13")

    private val SEVENTHS_QUALITIES = mapOf(
        "maj" to ChordQuality.MAJOR,
        "min" to ChordQuality.MINOR,
        "7" to ChordQuality.DOMINANT_7,
        "maj7" to ChordQuality.MAJOR_7,
        "min7" to ChordQuality.MINOR_7,
    )

    fun toReference(label: String, scoring: Scoring): Reference {
        val trimmed = label.trim()
        if (trimmed == "N") return Reference.NoChord
        if (trimmed == "X") return Reference.Unscored

        val withoutBass = trimmed.substringBefore('/')
        val rootText = withoutBass.substringBefore(':')
        val quality = if (':' in withoutBass) withoutBass.substringAfter(':').substringBefore('(') else "maj"
        val root = parseRoot(rootText) ?: throw IllegalArgumentException("Can't read chord label \"$label\"")

        val chordQuality = when (scoring) {
            Scoring.MAJ_MIN -> when (quality) {
                in MAJOR_FAMILY -> ChordQuality.MAJOR
                in MINOR_FAMILY -> ChordQuality.MINOR
                else -> null
            }
            Scoring.SEVENTHS -> SEVENTHS_QUALITIES[quality]
        }
        return chordQuality?.let { Reference.Expected(Chord(root, it)) } ?: Reference.Unscored
    }

    private fun parseRoot(text: String): Int? {
        val natural = text.firstOrNull()?.let { NATURAL_ROOTS[it] } ?: return null
        var root = natural
        for (accidental in text.drop(1)) {
            root += when (accidental) {
                '#' -> 1
                'b' -> -1
                else -> return null
            }
        }
        return Math.floorMod(root, 12)
    }
}
