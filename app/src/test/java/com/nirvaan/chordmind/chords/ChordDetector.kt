package com.nirvaan.chordmind.chords

import kotlin.math.pow
import kotlin.math.sqrt

/**
 * How loud a 7th must be, compared with the average note of the chord, before we call it a 7th chord.
 * [flatSeventh] is for G7 / Gm7 (the F in G7); [majorSeventh] is for Gmaj7 (the F#).
 */
data class SeventhThresholds(val flatSeventh: Double, val majorSeventh: Double)

/** The plain-chord result of step 1, plus the chromagram it came from (needed for step 2). */
class TriadAnalysis(val segments: List<ChordSegment>, val frames: List<ChromaFrame>)

/**
 * Finds the chords in a recording without any machine learning: the baseline a trained model has to beat.
 *
 * Step 1 finds the plain major/minor chords:
 *   1. Build a chromagram (how loud each of the 12 notes is, about 20 times a second).
 *   2. Score every frame against a template for each of the 24 major and minor chords.
 *   3. Pick the best path of chords through time (Viterbi), paying a penalty for every change,
 *      so one noisy frame can't flip the answer.
 *   4. Join frames into segments and drop any that are too short to be a real chord.
 * Step 2 then checks each chord for a 7th on top. It can only turn G into G7 or Gmaj7, never into a
 * different chord, so adding 7ths can't make the plain-chord answer worse.
 */
