package com.nirvaan.chordmind.chords

/**
 * Where to put your fingers for one chord. [frets] lists the six strings from low E to high E:
 * -1 means don't play that string, 0 means play it open, otherwise the fret to hold. [barreFret] is
 * the fret one finger lays across every string, or null for an open chord.
 */
data class Fingering(val frets: List<Int>, val barreFret: Int? = null) {
    init {
        require(frets.size == STRING_COUNT) { "a guitar has $STRING_COUNT strings, got ${frets.size}" }
    }

    /** The lowest fret shown on a diagram: 1 for open chords, otherwise the barre's fret. */
    val firstShownFret: Int get() = barreFret ?: 1

    /** Pitch classes actually sounded, low string first (the first one is the bass note). */
    val soundedPitchClasses: List<Int>
        get() = frets.indices.filter { frets[it] >= 0 }.map { (OPEN_STRINGS[it] + frets[it]) % 12 }

    companion object {
        const val STRING_COUNT = 6

        /** Standard tuning, low to high: E A D G B E. */
        val OPEN_STRINGS = listOf(4, 9, 2, 7, 11, 4)
    }
}

/**
 * A fingering for every chord the app can show. Common open chords use the shapes beginners learn;
 * everything else uses the standard barre shape with its root on the low E or A string, whichever
 * sits lower on the neck. Open shapes match the ones [CapoAdvisor] treats as easy.
 */
object ChordShapes {
    private const val X = -1

    private val OPEN = mapOf(
        Chord(0, ChordQuality.MAJOR) to listOf(X, 3, 2, 0, 1, 0), // C
        Chord(2, ChordQuality.MAJOR) to listOf(X, X, 0, 2, 3, 2), // D
        Chord(4, ChordQuality.MAJOR) to listOf(0, 2, 2, 1, 0, 0), // E
        Chord(7, ChordQuality.MAJOR) to listOf(3, 2, 0, 0, 0, 3), // G
        Chord(9, ChordQuality.MAJOR) to listOf(X, 0, 2, 2, 2, 0), // A
        Chord(2, ChordQuality.MINOR) to listOf(X, X, 0, 2, 3, 1), // Dm
        Chord(4, ChordQuality.MINOR) to listOf(0, 2, 2, 0, 0, 0), // Em
        Chord(9, ChordQuality.MINOR) to listOf(X, 0, 2, 2, 1, 0), // Am
        Chord(0, ChordQuality.DOMINANT_7) to listOf(X, 3, 2, 3, 1, 0), // C7
        Chord(2, ChordQuality.DOMINANT_7) to listOf(X, X, 0, 2, 1, 2), // D7
        Chord(4, ChordQuality.DOMINANT_7) to listOf(0, 2, 0, 1, 0, 0), // E7
        Chord(7, ChordQuality.DOMINANT_7) to listOf(3, 2, 0, 0, 0, 1), // G7
        Chord(9, ChordQuality.DOMINANT_7) to listOf(X, 0, 2, 0, 2, 0), // A7
        Chord(11, ChordQuality.DOMINANT_7) to listOf(X, 2, 1, 2, 0, 2), // B7
        Chord(0, ChordQuality.MAJOR_7) to listOf(X, 3, 2, 0, 0, 0), // Cmaj7
        Chord(2, ChordQuality.MAJOR_7) to listOf(X, X, 0, 2, 2, 2), // Dmaj7
        Chord(5, ChordQuality.MAJOR_7) to listOf(X, X, 3, 2, 1, 0), // Fmaj7
        Chord(7, ChordQuality.MAJOR_7) to listOf(3, 2, 0, 0, 0, 2), // Gmaj7
        Chord(9, ChordQuality.MAJOR_7) to listOf(X, 0, 2, 1, 2, 0), // Amaj7
        Chord(2, ChordQuality.MINOR_7) to listOf(X, X, 0, 2, 1, 1), // Dm7
        Chord(4, ChordQuality.MINOR_7) to listOf(0, 2, 0, 0, 0, 0), // Em7
        Chord(9, ChordQuality.MINOR_7) to listOf(X, 0, 2, 0, 1, 0), // Am7
    )

    /** Barre shapes as frets above the barre, root on the low E string (the "E shape"). */
    private val E_SHAPE = mapOf(
        ChordQuality.MAJOR to listOf(0, 2, 2, 1, 0, 0),
        ChordQuality.MINOR to listOf(0, 2, 2, 0, 0, 0),
        ChordQuality.DOMINANT_7 to listOf(0, 2, 0, 1, 0, 0),
        ChordQuality.MAJOR_7 to listOf(0, X, 1, 1, 0, X),
        ChordQuality.MINOR_7 to listOf(0, 2, 0, 0, 0, 0),
    )

    /** Barre shapes as frets above the barre, root on the A string (the "A shape"). */
    private val A_SHAPE = mapOf(
        ChordQuality.MAJOR to listOf(X, 0, 2, 2, 2, 0),
        ChordQuality.MINOR to listOf(X, 0, 2, 2, 1, 0),
        ChordQuality.DOMINANT_7 to listOf(X, 0, 2, 0, 2, 0),
        ChordQuality.MAJOR_7 to listOf(X, 0, 2, 1, 2, 0),
        ChordQuality.MINOR_7 to listOf(X, 0, 2, 0, 1, 0),
    )

    fun fingeringFor(chord: Chord): Fingering {
        OPEN[chord]?.let { return Fingering(it) }
        // The fret where the root sits on each string, 1 to 12 (fret 0 would be an open chord).
        val eFret = Math.floorMod(chord.root - Fingering.OPEN_STRINGS[0] - 1, 12) + 1
        val aFret = Math.floorMod(chord.root - Fingering.OPEN_STRINGS[1] - 1, 12) + 1
        val (shape, fret) = if (eFret <= aFret) E_SHAPE.getValue(chord.quality) to eFret else A_SHAPE.getValue(chord.quality) to aFret
        return Fingering(shape.map { if (it == X) X else it + fret }, barreFret = fret)
    }
}
