"""The audio features the chord model sees.

This must stay identical to the Kotlin version in the app (same frame size, window and note filters),
or the model will see different numbers on the phone than it saw in training.

For each slice of audio (about 0.17 s, a new slice every quarter of that, the same slices as the app's
ChromaExtractor) we run an FFT and measure how loud each individual note is, from C1 to B7. Unlike a
chromagram, the octaves are kept apart, so the model can tell a bass note from a high one.
"""

import wave

import numpy as np

TARGET_FRAME_SECONDS = 0.17
LOWEST_NOTE = 24  # MIDI number of C1
NOTE_COUNT = 84  # C1 to B7
SEMITONE_RATIO = 2 ** (1 / 12)


def frame_size_for(sample_rate: int) -> int:
    target = round(sample_rate * TARGET_FRAME_SECONDS)
    size = 1
    while size < target:
        size *= 2
    return size


def note_filters(sample_rate: int, frame_size: int) -> np.ndarray:
    """A [frame_size / 2, NOTE_COUNT] matrix: how much each FFT bin counts towards each note.

    Each note gets a triangle centred on its frequency that reaches zero at the neighbouring note
    (or one FFT bin away, for low notes where the bins are wider than a semitone).
    """
    bin_frequencies = np.arange(frame_size // 2) * sample_rate / frame_size
    bin_width = sample_rate / frame_size
    filters = np.zeros((frame_size // 2, NOTE_COUNT))
    for note in range(NOTE_COUNT):
        centre = 440.0 * 2 ** ((LOWEST_NOTE + note - 69) / 12)
        half_width = max(centre * (SEMITONE_RATIO - 1), bin_width)
        filters[:, note] = np.maximum(0.0, 1.0 - np.abs(bin_frequencies - centre) / half_width)
    return filters


def note_spectrogram(samples: np.ndarray, sample_rate: int) -> tuple[np.ndarray, np.ndarray, np.ndarray]:
    """Returns (frame centre times in seconds, [frames, NOTE_COUNT] note loudness before log compression,
    each frame's overall loudness as the root mean square of its samples)."""
    frame_size = frame_size_for(sample_rate)
    hop_size = frame_size // 4
    frame_count = max(0, (len(samples) - frame_size) // hop_size + 1)
    if frame_count == 0:
        return np.zeros(0), np.zeros((0, NOTE_COUNT), dtype=np.float32), np.zeros(0)

    window = 0.5 - 0.5 * np.cos(2 * np.pi * np.arange(frame_size) / frame_size)
    starts = np.arange(frame_count) * hop_size
    frames = np.lib.stride_tricks.sliding_window_view(samples.astype(np.float64), frame_size)[starts]
    magnitudes = np.abs(np.fft.rfft(frames * window, axis=1))[:, : frame_size // 2]
    notes = magnitudes @ note_filters(sample_rate, frame_size)
    times = (starts + frame_size / 2) / sample_rate
    loudness = np.sqrt(np.mean(frames**2, axis=1))
    return times, notes.astype(np.float32), loudness


def read_mono_wav(path) -> tuple[np.ndarray, int]:
    """Reads a 16- or 32-bit PCM wav file as floats in [-1, 1), averaging the channels like the app does."""
    with wave.open(str(path), "rb") as file:
        channels = file.getnchannels()
        sample_width = file.getsampwidth()
        sample_rate = file.getframerate()
        raw = file.readframes(file.getnframes())
    dtype = {2: np.int16, 4: np.int32}[sample_width]
    full_scale = np.float32(2 ** (8 * sample_width - 1))  # 32768 for 16-bit, as in the app's AudioDecoder
    samples = np.frombuffer(raw, dtype=dtype).astype(np.float32) / full_scale
    return samples.reshape(-1, channels).mean(axis=1), sample_rate
