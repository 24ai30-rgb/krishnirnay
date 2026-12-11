# KrishiNirnay Direct (ESP32-S3, works with no internet)

The phone app talks straight to this board. No laptop, no server, no internet.

- The board joins the phone's hotspot when there is one.
- It also makes its own Wi-Fi (`OWN_WIFI_NAME`, address 192.168.4.1), so it works with no hotspot and no SIM.
- Every 2 seconds it says "I am here" on UDP port 4210 (`KRISHINIRNAY_DEVICE:<ip>:80`). The app hears this and finds the board, so nobody types an IP.
- The app reads `GET /api/latest-sensor` and `GET /v1/irrigation`, and sends `POST /v1/irrigation/commands` (pump ON / OFF / Auto).

## Wiring

| Part | ESP32-S3 pin |
|---|---|
| Soil moisture sensor AO | GPIO4 |
| DHT11 data | GPIO5 |
| Relay IN (active LOW) | GPIO18 |
| Red LED | GPIO16 |
| BOOT button | GPIO0 = emergency stop |

The motor has its own battery. Battery + goes to relay COM, relay NO goes to motor +, and motor − goes to battery −. Never power the motor from an ESP32 pin. Mains wiring must be done by a licensed electrician.

## Setup

1. Copy `secrets.example.h` to `secrets.h` in this folder. Fill in your hotspot name and password and pick a password for the board's own Wi-Fi. `secrets.h` is git-ignored.
2. In Arduino IDE, choose the ESP32S3 Dev Module board and install the "DHT sensor library". Close the Serial Monitor before uploading, then upload.
3. Open the Serial Monitor at 115200. It prints the board's own Wi-Fi name, and then the readings every few seconds.

## Connect the phone

- **Option A, hotspot:** turn on the phone hotspot named in `secrets.h` and open the app.
- **Option B, no hotspot:** on the phone, join the Wi-Fi `OWN_WIFI_NAME` and tap "Stay connected" when Android says "No internet". Then open the app.

When the app is connected, the Serial Monitor shows `app=judi hai`.

## Safety built in

- Boots in MANUAL with the motor OFF.
- A hard timer stops every run after `maxRunSeconds` (10 s in the demo; it can be changed from the app).
- There is a cooldown between Auto runs.
- A manual run stops if the app is gone for 2 minutes.
- The BOOT button stops the motor.
- Auto in the demo turns the pump ON below 35 % and OFF at 45 %. These are demo numbers, so set your own soil's values from the app.

## What was tested (12 Dec 2026)

- **Tested:** a real Android 16 phone was the hotspot. The board announced itself, and the app read live soil, temperature and humidity straight from it every 2 s. No laptop was in the path.
- **Not tested yet:** a phone joined to the board's own Wi-Fi (option B), the motor turning, Auto with a probe in real soil, and a real field.
