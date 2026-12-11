// KRISHINIRNAY - ESP32-S3: sensors + motor + app control, sab ek hi file mein
// Phone app seedha is board se judti hai: board ke apne Wi-Fi "KrishiNirnay" par, ya phone ke hotspot par.
// Internet ya laptop ki zaroorat nahi. Laptop ho to use bhi data milta hai.
#include <WiFi.h>
#include <WiFiUdp.h>
#include <WebServer.h>
#include <HTTPClient.h>
#include <Preferences.h>
#include <esp_timer.h>
#include <DHT.h>

// ---------- Wi-Fi ----------
// secrets.example.h ko copy karke secrets.h banao aur usme hotspot ka naam/password aur
// board ke apne Wi-Fi ka password likho. secrets.h git mein nahi jaata.
// Koi IP likhne ki zaroorat nahi: app board ko khud dhoondh leti hai.
// ESP32 ka apna Wi-Fi (OWN_WIFI_NAME): hotspot ya internet na ho tab bhi phone isse jud kar live data dekhta hai.
#include "secrets.h"

// ---------- Pins (ESP32-S3) ----------
#define SOIL_PIN 4
#define DHT_PIN 5
#define DHT_TYPE DHT11
#define RELAY_PIN 18
#define RED_LED_PIN 16
#define STOP_BUTTON_PIN 0   // board ka BOOT button = emergency STOP

// Active LOW relay. Relay ulta chale to in dono ko aapas mein badal do.
const int RELAY_ON = LOW;
const int RELAY_OFF = HIGH;

// ---------- Settings (app se bhi badal sakte ho, board yaad rakhta hai) ----------
int soilDryRaw = 4095;          // sukhe probe ki reading
int soilWetRaw = 1565;          // geele probe ki reading
float motorOnBelow = 35;        // AUTO: isse kam nami par motor ON
float motorOffAbove = 45;       // AUTO: itni nami par motor OFF
uint32_t maxRunSeconds = 10;    // motor isse zyada kabhi nahi chalegi
uint32_t cooldownSeconds = 60;  // AUTO mein do baar chalne ke beech ka gap
const uint32_t LINK_LOST_MS = 120000;  // MANUAL: app itni der gayab rahe to motor band

DHT dht(DHT_PIN, DHT_TYPE);
Preferences prefs;
WiFiUDP udp;
WebServer web(80);
esp_timer_handle_t cutoffTimer;

// ---------- Sensor values ----------
int soilRaw = 0;
float moisture = NAN;           // NAN = sahi reading nahi hai
float temperature = NAN;
float humidity = NAN;
bool soilFault = true;

// ---------- Motor ----------
bool autoMode = false;          // restart ke baad hamesha MANUAL
bool motorOn = false;
String startReason, stopReason;
unsigned long startedAt = 0, stoppedAt = 0, drySince = 0;
uint32_t runCount = 0;
float lastRunSeconds = -1;
int autoRunsWithoutResult = 0;

// ---------- App aur laptop ----------
String server;                  // laptop "http://ip:port", mile to theek, na mile to bhi theek
bool hotspotReady = false;
String lastCommandId, lastCommandAction, lastCommandResult;
unsigned long lastLinkOk = 0;   // app ya laptop se aakhri baat
unsigned long lastServerOk = 0, lastStatus = 0, lastData = 0, lastSearch = 0, searchSince = 0;
unsigned long lastAnnounce = 0, lastWiFiTry = 0, lastRead = 0, lastAirRead = 0, lastPrint = 0;

// Aakhri 10 ghatnayein, app ki list ke liye (JSON).
String events[10];
int eventCount = 0;

bool clockKnown() { return time(nullptr) > 1700000000; }   // time internet se aata hai

void addEvent(const String& message, bool warning) {
  if (!clockKnown()) return;    // galat time dikhane se accha, na dikhao
  events[eventCount++ % 10] = "{\"ts\":" + String((uint32_t)time(nullptr)) + ",\"message\":\"" + message +
                              "\",\"warning\":" + (warning ? "true" : "false") + "}";
}

// ==========================================
// MOTOR
// ==========================================

