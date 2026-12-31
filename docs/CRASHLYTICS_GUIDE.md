# Crashlytics Guide — RideSync

RideSync uses **Firebase Crashlytics** via [`AppTelemetry`](../app/src/main/java/com/thinkingparts/ridesync/telemetry/AppTelemetry.kt) and [`FirebaseCrashlyticsBackend`](../app/src/main/java/com/thinkingparts/ridesync/telemetry/FirebaseTelemetryBackends.kt) for stability monitoring, ANR/crash-free session tracking, and privacy-safe non-fatal diagnostics.

---

## 1. Opt-In & Privacy Controls

- **Disabled by Default:** `AndroidManifest.xml` sets `firebase_crashlytics_collection_enabled = false`.
- **Independent Control:** Inside **Options ▾ → PRIVACY SETTINGS**, users toggle **Crash Diagnostics** independently from **Usage Analytics**.
- **Runtime Sync:** [`PrivacySettingsStorage`](../app/src/main/java/com/thinkingparts/ridesync/telemetry/PrivacySettingsStorage.kt) persists consent flags locally; `TelemetryCoordinator.applyPrivacyPreferences` immediately updates `FirebaseCrashlytics.setCrashlyticsCollectionEnabled(...)`.
- **No-Op Fallback:** When `app/google-services.json` is absent or Debug opt-in (`-Pridesync.firebaseDebugView=true`) is off, `NoOpCrashDiagnosticsBackend` guarantees zero SDK traffic.

---

## 2. What Is Reported vs. Filtered Out

### Fatal Crashes & ANRs
When Crash Diagnostics is opted in on a Firebase-configured release build, Firebase Crashlytics automatically captures uncaught fatal exceptions, native crashes, and Application Not Responding (ANR) signals tied to `versionName`/`versionCode`.

### Recoverable Non-Fatal Exceptions
Non-fatal errors routed through `AppTelemetry.recordNonFatal(...)` cover:
- Google Maps API & Places SDK failures (`MapsOperation`: `MAP_RENDER`, `PLACES_AUTOCOMPLETE`, `PLACES_FETCH_DETAILS`, `GEOCODE`, `REVERSE_GEOCODE`, `DISTANCE_CALCULATION`)
- Provider app/Play Store intent launch failures (`provider_launch`)
- Batch/single provider accessibility scan timeouts (`batch_provider_scan`, `single_provider_scan`)
- Unexpected feedback email intent errors (`feedback_submission`)

### Noise Suppression (`ExpectedCancellationFilter`)
Routine user actions and expected states are **excluded** before logging:
- Coroutine `CancellationException` / `TimeoutCancellationException`
- `CANCELLED` / `USER_CANCELLED`
- `PERMISSION_DENIED`
- Routine location/GPS-off state (`FailureClassification.LOCATION` skips non-fatal Crashlytics noise while keeping user fallback UX)

### Rate Limiting (`TelemetryRateLimiter`)
To prevent log floods and stay within free quotas:
- Duplicate exception signatures (`operation | category | provider`) are suppressed for **60 seconds**.
- Maximum **20 non-fatal exceptions per app session** (`DEFAULT_MAX_EXCEPTIONS_PER_SESSION = 20`).

---

## 3. Sanitized Diagnostic Context

[`CrashlyticsKeys`](../app/src/main/java/com/thinkingparts/ridesync/telemetry/AnalyticsContract.kt) provides low-cardinality diagnostic keys when Crash Diagnostics is enabled:
- `current_screen` (`home`, `onboarding`, `accessibility_guide`, `open_source_licenses`)
- `ride_provider` (`uber`, `ola`, `rapido`, `bharat_taxi`, `namma_yatri`)
- `language_code` (`en` or `hi`)
- `error_category`
- `operation_name`
- `network_available` (`true` / `false`)

All exception messages and breadcrumbs pass through [`TelemetrySanitizer`](../app/src/main/java/com/thinkingparts/ridesync/telemetry/TelemetrySanitizer.kt), which wraps exceptions in `SanitizedDiagnosticException` (preserving original stack trace) after stripping:
- Google API keys (`AIza...`)
- Bearer/query auth tokens (`Bearer ...`, `key=...`, `token=...`)
- Email addresses and phone numbers
- Latitude/longitude coordinate strings
- Messages exceeding 240 characters

---

## 4. Release R8 Mapping Upload

When `app/google-services.json` is present during a Release build (`assembleRelease` / `bundleRelease`), `app/build.gradle.kts` enables:
- `isMinifyEnabled = true`
- `firebaseCrashlytics { mappingFileUploadEnabled = true }`

In `app/proguard-rules.pro`, source file and line-number attributes remain preserved:
```proguard
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile
```
Crashlytics automatically uploads the R8 mapping file during release builds so stack traces in Firebase Console resolve cleanly.

---

## 5. Controlled Testing (Without Production Crash Triggers)

Do **not** ship test crash buttons or forced exceptions in production commits. To verify Crashlytics in a local controlled build:
1. Temporarily run a local Debug build with `app/google-services.json` and `-Pridesync.firebaseDebugView=true`.
2. Enable **Crash Diagnostics** in **Options ▾ → Privacy Settings**.
3. Trigger a controlled local test exception (or trigger a temporary recoverable `MapsTelemetryTracker` / `AppTelemetry.recordNonFatal` event in a local debug session — revert before committing).
4. Force-relaunch the app to let the Crashlytics SDK flush reports and confirm arrival in **Firebase Console → Crashlytics** with deobfuscated symbols (for release builds).
