# KrishiNirnay irrigation controller (ESP32 + relay + DC pump)

Turns a 5 V DC water pump on and off from the KrishiNirnay app, by hand (**Manual**) or by
soil moisture (**Automatic**). The ESP32 runs every irrigation and safety rule itself, so
Automatic mode keeps working, and the pump still shuts itself off, when the app, the laptop
or Wi-Fi is gone.

```
Soil sensor ──► ESP32 ◄──(same Wi-Fi, or the phone's hotspot)──► Android app
                 ├──► relay ──► pump (own 5 V supply)
                 └──(optional, status every 1 s)──► FastAPI server on a laptop
```

- **No laptop is needed.** The app asks "where is the board?" by UDP broadcast on port 4210 and then reads the sensors and switches the pump directly (HTTP port 80 on the ESP32, same paths as the server; see [docs/api-contract.md](../../docs/api-contract.md)).
- The easiest setup is the phone's own hotspot: put its name and password in `secrets.h`, switch the hotspot on, give the board power, open the app.
- If a server is on the same network, the ESP32 finds it too and reports to it. Photo checks, mandi prices and chat come from that server; sensors and pump never need it.
- Each second it POSTs its status to `/api/irrigation/device/status`. The reply holds at most one command as `key=value` lines.
- The app shows the pump state **the ESP32 reports**. A command counts as done only when the ESP32's next report confirms it.
- A command that isn't confirmed within 10 s is dropped, so a "Pump ON" can never fire late. Commands sent before an ESP32 restart are dropped too.
- The ESP32 also POSTs `/api/sensor-data` to the server every 5 s. Any sensor that is missing, faulty or not calibrated is sent as `null`, never as a made-up number.

## 1. Wiring

**ESP32-S3 boards** use other pins for two of these; the sketch picks them by itself from the selected board:
soil sensor AO → **GPIO4**, red LED → **GPIO16**. Everything else is the same on both.

| From | To | Notes |
|---|---|---|
| Soil sensor VCC | ESP32 **3V3** | |
| Soil sensor GND | ESP32 **GND** | |
| Soil sensor AO | ESP32 **GPIO34** | input-only ADC1 pin, works while Wi-Fi is on |
| DHT11 data (optional) | ESP32 **GPIO5** | its VCC to 3V3, GND to GND. Without it, temperature and humidity are sent as "not available" |
| Relay module VCC | **separate regulated 5 V supply +** | never the ESP32 3V3 pin |
| Relay module GND | 5 V supply − **and** ESP32 GND | common ground, so the IN signal has a reference |
| Relay module IN | ESP32 **GPIO18** | |
| Relay COM | 5 V supply + (pump side) | |
| Relay **NO** (normally open) | Pump + (red) | **NO, not NC**: if the ESP32 or relay loses power, the pump stays OFF |
| Pump − (black) | 5 V supply − | |
| Red LED long leg (+) | GPIO25 through a 220 Ω resistor | warning LED |
| Red LED short leg (−) | GND | |

Power rules:
- **Never** connect the pump to an ESP32 GPIO, 3V3 or 5V/VIN pin.
- Check the pump's rated voltage and current on its label or datasheet. Small 5 V submersible pumps commonly draw a few hundred mA, but confirm yours.
- The supply must give more than the pump's current with margin, and the relay contacts must be rated above it.
- Recommended: a 1N4007 diode across the pump terminals (stripe to +) and a 100–470 µF capacitor across the 5 V supply near the pump. Motor noise and inrush are the usual cause of ESP32 resets; the app then shows "ESP32 restarted (brownout …)".

LED meaning: **fast blink** = sensor fault, **slow blink** = no app and no server, **steady** = pump running.

## 2. Flash the firmware

1. Copy `secrets.example.h` to `secrets.h` in this folder and put in your Wi-Fi name and password. `secrets.h` is git-ignored.
2. Arduino IDE → open `krishinirnay_irrigation.ino` → Board **ESP32 Dev Module** (or **ESP32S3 Dev Module** for an S3), the right COM port. Install the library **DHT sensor library** by Adafruit first → Upload. Close the Serial Monitor first if the upload says the port is busy.
3. Serial Monitor at **115200** baud, line ending **New Line**.

Serial commands: `on`, `off`, `stop`, `auto`, `manual`, `dry`, `wet`, `test` (2-second relay pulse).

## 3. Relay test (do this first, with the pump power disconnected)

Relay modules come as active-LOW or active-HIGH. The firmware assumes active-LOW (`RELAY_ACTIVE_LOW = true`), the most common type, so confirm it:

1. Unplug the **pump supply**. Keep the relay's VCC/GND connected.
2. Upload, then watch the relay right after boot: its LED must be **off** with no click.
   If it clicks **on** at boot, set `RELAY_ACTIVE_LOW = false` and upload again.
3. Type `test` in the Serial Monitor. The relay must click ON for 2 s, then OFF.
4. If the relay **never turns off** with `RELAY_ACTIVE_LOW = true`, your module's input is pulled up to 5 V and a 3.3 V HIGH can't switch it off.
   Fix: use a module with an H/L trigger jumper set to **H** (then `RELAY_ACTIVE_LOW = false`), use a 3.3 V-logic relay module, or drive IN through an NPN transistor.
5. Only after steps 2–3 behave correctly, reconnect the pump supply.

## 4. Calibrate the soil sensor

The firmware never guesses calibration. Until DRY and WET are saved, it shows no moisture %, and Automatic mode can't be switched on.

1. Check the raw value (app or Serial Monitor).
   - Stuck near **0** is always a wiring fault.
   - **~4095** is reported as a fault too, unless it's your sensor's normal reading in dry soil. 5 V-powered and resistive sensors often max out the ADC when dry.
   - If ~4095 is normal for your sensor, do step 2 with it: once DRY is saved at 4095, the firmware treats 4095 as "dry" instead of "fault".
2. Push the sensor into **dry soil** up to its line, wait about 10 s for the raw value to settle, then tap **Save as DRY** (or type `dry`).
3. Water that soil well, wait about a minute, then tap **Save as WET** (or type `wet`).
4. Capacitive sensors read **lower** when wet, so DRY is normally the larger number. The two must differ by at least 200.

Moisture % = (DRY − raw) / (DRY − WET) × 100. It is relative to **your two calibration points**, not a lab-measured water content. Recalibrate if you move the sensor to different soil.

## 5. Settings

Change these in the app (Watering settings). They are saved on the ESP32 and survive restarts.

| Setting | Default | Meaning |
|---|---|---|
| Start watering below | 35 % | AUTO starts the pump when moisture stays below this for 3 s |
| Stop watering at | 55 % | AUTO stops the pump here; must be higher than the start level (hysteresis) |
| Max pump run time | 10 s | hard limit for every run, Manual or Auto (hardware timer), 1 s to 4 h |
| Cooldown | 60 s | after any run, and after every restart, AUTO waits this long |