// Hardware timer: Wi-Fi atak jaaye tab bhi motor time par band hoti hai.
void onCutoff(void*) {
  digitalWrite(RELAY_PIN, RELAY_OFF);
}

void startMotor(const String& reason) {
  if (motorOn) return;
  motorOn = true;
  startReason = reason;
  startedAt = millis();
  digitalWrite(RELAY_PIN, RELAY_ON);
  digitalWrite(RED_LED_PIN, HIGH);
  esp_timer_start_once(cutoffTimer, (uint64_t)maxRunSeconds * 1000000ULL);
  Serial.println("MOTOR ON  - " + reason);
  addEvent("Pump ON (" + reason + ")", false);
}

void stopMotor(const String& reason) {
  digitalWrite(RELAY_PIN, RELAY_OFF);
  digitalWrite(RED_LED_PIN, LOW);
  if (!motorOn) return;
  esp_timer_stop(cutoffTimer);
  motorOn = false;
  stoppedAt = millis();
  lastRunSeconds = (stoppedAt - startedAt) / 1000.0;
  stopReason = reason;
  runCount++;
  Serial.println("MOTOR OFF - " + reason);
  addEvent("Pump OFF after " + String(lastRunSeconds, 1) + " s - " + reason, false);
}

void controlMotor() {
  unsigned long now = millis();

  if (motorOn && now - startedAt >= maxRunSeconds * 1000UL) {
    bool wasAuto = startReason.startsWith("auto");
    stopMotor("max runtime reached");
    // 3 baar chalne par bhi mitti geeli nahi hui: paani nahi pahunch raha ya probe bahar hai.
    if (wasAuto && ++autoRunsWithoutResult >= 3) {
      autoMode = false;
      stopReason = "soil still dry after 3 runs - Automatic mode turned OFF, check sensor, pump and water";
      addEvent(stopReason, true);
    }
  }

  if (!autoMode) {
    if (motorOn && now - lastLinkOk >= LINK_LOST_MS) stopMotor("lost connection to the app");
    return;
  }

  if (soilFault || isnan(moisture)) {
    stopMotor("sensor fault");
    drySince = 0;
    return;
  }
  if (motorOn) {
    if (moisture >= motorOffAbove) {
      autoRunsWithoutResult = 0;
      stopMotor("target moisture reached");
    }
    return;
  }
  if (moisture >= motorOnBelow) {
    drySince = 0;
    return;
  }
  if (drySince == 0) drySince = now;
  if (now - drySince >= 3000 && now - stoppedAt >= cooldownSeconds * 1000UL) startMotor("auto: soil dry");
}

// ==========================================
// SENSORS
// ==========================================

void readSensors() {
  long total = 0;
  for (int i = 0; i < 10; i++) {
    total += analogRead(SOIL_PIN);
    delay(2);
  }
  soilRaw = total / 10;
  soilFault = soilRaw <= 10;    // 0 = VCC ya AO wire nikla hua hai
  bool calibrated = abs(soilDryRaw - soilWetRaw) >= 200;
  moisture = (soilFault || !calibrated)
      ? NAN
      : constrain((soilDryRaw - soilRaw) * 100.0f / (soilDryRaw - soilWetRaw), 0.0f, 100.0f);
}

void readAir() {
  temperature = dht.readTemperature();
  humidity = dht.readHumidity();
}

// ==========================================
// COMMANDS FROM THE APP
// ==========================================

void saveSettings() {
  prefs.begin("krishi", false);
  prefs.putInt("dryRaw", soilDryRaw);
  prefs.putInt("wetRaw", soilWetRaw);
  prefs.putFloat("onBelow", motorOnBelow);
  prefs.putFloat("offAbove", motorOffAbove);
  prefs.putUInt("maxRun", maxRunSeconds);
  prefs.putUInt("cooldown", cooldownSeconds);
  prefs.end();
}

void loadSettings() {
  prefs.begin("krishi", false);
  soilDryRaw = prefs.getInt("dryRaw", soilDryRaw);
  soilWetRaw = prefs.getInt("wetRaw", soilWetRaw);
  motorOnBelow = prefs.getFloat("onBelow", motorOnBelow);
  motorOffAbove = prefs.getFloat("offAbove", motorOffAbove);
  maxRunSeconds = prefs.getUInt("maxRun", maxRunSeconds);
  cooldownSeconds = prefs.getUInt("cooldown", cooldownSeconds);
  prefs.end();
}

