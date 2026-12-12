package com.nirvaan.chordmind.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.nirvaan.chordmind.audio.PlaybackState
import com.nirvaan.chordmind.chords.CapoAdvisor
import com.nirvaan.chordmind.chords.CapoOption
import com.nirvaan.chordmind.chords.Chord
import com.nirvaan.chordmind.chords.ChordQuality
import com.nirvaan.chordmind.chords.ChordSegment
import com.nirvaan.chordmind.chords.Key
import com.nirvaan.chordmind.chords.countSameAs
import com.nirvaan.chordmind.chords.indexAt
import com.nirvaan.chordmind.chords.nameIn
import com.nirvaan.chordmind.library.SavedSong
import com.nirvaan.chordmind.ui.theme.AccentColor
import com.nirvaan.chordmind.ui.theme.Charcoal
import com.nirvaan.chordmind.ui.theme.ChordMindTheme
import com.nirvaan.chordmind.ui.theme.ThemeMode
import java.util.Locale

private const val SUGGESTED_CAPO_COUNT = 3

/** About half a phone screen, so the next capo option always peeks in and shows the row scrolls. */
private val CAPO_OPTION_WIDTH = 190.dp

@Composable
fun ChordAnalysisScreen(
    appearance: AppearanceSettings,
    onAppearanceChange: (AppearanceSettings) -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ChordAnalysisViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val capoSettings by viewModel.capoSettings.collectAsStateWithLifecycle()
    val playback by viewModel.playback.collectAsStateWithLifecycle()
    val songs by viewModel.songs.collectAsStateWithLifecycle()
    val pickAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.analyze(uri)
    }
    BackHandler(enabled = state !is AnalysisUiState.NoFileChosen) { viewModel.closeSong() }
    ChordAnalysisContent(
        state = state,
        songs = songs,
        onOpenSong = viewModel::openSaved,
        onFavourite = { song, favourite -> viewModel.setFavourite(song.uri, favourite) },
        onRemoveSong = { viewModel.removeSong(it.uri) },
        onCloseSong = viewModel::closeSong,
        capoSettings = capoSettings,
        playback = playback,
        onChooseFile = {
            viewModel.pausePlayback()
            pickAudio.launch(arrayOf("audio/*"))
        },
        onTogglePlayback = viewModel::togglePlayback,
        onSeek = viewModel::seekTo,
        onFixChord = viewModel::fixChord,
        onResetFixes = viewModel::resetFixes,
        onSelectCapoFret = viewModel::selectCapoFret,
        onAvoidBarreChordsChange = viewModel::setAvoidBarreChords,
        appearance = appearance,
        onAppearanceChange = onAppearanceChange,
        modifier = modifier,
    )
}

@Composable
fun ChordAnalysisContent(
    state: AnalysisUiState,
    songs: List<SavedSong>,
    onOpenSong: (SavedSong) -> Unit,
    onFavourite: (SavedSong, Boolean) -> Unit,
    onRemoveSong: (SavedSong) -> Unit,
    onCloseSong: () -> Unit,
    capoSettings: CapoSettings,
    playback: PlaybackState,
    onChooseFile: () -> Unit,
    onTogglePlayback: () -> Unit,
    onSeek: (Double) -> Unit,
    onFixChord: (index: Int, replacement: Chord, everywhere: Boolean) -> Unit,
    onResetFixes: () -> Unit,
    onSelectCapoFret: (Int) -> Unit,
    onAvoidBarreChordsChange: (Boolean) -> Unit,
    appearance: AppearanceSettings,
    onAppearanceChange: (AppearanceSettings) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 16.dp)) {
        AppHeader(appearance, onAppearanceChange)
        Spacer(Modifier.height(16.dp))
        if (state is AnalysisUiState.NoFileChosen) {
            Button(onClick = onChooseFile, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                Text(if (songs.isEmpty()) "Choose audio file" else "Add a song")
            }
            Spacer(Modifier.height(24.dp))
        } else {
            TextButton(onClick = onCloseSong) { Text("← All songs") }
            Spacer(Modifier.height(8.dp))
        }

        when (state) {
            AnalysisUiState.NoFileChosen -> if (songs.isEmpty()) StartPrompt() else SongLibraryList(songs, onOpenSong, onFavourite, onRemoveSong)

            is AnalysisUiState.Analyzing -> Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator()
                Spacer(Modifier.width(16.dp))
                Text("Listening to ${state.fileName}…", style = MaterialTheme.typography.bodyLarge)
            }

            is AnalysisUiState.Failed -> Column {
                Text(state.fileName, style = MaterialTheme.typography.titleMedium)
                Text(state.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
                Text("Try another file.", style = MaterialTheme.typography.bodyMedium)
            }

            is AnalysisUiState.Done -> Column {
                val key = remember(state.segments) { Key.of(state.segments) }
                Text(state.fileName, style = MaterialTheme.typography.titleMedium)
                Text(
                    "${formatTime(state.durationSeconds)} long · ${state.segments.size} chord changes" + key?.let { " · key of ${it.name}" }.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                PlayerBar(playback, onTogglePlayback, onSeek)
                if (state.segments.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    ChordTimeline(state.segments, capoSettings.selectedFret, key, playback, onSeek)
                }
                Spacer(Modifier.height(16.dp))
                ChordResults(state, key, capoSettings, playback, onSeek, onFixChord, onResetFixes, onSelectCapoFret, onAvoidBarreChordsChange)
            }
        }
    }
}

