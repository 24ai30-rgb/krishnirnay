# KrishiNirnay — Data-Driven Field Decisions for Small Farmers

> **Nexathon II · Project Competition · Domain: _Farming the Future_**
> Department of CSE (Data Science), AIKTC, New Panvel — 9th October

KrishiNirnay ("farm decision") is an Android app with a Python ML backend. It turns soil-sensor readings, weather, mandi prices and photos of a crop into **one clear daily decision** for a farmer: irrigate or not, what the risk is, and why. The answer is shown in English, Hindi or Marathi, and can be spoken aloud.

---

## 1. Problem Statement

Small and marginal farmers in India make daily decisions about irrigation, pest control and when to sell with almost no data:

- **Irrigation is guesswork.** Over-watering wastes water and electricity. Under-watering stresses the crop. Neither is visible until the damage shows.
- **Disease and pests are spotted late.** By the time a farmer recognises a leaf disease or pest, yield is already lost, and expert advice is far away.
- **The information that does exist is scattered and hard to read.** Weather apps, mandi price portals and government scheme lists are separate, mostly in English, and none of them tells the farmer *what to do today*.

**Goal:** fuse these data sources into one explainable recommendation that a farmer with a basic smartphone, a poor connection and limited English can actually act on.

## 2. Solution Overview

```
 Sense            Predict                 Decide                 Explain             Act
┌────────┐   ┌──────────────────┐   ┌────────────────┐   ┌──────────────────┐   ┌─────────┐
│ ESP32  │   │ Risk model (RF)  │   │ Deterministic  │   │ Local LLM        │   │ Farmer  │
│ soil / │──▶│ Disease CNN      │──▶│ Decision Engine│──▶│ (explains only,  │──▶│ text +  │
│ temp / │   │ Pest YOLOv8      │   │ + rules        │   │  never decides)  │   │ voice   │
│ humid. │   │ Weather, Mandi   │   └────────────────┘   └──────────────────┘   └────┬────┘
└────────┘   └──────────────────┘                                                    │
                                     Farmer feedback (“Did you follow it? Result?”) ◀─┘
```

**Key design choice:** the agricultural decision always comes from a **deterministic, testable Decision Engine**, never from an LLM. ML models produce *facts and predictions*; the engine combines them with agronomic thresholds into a decision with explicit reasons; the LLM is only allowed to *explain* that decision in plain language. A farmer always gets the same answer for the same field state, and every recommendation can be traced to a reason.

### Features

| Area | What the farmer gets |
|---|---|
| **Dashboard** | Today's decision, risk level, the reasons behind it, a fertilizer hint and today's mandi price |
| **Live monitoring** | Soil moisture, temperature and humidity from an ESP32, straight to the phone: give the board power, keep the phone's hotspot on, and the app finds it by itself. No laptop needed. Shows "—" / *No reading yet* instead of fake numbers, plus a full **Mock/Simulation mode** for demos without hardware |
| **Pump control** | Manual and Automatic pump modes, emergency stop, max-runtime cutoff, dry-run protection and an event log. See [firmware/krishinirnay_irrigation/README.md](firmware/krishinirnay_irrigation/README.md) |
| **Crop health** | Leaf photo → disease class + confidence. 23 classes across apple, corn, pepper, potato and tomato, plus dedicated **soybean** (bacterial blight, frogeye leaf spot, rust, healthy) and **wheat** (stripe/yellow rust, septoria, healthy) models. The farmer picks the crop in the photo (it starts on their own crop), and only that crop's diseases can be the answer. A photo that is not a leaf, or is clearly another crop, gets no disease name |
| **Pest detection** | Photo → detected pests with bounding boxes (10 pest classes, YOLOv8s). Clean plants get "no pest", and photos of anything else are turned away |
| **Weather** | Forecast and rain outlook that feeds into the irrigation decision |
| **Market** | Live mandi (APMC) prices for the farmer's crop and district |
| **Govt. schemes** | Schemes the farmer is actually eligible for, matched deterministically on state, crop and land size |
| **AI assistant** | Chat and voice Q&A in EN / HI / MR, grounded in the farmer's own field data, with an on-device LLM option for offline use |
| **Advisory / What-if / Analytics** | Crop advisory, "what if I delay irrigation?" simulation, sensor history charts |
| **Feedback loop** | "Did you follow this? What happened?" — stored for evaluation and never silently changes the rules |
| **IVR (architecture)** | Webhook call flow for keypad phones, provider-agnostic (no telephony account is connected yet) |

