package com.nirvaan.chordmind.audio

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Raw mono audio: [samples] between -1 and 1, [sampleRate] of them per second. */
class DecodedAudio(val samples: FloatArray, val sampleRate: Int) {
    val durationSeconds: Double get() = samples.size.toDouble() / sampleRate
}

/** Thrown when a file can't be turned into audio; [message] is shown to the user. */
class AudioDecodingException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * Decodes compressed audio (MP3, M4A/AAC, WAV, OGG, FLAC...) into raw samples using Android's
 * built-in decoders: MediaExtractor reads the file's compressed packets and MediaCodec decodes them.
 */
class AudioDecoder(private val context: Context) {

    fun decode(uri: Uri): DecodedAudio {
        val extractor = MediaExtractor()
        try {
            try {
                extractor.setDataSource(context, uri, null)
            } catch (e: Exception) {
                throw AudioDecodingException("Couldn't open this file.", e)
            }
            val trackIndex = (0 until extractor.trackCount).firstOrNull { index ->
                extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw AudioDecodingException("This file doesn't contain any audio.")

            val format = extractor.getTrackFormat(trackIndex)
            if (format.containsKey(MediaFormat.KEY_DURATION) &&
                format.getLong(MediaFormat.KEY_DURATION) > MAX_DURATION_MICROSECONDS
            ) {
                throw AudioDecodingException("This file is longer than ${MAX_DURATION_MINUTES} minutes. Try a single song.")
            }
            extractor.selectTrack(trackIndex)

            val mime = format.getString(MediaFormat.KEY_MIME)!!
            val codec = try {
                MediaCodec.createDecoderByType(mime).apply {
                    configure(format, null, null, 0)
                    start()
                }
            } catch (e: Exception) {
                throw AudioDecodingException("This phone can't decode this kind of audio ($mime).", e)
            }
            try {
                return decodeTrack(extractor, codec, format)
            } finally {
                codec.stop()
                codec.release()
            }
        } finally {
            extractor.release()
        }
    }

    private fun decodeTrack(extractor: MediaExtractor, codec: MediaCodec, inputFormat: MediaFormat): DecodedAudio {
        val output = MonoSampleBuffer()
        var channelCount = inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
        var sampleRate = inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        var isFloatPcm = false
        val info = MediaCodec.BufferInfo()
        var inputDone = false

        while (true) {
            if (!inputDone) {
                val inputIndex = codec.dequeueInputBuffer(TIMEOUT_MICROSECONDS)
                if (inputIndex >= 0) {
                    val size = extractor.readSampleData(codec.getInputBuffer(inputIndex)!!, 0)
                    if (size < 0) {
                        codec.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        inputDone = true
                    } else {
                        codec.queueInputBuffer(inputIndex, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
            }

            val outputIndex = codec.dequeueOutputBuffer(info, TIMEOUT_MICROSECONDS)
            if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                val outputFormat = codec.outputFormat
                channelCount = outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                sampleRate = outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                isFloatPcm = outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING) &&
                    outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
            } else if (outputIndex >= 0) {
                val buffer = codec.getOutputBuffer(outputIndex)!!
                buffer.position(info.offset)
                buffer.limit(info.offset + info.size)
                output.appendInterleaved(buffer.order(ByteOrder.nativeOrder()), channelCount, isFloatPcm)
                codec.releaseOutputBuffer(outputIndex, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }

        if (output.size == 0) throw AudioDecodingException("This file decoded to silence.")
        return DecodedAudio(output.toFloatArray(), sampleRate)
    }

    /** Collects decoded audio, averaging stereo (or more) channels down to one. */
    private class MonoSampleBuffer {
        private var samples = FloatArray(1 shl 16)
        var size = 0
            private set

        fun appendInterleaved(pcm: ByteBuffer, channelCount: Int, isFloat: Boolean) {
            val bytesPerSample = if (isFloat) 4 else 2
            val frameCount = pcm.remaining() / (bytesPerSample * channelCount)
            ensureCapacity(size + frameCount)
            repeat(frameCount) {
                var sum = 0f
                repeat(channelCount) {
                    sum += if (isFloat) pcm.float else pcm.short / 32768f
                }
                samples[size++] = sum / channelCount
            }
        }

        fun toFloatArray(): FloatArray = samples.copyOf(size)

        private fun ensureCapacity(needed: Int) {
            if (needed > samples.size) samples = samples.copyOf(maxOf(needed, samples.size * 2))
        }
    }

    private companion object {
        const val TIMEOUT_MICROSECONDS = 10_000L
        const val MAX_DURATION_MINUTES = 15
        const val MAX_DURATION_MICROSECONDS = MAX_DURATION_MINUTES * 60 * 1_000_000L
    }
}
