package com.nirvaan.chordmind.chords

import android.content.Context
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.io.FileInputStream
import java.nio.channels.FileChannel
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.ln1p
import kotlin.math.roundToInt

/**
 * The trained chord models (assets/chord_model_*.tflite, made by ml/train.py and ml/export_tflite.py).
 *
 * For every slice of audio each model scores all 60 chords (12 roots x major, minor, 7, maj7, m7) plus
 * "no chord". Their probabilities are averaged, then Viterbi picks a steady path through them, just like
 * the baseline detector. Averaging helps because each model makes different one-off mistakes: on 11 real
 * songs, 6 models cut AFSOS's wrong chord stretches from 26 to 6 (2026-11-09).
 */
class ChordModel(private val interpreters: List<Interpreter>) : Closeable {
    init {
        require(interpreters.isNotEmpty()) { "ChordModel needs at least one model" }
    }

    fun detect(samples: FloatArray, sampleRate: Int): List<ChordSegment> {
        val extractor = NoteSpectrogramExtractor(sampleRate)
        val spectrogram = extractor.extract(samples)
        val scores = chordScores(spectrogram.noteLoudness)
        return decode(scores, spectrogram.frameTimesSeconds, spectrogram.frameLoudness, extractor.hopSize.toDouble() / sampleRate)
    }

    /** Every model's raw scores for every frame, averaged into one set of log-probabilities per frame. */
    private fun chordScores(noteLoudness: Array<FloatArray>): Array<FloatArray> {
        val perModel = interpreters.map { modelScores(it, noteLoudness) }
        return Array(noteLoudness.size) { frame -> averageLogProbabilities(perModel.map { it[frame] }) }
    }

    /** Runs one model chunk by chunk; each chunk sees [CHUNK_CONTEXT] extra frames each side so the joins don't show. */
    private fun modelScores(interpreter: Interpreter, noteLoudness: Array<FloatArray>): Array<FloatArray> {
        val scores = Array(noteLoudness.size) { FloatArray(0) }
        for (chunk in chunks(noteLoudness.size)) {
            val input = arrayOf(Array(chunk.inputEnd - chunk.inputStart) { modelInput(noteLoudness[chunk.inputStart + it]) })
            val output = arrayOf(Array(input[0].size) { FloatArray(CLASS_COUNT) })
            synchronized(interpreter) {
                // run() allocates memory for the new size itself. Calling allocateTensors() here instead left
                // the output at the previous song's length, which crashed on the second song (2026-11-03).
                interpreter.resizeInput(0, intArrayOf(1, input[0].size, INPUT_NOTES))
                interpreter.run(input, output)
            }
            for (frame in chunk.keepStart until chunk.keepEnd) scores[frame] = output[0][frame - chunk.inputStart]
        }
        return scores
    }

    override fun close() = interpreters.forEach { synchronized(it) { it.close() } }

    /** Frames [inputStart, inputEnd) go into the model; the answers for [keepStart, keepEnd) are kept. */
    data class Chunk(val inputStart: Int, val inputEnd: Int, val keepStart: Int, val keepEnd: Int)