## 3. Methodology

1. **Data acquisition**
   - On-field sensor (ESP32 → backend over Wi-Fi): capacitive soil moisture. Temperature and humidity are not measured on the field; the app shows them as *not measured* and never invents them.
   - Weather forecast from WeatherAPI.com.
   - Mandi prices from the data.gov.in Agmarknet dataset *"Current Daily Price of Various Commodities from Various Markets (Mandi)"*.
   - Farmer profile: location, crop, soil type, land size, irrigation method.
2. **Prediction models** (served by the FastAPI backend)
   - **Agricultural risk model:** a scikit-learn classifier on `crop_ID`, `soil_type`, `Seedling_Stage`, `MOI` (soil moisture), `temp` and `humidity`. It returns a risk class with class probabilities.
   - **Leaf-disease model:** a MobileNetV3 (224×224 input, 23 classes) trained on lab **and** field photos ([server/training/train_field_disease.py](server/training/train_field_disease.py)) and served with onnxruntime. Our first model was a Keras CNN trained on lab photos only: good in the lab, poor in a real field. Below 70 % confidence the server says it is not sure instead of naming a disease. The 70 % was chosen on these same held-out photos:

     | Held-out photos, through the whole server | Named disease is right: first model | Now | "Not sure" now |
     |---|---|---|---|
     | 1,500 lab leaves (PlantVillage) | 91.9 % | **99.2 %** | 5 % |
     | 434 field leaves (PlantDoc) | 37.4 % | **85.8 %** | 50 % |
     | 89 photos by Indian farmers (a source never used to train this model) | 3 of 10 | 5 of 12 | 85 % |
   - **Soybean disease model:** the same frozen MobileNetV2 backbone with a new 4-class head ([server/training/train_crop_disease.py](server/training/train_crop_disease.py)). It uses the first Keras model's backbone and scores **94.5 %** on 272 held-out test photos (per class: blight 92.6 %, frogeye 95.6 %, healthy 98.5 %, rust 91.2 %). The server uses it when the crop chosen on the scan screen is soybean.
   - **Wheat disease model:** same approach, 3 classes (healthy, septoria, stripe rust). **91.8 %** on 61 held-out photos (healthy 86.7 %, septoria 100 %, stripe rust 90.3 %). The test set is small, so treat this as a rough figure; the dataset's own paper reports 90 % with MobileNet.
   - **Pest detector:** YOLOv8s (10 classes), exported to ONNX and run with onnxruntime, with our own YOLOv8 decode and NMS. Retrained with [server/training/train_pest.py](server/training/train_pest.py) (84 epochs, early stopping), which replaces the served model only if it beats it on the held-out test split. On 452 test images: mAP50 **0.796** (was 0.785 with the first YOLOv8n), precision **0.83** (was 0.71), recall 0.72 (was 0.73). Through the server's own pipeline, the top detected pest is correct on **88.7 %** of the 452 test photos (was 84.7 %), and photos with nothing detected fell from 8 to 3. About 90 ms per photo on a laptop CPU. On 60 test photos our decode gives the same pest list as Ultralytics on 56; the other 4 differ only by one low-confidence box at the threshold.
   - **Photo check:** the disease and pest models can only choose from their own class list, so a screenshot used to come back as "Tomato late blight" and most clean leaves as "pest detected". A small MobileNetV3 ([server/training/train_photo_gate.py](server/training/train_photo_gate.py)) now looks first and says whether the photo shows one of our crops, another plant, an insect or none of these. The cut-offs were chosen on the same held-out photos, so treat the figures as slightly optimistic:

     | Held-out photos, through the whole server | Before | Now |
     |---|---|---|
     | 1,200 everyday photos and app screenshots: gets a disease name | not measured | 0 to 3, depending on the chosen crop |
     | 1,200 everyday photos and app screenshots: "pest detected" | not measured | 3 |
     | 34 screenshots of this app, scanned as tomato: gets a disease name | 33 | 0 |
     | Clean lab leaves: "pest detected" | 115 of 150 | 0 of 300 |
     | Field plants without a diagnosed insect: "pest detected" | not measured | 4 of 973 |
     | 452 pest photos: top pest correct | 88.7 % | 88.5 % |

     It also notices a wrongly chosen crop: 98 % of the time on lab photos and 68 % on field photos. It wrongly questions a right choice on 0 % of lab and 4–7 % of field photos.
