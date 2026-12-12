package com.nirvaan.chordmind.chords

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * In-place radix-2 Fast Fourier Transform.
 *
 * Splits a block of audio into the frequencies it contains. [real] holds the samples on the way in;
 * afterwards [real] and [imaginary] hold the complex value of each frequency bin.
 * Both arrays must have the same power-of-two length.
 */
fun fft(real: DoubleArray, imaginary: DoubleArray) {
    val size = real.size
    require(size == imaginary.size) { "real and imaginary parts must be the same length" }
    require(size > 0 && size and (size - 1) == 0) { "FFT size must be a power of two, was $size" }

    // Reorder the input so the butterflies below can combine neighbours (bit-reversal permutation).
    var j = 0
    for (i in 1 until size) {
        var bit = size shr 1
        while (j and bit != 0) {
            j = j xor bit
            bit = bit shr 1
        }
        j = j xor bit
        if (i < j) {
            real[i] = real[j].also { real[j] = real[i] }
            imaginary[i] = imaginary[j].also { imaginary[j] = imaginary[i] }
        }
    }

    // Combine small transforms into bigger ones: sizes 2, 4, 8, ... up to the full block.
    var length = 2
    while (length <= size) {
        val angle = -2 * PI / length
        val stepReal = cos(angle)
        val stepImaginary = sin(angle)
        for (start in 0 until size step length) {
            var twiddleReal = 1.0
            var twiddleImaginary = 0.0
            for (k in 0 until length / 2) {
                val even = start + k
                val odd = even + length / 2
                val oddReal = real[odd] * twiddleReal - imaginary[odd] * twiddleImaginary
                val oddImaginary = real[odd] * twiddleImaginary + imaginary[odd] * twiddleReal
                real[odd] = real[even] - oddReal
                imaginary[odd] = imaginary[even] - oddImaginary
                real[even] += oddReal
                imaginary[even] += oddImaginary
                val nextTwiddleReal = twiddleReal * stepReal - twiddleImaginary * stepImaginary
                twiddleImaginary = twiddleReal * stepImaginary + twiddleImaginary * stepReal
                twiddleReal = nextTwiddleReal
            }
        }
        length = length shl 1
    }
}
