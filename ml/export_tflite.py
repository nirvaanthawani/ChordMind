"""Converts trained models to TensorFlow Lite for the app, and checks each phone version gives the same answers.

Usage: python ml/export_tflite.py MODEL.keras [MODEL.keras ...]
Writes app/src/main/assets/chord_model_0.tflite, chord_model_1.tflite, ... and removes any older ones.
The app runs every one and averages their chord probabilities: models that make different mistakes
cancel each other's out.
"""

import sys
from pathlib import Path

import keras
import numpy as np
import tensorflow as tf

from train import FEATURES_DIR, Track, model_input

ASSETS = Path(__file__).resolve().parent.parent / "app/src/main/assets"


def convert(model: keras.Model) -> bytes:
    return tf.lite.TFLiteConverter.from_keras_model(model).convert()


def check(model: keras.Model, tflite_model: bytes):
    """The app runs the model on a whole song at once, so check a full-length recording, not a fixed size."""
    track = Track(sorted(FEATURES_DIR.glob("*.npz"))[0])
    inputs = model_input(track.notes)[np.newaxis].astype(np.float32)
    interpreter = tf.lite.Interpreter(model_content=tflite_model)
    interpreter.resize_tensor_input(interpreter.get_input_details()[0]["index"], inputs.shape)
    interpreter.allocate_tensors()
    interpreter.set_tensor(interpreter.get_input_details()[0]["index"], inputs)
    interpreter.invoke()
    phone = interpreter.get_tensor(interpreter.get_output_details()[0]["index"])[0]
    computer = model.predict(inputs, verbose=0)[0]
    agreement = np.mean(phone.argmax(axis=1) == computer.argmax(axis=1))
    print(f"  {track.name}: largest difference {np.abs(phone - computer).max():.2e}, same chord on {100 * agreement:.1f}% of frames")


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    ASSETS.mkdir(parents=True, exist_ok=True)
    for old in ASSETS.glob("chord_model*.tflite"):
        old.unlink()
    for index, path in enumerate(sys.argv[1:]):
        model = keras.models.load_model(path)
        tflite_model = convert(model)
        asset = ASSETS / f"chord_model_{index}.tflite"
        asset.write_bytes(tflite_model)
        print(f"wrote {asset.name} from {Path(path).name} ({len(tflite_model) / 1e6:.1f} MB)")
        check(model, tflite_model)


if __name__ == "__main__":
    main()