3. **Decision Engine** (pure Kotlin, on device): combines sensor readings, model outputs and the rain outlook using explicit agronomic thresholds into a `DecisionOutput` (action + risk level + reasons). Fully unit-tested.
4. **Explanation layer:** a local LLM through Ollama (`gemma3:4b` by default; one model per language can be set in `server/.env`), or Gemma 3 1B on the device. It rewrites the `DecisionOutput` in the farmer's language and cannot override it. Cloud Gemini is an opt-in fallback that is off by default.
5. **Offline-first delivery:** a phone and an ESP32 are enough. Sensors and pump talk to the phone directly, the decision is made on the phone, and leaf and pest photos are checked on the phone with the same models when no server is reachable (240 of 240 held-out photos got the same answer). Weather then comes straight from Open-Meteo. Mandi prices and the chat still need the server. The last known field, weather and market state is cached on the device (DataStore). Every screen shows whether its data is *Live*, *Cached* or *Unavailable*, and never invents a value.
6. **Evaluation:** automated tests on both sides, plus farmer feedback on decisions that were actually followed.

## 4. Technology Stack

| Layer | Technologies |
|---|---|
| Android app | Kotlin 2.2, Jetpack Compose (Material 3), MVVM + StateFlow, Hilt, Navigation-Compose, Retrofit + OkHttp + kotlinx-serialization, DataStore, Coil, ONNX Runtime Android, LiteRT-LM (on-device LLM), Android SpeechRecognizer / TextToSpeech |
| Cloud / IoT | Firebase Auth, Firestore (farmer profile), Realtime Database (sensor stream), ESP32 |
| Backend | Python 3.12, FastAPI, Pydantic, Uvicorn, scikit-learn, pandas, joblib, ai-edge-litert, onnxruntime, Pillow, httpx |
| AI / LLM | Ollama (local), Gemma 3 1B (on-device), Google Gemini (optional cloud fallback) |
| Deployment | Docker, Render (free tier — every model loaded fits in ~335 MB RAM) |
| Testing | JUnit 4, MockK, Turbine (Android), pytest (server) |

## 5. Repository Structure

```
app/                      Android app
  src/main/java/com/krishinirnay/
    core/decision/        Decision Engine, rules, rain outlook, market insight
    core/data/            repositories (Mock / Live / cached), Firebase, DataStore
    core/ml/              on-device ONNX model runner
    core/llm/             local / on-device LLM integration
    core/fertilizer/      fertilizer recommendation
    core/schemes/         government scheme eligibility matcher
    core/voice/           speech-to-text / text-to-speech
    feature/*             one package per screen (dashboard, crophealth, pest, market, ...)
  src/test/               unit tests
server/                   FastAPI backend
  app/routers/            /v1/predict/{risk-fusion,disease,pest}, /v1/weather, /v1/market, /v1/chat, /v1/local-llm, /v1/ivr, /v1/irrigation
  app/services/           model inference + external data providers
  models/                 trained model files (risk .pkl, pest .onnx/.pt, photo check .onnx)
  training/               model training scripts (leaf disease, soybean/wheat disease, pest detector, photo check)
  tests/                  pytest suite
firmware/                 ESP32 pump controller sketch + wiring/safety guide
  krishinirnay_direct/    offline sketch: phone talks straight to the ESP32 (no laptop, no internet)
start-krishinirnay.ps1    one-command launcher (backend + Ollama + phone link watchdog)
docs/                     architecture, API contract, Firebase schema, technical-approach PDF,
                          dev-reports/ (phase-by-phase engineering notes)
```

## 6. How to Run

### Quick start (Windows, one command)

```powershell
powershell -ExecutionPolicy Bypass -File start-krishinirnay.ps1
```

It starts the backend and Ollama, runs `adb reverse` for every connected phone or emulator every few seconds, and restarts the backend if `/health` stops answering. Leave the window open. Without USB, the app finds the laptop on the same Wi-Fi by itself (UDP discovery on port 4210).

### Backend (manual)

```bash
cd server
python -m venv .venv
.venv\Scripts\activate          # Windows   (Linux/macOS: source .venv/bin/activate)
pip install -r requirements.txt
copy .env.example .env          # add WEATHER_API_KEY, DATA_GOV_API_KEY, API_KEY (optional: GEMINI_API_KEY)
uvicorn app.main:app --host 0.0.0.0 --port 8000
```

