package com.nirvaan.chordmind.chords

/** Segments closer than this count as touching, so the same chord either side of a fix joins up. */
private const val TOUCHING_SECONDS = 0.01

/**
 * The chords with the one at [index] changed to [replacement], or, if [everywhere], every chord the same as
 * it. The old chord becomes the first alternative, so picking it again undoes the fix. Neighbours that end
 * up the same chord are joined into one.
 */
fun List<ChordSegment>.withFix(index: Int, replacement: Chord, everywhere: Boolean): List<ChordSegment> {
    val wrong = this[index].chord
    val fixed = mapIndexed { i, segment ->
        val isTarget = if (everywhere) segment.chord == wrong else i == index
        if (!isTarget) {
            segment
        } else {
            segment.copy(chord = replacement, alternatives = (listOf(segment.chord) + segment.alternatives - replacement).distinct().take(4))
        }
    }
    return fixed.joinTouchingRepeats()
}

/** How many chords [withFix] would change with everywhere = true: every chord the same as the one at [index]. */
fun List<ChordSegment>.countSameAs(index: Int): Int = count { it.chord == this[index].chord }

private fun List<ChordSegment>.joinTouchingRepeats(): List<ChordSegment> {
    val joined = mutableListOf<ChordSegment>()
    for (segment in this) {
        val last = joined.lastOrNull()
        if (last != null && last.chord == segment.chord && segment.startSeconds - last.endSeconds < TOUCHING_SECONDS) {
            joined[joined.lastIndex] = last.copy(endSeconds = segment.endSeconds)
        } else {
            joined += segment
        }
    }
    return joined
}
