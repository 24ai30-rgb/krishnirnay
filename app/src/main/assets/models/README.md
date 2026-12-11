# Models that run on the phone (ONNX)

| File | What it does | Made by |
|---|---|---|
| `photo_gate.onnx` | is this a leaf, an insect or neither, and of which crop | `server/training/export_phone_models.py` |
| `disease_v2.onnx` | 23 leaf diseases of apple, corn, pepper, potato, tomato | same |
| `crop_disease_v1.onnx` | soybean (first output) and wheat (second output) | same |
| `pest_v2.onnx` | 10 pests, YOLOv8s | same |
| `risk_model.onnx`, `risk_model.json` | irrigation second opinion | `server/training/train_risk_model.py` |

The photo models are the server's, with the stored weights halved. They are used when no server is reachable
(`core/ml/PhonePhotoCheck.kt`). After a new training run the script again, and change the limits in both places.

The irrigation model is an exact copy of the server's (`core/ml/WaterNeedModel.kt`). It copies a rule-made practice
dataset, not field measurements, so it is shown as a second opinion only and never changes a decision. Details and
scores: `docs/dev-reports/MODEL_EVALUATION.md`.