    companion object {
        private val MODEL_ASSET = Regex("""chord_model_\d+\.tflite""")
        const val CLASS_COUNT = 61
        const val NO_CHORD_CLASS = 60
        private const val INPUT_NOTES = 72 // F#1 to F7: notes 6 to 77 of the spectrogram, as in ml/train.py
        private const val FIRST_INPUT_NOTE = 6

        /**
         * What a chord change costs when picking the path; bigger means fewer changes. Changing quality on
         * the same root (C to Cmaj7) costs more: a ringing Em plus a new C bass note sounds like Cmaj7 for a
         * moment, and songs rarely switch C to Cmaj7 that quickly. Chosen on GuitarSet guitarists the model
         * didn't train on (2026-11-03): this removed that blip on Nirvaan's recording without losing accuracy.
         */
        private const val CHANGE_PENALTY = 16.0
        private const val SAME_ROOT_CHANGE_PENALTY = 48.0

        /** Slices quieter than 1% of the loudest one are "no chord"; the model never learned silence. */
        private const val SILENCE_RATIO = 0.01
        private const val MIN_LOUDNESS = 1e-4

        /**
         * Chords shorter than this are handed to a neighbour: on 11 real songs, 36 of 144 wrong chords were this
         * short but only 1 of 987 right ones, and 0.3-0.5 s all gave the same result (2026-11-16).
         */
        private const val MIN_CHORD_SECONDS = 0.4

        /**
         * A 7th is shown only if, averaged over the chord, its log-probability beats the plain chord's by this
         * much. Real songs often have a stray 7th note (a vocal line, a ringing string) that charts don't write:
         * on 3 held-out songs this took the exact chord from 56.8% to 73.0% with no loss on the basic chord, and
         * cost GuitarSet's real 7ths 81.9% -> 80.4%; 3.0 cost them 78.0% (2026-11-16).
         */
        private const val SEVENTH_COST = 2.0

        /**
         * What each frame of a plain chord costs when the song's key says it should be the other quality on the
         * same root (C in C minor, where Cm belongs). Power chords have no 3rd, so the model can't hear major or
         * minor and guesses; the key settles it. Chords on roots outside the key are left alone, since songs often
         * borrow them. On 11 real songs this took the basic chord from 86.0% to 86.6% (exact 73.0% both) and
         * GuitarSet's chords from 78.7% to 79.9% (played 7ths 80.4% -> 80.1%), and turned Rolling in the Deep's
         * C and G into its charted Cm and Gm. Penalising every out-of-key chord instead lost 4 points on
         * Amsterdam, and penalty 1.0 left half of Rolling in the Deep's chords major (2026-12-07).
         */
        private const val KEY_PENALTY = 2.0

        /** The qualities that vote for each plain chord: maj, 7 and maj7 for major; min and m7 for minor. */
        private val FAMILY_MEMBERS = mapOf(0 to listOf(0, 2, 3), 1 to listOf(1, 4))

        /** The model looks about 35 frames each way, so 64 frames of context make chunked answers identical. */
        private const val CHUNK_FRAMES = 1024
        private const val CHUNK_CONTEXT = 64

        /** Loads every chord_model_N.tflite in the app's assets. */
        fun load(context: Context): ChordModel {
            val names = context.assets.list("").orEmpty().filter { MODEL_ASSET.matches(it) }.sorted()
            return ChordModel(names.map { name ->
                // The mapped buffer stays valid after the file and channel are closed.
                val buffer = context.assets.openFd(name).use { file ->
                    FileInputStream(file.fileDescriptor).channel.use { channel ->
                        channel.map(FileChannel.MapMode.READ_ONLY, file.startOffset, file.declaredLength)
                    }
                }
                Interpreter(buffer)
            })
        }

        /**
         * Averages the models' chord probabilities (not their raw scores) at one moment and returns the log
         * of that average, so a model that is unsure counts for less than one that is sure.
         */
        fun averageLogProbabilities(modelScores: List<FloatArray>): FloatArray {
            val average = DoubleArray(CLASS_COUNT)
            for (scores in modelScores) {
                val logProbabilities = logSoftmax(scores)
                for (chord in 0 until CLASS_COUNT) average[chord] += exp(logProbabilities[chord]) / modelScores.size
            }
            return FloatArray(CLASS_COUNT) { ln(average[it]).toFloat() }
        }

        /** The model's view of one frame: log-compressed loudness of the 72 notes it listens to. */
        fun modelInput(noteLoudness: FloatArray): FloatArray =
            FloatArray(INPUT_NOTES) { ln1p(noteLoudness[FIRST_INPUT_NOTE + it]) }

        fun chunks(frameCount: Int): List<Chunk> = (0 until frameCount step CHUNK_FRAMES).map { keepStart ->
            val keepEnd = minOf(keepStart + CHUNK_FRAMES, frameCount)
            Chunk(
                inputStart = maxOf(0, keepStart - CHUNK_CONTEXT),
                inputEnd = minOf(frameCount, keepEnd + CHUNK_CONTEXT),
                keepStart = keepStart,
                keepEnd = keepEnd,
            )
        }

        /** Model class 0-59 is root * 5 + quality (in [ChordQuality] order); 60 is "no chord". */
        fun chordForClass(chordClass: Int): Chord? =
            if (chordClass == NO_CHORD_CLASS) null else Chord(chordClass / 5, ChordQuality.entries[chordClass % 5])

        /**
         * Turns the model's raw scores into chord segments, the same way as decode in ml/chords.py: Viterbi picks
         * the basic chords, with 7ths voting for their plain chord so a 7th can't pull the answer to a different
         * chord; chords too short to be real go to a neighbour; then each chord gets its 7th only if it is
         * clearly there.
         */
        fun decode(
            scores: Array<FloatArray>,
            frameTimes: DoubleArray,
            frameLoudness: DoubleArray,
            hopSeconds: Double,
        ): List<ChordSegment> {
            val silence = maxOf((frameLoudness.maxOrNull() ?: 0.0) * SILENCE_RATIO, MIN_LOUDNESS)
            val logProbabilities = Array(scores.size) { frame ->
                if (frameLoudness[frame] < silence) {
                    DoubleArray(CLASS_COUNT) { if (it == NO_CHORD_CLASS) 0.0 else Double.NEGATIVE_INFINITY }
                } else {
                    logSoftmax(scores[frame])
                }
            }
            val families = Array(logProbabilities.size) { familyLogProbabilities(logProbabilities[it]) }
            val penalties = keyPenalties(keySignature(families))
            for (frame in families) for (chord in frame.indices) frame[chord] -= penalties[chord]
            val path = bestPath(families) { from, to ->
                val sameRoot = from != NO_CHORD_CLASS && to != NO_CHORD_CLASS && from / 5 == to / 5
                if (sameRoot) SAME_ROOT_CHANGE_PENALTY else CHANGE_PENALTY
            }
            val minFrames = (MIN_CHORD_SECONDS / hopSeconds).roundToInt()
            val steadyPath = absorbShortChords(path, families, minFrames) { it == NO_CHORD_CLASS }
            return pathToSegments(addSevenths(steadyPath, logProbabilities), frameTimes, hopSeconds, ::chordForClass) { start, end, chosen ->
                runnersUp(logProbabilities, start, end, chosen)
            }
        }

        /** One frame's plain major and minor classes get their whole family's probability; 7th classes get none. */
        fun familyLogProbabilities(logProbabilities: DoubleArray): DoubleArray {
            val families = DoubleArray(CLASS_COUNT) { Double.NEGATIVE_INFINITY }
            for (root in 0 until 12) {
                for ((plain, members) in FAMILY_MEMBERS) {
                    families[root * 5 + plain] = logSumExp(members.map { logProbabilities[root * 5 + it] })
                }
            }
            families[NO_CHORD_CLASS] = logProbabilities[NO_CHORD_CLASS]
            return families
        }

        /** The model classes of [Key.majorKeyChords]: the plain chords of the major key on [tonic] and its relative minor. */
        fun keyChords(tonic: Int): Set<Int> = Key.majorKeyChords(tonic).map { it.root * 5 + it.quality.ordinal }.toSet()

        /** The key (as its major tonic, see [keyChords]) whose chords the model heard most over the whole song. */
        fun keySignature(families: Array<DoubleArray>): Int {
            val heard = DoubleArray(CLASS_COUNT)
            for (frame in families) for (chord in 0 until NO_CHORD_CLASS) heard[chord] += exp(frame[chord])
            return (0 until 12).maxBy { tonic -> keyChords(tonic).sumOf { heard[it] } }
        }

        /** [KEY_PENALTY] for each plain chord outside the key whose other quality on the same root is in it; 0 otherwise. */
        fun keyPenalties(tonic: Int): DoubleArray {
            val inKey = keyChords(tonic)
            return DoubleArray(CLASS_COUNT) { chord ->
                val quality = chord % 5
                val sameRootOtherQuality = chord - quality + (1 - quality)
                val isPlain = chord != NO_CHORD_CLASS && quality < 2
                if (isPlain && chord !in inKey && sameRootOtherQuality in inKey) KEY_PENALTY else 0.0
            }
        }

        /** Replaces each plain chord with the family member scoring best over it, after charging 7ths [SEVENTH_COST]. */
        fun addSevenths(path: IntArray, logProbabilities: Array<DoubleArray>): IntArray {
            val result = path.copyOf()
            var start = 0
            for (end in 1..path.size) {
                if (end < path.size && path[end] == path[start]) continue
                if (path[start] != NO_CHORD_CLASS) {
                    val root = path[start] / 5
                    val members = FAMILY_MEMBERS.getValue(path[start] % 5).map { root * 5 + it }
                    val best = members.maxBy { chord ->
                        val average = (start until end).sumOf { logProbabilities[it][chord] } / (end - start)
                        if (chord % 5 >= 2) average - SEVENTH_COST else average
                    }
                    result.fill(best, start, end)
                }
                start = end
            }
            return result
        }

        /** The [ALTERNATIVE_COUNT] chords most likely over frames [start, end), other than [chosen]. */
        fun runnersUp(logProbabilities: Array<DoubleArray>, start: Int, end: Int, chosen: Int): List<Chord> {
            val averages = DoubleArray(NO_CHORD_CLASS) { chord -> (start until end).sumOf { exp(logProbabilities[it][chord]) } }
            return averages.indices.filter { it != chosen }.sortedByDescending { averages[it] }
                .take(ALTERNATIVE_COUNT).mapNotNull(::chordForClass)
        }

        private const val ALTERNATIVE_COUNT = 4

        private fun logSumExp(values: List<Double>): Double {
            val max = values.max()
            return if (max == Double.NEGATIVE_INFINITY) max else max + ln(values.sumOf { exp(it - max) })
        }

        private fun logSoftmax(scores: FloatArray): DoubleArray {
            val max = scores.max().toDouble()
            val logSum = ln(scores.sumOf { exp(it - max) }) + max
            return DoubleArray(scores.size) { scores[it] - logSum }
        }
    }
}
