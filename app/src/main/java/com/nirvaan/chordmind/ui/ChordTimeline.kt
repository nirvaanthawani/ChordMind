package com.nirvaan.chordmind.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.nirvaan.chordmind.audio.PlaybackState
import com.nirvaan.chordmind.chords.ChordSegment
import com.nirvaan.chordmind.chords.Key
import com.nirvaan.chordmind.chords.indexAt
import com.nirvaan.chordmind.chords.nameIn
import kotlin.math.roundToInt

/** How fast chords slide past: a 2-second chord is 144dp wide. */
private val WIDTH_PER_SECOND = 72.dp

/** Where the "now" line sits, as a share of the strip's width: a little of the past, more of what's coming. */
private const val NOW_LINE_SHARE = 0.25f

/**
 * The song position, moving on smoothly every screen frame while playing. The player only reports where it
 * is 10 times a second, so between reports this adds the time that has passed since.
 */
@Composable
fun rememberSmoothSongSeconds(songSeconds: Double, isPlaying: Boolean): State<Double> {
    val smooth = remember { mutableDoubleStateOf(songSeconds) }
    LaunchedEffect(songSeconds, isPlaying) {
        smooth.doubleValue = songSeconds
        if (!isPlaying) return@LaunchedEffect
        val reportedAtNanos = withFrameNanos { it }
        while (true) {
            withFrameNanos { now -> smooth.doubleValue = songSeconds + (now - reportedAtNanos) / 1e9 }
        }
    }
    return smooth
}

/**
 * A strip where the chords slide left past a fixed "now" line as the song plays, each as wide as it lasts,
 * so you can see the next few coming. Tapping a chord jumps the song there.
 */
@Composable
fun ChordTimeline(segments: List<ChordSegment>, capoFret: Int, key: Key?, playback: PlaybackState, onSeek: (Double) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val smoothSeconds = rememberSmoothSongSeconds(playback.positionSeconds, playback.isPlaying)
    val currentIndex = segments.indexAt(playback.positionSeconds)
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(84.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(colors.surfaceVariant.copy(alpha = 0.5f)),
    ) {
        val geometry = TimelineGeometry(constraints.maxWidth.toFloat(), with(LocalDensity.current) { WIDTH_PER_SECOND.toPx() })
        val position = playback.positionSeconds
        segments.forEachIndexed { index, segment ->
            if (!geometry.isNearScreen(segment, position)) return@forEachIndexed
            key(index) {
                TimelineChord(
                    segment = segment,
                    capoFret = capoFret,
                    shapeKey = key?.transposed(-capoFret),
                    isCurrent = index == currentIndex && (playback.isPlaying || position > 0),
                    onClick = { onSeek(segment.startSeconds) },
                    modifier = Modifier
                        .offset { IntOffset(geometry.leftEdgePx(segment, smoothSeconds.value).roundToInt(), 0) }
                        .width(WIDTH_PER_SECOND * segment.durationSeconds.toFloat())
                        .fillMaxHeight()
                        .padding(horizontal = 2.dp, vertical = 6.dp),
                )
            }
        }
        Box(
            Modifier
                .offset { IntOffset(geometry.nowPx.roundToInt(), 0) }
                .width(3.dp)
                .fillMaxHeight()
                .background(colors.tertiary),
        )
    }
}

/** Where things go on a strip [stripPx] wide when one second of song is [pxPerSecond] wide. */
data class TimelineGeometry(val stripPx: Float, val pxPerSecond: Float) {
    /** The "now" line: whatever is playing at this moment sits here. */
    val nowPx: Float get() = stripPx * NOW_LINE_SHARE

    /** Where [segment]'s left edge is when the song is at [songSeconds]. */
    fun leftEdgePx(segment: ChordSegment, songSeconds: Double): Double = nowPx + (segment.startSeconds - songSeconds) * pxPerSecond

    /** Whether [segment] is on screen or within 2 seconds of it; only those are drawn, so long songs stay fast. */
    fun isNearScreen(segment: ChordSegment, songSeconds: Double): Boolean {
        val secondsBefore = nowPx / pxPerSecond + MARGIN_SECONDS
        val secondsAfter = (stripPx - nowPx) / pxPerSecond + MARGIN_SECONDS
        return segment.endSeconds >= songSeconds - secondsBefore && segment.startSeconds <= songSeconds + secondsAfter
    }

    private companion object {
        const val MARGIN_SECONDS = 2.0
    }
}

@Composable
private fun TimelineChord(segment: ChordSegment, capoFret: Int, shapeKey: Key?, isCurrent: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val colors = MaterialTheme.colorScheme
    val shapeName = segment.chord.transposed(-capoFret).nameIn(shapeKey)
    val textColor = if (isCurrent) colors.onPrimary else colors.primary
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (isCurrent) colors.primary else colors.surface)
            .clickable(onClick = onClick)
            .semantics { contentDescription = "$shapeName, jump here" },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            shapeName,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Clip,
            modifier = Modifier.padding(start = 8.dp),
        )
    }
}
