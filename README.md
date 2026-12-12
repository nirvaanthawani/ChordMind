<h1 align="center">ChordMind</h1>

<p align="center"><strong>Pick any song on your phone. ChordMind works out the chords, then plays it back so you can follow along.</strong></p>

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?logo=kotlin&logoColor=white" alt="Kotlin">
  <img src="https://img.shields.io/badge/TensorFlow%20Lite-on--device-FF6F00?logo=tensorflow&logoColor=white" alt="TensorFlow Lite">
  <img src="https://img.shields.io/badge/Python-Keras-3776AB?logo=python&logoColor=white" alt="Python">
  <img src="https://img.shields.io/badge/Android-offline-3DDC84?logo=android&logoColor=white" alt="Android">
</p>

<p align="center">
  <img src="docs/song-light.jpg" width="200" alt="Chords for a song">
  <img src="docs/song-dark.jpg" width="200" alt="Playing along in dark mode">
  <img src="docs/capo.jpg" width="200" alt="Capo advisor">
  <img src="docs/library.jpg" width="200" alt="Song library">
</p>
<p align="center"><sub>Chords with finger diagrams · playing along in dark mode · the capo advisor · your song library</sub></p>

An Android app I built for my own guitar practice (10/2026 to 12/2026). It runs entirely on the phone: no internet, no accounts.

---

## Results

| | Chord accuracy |
|---|---|
| Hand-written baseline (FFT, chromagram, chord templates, Viterbi) | 56.4% on GuitarSet |
| **My trained model (6-model ensemble)** | **79.9% on GuitarSet** |
| **The same model on 11 real full-band songs**, checked by hand against chord charts | **86.6%** |

GuitarSet scores use **leave-one-guitarist-out** testing: each guitarist is scored by a model that never heard them play.

## What it does

- **Chords for any song.** Pick an audio file and see every chord and when it changes.
- **Play along.** The song plays with a scrolling chord timeline. The current chord lights up, and a bar shows exactly when the next change is coming.
- **Finger diagrams** for every chord, for the shape you would actually play.
- **Capo advisor.** Suggests the easiest capo positions, with an option to avoid barre chords, and shows the shapes to play.
- **Key-aware spelling.** Works out the song's key and writes chords the way chord charts do (G#m in E major, not Abm).
- **Fix a wrong chord.** Press and hold to pick from the model's next-best guesses, then fix that one or every match, with undo.
- **Song library** with favourites and search, saving your fixes and capo choice.

## How it works

```
audio file ─► decode (MediaCodec) ─► FFT ─► 84-note log spectrogram ─► 6 CNNs (TFLite) ─► average ─► Viterbi + key ─► chords
```

1. **Signal processing, written from scratch.** An FFT measures how loud each of 84 notes is, about 20 times a second.
2. **A neural network I trained myself.** A small convolutional network (about 350k weights, 1.4 MB) scores 61 chord classes at each moment: 12 roots × major, minor, 7, maj7 and m7, plus "no chord". It was trained in Python with Keras on the GuitarSet dataset and exported to TensorFlow Lite.
3. **An ensemble of 6 models**, each trained with a different guitarist held out. Averaging their probabilities cut the wrong-chord stretches on one test song from 26 to 6.
4. **Viterbi decoding.** Dynamic programming picks the most likely chord sequence, with custom penalties for changing chord. Chords shorter than 0.4 s go to a neighbour, and a 7th is only added where it is clearly there.
5. **Key-aware decoding.** The app estimates the song's key and uses it to settle major vs minor when the guitar plays power chords.

### Training data

- **Data augmentation:** random key shifts and volume changes (12× more data), plus a **synthetic backing band** so the model handles full songs, not just solo guitar.
- **Controlled experiments:** every idea was measured on held-out data before it went into the app. These did not help and were left out: a longer context window, pitch-shift test-time augmentation, self-training on my own music library, and beat snapping.

## How I built it

I worked with Claude Code as a pair programmer. I directed the product, design decisions and experiments, tested every change on my own phone, and kept a design log of each decision and result. A classmate tested the app and gave feedback, and I use it for my own practice.

Before shipping, I ran a full code audit and fixed a race condition (cancelling a stale background job when you leave a song), added crash-safe error handling, and made the library's file writes atomic.

## Testing

