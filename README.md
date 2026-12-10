# X-Guard

Local anti-theft and intrusion detection Android application built with Kotlin and Jetpack Compose.

## Features

- **Failed Unlock Detection:** Uses Android Device Administration (`XGuardDeviceAdminReceiver`) to monitor failed authentication attempts against configurable thresholds.
- **Silent Front Camera Capture:** Automatically captures front camera evidence via CameraX (`AndroidFrontCameraCaptureService`).
- **Location Snapshot:** Records device coordinates using Google Play Services Location (`AndroidLocationCaptureService`).
- **Encrypted Telegram Alerts:** Encrypts the Telegram bot token with Android Keystore (`TokenCipher`) and delivers formatted photo/location alerts via `WorkManager` (`TelegramAlertWorker`).
- **Gapless Security Alarm:** Plays looping max-volume alerts on `USAGE_ALARM` with 10 built-in OGG alarm tones (`alarm_01_police_siren` through `alarm_10_hi_lo_euro`) and notification stop control.
- **Local Intrusion History & Retention:** Stores events locally in Room (`XGuardDatabase`) with date filtering, multi-select deletion, and scheduled retention cleanup (`RetentionCleanupWorker`).

## Tech Stack

- **Language & UI:** Kotlin 2.2, Jetpack Compose (Material 3), Navigation Compose
- **Persistence:** Room (KSP), Jetpack DataStore Preferences
- **Background & Hardware:** WorkManager, CameraX, Play Services Location, Device Admin API
- **Testing:** JUnit 4, Robolectric, Kotlinx Coroutines Test, Turbine, Compose UI Test

## Build & Testing

1. Clone the repository and open it in Android Studio (JDK 21 required).
2. Run unit tests:
   ```bash
   ./gradlew testDebugUnitTest
   ```
3. *(Optional)* For release signing, copy `keystore.properties.example` to `keystore.properties` (ignored by Git) and fill in your keystore path and credentials:
   ```bash
   ./gradlew assembleRelease
   ```

## License

This project is licensed under the MIT License — see [LICENSE](LICENSE).
