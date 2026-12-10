# Gold Alert — XAUTUSD Price Alert App (Android / Kotlin)

A personal native Android app (Kotlin, Jetpack Compose, Material 3) that monitors the **XAUTUSD** perpetual contract on **Delta Exchange India** in real time and rings a loud alarm the moment a price level is reached.

---

## Verified Delta Exchange India Endpoints

All endpoints, channels, and JSON keys are defined as constants at the top of `app/src/main/java/com/goldalert/app/DeltaClient.kt` (`DeltaApiConfig`):

- **REST Initial / Fallback**: `GET https://api.india.delta.exchange/v2/tickers/XAUTUSD`
  - Returns `{"success": true, "result": {"symbol": "XAUTUSD", "close": 3770.67, "mark_price": "3771.01542165", ...}}`
  - Note: `close` is a JSON number and `mark_price` is a JSON string; `DeltaClient` parses both safely.
- **Live WebSocket**: `wss://socket.india.delta.exchange` with channel `v2/ticker` and symbol `XAUTUSD`.
  - **Important live-verification note**: When tested live against Delta Exchange India, `wss://public-socket.india.delta.exchange` rejected `"v2/ticker"` with `{"channels":[{"error":"subscription forbidden on this invalid channel","name":"v2/ticker"}],"type":"subscriptions"}` (it only serves the compact `"ticker"` channel). Meanwhile, `wss://socket.india.delta.exchange` accepts unauthenticated `"v2/ticker"` subscriptions and streams full `close` and `mark_price` ticks immediately. `DeltaClient` uses `wss://socket.india.delta.exchange` by default and also supports parsing compact `"ticker"` payloads if you ever switch `DeltaApiConfig.WS_URL`.
- **No API keys, no Firebase, no login, no backend** — public market data only, with optional local Telegram Bot forwarding.

---

## Build & Install Steps

### Prerequisites
- **Android Studio Ladybug (2024.2.1) or newer** with JDK 17 (bundled with Android Studio)
- Android SDK Platform **34** (`compileSdk = 34`, `targetSdk = 34`, `minSdk = 28`)

### Option A: Run Directly via USB Debugging (Fastest)
1. On your **iQOO 9 Pro**:
   - Open **Settings → About phone → Software information**, tap **Build number** 7 times to unlock Developer options.
   - Open **Settings → System → Developer options** and turn **USB debugging** ON.
2. Open the `GoldAlert/` folder in **Android Studio** (`File → Open…` → select `GoldAlert`).
3. Wait for Gradle sync to finish (uses AGP `8.7.3`, Kotlin `2.0.21`, Gradle `8.9`, Compose BOM `2024.10.01`, OkHttp `4.12.0`).
4. Connect your iQOO 9 Pro via USB and accept the **Allow USB debugging** prompt on the phone.
5. Select your iQOO 9 Pro in the device dropdown and click **Run ▶**.

