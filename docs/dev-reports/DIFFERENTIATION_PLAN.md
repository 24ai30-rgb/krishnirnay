# KrishiNirnay differentiation plan

> Government apps tell you about farming. KrishiNirnay farms with you.

Branch: `feature/differentiation`. Order: Phase 0 (W1–W14), then Phases 1 to 4, then the finish tasks.
One commit after each phase.

## Starting state (measured on 2026-12-11, commit `c0bde04`)

| Check | Result |
|---|---|
| Server tests (`python -m pytest`) | 282 passed, 0 failed, 0 skipped |
| App unit tests (`:app:testDebugUnitTest`) | 266 passed, 0 failed, 0 skipped |
| App lint (`:app:lintDebug`) | 0 errors, 49 warnings (36 of them are "newer version available") |
| CI | none |

The six server failures listed in `FINAL_INTEGRATION_AUDIT.md` (disease stub and pest/risk stubs) were
already fixed before this plan: the stubs were replaced by real models and their tests rewritten.
W1 therefore only adds a better race test and CI.

## Design choices that apply everywhere

- **One path to a decision.** `FieldDecisionResolver` stays the only caller of `DecisionEngine`. Sensor
  health, the no-sensor estimate, the Soil Health Card and the weather safety rules all feed it there.
- **One small store.** `core/data/local/JsonStore` is a typed JSON value on the existing DataStore. Its
  update runs inside `DataStore.edit`, so two writers cannot lose each other's data. `FarmStores` lists all
  new stores in one file. No new database.
- **Strings.** New text goes in `core/designsystem/strings` as `AppStrings.tr(en, hi, mr)`, so the three
  languages sit on one line and none can be forgotten.
- **Demo data never mixes with real data.** Every new saved record carries `demo`, and each screen shows
  only the records of the current mode.
- **Existing pump control stays.** `feature/irrigation` + `server/app/routers/irrigation.py` +
  `firmware/krishinirnay_irrigation` (same Wi-Fi) keeps working. The new `core/pump` works over the
  internet through the Firebase Realtime Database.

## Phase 0

| Item | Files to add or change | Data model | Firebase | Tests | Risks |
|---|---|---|---|---|---|
| W1 Baseline | `.github/workflows/ci.yml`; `FeedbackRepositoryImplTest`; delete the unused `routers/sensor.py` (it returned made-up values) | none | none | 50 writes at the same time plus a slow first load, nothing lost | CI needs a stand-in `google-services.json`; green can only be seen after a push |
| W2 Explanations | `core/explain/DecisionExplainer.kt`, `AiInsightsViewModel`, `DashboardViewModel`, `server/app/config.py`, `local_llm_service.py` | none | none | every outcome gives 2–4 sentences in 3 languages | an LLM may change the meaning, so its text is shown only as an extra wording |
| W3 Fertilizer | `core/fertilizer/SoilHealthCard.kt`, `GeneralDoses.kt`, `assets/fertilizer_general_doses.csv`, `FertilizerAdvisor` | `SoilHealthCard`; `FertilizerRecommendation.CardBased` / `GeneralDose` / `NotAvailable` | card stored with the profile (Phase 3) | order sensor, card, table; every row has a source | state doses differ; only cited rows ship |
| W4 Safer scans | `photo_gate.py`, `server/eval/`, `docs/dev-reports/MODEL_EVALUATION.md`, `CropHealthScreen` | `candidates` in the disease response | none | dark, blurry, small, no leaf; top-3 when close; unsupported crop | too strict a blur limit rejects good photos; measured before choosing |
| W5 Risk model | `server/training/risk_model.py`, `assets/models/`, `core/ml` | none | none | device output equals server output on golden rows | the dataset licence and link must be confirmed |
| W6 Sensor health | `core/sensor/SensorHealth.kt`, resolver, `feature/monitoring/CalibrationScreen` | `FieldState.sensorStatus` | none | one test per fault | a false "stuck" alarm at night; the window is long |
| W7 Weather | `weather_provider.py`, `open_meteo.py` | `past_days` in the response | none | no key, failed call, both fail | Open-Meteo is free for non-commercial use only |
| W8 Market | `price_history.py`, `core/market/PriceTrend.kt`, `MarketScreen` | `PriceSnapshot` | none | 7 and 30-day trend, nearest three | needs some days of snapshots before a trend exists |
| W9 Server | `server/app/core/limits.py`, `main.py`, `ServerStatus` in the app | none | none | 429, 413, 415, 504, error shape | limits that are too low break the pump poll |
| W10 Feedback | `core/notify`, `core/feedback`, WorkManager | `FeedbackEntry.auditEventId` (exists) | none | reminder 3–5 days later; CSV escaping | reminders are late if the phone is off |
| W11 Low-end phones | shared components, `SettingsScreen` | none | none | 200% font check on the emulator | memory is measured on an emulator, not on a real 2 GB phone |
| W12 Honest IVR | `IvrDemoScreen`, dashboard, README | none | none | no text claims a working call | none |
| W13 Privacy | `feature/privacy`, `core/privacy` | `Consent` | delete `farmers/{uid}` and own reports | export has every key; delete clears all | a delete while offline must say the cloud part failed |
| W14 Docs | `README.md` | none | none | none | team names stay for the user |

