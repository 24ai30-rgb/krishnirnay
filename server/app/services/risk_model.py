"""Second-opinion irrigation model: the same ONNX file the phone runs, so both give the same answer.

It is trained on rule-made practice data, not field measurements (server/training/train_risk_model.py), so it only
ever gives an opinion. The app's Decision Engine decides.
"""
import json
from pathlib import Path

import numpy as np
import onnxruntime as ort


class NotCovered(ValueError):
    """The model has never seen this crop, soil or stage, so it has no opinion."""


class AgriculturalRiskModel:
    def __init__(self, model_path: str):
        path = Path(model_path)
        self._meta = json.loads(path.with_suffix(".json").read_text(encoding="utf-8"))
        self._session = ort.InferenceSession(str(path), providers=["CPUExecutionProvider"])
        self._input = self._session.get_inputs()[0].name
        self.model_version = self._meta["version"]

    def predict(self, crop_id: str, soil_type: str, seedling_stage: str, moi: float, temperature: float, humidity: float) -> dict:
        row = [moi, temperature, humidity]
        for kind, value in (("crops", crop_id), ("soils", soil_type), ("stages", seedling_stage)):
            match = [name.lower() == value.strip().lower() for name in self._meta[kind]]
            if not any(match):
                raise NotCovered(f"{value!r} is not one of the {kind} this model knows: {', '.join(self._meta[kind])}")
            row += match
        p = self._session.run(["probabilities"], {self._input: np.array([row], dtype=np.float32)})[0][0]
        best = int(p.argmax())
        return {
            "risk_class": best,
            "meaning": self._meta["classes"][best],
            "confidence": float(p[best]),
            "probabilities": {str(i): float(v) for i, v in enumerate(p)},
            "model_version": self.model_version,
        }
