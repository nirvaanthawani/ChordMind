package com.nirvaan.chordmind.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nirvaan.chordmind.chords.Chord
import com.nirvaan.chordmind.chords.ChordShapes
import com.nirvaan.chordmind.chords.Fingering

private const val SHOWN_FRETS = 5

/**
 * A small chord chart: strings run top to bottom with the low E on the left, the thick line at the top is
 * the nut, dots are fingers, a bar is a barre, × means don't play that string and ○ means play it open.
 * Chords higher up the neck show their first fret ("3fr") on the left. [name] is how the chord is written
 * for the song's key (G#m rather than Abm), for screen readers.
 */
@Composable
fun ChordDiagram(chord: Chord, color: Color, modifier: Modifier = Modifier, name: String = chord.name) {
    val fingering = ChordShapes.fingeringFor(chord)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.semantics { contentDescription = "How to play $name: ${describe(fingering)}" },
    ) {
        Text(
            if (fingering.firstShownFret > 1) "${fingering.firstShownFret}fr" else "",
            style = MaterialTheme.typography.labelSmall,
            color = color,
            textAlign = TextAlign.End,
            modifier = Modifier.width(22.dp),
        )
        Canvas(Modifier.size(width = 40.dp, height = 50.dp)) { drawFingering(fingering, color) }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawFingering(fingering: Fingering, color: Color) {
    val top = size.height * 0.2f // room for × and ○
    val stringGap = size.width / (Fingering.STRING_COUNT + 1)
    val fretGap = (size.height - top) / SHOWN_FRETS
    val thin = 1.dp.toPx()
    fun stringX(string: Int) = stringGap * (string + 1)
    fun fretY(line: Int) = top + fretGap * line

    for (string in 0 until Fingering.STRING_COUNT) {
        drawLine(color, Offset(stringX(string), fretY(0)), Offset(stringX(string), fretY(SHOWN_FRETS)), thin)
    }
    for (line in 0..SHOWN_FRETS) {
        val isNut = line == 0 && fingering.firstShownFret == 1
        drawLine(color, Offset(stringX(0), fretY(line)), Offset(stringX(5), fretY(line)), if (isNut) thin * 3 else thin)
    }

    val dot = minOf(stringGap, fretGap) * 0.38f
    fingering.barreFret?.let { barre ->
        val held = fingering.frets.indices.filter { fingering.frets[it] == barre }
        val y = fretY(0) + fretGap / 2
        drawLine(color, Offset(stringX(held.first()), y), Offset(stringX(held.last()), y), dot * 2, StrokeCap.Round)
    }
    for ((string, fret) in fingering.frets.withIndex()) {
        val x = stringX(string)
        val markY = top / 2
        when {
            fret < 0 -> {
                drawLine(color, Offset(x - dot * 0.7f, markY - dot * 0.7f), Offset(x + dot * 0.7f, markY + dot * 0.7f), thin)
                drawLine(color, Offset(x - dot * 0.7f, markY + dot * 0.7f), Offset(x + dot * 0.7f, markY - dot * 0.7f), thin)
            }
            fret == 0 -> drawCircle(color, dot * 0.7f, Offset(x, markY), style = Stroke(thin))
            fret != fingering.barreFret -> {
                val row = fret - fingering.firstShownFret // 0 = the first fret space shown
                drawCircle(color, dot, Offset(x, fretY(row) + fretGap / 2))
            }
        }
    }
}

/** For screen readers: e.g. "strings low to high: muted, 3, 2, open, 1, open". */
private fun describe(fingering: Fingering): String = "strings low to high: " + fingering.frets.joinToString {
    when (it) {
        -1 -> "muted"
        0 -> "open"
        else -> "fret $it"
    }
}