// Server ka jawab "naam=value" lines mein aata hai.
String field(const String& body, const String& name) {
  String text = "\n" + body;
  int start = text.indexOf("\n" + name + "=");
  if (start < 0) return "";
  start += name.length() + 2;
  int end = text.indexOf('\n', start);
  String value = text.substring(start, end < 0 ? text.length() : end);
  value.trim();
  return value;
}

String applyCommand(const String& action, const String& body) {
  if (action == "pump_on") {
    if (autoMode) return "rejected: switch to MANUAL first";
    startMotor("manual");
    return "ok";
  }
  if (action == "pump_off") {
    stopMotor("turned off manually");
    return "ok";
  }
  if (action == "stop") {
    autoMode = false;
    stopMotor("emergency stop");
    return "ok";
  }
  if (action == "set_mode") {
    if (field(body, "mode") == "AUTO") {
      if (isnan(moisture)) return "rejected: no valid soil reading";
      autoMode = true;
      autoRunsWithoutResult = 0;
    } else {
      if (autoMode) stopMotor("switched to manual");
      autoMode = false;
    }
    return "ok";
  }
  if (action == "set_config") {
    float low = field(body, "dry").toFloat();
    float high = field(body, "target").toFloat();
    long run = field(body, "max_runtime_s").toInt();
    long gap = field(body, "cooldown_s").toInt();
    if (low < 0 || high > 100 || low >= high || run < 1 || run > 14400 || gap < 0 || gap > 3600) return "rejected: invalid settings";
    stopMotor("settings changed");
    motorOnBelow = low;
    motorOffAbove = high;
    maxRunSeconds = run;
    cooldownSeconds = gap;
    saveSettings();
    return "ok";
  }
  if (action == "calibrate_dry" || action == "calibrate_wet") {
    if (soilFault) return "rejected: sensor reading invalid";
    if (action == "calibrate_dry") soilDryRaw = soilRaw;
    else soilWetRaw = soilRaw;
    saveSettings();
    return "ok";
  }
  return "rejected: unknown action";
}

// ==========================================
// STATUS (app aur laptop dono ko yahi jaata hai)
// ==========================================

String number(float value) { return isnan(value) ? String("null") : String(value, 1); }
String text(const String& value) { return value.length() ? "\"" + value + "\"" : String("null"); }

String soilStatus() {
  if (isnan(moisture)) return "";
  return moisture < motorOnBelow ? "DRY" : moisture < motorOffAbove ? "NEEDS WATER" : "MOIST";
}

String statusJson() {
  unsigned long now = millis();
  unsigned long sinceStop = (now - stoppedAt) / 1000;
  String j = "{\"uptime_ms\":" + String(now);
  j += ",\"boot_reason\":\"restart\"";
  j += ",\"mode\":\"" + String(autoMode ? "AUTO" : "MANUAL") + "\"";
  j += ",\"pump_on\":" + String(motorOn ? "true" : "false");
  j += ",\"pump_reason\":" + text(motorOn ? startReason : String(""));
  j += ",\"pump_on_for_s\":" + String(motorOn ? (now - startedAt) / 1000.0 : 0.0, 1);
  j += ",\"raw\":" + String(soilRaw);
  j += ",\"moisture_pct\":" + number(moisture);
  j += ",\"sensor_fault\":" + text(soilFault ? String("soil reading is 0 - check sensor VCC and the AO wire to GPIO4") : String(""));
  j += ",\"calibrated\":" + String(abs(soilDryRaw - soilWetRaw) >= 200 ? "true" : "false");
  j += ",\"cal_dry\":" + String(soilDryRaw);
  j += ",\"cal_wet\":" + String(soilWetRaw);
  j += ",\"dry_threshold\":" + String(motorOnBelow, 1);
  j += ",\"target_threshold\":" + String(motorOffAbove, 1);
  j += ",\"max_runtime_s\":" + String(maxRunSeconds);
  j += ",\"cooldown_s\":" + String(cooldownSeconds);
  j += ",\"cooldown_left_s\":" + String(sinceStop >= cooldownSeconds ? 0 : cooldownSeconds - sinceStop);
  j += ",\"run_count\":" + String(runCount);
  j += ",\"last_run_s\":" + (lastRunSeconds < 0 ? String("null") : String(lastRunSeconds, 1));
  j += ",\"last_stop_reason\":" + text(stopReason);
  j += ",\"last_on_ago_s\":" + (startedAt == 0 ? String("null") : String((now - startedAt) / 1000));
  j += ",\"last_cmd_id\":" + text(lastCommandId);
  j += ",\"last_cmd_result\":" + text(lastCommandResult);
  j += ",\"online\":true,\"last_seen_s\":0,\"soil_status\":" + text(soilStatus());
  j += ",\"rssi\":" + String(WiFi.RSSI()) + "}";
  return j;
}

