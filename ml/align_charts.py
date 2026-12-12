"""Turns real songs plus their chord charts into training data.

A chart says which chords come in which order, but not when. For each song in ChordMindData/charts/
this asks the current model to place the chart's chords in time, allowing only the chart's order. It
tries all 12 keys, because charts are often written for a capo.

Usage: python ml/align_charts.py [--model band_final] [--music-dir DIR]
Songs and their features stay in the local data folder and are never committed.
"""

import argparse
import json
import os
import re
import subprocess
import tempfile
from pathlib import Path

import keras
import numpy as np

from chords import IGNORE, NO_CHORD, NOTE_NAMES, SUFFIXES, to_triad
from features import note_spectrogram, read_mono_wav
from train import DATA_DIR, MODELS_DIR, predict_log_probabilities

CHARTS_DIR = DATA_DIR / "charts"
SONGS_DIR = DATA_DIR / "songs"
ADVANCE_COST = 2.0  # moving to the chart's next chord costs this much, so chords don't flicker past
UNCHARTED_COST = 3.0  # per frame, for the parts of a song before or after what the chart covers
MIN_CHORD_FRAMES = 8  # about 0.4 seconds: a chart's chord can't be squeezed into less

# chart suffix -> (class quality to line up against, class quality to train on, or None for "don't train")
SUFFIX_QUALITIES = {
    "": (0, 0), "6": (0, 0), "add9": (0, 0), "add11": (0, 0),
    "m": (1, 1), "m6": (1, 1), "madd9": (1, 1), "madd11": (1, 1),
    "7": (2, 2), "9": (2, 2),
    "maj7": (3, 3), "M7": (3, 3), "maj9": (3, 3),
    "m7": (4, 4), "m9": (4, 4),
    "sus2": (0, None), "sus4": (0, None), "7sus4": (2, None), "mmaj7": (1, None),
}
_ROOTS = {"C": 0, "D": 2, "E": 4, "F": 5, "G": 7, "A": 9, "B": 11}


def parse_chart_chord(text: str) -> tuple[int, int | None]:
    """(class to line up against, class to train on) for a chart chord like "F#m7" or "A/D". Bass notes
    are dropped. Chords with no clear major or minor sound (sus) are lined up but not trained on."""
    if text == "N":
        return NO_CHORD, NO_CHORD
    match = re.fullmatch(r"([A-G])([#b]?)(.*)", text.replace("6/9", "6").split("/")[0])
    if match is None or match[3] not in SUFFIX_QUALITIES:
        raise ValueError(f"unknown chart chord: {text}")
    root = (_ROOTS[match[1]] + {"#": 1, "b": -1, "": 0}[match[2]]) % 12
    align_quality, train_quality = SUFFIX_QUALITIES[match[3]]
    return root * 5 + align_quality, None if train_quality is None else root * 5 + train_quality


def read_chart(path: Path) -> tuple[str, list[tuple[int, int | None]]]:
    """The song's audio file name and its chords in order, with immediate repeats merged."""
    lines = path.read_text(encoding="utf-8").splitlines()
    chords: list[tuple[int, int | None]] = []
    for token in " ".join(lines[1:]).split():
        chord = parse_chart_chord(token)
        if not chords or chords[-1] != chord:
            chords.append(chord)
    return lines[0].removeprefix("audio: ").strip(), chords


