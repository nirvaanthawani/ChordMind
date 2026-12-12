package com.nirvaan.chordmind.chords

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.ln1p

class ChordModelTest {
    @Test
    fun modelClassesMatchTheTrainingScript() {
        // ml/chords.py: class = root * 5 + quality (maj, min, 7, maj7, min7), 60 = no chord.
        assertEquals("C", ChordModel.chordForClass(0)?.name)
        assertEquals("Cm", ChordModel.chordForClass(1)?.name)
        assertEquals("G7", ChordModel.chordForClass(7 * 5 + 2)?.name)
        assertEquals("Fmaj7", ChordModel.chordForClass(5 * 5 + 3)?.name)
        assertEquals("Bm7", ChordModel.chordForClass(11 * 5 + 4)?.name)
        assertNull(ChordModel.chordForClass(ChordModel.NO_CHORD_CLASS))
    }

    @Test
    fun modelSeesLogLoudnessOfNotesFromFSharp1() {
        val loudness = FloatArray(NoteSpectrogramExtractor.NOTE_COUNT) { it.toFloat() }
        val input = ChordModel.modelInput(loudness)

        assertEquals(72, input.size)
        assertEquals(ln1p(6f), input.first(), 1e-6f)
        assertEquals(ln1p(77f), input.last(), 1e-6f)
    }

    @Test
    fun chunksKeepEveryFrameExactlyOnceWithContextAroundIt() {
        val chunks = ChordModel.chunks(2500)

        assertEquals((0 until 2500).toList(), chunks.flatMap { it.keepStart until it.keepEnd })
        for (chunk in chunks) {
            assertEquals(maxOf(0, chunk.keepStart - 64), chunk.inputStart)
            assertEquals(minOf(2500, chunk.keepEnd + 64), chunk.inputEnd)
        }
        assertEquals(emptyList<ChordModel.Chunk>(), ChordModel.chunks(0))
    }

    @Test
    fun decodingIgnoresAOneFrameBlipAndLeavesGapsForNoChord() {
        val g = 7 * 5
        val d = 2 * 5
        val sequence = List(20) { g } + listOf(d) + List(19) { g } + List(20) { d } + List(10) { ChordModel.NO_CHORD_CLASS }
        val scores = Array(sequence.size) { frame -> FloatArray(ChordModel.CLASS_COUNT).also { it[sequence[frame]] = 10f } }
        val times = DoubleArray(sequence.size) { 0.05 + it * 0.1 }

        val segments = ChordModel.decode(scores, times, DoubleArray(sequence.size) { 0.5 }, hopSeconds = 0.1)

        assertEquals(listOf("G", "D"), segments.map { it.chord.name })
        assertEquals(0.0, segments[0].startSeconds, 1e-9)
        assertEquals(4.0, segments[1].startSeconds, 1e-9)
        assertEquals(6.0, segments[1].endSeconds, 1e-9)
    }

    @Test
    fun nearSilenceIsNoChordWhateverTheModelSays() {
        val g = 7 * 5
        val scores = Array(30) { FloatArray(ChordModel.CLASS_COUNT).also { it[g] = 10f } }
        val loudness = DoubleArray(30) { if (it < 10) 0.004 else 0.5 } // the first second is under 1% of the loudest

        val segments = ChordModel.decode(scores, DoubleArray(30) { 0.05 + it * 0.1 }, loudness, hopSeconds = 0.1)

        assertEquals(listOf("G"), segments.map { it.chord.name })
        assertEquals(1.0, segments[0].startSeconds, 1e-9)
    }

    @Test
    fun aBriefSwitchToTheSameRootWithAnotherQualityIsIgnored() {
        // Em, then half a second the model is sure is Cmaj7 (Em still ringing over a new C bass note), then C.
        val em = 4 * 5 + 1
        val cMaj7 = 0 * 5 + 3
        val c = 0
        val sequence = List(30) { em } + List(6) { cMaj7 } + List(30) { c }
        val scores = Array(sequence.size) { frame ->
            FloatArray(ChordModel.CLASS_COUNT).also {
                it[sequence[frame]] = 6f
                if (sequence[frame] == cMaj7) it[c] = 2f
            }
        }

        val segments = ChordModel.decode(scores, DoubleArray(sequence.size) { 0.05 + it * 0.1 }, DoubleArray(sequence.size) { 0.5 }, 0.1)

        assertEquals(listOf("Em", "C"), segments.map { it.chord.name })
    }