### Option B: Build a Sideloadable APK (Android Studio)
1. Open `GoldAlert/` in Android Studio.
2. Go to **Build → Build Bundle(s) / APK(s) → Build APK(s)** (or run `./gradlew assembleDebug` in Android Studio's Terminal once the wrapper is synced).
3. Copy `app/build/outputs/apk/debug/app-debug.apk` to your phone and tap it to install (allow "Install unknown apps" for Files/Chrome if prompted).

### Option C: Build the APK in the Cloud — No Android Studio Required (Free GitHub Actions)
1. Create a free (private or public) repository on [github.com](https://github.com).
2. Upload the contents of `GoldAlert/` (make sure `.github/workflows/build-apk.yml` is included).
3. Open the **Actions** tab in your repository and wait ~2 minutes for **Build Gold Alert APK** to finish.
4. Click the finished run and download **`GoldAlert-debug-apk`** under **Artifacts**, unzip it on your iQOO 9 Pro, and tap `app-debug.apk` to install.

---

## Required iQOO 9 Pro (FuntouchOS / OriginOS) Background Settings

FuntouchOS/OriginOS aggressively hibernates background processes after the screen turns off. Gold Alert includes a first-run guide with direct links, and you should verify all 5 items once:

1. **Notifications Permission (Android 13+)**: Allow `POST_NOTIFICATIONS` when prompted so the foreground monitor, loud alarm, and 60s feed-lost warning can appear.
2. **Battery Optimization → Unrestricted / High Background Power**:
   - **Settings → Battery → Background power consumption management → Gold Alert → Don't restrict** (or **Allow high background power usage**).
   - Also allow the system "Ignore battery optimizations" prompt from the in-app setup screen.
3. **Autostart**:
   - Open **iManager → App management → Autostart** (or **Settings → Apps → Gold Alert → Permissions → Autostart**) and enable **Gold Alert**.
4. **Lock in Recent Apps**:
   - Swipe up to open Recents, tap the **Gold Alert** icon / down-arrow at the top of its card, and tap **Lock** (padlock icon) so system memory cleanup will not swipe it away.
5. **Do Not Disturb (DND) Exception**:
   - Gold Alert plays on Android's `USAGE_ALARM` audio stream so it rings loudly even in Silent or Vibrate mode.
   - If you use Do Not Disturb while trading, verify **Settings → Sound & vibration → Do Not Disturb → Alarms & other interruptions → Alarms = ON**.

---

## Pre-Session Test Plan

Run this 15-minute verification before trusting Gold Alert with real capital:

1. **Live Feed & Price Basis Check**:
   - Open Gold Alert and toggle **Monitoring ON**.
   - Confirm status transitions `Connecting → Live` within ~2 seconds and the XAUTUSD price matches Delta Exchange India.
   - Switch between **Last traded** and **Mark price** and confirm the displayed price updates immediately.
2. **Close-Level Instant Trigger Test**:
   - Set an alert **2–3 points above** (or below) the current live price with a note like `"Test breakout"`.
   - Put the phone on **Silent / Vibrate** and **lock the screen**.
   - Wait for price to cross your level: confirm the loud alarm rings on the ALARM stream, vibrates strongly, shows your note in the notification, and stops when you tap **Dismiss** (or auto-stops after 60 seconds).
3. **10-Minute Screen-Off Reliability Test**:
   - Set an alert slightly away from market, lock the screen, unplug USB, and leave the phone untouched on your desk for **10 minutes**.
   - Wake the lock screen: confirm the persistent **"Gold Alert is ON"** notification is still showing a fresh live XAUTUSD price and `Live` status.
4. **Network Drop & Watchdog Test**:
   - Turn **Airplane Mode ON** while monitoring is ON.
   - Confirm status changes to `Reconnecting` immediately and, after **60 seconds**, the loud warning notification **"Price feed lost - alerts are NOT being checked"** appears.
   - Turn **Airplane Mode OFF**: confirm status returns to `Live` and the warning notification clears automatically.
5. **Telegram Test (Optional)**:
   - Open **Settings**, enter your Bot Token and Chat ID, and tap **Test** to confirm message delivery.

---

## Project Structure

- `app/src/main/java/com/goldalert/app/DeltaClient.kt` — Delta Exchange India REST + WebSocket client & top-level `DeltaApiConfig` constants
- `app/src/main/java/com/goldalert/app/Models.kt` — Data models & pure `AlertEvaluator` (direction detection, `>=`/`<=` crossing)
- `app/src/main/java/com/goldalert/app/AlertStore.kt` — `SharedPreferences` + `org.json` local storage
- `app/src/main/java/com/goldalert/app/AppState.kt` — Thread-safe `StateFlow` shared state between `AlertService` and Compose UI
- `app/src/main/java/com/goldalert/app/AlertService.kt` — `dataSync` foreground service, partial wake lock, network callback, 30s/60s watchdog, 5.5h auto-off
- `app/src/main/java/com/goldalert/app/AlarmController.kt` — `USAGE_ALARM` looping ringtone + vibration + 60s auto-stop
- `app/src/main/java/com/goldalert/app/TelegramNotifier.kt` — Optional Telegram Bot API sender
- `app/src/main/java/com/goldalert/app/MainActivity.kt` & `ui/` — Jetpack Compose Material 3 screens (`MainScreen`, `SettingsScreen`, `OnboardingScreen`)
