# SFS Auto Presensi (Android)

Kotlin Android app that performs **schedule-based automatic attendance** against the UNEJ SISTER API
(`https://api-sister.unej.ac.id/`), reverse-engineered from `reference/Sister for Teknik.apk`.

## Features
- Login with SISTER username/password (uses the same encrypted `streams` protocol as the APK).
- Fetches today's schedule from `/perkuliahan/kehadiranbytgl`.
- Schedules an exact alarm at each class start time (`jamperkuliahan`, Asia/Jakarta).
- At start time, re-fetches the schedule and submits attendance via `/perkuliahan/insertkehadiran`
  with `stsjenisabsensi=7` and the class's `ridruang`.
- Uses the campus coordinates hardcoded in the reference APK (`-8.1621359, 113.7210177`,
  sent as `longitude,latitude`) and the device's current public IP (`api.ipify.org`) and local IPv4.
- Skips classes that are already attended (`waktukehadiran` non-empty) or already submitted.
- Daily schedule refresh alarm at 00:02 + WorkManager 15-minute safety-net/refresh.
- Reschedules alarms after reboot/app update (`BootReceiver`).
- Reference-style blue UI: splash, login, home with profile card + menu grid + week strip + schedule
  cards, Presensi tab with stylized campus map and auto-attendance controls, and Akun profile tab.
- Shows today's schedule, permission state, and an in-app log.

## Build
Requires JDK 17+ and Android SDK (compileSdk 35). Set `sdk.dir` in `local.properties` or `ANDROID_HOME`.

```bash
./gradlew assembleDebug
# output: app/build/outputs/apk/debug/app-debug.apk
```

Unit tests:

```bash
./gradlew testDebugUnitTest
```

## Usage
1. Install the APK and open the app.
2. Grant notification permission and allow exact alarms (Akun → "Izin Notifikasi & Alarm" or Presensi → "Minta Izin").
3. Login with SISTER credentials.
4. Turn on "Auto Presensi" on the Presensi tab or Akun tab.
5. Keep the app installed (battery optimization exemption recommended for reliable alarms).

## Notes / Limitations
- No QR scanning or biometric prompt; submissions use the schedule-room flow (`stsjenisabsensi=7`),
  matching the APK's schedule-list attendance button.
- `idruang` uses `ridruang` from the schedule (falling back to `idruang`).
- No offline SQLite retry queue; failed submissions are retried by WorkManager up to 3 attempts.
- Campus network / gateway requirements enforced by the server still apply; the app only supplies
  the payload the APK supplies.
- Login encryption was verified against the live API with a dummy account (server returned
  `Data pengguna tidak ditemukan!`, confirming the encrypted `streams` format is accepted).

See `docs/REVERSE_ENGINEERING.md` for the full protocol notes.
