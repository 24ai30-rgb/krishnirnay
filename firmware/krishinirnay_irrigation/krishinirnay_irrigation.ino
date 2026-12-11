// KrishiNirnay irrigation controller: ESP32 or ESP32-S3 + soil sensor + relay + DC pump, DHT11 optional.
//
// The ESP32 owns every irrigation and safety rule, so watering stays safe when
// the app, the server or Wi-Fi is gone:
//   * pump OFF at boot/reset, plus a boot cooldown so AUTO can't start instantly
//   * hardware-timer cutoff at max runtime, even if loop() is stuck on Wi-Fi
//   * sensor stuck at an ADC rail, or drier than the DRY calibration => pump OFF + fault
//   * AUTO starts only after the soil stays dry for DRY_CONFIRM_MS, stops at the
//     higher target (hysteresis), then waits out the cooldown
//   * a MANUAL run stops when neither the app nor the server was heard for LINK_TIMEOUT_MS
//   * emergency STOP: app button, the BOOT button, or "stop" in the Serial Monitor
//
// The phone app talks to the ESP32 directly (same Wi-Fi or the phone's own hotspot); a laptop with the server is
// optional and gets the same data.
//
// README.md in this folder: wiring, the relay test, calibration, test plan.

#include <WiFi.h>
#include <WiFiUdp.h>
#include <WebServer.h>
#include <HTTPClient.h>
#include <Preferences.h>
#include <esp_timer.h>
#include <esp_system.h>
#include <DHT.h>      // library "DHT sensor library" by Adafruit
#include "secrets.h"  // WIFI_SSID / WIFI_PASSWORD: copy secrets.example.h

// Your own calibration can also stand in secrets.h; -1 = not calibrated, then no moisture % is shown.
#ifndef SOIL_DRY_RAW
#define SOIL_DRY_RAW -1
#define SOIL_WET_RAW -1
#endif

// ---------------- Pins ----------------
#if CONFIG_IDF_TARGET_ESP32S3   // the S3 has no ADC on GPIO34 and no GPIO25
const int SOIL_PIN = 4;         // soil sensor AO (ADC1)
const int LED_PIN = 16;         // warning LED
#else
const int SOIL_PIN = 34;        // soil sensor AO (ADC1, input-only pin)
const int LED_PIN = 25;         // warning LED
#endif
const int DHT_PIN = 5;          // DHT11 data; nothing connected = temperature and humidity are sent as null
const int RELAY_PIN = 18;       // relay module IN
const int STOP_BUTTON_PIN = 0;  // on-board BOOT button = local emergency STOP

// Most single-channel relay modules switch ON when IN is pulled LOW.
// CONFIRM with the relay test in README.md (pump power disconnected!) and
// flip this if the relay clicks ON when the app says OFF.
const bool RELAY_ACTIVE_LOW = true;

// ---------------- Timing ----------------
const unsigned long SAMPLE_INTERVAL_MS = 500;
const unsigned long STATUS_INTERVAL_MS = 1000;
const unsigned long LEGACY_SENSOR_INTERVAL_MS = 5000;  // keeps the existing dashboard fed
const unsigned long DRY_CONFIRM_MS = 3000;    // soil must stay dry this long before AUTO starts
const unsigned long LINK_TIMEOUT_MS = 120000; // MANUAL run stops after this long without app or server
const unsigned long SERVER_LOST_MS = 10000;   // then look for the server again
const unsigned long SERVER_SEARCH_MS = 8000;  // no server after this long: the board answers older apps itself
const unsigned long DISCOVERY_INTERVAL_MS = 3000;
const unsigned long WIFI_RETRY_MS = 15000;
const unsigned long PRINT_INTERVAL_MS = 5000;
const int DISCOVERY_PORT = 4210;

// A reading pinned at an ADC rail usually means a loose AO/VCC/GND wire.
// Exception: some sensors (5 V-powered or resistive) read 4095 in dry soil;
// once DRY is calibrated at the top rail, 4095 counts as "dry", not a fault.
const int ADC_FAULT_LOW = 10;
const int ADC_FAULT_HIGH = 4085;
const int MIN_CAL_SPAN = 200;  // DRY and WET readings must differ at least this much

