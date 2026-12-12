"""Made-up backing bands, added to GuitarSet's solo-guitar recordings so the model learns to find the
chord under drums, bass, keys and a singer, like in the songs people actually upload.

Everything is built directly as note loudness (the model's input), not as audio, so it is fast enough
to make a fresh band for every training example. The bass, keys and melody follow the excerpt's chord
labels, so they never contradict the answer the model is taught; the drums have no pitch.
"""

import numpy as np

from chords import IGNORE, NO_CHORD
from features import NOTE_COUNT

CHORD_TONES = {0: (0, 4, 7), 1: (0, 3, 7), 2: (0, 4, 7, 10), 3: (0, 4, 7, 11), 4: (0, 3, 7, 10)}  # by quality
HARMONIC_STEPS = np.array([0, 12, 19, 24, 28, 31])  # notes above a played note where its overtones land
BASS_LOW, KEYS_LOW, MELODY_LOW, MELODY_HIGH = 4, 24, 31, 55  # note indexes (0 = C1): E1, C3, G3, G5


def add_tone(band, note, start, end, amplitude, decay_seconds, hop_seconds, brightness):
    """One played note from frame [start] to [end], fading out, with overtones (duller when [brightness] is low)."""
    end = min(end, len(band))
    if start >= end:
        return
    envelope = amplitude * np.exp(-np.arange(end - start) * hop_seconds / decay_seconds)
    for harmonic, step in enumerate(HARMONIC_STEPS, start=1):
        if 0 <= note + step < NOTE_COUNT:
            band[start:end, note + step] += envelope / harmonic ** (2.0 - brightness)


def add_hit(band, start, low, high, amplitude, decay_seconds, hop_seconds, rng):
    """A drum hit: noise across notes [low, high) with no single pitch."""
    length = min(int(np.ceil(4 * decay_seconds / hop_seconds)) + 1, len(band) - start)
    if length <= 0:
        return
    envelope = amplitude * np.exp(-np.arange(length) * hop_seconds / decay_seconds)
    band[start : start + length, low:high] += envelope[:, None] * rng.uniform(0.3, 1.0, high - low)


def chord_runs(labels):
    """(start, end, class) for each stretch of one chord, skipping silence and unknown chords."""
    changes = np.flatnonzero(np.diff(labels)) + 1
    starts = np.concatenate(([0], changes))
    ends = np.concatenate((changes, [len(labels)]))
    return [(s, e, int(labels[s])) for s, e in zip(starts, ends) if labels[s] not in (NO_CHORD, IGNORE)]


def tones(chord_class):
    root = chord_class // 5
    return [(root + step) % 12 for step in CHORD_TONES[chord_class % 5]]


def in_range(pitch_class, low):
    """The first note at or above [low] with this pitch class."""
    return low + (pitch_class - low) % 12


def backing_band(labels: np.ndarray, hop_seconds: float, level: float, rng: np.random.Generator) -> np.ndarray:
    """Note loudness [frames, NOTE_COUNT] of a random band playing along with these chord labels. Each
    part (drums, bass, keys, melody) is in or out at random and gets its own volume relative to [level],
    the guitar's loudness."""
    band = np.zeros((len(labels), NOTE_COUNT), dtype=np.float32)
    beat_frames = 60.0 / rng.uniform(70, 160) / hop_seconds
    beats = np.arange(rng.uniform(0, beat_frames), len(labels), beat_frames).astype(int)
    runs = chord_runs(labels)

    if rng.random() < 0.8:  # drums: kick on beats 1 and 3, snare on 2 and 4, hi-hat on every half beat
        kick, snare, hat = level * rng.uniform(0.2, 1.0, 3) * (1.0, 0.7, 0.3)
        for count, beat in enumerate(beats):
            if count % 2 == 0:
                add_hit(band, beat, 0, 20, kick, 0.12, hop_seconds, rng)
            else:
                add_hit(band, beat, 28, NOTE_COUNT, snare, 0.10, hop_seconds, rng)
        for half_beat in np.arange(beats[0] if len(beats) else 0, len(labels), beat_frames / 2).astype(int):
            add_hit(band, half_beat, 60, NOTE_COUNT, hat, 0.04, hop_seconds, rng)

    if rng.random() < 0.7:  # bass: the root on every beat, sometimes the fifth
        bass = level * rng.uniform(0.3, 1.2)
        for start, end, chord_class in runs:
            root = chord_class // 5
            onsets = [start] + [b for b in beats if start < b < end]
            for onset, next_onset in zip(onsets, onsets[1:] + [end]):
                pitch = root if onset == start or rng.random() < 0.75 else (root + 7) % 12
                add_tone(band, in_range(pitch, BASS_LOW), onset, next_onset, bass, 0.5, hop_seconds, 0.6)

    if rng.random() < 0.4:  # keys: the chord held, struck again every bar
        keys = level * rng.uniform(0.2, 0.8)
        bar = 4 * beat_frames
        for start, end, chord_class in runs:
            for onset in np.arange(start, end, bar).astype(int):
                for pitch in tones(chord_class):
                    add_tone(band, in_range(pitch, KEYS_LOW), onset, min(end, int(onset + bar)), keys, 2.0, hop_seconds, 0.8)

    if rng.random() < 0.6:  # a singer: mostly chord notes, sometimes the notes in between, with rests
        voice = level * rng.uniform(0.3, 1.2)
        note = in_range(rng.integers(12), MELODY_LOW + 6)
        frame = 0
        while frame < len(labels):
            length = max(1, int(rng.uniform(0.2, 1.0) / hop_seconds))
            if labels[frame] not in (NO_CHORD, IGNORE) and rng.random() < 0.75:
                if rng.random() < 0.6:
                    choices = [in_range(p, MELODY_LOW) + octave for p in tones(int(labels[frame])) for octave in (0, 12)]
                    note = min(choices, key=lambda n: abs(n - note) + rng.uniform(0, 6))
                else:
                    note += rng.choice([-2, -1, 1, 2])
                note = int(np.clip(note, MELODY_LOW, MELODY_HIGH))
                add_tone(band, note, frame, frame + length, voice, 1.5, hop_seconds, 1.2)
            frame += length

    return band


def guitar_level(notes: np.ndarray) -> float:
    """How loud the guitar is in this excerpt: the loudest note in a typical loud frame."""
    loudest = notes.max(axis=1)
    return float(np.percentile(loudest, 90)) if len(loudest) else 0.0
