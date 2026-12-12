"""Trains the chord model on GuitarSet and scores it on a guitarist it never heard.

Usage: python ml/train.py [--name chords] [--test-players 0 1 2 3 4 5]
       python ml/train.py --final --epochs N   (the model for the app, trained on everyone)
       python ml/train.py --band-chance 0.5    (half the training excerpts get a made-up backing band)
       python ml/train.py --name NAME --score-saved   (re-score saved models without training)
Run prepare_data.py first. GuitarSet has 6 guitarists (file names start 00_ to 05_). For each one we
train a model without them (the next guitarist decides when to stop training) and score it on them,
then add up all 6 scores. Answers are picked the same way as in the app (chords.decode).
"""

import argparse
import json
import os
import zlib
from pathlib import Path

import numpy as np
import keras
from keras import layers

from backing import backing_band, guitar_level
from chords import CLASS_COUNT, IGNORE, NO_CHORD, decode, frame_labels, score, training_class

DATA_DIR = Path(os.environ["LOCALAPPDATA"]) / "ChordMindData"
FEATURES_DIR = DATA_DIR / "features"
MODELS_DIR = DATA_DIR / "models"

INPUT_NOTES = 72  # the model sees F#1 to F7; the 6 extra notes each side let us shift keys
CENTRE_OFFSET = 6
CROP_FRAMES = 256  # about 12 seconds per training example


class Track:
    can_add_band = True  # solo guitar, so a made-up band can be mixed in

    def __init__(self, path: Path, lead_sheet_fallback: bool = False):
        data = np.load(path)
        self.name = path.stem
        self.player = int(self.name[:2])
        self.part = self.name.rsplit("_", 1)[1]  # "comp" or "solo"
        self.times = data["times"]
        self.notes = data["notes"]
        self.hop_seconds = float(self.times[1] - self.times[0])
        self.loudness = data["loudness"]
        self.lead_sheet = json.loads(str(data["lead_sheet"]))
        self.played = json.loads(str(data["played"]))
        self.labels = frame_labels(self.played, self.times, training_class)
        if lead_sheet_fallback:
            lead_sheet_labels = frame_labels(self.lead_sheet, self.times, training_class)
            self.labels = np.where(self.labels == IGNORE, lead_sheet_labels, self.labels)


def model_input(notes: np.ndarray, shift: int = 0, gain: float = 1.0) -> np.ndarray:
    """Log-compressed note loudness, as if the recording were [shift] semitones higher."""
    start = CENTRE_OFFSET - shift
    return np.log1p(gain * notes[..., start : start + INPUT_NOTES])