// AUTO runs in a row that hit max runtime without reaching the target before
// AUTO switches itself off: water isn't reaching the sensor (empty tank,
// broken pump/pipe) or a disconnected sensor reads like dry soil.
const int MAX_UNANSWERED_AUTO_RUNS = 3;

Preferences prefs;
WiFiUDP udp;
WebServer web(80);
esp_timer_handle_t cutoffTimer;
volatile bool cutoffFired = false;

// Settings, saved in flash so they survive restarts.
bool autoMode = false;
float dryThreshold = 35;     // AUTO starts below this %
float targetThreshold = 55;  // AUTO stops at this %
uint32_t maxRuntimeS = 10;
uint32_t cooldownS = 60;
int calDry = -1;  // -1 = not calibrated yet; never guessed
int calWet = -1;

// Air values, NAN = no sensor or a failed reading; never replaced with a made-up number.
DHT dht(DHT_PIN, DHT11);
float temperatureC = NAN;
float humidityPct = NAN;

// Sensor
int raw = -1;
float moisturePct = NAN;  // NAN until calibrated, or on a fault
String faultText = "no reading yet";

// Pump
bool pumpOn = false;
String pumpReason;
unsigned long pumpStartedAt = 0;
unsigned long cooldownStartedAt = 0;
bool soilDry = false;
unsigned long drySince = 0;
uint32_t runCount = 0;
float lastRunS = -1;
String lastStopReason;
bool everRan = false;
unsigned long lastStartAt = 0;
int unansweredAutoRuns = 0;

// Network
String serverBase;  // "http://ip:port" once discovered
bool udpReady = false;
bool statusDue = true;
String lastCmdId;
String lastCmdAction;
String lastCmdResult;
unsigned long lastLinkOkAt = 0;    // app or server
unsigned long lastServerOkAt = 0;
unsigned long searchingSince = 0;
unsigned long lastAirAt = 0;
String events[10];                 // newest 10, as JSON, for the list in the app
int eventCount = 0;
unsigned long lastStatusAt = 0;
unsigned long lastLegacyAt = 0;
unsigned long lastDiscoveryAt = 0;
unsigned long lastWiFiAttemptAt = 0;
unsigned long lastSampleAt = 0;
unsigned long lastPrintAt = 0;

String bootReason;
bool stopButtonWasDown = false;

bool clockKnown() { return time(nullptr) > 1700000000; }  // set from the internet

void addEvent(const String& message, bool warning) {
  if (!clockKnown()) return;  // no time is better than a wrong time
  events[eventCount++ % 10] = "{\"ts\":" + String((uint32_t)time(nullptr)) + ",\"message\":\"" + message +
                              "\",\"warning\":" + (warning ? "true" : "false") + "}";
}

// =====================================================
// Pump
// =====================================================

void setRelay(bool on) {
  digitalWrite(RELAY_PIN, (on != RELAY_ACTIVE_LOW) ? HIGH : LOW);
}

// Runs in the esp_timer task, so it fires even while loop() waits on HTTP.
void onCutoff(void*) {
  setRelay(false);
  cutoffFired = true;
}

void startPump(const String& reason) {
  if (pumpOn) return;
  pumpOn = true;
  pumpReason = reason;
  pumpStartedAt = lastStartAt = millis();
  everRan = true;
  setRelay(true);
  esp_timer_start_once(cutoffTimer, (uint64_t)maxRuntimeS * 1000000ULL);
  Serial.println("PUMP ON  - " + reason);
  addEvent("Pump ON (" + reason + ")", false);
}