    /**
     * 3 seconds the model leans slightly to C over Cm (a power chord: no 3rd to tell them apart), after 2 seconds
     * each of [before]. Returns the chord names decoded.
     */
    private fun decodeUnclearCAfter(vararg before: Int): List<String> {
        val sequence = before.flatMap { chord -> List(20) { chord } } + List(30) { -1 }
        val scores = Array(sequence.size) { frame ->
            FloatArray(ChordModel.CLASS_COUNT).also {
                if (sequence[frame] >= 0) {
                    it[sequence[frame]] = 6f
                } else {
                    it[0] = 3f // C
                    it[1] = 2.5f // Cm
                }
            }
        }
        val times = DoubleArray(sequence.size) { 0.05 + it * 0.1 }
        return ChordModel.decode(scores, times, DoubleArray(sequence.size) { 0.5 }, 0.1).map { it.chord.name }
    }

    @Test
    fun inAMinorKeyAnUnclearChordIsReadAsMinor() {
        // Ab, Bb, Eb and Gm point to C minor (Eb major's chords), where Cm belongs and C doesn't: Rolling in the Deep.
        assertEquals("Cm", decodeUnclearCAfter(8 * 5, 10 * 5, 3 * 5, 7 * 5 + 1).last())
    }

    @Test
    fun inAMajorKeyTheSameChordStaysMajor() {
        // F, G and Am point to C major, where C belongs.
        assertEquals("C", decodeUnclearCAfter(5 * 5, 7 * 5, 9 * 5 + 1).last())
    }

    @Test
    fun keyChordsAreTheMajorKeysSixChords() {
        val names = ChordModel.keyChords(3).map { ChordModel.chordForClass(it)?.name }.toSet()

        assertEquals(setOf("Eb", "Ab", "Bb", "Fm", "Gm", "Cm"), names) // Eb major = C minor
    }

    /** Raw scores for a model that gives [probabilities] to the classes listed and shares the rest evenly. */
    private fun scoresFor(probabilities: Map<Int, Double>): FloatArray {
        val rest = (1 - probabilities.values.sum()) / (ChordModel.CLASS_COUNT - probabilities.size)
        return FloatArray(ChordModel.CLASS_COUNT) { ln(probabilities[it] ?: rest).toFloat() }
    }

    @Test
    fun averagingTrustsASureModelOverAnUnsureOne() {
        val c = 0
        val d = 2 * 5
        val sureOfC = scoresFor(mapOf(c to 0.9))
        val leansD = scoresFor(mapOf(d to 0.55, c to 0.44))

        val average = ChordModel.averageLogProbabilities(listOf(sureOfC, leansD))

        assertEquals((0.9 + 0.44) / 2, exp(average[c].toDouble()), 1e-4)
        assertEquals(c, average.indices.maxBy { average[it] })
        assertEquals(1.0, average.sumOf { exp(it.toDouble()) }, 1e-4)
    }

    @Test
    fun averagingOneModelKeepsItsAnswer() {
        val scores = scoresFor(mapOf(7 * 5 to 0.7))

        val average = ChordModel.averageLogProbabilities(listOf(scores))

        assertEquals(0.7, exp(average[7 * 5].toDouble()), 1e-4)
    }

    private val g = 7 * 5
    private val g7 = 7 * 5 + 2
    private val em = 4 * 5 + 1

    /** Log-probabilities for one frame: [given] classes get their share, the rest split what's left. */
    private fun logProbabilities(given: Map<Int, Double>): DoubleArray {
        val rest = (1 - given.values.sum()) / (ChordModel.CLASS_COUNT - given.size)
        return DoubleArray(ChordModel.CLASS_COUNT) { ln(given[it] ?: rest) }
    }

    @Test
    fun seventhsVoteForTheirPlainChordSoASplitGBeatsEm() {
        // Em alone is the single most likely class, but G and G7 together are more likely: it's some kind of G.
        val families = ChordModel.familyLogProbabilities(logProbabilities(mapOf(em to 0.40, g7 to 0.30, g to 0.15)))

        assertEquals(g, families.indices.maxBy { families[it] })
        assertEquals(Double.NEGATIVE_INFINITY, families[g7], 0.0)
    }

    @Test
    fun aWeakSeventhIsShownAsThePlainChord() {
        val frames = Array(10) { logProbabilities(mapOf(g7 to 0.30, g to 0.15)) } // G7 only twice as likely

        val chords = ChordModel.addSevenths(IntArray(10) { g }, frames)

        assertEquals(List(10) { g }, chords.toList())
    }

    @Test
    fun aClearSeventhIsStillShown() {
        val frames = Array(10) { logProbabilities(mapOf(g7 to 0.90, g to 0.05)) } // G7 18 times as likely

        val chords = ChordModel.addSevenths(IntArray(10) { g }, frames)

        assertEquals(List(10) { g7 }, chords.toList())
    }
}