String sensorJson() {
  return "{\"soil_raw\":" + String(soilRaw) + ",\"soil_moisture\":" + number(moisture) +
         ",\"temperature\":" + number(temperature) + ",\"humidity\":" + number(humidity) + "}";
}

// ==========================================
// PHONE APP (seedha, bina laptop)
// ==========================================

// Kisi website ko motor chalane se rokta hai: app yeh header hamesha bhejti hai, browser ka page nahi bhej sakta.
// ponytail: asli taala hotspot ka password hai; alag password chahiye to yahan key check karo.
bool fromApp() {
  if (web.hasHeader("X-API-Key")) {
    lastLinkOk = millis();
    return true;
  }
  web.send(403, "application/json", "{\"detail\":{\"error\":\"forbidden\",\"message\":\"Use the KrishiNirnay app.\"}}");
  return false;
}

String commandJson() {
  if (lastCommandId.isEmpty()) return "null";
  return "{\"id\":\"" + lastCommandId + "\",\"action\":\"" + lastCommandAction + "\",\"state\":\"" +
         (lastCommandResult == "ok" ? "acked" : "rejected") + "\",\"result\":" + text(lastCommandResult) + "}";
}

// {"action":"set_mode","mode":"AUTO"} mein se ek value nikalta hai.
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
  String lastOn = (startedAt == 0 || !clockKnown()) ? String("null")
                                                    : String((uint32_t)(time(nullptr) - (millis() - startedAt) / 1000));
  web.send(200, "application/json", "{\"device\":" + statusJson() + ",\"command\":" + commandJson() +
                                        ",\"last_pump_on_at\":" + lastOn + ",\"events\":[" + list + "]}");
}

void takeCommandFromApp() {
  if (!fromApp()) return;
  String body = web.arg("plain");
  String action = jsonField(body, "action");
  String fields = "mode=" + jsonField(body, "mode") + "\ndry=" + jsonField(body, "dry_threshold") +
                  "\ntarget=" + jsonField(body, "target_threshold") + "\nmax_runtime_s=" + jsonField(body, "max_runtime_s") +
                  "\ncooldown_s=" + jsonField(body, "cooldown_s");
  lastCommandResult = applyCommand(action, fields);
  lastCommandAction = lastCommandResult == "rejected: unknown action" ? String("unknown") : action;
  lastCommandId = "app" + String(millis());
  Serial.println("App command " + lastCommandAction + ": " + lastCommandResult);
  web.send(202, "application/json", commandJson());
}

void sendNotHere() {
  web.send(503, "application/json", "{\"detail\":{\"error\":\"needs_server\",\"message\":\"This needs the KrishiNirnay server.\"}}");
}

// ==========================================
// LAPTOP (ho to)
// ==========================================

int post(const String& path, const String& json, String& reply) {
  HTTPClient http;
  http.setConnectTimeout(1500);
  http.setTimeout(1500);
  if (!http.begin(server + path)) return -1;
  http.addHeader("Content-Type", "application/json");
  int code = http.POST(json);
  if (code == 200) reply = http.getString();
  http.end();
  return code;
}

