package com.nirvaan.chordmind.chords

/**
 * One way to play a song: put a capo on [fret] (0 = no capo) and play [shapes].
 * Lower [difficulty] is easier.
 */
data class CapoOption(val fret: Int, val shapes: List<Chord>, val barreChordCount: Int, val difficulty: Double)

/**
 * Suggests capo positions that turn a song's chords into easier shapes.
 *
 * A capo on fret N raises every chord by N semitones, so to sound an Ab with a capo on fret 1 you
 * play a G shape. For each capo position we work out the shapes you'd play, score how hard they
 * are (weighted by how long each chord lasts in the song), and add a small cost for higher capos.
 */
object CapoAdvisor {
    const val MAX_CAPO_FRET = 7

    /** The fret of the easiest option (the one starred in the app), or 0 (no capo) when there are no chords. */
    fun easiestFret(segments: List<ChordSegment>, avoidBarreChords: Boolean): Int =
        options(segments, avoidBarreChords).firstOrNull()?.fret ?: 0

    /** Every capo position from no capo to [MAX_CAPO_FRET], easiest first. Ties go to the lower fret. */
    fun options(segments: List<ChordSegment>, avoidBarreChords: Boolean): List<CapoOption> {
        val secondsPerChord = segments.groupBy { it.chord }.mapValues { (_, uses) -> uses.sumOf { it.durationSeconds } }
        val totalSeconds = secondsPerChord.values.sum()
        if (totalSeconds <= 0.0) return emptyList()

        return (0..MAX_CAPO_FRET).map { fret ->
            val shapes = secondsPerChord.keys.map { it.transposed(-fret) }
            val shapeDifficulty = secondsPerChord.entries.sumOf { (chord, seconds) ->
                shapeDifficulty(chord.transposed(-fret), avoidBarreChords) * seconds / totalSeconds
            }
            CapoOption(
                fret = fret,
                shapes = shapes,
                barreChordCount = shapes.count { it.triad !in OPEN_SHAPES },
                difficulty = shapeDifficulty + fret * COST_PER_CAPO_FRET,
            )
        }.sortedWith(compareBy({ it.difficulty }, { it.fret }))
    }

    /** How hard a chord shape is to play: open shapes are easiest, barre chords harder. G7 counts like G. */
    fun shapeDifficulty(shape: Chord, avoidBarreChords: Boolean): Double = when {
        shape.triad in OPEN_SHAPES -> OPEN_SHAPE_DIFFICULTY
        avoidBarreChords -> AVOIDED_BARRE_DIFFICULTY
        shape.triad in COMMON_BARRE_SHAPES -> COMMON_BARRE_DIFFICULTY
        else -> OTHER_BARRE_DIFFICULTY
    }

    private const val OPEN_SHAPE_DIFFICULTY = 1.0
    private const val COMMON_BARRE_DIFFICULTY = 1.5
    private const val OTHER_BARRE_DIFFICULTY = 2.5
    private const val AVOIDED_BARRE_DIFFICULTY = 4.0
    private const val COST_PER_CAPO_FRET = 0.1

    /** Chords every beginner learns, played in first position without a barre. */
    private val OPEN_SHAPES = setOf(
        Chord(0, ChordQuality.MAJOR), // C
        Chord(2, ChordQuality.MAJOR), // D
        Chord(4, ChordQuality.MAJOR), // E
        Chord(7, ChordQuality.MAJOR), // G
        Chord(9, ChordQuality.MAJOR), // A
        Chord(2, ChordQuality.MINOR), // Dm
        Chord(4, ChordQuality.MINOR), // Em
        Chord(9, ChordQuality.MINOR), // Am
    )

    /** Barre chords players meet early and get comfortable with. */
    private val COMMON_BARRE_SHAPES = setOf(
        Chord(5, ChordQuality.MAJOR), // F
        Chord(11, ChordQuality.MINOR), // Bm
    )
}
