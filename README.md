# SFS AutoPresensi

Schedule-based automatic attendance client for the UNEJ SISTER API
(`https://api-sister.unej.ac.id/`), reverse-engineered from `reference/Sister for Teknik.apk`.

Two implementations are in this repository:

- **`app/`** — native Kotlin Android app (full background alarm + WorkManager support).
- **`flutter_app/`** — cross-platform Flutter scaffold targeting Android, iOS, Windows, macOS, and Linux
  with the same encrypted API protocol, schedule logic, login, and auto-attendance setting.

## Features
- Login with SISTER username/password (uses the same encrypted `streams` protocol as the APK).
- Fetches today's schedule from `/perkuliahan/kehadiranbytgl`.
- Schedules an exact alarm at each class start time (`jamperkuliahan`, Asia/Jakarta).
- At start time, re-fetches the schedule and submits attendance via `/perkuliahan/insertkehadiran`
  with `stsjenisabsensi=7` and the class's `ridruang`.
- Uses the campus coordinates hardcoded in the reference APK (`-8.1621359, 113.7210177`,
  sent as `longitude,latitude`) and the device's current public IP (`api.ipify.org`) and local IPv4.
- Skips classes that are already attended (`waktukehadiran` non-empty) or already submitted.
- Selective auto attendance: users choose which classes are auto-attended using either:
  1. **Class ID (`idkelas`)** — matches every schedule row with that class ID (preferred; survives
     room/time changes). Users can pick IDs from the fetched schedule or add them manually; no extra
     API key is required because the SISTER login token already gives access to the schedule.
  2. **Weekday + session time range** — matches only the selected weekday and start-end time
     (for example Tuesday 08:50-10:30, not Tuesday 15:10-17:00). This is the backup method; if the
     schedule changes time, the selection stops matching and must be updated or checked in manually.
- If no class ID or weekday/session is selected, auto attendance is effectively disabled.
- Daily schedule refresh alarm at 00:02 + WorkManager 15-minute safety-net/refresh.
- Reschedules alarms after reboot/app update (`BootReceiver`).
- Reference-style blue UI: splash, login, home with profile card + menu grid + week strip + schedule
  cards, Presensi tab with stylized campus map and auto-attendance controls, and Akun profile tab.
- Shows today's schedule, permission state, and an in-app log.

## Build — Native Android (`app/`)
Requires JDK 17+ and Android SDK (compileSdk 35). Set `sdk.dir` in `local.properties` or `ANDROID_HOME`.

```bash
./gradlew assembleDebug
# output: app/build/outputs/apk/debug/app-debug.apk
```

Unit tests:

```bash
./gradlew testDebugUnitTest
```

## Build — Flutter cross-platform (`flutter_app/`)

Requires Flutter 3.50+ (Dart 3.14+). Platform toolchains: Android SDK for Android;
Xcode for iOS/macOS; Visual Studio Build Tools for Windows; GTK/clang/cmake/ninja for Linux.

```bash
cd flutter_app
flutter pub get
flutter analyze
flutter test
flutter build apk --debug          # Android
flutter build linux --debug        # Linux
flutter build windows              # Windows (on Windows)
flutter build macos                # macOS (on macOS)
flutter build ios --no-codesign    # iOS (on macOS with Xcode)
```

Flutter scaffold notes:
- Selective auto attendance is also implemented in `flutter_app/`: the "Pilih Kelas Auto Presensi"
  screen supports manual `idkelas` entry plus weekday + session selection.
- Shared core in `flutter_app/lib/core/`: `crypto.dart` (wire-compatible AES/HMAC), `api_client.dart`,
  `models.dart`, `schedule_logic.dart`.
- `lib/prefs.dart` stores the session and settings locally.
- `lib/scheduler.dart` checks the schedule while the app is running and submits automatically;
  iOS/desktop background execution still needs platform-specific scheduling before it can submit
  while the app is closed.
- Android debug APK output: `flutter_app/build/app/outputs/flutter-apk/app-debug.apk`
- Linux debug bundle: `flutter_app/build/linux/x64/debug/bundle/sfs_autopresensi`

## Usage
1. Install the APK and open the app.
2. Grant notification permission and allow exact alarms (Akun → "Izin Notifikasi & Alarm" or Presensi → "Minta Izin").
3. Login with SISTER credentials.
4. Open **Pilih Kelas Auto Presensi** (Presensi tab or Akun tab in native Android; Home button in
   Flutter) and choose class ID(s) and/or weekday + session time(s).
5. Turn on "Auto Presensi" on the Presensi tab or Akun tab.
6. Keep the app installed (battery optimization exemption recommended for reliable alarms).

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
