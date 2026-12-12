"""Chord classes, label reading, decoding and scoring, matching the app's Kotlin code.

The model picks one of 61 classes for every audio frame: 12 roots x 5 qualities, plus "no chord".
Class number = root * 5 + quality, with roots 0 = C ... 11 = B and qualities in the same order as
the app's ChordQuality enum.
"""

import numpy as np

QUALITIES = ["maj", "min", "7", "maj7", "min7"]
SUFFIXES = ["", "m", "7", "maj7", "m7"]  # how the app writes each quality
NOTE_NAMES = ["C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B"]
NO_CHORD = 60
CLASS_COUNT = 61
IGNORE = -1  # a chord outside our 60 (sus, diminished, power chord...): not trained or scored

# How the app turns the model's answers into chords (ChordModel.kt); keep the two the same.
CHANGE_PENALTY = 16.0
SAME_ROOT_CHANGE_PENALTY = 48.0  # C to Cmaj7: a ringing chord over a new bass note briefly sounds like this
SILENCE_RATIO = 0.01  # frames quieter than 1% of the loudest are "no chord"
MIN_LOUDNESS = 1e-4
# Chords shorter than this are handed to a neighbour: on 11 real songs, 36 of 144 wrong chords were this short
# but only 1 of 987 right ones, and 0.3-0.5 s all gave the same result (2026-11-16).
MIN_CHORD_SECONDS = 0.4
KEY_PENALTY = 2.0  # see ChordModel.KEY_PENALTY
# A 7th is shown only if, averaged over the chord, its log-probability beats the plain chord's by this much.
# Real songs often have a stray 7th note (a vocal line, a ringing string) that charts don't write: on 3 held-out
# songs this took the exact chord from 56.8% to 73.0% with no loss on the basic chord, and cost GuitarSet's real
# 7ths 81.9% -> 80.4%; 3.0 cost them 78.0% (2026-11-16).
SEVENTH_COST = 2.0
# The plain chord each class votes for when picking the basic chord: maj, 7 and maj7 -> major; min and m7 -> minor.
FAMILY_MEMBERS = {0: (0, 2, 3), 1: (1, 4)}
DEFAULT_HOP_SECONDS = 2048 / 44100  # GuitarSet and the songs are decoded at 44.1 kHz

# Extended chords the model learns as their nearest 7th or plain chord. Only used for training labels;
# scoring follows the app's evaluation exactly (see reference_class).
TRAINING_QUALITY = {
    "maj": 0, "maj6": 0, "min": 1, "min6": 1,
    "7": 2, "9": 2, "11": 2, "13": 2,
    "maj7": 3, "maj9": 3,
    "min7": 4, "min9": 4, "min11": 4,
}
_NATURAL_ROOTS = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}
_MAJOR_FAMILY = {"maj", "7", "maj7", "maj6", "9", "maj9", "11", "13"}
_MINOR_FAMILY = {"min", "min7", "min6", "min9", "minmaj7", "min11", "min13"}