void stopPump(const String& reason) {
  setRelay(false);  // always, even if we think it is already off
  if (!pumpOn) return;
  esp_timer_stop(cutoffTimer);
  pumpOn = false;
  lastRunS = (millis() - pumpStartedAt) / 1000.0;
  lastStopReason = reason;
  runCount++;
  cooldownStartedAt = millis();
  if (pumpReason.startsWith("auto") && reason == "max runtime reached" && ++unansweredAutoRuns >= MAX_UNANSWERED_AUTO_RUNS) {
    unansweredAutoRuns = 0;
    autoMode = false;
    savePrefs();
    lastStopReason = reason + " " + String(MAX_UNANSWERED_AUTO_RUNS) +
                     " times in a row without reaching the target - Automatic mode turned OFF, check sensor, pump and water";
  }
  Serial.printf("PUMP OFF - %s (ran %.1f s)\n", lastStopReason.c_str(), lastRunS);
  addEvent("Pump OFF after " + String(lastRunS, 1) + " s - " + lastStopReason, lastStopReason != reason);
}

uint32_t cooldownLeftS() {
  unsigned long elapsed = millis() - cooldownStartedAt;
  unsigned long total = cooldownS * 1000UL;
  return elapsed >= total ? 0 : (total - elapsed + 999) / 1000;
}

// =====================================================
// Sensor
// =====================================================

bool sensorFault() {
  return faultText.length() > 0;
}

bool isCalibrated() {
  return calDry >= 0 && calWet >= 0 && abs(calDry - calWet) >= MIN_CAL_SPAN;
}

void readSensor() {
  long total = 0;
  for (int i = 0; i < 16; i++) total += analogRead(SOIL_PIN);
  raw = total / 16;
  moisturePct = NAN;

  if (raw <= ADC_FAULT_LOW) {
    faultText = "reading stuck at " + String(raw) + " - check sensor VCC and the AO wire to GPIO" + String(SOIL_PIN);
    return;
  }
  if (raw >= ADC_FAULT_HIGH && calDry < ADC_FAULT_HIGH) {
    faultText = "reading stuck at " + String(raw) +
                " (ADC max) - check AO/GND wiring; if this is your sensor's normal dry reading, save it as DRY";
    return;
  }
  if (isCalibrated()) {
    // Drier than DRY by a wide margin usually means the probe is out of the
    // soil; AUTO would otherwise water forever. Wetter than WET is just wet.
    int margin = abs(calDry - calWet) * 3 / 10;
    bool drierThanDry = calDry > calWet ? raw > calDry + margin : raw < calDry - margin;
    if (drierThanDry) {
      faultText = "reading " + String(raw) + " is drier than the DRY calibration (" + String(calDry) + ") - is the sensor out of the soil?";
      return;
    }
    moisturePct = constrain((float)(calDry - raw) * 100.0f / (float)(calDry - calWet), 0.0f, 100.0f);
  }
  faultText = "";
}

// =====================================================
// Control loop (all safety rules live here, not in the app)
// =====================================================

void runControl() {
  unsigned long now = millis();
  if (cutoffFired) {
    cutoffFired = false;
    stopPump("max runtime reached");
  }
  if (pumpOn && now - pumpStartedAt >= maxRuntimeS * 1000UL) stopPump("max runtime reached");  // backup for the timer

  if (sensorFault()) {
    stopPump("sensor fault");
    soilDry = false;
    return;
  }
  if (!autoMode) {
    if (pumpOn && now - lastLinkOkAt >= LINK_TIMEOUT_MS) stopPump("lost connection to the app");
    return;
  }
  // AUTO keeps running locally without the server/app.
  if (!isCalibrated()) {
    stopPump("not calibrated");
    return;
  }
  if (pumpOn) {
    if (moisturePct >= targetThreshold) {
      unansweredAutoRuns = 0;
      stopPump("target moisture reached");
    }
    return;
  }
  if (moisturePct >= dryThreshold) {
    soilDry = false;
    return;
  }
  if (!soilDry) {
    soilDry = true;
    drySince = now;
  }
  if (now - drySince >= DRY_CONFIRM_MS && cooldownLeftS() == 0) {
    soilDry = false;
    startPump("auto: soil dry");
  }
}

// =====================================================
// Commands (from the app via the server, the Serial Monitor, or the BOOT button)
// =====================================================

