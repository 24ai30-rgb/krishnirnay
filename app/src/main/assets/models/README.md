# Irrigation second-opinion model (ONNX)

`risk_model.onnx` and `risk_model.json` are exact copies of the two files in `server/models`, written by
`server/training/train_risk_model.py`. The phone runs them without internet (`core/ml/WaterNeedModel.kt`).

The model copies a rule-made practice dataset, not field measurements, so it is shown as a second opinion only and
never changes a decision. Details and scores: `docs/dev-reports/MODEL_EVALUATION.md`.