class ChordDetector(
    /** How strong a 7th must be to show it; null means never show 7ths. */
    private val seventhThresholds: SeventhThresholds? = DEFAULT_SEVENTH_THRESHOLDS,
    private val changePenalty: Double = DEFAULT_CHANGE_PENALTY,
    private val minSegmentSeconds: Double = DEFAULT_MIN_SEGMENT_SECONDS,
) {
    fun detect(samples: FloatArray, sampleRate: Int): List<ChordSegment> =
        addSevenths(findTriads(samples, sampleRate), seventhThresholds)

    /** Step 1: the plain major/minor chords. */
    fun findTriads(samples: FloatArray, sampleRate: Int): TriadAnalysis {
        val extractor = ChromaExtractor(sampleRate)
        val frames = extractor.extract(samples)
        if (frames.isEmpty()) return TriadAnalysis(emptyList(), frames)

        val silenceThreshold = maxOf(frames.maxOf { it.loudness } * SILENCE_RATIO, MIN_LOUDNESS)
        val scores = Array(frames.size) { frameScores(frames[it], isSilent = frames[it].loudness < silenceThreshold) }
        val segments = pathToSegments(
            path = bestPath(scores) { _, _ -> changePenalty },
            frameTimes = DoubleArray(frames.size) { frames[it].timeSeconds },
            hopSeconds = extractor.hopSeconds,
            chordFor = { state -> Chord.TRIADS.getOrNull(state) },
        )
        return TriadAnalysis(removeShortSegments(segments), frames)
    }

    /** How well one frame matches each chord (cosine similarity), plus a score for "no chord". */
    private fun frameScores(frame: ChromaFrame, isSilent: Boolean): DoubleArray {
        val scores = DoubleArray(Chord.TRIADS.size + 1)
        if (isSilent) {
            scores[NO_CHORD] = 1.0
            return scores
        }
        val chroma = normalized(frame.chroma)
        for ((index, template) in TRIAD_TEMPLATES.withIndex()) {
            scores[index] = chroma.indices.sumOf { chroma[it] * template[it] }
        }
        return scores
    }

    /** Merges segments shorter than [minSegmentSeconds] into the previous chord (or the next one, at the start). */
    private fun removeShortSegments(segments: List<ChordSegment>): List<ChordSegment> {
        val kept = mutableListOf<ChordSegment>()
        for (segment in segments) {
            val previous = kept.lastOrNull()
            when {
                previous != null && previous.chord == segment.chord ->
                    kept[kept.lastIndex] = previous.copy(endSeconds = segment.endSeconds)
                segment.durationSeconds >= minSegmentSeconds -> kept += segment
                previous != null -> kept[kept.lastIndex] = previous.copy(endSeconds = segment.endSeconds)
            }
        }
        return kept
    }

    companion object {
        /**
         * Tuned on GuitarSet (2026-10-22). Lower thresholds called too many plain chords 7ths, and maj7
         * guesses were mostly wrong at any threshold (the 3rd's overtone sounds like the maj7), so the
         * maj7 bar is set high enough that it almost never fires.
         */
        val DEFAULT_SEVENTH_THRESHOLDS = SeventhThresholds(flatSeventh = 0.9, majorSeventh = 1.8)
        const val DEFAULT_CHANGE_PENALTY = 1.0
        const val DEFAULT_MIN_SEGMENT_SECONDS = 0.4

        /** Frames quieter than 5% of the loudest frame, or quieter than [MIN_LOUDNESS] overall, count as silence. */
        private const val SILENCE_RATIO = 0.05
        private const val MIN_LOUDNESS = 1e-4
        private const val HARMONIC_DECAY = 0.6
        private val HARMONIC_SEMITONES = listOf(0, 12, 19, 24) // 1x, 2x, 3x and 4x the note's frequency
        private val NO_CHORD = Chord.TRIADS.size

        /**
         * Step 2: for each plain chord, measure how loud its possible 7ths are compared with the chord's
         * own notes, and add the 7th if it's loud enough. With null [thresholds], chords stay plain.
         */
        fun addSevenths(analysis: TriadAnalysis, thresholds: SeventhThresholds?): List<ChordSegment> {
            if (thresholds == null) return analysis.segments
            return analysis.segments.map { segment ->
                val chroma = averageChroma(analysis.frames, segment)
                val triad = segment.chord
                val triadLevel = triad.pitchClasses.sumOf { chroma[it] } / triad.pitchClasses.size
                if (triadLevel == 0.0) return@map segment
                val flatSeventh = chroma[(triad.root + 10) % 12] / triadLevel
                val majorSeventh = chroma[(triad.root + 11) % 12] / triadLevel

                val quality = when {
                    triad.quality == ChordQuality.MINOR ->
                        if (flatSeventh >= thresholds.flatSeventh) ChordQuality.MINOR_7 else ChordQuality.MINOR
                    flatSeventh >= thresholds.flatSeventh && flatSeventh >= majorSeventh -> ChordQuality.DOMINANT_7
                    majorSeventh >= thresholds.majorSeventh -> ChordQuality.MAJOR_7
                    else -> ChordQuality.MAJOR
                }
                segment.copy(chord = Chord(triad.root, quality))
            }
        }

        /** The chromagram averaged over one segment, each frame normalized so loud strums don't dominate. */
        private fun averageChroma(frames: List<ChromaFrame>, segment: ChordSegment): DoubleArray {
            val sum = DoubleArray(12)
            for (frame in frames) {
                if (frame.timeSeconds >= segment.startSeconds && frame.timeSeconds < segment.endSeconds) {
                    val chroma = normalized(frame.chroma)
                    for (i in sum.indices) sum[i] += chroma[i]
                }
            }
            return sum
        }

        /**
         * The note pattern we expect for each plain chord. A real guitar note also sounds its overtones
         * (2x, 3x, 4x the frequency, i.e. the same note, a fifth higher, and the same note again), so the
         * template includes those too, getting quieter as they go up.
         */
        private val TRIAD_TEMPLATES: List<DoubleArray> = Chord.TRIADS.map { chord ->
            val template = DoubleArray(12)
            for (note in chord.pitchClasses) {
                for ((harmonic, semitones) in HARMONIC_SEMITONES.withIndex()) {
                    template[(note + semitones) % 12] += HARMONIC_DECAY.pow(harmonic)
                }
            }
            normalized(template)
        }

        private fun normalized(vector: DoubleArray): DoubleArray {
            val length = sqrt(vector.sumOf { it * it })
            return if (length == 0.0) vector.copyOf() else DoubleArray(vector.size) { vector[it] / length }
        }
    }
}
