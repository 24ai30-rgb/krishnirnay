# Architecture summary

Pipeline: **Sense (ESP32) → ML Models → Facts/Predictions → Decision Engine → Explanation (LLM) → Farmer**.

Two components live in this repo:

- **`/app`** — Android app. Kotlin + Jetpack Compose, MVVM + StateFlow, Hilt DI, package-by-feature. One `FieldStateRepository` is the single source of truth every screen reads from (Mock or Firebase-backed, switchable at runtime) — this is what keeps Dashboard/Alerts/AI Insights risk always in agreement.
- **`/server`** — FastAPI inference backend. Serves crop disease detection (Model 2) and proxies Gemini calls for the chatbot and AI Insights explanation polish. The Gemini API key lives **only** here, never in the app — see `api-contract.md` for why.

- **`/firmware`** — two ESP32 sketches: `krishinirnay_irrigation` (soil sensor + small pump on the farm's own Wi-Fi or the phone's hotspot; the app talks to it directly, `/server` is optional) and `esp32_pump` (farm pump over the internet, talks to the Firebase Realtime Database; contract in `firebase-schema.md`).

## Key architectural decisions

- **Mock vs Live mode**: both are implementations of the same `FieldStateRepository` interface, switched at runtime via a `flatMapLatest` on the selected mode — never a DI graph rebuild or Activity restart.
- **Decision Engine is pure Kotlin**: no Android, Firebase, or network imports. It's the one piece of "AI" that must work with zero connectivity, and it's the easiest thing in the app to unit-test exhaustively.
- **LLM calls are always server-proxied**: neither the Gemini key nor any cloud AI credential is ever bundled into the APK. The app calls its own FastAPI server; the server calls Gemini.
- **On-device ML (Model 1, irrigation risk)** runs via ONNX Runtime Mobile, bundled as an asset. **Photo models (leaf check, disease, pest)** run in `/server` when it is reachable and on the phone (`core/ml/PhonePhotoCheck.kt`) when it is not. The phone files are made by `server/training/export_phone_models.py`: same weights at half size, same rules and limits. `core/network/WithoutServer.kt` is the one place that switches, also for weather (`OpenMeteoDirect`).
- **Offline-first**: DataStore is the single authority for "last known state" shown to the UI; Firebase Realtime Database's own disk persistence is treated purely as a transport optimization, never read directly by ViewModels.

## Where to look for more detail

The full architecture plan (data models, per-screen navigation, DI wiring, threat/loophole notes, UI design tokens, and the build order this repo is being built against) lives in the project's planning history. This file will grow into the canonical reference as pieces land; for now it's a summary, not a duplicate.
