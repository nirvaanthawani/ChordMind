package com.nirvaan.chordmind.ui

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Song analysis runs through [ReplaceableJob]. Before it did, backing out of a song mid-analysis let the
 * analysis finish anyway and jump back into that song (2026-12-07).
 */
class ReplaceableJobTest {
    @Test
    fun cancelledWorkNeverFinishes() = runBlocking {
        val finished = mutableListOf<String>()
        val release = CompletableDeferred<Unit>()
        coroutineScope {
            val analysis = ReplaceableJob(this)
            analysis.launch {
                release.await() // the slow decoding and chord model
                finished += "song"
            }
            analysis.cancel() // the user pressed Back
            release.complete(Unit)
        }
        assertEquals(emptyList<String>(), finished)
    }

    @Test
    fun startingNewWorkStopsTheOld() = runBlocking {
        val finished = mutableListOf<String>()
        val release = CompletableDeferred<Unit>()
        coroutineScope {
            val analysis = ReplaceableJob(this)
            analysis.launch {
                release.await()
                finished += "first song"
            }
            analysis.launch { // the user picked another song before the first was done
                release.await()
                finished += "second song"
            }
            release.complete(Unit)
        }
        assertEquals(listOf("second song"), finished)
    }
}
