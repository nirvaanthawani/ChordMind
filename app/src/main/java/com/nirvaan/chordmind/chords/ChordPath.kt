package com.nirvaan.chordmind.chords

/**
 * Viterbi: given a score for every state (chord) at every frame, the sequence of states with the highest
 * total score when changing from one state to another costs [changePenalty]. This stops one noisy frame
 * flipping the chord.
 */
fun bestPath(scores: Array<DoubleArray>, changePenalty: (from: Int, to: Int) -> Double): IntArray {
    if (scores.isEmpty()) return IntArray(0)
    val stateCount = scores[0].size
    val penalties = Array(stateCount) { from -> DoubleArray(stateCount) { to -> if (from == to) 0.0 else changePenalty(from, to) } }
    var total = scores[0].copyOf()
    val cameFrom = Array(scores.size) { IntArray(stateCount) }
    for (t in 1 until scores.size) {
        val next = DoubleArray(stateCount)
        for (state in 0 until stateCount) {
            var best = state // on a tie, keep the chord we already have
            var bestScore = total[state]
            for (previous in 0 until stateCount) {
                val score = total[previous] - penalties[previous][state]
                if (score > bestScore) {
                    best = previous
                    bestScore = score
                }
            }
            next[state] = bestScore + scores[t][state]
            cameFrom[t][state] = best
        }
        total = next
    }
    val path = IntArray(scores.size)
    path[path.lastIndex] = total.indices.maxBy { total[it] }
    for (t in path.lastIndex downTo 1) path[t - 1] = cameFrom[t][path[t]]
    return path
}

/**
 * Hands each run shorter than [minFrames], shortest first, to whichever neighbouring run [scores] preferred
 * over those frames. Runs where [isGap] is true (silence) are never absorbed or extended. One-frame flickers
 * that survive Viterbi are almost always wrong (same as absorb_short_chords in ml/chords.py).
 */
fun absorbShortChords(path: IntArray, scores: Array<DoubleArray>, minFrames: Int, isGap: (state: Int) -> Boolean): IntArray {
    data class Run(val state: Int, var start: Int, var end: Int)

    var runs = mutableListOf<Run>()
    for (i in path.indices) {
        if (runs.isNotEmpty() && runs.last().state == path[i]) runs.last().end = i + 1 else runs += Run(path[i], i, i + 1)
    }
    fun chordNeighbours(i: Int) = listOf(i - 1, i + 1).filter { it in runs.indices && !isGap(runs[it].state) }

    while (true) {
        val shortest = runs.indices
            .filter { !isGap(runs[it].state) && runs[it].end - runs[it].start < minFrames && chordNeighbours(it).isNotEmpty() }
            .minByOrNull { runs[it].end - runs[it].start } ?: break
        val run = runs[shortest]
        val winner = runs[chordNeighbours(shortest).maxBy { n -> (run.start until run.end).sumOf { scores[it][runs[n].state] } }]
        winner.start = minOf(winner.start, run.start)
        winner.end = maxOf(winner.end, run.end)
        runs.removeAt(shortest)
        val joined = mutableListOf(runs.first())
        for (next in runs.drop(1)) if (next.state == joined.last().state) joined.last().end = next.end else joined += next
        runs = joined
    }
    val result = IntArray(path.size)
    for (run in runs) result.fill(run.state, run.start, run.end)
    return result
}

/**
 * Joins runs of the same state into chord segments. Each frame covers [hopSeconds] centred on its time;
 * states that [chordFor] maps to null ("no chord") leave a gap. [alternativesFor] gives each segment's
 * runner-up chords from its frames [start, end).
 */
fun pathToSegments(
    path: IntArray,
    frameTimes: DoubleArray,
    hopSeconds: Double,
    chordFor: (state: Int) -> Chord?,
    alternativesFor: (start: Int, end: Int, state: Int) -> List<Chord> = { _, _, _ -> emptyList() },
): List<ChordSegment> {
    val segments = mutableListOf<ChordSegment>()
    var segmentStart = 0
    for (i in 1..path.size) {
        if (i == path.size || path[i] != path[segmentStart]) {
            chordFor(path[segmentStart])?.let { chord ->
                segments += ChordSegment(
                    chord = chord,
                    startSeconds = (frameTimes[segmentStart] - hopSeconds / 2).coerceAtLeast(0.0),
                    endSeconds = frameTimes[i - 1] + hopSeconds / 2,
                    alternatives = alternativesFor(segmentStart, i, path[segmentStart]),
                )
            }
            segmentStart = i
        }
    }
    return segments
}
