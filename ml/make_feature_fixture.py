"""Saves a few frames of features.py's output for the app's tests, which check the Kotlin version matches.

Usage: python ml/make_feature_fixture.py
"""

from pathlib import Path

import numpy as np

from features import note_spectrogram, read_mono_wav

REPO = Path(__file__).resolve().parent.parent
RECORDING = REPO / "app/src/test/resources/recordings/g_d_em_c.wav"
FIXTURE = REPO / "app/src/test/resources/features/g_d_em_c_notes.csv"
FRAMES = [0, 40, 80, 120, 160, 200, 240]


def main():
    samples, sample_rate = read_mono_wav(RECORDING)
    times, notes, _ = note_spectrogram(samples, sample_rate)
    with FIXTURE.open("w") as file:
        file.write(f"# frame, time, then loudness of the 84 notes from C1; {len(times)} frames in total\n")
        for frame in FRAMES:
            values = ",".join(f"{v:.6g}" for v in notes[frame])
            file.write(f"{frame},{times[frame]:.6f},{values}\n")


if __name__ == "__main__":
    main()