// Har second: motor ki haalat bhejo, app ka command wapas lo.
void sendStatusToLaptop() {
  String reply;
  int code = post("/api/irrigation/device/status", statusJson(), reply);
  if (code == 200) {
    lastServerOk = lastLinkOk = millis();
    String id = field(reply, "cmd_id");
    if (id.length() && id != lastCommandId) {
      String action = field(reply, "action");
      lastCommandResult = applyCommand(action, reply);
      lastCommandAction = action;
      lastCommandId = id;
      lastStatus = 0;           // turant confirm karo
      Serial.println("App command (laptop se) " + action + ": " + lastCommandResult);
    }
  } else if (millis() - lastServerOk >= 10000) {
    Serial.println("Laptop chala gaya (HTTP " + String(code) + "). App seedha board se chalti rahegi.");
    server = "";
    searchSince = millis();
  }
}

// Har 5 second: sensor ki values Live Monitoring ke liye.
void sendSensorsToLaptop() {
  String reply;
  int code = post("/api/sensor-data", sensorJson(), reply);
  if (code != 200) Serial.println("Sensor data HTTP code: " + String(code));
}

// ==========================================
// KAUN KAHAN HAI (UDP 4210)
// ==========================================

void answer(const String& message) {
  udp.beginPacket(udp.remoteIP(), udp.remotePort());
  udp.print(message);
  udp.endPacket();
}

// Jawab mein board ka wahi pata jo sawaal wale network par chalta hai: apna Wi-Fi (192.168.4.1) ya hotspot.
String myAddressFor(IPAddress asker) {
  IPAddress own = WiFi.softAPIP();
  bool onOwnWifi = asker[0] == own[0] && asker[1] == own[1] && asker[2] == own[2];
  return (onOwnWifi ? own : WiFi.localIP()).toString() + ":80";
}

void serviceDiscovery() {
  if (udp.parsePacket() > 0) {
    String me = myAddressFor(udp.remoteIP());
    String message = udp.readString();
    message.trim();
    if (message == "KRISHINIRNAY_DEVICE?") {
      answer("KRISHINIRNAY_DEVICE:" + me);              // app: "board kahan hai?"
    } else if (message == "KRISHINIRNAY_DISCOVER" && udp.remoteIP() != WiFi.localIP() && udp.remoteIP() != WiFi.softAPIP() &&
               server.isEmpty() &&
               millis() - searchSince >= 8000) {
      answer("KRISHINIRNAY_SERVER:" + me);              // laptop nahi hai: purani app ko bhi board hi jawab de
    } else if (message.startsWith("KRISHINIRNAY_SERVER:") && !message.endsWith(":80")) {
      server = "http://" + message.substring(20);
      lastServerOk = millis();
      Serial.println("Laptop mil gaya: " + server);
    }
  }
  if (server.isEmpty() && millis() - lastSearch >= 3000) {
    lastSearch = millis();
    udp.beginPacket(IPAddress(255, 255, 255, 255), 4210);
    udp.print("KRISHINIRNAY_DISCOVER");
    udp.endPacket();
  }
}

// Har 2 second board batata hai "main yahan hoon". App sirf sunti hai, isliye phone ka hotspot,
// board ka apna Wi-Fi ya ghar ka router, kahin bhi bina IP likhe mil jaata hai.
void announce() {
  if (millis() - lastAnnounce < 2000) return;
  lastAnnounce = millis();
  udp.beginPacket(WiFi.softAPBroadcastIP(), 4210);
  udp.print("KRISHINIRNAY_DEVICE:" + WiFi.softAPIP().toString() + ":80");
  udp.endPacket();
  if (WiFi.status() != WL_CONNECTED) return;
  udp.beginPacket(WiFi.broadcastIP(), 4210);
  udp.print("KRISHINIRNAY_DEVICE:" + WiFi.localIP().toString() + ":80");
  udp.endPacket();
}

