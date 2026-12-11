// Copy this file to secrets.h (same folder) and fill it in. secrets.h is git-ignored.
#pragma once

#define WIFI_SSID "your-wifi-name"
#define WIFI_PASSWORD "your-wifi-password"

// Firebase console > Project settings > General > Web API key
#define FIREBASE_API_KEY "your-web-api-key"
// Firebase console > Realtime Database, without the "/" at the end. The same address as krishinirnay.rtdbUrl in local.properties.
#define DATABASE_URL "https://your-project-default-rtdb.firebaseio.com"

// An extra email/password account only for this device (Firebase console > Authentication > Add user).
// Never use the farmer's own login here.
#define DEVICE_EMAIL "pump-device@example.com"
#define DEVICE_PASSWORD "a-long-random-password"

// The farmer's user id (Firebase console > Authentication > User UID).
#define FARMER_UID "farmer-user-id"
