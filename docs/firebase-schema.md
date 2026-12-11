# Firebase data and security rules

What the app and the pump device keep in Firebase, and who may read it. Sensor values do **not** go through Firebase: the field ESP32 sends them to the app's own server (see [api-contract.md](api-contract.md)).

| Where | What | Used by |
|---|---|---|
| Realtime Database `pumps/{farmerId}` | the pump order and the pump's real state | app (`core/pump/FirebasePump.kt`), device ([firmware/esp32_pump](../firmware/esp32_pump/README.md)) |
| Realtime Database `pumpDevices/{deviceUid}` | which farmer a pump device belongs to; set by hand in the console | security rules only |
| Firestore `farmers/{uid}` | the farmer's profile, only with their consent | app (`FarmerCloudProfileRepository.kt`) |

`farmerId` is the farmer's Firebase user id. Without a Realtime Database address in `local.properties` (`krishinirnay.rtdbUrl=…`) the app says that no pump is connected; everything else works as before.

## `pumps/{farmerId}`

```
command: "ON" | "OFF"          # app
commandAt: number              # app, server time stamp of the last command
mode: "MANUAL" | "AUTO"        # app; the device only sets MANUAL (stop button at the pump)
maxRunMinutes: number          # app, 1 to 240, default 60
waitForPower: boolean          # app: "start when power returns"; the device clears it when it starts

state: "ON" | "OFF"            # device: what the relay really does
startedAt: number              # device, server time stamp of the moment the relay went on
lastSeen: number               # device, server time stamp, at least every 20 s
power: boolean                 # device, only when a power sensor is fitted
stopReason: string             # device: why it stopped by itself, see below
```

`stopReason` is one of `FARMER` (stop button), `MAX_TIME`, `NO_POWER`, `DEVICE_SILENT` (it lost the internet), and is missing while the pump runs.

### Who decides what

1. The app's `PumpRules` (pure Kotlin, unit-tested) decide when to switch. In AUTO they follow the Decision Engine's action and nothing else. No AI model or chatbot can write `command`.
2. The device carries out an order once. `commandAt` tells orders apart, so writing `command: "ON"` again without a new `commandAt` does nothing.
3. An order older than 60 seconds is ignored, and the app never queues an order while it is offline. So a "pump ON" can't fire late.
4. `waitForPower: true` is the one exception: the device may start up to 24 hours later, when it has power again.
5. The app sends OFF when `lastSeen` is older than 2 minutes. The device goes OFF by itself after 30 seconds without the database.

All times are server time stamps (`{".sv": "timestamp"}`), because phone and device clocks can be wrong.

## Security rules

The rules are in [`database.rules.json`](../database.rules.json). Paste them into Firebase console → Realtime Database → Rules **before** connecting a pump, or run `firebase deploy --only database`. Never use "test mode": with it, anyone on the internet could switch the pump.

- Only the farmer and the farmer's own pump device can read or write a pump.
- Every field is checked for type and range; unknown fields are refused.
- `pumpDevices` can't be read or written by any app user.

"Delete my data" in the app also removes `pumps/{farmerId}`.
