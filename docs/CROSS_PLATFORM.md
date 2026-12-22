# Cross-Platform Recommendations (Android, iOS, Windows, macOS, Linux)

## Current state
The current app is Android-only (Kotlin, AppCompat, AlarmManager, WorkManager, SharedPreferences).
The API protocol (AES/HMAC `streams`), models, and schedule logic can be shared. The UI and
background scheduling cannot.

## Recommended structure
1. Move shared logic into a Kotlin Multiplatform (KMP) `core` module:
   - `Crypto`, API payloads, `ApiClient`, `ScheduleItem`, schedule parsing/key logic.
   - Storage and key-value interfaces; network client with timeouts/retries (Ktor).
   - Use `kotlinx-datetime` for time zones; store UTC epochs and render times in `Asia/Jakarta`.
2. Keep platform apps thin:
   - Android: existing app + KMP core.
   - Desktop (Windows/macOS/Linux): Compose Multiplatform (JVM) or Tauri/Electron UI over the
     same core. Run as a tray app or background daemon.
   - iOS: SwiftUI + KMP framework. Do not rely on exact background alarms.
3. Selective auto attendance is stored as two sets in `Prefs`: `selected_class_ids` (matches
   `idkelas`) and `selected_sessions` (`weekday|HH:mm-HH:mm`). Both apps use the same rule; empty
   selection disables auto attendance.
4. Prefer a small server-side scheduler for attendance submission:
   - iOS and desktop cannot reliably run code at an exact class time while closed/suspended.
   - A server worker can own schedules, retries, offline queue, and idempotency.
   - Clients only manage login, schedule display, permissions, and logs.
   - Server-side trust must validate attendance (room Wi-Fi/QR/geofence), because the API key is
     embedded in every client.

## Platform scheduling
- Android: exact alarms require `SCHEDULE_EXACT_ALARM`; OEM battery savers can still delay work.
  Keep WorkManager retries and a visible foreground option if reliability matters.
- iOS: no exact arbitrary background execution. Use local notifications and `BGTaskScheduler`
  for best-effort, or rely on the server scheduler.
- Windows: Task Scheduler or a Windows service/tray app with startup registration.
- macOS: LaunchAgent or menu-bar app with login item; notarize and sign.
- Linux: `systemd --user` timer or tray app with autostart; package as AppImage/deb/flatpak.

## Data, auth, and security
- Store tokens in platform secure storage: Android Keystore, iOS Keychain, Windows Credential
  Manager, macOS Keychain, Linux Secret Service/libsecret. Never reuse plain SharedPreferences.
- Use one idempotency key per `date|class|room|time` to prevent duplicate submissions across
  retries and devices.
- Keep one shared crypto implementation with fixed test vectors across all platforms.
- Server-side token expiry: treat 401 as login expiry; 403 is permission denied, not logout.
- Do not log passwords/tokens. Enforce TLS; consider certificate pinning only with a key-rotation plan.

## Builds, releases, and stability
- CI matrix builds per platform; sign every artifact (APK/AAB, iOS archive, MSIX/NSIS, DMG,
  AppImage/deb) and keep reproducible builds.
- Use crash reporting and a remote kill switch for auto-submit, plus staged rollouts.
- Add contract tests against recorded SISTER API responses and fake-clock tests for schedule
  windows, alarm times, retries, and duplicate-suppression.
- Data migrations: version local storage schema and never lose queued attendance on update.
- Because the SISTER API is unofficial and server behavior can change, include a version check,
  clear error messages, and a manual fallback for every platform.

## Suggested order
1. Finish the shared KMP core and shared test vectors.
2. Build the server-side scheduler + attendance validation.
3. Add desktop client (easiest background scheduling with a daemon).
4. Add iOS client using notifications + server scheduler.
