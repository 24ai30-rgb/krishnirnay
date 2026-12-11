// KrishiNirnay pump switch over the internet: ESP32 + relay, talks to the Firebase Realtime Database.
//
// It reads the farmer's order from pumps/{farmerId} and reports what the relay really does. The app decides WHEN to
// water; this sketch only makes sure that the pump stops:
//   * relay OFF at boot, and after a restart an old "ON" is never carried out
//   * relay OFF when the longest run time is over, even if loop() is stuck in a network call
//   * relay OFF when Wi-Fi or the database is gone for LINK_TIMEOUT_MS
//   * relay OFF when the power sensor says "no power" (optional sensor)
//   * relay OFF and mode MANUAL when the BOOT button is pressed
//   * an "ON" that arrives late is ignored
//
// README.md in this folder: wiring, setup, test plan. A licensed electrician must do the mains side.
// Fields and rules: docs/firebase-schema.md.

#include <WiFi.h>
#include <HTTPClient.h>
#include <NetworkClientSecure.h>
#include <driver/gpio.h>
#include <esp_timer.h>
#include "secrets.h"  // copy secrets.example.h

// ---------------- Pins ----------------
const int RELAY_PIN = 18;       // relay module IN
const int STOP_BUTTON_PIN = 0;  // on-board BOOT button = stop at the pump
const int POWER_PIN = -1;       // output of an ISOLATED mains detector module (HIGH = power). -1 = not fitted.

// Most relay modules switch ON when IN is pulled LOW. Confirm it with the relay test in README.md.
const bool RELAY_ACTIVE_LOW = true;

// ---------------- Times ----------------
const unsigned long POLL_MS = 4000;            // how often the order is read
const unsigned long REPORT_MS = 20000;         // "I am alive"; the app calls the device silent after 2 minutes
const unsigned long LINK_TIMEOUT_MS = 30000;   // no answer from the database for this long: pump OFF
const unsigned long TOKEN_MS = 50UL * 60000;   // the login is valid for 60 minutes
const unsigned long POWER_STEADY_MS = 5000;    // power must stay this long before the pump may start
const int64_t MAX_ORDER_AGE_MS = 60000;        // an older "ON" is ignored
const int64_t MAX_WAIT_AGE_MS = 24LL * 3600000;  // "when power returns" is forgotten after a day
const int DEFAULT_MAX_RUN_MIN = 60;
const int HARD_MAX_RUN_MIN = 240;

// ---------------- State ----------------
// guard() runs in the timer task and loop() in its own; `mux` protects what both change.
portMUX_TYPE mux = portMUX_INITIALIZER_UNLOCKED;
volatile bool pumpOn = false;
volatile unsigned long pumpStartedAt = 0;
volatile unsigned long maxRunMs = DEFAULT_MAX_RUN_MIN * 60000UL;
volatile unsigned long lastContactAt = 0;
volatile unsigned long powerSince = 0;  // 0 = no power now
volatile bool buttonPressed = false;
const char* volatile stopReason = "";   // names as in StopReason of the app

String idToken;
unsigned long tokenAt = 0;
unsigned long lastPollAt = 0;
unsigned long lastReportAt = 0;
bool reportedOn = false;
bool bootOrderSeen = false;
String handledOrder;  // commandAt of the order that was already carried out
bool selfTestOk = false;

// The farmer's order as read from the database.
struct Order {
  bool on;
  bool waitForPower;
  String at;    // commandAt, as text: only compared
  int64_t age;  // both times come from the server's clock, so this board needs no clock
};

NetworkClientSecure tls;
HTTPClient http;

// =====================================================
// Pump
// =====================================================

void setRelay(bool on) {
  gpio_set_level((gpio_num_t)RELAY_PIN, on != RELAY_ACTIVE_LOW);
}

void stopPump(const char* reason) {
  portENTER_CRITICAL(&mux);
  setRelay(false);  // always, even if we think it is already off
  if (pumpOn) {
    pumpOn = false;
    stopReason = reason;
  }
  portEXIT_CRITICAL(&mux);
}

void startPump() {
  portENTER_CRITICAL(&mux);
  pumpStartedAt = millis();
  stopReason = "";
  pumpOn = true;
  setRelay(true);
  portEXIT_CRITICAL(&mux);
}

bool hasPower() {
  return POWER_PIN < 0 || (powerSince != 0 && millis() - powerSince > POWER_STEADY_MS);
}

