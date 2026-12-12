"""Turns every GuitarSet recording into model features plus chord labels, saved for training.

Usage: python ml/prepare_data.py
Reads %LOCALAPPDATA%/ChordMindData/guitarset (or $GUITARSET_DIR) and writes one .npz file per
recording to %LOCALAPPDATA%/ChordMindData/features.
"""

import json
import os
from pathlib import Path

import numpy as np

from features import note_spectrogram, read_mono_wav

DATA_DIR = Path(os.environ["LOCALAPPDATA"]) / "ChordMindData"
GUITARSET_DIR = Path(os.environ.get("GUITARSET_DIR", DATA_DIR / "guitarset"))
FEATURES_DIR = DATA_DIR / "features"
LEAD_SHEET, PLAYED = 0, 1


def chord_segments(jams: dict, which: int) -> list[tuple[str, float, float]]:
    """GuitarSet has two chord annotations: the lead sheet the player read, and what they actually played."""
    chords = [a for a in jams["annotations"] if a["namespace"] == "chord"][which]
    return [(o["value"], o["time"], o["time"] + o["duration"]) for o in chords["data"]]


def main():
    FEATURES_DIR.mkdir(parents=True, exist_ok=True)
    annotation_paths = sorted((GUITARSET_DIR / "annotation").glob("*.jams"))
    for count, annotation_path in enumerate(annotation_paths, start=1):
        name = annotation_path.stem
        jams = json.loads(annotation_path.read_text())
        samples, sample_rate = read_mono_wav(GUITARSET_DIR / "audio_mono-mic" / f"{name}_mic.wav")
        times, notes, loudness = note_spectrogram(samples, sample_rate)
        np.savez_compressed(
            FEATURES_DIR / f"{name}.npz",
            times=times,
            notes=notes,
            loudness=loudness,
            lead_sheet=json.dumps(chord_segments(jams, LEAD_SHEET)),
            played=json.dumps(chord_segments(jams, PLAYED)),
        )
        print(f"{count}/{len(annotation_paths)} {name}: {len(times)} frames")


if __name__ == "__main__":
    main()