## Phase 1

| Feature | Files | Data model | Firebase | Tests | Risks |
|---|---|---|---|---|---|
| 1 Smart pump | `core/pump`, `feature/pump`, `firmware/esp32_pump` | `PumpState`, `PumpRun`, `DecisionOutput.irrigationAction` | `pumps/{farmerId}` + `database.rules.json` | every safety rule; mock pump run | AUTO needs the app process; the ESP32 must stop by itself |
| 2 Savings | `core/savings`, dashboard, insights | `PumpSetup`, `SavingEvent` | none | water, energy, money, no double count | a saving is an estimate and says so |

## Phase 2

| Feature | Files | Data model | Firebase | Tests | Risks |
|---|---|---|---|---|---|
| 3 Track record | `core/feedback/TrackRecord.kt`, `feature/trackrecord` | `DecisionOutput.decisionId` | none | "worked" rule; under 3 entries; old entries load | small numbers look precise; always show the count |
| 4 Diary and report | `core/diary`, `feature/diary`, `SeasonReportPdf` | `DiaryEntry` | none | merge, dedupe, totals | storage size; entries are small and capped |
| 5 72-hour helper | `core/claim`, `feature/claim` | `CropLossClaim` | none | countdown, triggers | scheme rules change; the app tells the farmer to confirm on 14447 |

## Phase 3

| Feature | Files | Data model | Firebase | Tests | Risks |
|---|---|---|---|---|---|
| 6 Soil card input | `feature/soilcard` | `SoilHealthCard` (from W3) | in `farmers/{uid}` | over 3 years old; low/medium/high | unit mistakes; units are shown on each field |
| 7 Weather safety | `core/weather/WeatherSafety.kt`, `DecisionRules` | `WeatherState.hourly` | none | table tests | hourly data may be missing, then the answer is "not known" |
| 8 Indian crops | `server/training/`, scan screens | none | none | unsupported crop path | no trained model is claimed for new crops |
| 9 Links and IDs | `core/help/OfficialLinks.kt`, `feature/help` | `FarmerProfile.agriStackId` | in `farmers/{uid}` | every link has 3 languages; matcher works without an ID | app package names can change; each has a web fallback |

## Phase 4

| Feature | Files | Data model | Firebase | Tests | Risks |
|---|---|---|---|---|---|
| 10 No-sensor mode | `core/waterbalance` | `DataSourceStatus.ESTIMATED` | none | FAO-56 worked examples | the soil class is a guess from the soil name; lower confidence |
| 11 Village alerts | `core/village`, `feature/village` | `PestReport` | `pest_reports` + `firestore.rules` | geohash, distance, opt-in | false reports; shown as "reported", never as proof |
| 12 Family SMS | `core/share` | `FamilyContact` | none | message in 3 languages | none |

## What can't be checked in this environment

- The relay, the pump and the mains wiring (no hardware here).
- The Realtime Database: this Firebase project has no database yet.
- CI on GitHub, until the branch is pushed.
- A real 2 GB phone.