@Composable
private fun ChordResults(
    state: AnalysisUiState.Done,
    key: Key?,
    capoSettings: CapoSettings,
    playback: PlaybackState,
    onSeek: (Double) -> Unit,
    onFixChord: (index: Int, replacement: Chord, everywhere: Boolean) -> Unit,
    onResetFixes: () -> Unit,
    onSelectCapoFret: (Int) -> Unit,
    onAvoidBarreChordsChange: (Boolean) -> Unit,
) {
    val capoOptions = remember(state.segments, capoSettings.avoidBarreChords) {
        CapoAdvisor.options(state.segments, capoSettings.avoidBarreChords)
    }
    val fret = capoSettings.selectedFret
    // Only highlight once the song has been started, so the list doesn't light up before you press play.
    val playingIndex = if (playback.isPlaying || playback.positionSeconds > 0) state.segments.indexAt(playback.positionSeconds) else -1

    // While playing, scroll just enough to keep the current chord on screen (the list's item 0 is the
    // capo and chart section, so chord i is item i + 1).
    val listState = rememberLazyListState()
    LaunchedEffect(playingIndex, playback.isPlaying) {
        if (!playback.isPlaying || playingIndex < 0) return@LaunchedEffect
        val item = playingIndex + 1
        val visible = listState.layoutInfo.visibleItemsInfo
        val fullyVisible = visible.any { it.index == item && it.offset >= 0 && it.offset + it.size <= listState.layoutInfo.viewportEndOffset }
        if (!fullyVisible) listState.animateScrollToItem(item)
    }

    var fixingIndex by remember(state.segments) { mutableIntStateOf(-1) }
    var confirmingReset by remember { mutableStateOf(false) }
    if (confirmingReset) {
        AlertDialog(
            onDismissRequest = { confirmingReset = false },
            title = { Text("Reset all fixes?") },
            text = { Text("Every chord you fixed in this song goes back to what the app first detected.") },
            confirmButton = { TextButton(onClick = { onResetFixes(); confirmingReset = false }) { Text("Reset") } },
            dismissButton = { TextButton(onClick = { confirmingReset = false }) { Text("Cancel") } },
        )
    }
    state.segments.getOrNull(fixingIndex)?.let { segment ->
        FixChordSheet(
            segment = segment,
            sameChordCount = state.segments.countSameAs(fixingIndex),
            capoFret = fret,
            key = key,
            onFix = { replacement, everywhere ->
                onFixChord(fixingIndex, replacement, everywhere)
                fixingIndex = -1
            },
            onDismiss = { fixingIndex = -1 },
        )
    }

    LazyColumn(state = listState) {
        if (state.segments.isEmpty()) {
            item {
                Text(
                    "No chords found. Try a recording where the guitar is louder and clearer.",
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            return@LazyColumn
        }

        item {
            CapoPicker(capoOptions, capoSettings, key, onSelectCapoFret, onAvoidBarreChordsChange)
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (fret == 0) "Chords" else "Capo on fret $fret: play these shapes",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (state.hasFixes) TextButton(onClick = { confirmingReset = true }) { Text("Reset all fixes") }
            }
            Text(
                "Tap a chord to jump the song there. Press and hold one to fix it.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        itemsIndexed(state.segments) { index, segment ->
            val isCurrent = index == playingIndex
            ChordCard(
                segment,
                fret,
                key,
                isPlaying = isCurrent,
                // Only the current card gets the moving position, so the other cards don't redraw 10 times a second.
                songSeconds = if (isCurrent) playback.positionSeconds else segment.startSeconds,
                isSongPlaying = isCurrent && playback.isPlaying,
                onClick = { onSeek(segment.startSeconds) },
                onLongClick = { fixingIndex = index },
            )
        }
    }
}

/** Play/pause and a progress bar you can drag, pinned above the chord list so it stays in reach while playing. */
@Composable
private fun PlayerBar(playback: PlaybackState, onTogglePlayback: () -> Unit, onSeek: (Double) -> Unit) {
    if (playback.error != null) {
        Text(playback.error, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        return
    }
    // While the thumb is being dragged, show where it is rather than where the song is.
    var dragPosition by remember { mutableFloatStateOf(-1f) }
    val shownPosition = if (dragPosition >= 0) dragPosition.toDouble() else playback.positionSeconds

    Row(verticalAlignment = Alignment.CenterVertically) {
        FilledIconButton(
            onClick = onTogglePlayback,
            enabled = playback.isReady,
            modifier = Modifier.size(56.dp).semantics { contentDescription = if (playback.isPlaying) "Pause" else "Play" },
        ) {
            Text(if (playback.isPlaying) "❚❚" else "▶", fontSize = 22.sp)
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Slider(
                value = shownPosition.toFloat(),
                onValueChange = { dragPosition = it },
                onValueChangeFinished = {
                    onSeek(dragPosition.toDouble())
                    dragPosition = -1f
                },
                valueRange = 0f..playback.durationSeconds.toFloat().coerceAtLeast(0.1f),
                enabled = playback.isReady,
                modifier = Modifier.semantics { contentDescription = "Song position" },
            )
            Text(
                if (playback.isReady) "${formatTime(shownPosition)} / ${formatTime(playback.durationSeconds)}" else "Getting the song ready…",
                style = MaterialTheme.typography.bodyMedium,
                fontFamily = FontFamily.Monospace,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The ☰ menu, the app name with "Mind" in the accent colour, and a one-line description. */
@Composable
private fun AppHeader(appearance: AppearanceSettings, onAppearanceChange: (AppearanceSettings) -> Unit) {
    // The ☰ sits in the middle of a 48 dp tap target, 12 dp in from its edge; shifting the row left by that
    // lines the ☰ up with the text below instead of looking indented.
    Row(modifier = Modifier.offset(x = (-12).dp), verticalAlignment = Alignment.CenterVertically) {
        AppearanceMenu(
            appearance = appearance,
            onChange = onAppearanceChange,
            isDark = MaterialTheme.colorScheme.background == Charcoal,
        )
        Text("🎸", fontSize = 32.sp)
        Spacer(Modifier.width(8.dp))
        Text(
            buildAnnotatedString {
                append("Chord")
                withStyle(SpanStyle(color = MaterialTheme.colorScheme.primary)) { append("Mind") }
            },
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
        )
    }
    Text(
        "Pick a song or a recording of your guitar, and see its chords and when they change.",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** What a first-time user sees before choosing a file. */
@Composable
private fun StartPrompt() {
    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("🎶", fontSize = 64.sp)
        Spacer(Modifier.height(12.dp))
        Text("Pick a song to get started", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Works with MP3, M4A, WAV and other audio files on your phone. " +
                "Voice Recorder clips are in your phone's storage under Recordings → Voice Recorder.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
    }
}

/** One chord change: the chord (or capo shape) big in the accent colour, with when it starts. Tap to jump there. */
@Composable
private fun ChordCard(
    segment: ChordSegment,
    capoFret: Int,
    key: Key?,
    isPlaying: Boolean,
    songSeconds: Double,
    isSongPlaying: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = segment.chord.transposed(-capoFret)
    val shapeName = shape.nameIn(key?.transposed(-capoFret))
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(CardDefaults.shape)
            .combinedClickable(onClickLabel = "Jump to this chord", onLongClickLabel = "Fix this chord", onLongClick = onLongClick, onClick = onClick)
            .semantics { if (isPlaying) stateDescription = "Playing now" },
        colors = CardDefaults.cardColors(containerColor = if (isPlaying) colors.primary else colors.surfaceVariant),
    ) {
        Box {
            Row(
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    shapeName,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (isPlaying) colors.onPrimary else colors.primary,
                    modifier = Modifier.weight(1f),
                )
                ChordDiagram(
                    shape,
                    color = if (isPlaying) colors.onPrimary else colors.onSurfaceVariant,
                    modifier = Modifier.padding(end = 16.dp),
                    name = shapeName,
                )
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        formatTime(segment.startSeconds),
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (isPlaying) colors.onPrimary else colors.onSurfaceVariant,
                    )
                    if (capoFret > 0) {
                        Text(
                            "sounds ${segment.chord.nameIn(key)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isPlaying) colors.onPrimary else colors.onSurfaceVariant,
                        )
                    }
                }
            }
            if (isPlaying) {
                ChordProgressBar(
                    segment,
                    songSeconds,
                    isSongPlaying,
                    color = colors.onPrimary,
                    modifier = Modifier.align(Alignment.BottomStart),
                )
            }
        }
    }
}

/** A thin bar along the bottom of the current chord that fills up until the next chord starts, so you can see the change coming. */
@Composable
private fun ChordProgressBar(segment: ChordSegment, songSeconds: Double, isSongPlaying: Boolean, color: Color, modifier: Modifier) {
    val smoothSeconds by rememberSmoothSongSeconds(songSeconds, isSongPlaying)
    val shown = ((smoothSeconds - segment.startSeconds) / segment.durationSeconds).toFloat().coerceIn(0f, 1f)
    Box(
        modifier
            .fillMaxWidth()
            .height(5.dp)
            .background(color.copy(alpha = 0.25f)),
    ) {
        Box(
            Modifier
                .fillMaxWidth(shown)
                .fillMaxHeight()
                .background(color),
        )
    }
}

/** "No capo" plus the easiest few capo positions; tapping one switches the chord list to its shapes. */
@Composable
private fun CapoPicker(
    options: List<CapoOption>,
    settings: CapoSettings,
    key: Key?,
    onSelectFret: (Int) -> Unit,
    onAvoidBarreChordsChange: (Boolean) -> Unit,
) {
    val easiestFret = options.firstOrNull()?.fret
    // Always keep "No capo" and the user's current choice visible, even if it drops out of the top few.
    val suggested = options.filter { it.fret != 0 }.take(SUGGESTED_CAPO_COUNT)
    val shown = options.filter { it.fret == 0 || it in suggested || it.fret == settings.selectedFret }
        .sortedBy { it.fret }

    Text("Capo", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(
        "A capo lets you play the same song with easier chord shapes. Tap one to switch; swipe sideways for more.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(8.dp))
    // Same width and height for every option; the chord names wrap inside, so songs with many chords still fit.
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()).height(IntrinsicSize.Max),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (option in shown) {
            FilterChip(
                selected = option.fret == settings.selectedFret,
                onClick = { onSelectFret(option.fret) },
                modifier = Modifier.width(CAPO_OPTION_WIDTH).fillMaxHeight(),
                label = {
                    Column(modifier = Modifier.fillMaxHeight().padding(vertical = 8.dp)) {
                        val title = if (option.fret == 0) "No capo" else "Capo ${option.fret}"
                        Text(
                            if (option.fret == easiestFret) "$title ⭐" else title,
                            fontWeight = FontWeight.Bold,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (shape in option.shapes) Text(shape.nameIn(key?.transposed(-option.fret)))
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            barreChordSummary(option.barreChordCount),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                },
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Avoid barre chords", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Switch(checked = settings.avoidBarreChords, onCheckedChange = onAvoidBarreChordsChange)
    }
    if (easiestFret != null) {
        Text(
            "⭐ = easiest to play",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

private fun barreChordSummary(count: Int) = when (count) {
    0 -> "no barre chords"
    1 -> "1 barre chord"
    else -> "$count barre chords"
}

/** 4.25 seconds → "0:04.3": minutes, seconds and tenths, precise enough to check chord timing. */
fun formatTime(seconds: Double): String {
    val tenths = Math.round(seconds * 10)
    return String.format(Locale.US, "%d:%02d.%d", tenths / 600, tenths / 10 % 60, tenths % 10)
}

@Preview(showBackground = true)
@Composable
private fun ChordResultsPreview() {
    ChordMindTheme {
        ChordAnalysisContent(
            state = AnalysisUiState.Done(
                uri = "content://preview",
                fileName = "Song in Ab.mp3",
                durationSeconds = 16.0,
                segments = listOf(
                    ChordSegment(Chord(8, ChordQuality.MAJOR), 0.0, 4.0),
                    ChordSegment(Chord(5, ChordQuality.MINOR), 4.0, 8.0),
                    ChordSegment(Chord(1, ChordQuality.MAJOR), 8.0, 12.0),
                    ChordSegment(Chord(3, ChordQuality.MAJOR), 12.0, 16.0),
                ),
                detectedSegments = emptyList(),
            ),
            songs = emptyList(),
            onOpenSong = {},
            onFavourite = { _, _ -> },
            onRemoveSong = {},
            onCloseSong = {},
            capoSettings = CapoSettings(selectedFret = 1),
            playback = PlaybackState(isReady = true, positionSeconds = 5.0, durationSeconds = 16.0),
            onChooseFile = {},
            onTogglePlayback = {},
            onSeek = {},
            onFixChord = { _, _, _ -> },
            onResetFixes = {},
            onSelectCapoFret = {},
            onAvoidBarreChordsChange = {},
            appearance = AppearanceSettings(AccentColor.DEFAULT, ThemeMode.DEFAULT),
            onAppearanceChange = {},
        )
    }
}
