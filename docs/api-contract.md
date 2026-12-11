# FastAPI server — API contract

Base URL: the deployed Render/Railway URL (or `http://localhost:8000` in dev). Every endpoint except `/health` requires an `X-API-Key` header matching the server's configured `API_KEY`.

**The API key is not a real secret.** It ships inside the APK, where anyone with a decompiler can read it. It only keeps passers-by away from a free-tier server. So nothing behind it may reveal a farmer's data or change anything that matters. A farmer's own data is protected by Firebase Auth and the Firestore rules instead. A leaked key is replaced by changing `API_KEY` on the server and building the app again.

## Errors and limits

Every refusal and every error has the same shape. `error` is a fixed code for the app, `message` is plain English:

```json
{ "detail": { "error": "too_many_requests", "message": "Too many requests. Try again in 12 seconds." } }
```

| HTTP | `error` | When |
|---|---|---|
| 400 | `bad_request`, `empty_file`, `unreadable_photo` | The request or the photo can't be read |
| 401 | `unauthorized` | Missing or wrong `X-API-Key` |
| 413 | `file_too_large` | Photo above 5 MB or with too many pixels (whole body above 6 MB) |
| 415 | `wrong_file_type` | Not an image |
| 422 | `invalid_request`, `not_a_leaf`, `looks_like_pest`, `unclear`, `not_a_plant` | Wrong fields, or a photo that gets no answer |
| 429 | `too_many_requests` | More than 240 light or 20 heavy (photo, chat) requests a minute from one address. `Retry-After` says how many seconds to wait |
| 500 | `server_error` | A bug. Details are only in the server log |
| 503 | `unavailable`, `weather_unavailable`, `market_unavailable`, `esp32_offline` | A data source is missing its key or does not answer |
| 504 | `timeout` | No answer within 60 s |

The limits are in `server/app/config.py` (`requests_per_minute`, `heavy_requests_per_minute`, `request_timeout_seconds`).

## Why the server exists, not just the app

Two things must never be embedded in the Android APK, because any string in an APK is trivially extractable (`apktool`/`strings`):

1. **The Gemini API key** — a leaked key is a direct billing-abuse/quota-exhaustion risk. Both the Chatbot and the AI Insights "explanation polish" layer call `POST /v1/chat` on this server instead of Gemini directly.
2. **The trained disease-detection model's inference cost** — running it server-side also means the app doesn't need to bundle a large model file for something that requires network access anyway (a photo upload).

## Endpoints

### `GET /health`
No auth required.

```json
{ "status": "ok", "models_loaded": ["disease-v2", "soybean-disease-v1", "wheat-disease-v1", "irrigation-opinion-v2"] }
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

A file that is not a readable photo gets `400`, `413` or `415` (see *Errors and limits*).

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
  "top_detection": { "class_id": 9, "class_name": "army_worm", "confidence": 0.91, "bounding_box": { "x1": 40.0, "y1": 52.5, "x2": 210.0, "y2": 180.0 } },
  "detections": [ "..." ]
}
```

A plant without a visible insect returns `"detected": false` and an empty list. A photo of neither a plant nor an insect returns `422` with `"error": "not_a_plant"`.

### `POST /v1/predict/risk-fusion`
`application/json`: `crop_ID`, `soil_type`, `Seedling_Stage`, `MOI` (soil moisture), `temp`, `humidity`. Field types are in `server/app/schemas/risk.py`.

`risk_class` is **not** a low/medium/high scale: `0` = no water needed, `1` = needs water, `2` = borderline. `meaning` says the same in words, and `probabilities` has one value per class. The app shows this only as a labelled second opinion. The Decision Engine does not use it.

### `GET /v1/weather`
Query: `state`, and optionally `district`, or `latitude` + `longitude`. Besides the current weather it returns `daily`, `next_hours` (wind, humidity, rain chance and storm per hour, for the spray window and storm warning) and `recent_days` (what really fell, for the no-sensor water estimate). `source` names who measured or forecast it.

### `GET /v1/market`
Query: `crop`, `state`, `district`. `markets` lists the mandis with `distance_km`: a straight line between the two district centres, `null` when a place is unknown, never a road distance. `history` holds the real prices this server has stored (up to 35 days, oldest first), so it is short until the server has run for a while. `trend` stays `UNKNOWN` until there is enough history.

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

### `POST /v1/ivr/*`
A provider-neutral phone-call flow (`incoming-call`, `language`, `question`, `end-call`, `status`). **No phone provider is connected, so no call works.** The app shows it as "coming soon" and offers the government helpline 155261 instead.

### Irrigation pump (ESP32 relay control)

The ESP32 runs every irrigation and safety rule. The app talks to it **directly** when both are on the same Wi-Fi (or the ESP32 is on the phone's hotspot), and through the server otherwise. The server only relays at most one command and records what the ESP32 reports. See `firmware/krishinirnay_irrigation/README.md` and `server/app/routers/irrigation.py`.

| Endpoint | Caller | Auth | Purpose |
|---|---|---|---|
| `POST /api/irrigation/device/status` | ESP32, every ~1 s | none (LAN device, like `/api/sensor-data`) | Status JSON in; reply is `text/plain` `key=value` lines: empty, or `cmd_id`, `action` and its fields |
| `GET /v1/irrigation` | app, every 1.5 s | `X-API-Key` | `{device, command, last_pump_on_at, events}`. `device.online` is false after 5 s without a report. `device.soil_status` is `DRY` / `NEEDS WATER` / `MOIST` from the ESP32's own thresholds |
| `POST /v1/irrigation/commands` | app | `X-API-Key` | `{"action": "pump_on" \| "pump_off" \| "stop" \| "set_mode" \| "set_config" \| "calibrate_dry" \| "calibrate_wet", ...}` |

Directly from the ESP32 (port 80), with the same paths and the same JSON: `GET /api/latest-sensor`, `GET /v1/irrigation`, `POST /v1/irrigation/commands`. A command is answered with its final state (`acked` or `rejected`) at once. Any other path answers `503 needs_server`. The `X-API-Key` header must be present, which keeps web pages out; its value is not checked, so the Wi-Fi password is the real lock.

Finding each other, UDP broadcast on port 4210:

| Question | Who answers |
|---|---|
| `KRISHINIRNAY_DEVICE?` | the ESP32: `KRISHINIRNAY_DEVICE:<ip>:80` |
| `KRISHINIRNAY_DISCOVER` | the server: `KRISHINIRNAY_SERVER:<ip>:8000`. Without a server the ESP32 answers `KRISHINIRNAY_SERVER:<ip>:80` for older apps; the current app ignores port 80 here |

Responses to `POST /v1/irrigation/commands`:
- `202` with `{id, action, state: "pending"}`. `state` later becomes `acked`, `rejected` (with the ESP32's `result`), or `expired`.
- `503 esp32_offline` when the ESP32 hasn't reported for 5 s. The command is **not** queued.
- `422` for invalid settings: `set_config` needs all four fields, and `dry_threshold` must be lower than `target_threshold`.

Delivery rules:
- A pending command is dropped after 10 s, or if the ESP32 restarts after it was created. It is never delivered late.
- The newest command replaces an unconfirmed older one.

## Versioning

All endpoints are under `/v1/`. A breaking change bumps to `/v2/`; the app pins its `NetworkModule` base URL to one version at a time.
