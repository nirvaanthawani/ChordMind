package com.nirvaan.chordmind.chords

import com.nirvaan.chordmind.readMonoWav
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

class ChordDetectorTest {
    private val detector = ChordDetector()

    @Test
    fun detectsSyntheticStrummedProgressionWithAccurateTimes() {
        val sampleRate = 22050
        val chordSeconds = 3.0
        val samples = synthesizeProgression(listOf(G_OPEN, D_OPEN, E_MINOR_OPEN, C_OPEN), chordSeconds, sampleRate)

        val segments = detector.detect(samples, sampleRate)

        assertEquals(listOf("G", "D", "Em", "C"), segments.map { it.chord.name })
        segments.forEachIndexed { index, segment ->
            assertEquals("start of ${segment.chord}", index * chordSeconds, segment.startSeconds, MAX_TIMING_ERROR)
        }
    }

    @Test
    fun detectsSeventhChordsWhenTheSeventhIsPlayed() {
        val sampleRate = 22050
        val samples = synthesizeProgression(listOf(G7_OPEN, C_OPEN, A_MINOR_7_OPEN), chordSeconds = 3.0, sampleRate)

        val segments = detector.detect(samples, sampleRate)

        assertEquals(listOf("G7", "C", "Am7"), segments.map { it.chord.name })
    }

    @Test
    fun silenceHasNoChords() {
        assertTrue(detector.detect(FloatArray(22050 * 3), 22050).isEmpty())
    }

    @Test
    fun audioShorterThanOneFrameHasNoChords() {
        assertTrue(detector.detect(FloatArray(100), 22050).isEmpty())
    }

    @Test
    fun detectsRecordedGuitarProgression() {
        val (samples, sampleRate) = readMonoWav(File(javaClass.getResource("/recordings/g_d_em_c.wav")!!.toURI()))

        val segments = detector.detect(samples, sampleRate)

        assertEquals(listOf("G", "D", "Em", "C"), segments.map { it.chord.name })
        // First strum of each chord, measured from the waveform's attacks.
        val chordChangeSeconds = listOf(0.78, 4.00, 7.30, 10.62)
        segments.zip(chordChangeSeconds).forEach { (segment, expectedStart) ->
            assertEquals("start of ${segment.chord}", expectedStart, segment.startSeconds, MAX_TIMING_ERROR)
        }
    }

    private companion object {
        const val MAX_TIMING_ERROR = 0.5

        // MIDI note numbers for common open-position guitar voicings.
        val G_OPEN = listOf(43, 47, 50, 55, 59, 67)
        val D_OPEN = listOf(50, 57, 62, 66)
        val E_MINOR_OPEN = listOf(40, 47, 52, 55, 59, 64)
        val C_OPEN = listOf(48, 52, 55, 60, 64)
        val G7_OPEN = listOf(43, 47, 50, 55, 59, 65)
        val A_MINOR_7_OPEN = listOf(45, 52, 55, 60, 64)

        /** Fake guitar: each chord strummed every 0.75 s, notes with overtones that fade out. */
        fun synthesizeProgression(chords: List<List<Int>>, chordSeconds: Double, sampleRate: Int): FloatArray {
            val strumSeconds = 0.75
            val samplesPerChord = (chordSeconds * sampleRate).toInt()
            val samples = FloatArray(samplesPerChord * chords.size)
            for ((chordIndex, notes) in chords.withIndex()) {
                for (i in 0 until samplesPerChord) {
                    val time = i.toDouble() / sampleRate
                    val sinceStrum = time % strumSeconds
                    var value = 0.0
                    for (note in notes) {
                        val frequency = 440.0 * 2.0.pow((note - 69) / 12.0)
                        for (harmonic in 1..5) {
                            value += sin(2 * PI * frequency * harmonic * time) / harmonic
                        }
                    }
                    samples[chordIndex * samplesPerChord + i] = (0.05 * value * exp(-3 * sinceStrum)).toFloat()
                }
            }
            return samples
        }
    }
}