The defaults match the thresholds in your earlier sketch. Constants in the `.ino`: `RELAY_ACTIVE_LOW`, `DRY_CONFIRM_MS` (3 s), `LINK_TIMEOUT_MS` (2 min, the same as the app's own limit), and the ADC fault limits (10 / 4085).

## 6. Safety behaviour

| Situation | What the ESP32 does |
|---|---|
| Boot / reset / power cut | Relay set OFF first thing in `setup()`, then a cooldown before AUTO may water |
| Run reaches max runtime | Hardware timer switches the relay off, even if the loop is busy with Wi-Fi |
| Sensor reads ≤ 10, or ≥ 4085 while DRY is calibrated below that, or is far drier than DRY (probe out of the soil) | Pump OFF, fault shown in the app, LED fast blink, Manual ON refused |
| AUTO hits max runtime 3 runs in a row without reaching the target | Automatic mode turns itself OFF. Water isn't reaching the sensor (empty tank, broken pump or pipe), or a loose sensor reads like dry soil |
| Manual run and neither the app nor the server is heard for 2 minutes | Pump OFF |
| Server or Wi-Fi gone in AUTO | Keeps watering decisions locally, with every limit above still enforced |
| Emergency STOP (app, the ESP32 **BOOT** button, or `stop`) | Pump OFF **and** mode → MANUAL, so AUTO can't restart it |
| App sends a command while the ESP32 is offline | It fails with a clear message (directly), or the server refuses it (HTTP 503); nothing is queued for later |

## 7. Test plan

Fill in the Result column as you go. **This sketch itself has not been run on the real board yet.**
A single-file version of it was, on an ESP32-S3 through the laptop server (11 December 2026): manual ON, manual OFF and the 10 s maximum run worked, and the relay clicked both ways. Automatic mode, a probe in soil, and the direct connection without a laptop were not tested then.
Also run: the backend tests (`server/tests/test_irrigation.py`), the app unit tests and a firmware compile for ESP32-S3.

| # | Test | Steps | Expected | Result |
|---|---|---|---|---|
| 1 | Pump OFF at boot | Power-cycle the ESP32 with pump supply connected | No pump run; app shows OFF; log shows the restart | |
| 2 | Manual ON | Manual mode, tap **Pump ON** | "Waiting for the ESP32…", then "ESP32 confirmed: Pump ON"; pump runs | |
| 3 | Manual OFF | While running, tap **Pump OFF** | Pump stops within ~1–2 s; log "Pump OFF … turned off manually" | |
| 4 | Max runtime | Tap Pump ON and wait | Pump stops at 10 s; log "max runtime reached" | |
| 5 | Auto start | Calibrate, switch Auto on, sensor in dry soil | After cooldown + 3 s dry, pump starts ("auto: soil dry") | |
| 6 | Auto stop (hysteresis) | Let it water a pot of soil | Stops at ≥ 55 % or at max runtime; no restart until cooldown passes | |
| 7 | Manual buttons locked in Auto | Auto on | Pump ON/OFF disabled; STOP still works | |
| 8 | Emergency STOP (app) | Pump running in Auto, tap STOP | Pump OFF, mode MANUAL, Auto doesn't restart it | |
| 9 | Emergency STOP (BOOT button) | Pump running, press BOOT | Same as #8, with no app needed | |
| 10 | Sensor power lost | Pump running, pull the sensor's VCC or GND wire | Raw goes to ~0 or ~4095; pump OFF within ~0.5 s; "Sensor fault"; Manual ON refused | |
| 10b | AO wire pulled (known gap) | Pump running, pull only the AO wire | A floating pin may still read a believable value. Record what happens; max runtime still stops the pump | |
| 11 | Probe out of soil | Calibrated, Auto on, lift the sensor into the air | Fault "drier than the DRY calibration"; no watering | |
| 12 | Wi-Fi loss in Manual | Pump ON, switch off the hotspot | Pump OFF at max runtime, at the latest after 2 minutes; LED slow blink | |
| 13 | Wi-Fi loss in Auto | Auto on, switch off the hotspot | ESP32 keeps deciding locally; app shows "ESP32 offline" | |
| 14 | Command while offline | ESP32 unplugged, tap Pump ON | App shows "ESP32 is offline…"; pump never starts later | |
| 15 | Brownout | Start the pump | No reset. If it resets, the log shows "brownout": fix the power wiring | |
| 16 | Water not reaching the sensor | Auto on, dry soil, lift the pump out of the water | 3 runs end at max runtime, then Automatic mode turns OFF and the log says why | |

## 8. Troubleshooting

- **Raw value stuck at ~4095:** the AO wire is loose or not on GPIO34, sensor GND is missing, or AO is touching 3V3. A capacitive sensor on 3.3 V normally reads well below that. If your sensor reads ~4095 only in dry soil and drops when wet, that's its normal dry reading: save it as DRY (Calibration, step 1).
- **Raw value stuck at ~0:** sensor VCC is missing, or AO is shorted to GND.
- **App says "ESP32 offline":**
  - The ESP32 must be on the phone's hotspot, or on the same Wi-Fi as the phone.
  - The Serial Monitor should show `Wi-Fi connected, IP …`.
  - Some Wi-Fi routers keep devices apart ("AP isolation", common on guest and college networks). Use the phone's hotspot then.
- **"not confirmed by the ESP32 in time":** weak Wi-Fi (see the RSSI in the status) or the ESP32 restarted. Nothing is retried automatically.
- **ESP32 restarts when the pump starts:** the pump is sharing or overloading the supply. Use a separate supply, a common ground, and the diode and capacitor above.

## 9. Known limitations

- **One sensor at one depth.** It shows moisture at that point only, not the whole root zone or field.
- **Moisture % is relative** to your DRY/WET calibration points.
- **Not every disconnected-sensor fault is caught.** A floating AO pin can read a plausible mid-range value. If DRY is saved at 4095, a loose AO/GND wire looks exactly like dry soil. In those cases, max runtime, cooldown and the 3-run Automatic switch-off are what limit the damage.
- **Anybody on the same Wi-Fi can switch the pump.** The ESP32 only checks that the app's header is there (so a web page can't), not its value. Use a hotspot or Wi-Fi with a good password.
- **Delays.**
  - Commands reach the ESP32 within about 1–2 s.
  - A network stall can delay the main loop by up to about 3 s, and with it the BOOT-button and app STOP. The max-runtime cutoff runs on a hardware timer and isn't affected.
  - Unplugging the pump supply always works.
