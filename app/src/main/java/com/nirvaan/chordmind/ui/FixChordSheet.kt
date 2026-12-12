package com.nirvaan.chordmind.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nirvaan.chordmind.chords.Chord
import com.nirvaan.chordmind.chords.ChordQuality
import com.nirvaan.chordmind.chords.ChordSegment
import com.nirvaan.chordmind.chords.Key
import com.nirvaan.chordmind.chords.NOTE_NAMES
import com.nirvaan.chordmind.chords.nameIn

/**
 * The panel for correcting a wrong chord: the detector's next-best guesses first, then any chord, then
 * "Fix this one" or "Fix all [sameChordCount]". Chords are shown as the shapes you'd play with [capoFret],
 * like the list; [onFix] gets the chord as it sounds.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FixChordSheet(
    segment: ChordSegment,
    sameChordCount: Int,
    capoFret: Int,
    key: Key?,
    onFix: (replacement: Chord, everywhere: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val wrongShape = segment.chord.transposed(-capoFret)
    val shapeKey = key?.transposed(-capoFret)
    var choice by remember(segment) { mutableStateOf<Chord?>(null) }
    var anyRoot by remember(segment) { mutableStateOf<Int?>(null) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text("Fix ${wrongShape.nameIn(shapeKey)} at ${formatTime(segment.startSeconds)}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "Pick the chord it should be.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (segment.alternatives.isNotEmpty()) {
                Spacer(Modifier.height(16.dp))
                Text("Likely instead", style = MaterialTheme.typography.titleSmall)
                ChordChoices(segment.alternatives.map { it.transposed(-capoFret) }, shapeKey, choice) { choice = it; anyRoot = null }
            }

            Spacer(Modifier.height(16.dp))
            Text("Any chord: pick the note, then the type", style = MaterialTheme.typography.titleSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                NOTE_NAMES.indices.forEach { root ->
                    val name = shapeKey?.noteName(root) ?: NOTE_NAMES[root]
                    FilterChip(selected = anyRoot == root, onClick = { anyRoot = root; choice = null }, label = { Text(name) })
                }
            }
            anyRoot?.let { root ->
                ChordChoices(ChordQuality.entries.map { Chord(root, it) }, shapeKey, choice) { choice = it }
            }

            Spacer(Modifier.height(20.dp))
            val picked = choice
            Button(
                onClick = { picked?.let { onFix(it.transposed(capoFret), false) } },
                enabled = picked != null && picked != wrongShape,
                modifier = Modifier.fillMaxWidth().height(52.dp),
            ) {
                Text(if (picked == null) "Pick a chord above" else "Fix this one to ${picked.nameIn(shapeKey)}")
            }
            if (sameChordCount > 1) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { picked?.let { onFix(it.transposed(capoFret), true) } },
                    enabled = picked != null && picked != wrongShape,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                ) {
                    Text("Fix all $sameChordCount ${wrongShape.nameIn(shapeKey)} chords")
                }
            }
        }
    }
}

@Composable
private fun ChordChoices(chords: List<Chord>, key: Key?, selected: Chord?, onSelect: (Chord) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        chords.forEach { chord ->
            FilterChip(
                selected = chord == selected,
                onClick = { onSelect(chord) },
                label = { Text(chord.nameIn(key), style = MaterialTheme.typography.titleMedium) },
            )
        }
    }
}