def chord_name(chord_class: int) -> str:
    if chord_class == NO_CHORD:
        return "N"
    return NOTE_NAMES[chord_class // 5] + SUFFIXES[chord_class % 5]


def _parse(label: str) -> tuple[int, str] | None:
    """Splits a Harte label like "Eb:min7(9)/b3" into (root, quality); None for "N" or "X"."""
    label = label.strip()
    if label in ("N", "X"):
        return None
    without_bass = label.split("/")[0]
    root_text, _, quality = without_bass.partition(":")
    quality = quality.split("(")[0] if quality else "maj"
    root = _NATURAL_ROOTS[root_text[0]]
    for accidental in root_text[1:]:
        root += {"#": 1, "b": -1}[accidental]
    return root % 12, quality


def training_class(label: str) -> int:
    parsed = _parse(label)
    if parsed is None:
        return NO_CHORD if label.strip() == "N" else IGNORE
    root, quality = parsed
    return root * 5 + TRAINING_QUALITY[quality] if quality in TRAINING_QUALITY else IGNORE


def reference_class(label: str, scoring: str) -> int:
    """What a reference label expects, scored like the app's ChordLabel.toReference.

    scoring "majmin": the answer as a triad class (G7 -> G); "sevenths": the exact class.
    """
    parsed = _parse(label)
    if parsed is None:
        return NO_CHORD if label.strip() == "N" else IGNORE
    root, quality = parsed
    if scoring == "majmin":
        if quality in _MAJOR_FAMILY:
            return root * 5
        if quality in _MINOR_FAMILY:
            return root * 5 + 1
        return IGNORE
    return root * 5 + QUALITIES.index(quality) if quality in QUALITIES else IGNORE


def to_triad(chord_classes: np.ndarray) -> np.ndarray:
    """G7 -> G, Gmaj7 -> G, Gm7 -> Gm; "no chord" stays."""
    roots, qualities = chord_classes // 5, chord_classes % 5
    triads = roots * 5 + np.isin(qualities, [1, 4]).astype(int)
    return np.where(chord_classes == NO_CHORD, NO_CHORD, triads)


def frame_labels(segments: list[tuple[str, float, float]], times: np.ndarray, label_to_class) -> np.ndarray:
    """The class at each frame centre; "no chord" where no segment covers it."""
    labels = np.full(len(times), NO_CHORD)
    for label, start, end in segments:
        labels[(times >= start) & (times < end)] = label_to_class(label)
    return labels


def change_costs() -> np.ndarray:
    """[from, to] cost of each chord change, in log units; staying on the same chord is free."""
    roots = np.array([c // 5 if c != NO_CHORD else -1 for c in range(CLASS_COUNT)])
    costs = np.full((CLASS_COUNT, CLASS_COUNT), CHANGE_PENALTY)
    costs[(roots[:, None] == roots[None, :]) & (roots[:, None] >= 0)] = SAME_ROOT_CHANGE_PENALTY
    np.fill_diagonal(costs, 0.0)
    return costs


def decode(log_probabilities: np.ndarray, loudness: np.ndarray, hop_seconds: float = DEFAULT_HOP_SECONDS) -> np.ndarray:
    """The class at each frame, picked the same way as the app (ChordModel.decode): near-silence is "no chord";
    Viterbi picks the basic chords, with 7ths voting for their plain chord so a 7th can't pull the answer to
    a different chord; chords too short to be real are absorbed into a neighbour; then each chord gets its
    7th only if the 7th is clearly there."""
    quiet = loudness < max(SILENCE_RATIO * loudness.max(initial=0.0), MIN_LOUDNESS)
    log_probabilities = log_probabilities.copy()
    log_probabilities[quiet] = -np.inf
    log_probabilities[quiet, NO_CHORD] = 0.0
    families = family_log_probabilities(log_probabilities)
    families = families - key_penalties(key_signature(families))
    path = viterbi(families, change_costs())
    path = absorb_short_chords(path, families, round(MIN_CHORD_SECONDS / hop_seconds))
    return add_sevenths(path, log_probabilities)


def key_chords(tonic: int) -> set[int]:
    """The plain chords of the major key on [tonic] (and its relative minor): I, IV, V major; ii, iii, vi minor."""
    return {(tonic + i) % 12 * 5 for i in (0, 5, 7)} | {(tonic + i) % 12 * 5 + 1 for i in (2, 4, 9)}


def key_signature(families: np.ndarray) -> int:
    """The key (as its major tonic) whose chords the model heard most over the whole song."""
    heard = np.exp(families[:, :NO_CHORD]).sum(axis=0)
    return max(range(12), key=lambda tonic: sum(heard[c] for c in key_chords(tonic)))


def key_penalties(tonic: int) -> np.ndarray:
    """KEY_PENALTY for each plain chord outside the key whose other quality on the same root is in it, as in
    ChordModel.keyPenalties: the key settles major vs minor when the model can't hear the 3rd (power chords)."""
    in_key = key_chords(tonic)
    penalties = np.zeros(CLASS_COUNT)
    for chord in range(NO_CHORD):
        quality = chord % 5
        if quality < 2 and chord not in in_key and chord - quality + (1 - quality) in in_key:
            penalties[chord] = KEY_PENALTY
    return penalties


def family_log_probabilities(log_probabilities: np.ndarray) -> np.ndarray:
    """Each root's plain major and minor classes get the summed probability of their family; 7th classes get none."""
    out = np.full_like(log_probabilities, -np.inf)
    for root in range(12):
        for plain, members in FAMILY_MEMBERS.items():
            member_logs = log_probabilities[:, [root * 5 + q for q in members]]
            top = member_logs.max(axis=1, keepdims=True)
            with np.errstate(invalid="ignore"):
                summed = top[:, 0] + np.log(np.exp(member_logs - top).sum(axis=1))
            out[:, root * 5 + plain] = np.where(np.isneginf(top[:, 0]), -np.inf, summed)
    out[:, NO_CHORD] = log_probabilities[:, NO_CHORD]
    return out


def add_sevenths(path: np.ndarray, log_probabilities: np.ndarray) -> np.ndarray:
    """Replaces each plain chord with the family member whose average log-probability over that chord is best,
    after charging 7ths SEVENTH_COST."""
    out = path.copy()
    for start, end in _run_bounds(path):
        if path[start] == NO_CHORD:
            continue
        root, plain = divmod(int(path[start]), 5)
        members = [root * 5 + q for q in FAMILY_MEMBERS[plain]]
        out[start:end] = max(members, key=lambda c: log_probabilities[start:end, c].mean() - (SEVENTH_COST if c % 5 >= 2 else 0.0))
    return out


def absorb_short_chords(path: np.ndarray, log_probabilities: np.ndarray, min_frames: int) -> np.ndarray:
    """Hands each chord shorter than min_frames, shortest first, to whichever neighbouring chord the model
    preferred over those frames. "No chord" is never absorbed or extended, so silences stay as they are.
    Same as absorbShortChords in ChordPath.kt."""
    runs = [[int(path[start]), start, end] for start, end in _run_bounds(path)]
    while True:
        short = [i for i, (state, start, end) in enumerate(runs)
                 if state != NO_CHORD and end - start < min_frames and _chord_neighbours(runs, i)]
        if not short:
            break
        i = min(short, key=lambda k: (runs[k][2] - runs[k][1], k))
        _, start, end = runs[i]
        winner = max(_chord_neighbours(runs, i), key=lambda k: log_probabilities[start:end, runs[k][0]].sum())
        runs[winner][1] = min(runs[winner][1], start)
        runs[winner][2] = max(runs[winner][2], end)
        del runs[i]
        joined = [runs[0]]
        for run in runs[1:]:
            if run[0] == joined[-1][0]:
                joined[-1][2] = run[2]
            else:
                joined.append(run)
        runs = joined
    out = np.empty_like(path)
    for state, start, end in runs:
        out[start:end] = state
    return out


def _run_bounds(path: np.ndarray) -> list[tuple[int, int]]:
    changes = np.flatnonzero(np.diff(path)) + 1
    edges = [0, *changes.tolist(), len(path)]
    return [(edges[k], edges[k + 1]) for k in range(len(edges) - 1)] if len(path) else []


def _chord_neighbours(runs: list, i: int) -> list[int]:
    return [j for j in (i - 1, i + 1) if 0 <= j < len(runs) and runs[j][0] != NO_CHORD]


def viterbi(log_probabilities: np.ndarray, costs: np.ndarray) -> np.ndarray:
    """The most likely class sequence when changing from class i to j costs costs[i, j] (in log units).

    This keeps the chord from flickering when the model is unsure for a frame or two.
    """
    frame_count, class_count = log_probabilities.shape
    best_score = log_probabilities[0].copy()
    came_from = np.zeros((frame_count, class_count), dtype=np.int32)
    for frame in range(1, frame_count):
        candidates = best_score[:, None] - costs  # [from, to]
        came_from[frame] = np.argmax(candidates, axis=0)
        best_score = candidates[came_from[frame], np.arange(class_count)] + log_probabilities[frame]
    path = np.zeros(frame_count, dtype=np.int32)
    path[-1] = int(np.argmax(best_score))
    for frame in range(frame_count - 1, 0, -1):
        path[frame - 1] = came_from[frame, path[frame]]
    return path


def score(predicted: np.ndarray, times: np.ndarray, segments, scoring: str) -> tuple[float, float]:
    """Weighted chord symbol recall like the app's ChordAccuracy: checks every 10 ms and returns
    (correct seconds, scored seconds). Each predicted frame covers the time nearest its centre."""
    step = 0.01
    hop = times[1] - times[0] if len(times) > 1 else 1.0
    correct = scored = 0.0
    for label, start, end in segments:
        expected = reference_class(label, scoring)
        if expected == IGNORE:
            continue
        checks = np.arange(start + step / 2, end, step)
        frames = np.clip(np.round((checks - times[0]) / hop).astype(int), 0, len(times) - 1)
        actual = predicted[frames]
        if scoring == "majmin":
            actual = to_triad(actual)
        scored += len(checks) * step
        correct += np.count_nonzero(actual == expected) * step
    return correct, scored
