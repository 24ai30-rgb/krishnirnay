# KrishiNirnay pump switch (ESP32 + relay, over the internet)

Switches a farm pump from the app's **Water pump** screen, from anywhere with internet. The app decides when to water; this device carries out the order, reports what the relay really does, and stops the pump by itself when something goes wrong.

```
App ──(order)──► Firebase Realtime Database  pumps/{farmerId}  ◄──(reads every 4 s, reports every 20 s)── ESP32 ──► relay ──► contactor ──► pump
```

Looking for the small 5 V pump with a soil sensor on your own Wi-Fi? That is [`../krishinirnay_irrigation`](../krishinirnay_irrigation/README.md).

> ## ⚠ Danger: mains electricity can kill
> A farm pump runs on 230 V or 415 V. **Everything on the mains side must be planned, fitted and tested by a licensed electrician.** That includes the contactor, the overload relay, the fuse or MCB, the earth-leakage switch (RCCB) and the earthing.
> - Never connect a pump directly to the ESP32 or straight to a small relay module. The relay only switches the **coil of a contactor** (or the start circuit of the existing starter).
> - Keep the existing starter with its STOP button and overload protection. People must always be able to stop the pump by hand.
> - Switch off and lock the main supply before opening the box. Put the electronics in a closed, dry, earthed enclosure.

## 1. Wiring (low-voltage side)

| From | To | Notes |
|---|---|---|
| Relay module VCC | separate regulated 5 V supply + | not the ESP32 3V3 pin |
| Relay module GND | 5 V supply − **and** ESP32 GND | common ground |
| Relay module IN | ESP32 **GPIO18** | |
| Relay COM / **NO** | contactor coil circuit | **by the electrician.** Use NO (normally open), so a dead ESP32 means pump OFF |
| ESP32 USB or 5V/VIN | regulated 5 V supply | |
| Mains detector output (optional) | the GPIO you set as `POWER_PIN` | only an **isolated** detector module with a 3.3 V output |

The power sensor is optional. Without it the app cannot show "there is no power", and "Start when power returns" begins as soon as the ESP32 itself gets power and Wi-Fi again. With it, keep the ESP32 and the router on a small battery backup, so they can report the power cut.

Relay current and voltage, contactor size, fuse and cable: take them from the pump's name plate. They are not given here on purpose.

## 2. Firebase

1. Firebase console → Build → **Realtime Database** → Create database → **locked mode**.
2. Rules tab: paste [`database.rules.json`](../../database.rules.json) and publish.
3. Authentication → Users → **Add user**: an extra email and password only for this device.
4. Realtime Database → Data: add `pumpDevices/<device user id>` with the farmer's user id as value. This lets the device into that one farmer's pump and nothing else.
5. Put the database address into `local.properties` as `krishinirnay.rtdbUrl=https://…` and build the app again.

## 3. Flash

1. Copy `secrets.example.h` to `secrets.h` in this folder and fill it in. `secrets.h` is git-ignored: never commit it.
2. Arduino IDE, ESP32 core **3.3 or newer** → open `esp32_pump.ino` → board **ESP32 Dev Module** → Upload. No extra library is needed.
3. Serial Monitor at **115200** baud. It must say `Self test OK`.

Serial commands: `test` (2-second relay click), `stop`.

## 4. Relay test (contactor and pump disconnected)

1. Right after boot the relay LED must be **off**, without a click. If it clicks on, set `RELAY_ACTIVE_LOW = false`.
2. Type `test`: the relay clicks ON for 2 s, then OFF.
3. If it never goes OFF, the module's input is pulled up to 5 V. Use a 3.3 V relay module.

Only then let the electrician connect the contactor.

## 5. What makes the pump stop

| Situation | What happens |
|---|---|
| Boot, reset, power cut | relay OFF first; an old "ON" is not repeated (unless the farmer chose "Start when power returns") |
| Longest run time over (app setting, 60 min unless changed, never more than 240) | hardware timer switches OFF, even if the network hangs |
| Wi-Fi or database gone for 30 s | OFF, and it stays off |
| Power sensor says no power | OFF |
| BOOT button on the board | OFF, and the app goes back to manual |
| "ON" older than a minute | ignored |
| "Start when power returns" older than a day | ignored |
| App hears nothing from the device for 2 minutes | the app sends OFF and tells the farmer to look at the pump |

Stopping at the wanted soil moisture is done by the app (it reads the soil sensor). If the phone is off, the longest run time ends the run.

Data use: about 25 MB a day for reading the order every 4 s. Raise `POLL_MS` to use less; the pump then reacts later.

## 6. Test plan

**Not tested on real hardware yet.** Done so far: the sketch compiles for ESP32 Dev Module (core 3.3.12), and the app side is covered by unit tests and the simulated pump in Mock Mode. Fill in the results with a lamp in place of the pump first.

| # | Test | Expected | Result |
|---|---|---|---|
| 1 | Power the ESP32 | relay stays off, `Self test OK` | |
| 2 | Switch ON in the app | relay ON within about 5 s, app shows "Pump is ON" | |
| 3 | Switch OFF in the app | relay OFF within about 5 s | |
| 4 | Longest run 15 min, let it run | OFF after 15 min, also with the phone off | |
| 5 | Switch off the router while running | OFF after 30 s; after about 2 min the app says the device does not answer | |
| 6 | Restart the ESP32 while running | OFF, and it does not start again | |
| 7 | "Start when power returns", then cut and restore power | starts once after power and Wi-Fi are back | |
| 8 | BOOT button while running | OFF, app shows manual | |
| 9 | Automatic on, dry soil sensor, no rain forecast | starts by itself, stops at the chosen moisture | |
| 10 | Wrong password in `secrets.h` | relay never switches on | |
