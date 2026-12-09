"""Trains a crop-specific leaf-disease model (soybean, wheat).

The 23-class disease model covers apple, corn, pepper, potato and tomato only.
This adds a crop without touching it: the existing model's leaf-tuned
MobileNetV2 backbone is reused frozen, and a new head is trained on a public
Hugging Face dataset for that crop (see CROPS).

Writes app/services/disease_ai/<crop>_disease_model.tflite and a metrics JSON
next to it, and prints held-out test accuracy.

Usage (needs tensorflow, keras, pandas, pyarrow):
    python training/train_crop_disease.py soybean <download_dir>
    python training/train_crop_disease.py wheat <download_dir>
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

# classes: same order as the dataset's labels 0..n; "Crop_disease" like the 23-class model.
# splits: the dataset's own split files; a dataset with one "train" file only is
# split here 70/15/15, stratified, with a fixed seed.
CROPS = {
    "soybean": {
        "dataset": "anandvermagmailcom/soybean-leaf-diseases",
        "files": {
            "train": ["train-00000-of-00001.parquet"],
            "validation": ["validation-00000-of-00001.parquet"],
            "test": ["test-00000-of-00001.parquet"],
        },
        "classes": ["Soybean_bacterial_blight", "Soybean_frogeye_leaf_spot", "Soybean_healthy", "Soybean_rust"],
    },
    "wheat": {
        # Ethiopian wheat-field leaf photos, CC-BY-4.0 (Mendeley wgd66f8n6h, via AgML).
        "dataset": "InriaXagriscienceFM/bread_wheat_wheat_leaf_ethiopia_stripe_rust_classification",
        "files": {"all": [f"train-0000{i}-of-00003.parquet" for i in range(3)]},
        "classes": ["Wheat_healthy", "Wheat_septoria", "Wheat_stripe_rust"],
    },
}
MODEL_DIR = Path(__file__).resolve().parents[1] / "app" / "services" / "disease_ai"
BASE_MODEL = MODEL_DIR / "disease_model_finetuned_best.keras"
IMG_SIZE = (224, 224)


def load_files(dataset: str, names: list[str], data_dir: Path) -> tuple[np.ndarray, np.ndarray]:
    images, labels = [], []
    for name in names:
        path = data_dir / name
        if not path.exists():
            print(f"downloading {name} ...", flush=True)
            urllib.request.urlretrieve(f"https://huggingface.co/datasets/{dataset}/resolve/main/data/{name}", path)
        frame = pd.read_parquet(path)
        # Identical preprocessing to the server (disease_model.py): RGB, 224x224, /255.
        images += [
            np.asarray(Image.open(io.BytesIO(item["bytes"])).convert("RGB").resize(IMG_SIZE), dtype=np.float32) / 255.0
            for item in frame["image"]
        ]
        labels += frame["label"].tolist()
    return np.stack(images), np.array(labels)


def split_70_15_15(x: np.ndarray, y: np.ndarray) -> dict[str, tuple[np.ndarray, np.ndarray]]:
    rng = np.random.default_rng(42)
    parts = {"train": [], "validation": [], "test": []}
    for label in np.unique(y):
        idx = rng.permutation(np.flatnonzero(y == label))
        n_val = n_test = round(len(idx) * 0.15)
        parts["test"] += idx[:n_test].tolist()
        parts["validation"] += idx[n_test:n_test + n_val].tolist()
        parts["train"] += idx[n_test + n_val:].tolist()
    return {split: (x[idx], y[idx]) for split, idx in parts.items()}


def main(crop: str, data_dir: Path) -> None:
    config = CROPS[crop]
    CLASSES = config["classes"]
    out_model = MODEL_DIR / f"{crop}_disease_model.tflite"
    keras.utils.set_random_seed(42)
    data_dir.mkdir(parents=True, exist_ok=True)
    data = {split: load_files(config["dataset"], names, data_dir) for split, names in config["files"].items()}
    if "all" in data:
        data = split_70_15_15(*data["all"])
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
    out_model.write_bytes(tf.lite.TFLiteConverter.from_keras_model(full).convert())

    # The served file must give the same answers as the Keras model it came from.
    interpreter = tf.lite.Interpreter(model_path=str(out_model))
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
    print(f"TFLite vs Keras max abs diff: {max_diff:.2e}; wrote {out_model.name} ({out_model.stat().st_size // 1024} KB)")

    out_model.with_suffix(".json").write_text(json.dumps({
        "classes": CLASSES,
        "dataset": f"https://huggingface.co/datasets/{config['dataset']}",
        "test_images": int(len(test_true)),
        "test_accuracy": round(accuracy, 4),
        "test_accuracy_per_class": {k: round(v, 4) for k, v in per_class.items()},
        "tflite_vs_keras_max_abs_diff": max_diff,
    }, indent=2))


if __name__ == "__main__":
    main(sys.argv[1], Path(sys.argv[2]))