void savePrefs() {
  prefs.begin("irrigation", false);
  prefs.putBool("auto", autoMode);
  prefs.putFloat("dry", dryThreshold);
  prefs.putFloat("target", targetThreshold);
  prefs.putUInt("maxrun", maxRuntimeS);
  prefs.putUInt("cooldown", cooldownS);
  prefs.putInt("caldry", calDry);
  prefs.putInt("calwet", calWet);
  prefs.end();
}

void loadPrefs() {
  prefs.begin("irrigation", true);
  autoMode = prefs.getBool("auto", false);
  dryThreshold = prefs.getFloat("dry", 35);
  targetThreshold = prefs.getFloat("target", 55);
  maxRuntimeS = prefs.getUInt("maxrun", 10);
  cooldownS = prefs.getUInt("cooldown", 60);
  calDry = prefs.getInt("caldry", SOIL_DRY_RAW);
  calWet = prefs.getInt("calwet", SOIL_WET_RAW);
  prefs.end();
}

// Value of `key=value` in the server's plain-text reply, "" if absent.
String field(const String& body, const String& key) {
  String text = "\n" + body;
  int start = text.indexOf("\n" + key + "=");
  if (start < 0) return "";
  start += key.length() + 2;
  int end = text.indexOf('\n', start);
  String value = text.substring(start, end < 0 ? text.length() : end);
  value.trim();
  return value;
}

// Returns "ok" or "rejected: <reason>"; the app shows exactly this.
String applyCommand(const String& action, const String& body) {
  if (action == "stop") {
    autoMode = false;  // stays stopped until someone turns AUTO back on
    savePrefs();
    stopPump("emergency stop");
    return "ok";
  }
  if (action == "pump_off") {
    stopPump("turned off manually");
    return "ok";
  }
  if (action == "pump_on") {
    if (autoMode) return "rejected: switch to MANUAL first";
    if (sensorFault()) return "rejected: sensor fault - " + faultText;
    startPump("manual");
    return "ok";
  }
  if (action == "set_mode") {
    String mode = field(body, "mode");
    if (mode == "AUTO") {
      if (!isCalibrated()) return "rejected: calibrate DRY and WET first";
      autoMode = true;
      unansweredAutoRuns = 0;
    } else if (mode == "MANUAL") {
      if (autoMode) stopPump("switched to manual");
      autoMode = false;
    } else {
      return "rejected: unknown mode";
    }
    savePrefs();
    return "ok";
  }
  if (action == "set_config") {
    float dry = field(body, "dry").toFloat();
    float target = field(body, "target").toFloat();
    long maxRun = field(body, "max_runtime_s").toInt();
    long cooldown = field(body, "cooldown_s").toInt();
    if (!(dry >= 0 && target <= 100 && dry < target && maxRun >= 1 && maxRun <= 14400 && cooldown >= 0 && cooldown <= 3600)) {
      return "rejected: invalid settings";
    }
    dryThreshold = dry;
    targetThreshold = target;
    maxRuntimeS = maxRun;
    cooldownS = cooldown;
    savePrefs();
    return "ok";
  }
  if (action == "calibrate_dry" || action == "calibrate_wet") {
    // DRY may sit at the top rail (sensors that saturate when dry); WET never can.
    bool invalid = raw <= ADC_FAULT_LOW || (action == "calibrate_wet" && raw >= ADC_FAULT_HIGH);
    if (invalid) return "rejected: sensor reading invalid (" + String(raw) + ")";
    if (action == "calibrate_dry") {
      calDry = raw;
    } else {
      calWet = raw;
    }
    savePrefs();
    return "ok";
  }
  return "rejected: unknown action";
}

void checkStopButton() {
  bool down = digitalRead(STOP_BUTTON_PIN) == LOW;
  if (down && !stopButtonWasDown) Serial.println("BOOT button STOP: " + applyCommand("stop", ""));
  stopButtonWasDown = down;
}