// Ten times a second, in the timer task: a hanging network call can't delay a stop.
void guard(void*) {
  const unsigned long now = millis();
  if (digitalRead(STOP_BUTTON_PIN) == LOW) {
    buttonPressed = true;
    stopPump("FARMER");
  }
  if (POWER_PIN >= 0) {
    if (digitalRead(POWER_PIN) == HIGH) {
      if (powerSince == 0) powerSince = now ? now : 1;
    } else {
      powerSince = 0;
      stopPump("NO_POWER");
    }
  }
  if (!pumpOn) return;
  // Signed: loop() may set these times a moment after `now` was read.
  if ((long)(now - pumpStartedAt) >= (long)maxRunMs) stopPump("MAX_TIME");
  else if ((long)(now - lastContactAt) >= (long)LINK_TIMEOUT_MS) stopPump("DEVICE_SILENT");
}

// =====================================================
// Database (REST over TLS, certificates are checked)
// =====================================================

// Value of a key in flat JSON like {"command":"ON","commandAt":17}; "" when missing.
// ponytail: no nesting, no escapes or commas inside values. True for every field used here; use ArduinoJson for more.
String field(const String& json, const char* key) {
  const String quoted = String("\"") + key + "\"";
  int at = json.indexOf(quoted);
  if (at < 0) return "";
  at = json.indexOf(':', at + quoted.length());
  if (at < 0) return "";
  int end = at + 1;
  while (end < (int)json.length() && json[end] != ',' && json[end] != '}') end++;
  String value = json.substring(at + 1, end);
  value.trim();
  if (value.startsWith("\"")) value = value.substring(1, value.length() - 1);
  return value == "null" ? "" : value;
}

// HTTP status, or a negative number when there was no answer.
int request(const char* method, const String& url, const String& body, String& answer) {
  http.setReuse(true);
  http.setConnectTimeout(8000);
  http.setTimeout(8000);
  if (!http.begin(tls, url)) return -1;
  http.addHeader("Content-Type", "application/json");
  const int code = http.sendRequest(method, body);
  answer = code > 0 ? http.getString() : "";
  http.end();
  return code;
}

bool login() {
  if (idToken.length() && millis() - tokenAt < TOKEN_MS) return true;
  String answer;
  const int code = request("POST", "https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=" FIREBASE_API_KEY,
                           "{\"email\":\"" DEVICE_EMAIL "\",\"password\":\"" DEVICE_PASSWORD "\",\"returnSecureToken\":true}", answer);
  idToken = code == 200 ? field(answer, "idToken") : "";
  tokenAt = millis();
  if (!idToken.length()) Serial.printf("Login failed (%d)\n", code);
  return idToken.length();
}

bool database(const char* method, const String& body, String& answer) {
  if (!login()) return false;
  const int code = request(method, String(DATABASE_URL "/pumps/" FARMER_UID ".json?auth=") + idToken, body, answer);
  if (code == 200) {
    lastContactAt = millis();
    return true;
  }
  if (code == 401) idToken = "";  // log in again next time
  Serial.printf("Database %s failed (%d)\n", method, code);
  return false;
}

bool report(bool on, const String& extra = "") {
  String body = String("{\"state\":\"") + (on ? "ON" : "OFF") + "\",\"lastSeen\":{\".sv\":\"timestamp\"},\"stopReason\":";
  const char* reason = on ? "" : stopReason;
  body += *reason ? String("\"") + reason + "\"" : String("null");
  if (POWER_PIN >= 0) body += String(",\"power\":") + (hasPower() ? "true" : "false");
  body += extra + "}";
  String answer;
  if (!database("PATCH", body, answer)) return false;
  reportedOn = on;
  lastReportAt = millis();
  return true;
}

// =====================================================
// Orders
// =====================================================

Order orderOf(const String& node) {
  Order o;
  o.on = field(node, "command") == "ON";
  o.waitForPower = field(node, "waitForPower") == "true";
  o.at = field(node, "commandAt");
  o.age = atoll(field(node, "lastSeen").c_str()) - atoll(o.at.c_str());
  return o;
}

// The only rule that switches the pump on.
bool mayStart(const Order& o, const String& handled, bool firstAfterBoot, bool power) {
  if (!o.on || !o.at.length() || !power) return false;
  if (o.waitForPower) return o.age <= MAX_WAIT_AGE_MS;
  return !firstAfterBoot && o.at != handled && o.age <= MAX_ORDER_AGE_MS;
}

