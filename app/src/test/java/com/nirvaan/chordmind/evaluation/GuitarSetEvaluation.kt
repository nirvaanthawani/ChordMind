package com.nirvaan.chordmind.evaluation

import com.google.gson.JsonParser
import com.nirvaan.chordmind.chords.ChordDetector
import com.nirvaan.chordmind.chords.SeventhThresholds
import com.nirvaan.chordmind.readMonoWav
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * Scores the chord detector on GuitarSet (https://guitarset.weebly.com, CC BY 4.0): 360 recordings of
 * real guitar playing, each labelled with its chords. It takes a couple of minutes, so it only runs
 * when CHORDMIND_EVALUATE=1 and the dataset is downloaded.
 *
 * Expects the dataset in $GUITARSET_DIR, or %LOCALAPPDATA%\ChordMindData\guitarset, containing the
 * unzipped `annotation/` and `audio_mono-mic/` folders. Run it with:
 *   CHORDMIND_EVALUATE=1 ./gradlew testDebugUnitTest --tests "*GuitarSetEvaluation*"
 * The report is printed and saved next to the dataset as reports/latest.txt.
 */
class GuitarSetEvaluation {
    private val datasetDir: File = System.getenv("GUITARSET_DIR")?.let(::File)
        ?: File(System.getenv("LOCALAPPDATA") ?: "", "ChordMindData/guitarset")

    @Test
    fun scoreDetectorOnGuitarSet() {
        val annotationDir = File(datasetDir, "annotation")
        val audioDir = File(datasetDir, "audio_mono-mic")
        assumeTrue("Set CHORDMIND_EVALUATE=1 to run the GuitarSet evaluation", System.getenv("CHORDMIND_EVALUATE") == "1")
        assumeTrue("GuitarSet not found in $datasetDir", annotationDir.isDirectory && audioDir.isDirectory)

        // Step 1 (plain chords) runs once per recording; step 2 (7ths) is cheap, so we try many thresholds.
        val detector = ChordDetector()
        val versions: Map<String, SeventhThresholds?> = linkedMapOf(
            "Plain chords only" to null,
            "App default" to ChordDetector.DEFAULT_SEVENTH_THRESHOLDS,
        ) + FLAT_SEVENTH_THRESHOLDS.flatMap { flat ->
            MAJOR_SEVENTH_THRESHOLDS.map { major ->
                "7ths at %.1f / maj7 at %.1f".format(Locale.US, flat, major) to SeventhThresholds(flat, major)
            }
        }
        val results = versions.keys.associateWith { mutableListOf<RecordingResult>() }

        for (jams in annotationDir.listFiles { file -> file.extension == "jams" }!!.sorted()) {
            val name = jams.nameWithoutExtension
            val (samples, sampleRate) = readMonoWav(File(audioDir, "${name}_mic.wav"))
            val reference = chordAnnotation(jams, LEAD_SHEET)
            val played = chordAnnotation(jams, PLAYED)
            val triads = detector.findTriads(samples, sampleRate)
            for ((label, thresholds) in versions) {
                val detected = ChordDetector.addSevenths(triads, thresholds)
                results.getValue(label) += RecordingResult(
                    name = name,
                    majMin = ChordAccuracy.score(detected, reference, Scoring.MAJ_MIN),
                    sevenths = ChordAccuracy.score(detected, reference, Scoring.SEVENTHS),
                    playedSevenths = ChordAccuracy.score(detected, played, Scoring.SEVENTHS),
                    root = ChordAccuracy.score(detected, reference, rootOnly = true),
                    silentFraction = 1 - detected.sumOf { it.durationSeconds } / (samples.size.toDouble() / sampleRate),
                )
            }
        }

        val report = buildReport(results)
        println(report)
        File(datasetDir.parentFile, "reports").apply { mkdirs() }.resolve("latest.txt").writeText(report)
    }

    private class RecordingResult(
        val name: String,
        val majMin: AccuracyResult,
        val sevenths: AccuracyResult,
        /** 7ths scored against what the player actually played, which often adds 7ths the lead sheet doesn't show. */
        val playedSevenths: AccuracyResult,
        val root: AccuracyResult,
        /** How much of the recording the detector left without any chord. */
        val silentFraction: Double,
    ) {
        /** "comp" (accompaniment) or "solo" (melody over chords). */
        val part: String get() = name.substringAfterLast('_')

        /** Bossa nova, funk, jazz, rock or singer-songwriter, from names like "00_BN1-129-Eb_comp". */
        val style: String get() = STYLES.getValue(name.substringAfter('_').takeWhile { it.isLetter() })
    }

    /**
     * Each file has two chord annotations: [LEAD_SHEET], the chords the player was given, and [PLAYED],
     * the chords they actually played (with every 7th, sus and added note).
     */
    private fun chordAnnotation(jams: File, which: Int): List<ReferenceSegment> {
        val annotations = JsonParser.parseString(jams.readText()).asJsonObject.getAsJsonArray("annotations")
        val chords = annotations.map { it.asJsonObject }.filter { it.get("namespace").asString == "chord" }[which]
        return chords.getAsJsonArray("data").map { observation ->
            val fields = observation.asJsonObject
            val start = fields.get("time").asDouble
            ReferenceSegment(fields.get("value").asString, start, start + fields.get("duration").asDouble)
        }
    }

    private fun buildReport(resultsByDetector: Map<String, List<RecordingResult>>): String = buildString {
        fun line(label: String, group: List<RecordingResult>) {
            appendLine(
                String.format(
                    Locale.US, "%-30s %3d   chords %5.1f%%   roots %5.1f%%   7ths: lead sheet %5.1f%%, played %5.1f%%",
                    label, group.size, 100 * total(group) { it.majMin }, 100 * total(group) { it.root },
                    100 * total(group) { it.sevenths }, 100 * total(group) { it.playedSevenths },
                ),
            )
        }

        appendLine("ChordMind on GuitarSet, scored against the lead-sheet chords")
        appendLine("chords = major/minor right (G7 counts as G); roots = root note right;")
        appendLine("7ths = the 7th right too, against the lead sheet and against what was actually played")
        appendLine()
        appendLine("Versions on comp recordings, best played-7ths first:")
        val comp = resultsByDetector.mapValues { (_, results) -> results.filter { it.part == "comp" } }
        for ((label, results) in comp.entries.sortedByDescending { (_, results) -> total(results) { it.playedSevenths } }) {
            line("  $label", results)
        }
        appendLine()

        val results = resultsByDetector.getValue("App default")
        appendLine("App default in detail:")
        line("All", results)
        for ((part, group) in results.groupBy { it.part }.toSortedMap()) line(part, group)
        appendLine()
        for ((style, group) in results.groupBy { it.style }.toSortedMap()) {
            line(style, group)
            for ((part, styleAndPart) in group.groupBy { it.part }.toSortedMap()) line("  $part", styleAndPart)
        }
        appendLine()
        appendLine("Hardest recordings:")
        for (result in results.sortedBy { it.majMin.accuracy }.take(5)) {
            appendLine(
                String.format(
                    Locale.US, "  %-28s %5.1f%%   (no chord detected for %.0f%% of it)",
                    result.name, 100 * result.majMin.accuracy, 100 * result.silentFraction,
                ),
            )
        }
    }

    private fun total(group: List<RecordingResult>, score: (RecordingResult) -> AccuracyResult): Double =
        group.fold(AccuracyResult.ZERO) { sum, it -> sum + score(it) }.accuracy

    private companion object {
        const val LEAD_SHEET = 0
        const val PLAYED = 1
        val FLAT_SEVENTH_THRESHOLDS = listOf(0.5, 0.7, 0.9, 1.1, 1.4, 1.8)
        val MAJOR_SEVENTH_THRESHOLDS = listOf(0.9, 1.3, 1.8)

        val STYLES = mapOf(
            "BN" to "Bossa nova",
            "Funk" to "Funk",
            "Jazz" to "Jazz",
            "Rock" to "Rock",
            "SS" to "Singer-songwriter",
        )
    }
}
