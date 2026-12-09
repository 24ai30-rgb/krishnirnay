"""Trains KrishiNirnay's soybean leaf-disease model.

The 23-class disease model covers apple, corn, pepper, potato and tomato only.
This adds soybean without touching it: the existing model's leaf-tuned
MobileNetV2 backbone is reused frozen, and a new 4-class head is trained on the
public "soybean-leaf-diseases" dataset (Hugging Face:
anandvermagmailcom/soybean-leaf-diseases — Bacterial blight, Frogeye leaf spot,
Healthy, Rust; its own train/validation/test split).

Writes app/services/disease_ai/soybean_disease_model.tflite and a metrics JSON
next to it, and prints held-out test accuracy.

Usage (needs tensorflow, keras, pandas, pyarrow):
    python training/train_soybean_disease.py <download_dir>
"""

import io
import json
import sys
import urllib.request
from pathlib import Path

import keras
import numpy as np
import pandas as pd
import tensorflow as tf
from PIL import Image

DATASET = "anandvermagmailcom/soybean-leaf-diseases"
SPLITS = {
    "train": "train-00000-of-00001.parquet",
    "validation": "validation-00000-of-00001.parquet",
    "test": "test-00000-of-00001.parquet",
}
# Same order as the dataset's labels 0..3; "Crop_disease" like the 23-class model.
CLASSES = ["Soybean_bacterial_blight", "Soybean_frogeye_leaf_spot", "Soybean_healthy", "Soybean_rust"]
MODEL_DIR = Path(__file__).resolve().parents[1] / "app" / "services" / "disease_ai"
BASE_MODEL = MODEL_DIR / "disease_model_finetuned_best.keras"
OUT_MODEL = MODEL_DIR / "soybean_disease_model.tflite"
IMG_SIZE = (224, 224)


def download(data_dir: Path) -> dict[str, Path]:
    data_dir.mkdir(parents=True, exist_ok=True)
    paths = {}
    for split, name in SPLITS.items():
        path = data_dir / name
        if not path.exists():
            url = f"https://huggingface.co/datasets/{DATASET}/resolve/main/data/{name}"
            print(f"downloading {split} ...", flush=True)
            urllib.request.urlretrieve(url, path)
        paths[split] = path
    return paths


def load_split(path: Path) -> tuple[np.ndarray, np.ndarray]:
    frame = pd.read_parquet(path)
    # Identical preprocessing to the server (disease_model.py): RGB, 224x224, /255.
    images = np.stack([
        np.asarray(Image.open(io.BytesIO(item["bytes"])).convert("RGB").resize(IMG_SIZE), dtype=np.float32) / 255.0
        for item in frame["image"]
    ])
    return images, frame["label"].to_numpy()


def main(data_dir: Path) -> None:
    keras.utils.set_random_seed(42)
    data = {split: load_split(path) for split, path in download(data_dir).items()}
    for split, (x, y) in data.items():
        print(f"{split}: {len(y)} images, per class {np.bincount(y, minlength=len(CLASSES)).tolist()}")

    base = keras.models.load_model(BASE_MODEL, compile=False)
    backbone = keras.Model(base.inputs, base.layers[1].output)  # MobileNetV2 + global average pooling
    features = {split: backbone.predict(x, batch_size=32, verbose=0) for split, (x, _) in data.items()}

    head = keras.Sequential([
        keras.Input((features["train"].shape[1],)),
        keras.layers.Dropout(0.3),
        keras.layers.Dense(128, activation="relu"),
        keras.layers.Dropout(0.3),
        keras.layers.Dense(len(CLASSES), activation="softmax"),
    ])
    head.compile(optimizer=keras.optimizers.Adam(1e-3), loss="sparse_categorical_crossentropy", metrics=["accuracy"])
    head.fit(
        features["train"], data["train"][1],
        validation_data=(features["validation"], data["validation"][1]),
        epochs=80, batch_size=32, verbose=0,
        callbacks=[keras.callbacks.EarlyStopping(monitor="val_accuracy", patience=12, restore_best_weights=True)],
    )

    test_pred = head.predict(features["test"], verbose=0).argmax(axis=1)
    test_true = data["test"][1]
    accuracy = float((test_pred == test_true).mean())
    per_class = {
        name: float((test_pred[test_true == i] == i).mean()) for i, name in enumerate(CLASSES) if (test_true == i).any()
    }
    confusion = np.zeros((len(CLASSES), len(CLASSES)), dtype=int)
    for t, p in zip(test_true, test_pred):
        confusion[t, p] += 1
    print(f"TEST accuracy: {accuracy:.3f}  per class: {per_class}")
    print("confusion (rows = true, cols = predicted):\n", confusion)

    full = keras.Model(base.inputs, head(base.layers[1].output))
    OUT_MODEL.write_bytes(tf.lite.TFLiteConverter.from_keras_model(full).convert())

    # The served file must give the same answers as the Keras model it came from.
    interpreter = tf.lite.Interpreter(model_path=str(OUT_MODEL))
    interpreter.allocate_tensors()
    inp, out = interpreter.get_input_details()[0], interpreter.get_output_details()[0]
    sample = data["test"][0][:16]
    keras_out = full.predict(sample, verbose=0)
    tflite_out = []
    for image in sample:
        interpreter.set_tensor(inp["index"], image[None])
        interpreter.invoke()
        tflite_out.append(interpreter.get_tensor(out["index"])[0])
    max_diff = float(np.abs(keras_out - np.array(tflite_out)).max())
    print(f"TFLite vs Keras max abs diff: {max_diff:.2e}; wrote {OUT_MODEL.name} ({OUT_MODEL.stat().st_size // 1024} KB)")

    (MODEL_DIR / "soybean_disease_model.json").write_text(json.dumps({
        "classes": CLASSES,
        "dataset": f"https://huggingface.co/datasets/{DATASET}",
        "test_images": int(len(test_true)),
        "test_accuracy": round(accuracy, 4),
        "test_accuracy_per_class": {k: round(v, 4) for k, v in per_class.items()},
        "tflite_vs_keras_max_abs_diff": max_diff,
    }, indent=2))


if __name__ == "__main__":
    main(Path(sys.argv[1]))
