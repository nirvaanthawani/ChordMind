"""Self-training: the current models label songs from the user's own music library, keeping only the moments
they are confident about, and new models learn from GuitarSet plus those songs. The idea is to get the models
used to real recordings (vocals, drums, production), where they are weakest.

To keep the tests fair, each new model learns only from the labels of the old model that never heard the same
GuitarSet guitarist, and the 11 charted test songs (and any other version of them) are never used for training.

Usage (each step saves its results, so they can be run separately):
  python ml/self_train.py label --songs 300           # label random songs from ~/Music/ALL_SONGS
  python ml/self_train.py check                       # how right the kept labels are, on the 11 charted songs
  python ml/self_train.py train --players 0 1 2 3 4 5 # train the new models
  python ml/self_train.py score                       # GuitarSet and the 11 songs, old models vs new

"check" and "score" need the neutral answers: run align_charts.py --model played_labels_final, copy
DATA_DIR/songs to DATA_DIR/songs_neutral, then run align_charts.py again to put the default answers back.
"""

import argparse
import os
import random
import zlib
from pathlib import Path

import keras
import numpy as np

from align_charts import CHARTS_DIR, decode_audio
from chords import IGNORE, NO_CHORD, decode, family_log_probabilities, to_triad
from features import note_spectrogram
from train import CROP_FRAMES, DATA_DIR, FEATURES_DIR, MODELS_DIR, Track, compiled_model, describe, predict_log_probabilities, \
    test_results, training_batch
from train_songs import Song

PSEUDO_DIR = DATA_DIR / "pseudo"
NEUTRAL_SONGS_DIR = DATA_DIR / "songs_neutral"
TEACHER = "band_test_player_{}"  # the app's current models
TEST_TITLES = ("afsos", "amsterdam", "dont panic", "don't panic", "fix you", "in my place", "paradise", "sparks",
               "the scientist", "trouble", "viva la vida", "yellow")
SONG_SHARE = 0.5  # half of each training batch comes from the labelled songs


def is_test_song(file_name: str) -> bool:
    name = file_name.lower()
    return any(title in name for title in TEST_TITLES)


def confident_labels(log_probs: np.ndarray, loudness: np.ndarray, min_confidence: float) -> np.ndarray:
    """The app's chords for each frame, or IGNORE where the model gave the chosen plain chord less than [min_confidence]."""
    path = decode(log_probs, loudness)
    families = np.exp(family_log_probabilities(log_probs))
    plain = to_triad(path)
    confidence = families[np.arange(len(path)), plain]
    return np.where(confidence >= min_confidence, path, IGNORE)


class PseudoSong:
    """A library song with one teacher's confident labels; usable wherever training expects a Track."""

    can_add_band = False

    def __init__(self, data, teacher: int, min_confidence: float):
        self.times = data["times"]
        self.notes = data["notes"]
        self.loudness = data["loudness"]
        self.hop_seconds = float(self.times[1] - self.times[0])
        self.labels = confident_labels(data[f"log_probs_{teacher}"].astype(np.float32), self.loudness, min_confidence)


def label(args):
    music = Path(os.environ["USERPROFILE"]) / "Music" / "ALL_SONGS"
    charted = {line.split(":", 1)[1].strip() for chart in CHARTS_DIR.glob("*.txt") for line in chart.read_text(encoding="utf-8").splitlines()[:1]}
    pool = sorted(p for p in music.iterdir() if p.name not in charted and not is_test_song(p.name))
    random.Random(args.seed).shuffle(pool)
    teachers = [keras.models.load_model(MODELS_DIR / f"{TEACHER.format(p)}.keras") for p in range(6)]
    PSEUDO_DIR.mkdir(parents=True, exist_ok=True)
    done = 0
    for path in pool:
        if done >= args.songs:
            break
        out = PSEUDO_DIR / f"{zlib.crc32(path.name.encode()):08x}.npz"
        if out.exists():
            done += 1
            continue
        try:
            samples, sample_rate = decode_audio(path)
        except Exception as e:  # a broken or unusual file: skip it
            print(f"skipped {path.name}: {e}", flush=True)
            continue
        times, notes, loudness = note_spectrogram(samples, sample_rate)
        if len(times) < CROP_FRAMES:
            continue
        log_probs = {f"log_probs_{p}": predict_log_probabilities(m, notes).astype(np.float16) for p, m in enumerate(teachers)}
        np.savez_compressed(out, times=times, notes=notes.astype(np.float32), loudness=loudness, name=path.name, **log_probs)
        done += 1
        print(f"labelled {done}/{args.songs}: {path.name}", flush=True)


