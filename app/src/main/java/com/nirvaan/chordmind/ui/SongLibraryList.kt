package com.nirvaan.chordmind.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nirvaan.chordmind.library.SavedSong
import com.nirvaan.chordmind.library.matching

/** Every song the user has opened, favourites first, then the most recent. Tap one to open it. */
@Composable
fun SongLibraryList(
    songs: List<SavedSong>,
    onOpen: (SavedSong) -> Unit,
    onFavourite: (SavedSong, Boolean) -> Unit,
    onRemove: (SavedSong) -> Unit,
) {
    var removing by remember { mutableStateOf<SavedSong?>(null) }
    removing?.let { song ->
        AlertDialog(
            onDismissRequest = { removing = null },
            title = { Text("Remove ${song.fileName}?") },
            text = { Text("Its chords and fixes are forgotten. The audio file stays on your phone.") },
            confirmButton = {
                TextButton(onClick = { onRemove(song); removing = null }) { Text("Remove") }
            },
            dismissButton = { TextButton(onClick = { removing = null }) { Text("Cancel") } },
        )
    }

    var query by rememberSaveable { mutableStateOf("") }
    val shown = songs.matching(query)

    Text("Your songs", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(
        "Tap a song to open it. ★ keeps it at the top.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    // A quiet filled box in the same shade and corners as the song cards: no outline, no underline.
    val fieldColors = TextFieldDefaults.colors(
        focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
        focusedIndicatorColor = Color.Transparent,
        unfocusedIndicatorColor = Color.Transparent,
    )
    TextField(
        value = query,
        onValueChange = { query = it },
        placeholder = { Text("Search songs") },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { query = "" }, modifier = Modifier.semantics { contentDescription = "Clear search" }) {
                    Text("✕", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        },
        singleLine = true,
        shape = CardDefaults.shape,
        colors = fieldColors,
        modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
    )
    if (shown.isEmpty()) {
        Text(
            "No songs match \"${query.trim()}\". Check the spelling, or add it with the button above.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
        items(shown, key = { it.uri }) { song ->
            SongRow(song, onOpen = { onOpen(song) }, onFavourite = { onFavourite(song, !song.isFavourite) }, onRemove = { removing = song })
        }
    }
}

@Composable
private fun SongRow(song: SavedSong, onOpen: () -> Unit, onFavourite: () -> Unit, onRemove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Card(onClick = onOpen, colors = CardDefaults.cardColors(containerColor = colors.surfaceVariant), modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(
                    song.fileName.substringBeforeLast('.'),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val capo = if (song.capoFret == 0) "no capo" else "capo ${song.capoFret}"
                Text(
                    "${formatTime(song.durationSeconds).substringBefore('.')} · ${song.segments.size} chords · $capo",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
            TextButton(onClick = onRemove) { Text("Remove") }
            IconButton(
                onClick = onFavourite,
                modifier = Modifier.size(48.dp).semantics {
                    contentDescription = if (song.isFavourite) "Remove from favourites" else "Add to favourites"
                },
            ) {
                Text(if (song.isFavourite) "★" else "☆", fontSize = 26.sp, color = if (song.isFavourite) colors.primary else colors.onSurfaceVariant)
            }
        }
    }
}