void serviceNetwork() {
  unsigned long now = millis();
  serviceDiscovery();
  announce();
  web.handleClient();

  if (WiFi.status() != WL_CONNECTED) {
    hotspotReady = false;
    // Hotspot dhoondhte waqt ESP32 channel badalta hai aur apne Wi-Fi par juda phone toot jaata hai:
    // isliye sirf tab dhoondho jab koi phone apne Wi-Fi par nahi hai.
    if (WiFi.softAPgetStationNum() == 0 && now - lastWiFiTry >= 30000) {
      lastWiFiTry = now;
      Serial.println("Hotspot dhoondh raha hoon...");
      WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
    }
  } else if (!hotspotReady) {
    hotspotReady = true;
    searchSince = now;
    configTime(0, 0, "pool.ntp.org", "time.google.com");
    Serial.println("Hotspot se juda, ESP32 IP: " + WiFi.localIP().toString() + " - ab phone mein app kholo");
  }
  if (server.isEmpty()) return;
  if (lastStatus == 0 || now - lastStatus >= 1000) {
    lastStatus = now;
    sendStatusToLaptop();
  }
  if (!server.isEmpty() && now - lastData >= 5000) {
    lastData = now;
    sendSensorsToLaptop();
  }
}

// ==========================================
// SETUP + LOOP
// ==========================================

void setup() {
  pinMode(RELAY_PIN, OUTPUT);
  digitalWrite(RELAY_PIN, RELAY_OFF);   // sabse pehle motor OFF
  pinMode(RED_LED_PIN, OUTPUT);
  pinMode(STOP_BUTTON_PIN, INPUT_PULLUP);

  Serial.begin(115200);
  delay(1000);
  Serial.println("\n===== KRISHINIRNAY ESP32-S3 (soil GPIO4, relay GPIO18) =====");

  esp_timer_create_args_t timer = {};
  timer.callback = &onCutoff;
  esp_timer_create(&timer, &cutoffTimer);

  analogReadResolution(12);
  analogSetPinAttenuation(SOIL_PIN, ADC_11db);
  dht.begin();
  loadSettings();
  stoppedAt = millis();

  const char* wanted[] = {"X-API-Key"};
  web.collectHeaders(wanted, 1);
  web.on("/api/latest-sensor", HTTP_GET, sendSensorsToApp);
  web.on("/v1/irrigation", HTTP_GET, sendStatusToApp);
  web.on("/v1/irrigation/commands", HTTP_POST, takeCommandFromApp);
  web.onNotFound(sendNotHere);

  WiFi.mode(WIFI_AP_STA);
  WiFi.softAP(OWN_WIFI_NAME, OWN_WIFI_PASSWORD);
  WiFi.setSleep(false);
  WiFi.setAutoReconnect(false);   // dobara koshish serviceNetwork() khud karta hai
  WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
  lastWiFiTry = millis();
  udp.begin(4210);
  web.begin();
  searchSince = millis();
  Serial.println("ESP32 ka apna Wi-Fi: " + String(OWN_WIFI_NAME) + "  password: " + OWN_WIFI_PASSWORD +
                 "  (phone ko isse jodo, ya phone ka hotspot " + WIFI_SSID + " ON rakho)");
}

void loop() {
  if (digitalRead(STOP_BUTTON_PIN) == LOW && (motorOn || autoMode)) applyCommand("stop", "");

  if (millis() - lastRead >= 500) {
    lastRead = millis();
    readSensors();
  }
  if (lastAirRead == 0 || millis() - lastAirRead >= 5000) {
    lastAirRead = millis();
    readAir();
  }
  controlMotor();
  serviceNetwork();
  controlMotor();

  if (millis() - lastPrint >= 5000) {
    lastPrint = millis();
    Serial.println("raw=" + String(soilRaw) + " moisture=" + number(moisture) + "% temp=" + number(temperature) +
                   "C humidity=" + number(humidity) + "% mode=" + (autoMode ? "AUTO" : "MANUAL") +
                   " motor=" + (motorOn ? "ON" : "OFF") + " app=" + (lastLinkOk && millis() - lastLinkOk < 10000 ? "judi hai" : "nahi judi") +
                   " hotspot=" + (hotspotReady ? "haan" : "nahi") + " apne-wifi-par-phone=" + String(WiFi.softAPgetStationNum()) +
                   " laptop=" + (server.isEmpty() ? "nahi" : "haan"));
  }
  delay(10);
}
