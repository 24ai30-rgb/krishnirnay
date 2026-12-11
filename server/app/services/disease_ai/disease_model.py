from pathlib import Path
from threading import Lock

import numpy as np
import onnxruntime as ort
from ai_edge_litert.interpreter import Interpreter
from PIL import Image

from app.services.photo_gate import PhotoRejected, require_leaf


# ============================================================
# MODEL PATH
# ============================================================
# MobileNetV3 trained on lab AND field photos (training/train_field_disease.py).
# The first model (disease_model_finetuned_best.keras) had seen lab photos only:
# on real field leaves 37 % of the diseases it named were right, with this one 86 %.
# The .keras file stays because the soybean and wheat heads are trained from it.

BASE_DIR = Path(__file__).resolve().parent

MODEL_PATH = BASE_DIR / "disease_model_v2.onnx"


# ============================================================
# CLASS NAMES
# ============================================================

CLASS_NAMES = [
    "Apple_apple_scab",
    "Apple_black_rot",
    "Apple_cedar_apple_rust",
    "Apple_healthy",

    "Corn_cercospora_leaf_spot_gray_leaf_spot",
    "Corn_common_rust",
    "Corn_healthy",
    "Corn_northern_leaf_blight",

    "Pepper_bacterial_spot",
    "Pepper_healthy",

    "Potato_early_blight",
    "Potato_healthy",
    "Potato_late_blight",

    "Tomato_bacterial_spot",
    "Tomato_early_blight",
    "Tomato_healthy",
    "Tomato_late_blight",
    "Tomato_leaf_mold",
    "Tomato_septoria_leaf_spot",
    "Tomato_spider_mites_two-spotted_spider_mite",
    "Tomato_target_spot",
    "Tomato_tomato_mosaic_virus",
    "Tomato_tomato_yellow_leaf_curl_virus",
]


# ============================================================
# LOAD MODEL
# ============================================================

print("Loading KrishiNirnay Disease Model...")

_session = ort.InferenceSession(str(MODEL_PATH), providers=["CPUExecutionProvider"])


def _run_general(image: np.ndarray) -> np.ndarray:
    return _session.run(None, {"image": image.transpose(0, 3, 1, 2)})[0][0]

print("[OK] Disease model loaded successfully.")


# ============================================================
# CROP-SPECIFIC MODELS
# ============================================================
# The 23-class model has never seen these crops, so a photo of them would always
# get a wrong apple/tomato/... answer. Each crop model reuses the first 23-class
# model's frozen leaf backbone with its own head — see
# training/train_crop_disease.py and <crop>_disease_model.json (test accuracy).

# crop -> spellings farmers type (crop is free text from onboarding), class names.
CROP_MODELS = {
    "soybean": (
        {"soybean", "soyabean", "soya", "सोयाबीन"},
        ["Soybean_bacterial_blight", "Soybean_frogeye_leaf_spot", "Soybean_healthy", "Soybean_rust"],
    ),
    "wheat": (
        {"wheat", "gehu", "gehun", "gahu", "गेहूं", "गेहूँ", "गेहू", "गहू"},
        ["Wheat_healthy", "Wheat_septoria", "Wheat_stripe_rust"],
    ),
}



def _load_tflite(path: Path):
    interpreter = Interpreter(model_path=str(path))
    interpreter.allocate_tensors()
    input_index = interpreter.get_input_details()[0]["index"]
    output_index = interpreter.get_output_details()[0]["index"]

    lock = Lock()  # an interpreter holds one photo at a time; requests run in worker threads

    def run(image: np.ndarray) -> np.ndarray:
        with lock:
            interpreter.set_tensor(input_index, image)
            interpreter.invoke()
            return interpreter.get_tensor(output_index)[0]

    return run


_run_crop = {}
for _crop in CROP_MODELS:
    _run_crop[_crop] = _load_tflite(BASE_DIR / f"{_crop}_disease_model.tflite")
    print(f"[OK] {_crop} disease model loaded successfully.")


