package com.nirvaan.chordmind.chords

import com.nirvaan.chordmind.readMonoWav
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.max

class NoteSpectrogramTest {
    /** The chord model was trained on features from ml/features.py; the app must compute the same numbers. */
    @Test
    fun matchesThePythonFeaturesTheModelWasTrainedOn() {
        val (samples, sampleRate) = readMonoWav(File("src/test/resources/recordings/g_d_em_c.wav"))
        val spectrogram = NoteSpectrogramExtractor(sampleRate).extract(samples)

        val fixture = File("src/test/resources/features/g_d_em_c_notes.csv").readLines()
        val expectedFrameCount = fixture.first().substringAfter("; ").substringBefore(" frames").toInt()
        assertEquals(expectedFrameCount, spectrogram.frameTimesSeconds.size)

        for (line in fixture.drop(1)) {
            val fields = line.split(",")
            val frame = fields[0].toInt()
            assertEquals(fields[1].toDouble(), spectrogram.frameTimesSeconds[frame], 1e-6)
            val expected = fields.drop(2).map { it.toFloat() }
            val actual = spectrogram.noteLoudness[frame]
            assertEquals(NoteSpectrogramExtractor.NOTE_COUNT, actual.size)
            val loudest = expected.max()
            for (note in expected.indices) {
                val difference = abs(expected[note] - actual[note])
                assert(difference <= max(1e-4f * loudest, 1e-5f * abs(expected[note]))) {
                    "frame $frame, note $note: Python ${expected[note]}, Kotlin ${actual[note]}"
                }
            }
        }
    }

    @Test
    fun audioShorterThanOneSliceGivesNoFrames() {
        val spectrogram = NoteSpectrogramExtractor(44100).extract(FloatArray(1000))
        assertEquals(0, spectrogram.frameTimesSeconds.size)
    }
}
