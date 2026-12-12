package com.nirvaan.chordmind.ui

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Runs at most one piece of work at a time in [scope]: starting new work, or calling [cancel], stops the
 * old one. Used for song analysis, so a song the user has backed out of (or replaced with another) can't
 * finish later and take over the screen.
 */
class ReplaceableJob(private val scope: CoroutineScope) {
    private var current: Job? = null

    fun launch(work: suspend CoroutineScope.() -> Unit) {
        cancel()
        current = scope.launch(block = work)
    }

    fun cancel() {
        current?.cancel()
        current = null
    }
}
