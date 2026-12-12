package com.nirvaan.chordmind

import java.io.File
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem

/** Reads a PCM WAV file (16, 24 or 32-bit, any channel count) as mono samples between -1 and 1, plus its sample rate. */
fun readMonoWav(file: File): Pair<FloatArray, Int> {
    AudioSystem.getAudioInputStream(file).use { stream ->
        val format = stream.format
        require(format.encoding == AudioFormat.Encoding.PCM_SIGNED && !format.isBigEndian) {
            "expected little-endian signed PCM, got $format"
        }
        val bytesPerSample = format.sampleSizeInBits / 8
        require(bytesPerSample in 2..4) { "unsupported sample size: ${format.sampleSizeInBits} bits" }
        val channels = format.channels
        val fullScale = (1L shl (format.sampleSizeInBits - 1)).toFloat()

        val bytes = stream.readAllBytes()
        val frameCount = bytes.size / (bytesPerSample * channels)
        val samples = FloatArray(frameCount) { frame ->
            var sum = 0f
            for (channel in 0 until channels) {
                val offset = (frame * channels + channel) * bytesPerSample
                var value = 0
                for (byte in 0 until bytesPerSample) {
                    value = value or ((bytes[offset + byte].toInt() and 0xFF) shl (8 * byte))
                }
                // Sign-extend from the sample's bit width to a full Int.
                val unusedBits = 32 - format.sampleSizeInBits
                sum += ((value shl unusedBits) shr unusedBits) / fullScale
            }
            sum / channels
        }
        return samples to format.sampleRate.toInt()
    }
}
