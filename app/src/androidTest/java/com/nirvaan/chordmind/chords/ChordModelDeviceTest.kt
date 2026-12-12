package com.nirvaan.chordmind.chords

import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.nirvaan.chordmind.audio.AudioDecoder
import com.nirvaan.chordmind.audio.DecodedAudio
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Runs the real chord model on the phone, the same way the app does: decode the file, then detect. */
@RunWith(AndroidJUnit4::class)
class ChordModelDeviceTest {
    private val appContext = InstrumentationRegistry.getInstrumentation().targetContext

    private fun decodeRecording(): DecodedAudio {
        val recording = File(appContext.cacheDir, "g_d_em_c.wav")
        InstrumentationRegistry.getInstrumentation().context.assets.open("g_d_em_c.wav").use { input ->
            recording.outputStream().use { input.copyTo(it) }
        }
        return AudioDecoder(appContext).decode(Uri.fromFile(recording))
    }

    @Test
    fun findsGDEmCInNirvaansRecordingWithEveryChangeWithinHalfASecond() {
        val audio = decodeRecording()

        val segments = ChordModel.load(appContext).use { it.detect(audio.samples, audio.sampleRate) }

        // The same strict bar as the baseline's unit test: right chords, in order, no extras.
        assertEquals(listOf("G", "D", "Em", "C"), segments.map { it.chord.name })
        for ((segment, expectedStart) in segments.zip(listOf(0.78, 4.00, 7.30, 10.62))) {
            assertEquals("${segment.chord.name} starts", expectedStart, segment.startSeconds, 0.5)
        }
    }

    /** This crashed (2026-11-03): the second song's length didn't match the first one's. */
    @Test
    fun oneModelHandlesSongsOfDifferentLengthsOneAfterAnother() {
        val audio = decodeRecording()
        val firstHalf = audio.samples.copyOf(audio.samples.size / 2)
        val fourTimesOver = FloatArray(audio.samples.size * 4) { audio.samples[it % audio.samples.size] } // needs 2 chunks

        ChordModel.load(appContext).use { model ->
            assertEquals(listOf("G", "D"), model.detect(firstHalf, audio.sampleRate).map { it.chord.name })
            assertEquals(listOf("G", "D", "Em", "C"), model.detect(audio.samples, audio.sampleRate).map { it.chord.name })
            val long = model.detect(fourTimesOver, audio.sampleRate).map { it.chord.name }
            assertEquals(List(4) { listOf("G", "D", "Em", "C") }.flatten(), long)
        }
    }
}