Check it at `http://localhost:8000/health`; interactive API docs are at `/docs`. Weather and Market return an honest `503 unavailable` if their keys are missing. For the local LLM, see [docs/LOCAL_LLM_SETUP.md](docs/LOCAL_LLM_SETUP.md).

### Android app

Requirements: Android Studio, JDK 17, Android SDK 35.

1. Put your Firebase `google-services.json` in `app/` (gitignored).
2. In `local.properties`, point the app at the backend:
   ```
   krishinirnay.serverBaseUrl=http://10.0.2.2:8000/      # emulator; physical device: use adb reverse or your PC's LAN IP
   krishinirnay.serverApiKey=<same value as the server's API_KEY>
   ```
3. Run the `app` configuration. The app starts in **Live Mode**. Switch to **Mock Mode** in Settings to demo the whole decision flow without an ESP32; *Sensor Simulation* there lets you apply dry, wet, hot or humid field scenarios and watch the decision change.

## 7. Testing

| Suite | Command | Result |
|---|---|---|
| Android unit tests | `gradlew :app:testDebugUnitTest` | 266 passing |
| Android lint | `gradlew :app:lintDebug` | 0 errors |
| Server | `cd server && python -m pytest` | 282 passing |

The tests cover the Decision Engine rules, the Mock/Live repository switching, the caching and data-source status logic, the scheme matcher, the fertilizer logic, the API contracts between app and server, and every server endpoint, including auth and bad-input handling.

## 8. Acknowledgements — External Datasets, Models, APIs and Tools

As required by the rule book (§3, §4.2), these are all the external resources we used:

| Resource | Used for | Source |
|---|---|---|
| **PlantVillage** (Hughes & Salathé, 2015) | Training the leaf-disease models (23 of its classes) | https://github.com/spMohanty/PlantVillage-Dataset |
| **Soybean leaf diseases** (Hugging Face `anandvermagmailcom/soybean-leaf-diseases`; no license stated on the dataset card) | Training the soybean disease head | https://huggingface.co/datasets/anandvermagmailcom/soybean-leaf-diseases |
| **Wheat leaf dataset, Ethiopia** (Mendeley `wgd66f8n6h`, via AgML / Hugging Face, CC-BY-4.0) | Training the wheat disease head | https://huggingface.co/datasets/InriaXagriscienceFM/bread_wheat_wheat_leaf_ethiopia_stripe_rust_classification |
| **PlantDoc** (Singh et al., 2020; CC BY-SA 4.0, via Hugging Face `Project-AgML/plant_doc_classification`) | Field leaf photos for the leaf-disease model and the photo check | https://huggingface.co/datasets/Project-AgML/plant_doc_classification |
| **Digital Green Crop Disease Images** (CC BY 4.0) | Indian farmers' photos: training and testing the photo check; testing the leaf-disease model | https://huggingface.co/datasets/DigiGreen/Crop_Disease_Images |
| Potato leaf diseases, uncontrolled environment (CC BY 4.0) | Field potato photos for the leaf-disease model | https://huggingface.co/datasets/Project-AgML/potato_leaf_disease_classification |
| Maize diseases, Tanzania (CC BY 4.0) | Healthy field maize for the leaf-disease model | https://huggingface.co/datasets/Project-AgML/maize_disease_classification |
| Greenhouse tomato leaf diseases (CC BY 4.0) | Greenhouse tomato photos for the leaf-disease model | https://huggingface.co/datasets/InriaXagriscienceFM/ad_greenhouse_tomato_leaf_diseas_classification |
| **COCO**, **Caltech 101**, **RICO** (Screen2Words, CC BY 4.0), `lmoroney/uiscreenshots` (Apache 2.0) | Photos and screenshots without a leaf or pest, for the photo check | https://cocodataset.org · https://huggingface.co/datasets/flwrlabs/caltech101 · https://huggingface.co/datasets/bevaya/RICO-Screen2Words · https://huggingface.co/datasets/lmoroney/uiscreenshots |
| **IP102** (Wu et al., CVPR 2019) — 10-class subset | Training the pest YOLOv8 model | https://github.com/xpwu95/IP102 |
| **Kaggle smart-irrigation dataset** (`crop_ID`, `soil_type`, `Seedling_Stage`, `MOI`, `temp`, `humidity`) | Training the agricultural risk model | https://www.kaggle.com/datasets/chaitanyagopidesi/smart-agriculture-dataset |
| Ultralytics YOLOv8 (pre-trained weights) | Base model for the pest detector | https://github.com/ultralytics/ultralytics |
| MobileNetV2 (ImageNet weights, Keras Applications) | Base model for the disease CNN (transfer learning) | https://keras.io/api/applications/mobilenet/ |
| WeatherAPI.com | Weather forecast | https://www.weatherapi.com |
| data.gov.in — Agmarknet mandi prices | Market prices | https://data.gov.in (resource `9ef84268-d588-465a-a308-a864a43d0070`) |
| Gemma 3 1B (Google, via LiteRT community) | On-device LLM | https://huggingface.co/litert-community |
| Gemma 3 4B (via Ollama) | Local LLM explanations and chat | https://ollama.com |
| Google Gemini API | Optional cloud fallback for explanations | https://ai.google.dev |
| Firebase (Auth, Firestore, Realtime DB) | Login, profile, sensor stream | https://firebase.google.com |
| Open-source libraries | Listed in `gradle/libs.versions.toml` and `server/requirements.txt` | — |

