package com.nirvaan.chordmind.chords

/** Note names for the 12 pitch classes, spelled the way guitarists usually write them. */
val NOTE_NAMES = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")

/**
 * A kind of chord, as intervals above the root in semitones. Every kind is built on a major or minor
 * triad ([isMinor]); the 7th chords add one more note on top.
 */
enum class ChordQuality(val suffix: String, val intervals: List<Int>, val isMinor: Boolean) {
    MAJOR("", listOf(0, 4, 7), isMinor = false),
    MINOR("m", listOf(0, 3, 7), isMinor = true),
    DOMINANT_7("7", listOf(0, 4, 7, 10), isMinor = false),
    MAJOR_7("maj7", listOf(0, 4, 7, 11), isMinor = false),
    MINOR_7("m7", listOf(0, 3, 7, 10), isMinor = true),
    ;

    val isTriad: Boolean get() = this == MAJOR || this == MINOR
}

/** A chord such as G (root 7, major) or Em7 (root 4, minor 7th). Roots are pitch classes 0 (C) to 11 (B). */
data class Chord(val root: Int, val quality: ChordQuality) {
    init {
        require(root in 0..11) { "root must be a pitch class from 0 to 11, was $root" }
    }

    val name: String get() = NOTE_NAMES[root] + quality.suffix

    /** The pitch classes this chord contains, e.g. G major is G, B, D. */
    val pitchClasses: List<Int> get() = quality.intervals.map { (root + it) % 12 }

    /** The plain major or minor chord underneath, e.g. G7 → G and Em7 → Em. */
    val triad: Chord get() = Chord(root, if (quality.isMinor) ChordQuality.MINOR else ChordQuality.MAJOR)

    /** The same kind of chord moved up (positive) or down (negative) by [semitones], e.g. Ab down 1 is G. */
    fun transposed(semitones: Int) = Chord(Math.floorMod(root + semitones, 12), quality)

    override fun toString() = name

    companion object {
        /** The 24 major and minor triads. */
        val TRIADS: List<Chord> = listOf(ChordQuality.MAJOR, ChordQuality.MINOR).flatMap { quality ->
            (0..11).map { Chord(it, quality) }
        }
    }
}

/**
 * A chord that plays from [startSeconds] until [endSeconds] in a recording. [alternatives] are the
 * detector's next-best guesses for this stretch, most likely first, offered when fixing it.
 */
data class ChordSegment(
    val chord: Chord,
    val startSeconds: Double,
    val endSeconds: Double,
    val alternatives: List<Chord> = emptyList(),
) {
    val durationSeconds: Double get() = endSeconds - startSeconds
}

/** The index of the chord sounding at [seconds], or -1 between chords (silence) or outside the song. */
fun List<ChordSegment>.indexAt(seconds: Double): Int = indexOfFirst { seconds >= it.startSeconds && seconds < it.endSeconds }