// Serial Monitor (115200, "New Line"): on, off, stop, auto, manual, dry, wet, test
void checkSerial() {
  if (!Serial.available()) return;
  String line = Serial.readStringUntil('\n');
  line.trim();
  if (line.isEmpty()) return;
  if (line == "test") {
    // Relay test (README step 3, pump power disconnected): a 2 s pulse that
    // works even with a sensor fault, so the relay can be checked first.
    if (pumpOn) {
      Serial.println("> test: pump is running - stop it first");
      return;
    }
    Serial.println("> test: relay ON for 2 s");
    setRelay(true);
    delay(2000);
    setRelay(false);
    Serial.println("> test: relay OFF");
    return;
  }
  String action = line;
  if (line == "on") action = "pump_on";
  if (line == "off") action = "pump_off";
  if (line == "auto" || line == "manual") action = "set_mode";
  if (line == "dry") action = "calibrate_dry";
  if (line == "wet") action = "calibrate_wet";
  String body = String("mode=") + (line == "auto" ? "AUTO" : "MANUAL");
  Serial.println("> " + line + ": " + applyCommand(action, body));
}

// =====================================================
// Network
// =====================================================

String jsonStr(const String& value) {
  return value.length() ? "\"" + value + "\"" : String("null");
}

String soilStatus() {
  if (sensorFault() || isnan(moisturePct)) return "";
  return moisturePct < dryThreshold ? "DRY" : moisturePct < targetThreshold ? "NEEDS WATER" : "MOIST";
}

String statusJson() {
  unsigned long now = millis();
  String j = "{";
  j += "\"uptime_ms\":" + String(now);
  j += ",\"boot_reason\":" + jsonStr(bootReason);
  j += ",\"mode\":\"" + String(autoMode ? "AUTO" : "MANUAL") + "\"";
  j += ",\"pump_on\":" + String(pumpOn ? "true" : "false");
  j += ",\"pump_reason\":" + jsonStr(pumpOn ? pumpReason : "");
  j += ",\"pump_on_for_s\":" + String(pumpOn ? (now - pumpStartedAt) / 1000.0 : 0.0, 1);
  j += ",\"raw\":" + (raw < 0 ? String("null") : String(raw));
  j += ",\"moisture_pct\":" + (isnan(moisturePct) ? String("null") : String(moisturePct, 1));
  j += ",\"sensor_fault\":" + jsonStr(faultText);
  j += ",\"calibrated\":" + String(isCalibrated() ? "true" : "false");
  j += ",\"cal_dry\":" + (calDry < 0 ? String("null") : String(calDry));
  j += ",\"cal_wet\":" + (calWet < 0 ? String("null") : String(calWet));
  j += ",\"dry_threshold\":" + String(dryThreshold, 1);
  j += ",\"target_threshold\":" + String(targetThreshold, 1);
  j += ",\"max_runtime_s\":" + String(maxRuntimeS);
  j += ",\"cooldown_s\":" + String(cooldownS);
  j += ",\"cooldown_left_s\":" + String(cooldownLeftS());
  j += ",\"run_count\":" + String(runCount);
  j += ",\"last_run_s\":" + (lastRunS < 0 ? String("null") : String(lastRunS, 1));
  j += ",\"last_stop_reason\":" + jsonStr(lastStopReason);
  j += ",\"last_on_ago_s\":" + (everRan ? String((now - lastStartAt) / 1000) : String("null"));
  j += ",\"last_cmd_id\":" + jsonStr(lastCmdId);
  j += ",\"last_cmd_result\":" + jsonStr(lastCmdResult);
  j += ",\"online\":true,\"last_seen_s\":0,\"soil_status\":" + jsonStr(soilStatus());
  j += ",\"rssi\":" + String(WiFi.RSSI());
  j += "}";
  return j;
}

// A faulty or uncalibrated soil sensor is sent as null: never a made-up value.
String jsonNumber(float value) {
  return isnan(value) ? String("null") : String(value, 1);
}

String sensorJson() {
  return "{\"temperature\":" + jsonNumber(temperatureC) + ",\"humidity\":" + jsonNumber(humidityPct) +
         ",\"soil_moisture\":" + jsonNumber(sensorFault() ? NAN : moisturePct) + ",\"soil_raw\":" + String(raw) + "}";
}

