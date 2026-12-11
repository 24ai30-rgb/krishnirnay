"""Trains the small irrigation "second opinion" model and exports it to ONNX for the server AND the phone.

Data: Kaggle "Smart Agriculture Dataset", file cropdata_updated.csv (16,411 rows)
      https://www.kaggle.com/datasets/chaitanyagopidesi/smart-agriculture-dataset
Download it yourself and pass the path. It is not in this repo because its licence could not be confirmed.

What the labels are ("result" column). Only 0 and 1 are documented: 1 = needs irrigation, 0 = does not.
2 is not documented. In the data it is always the band of about 10 moisture points just above the "needs water" limit,
so it is named BORDERLINE here.

READ THIS BEFORE USING THE MODEL: the rows are not field measurements. Moisture counts up 1, 2, 3 ... while temperature
and humidity move in a fixed pattern, and the label is one moisture limit per crop + stage + soil. Every row below
25 C is labelled "no water", even at 1 % moisture. A high score therefore only means "copied the table well". The app
shows this model as a second opinion and never lets it decide (see docs/dev-reports/MODEL_EVALUATION.md).

Usage (needs scikit-learn, pandas, skl2onnx, onnxruntime):
    python server/training/train_risk_model.py path/to/cropdata_updated.csv
"""
import hashlib
import json
import shutil
import sys
from pathlib import Path

import numpy as np
import onnxruntime as ort
import pandas as pd
from skl2onnx import to_onnx
from sklearn.ensemble import RandomForestClassifier
from sklearn.metrics import accuracy_score, classification_report, confusion_matrix, f1_score
from sklearn.model_selection import LeaveOneGroupOut, StratifiedGroupKFold, StratifiedKFold, cross_val_predict

ROOT = Path(__file__).resolve().parents[2]
SERVER_DIR = ROOT / "server" / "models"
APP_DIR = ROOT / "app" / "src" / "main" / "assets" / "models"
NUMBERS = ["MOI", "temp", "humidity"]
CLASSES = ["NO_WATER_NEEDED", "NEEDS_WATER", "BORDERLINE"]


def new_model():
    return RandomForestClassifier(30, max_depth=14, min_samples_leaf=2, max_features=0.5, random_state=42, n_jobs=-1)


def calibration_error(y, p, bins=10):
    """Expected calibration error: how far "90 % sure" is from being right 90 % of the time."""
    sure, right = p.max(1), p.argmax(1) == y
    bin_of = np.minimum((sure * bins).astype(int), bins - 1)
    return float(sum((bin_of == b).mean() * abs(sure[bin_of == b].mean() - right[bin_of == b].mean())
                     for b in range(bins) if (bin_of == b).any()))


def main(csv_path: str) -> None:
    d = pd.read_csv(csv_path)
    d.columns = ["crop", "soil", "stage", *NUMBERS, "y"]
    rows_in_file = len(d)
    d = d.drop_duplicates().reset_index(drop=True)  # the same row in train and test would be leakage

    crops, soils, stages = (sorted(d[c].unique()) for c in ("crop", "soil", "stage"))
    one_hot = [(d[c] == v).astype("float32") for c, values in (("crop", crops), ("soil", soils), ("stage", stages)) for v in values]
    x = np.column_stack([d[NUMBERS].astype("float32"), *one_hot]).astype("float32")
    y = d["y"].to_numpy()

    checks = {
        "stratified_5_fold": (StratifiedKFold(5, shuffle=True, random_state=42), None),
        # Same moisture/temperature/humidity never on both sides: catches copies of a row under another soil or stage.
        "same_weather_kept_together": (StratifiedGroupKFold(5, shuffle=True, random_state=42), d.groupby(NUMBERS).ngroup()),
        "unseen_crop_stage_soil": (StratifiedGroupKFold(5, shuffle=True, random_state=42), d.groupby(["crop", "soil", "stage"]).ngroup()),
        "unseen_crop": (LeaveOneGroupOut(), d["crop"]),
    }
    metrics = {}
    for name, (folds, groups) in checks.items():
        p = cross_val_predict(new_model(), x, y, cv=folds, groups=groups, method="predict_proba")
        metrics[name] = {
            "accuracy": round(accuracy_score(y, p.argmax(1)), 4),
            "macro_f1": round(f1_score(y, p.argmax(1), average="macro"), 4),
            "calibration_error": round(calibration_error(y, p), 4),
        }
        print(name, metrics[name])
        if name in ("stratified_5_fold", "unseen_crop"):
            print(classification_report(y, p.argmax(1), target_names=CLASSES, digits=3))
            print(confusion_matrix(y, p.argmax(1)))

    model = new_model().fit(x, y)
    exported = to_onnx(model, x[:1], options={"zipmap": False}, target_opset={"": 15, "ai.onnx.ml": 3}).SerializeToString()
    APP_DIR.mkdir(parents=True, exist_ok=True)
    (SERVER_DIR / "risk_model.onnx").write_bytes(exported)

    session = ort.InferenceSession(exported)
    onnx_p = session.run(["probabilities"], {session.get_inputs()[0].name: x})[0]
    worst = float(np.abs(onnx_p - model.predict_proba(x)).max())
    print("ONNX vs scikit-learn, largest difference:", worst, "size", len(exported))
    assert worst < 1e-3

    # Fixed examples with the expected answer. The server test and the app test must both reproduce them.
    pick = np.random.default_rng(7).choice(len(d), 40, replace=False)
    golden = [{
        "crop": d.crop[i], "soil": d.soil[i], "stage": d.stage[i],
        "moisture": float(x[i, 0]), "temperature": float(x[i, 1]), "humidity": round(float(x[i, 2]), 2),
        "probabilities": [round(float(v), 5) for v in onnx_p[i]],
    } for i in pick]
    meta = {
        "version": "irrigation-opinion-v2",
        "sha256": hashlib.sha256(exported).hexdigest(),
        "inputs": "moisture %, temperature C, humidity %, then 1/0 for each crop, soil and stage in the order below",
        "crops": crops, "soils": soils, "stages": stages, "classes": CLASSES,
        "trained_on": {"dataset": "https://www.kaggle.com/datasets/chaitanyagopidesi/smart-agriculture-dataset",
                       "file": "cropdata_updated.csv", "rows_in_file": rows_in_file, "rows_used": len(d),
                       "field_data": False},
        "cross_validation": metrics,
        "golden": golden,
    }
    (SERVER_DIR / "risk_model.json").write_text(json.dumps(meta, indent=1), encoding="utf-8", newline="\n")
    for name in ("risk_model.onnx", "risk_model.json"):
        shutil.copyfile(SERVER_DIR / name, APP_DIR / name)


if __name__ == "__main__":
    main(sys.argv[1])