def transposed(chord_class: int, semitones: int) -> int:
    if chord_class == NO_CHORD:
        return NO_CHORD
    return ((chord_class // 5 + semitones) % 12) * 5 + chord_class % 5


def decode_audio(path: Path) -> tuple[np.ndarray, int]:
    with tempfile.TemporaryDirectory() as folder:
        wav = Path(folder) / "song.wav"
        subprocess.run(["ffmpeg", "-v", "error", "-i", str(path), "-ac", "1", "-ar", "44100", str(wav)], check=True)
        return read_mono_wav(wav)


def family_scores(log_probs: np.ndarray, chord_class: int) -> np.ndarray:
    """How well each frame fits this chord, in any colour: a chart's C also fits the model's C7 or Cmaj7."""
    if chord_class == NO_CHORD:
        return log_probs[:, NO_CHORD]
    root = chord_class // 5
    family = (1, 4) if chord_class % 5 in (1, 4) else (0, 2, 3)
    return log_probs[:, [root * 5 + quality for quality in family]].max(axis=1)


def align(log_probs: np.ndarray, chord_classes: list[int]) -> tuple[np.ndarray, float]:
    """Each frame's position in the chart (-1 for before the chart, len(chart) for after it), and the
    average fit. Viterbi again, but a frame can only stay on its chord or move to the next one."""
    frame_count = len(log_probs)
    uncharted = log_probs.max(axis=1) - UNCHARTED_COST
    # Each chord is a chain of MIN_CHORD_FRAMES steps that can only wait on its last step, so no chord is shorter.
    chord_fits = [family_scores(log_probs, c) for c in chord_classes for _ in range(MIN_CHORD_FRAMES)]
    fits = np.column_stack([uncharted, *chord_fits, uncharted])
    state_count = fits.shape[1]
    state_chord = np.concatenate(([-1], np.repeat(np.arange(len(chord_classes)), MIN_CHORD_FRAMES), [len(chord_classes)]))
    can_wait = np.zeros(state_count, dtype=bool)
    can_wait[[0, *range(MIN_CHORD_FRAMES, state_count - 1, MIN_CHORD_FRAMES), state_count - 1]] = True
    enter_cost = np.zeros(state_count)
    enter_cost[1::MIN_CHORD_FRAMES] = ADVANCE_COST

    score = np.full(state_count, -np.inf)
    score[0] = fits[0, 0]
    moved = np.zeros((frame_count, state_count), dtype=bool)
    for frame in range(1, frame_count):
        advance = np.concatenate(([-np.inf], score[:-1])) - enter_cost
        wait = np.where(can_wait, score, -np.inf)
        moved[frame] = advance > wait
        score = np.maximum(wait, advance) + fits[frame]
    state = state_count - 1 if score[-1] >= score[-2] else state_count - 2
    total = score[state]
    path = np.zeros(frame_count, dtype=int)
    for frame in range(frame_count - 1, -1, -1):
        path[frame] = state
        state -= int(moved[frame, state])
    return state_chord[path], float(total / frame_count)


def align_song(log_probs: np.ndarray, chart: list[tuple[int, int | None]]):
    """The best of the 12 keys: (semitones up from the chart, chart positions, fit, next-best key's fit)."""
    results = []
    for semitones in range(12):
        positions, fit = align(log_probs, [transposed(align_class, semitones) for align_class, _ in chart])
        results.append((fit, semitones, positions))
    results.sort(key=lambda result: -result[0])
    return results[0][1], results[0][2], results[0][0], results[1][0]


def frame_targets(positions: np.ndarray, classes: list[int | None], semitones: int) -> np.ndarray:
    """What the model should learn at each frame; IGNORE outside the chart and on chords like sus."""
    per_position = np.array([IGNORE if c is None else transposed(c, semitones) for c in classes])
    inside = (positions >= 0) & (positions < len(classes))
    return np.where(inside, per_position[np.clip(positions, 0, len(classes) - 1)], IGNORE)


def chord_label(chord_class: int) -> str:
    return "N" if chord_class == NO_CHORD else NOTE_NAMES[chord_class // 5] + SUFFIXES[chord_class % 5]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--model", default="band_final", help="saved model used to place the chords in time")
    parser.add_argument("--music-dir", type=Path, default=Path(os.environ["USERPROFILE"]) / "Music" / "ALL_SONGS")
    args = parser.parse_args()

    model = keras.models.load_model(MODELS_DIR / f"{args.model}.keras")
    SONGS_DIR.mkdir(parents=True, exist_ok=True)
    print(f"{'song':16} {'key +':>5} {'in chart':>9} {'model agrees':>13} {'fit':>7} {'next key':>9}  first chords")
    for chart_path in sorted(CHARTS_DIR.glob("*.txt")):
        audio_name, chart = read_chart(chart_path)
        samples, sample_rate = decode_audio(args.music_dir / audio_name)
        times, notes, loudness = note_spectrogram(samples, sample_rate)
        log_probs = predict_log_probabilities(model, notes)
        semitones, positions, fit, next_fit = align_song(log_probs, chart)

        align_classes = [transposed(c, semitones) for c, _ in chart]
        inside = (positions >= 0) & (positions < len(chart))
        aligned = np.array(align_classes)[np.clip(positions, 0, len(chart) - 1)]
        predicted = log_probs.argmax(axis=1)
        agrees = float((to_triad(predicted[inside]) == to_triad(aligned[inside])).mean())

        np.savez_compressed(
            SONGS_DIR / f"{chart_path.stem}.npz",
            times=times, notes=notes, loudness=loudness,
            labels=frame_targets(positions, [c for _, c in chart], semitones),
            positions=positions, semitones=semitones,
            chart=json.dumps([c for c, _ in chart]),
        )
        changes = [i for i in range(1, len(positions)) if positions[i] != positions[i - 1] and 0 <= positions[i] < len(chart)][:5]
        first = " ".join(f"{chord_label(align_classes[positions[i]])}@{times[i]:.1f}" for i in changes)
        print(f"{chart_path.stem:16} {semitones:>5} {inside.mean():>9.0%} {agrees:>13.0%} {fit:>7.2f} {next_fit:>9.2f}  {first}", flush=True)


if __name__ == "__main__":
    main()
