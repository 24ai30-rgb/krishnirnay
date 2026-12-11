# FastAPI server — API contract

Base URL: the deployed Render/Railway URL (or `http://localhost:8000` in dev). Every endpoint except `/health` requires an `X-API-Key` header matching the server's configured `API_KEY` — this is a floor against random internet traffic hitting a free-tier deployment, not real per-user auth (the app itself is what's protected by Firebase Auth).

## Why the server exists, not just the app

Two things must never be embedded in the Android APK, because any string in an APK is trivially extractable (`apktool`/`strings`):

1. **The Gemini API key** — a leaked key is a direct billing-abuse/quota-exhaustion risk. Both the Chatbot and the AI Insights "explanation polish" layer call `POST /v1/chat` on this server instead of Gemini directly.
2. **The trained disease-detection model's inference cost** — running it server-side also means the app doesn't need to bundle a large model file for something that requires network access anyway (a photo upload).

## Endpoints

### `GET /health`
No auth required.

```json
{ "status": "ok", "models_loaded": ["disease-v2", "soybean-disease-v1", "wheat-disease-v1", "agricultural-risk-v1"] }
```

### `POST /v1/predict/disease`
`multipart/form-data`, field name `image`, plus an optional text field `crop` (the crop in the photo, chosen on the scan screen). Server rejects anything above **5MB** with `413`. Client (`CropHealthViewModel`) downscales to ~1024px long edge / JPEG quality ~80 before upload — see architecture notes on the rural-bandwidth loophole.

`crop` picks the model: `Soybean` (also `soyabean`, `soya`, `सोयाबीन`, any case/spacing) goes to the 4-class soybean model (`soybean-disease-v1`); `Wheat` (also `gehu`, `gehun`, `गेहूं`, `गहू`) goes to the 3-class wheat model (`wheat-disease-v1`); anything else, or no `crop`, goes to the 23-class model (`disease-v2`). When `crop` is one of that model's crops (`Apple`, `Corn`, `Pepper`, `Potato`, `Tomato`), only that crop's classes can be returned; `confidence` stays the model's raw value, so a leaf of another crop comes back low.

Success — `200`:
```json
{
  "crop": "Soybean",
  "prediction": "rust",
  "confidence": 99.93,
  "status": "DISEASE DETECTED",
  "top_predictions": [
    { "class": "Soybean_rust", "confidence": 99.93 },
    { "class": "Soybean_bacterial_blight", "confidence": 0.06 },
    { "class": "Soybean_frogeye_leaf_spot", "confidence": 0.01 }
  ],
  "model_version": "soybean-disease-v1"
}
```

`confidence` is a percentage (0–100). `status` is `HEALTHY` or `DISEASE DETECTED`.

Failure — `4xx`:
```json
{ "error": "invalid_image", "message": "Could not decode the uploaded file as an image." }
```

Photo turned away — `422`. The server looks at the photo first (`photo_gate.onnx`) and never names a disease for something that is not a leaf:
```json
{ "detail": { "error": "not_a_leaf", "message": "No crop leaf found in this photo. Take a clear photo of one leaf." } }
```

| `error` | Meaning |
|---|---|
| `not_a_leaf` | Screenshot, person, room, dark photo, ... |
| `looks_like_pest` | An insect photo: it belongs in Pest Detection |
| `unclear` | A leaf, but it clearly looks like another crop than `crop`, or the best answer is below 70 % |

The app shows its own translated text for each code (`PhotoRejection.kt`) and does not store anything for a rejected photo.

### `POST /v1/predict/pest`
`multipart/form-data`, field name `file`, same 5 MB limit.

Success — `200`. `detections` is sorted by confidence (0–1), boxes are in pixels of the uploaded photo:
```json
{
  "success": true,
  "message": "Pest detection completed.",
  "model": "YOLOv8",
  "model_version": "pest-v2",
  "detected": true,
  "count": 1,
  "top_detection": { "class_id": 9, "class_name": "corn_borer", "confidence": 0.91, "bounding_box": { "x1": 40.0, "y1": 52.5, "x2": 210.0, "y2": 180.0 } },
  "detections": [ "..." ]
}
```

A plant without a visible insect returns `"detected": false` and an empty list. A photo of neither a plant nor an insect returns `422` with `"error": "not_a_plant"`.

### `POST /v1/predict/risk-fusion`
`application/json`: `crop_ID`, `soil_type`, `Seedling_Stage`, `MOI` (soil moisture), `temp`, `humidity`. Returns the risk class with its class probabilities; field types are in `server/app/schemas/risk.py`.

### `POST /v1/chat`
`application/json`. Used by both the Chatbot screen and AI Insights' "explanation polish" layer (`mode: "explain"` vs `mode: "chat"`).

Request:
```json
{
  "mode": "chat",
  "message": "Should I irrigate today?",
  "context": {
    "overallRisk": "LOW",
    "waterStressRisk": "LOW",
    "heatRisk": "LOW",
    "cropHealthRisk": "UNKNOWN",
    "reasons": ["Soil moisture at 58%, above the 20% stress threshold", "..."],
    "sensors": { "soilMoisturePct": 58.0, "temperatureC": 27.0, "humidityPct": 64.0 }
  }
}
```

Response — `200`:
```json
{ "reply": "Soil moisture is at 58%, within a healthy range. No irrigation needed today." }
```

The server prepends `context` to the prompt before calling Gemini — Gemini itself never touches Firebase or any app-internal system directly.

### Irrigation pump (ESP32 relay control)

The ESP32 runs every irrigation and safety rule. The server only relays at most one command and records what the ESP32 reports. See `firmware/krishinirnay_irrigation/README.md` and `server/app/routers/irrigation.py`.

| Endpoint | Caller | Auth | Purpose |
|---|---|---|---|
| `POST /api/irrigation/device/status` | ESP32, every ~1 s | none (LAN device, like `/api/sensor-data`) | Status JSON in; reply is `text/plain` `key=value` lines: empty, or `cmd_id`, `action` and its fields |
| `GET /v1/irrigation` | app, every 1.5 s | `X-API-Key` | `{device, command, last_pump_on_at, events}`. `device.online` is false after 5 s without a report. `device.soil_status` is `DRY` / `NEEDS WATER` / `MOIST` from the ESP32's own thresholds |
| `POST /v1/irrigation/commands` | app | `X-API-Key` | `{"action": "pump_on" \| "pump_off" \| "stop" \| "set_mode" \| "set_config" \| "calibrate_dry" \| "calibrate_wet", ...}` |

Responses to `POST /v1/irrigation/commands`:
- `202` with `{id, action, state: "pending"}`. `state` later becomes `acked`, `rejected` (with the ESP32's `result`), or `expired`.
- `503 esp32_offline` when the ESP32 hasn't reported for 5 s. The command is **not** queued.
- `422` for invalid settings: `set_config` needs all four fields, and `dry_threshold` must be lower than `target_threshold`.

Delivery rules:
- A pending command is dropped after 10 s, or if the ESP32 restarts after it was created. It is never delivered late.
- The newest command replaces an unconfirmed older one.

## Versioning

All endpoints are under `/v1/`. A breaking change bumps to `/v2/`; the app pins its `NetworkModule` base URL to one version at a time.