void obey(const String& node) {
  const int minutes = field(node, "maxRunMinutes").toInt();
  maxRunMs = constrain(minutes > 0 ? minutes : DEFAULT_MAX_RUN_MIN, 1, HARD_MAX_RUN_MIN) * 60000UL;
  const Order o = orderOf(node);
  const bool first = !bootOrderSeen;
  bootOrderSeen = true;
  if (!o.on) {
    stopPump("FARMER");
    handledOrder = o.at;
    return;
  }
  if (pumpOn) return;
  if (mayStart(o, handledOrder, first, hasPower()) && selfTestOk) {
    // Told first, then switched: a pump that can't be reported doesn't start, and nothing flaps when the link is bad.
    if (!report(true, ",\"waitForPower\":false,\"startedAt\":{\".sv\":\"timestamp\"}")) return;
    handledOrder = o.at;
    startPump();
  } else if (first && !o.waitForPower) {
    handledOrder = o.at;
  }
}

// Checks the two pieces that could start the pump by mistake. The pump stays off if one is wrong.
bool selfTest() {
  const String node = "{\"command\":\"ON\",\"commandAt\":1000,\"lastSeen\":5000,\"maxRunMinutes\":30,\"waitForPower\":false}";
  Order fresh = orderOf(node);
  Order late = fresh, waiting = fresh, off = fresh;
  late.age = MAX_ORDER_AGE_MS + 1;
  waiting.waitForPower = true;
  waiting.age = 3600000;
  off.on = false;
  return field(node, "maxRunMinutes") == "30" && field(node, "missing") == "" && fresh.age == 4000
         && mayStart(fresh, "", false, true) && !mayStart(fresh, "1000", false, true) && !mayStart(fresh, "", true, true)
         && !mayStart(fresh, "", false, false) && !mayStart(late, "", false, true) && !mayStart(off, "", false, true)
         && mayStart(waiting, "", true, true) && !mayStart(waiting, "", true, false);
}

// =====================================================

void setup() {
  digitalWrite(RELAY_PIN, RELAY_ACTIVE_LOW ? HIGH : LOW);  // level first, so the relay doesn't click when the pin becomes an output
  pinMode(RELAY_PIN, OUTPUT);
  setRelay(false);
  pinMode(STOP_BUTTON_PIN, INPUT_PULLUP);
  if (POWER_PIN >= 0) pinMode(POWER_PIN, INPUT);
  Serial.begin(115200);

  selfTestOk = selfTest();
  Serial.println(selfTestOk ? "Self test OK" : "SELF TEST FAILED - the pump stays off");

  esp_timer_handle_t timer;
  const esp_timer_create_args_t args = {.callback = guard, .arg = nullptr, .dispatch_method = ESP_TIMER_TASK, .name = "guard", .skip_unhandled_events = true};
  ESP_ERROR_CHECK(esp_timer_create(&args, &timer));
  ESP_ERROR_CHECK(esp_timer_start_periodic(timer, 100000));

  tls.useBuiltinCACertBundle();
  WiFi.mode(WIFI_STA);
  WiFi.setAutoReconnect(true);
  WiFi.begin(WIFI_SSID, WIFI_PASSWORD);
}

void loop() {
  if (Serial.available()) {
    String word = Serial.readStringUntil('\n');
    word.trim();
    if (word == "test" && !pumpOn) {  // relay test, pump supply disconnected: see README.md
      setRelay(true);
      delay(2000);
      setRelay(false);
    } else if (word == "stop") {
      buttonPressed = true;
      stopPump("FARMER");
    }
  }
  if (WiFi.status() != WL_CONNECTED) {
    delay(200);
    return;
  }
  if (buttonPressed && report(false, ",\"command\":\"OFF\",\"waitForPower\":false,\"mode\":\"MANUAL\"")) buttonPressed = false;
  // The first report comes before the first order is read: its time stamp shows how old the order is.
  if (lastReportAt == 0 || reportedOn != pumpOn || millis() - lastReportAt >= REPORT_MS) report(pumpOn);
  const bool reportIsFresh = lastReportAt != 0 && millis() - lastReportAt < 2 * REPORT_MS;  // or the age of an order would be wrong
  if (reportIsFresh && !buttonPressed && millis() - lastPollAt >= POLL_MS) {
    lastPollAt = millis();
    String node;
    if (database("GET", "", node)) obey(node);
  }
  delay(50);
}