- **77 JUnit unit tests**, including chord detection on synthetic progressions, all 60 chord diagrams, the capo advisor, key detection, and a check that the Kotlin and Python feature code agree.
- **An on-device test** that runs the real model on my own guitar recording (G, D, Em, C) and checks every change lands within 0.5 s.

## Tech

Kotlin, Jetpack Compose, MVVM (ViewModel, StateFlow, coroutines), MediaCodec, MediaPlayer, Gson, TensorFlow Lite (LiteRT), Python, Keras/TensorFlow, JUnit.

## Requirements

- [Android Studio](https://developer.android.com/studio) (includes the Android SDK and the Java runtime Gradle needs)
- An Android phone with USB debugging on, or an emulator

## Run it

Open this folder in Android Studio and press **Run**, or from a terminal:

```bash
./gradlew installDebug
```

On Windows without Git Bash, use `gradlew.bat` instead of `./gradlew`. If Gradle can't find Java, point `JAVA_HOME` at Android Studio's bundled runtime (`C:\Program Files\Android\Android Studio\jbr`).

## Test it

```bash
./gradlew testDebugUnitTest
```

The tests check chord detection on synthetic progressions and on a real guitar recording in `app/src/test/resources/recordings/`.

### Accuracy on GuitarSet

`GuitarSetEvaluation` scores the detector on the 360 recordings of [GuitarSet](https://zenodo.org/records/3371780) (CC BY 4.0). Download `annotation.zip` and `audio_mono-mic.zip` and unzip them into `%LOCALAPPDATA%\ChordMindData\guitarset\annotation` and `...\audio_mono-mic` (or set `GUITARSET_DIR`), then run:

```bash
CHORDMIND_EVALUATE=1 ./gradlew testDebugUnitTest --tests "*GuitarSetEvaluation*"
```

The report is written to `%LOCALAPPDATA%\ChordMindData\reports\latest.txt`.

## Training the chord model

The model is trained in Python 3.12 (TensorFlow doesn't support 3.14 yet), in a virtual environment kept outside the repo:

```bash
py -3.12 -m venv "$LOCALAPPDATA/ChordMindData/venv"
"$LOCALAPPDATA/ChordMindData/venv/Scripts/python.exe" -m pip install -r ml/requirements.txt
```

With GuitarSet downloaded (see above), compute the features, train and score a model on each of the 6 guitarists in turn, then copy one into the app:

```bash
"$LOCALAPPDATA/ChordMindData/venv/Scripts/python.exe" ml/prepare_data.py
```

```bash
"$LOCALAPPDATA/ChordMindData/venv/Scripts/python.exe" ml/train.py --name chords
```

The app averages 6 models, each trained with a made-up backing band on half the excerpts and with one guitarist left out. Train them, then export all 6:

```bash
"$LOCALAPPDATA/ChordMindData/venv/Scripts/python.exe" ml/train.py --name band_test --band-chance 0.5 --epochs 21
```

```bash
M="$LOCALAPPDATA/ChordMindData/models"; "$LOCALAPPDATA/ChordMindData/venv/Scripts/python.exe" ml/export_tflite.py "$M"/band_test_player_{0..5}.keras
```

The export writes `app/src/main/assets/chord_model_0.tflite` to `chord_model_5.tflite`, and the app loads every one it finds. If you change `ml/features.py`, run `ml/make_feature_fixture.py` too, and make the same change in `NoteSpectrogram.kt`; `NoteSpectrogramTest` checks the two agree.

### Testing on real songs

`ml/align_charts.py` lines up chord charts (`ChordMindData/charts/*.txt`: an `audio: <file name>` line, then the chords in order) with songs in your music folder, and needs `ffmpeg`. `ml/train_songs.py` trains with those songs and compares models on songs kept out of training. Songs and charts stay in the local data folder and are never committed.

## Code layout

`app/src/main/java/com/nirvaan/chordmind/chords/` holds the chord detection. The app uses `ChordModel`: an FFT measures how loud each of 84 notes is about 20 times a second, 6 small neural networks trained on GuitarSet (`ml/`) each score 60 chords plus "no chord" at each moment, their probabilities are averaged, and the Viterbi algorithm picks the most likely sequence of basic chords (a G7 counts as a vote for G). Chords shorter than 0.4 s go to a neighbour, and a 7th is added only where it is clearly there.

`ChordDetector` (in `app/src/test/`, since only the evaluation uses it) is the original hand-written baseline the model is measured against: a chromagram folds the frequencies into 12 notes and each moment is compared with templates of every major and minor chord.