// =====================================================
// The phone app, directly: the same addresses as the server (docs/api-contract.md)
// =====================================================

// The app always sends this header and a web page cannot, so no website opened on the phone can switch the pump.
// ponytail: the Wi-Fi password is the real lock; compare the key here if the network is shared with strangers.
bool fromApp() {
  if (web.hasHeader("X-API-Key")) {
    lastLinkOkAt = millis();
    return true;
  }
  web.send(403, "application/json", "{\"detail\":{\"error\":\"forbidden\",\"message\":\"Use the KrishiNirnay app.\"}}");
  return false;
}

String commandJson() {
  if (lastCmdId.isEmpty()) return "null";
  return "{\"id\":\"" + lastCmdId + "\",\"action\":\"" + lastCmdAction + "\",\"state\":\"" +
         (lastCmdResult == "ok" ? "acked" : "rejected") + "\",\"result\":" + jsonStr(lastCmdResult) + "}";
}

// One value out of a flat object like {"action":"set_mode","mode":"AUTO"}.
String jsonField(const String& body, const String& name) {
  int at = body.indexOf("\"" + name + "\"");
  if (at < 0) return "";
  at = body.indexOf(':', at) + 1;
  unsigned int end = at;
  while (end < body.length() && body[end] != ',' && body[end] != '}') end++;
  String value = body.substring(at, end);
  value.replace("\"", "");
  value.trim();
  return value;
}

void sendSensorsToApp() {
  if (fromApp()) web.send(200, "application/json", "{\"data\":" + sensorJson() + "}");
}

void sendStatusToApp() {
  if (!fromApp()) return;
  String list;
  for (int i = eventCount - 1; i >= 0 && i >= eventCount - 10; i--) {
    if (list.length()) list += ",";
    list += events[i % 10];
  }
  String lastOn = everRan && clockKnown() ? String((uint32_t)(time(nullptr) - (millis() - lastStartAt) / 1000)) : String("null");
  web.send(200, "application/json", "{\"device\":" + statusJson() + ",\"command\":" + commandJson() +
                                        ",\"last_pump_on_at\":" + lastOn + ",\"events\":[" + list + "]}");
}

void takeCommandFromApp() {
  if (!fromApp()) return;
  String body = web.arg("plain");
  String action = jsonField(body, "action");
  lastCmdResult = applyCommand(action, "mode=" + jsonField(body, "mode") + "\ndry=" + jsonField(body, "dry_threshold") +
                                           "\ntarget=" + jsonField(body, "target_threshold") +
                                           "\nmax_runtime_s=" + jsonField(body, "max_runtime_s") +
                                           "\ncooldown_s=" + jsonField(body, "cooldown_s"));
  lastCmdAction = lastCmdResult == "rejected: unknown action" ? String("unknown") : action;
  lastCmdId = "app" + String(millis());
  Serial.println("App command " + lastCmdAction + ": " + lastCmdResult);
  web.send(202, "application/json", commandJson());
}

void sendNotHere() {
  web.send(503, "application/json", "{\"detail\":{\"error\":\"needs_server\",\"message\":\"This needs the KrishiNirnay server.\"}}");
}

// =====================================================
// The server, when there is one
// =====================================================

void exchangeStatus() {
  HTTPClient http;
  if (!http.begin(serverBase + "/api/irrigation/device/status")) return;
  http.setConnectTimeout(1500);
  http.setTimeout(1500);
  http.addHeader("Content-Type", "application/json");
  int code = http.POST(statusJson());
  if (code == 200) {
    lastServerOkAt = lastLinkOkAt = millis();
    String reply = http.getString();
    String id = field(reply, "cmd_id");
    if (id.length() > 0 && id != lastCmdId) {  // same id again = already applied
      String action = field(reply, "action");
      lastCmdResult = applyCommand(action, reply);
      lastCmdAction = action;
      lastCmdId = id;
      statusDue = true;  // confirm right away
      Serial.println("App command " + action + ": " + lastCmdResult);
    }
  } else if (millis() - lastServerOkAt >= SERVER_LOST_MS) {
    Serial.printf("Server unreachable (HTTP %d) - searching again\n", code);
    serverBase = "";
    searchingSince = millis();
  }
  http.end();
}

