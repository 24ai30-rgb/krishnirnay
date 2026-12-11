"""Looks at a photo before the disease and pest models do.

Those models can only answer from their own class list: a screenshot came back as
"Tomato late blight" and 77 % of clean leaves as "pest detected". This check says
what is in the photo first. Trained by training/train_photo_gate.py; scores on
held-out photos are in models/photo_gate.json.
"""

import json
from pathlib import Path

import numpy as np
import onnxruntime as ort
from PIL import Image

MODELS = Path(__file__).resolve().parents[2] / "models"
CLASSES = json.loads((MODELS / "photo_gate.json").read_text(encoding="utf-8"))["classes"]
CROPS = CLASSES[: CLASSES.index("other_plant")]

# Cut-offs picked on held-out photos. 0.7 turns away most maps, menus and photo grids
# that 0.5 let through. 0.1 is low on purpose: a caterpillar on its plant can score as
# little as that, while 99 % of plants without an insect stay below it.
MIN_PLANT = 0.7
MIN_PEST = 0.1
# Another crop this certain means the farmer left the wrong crop selected: a tomato leaf
# with late blight came back as "Soybean healthy". Right choices refused: 0 % of lab,
# 4 % of field photos; wrong choices caught: 98 % and 68 %.
MIN_OTHER_CROP = 0.8

_session = ort.InferenceSession(str(MODELS / "photo_gate.onnx"), providers=["CPUExecutionProvider"])


class PhotoRejected(ValueError):
    """The photo cannot be answered honestly. `code` is what the app translates for the farmer.

    `possible`: what it may be, when the model is torn between a few. Never a result."""

    def __init__(self, code: str, message: str, possible: list[str] | None = None):
        super().__init__(message)
        self.code = code
        self.message = message
        self.possible = possible or []

    @property
    def detail(self) -> dict:
        return {"error": self.code, "message": self.message, "possible": self.possible}


def look(image: Image.Image) -> dict[str, float]:
    """Class name -> probability."""
    pixels = np.asarray(image.convert("RGB").resize((224, 224), Image.Resampling.BILINEAR), dtype=np.float32) / 255
    probabilities = _session.run(None, {"image": pixels.transpose(2, 0, 1)[None]})[0][0]
    return {name: float(p) for name, p in zip(CLASSES, probabilities)}


def require_leaf(image: Image.Image, crop: str = "") -> None:
    """`crop` is the farmer's choice, as spelled in CROPS; anything else is not compared."""
    seen = look(image)
    if sum(seen[c] for c in (*CROPS, "other_plant")) >= MIN_PLANT:
        if crop in CROPS and max(seen[c] for c in CROPS if c != crop) >= MIN_OTHER_CROP:
            raise PhotoRejected("unclear", f"This does not look like a {crop} leaf. Check the chosen crop.")
        return
    if seen["pest"] > seen["not_plant"]:
        raise PhotoRejected("looks_like_pest", "This photo shows an insect, not a leaf. Use Pest Detection for it.")
    raise PhotoRejected("not_a_leaf", "No crop leaf found in this photo. Take a clear photo of one leaf.")


def pest_score(image: Image.Image) -> float:
    """How surely an insect is visible; below MIN_PEST it is a plant without one. Raises when the photo shows neither."""
    seen = look(image)
    if seen["not_plant"] >= 0.5:
        raise PhotoRejected("not_a_plant", "No plant or insect found in this photo. Take a clear photo of the insect on the plant.")
    return seen["pest"]