## 9. Our Contribution

Pre-trained models and public datasets were *starting points*. What we built:

- **Model training and adaptation:** fine-tuned the disease CNN and trained the pest detector and the risk classifier. Converted all three to lightweight runtimes (TFLite / ONNX) and verified numerically that the outputs are unchanged, so the whole backend runs within a 512 MB free-tier server.
- **Our own YOLOv8 post-processing:** decode and NMS written in NumPy and checked against Ultralytics' reference implementation, so the server does not need PyTorch.
- **Decision Engine:** a deterministic multi-source decision engine with explicit reasons, written by us and fully unit-tested. This is the core of the project.
- **Data fusion and reliability:** Mock/Live/Cached data layer with honest source-status reporting, offline caching, and adapters for the weather and mandi APIs (including state and commodity name normalisation for the data.gov.in dataset).
- **Explainable, multilingual AI:** an LLM layer that only explains and cannot decide. Per-language model routing (EN/HI/MR), on-device fallback, and a voice-to-voice loop.
- **Farmer-facing app:** 20+ Compose screens, a government-scheme eligibility matcher, a fertilizer recommender, a feedback loop and a sensor-simulation mode.

## 10. Team

| Name | Role / contribution |
|---|---|
| **TODO (team):** name of member 1 | what this member built |
| **TODO (team):** name of member 2 | what this member built |
| **TODO (team, optional):** name of member 3 | what this member built |

## 11. Known Limitations and Future Work

- **IVR:** the call-flow logic and webhooks are built and tested, but no telephony provider account is connected.
- **On-device irrigation model** (`app/src/main/assets/models`): no trained file is bundled yet. The Decision Engine's rule-based path is used instead, and the app works fully either way.
- **On-device LLM file** (Gemma 3 1B, ~529 MB) is not committed, because of its size and Google's license terms. See `server/models/on_device/README.md`.
- **Pump hardware:** the firmware is flashed and the app controls are built and tested in software, but the relay + pump run and the wet-soil calibration have not been tested on real hardware yet.
- **Whole-plant photos are still hard.** The disease models need one leaf close up. On 89 photos by Indian farmers, most of them whole plants, the app said "not sure" 76 times, and 7 of the 12 diseases it did name were wrong (all 7 were healthy plants called sick or the reverse). More field photos from Indian farms are the most useful next step.
- **Disease scans depend on choosing the right crop.** The soybean and wheat models know nothing else: in our test, the soybean model called 31 % of diseased leaves from *other* crops healthy (168 of 540). That is why the scan screen asks which crop it is, and why the photo check questions an obviously wrong choice. On field photos it still misses about a third of wrong choices.
- **Small insects on a whole plant** are easily missed: the photo check was trained on close-ups. Farmers should photograph the insect from close by.
- **Pest model:** 10 IP102 classes only, so a pest outside them is answered with "not sure" at best. `english_grain_aphid` is weak (test mAP50 0.18): only 95 training images with very small insects.
- **Wheat model** was trained on only 407 photos from Ethiopian fields and knows 3 classes; other wheat diseases (e.g. leaf/brown rust, powdery mildew) will be forced into one of them.
- **Next steps:** field trials with farmer feedback; more crops in the disease model; per-IP rate limiting on the server.