def _model_for(crop: str | None):
    """(crop in English, model, class names, model version) to use for a photo of `crop`."""
    typed = (crop or "").lower().replace(" ", "")
    for name, (spellings, class_names) in CROP_MODELS.items():
        if typed in spellings:
            return name, _run_crop[name], class_names, f"{name}-disease-v1"
    return typed, _run_general, CLASS_NAMES, "disease-v2"


# ============================================================
# IMAGE PREPROCESSING
# ============================================================

IMG_SIZE = (224, 224)


# Below this the model is guessing: say so instead of naming a disease. On held-out
# field leaves 86 % of the answers above 70 are right, 81 % of those above 50.
MIN_CONFIDENCE = 70.0
# Unsure about one, but these few together reach MIN_CONFIDENCE: on held-out field photos the right one was
# among them in 93 % of the cases (docs/dev-reports/MODEL_EVALUATION.md). Shown as "may be", never recorded.
MAX_POSSIBLE = 3


def preprocess_image(photo, crop: str = ""):
    """`photo`: a path or an open binary file."""
    image = Image.open(photo).convert("RGB")
    require_leaf(image, crop)

    image = image.resize(IMG_SIZE)

    image_array = np.array(
        image,
        dtype=np.float32,
    )

    image_array = image_array / 255.0

    image_array = np.expand_dims(
        image_array,
        axis=0,
    )

    return image_array


# ============================================================
# DISEASE PREDICTION
# ============================================================

def predict_disease(photo, crop: str | None = None):

    typed = crop
    crop, run, class_names, model_version = _model_for(crop)

    # The farmer said which crop this is, so only that crop's classes may answer.
    allowed = [i for i, name in enumerate(class_names) if name.lower().startswith(crop + "_")]
    if crop and not allowed:
        raise PhotoRejected("crop_not_covered", f"No disease model covers {typed} yet.")

    image = preprocess_image(photo, crop)
    probabilities = run(image)

    # Confidence stays the model's raw one: if the leaf looks like another crop it
    # comes out low, and the app asks for a better photo.
    ranked = sorted(allowed or range(len(class_names)), key=lambda i: -probabilities[i])

    predicted_index = ranked[0]

    confidence = float(
        probabilities[predicted_index] * 100
    )

    if confidence < MIN_CONFIDENCE:
        for n in range(2, min(MAX_POSSIBLE, len(ranked) - 1) + 1):  # naming every class the crop has says nothing
            if sum(probabilities[i] for i in ranked[:n]) * 100 >= MIN_CONFIDENCE:
                raise PhotoRejected("close_call", "Not sure which of these it is.", [class_names[i] for i in ranked[:n]])
        raise PhotoRejected("unclear", "Not sure about this leaf. Check the chosen crop, or take a closer, sharper photo.")

    predicted_class = class_names[
        predicted_index
    ]

    # --------------------------------------------------------
    # Split crop and disease
    # --------------------------------------------------------

    parts = predicted_class.split("_", 1)

    if len(parts) == 2:
        crop = parts[0]
        disease = parts[1]
    else:
        crop = "Unknown"
        disease = predicted_class

    # --------------------------------------------------------
    # Status
    # --------------------------------------------------------

    if disease.lower() == "healthy":
        status = "HEALTHY"
    else:
        status = "DISEASE DETECTED"

    # --------------------------------------------------------
    # Top 3 predictions
    # --------------------------------------------------------

    top_indices = ranked[:3]

    top_predictions = []

    for index in top_indices:
        top_predictions.append(
            {
                "class": class_names[index],
                "confidence": round(
                    float(
                        probabilities[index] * 100
                    ),
                    2,
                ),
            }
        )

    # --------------------------------------------------------
    # Final response
    # --------------------------------------------------------

    return {
        "crop": crop,
        "prediction": disease,
        "confidence": round(
            confidence,
            2,
        ),
        "status": status,
        "top_predictions": top_predictions,
        "model_version": model_version,
    }