// Keeps the existing dashboard (POST /api/sensor-data) working.
void sendLegacyReading() {
  HTTPClient http;
  if (!http.begin(serverBase + "/api/sensor-data")) return;
  http.setConnectTimeout(1500);
  http.setTimeout(1500);
  http.addHeader("Content-Type", "application/json");
  http.POST(sensorJson());
  http.end();
}

void answer(const String& message) {
  udp.beginPacket(udp.remoteIP(), udp.remotePort());
  udp.print(message);
  udp.endPacket();
}

// Answers the app's "where is the board?", and looks for a server. Non-blocking: replies are picked up on a later loop.
void serviceDiscovery(unsigned long now) {
  if (udp.parsePacket() > 0) {
    char buffer[128];
    int len = udp.read(buffer, sizeof(buffer) - 1);
    buffer[len > 0 ? len : 0] = '\0';
    String reply(buffer);
    reply.trim();
    const String prefix = "KRISHINIRNAY_SERVER:";
    const String me = WiFi.localIP().toString() + ":80";
    if (reply == "KRISHINIRNAY_DEVICE?") {
      answer("KRISHINIRNAY_DEVICE:" + me);
    } else if (reply == "KRISHINIRNAY_DISCOVER" && udp.remoteIP() != WiFi.localIP() && serverBase.isEmpty() &&
               now - searchingSince >= SERVER_SEARCH_MS) {
      answer(prefix + me);  // older apps only know this question; sensors and pump work for them too
    } else if (reply.startsWith(prefix) && !reply.endsWith(":80")) {
      serverBase = "http://" + reply.substring(prefix.length());
      lastServerOkAt = now;
      statusDue = true;
      Serial.println("Backend found: " + serverBase);
    }
    return;
  }
  if (serverBase.isEmpty() && now - lastDiscoveryAt >= DISCOVERY_INTERVAL_MS) {
    lastDiscoveryAt = now;
    udp.beginPacket(IPAddress(255, 255, 255, 255), DISCOVERY_PORT);
    udp.print("KRISHINIRNAY_DISCOVER");
    udp.endPacket();
  }
}

void serviceNetwork() {
  unsigned long now = millis();
  if (WiFi.status() != WL_CONNECTED) {
    udpReady = false;
    if (now - lastWiFiAttemptAt >= WIFI_RETRY_MS) {
      lastWiFiAttemptAt = now;
      WiFi.reconnect();
    }
    return;
  }
  if (!udpReady) {
    udpReady = udp.begin(DISCOVERY_PORT) == 1;
    searchingSince = now;
    web.begin();
    configTime(0, 0, "pool.ntp.org", "time.google.com");
    Serial.print("Wi-Fi connected, IP ");
    Serial.println(WiFi.localIP());
  }
  serviceDiscovery(now);
  web.handleClient();
  if (serverBase.isEmpty()) return;
  if (statusDue || now - lastStatusAt >= STATUS_INTERVAL_MS) {
    statusDue = false;
    lastStatusAt = now;
    exchangeStatus();
  }
  if (!serverBase.isEmpty() && now - lastLegacyAt >= LEGACY_SENSOR_INTERVAL_MS) {
    lastLegacyAt = now;
    sendLegacyReading();
  }
}

// =====================================================
// LED: fast blink = sensor fault, slow blink = no app and no server, steady = pump running
// =====================================================

void updateLed() {
  unsigned long now = millis();
  bool on;
  if (sensorFault()) {
    on = (now / 150) % 2;
  } else if (lastLinkOkAt == 0 || now - lastLinkOkAt >= SERVER_LOST_MS) {
    on = (now / 1000) % 2;
  } else {
    on = pumpOn;
  }
  digitalWrite(LED_PIN, on ? HIGH : LOW);
}

