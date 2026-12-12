package com.nirvaan.chordmind.chords

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * How loud each note from C1 to B7 is in each slice of audio (what the chord model listens to), plus
 * each slice's overall loudness (root mean square of its samples).
 */
class NoteSpectrogram(val frameTimesSeconds: DoubleArray, val noteLoudness: Array<FloatArray>, val frameLoudness: DoubleArray)

/**
 * Computes the chord model's input features. This must match `ml/features.py` exactly (same slices,
 * window and note filters), or the model would see different numbers on the phone than in training.
 *
 * It uses the same slices of audio as the template-matching baseline (ChromaExtractor, in the tests), but
 * instead of folding every octave into 12 note names it keeps all [NOTE_COUNT] notes apart, so the model
 * can hear which note is in the bass.
 */
class NoteSpectrogramExtractor(private val sampleRate: Int) {
    val frameSize: Int = nextPowerOfTwo((sampleRate * TARGET_FRAME_SECONDS).roundToInt())
    val hopSize: Int = frameSize / 4

    private val window = DoubleArray(frameSize) { 0.5 - 0.5 * cos(2 * PI * it / frameSize) }

    /**
     * For each note, the FFT bins that count towards it and how much: a triangle centred on the note's
     * frequency that reaches zero at the neighbouring note (or one bin away, when bins are wider).
     */
    private val noteFilters: List<Pair<IntArray, DoubleArray>> = List(NOTE_COUNT) { note ->
        val binWidth = sampleRate.toDouble() / frameSize
        val centre = 440.0 * 2.0.pow((LOWEST_NOTE + note - 69) / 12.0)
        val halfWidth = max(centre * (SEMITONE_RATIO - 1), binWidth)
        val bins = (0 until frameSize / 2).filter { abs(it * binWidth - centre) < halfWidth }
        bins.toIntArray() to DoubleArray(bins.size) { 1 - abs(bins[it] * binWidth - centre) / halfWidth }
    }

    fun extract(samples: FloatArray): NoteSpectrogram {
        val frameCount = if (samples.size < frameSize) 0 else (samples.size - frameSize) / hopSize + 1
        val times = DoubleArray(frameCount) { (it * hopSize + frameSize / 2.0) / sampleRate }
        val real = DoubleArray(frameSize)
        val imaginary = DoubleArray(frameSize)
        val magnitudes = DoubleArray(frameSize / 2)
        val frameLoudness = DoubleArray(frameCount)
        val loudness = Array(frameCount) { frame ->
            val start = frame * hopSize
            var sumOfSquares = 0.0
            for (i in 0 until frameSize) {
                sumOfSquares += samples[start + i].toDouble() * samples[start + i]
                real[i] = samples[start + i] * window[i]
                imaginary[i] = 0.0
            }
            frameLoudness[frame] = sqrt(sumOfSquares / frameSize)
            fft(real, imaginary)
            for (bin in magnitudes.indices) magnitudes[bin] = sqrt(real[bin] * real[bin] + imaginary[bin] * imaginary[bin])
            FloatArray(NOTE_COUNT) { note ->
                val (bins, weights) = noteFilters[note]
                var sum = 0.0
                for (i in bins.indices) sum += magnitudes[bins[i]] * weights[i]
                sum.toFloat()
            }
        }
        return NoteSpectrogram(times, loudness, frameLoudness)
    }

    companion object {
        const val LOWEST_NOTE = 24 // MIDI number of C1
        const val NOTE_COUNT = 84 // C1 to B7
        private const val TARGET_FRAME_SECONDS = 0.17
        private val SEMITONE_RATIO = 2.0.pow(1 / 12.0)

        private fun nextPowerOfTwo(value: Int): Int {
            var power = 1
            while (power < value) power = power shl 1
            return power
        }
    }
}