def check(args):
    """On the charted songs, how much each confidence level keeps, and how often what it keeps is right."""
    teachers = [keras.models.load_model(MODELS_DIR / f"{TEACHER.format(p)}.keras") for p in range(6)]
    songs = [Song(p) for p in sorted(NEUTRAL_SONGS_DIR.glob("*.npz"))]
    log_probs = [[predict_log_probabilities(m, s.notes) for m in teachers] for s in songs]
    print(f"{'confidence':>10} {'kept':>6} {'right':>6}  (plain chord, 6 teachers, 11 songs)")
    for threshold in (0.0, 0.5, 0.6, 0.7, 0.8, 0.9):
        kept = right = total = 0
        for song, per_teacher in zip(songs, log_probs):
            scored = (song.labels != IGNORE) & (song.labels != NO_CHORD)
            for lp in per_teacher:
                labels = confident_labels(lp, song.loudness, threshold)
                keep = scored & (labels != IGNORE) & (labels != NO_CHORD)
                kept += keep.sum()
                right += (to_triad(labels[keep]) == to_triad(song.labels[keep])).sum()
                total += scored.sum()
        print(f"{threshold:>10.1f} {kept / total:>6.1%} {right / kept:>6.1%}", flush=True)


class MixedExcerpts(keras.utils.PyDataset):
    """Each batch: half GuitarSet excerpts (sometimes over a made-up band), half labelled-song excerpts."""

    BATCH_SIZE = 16
    BATCHES_PER_EPOCH = 100

    def __init__(self, guitarset, songs, rng, band_chance):
        super().__init__()
        self.guitarset, self.songs, self.rng, self.band_chance = guitarset, songs, rng, band_chance

    def __len__(self):
        return self.BATCHES_PER_EPOCH

    def __getitem__(self, index):
        from_songs = int(self.BATCH_SIZE * SONG_SHARE)
        a = training_batch(self.guitarset, self.BATCH_SIZE - from_songs, self.rng, augment=True, band_chance=self.band_chance)
        b = training_batch(self.songs, from_songs, self.rng, augment=True)
        return tuple(np.concatenate(pair) for pair in zip(a, b))


def train(args):
    tracks = [Track(p) for p in sorted(FEATURES_DIR.glob("*.npz"))]
    pseudo_files = sorted(PSEUDO_DIR.glob("*.npz"))
    for player in args.players:
        keras.utils.set_random_seed(args.seed)
        validation_player = (player + 5) % 6
        guitarset = [t for t in tracks if t.player not in (player, validation_player) and t.part == "comp"]
        validation = [t for t in tracks if t.player == validation_player and t.part == "comp"]
        songs = [PseudoSong(np.load(f), player, args.min_confidence) for f in pseudo_files]
        kept = sum((s.labels != IGNORE).sum() for s in songs) / sum(len(s.labels) for s in songs)
        print(f"\nmodel {player}: {len(guitarset)} GuitarSet recordings + {len(songs)} songs ({kept:.0%} of song time labelled)", flush=True)
        model = compiled_model()
        val = training_batch(validation, 300, np.random.default_rng(1), augment=False)
        path = MODELS_DIR / f"{args.name}_test_player_{player}.keras"
        model.fit(
            MixedExcerpts(guitarset, songs, np.random.default_rng(args.seed), args.band_chance),
            epochs=args.epochs, validation_data=val, verbose=2,
            callbacks=[keras.callbacks.ModelCheckpoint(path, monitor="val_loss", save_best_only=True),
                       keras.callbacks.EarlyStopping(monitor="val_loss", patience=15)],
        )
        print(f"saved {path}", flush=True)


def score_models(args):
    tracks = [Track(p) for p in sorted(FEATURES_DIR.glob("*.npz"))]
    songs = [Song(p) for p in sorted(NEUTRAL_SONGS_DIR.glob("*.npz"))]
    for name in ("band", args.name):
        models = [keras.models.load_model(MODELS_DIR / f"{name}_test_player_{p}.keras") for p in range(6)]
        totals = {}
        for player, model in enumerate(models):
            for key, (correct, scored) in test_results(model, [t for t in tracks if t.player == player])["comp"].items():
                totals.setdefault(key, [0.0, 0.0])
                totals[key][0] += correct
                totals[key][1] += scored
        basic = exact = count = 0
        per_song = []
        for song in songs:
            lp = np.log(np.mean([np.exp(predict_log_probabilities(m, song.notes)) for m in models], axis=0) + 1e-12)
            predicted = decode(lp, song.loudness)
            ok = (song.labels != IGNORE) & (song.labels != NO_CHORD)
            b = int((to_triad(predicted[ok]) == to_triad(song.labels[ok])).sum())
            basic += b
            exact += int((predicted[ok] == song.labels[ok]).sum())
            count += int(ok.sum())
            per_song.append(f"{song.name} {b / ok.sum():.1%}")
        print(f"{name}: GuitarSet {describe(totals)} | 11 songs basic {basic / count:.1%} exact {exact / count:.1%}", flush=True)
        print("   " + ", ".join(per_song), flush=True)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("step", choices=["label", "check", "train", "score"])
    parser.add_argument("--songs", type=int, default=300)
    parser.add_argument("--players", type=int, nargs="+", default=list(range(6)))
    parser.add_argument("--name", default="self")
    parser.add_argument("--min-confidence", type=float, default=0.7)
    parser.add_argument("--epochs", type=int, default=21)
    parser.add_argument("--band-chance", type=float, default=0.5)
    parser.add_argument("--seed", type=int, default=0)
    args = parser.parse_args()
    {"label": label, "check": check, "train": train, "score": score_models}[args.step](args)


if __name__ == "__main__":
    main()