String resetReasonText() {
  switch (esp_reset_reason()) {
    case ESP_RST_POWERON: return "power on";
    case ESP_RST_BROWNOUT: return "brownout - supply voltage dipped, check pump power wiring";
    case ESP_RST_PANIC: return "crash";
    case ESP_RST_INT_WDT:
    case ESP_RST_TASK_WDT:
    case ESP_RST_WDT: return "watchdog";
    case ESP_RST_SW: return "software restart";
    case ESP_RST_EXT: return "reset button";
    default: return "other";
  }
}

void printStatus() {
  Serial.printf(
    "raw=%d moisture=%s mode=%s pump=%s cooldown=%us%s%s\n",
    raw,
    isnan(moisturePct) ? (isCalibrated() ? "--" : "uncalibrated") : (String(moisturePct, 1) + "%").c_str(),
    autoMode ? "AUTO" : "MANUAL",
    pumpOn ? "ON" : "OFF",
    cooldownLeftS(),
    sensorFault() ? " FAULT: " : "",
    faultText.c_str());
}

// =====================================================

void setup() {
  // Pump OFF before anything that can fail or take time.
  pinMode(RELAY_PIN, OUTPUT);
  setRelay(false);
  pinMode(LED_PIN, OUTPUT);
  pinMode(STOP_BUTTON_PIN, INPUT_PULLUP);

  Serial.begin(115200);
  Serial.setTimeout(50);
  bootReason = resetReasonText();
  loadPrefs();

  esp_timer_create_args_t timerArgs = {};
  timerArgs.callback = &onCutoff;
  timerArgs.name = "pump_cutoff";
  esp_timer_create(&timerArgs, &cutoffTimer);

  dht.begin();
  analogReadResolution(12);
  analogSetPinAttenuation(SOIL_PIN, ADC_11db);
  cooldownStartedAt = millis();  // no AUTO watering right after a restart (breaks brownout loops)

  const char* wanted[] = {"X-API-Key"};
  web.collectHeaders(wanted, 1);
  web.on("/api/latest-sensor", HTTP_GET, sendSensorsToApp);
  web.on("/v1/irrigation", HTTP_GET, sendStatusToApp);
  web.on("/v1/irrigation/commands", HTTP_POST, takeCommandFromApp);
  web.onNotFound(sendNotHere);

  WiFi.mode(WIFI_STA);
  WiFi.setSleep(false);
  WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
  lastWiFiAttemptAt = millis();

  Serial.println();
  Serial.println("==== KRISHINIRNAY IRRIGATION CONTROLLER ====");
  Serial.println("Boot reason: " + bootReason);
  Serial.println(String("Relay: active-") + (RELAY_ACTIVE_LOW ? "LOW" : "HIGH") + " - run the relay test in README.md before connecting pump power");
  Serial.printf("Mode %s | start below %.0f%% | stop at %.0f%% | max run %us | cooldown %us\n",
                autoMode ? "AUTO" : "MANUAL", dryThreshold, targetThreshold, maxRuntimeS, cooldownS);
  Serial.println(isCalibrated() ? "Calibrated: dry=" + String(calDry) + " wet=" + String(calWet)
                                : String("NOT calibrated - see README.md (type 'dry' / 'wet' here, or use the app)"));
  Serial.println("Serial commands: on, off, stop, auto, manual, dry, wet, test");
}

void loop() {
  unsigned long now = millis();
  checkStopButton();
  checkSerial();
  if (now - lastSampleAt >= SAMPLE_INTERVAL_MS) {
    lastSampleAt = now;
    readSensor();
  }
  if (lastAirAt == 0 || now - lastAirAt >= LEGACY_SENSOR_INTERVAL_MS) {
    lastAirAt = now;
    temperatureC = dht.readTemperature();
    humidityPct = dht.readHumidity();
  }
  runControl();
  updateLed();
  serviceNetwork();
  runControl();  // again right after any (blocking) network call or command
  if (now - lastPrintAt >= PRINT_INTERVAL_MS) {
    lastPrintAt = now;
    printStatus();
  }
  delay(10);
}
