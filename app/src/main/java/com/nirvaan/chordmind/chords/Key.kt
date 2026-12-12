package com.nirvaan.chordmind.chords

private val SHARP_NAMES = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
private val FLAT_NAMES = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")

/** The major keys written with flats: F, Bb, Eb, Ab, Db and Gb (and their relative minors, D minor to Eb minor). */
private val FLAT_MAJOR_TONICS = setOf(5, 10, 3, 8, 1, 6)

/**
 * A song's key, such as C minor: its home note [tonic] (a pitch class, 0 = C) and whether it is minor. The key
 * decides how notes are spelled, the way chord charts do: G#m in E major, but Ab in Eb major.
 */
data class Key(val tonic: Int, val isMinor: Boolean) {
    init {
        require(tonic in 0..11) { "tonic must be a pitch class from 0 to 11, was $tonic" }
    }

    /** The major key with the same notes and chords: C minor's is Eb major. */
    private val majorTonic: Int get() = if (isMinor) (tonic + 3) % 12 else tonic

    /** "C minor", "E major". */
    val name: String get() = "${noteName(tonic)} ${if (isMinor) "minor" else "major"}"

    /** [pitchClass] spelled for this key. C major and A minor use the app's usual mix (C#, Eb, F#, Ab, Bb). */
    fun noteName(pitchClass: Int): String = when {
        majorTonic == 0 -> NOTE_NAMES[pitchClass]
        majorTonic in FLAT_MAJOR_TONICS -> FLAT_NAMES[pitchClass]
        else -> SHARP_NAMES[pitchClass]
    }

    /** [chord]'s name spelled for this key, e.g. G#m rather than Abm in E major. */
    fun nameOf(chord: Chord): String = noteName(chord.root) + chord.quality.suffix

    /** The key [semitones] higher (or lower if negative): with a capo, the key of the shapes you play. */
    fun transposed(semitones: Int) = Key(Math.floorMod(tonic + semitones, 12), isMinor)

    companion object {
        /** The plain chords of the major key on [tonic], and of its relative minor: I, IV and V major; ii, iii and vi minor. */
        fun majorKeyChords(tonic: Int): List<Chord> =
            listOf(0, 5, 7).map { Chord((tonic + it) % 12, ChordQuality.MAJOR) } +
                listOf(2, 4, 9).map { Chord((tonic + it) % 12, ChordQuality.MINOR) }

        /**
         * The key whose chords play longest in [segments] (7ths count as their plain chord), or null if there are
         * none. A major key and its relative minor share their chords, so it is minor if the song spends longer on
         * the minor home chord (Am) than the major one (C).
         */
        fun of(segments: List<ChordSegment>): Key? {
            if (segments.isEmpty()) return null
            val seconds = segments.groupBy { it.chord.triad }.mapValues { (_, same) -> same.sumOf { it.durationSeconds } }
            fun secondsOf(chord: Chord) = seconds[chord] ?: 0.0
            val major = (0 until 12).maxBy { tonic -> majorKeyChords(tonic).sumOf(::secondsOf) }
            val relativeMinor = (major + 9) % 12
            return if (secondsOf(Chord(relativeMinor, ChordQuality.MINOR)) > secondsOf(Chord(major, ChordQuality.MAJOR))) {
                Key(relativeMinor, isMinor = true)
            } else {
                Key(major, isMinor = false)
            }
        }
    }
}

/** This chord's name spelled for [key], or the usual spelling if the key isn't known. */
fun Chord.nameIn(key: Key?): String = key?.nameOf(this) ?: name
