# Firebase Setup Guide — RideSync

RideSync (`com.thinkingparts.ridesync`) integrates **Firebase Analytics** and **Firebase Crashlytics** on Google's **no-cost Spark plan**.

> **Open-source compatibility:** RideSync builds, runs, and passes all CI quality gates **without** a `google-services.json` file. When `app/google-services.json` is absent, `BuildConfig.FIREBASE_CONFIGURED` evaluates to `false`, the Google Services and Crashlytics Gradle plugins are skipped automatically, and telemetry falls back to no-op implementations.

---

## 1. Free-Tier Policy & Cost Controls

RideSync uses **only** Firebase features included at zero cost:
- **Firebase Analytics** (free unlimited event reporting)
- **Firebase Crashlytics** (free crash, ANR, and non-fatal diagnostics)

Do **not** enable or connect:
- BigQuery exports
- Cloud Functions
- Cloud Firestore
- Any paid Google Cloud services or Blaze-only billing extensions

---

## 2. Firebase Project & Android App Registration

1. Open the [Firebase Console](https://console.firebase.google.com/) and create a project on the **Spark (no-cost)** plan (disable any optional paid add-ons).
2. Add an Android app:
   - **Android package name:** `com.thinkingparts.ridesync`
   - **App nickname:** `RideSync`
   - **Debug / Release SHA-1 signing certificates:** Add your keystore SHA-1 fingerprints if restricting Google Play / Firebase keys.
3. Download `google-services.json` and place it locally at:
   ```text
   app/google-services.json
   ```
   A redacted starter template is checked in at [`app/google-services.json.example`](../app/google-services.json.example).
4. **Never commit secrets or production credentials.** `.gitignore` explicitly excludes:
   - `google-services.json`
   - `*/google-services.json`
   - `*-firebase-adminsdk-*.json`
   - `*service-account*.json`

---

## 3. Build Variant & Opt-In Behavior

RideSync strictly isolates development builds from production metrics:

| Build Type | `google-services.json` | Default Telemetry Behavior | Opt-in / Override |
|---|---|---|---|
| **Debug** | Absent | Disabled (`NoOp` backends, `FIREBASE_CONFIGURED = false`) | — |
| **Debug** | Present | **Disabled by default** (`FIREBASE_DEBUG_OPT_IN = false`) | Pass `-Pridesync.firebaseDebugView=true` (or Gradle property) + toggle consent on in **Privacy Settings** |
| **Release** | Absent | Disabled (`NoOp` backends, safe for open-source / F-Droid-style builds) | — |
| **Release** | Present | SDK ready; **still disabled until user enables toggles** in **Options ▾ → Privacy Settings** | Independent **Usage Analytics** and **Crash Diagnostics** switches |

### Manifest Privacy Defaults
`app/src/main/AndroidManifest.xml` keeps all automatic collection flags set to `false` at install time:
- `firebase_analytics_collection_enabled = false`
- `firebase_crashlytics_collection_enabled = false`
- `google_analytics_adid_collection_enabled = false`
- `google_analytics_ssaid_collection_enabled = false`
- `google_analytics_default_allow_ad_personalization_signals = false`
- `google_analytics_default_allow_ad_user_data = false`

Collection only activates at runtime after `TelemetryCoordinator` verifies **both** build eligibility and explicit user opt-in stored via `PrivacySettingsStorage`.

---

## 4. Validating Events with Firebase DebugView

To verify events live during development without polluting production analytics:

1. Place your development `app/google-services.json` locally.
2. Build and install a Debug build with the explicit DebugView opt-in flag:
   ```bash
   ./gradlew :app:installDebug -Pridesync.firebaseDebugView=true
   ```
3. Enable Android DebugView property on the connected device:
   ```bash
   adb shell setprop debug.firebase.analytics.app com.thinkingparts.ridesync
   ```
4. Launch RideSync on the device, open **Options ▾ → PRIVACY SETTINGS**, and turn ON **Usage Analytics** (and/or **Crash Diagnostics**).
5. Open **Firebase Console → Analytics → DebugView** and exercise onboarding, location selection, provider scans (`uber`, `ola`, `rapido`, `bharat_taxi`, `namma_yatri`), language switch (`en`/`hi`), and feedback flows.
6. When finished testing, disable DebugView mode:
   ```bash
   adb shell setprop debug.firebase.analytics.app .none.
   ```

---

## 5. Console Retention Settings (Required)

To match RideSync's privacy disclosures in [`ConsentPurposeRegistry`](../app/src/main/java/com/thinkingparts/ridesync/privacy/ConsentPurposeRegistry.kt) and [`DATA_PROCESSING_INVENTORY.md`](DATA_PROCESSING_INVENTORY.md):

1. **Google Analytics 4 / Firebase Analytics Event & User Data Retention:**
   - Open Google Analytics Admin → **Data Collection and Modification → Data Retention**.
   - Set **Event data retention** and **User data retention** to **2 months**.
   - Set **Reset user data on new activity** to **OFF**.
   - *Note:* Standard aggregated overview reports in Firebase Analytics / GA4 are not governed by this 2-month user/event deletion limit.
2. **Firebase Crashlytics Retention:**
   - Crash traces, sanitized exception reports, and installation identifiers are retained by Firebase Crashlytics for **90 days** before Google's deletion workflow begins across live and backup systems (provider-managed).
3. **Firebase Performance Monitoring:**
   - **Not implemented / inactive** (`firebase-perf` is not bundled). Keep `PERFORMANCE_MONITORING` disabled (`isActive = false`) in `ConsentPurposeRegistry` until integrated.

---

## 6. Release Mapping Files & R8 Compatibility

In `app/build.gradle.kts`, when `app/google-services.json` is present:
- `com.google.gms.google-services` and `com.google.firebase.crashlytics` plugins are applied.
- Debug builds set `mappingFileUploadEnabled = false`.
- Release builds have `isMinifyEnabled = true`, `isShrinkResources = true`, and `mappingFileUploadEnabled = true` so R8 mapping files upload automatically for deobfuscated stack traces.

Offline/open-source builds preserve local R8 mapping outputs under `app/build/outputs/mapping/release/mapping.txt`.

---

## 7. Troubleshooting

- **Events not appearing in DebugView:**
  1. Confirm `app/google-services.json` exists locally and matches `com.thinkingparts.ridesync`.
  2. Confirm `-Pridesync.firebaseDebugView=true` was passed when compiling Debug (`BuildConfig.FIREBASE_DEBUG_OPT_IN == true`).
  3. Confirm **Usage Analytics** is switched **ON** in **Options ▾ → Privacy Settings**.
  4. Confirm `adb shell setprop debug.firebase.analytics.app com.thinkingparts.ridesync` is active and test device has internet access.
- **Open-source contributor build failing:**
  Ensure `app/google-services.json` is not a malformed partial JSON file—either delete it so `BuildConfig.FIREBASE_CONFIGURED == false`, or populate a valid config following [`app/google-services.json.example`](../app/google-services.json.example).
- **License / SBOM check (`licenseeAndroidRelease`):**
  Every Gradle change should pass `./gradlew :app:licenseeAndroidRelease :app:cyclonedxDirectBom :app:generateReleaseCompliance`.
