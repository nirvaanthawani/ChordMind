"""Trains on GuitarSet plus real songs lined up with their charts (align_charts.py), then compares it
with the model trained without them, on songs neither model ever trained on.

Usage: python ml/train_songs.py [--name songs_final] [--baseline band_final] [--epochs 21]
The test songs' labels come from align_charts.py, so both models are scored against the same answers.
"""

import argparse

import keras
import numpy as np

from align_charts import SONGS_DIR
from chords import IGNORE, NO_CHORD, chord_name, decode, to_triad
from train import FEATURES_DIR, MODELS_DIR, RandomExcerpts, Track, compiled_model, predict_log_probabilities

TEST_SONGS = {"afsos", "paradise", "yellow"}  # AFSOS, plus every 5th Coldplay chart alphabetically
AFSOS_CHECK_SECONDS = (2.6, 12.7, 17.6, 22.7, 27.4)  # where the chart says Dm; the app said D at the middle three


class Song:
    """A real song, usable wherever training expects a Track."""

    can_add_band = False  # it already has a real band

    def __init__(self, path):
        data = np.load(path)
        self.name = path.stem
        self.times = data["times"]
        self.notes = data["notes"]
        self.loudness = data["loudness"]
        self.labels = data["labels"]
        self.hop_seconds = float(self.times[1] - self.times[0])


def triad_accuracy(model: keras.Model, song: Song) -> tuple[float, np.ndarray]:
    """The share of the song's charted time with the right plain chord (G7 counts as G), and each frame's answer."""
    predicted = decode(predict_log_probabilities(model, song.notes), song.loudness)
    scored = (song.labels != IGNORE) & (song.labels != NO_CHORD)
    return float((to_triad(predicted[scored]) == to_triad(song.labels[scored])).mean()), predicted


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--name", default="songs_final")
    parser.add_argument("--baseline", default="band_final")
    parser.add_argument("--epochs", type=int, default=21)
    parser.add_argument("--band-chance", type=float, default=0.5)
    parser.add_argument("--seed", type=int, default=0)
    parser.add_argument("--score-saved", action="store_true", help="don't train: compare the already saved model")
    args = parser.parse_args()

    songs = [Song(path) for path in sorted(SONGS_DIR.glob("*.npz"))]
    train_songs = [s for s in songs if s.name not in TEST_SONGS]
    test_songs = [s for s in songs if s.name in TEST_SONGS]
    guitarset = [t for t in (Track(p) for p in sorted(FEATURES_DIR.glob("*.npz"))) if t.part == "comp"]
    print(f"training on {len(guitarset)} GuitarSet recordings + {len(train_songs)} songs; testing on {[s.name for s in test_songs]}")

    if args.score_saved:
        model = keras.models.load_model(MODELS_DIR / f"{args.name}.keras")
    else:
        keras.utils.set_random_seed(args.seed)
        model = compiled_model()
        model.fit(RandomExcerpts([*guitarset, *train_songs], np.random.default_rng(args.seed), args.band_chance), epochs=args.epochs, verbose=2)
        model.save(MODELS_DIR / f"{args.name}.keras")

    baseline = keras.models.load_model(MODELS_DIR / f"{args.baseline}.keras")
    print(f"\n{'song':12} {args.baseline:>12} {args.name:>12}")
    for song in test_songs:
        before, before_chords = triad_accuracy(baseline, song)
        after, after_chords = triad_accuracy(model, song)
        print(f"{song.name:12} {before:>12.1%} {after:>12.1%}")
        if song.name == "afsos":
            for seconds in AFSOS_CHECK_SECONDS:
                frame = int(np.searchsorted(song.times, seconds))
                print(f"  {seconds:>5}s  chart {chord_name(int(song.labels[frame])):>5}  "
                      f"{args.baseline} {chord_name(int(before_chords[frame])):>5}  {args.name} {chord_name(int(after_chords[frame])):>5}")


if __name__ == "__main__":
    main()
