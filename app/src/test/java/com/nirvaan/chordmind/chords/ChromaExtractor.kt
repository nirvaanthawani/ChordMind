package com.nirvaan.chordmind.chords

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** How strongly each of the 12 notes sounds in one short slice of audio, centred at [timeSeconds]. */
class ChromaFrame(val timeSeconds: Double, val chroma: DoubleArray, val loudness: Double)

/**
 * Turns audio samples into a chromagram: a sequence of [ChromaFrame]s, one every [hopSeconds].
 *
 * For each slice of audio we run an FFT, then add up the energy of every frequency that belongs to
 * the same note name (all the C's together, all the C#'s together, and so on), whatever the octave.
 */
class ChromaExtractor(private val sampleRate: Int) {
    init {
        require(sampleRate >= MIN_SAMPLE_RATE) { "sample rate too low for chord detection: $sampleRate Hz" }
    }

    /** About 0.17 s of audio per FFT: long enough to tell neighbouring low notes apart. */
    val frameSize: Int = nextPowerOfTwo((sampleRate * TARGET_FRAME_SECONDS).roundToInt())
    val hopSize: Int = frameSize / 4
    val hopSeconds: Double get() = hopSize.toDouble() / sampleRate

    private val window = DoubleArray(frameSize) { 0.5 - 0.5 * cos(2 * PI * it / frameSize) }

    /** For each FFT bin, which pitch class (0 = C ... 11 = B) it belongs to, or -1 if outside the guitar range. */
    private val binPitchClass = IntArray(frameSize / 2) { bin ->
        val frequency = bin.toDouble() * sampleRate / frameSize
        if (frequency < MIN_FREQUENCY_HZ || frequency > MAX_FREQUENCY_HZ) {
            -1
        } else {
            val midiNote = 69 + 12 * log2(frequency / 440.0)
            Math.floorMod(midiNote.roundToInt(), 12)
        }
    }

    fun extract(samples: FloatArray): List<ChromaFrame> {
        val frames = mutableListOf<ChromaFrame>()
        val real = DoubleArray(frameSize)
        val imaginary = DoubleArray(frameSize)
        var start = 0
        while (start + frameSize <= samples.size) {
            var sumOfSquares = 0.0
            for (i in 0 until frameSize) {
                val sample = samples[start + i].toDouble()
                sumOfSquares += sample * sample
                real[i] = sample * window[i]
                imaginary[i] = 0.0
            }
            fft(real, imaginary)

            val chroma = DoubleArray(12)
            for (bin in binPitchClass.indices) {
                val pitchClass = binPitchClass[bin]
                if (pitchClass >= 0) {
                    chroma[pitchClass] += sqrt(real[bin] * real[bin] + imaginary[bin] * imaginary[bin])
                }
            }
            // Log compression stops one loud note (often the bass) from drowning out the others.
            for (i in chroma.indices) chroma[i] = ln(1 + LOG_COMPRESSION * chroma[i])

            val centreSeconds = (start + frameSize / 2).toDouble() / sampleRate
            frames += ChromaFrame(centreSeconds, chroma, sqrt(sumOfSquares / frameSize))
            start += hopSize
        }
        return frames
    }

    private companion object {
        const val MIN_SAMPLE_RATE = 8000
        const val TARGET_FRAME_SECONDS = 0.17
        const val MIN_FREQUENCY_HZ = 70.0 // just below a guitar's low E (82 Hz)
        const val MAX_FREQUENCY_HZ = 2100.0
        const val LOG_COMPRESSION = 1.0

        fun nextPowerOfTwo(value: Int): Int {
            var power = 1
            while (power < value) power = power shl 1
            return power
        }
    }
}
