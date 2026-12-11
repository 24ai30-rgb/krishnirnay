"""Retrains the pest detector (YOLOv8, 10-class IP102 subset) and exports ONNX.

The served model (models/best.pt / best.onnx) is replaced only if the new one
scores a higher mAP50-95 on the dataset's held-out *test* split, so a worse
training run can never ship. Metrics for both are written to
models/pest_model.json.

Names: the photo labels count IP102's classes from 0, its classes.txt counts from 1. Mixing them
up once showed farmers the wrong pest. The right names, in order, are CLASS_NAMES in
app/services/pest_model.py; use the same ones in data.yaml.

Usage (needs ultralytics + a CUDA build of torch for reasonable speed):
    python training/train_pest.py <data.yaml> <runs_dir> [base_model=yolov8s.pt] [epochs=100]
"""

import json
import shutil
import sys
from pathlib import Path

import torch
from ultralytics import YOLO

MODELS = Path(__file__).resolve().parents[1] / "models"


def test_metrics(weights: Path, data: str, runs: str, name: str) -> dict:
    result = YOLO(weights).val(data=data, split="test", imgsz=640, batch=8, project=runs, name=name, plots=False, verbose=False)
    per_class = {result.names[int(c)]: round(float(ap), 4) for c, ap in zip(result.box.ap_class_index, result.box.ap50)}
    return {
        "test_mAP50": round(float(result.box.map50), 4),
        "test_mAP50_95": round(float(result.box.map), 4),
        "test_precision": round(float(result.box.mp), 4),
        "test_recall": round(float(result.box.mr), 4),
        "test_mAP50_per_class": per_class,
    }


def main(data: str, runs: str, base_model: str = "yolov8s.pt", epochs: int = 100) -> None:
    # Safe to re-run after a crash: an interrupted run resumes from its last epoch,
    # a finished one (ultralytics saves epoch = -1) goes straight to evaluation.
    # Delete <runs>/pest_train to start over.
    last = Path(runs) / "pest_train" / "weights" / "last.pt"
    last_epoch = torch.load(last, map_location="cpu", weights_only=False)["epoch"] if last.exists() else None
    if last_epoch is None:
        YOLO(base_model).train(
            data=data, epochs=epochs, patience=25, imgsz=640, batch=-1,  # -1: largest batch that fits the GPU
            workers=2,  # each Windows worker reserves ~1 GB for torch's CUDA DLLs; 8 ran out of page file
            project=runs, name="pest_train", exist_ok=True, seed=42, plots=False,
        )
    elif last_epoch >= 0:
        print(f"Resuming interrupted training after epoch {last_epoch + 1}", flush=True)
        YOLO(last).train(resume=True, workers=2)
    new_weights = Path(runs) / "pest_train" / "weights" / "best.pt"

    current = test_metrics(MODELS / "best.pt", data, runs, "test_current")
    new = test_metrics(new_weights, data, runs, "test_new")
    print("current:", current)
    print("new:    ", new)

    if new["test_mAP50_95"] <= current["test_mAP50_95"]:
        print("New model is not better on the test split; models/ left unchanged.")
        return

    onnx_path = Path(YOLO(new_weights).export(format="onnx", imgsz=640, simplify=True))
    shutil.copy(new_weights, MODELS / "best.pt")
    shutil.copy(onnx_path, MODELS / "best.onnx")
    (MODELS / "pest_model.json").write_text(json.dumps({
        "base_model": base_model,
        "epochs_requested": epochs,
        "dataset": "IP102 10-class subset (aphids ... army worm), YOLO format",
        "new": new,
        "replaced_model": current,
    }, indent=2))
    print(f"Replaced models/best.pt and models/best.onnx (test mAP50-95 {current['test_mAP50_95']} -> {new['test_mAP50_95']}).")


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2], *(sys.argv[3:4]), *(int(a) for a in sys.argv[4:5]))