def shift_labels(labels: np.ndarray, shift: int) -> np.ndarray:
    is_chord = (labels != NO_CHORD) & (labels != IGNORE)
    shifted = ((labels // 5 + shift) % 12) * 5 + labels % 5
    return np.where(is_chord, shifted, labels)


def with_band(notes: np.ndarray, labels: np.ndarray, hop_seconds: float, rng: np.random.Generator) -> np.ndarray:
    return notes + backing_band(labels, hop_seconds, guitar_level(notes), rng)


def training_batch(tracks: list[Track], count: int, rng: np.random.Generator, augment: bool, band_chance: float = 0.0):
    """Random 12-second excerpts, each moved to a random key and volume when augmenting, and played
    over a made-up backing band [band_chance] of the time."""
    lengths = np.array([len(t.times) for t in tracks], dtype=float)
    inputs = np.zeros((count, CROP_FRAMES, INPUT_NOTES), dtype=np.float32)
    labels = np.full((count, CROP_FRAMES), IGNORE)
    for i, track in enumerate(rng.choice(tracks, size=count, p=lengths / lengths.sum())):
        start = rng.integers(0, max(1, len(track.times) - CROP_FRAMES))
        notes = track.notes[start : start + CROP_FRAMES]
        crop_labels = track.labels[start : start + CROP_FRAMES]
        if augment and track.can_add_band and rng.random() < band_chance:
            notes = with_band(notes, crop_labels, track.hop_seconds, rng)
        shift, gain = (rng.integers(-6, 6), np.exp(rng.uniform(np.log(0.25), np.log(4)))) if augment else (0, 1.0)
        inputs[i, : len(notes)] = model_input(notes, shift, gain)
        labels[i, : len(notes)] = shift_labels(crop_labels, shift)
    weights = (labels != IGNORE).astype(np.float32)
    return inputs, np.maximum(labels, 0), weights


class RandomExcerpts(keras.utils.PyDataset):
    """Fresh random excerpts every epoch, so the model never sees exactly the same example twice."""

    BATCH_SIZE = 16
    BATCHES_PER_EPOCH = 100

    def __init__(self, tracks: list[Track], rng: np.random.Generator, band_chance: float):
        super().__init__()
        self.tracks = tracks
        self.rng = rng
        self.band_chance = band_chance

    def __len__(self):
        return self.BATCHES_PER_EPOCH

    def __getitem__(self, index):
        return training_batch(self.tracks, self.BATCH_SIZE, self.rng, augment=True, band_chance=self.band_chance)


DILATIONS = (1, 2, 4, 8, 16)  # each frame hears 31 frames (about 1.4 s) either side


def build_model(dilations=DILATIONS) -> keras.Model:
    """Convolutions over (time, note) find chord shapes in any key; then dilated convolutions over time
    let each frame's answer use the context either side (31 frames, about 1.4 s, with the default dilations;
    each extra doubling dilation doubles it)."""
    notes = keras.Input(shape=(None, INPUT_NOTES), name="notes")
    x = layers.Reshape((-1, INPUT_NOTES, 1))(notes)
    for filters in (16, 16, 32):
        x = layers.Conv2D(filters, 3, padding="same", use_bias=False)(x)
        x = layers.BatchNormalization()(x)
        x = layers.ReLU()(x)
    x = layers.Conv2D(8, 1, activation="relu")(x)
    x = layers.Reshape((-1, INPUT_NOTES * 8))(x)
    x = layers.Dropout(0.3)(x)
    x = layers.Dense(128, activation="relu")(x)
    for dilation in dilations:
        y = layers.Conv1D(128, 3, dilation_rate=dilation, padding="same", activation="relu")(x)
        y = layers.Dropout(0.2)(y)
        x = layers.Add()([x, y])
    chord_scores = layers.Dense(CLASS_COUNT, name="chord_scores")(x)
    return keras.Model(notes, chord_scores)


def predict_log_probabilities(model: keras.Model, notes: np.ndarray) -> np.ndarray:
    logits = model.predict(model_input(notes)[np.newaxis], verbose=0)[0]
    logits = logits - logits.max(axis=1, keepdims=True)
    return logits - np.log(np.exp(logits).sum(axis=1, keepdims=True))


Totals = dict[str, list[float]]  # score name -> [correct seconds, scored seconds]


def test_notes(track: Track) -> np.ndarray:
    """The track with the same made-up band every run (seeded by its name), for the "comp + band" score."""
    return with_band(track.notes, track.labels, track.hop_seconds, np.random.default_rng(zlib.crc32(track.name.encode())))


def test_results(model: keras.Model, test: list[Track]) -> dict[str, Totals]:
    """Scores on the comp recordings alone, the comp recordings with a backing band, and the solo recordings."""
    comp = [t for t in test if t.part == "comp"]
    solo = [t for t in test if t.part == "solo"]
    return {
        "comp": evaluate({t.name: predict_log_probabilities(model, t.notes) for t in comp}, comp),
        "comp + band": evaluate({t.name: predict_log_probabilities(model, test_notes(t)) for t in comp}, comp),
        "solo": evaluate({t.name: predict_log_probabilities(model, t.notes) for t in solo}, solo),
    }


def evaluate(log_probs: dict[str, np.ndarray], tracks: list[Track]) -> Totals:
    totals = {"chords": [0.0, 0.0], "7ths (lead sheet)": [0.0, 0.0], "7ths (played)": [0.0, 0.0]}
    for track in tracks:
        predicted = decode(log_probs[track.name], track.loudness)
        for key, segments, scoring in (
            ("chords", track.lead_sheet, "majmin"),
            ("7ths (lead sheet)", track.lead_sheet, "sevenths"),
            ("7ths (played)", track.played, "sevenths"),
        ):
            correct, scored = score(predicted, track.times, segments, scoring)
            totals[key][0] += correct
            totals[key][1] += scored
    return totals


def describe(totals: Totals) -> str:
    return ", ".join(f"{key} {100 * correct / scored:.1f}%" for key, (correct, scored) in totals.items())


def add(total: Totals, more: Totals):
    for key, (correct, scored) in more.items():
        total.setdefault(key, [0.0, 0.0])
        total[key][0] += correct
        total[key][1] += scored


def compiled_model(dilations=DILATIONS) -> keras.Model:
    model = build_model(dilations)
    model.compile(
        optimizer=keras.optimizers.Adam(1e-3),
        loss=keras.losses.SparseCategoricalCrossentropy(from_logits=True),
        weighted_metrics=["accuracy"],
    )
    return model


def train_and_test(tracks: list[Track], test_player: int, args) -> tuple[dict[str, Totals], int]:
    """Trains a fresh model without [test_player]; returns its scores on that player's comp and solo
    recordings, and the epoch where it did best on the validation player."""
    keras.utils.set_random_seed(args.seed)
    rng = np.random.default_rng(args.seed)
    validation_player = (test_player + 5) % 6
    train_parts = ("comp", "solo") if args.with_solo else ("comp",)
    train = [t for t in tracks if t.player not in (test_player, validation_player) and t.part in train_parts]
    validation = [t for t in tracks if t.player == validation_player and t.part == "comp"]
    test = [t for t in tracks if t.player == test_player]
    model_path = MODELS_DIR / f"{args.name}_test_player_{test_player}.keras"
    if args.score_saved:
        results = test_results(keras.models.load_model(model_path), test)
        for part, totals in results.items():
            print(f"player {test_player} {part}: {describe(totals)}")
        return results, 0
    print(f"\ntraining on {len(train)} recordings, validating on player {validation_player}, testing on player {test_player}")

    model = compiled_model(tuple(args.dilations))
    val_inputs, val_labels, val_weights = training_batch(validation, 300, np.random.default_rng(1), augment=False)
    MODELS_DIR.mkdir(parents=True, exist_ok=True)
    history = model.fit(
        RandomExcerpts(train, rng, args.band_chance),
        epochs=args.epochs,
        validation_data=(val_inputs, val_labels, val_weights),
        verbose=2,
        callbacks=[
            keras.callbacks.ModelCheckpoint(model_path, monitor="val_loss", save_best_only=True),
            keras.callbacks.EarlyStopping(monitor="val_loss", patience=15),
        ],
    )
    best_epoch = int(np.argmin(history.history["val_loss"])) + 1
    model = keras.models.load_model(model_path)

    results = test_results(model, test)
    for part, totals in results.items():
        print(f"player {test_player} {part} (best epoch {best_epoch}): {describe(totals)}")
    return results, best_epoch


def train_final(tracks: list[Track], args):
    """The app's model: trained on every guitarist for a fixed number of epochs, with nobody held out
    (so it has no score of its own; the cross-validated score is its estimate)."""
    keras.utils.set_random_seed(args.seed)
    train_parts = ("comp", "solo") if args.with_solo else ("comp",)
    train = [t for t in tracks if t.part in train_parts]
    print(f"training the final model on {len(train)} recordings for {args.epochs} epochs")
    model = compiled_model(tuple(args.dilations))
    model.fit(RandomExcerpts(train, np.random.default_rng(args.seed), args.band_chance), epochs=args.epochs, verbose=2)
    MODELS_DIR.mkdir(parents=True, exist_ok=True)
    model_path = MODELS_DIR / f"{args.name}_final.keras"
    model.save(model_path)
    print(f"saved {model_path}")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--name", default="chords", help="saved models and the report are named after this")
    parser.add_argument("--test-players", type=int, nargs="+", default=list(range(6)),
                        help="guitarists to hold out, one model each (default: all 6, the fair score)")
    parser.add_argument("--epochs", type=int, default=60)
    parser.add_argument("--seed", type=int, default=0)
    parser.add_argument("--with-solo", action="store_true", help="also train on the solo recordings")
    parser.add_argument("--lead-sheet-fallback", action="store_true",
                        help="where the played chord isn't one of our 60 (power chords, sus), learn the lead-sheet chord")
    parser.add_argument("--final", action="store_true", help="train the app's model on all 6 guitarists instead")
    parser.add_argument("--band-chance", type=float, default=0.0,
                        help="how often a training excerpt gets a made-up backing band (0 to 1)")
    parser.add_argument("--dilations", type=int, nargs="+", default=list(DILATIONS),
                        help="how far each frame hears: add 32 64 to hear about 6 s either side")
    parser.add_argument("--score-saved", action="store_true",
                        help="don't train: score the models already saved under --name")
    args = parser.parse_args()

    tracks = [Track(path, args.lead_sheet_fallback) for path in sorted(FEATURES_DIR.glob("*.npz"))]
    if args.final:
        train_final(tracks, args)
        return

    overall: dict[str, Totals] = {"comp": {}, "comp + band": {}, "solo": {}}
    best_epochs = []
    for test_player in args.test_players:
        results, best_epoch = train_and_test(tracks, test_player, args)
        best_epochs.append(best_epoch)
        for part, totals in results.items():
            add(overall[part], totals)

    report = "\n".join(f"{args.name}, players {args.test_players}, {part}: {describe(totals)}" for part, totals in overall.items())
    if not args.score_saved:
        report += f"\nbest epochs: {best_epochs}"
    print("\n" + report)
    if args.score_saved:
        return
    reports_dir = DATA_DIR / "reports"
    reports_dir.mkdir(parents=True, exist_ok=True)
    (reports_dir / f"{args.name}.txt").write_text(report + "\n")


if __name__ == "__main__":
    main()
