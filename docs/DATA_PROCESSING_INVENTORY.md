# Data Processing Inventory, Retention Schedule & Google Play Data Safety Matrix — RideSync

**Notice Version:** `2027.01`  
**Audit Date:** January 2, 2027  
**Application ID:** `com.thinkingparts.ridesync`  
**Programmatic Registry:** [`ConsentPurposeRegistry.kt`](../app/src/main/java/com/thinkingparts/ridesync/privacy/ConsentPurposeRegistry.kt)

---

## 1. Audited Codebase & SDK Scope

This inventory was audited directly against RideSync's source code, `AndroidManifest.xml`, ProGuard/R8 rules, and Gradle runtime dependencies (`app/build.gradle.kts`):

| Component / SDK | Present in Build? | Data Behavior Verified in Code |
|---|---|---|
| Google Play Services Location (`play-services-location:21.3.0`) | Yes | Reads `latitude` and `longitude` only (`LocationHelper.kt`). Does **not** request `ACCESS_BACKGROUND_LOCATION` and does **not** read `Location.getAccuracy()`. |
| Google Maps SDK (`play-services-maps:19.0.0`) & Places SDK (`places:4.4.1`) | Yes | Renders map tiles, fetches autocomplete predictions, and requests minimal `Place.Field` subset (`ID`, `DISPLAY_NAME`, `FORMATTED_ADDRESS`, `LOCATION`). SDK automatically transmits technical metadata (OS version, device model, SDK version, internal attribution ID, IP address) to Google. |
| Google Mobile Ads (`play-services-ads:23.6.0`) | Yes | Displays adaptive banners and pre-scan interstitials (`MainActivity.kt`). Automatically processes `AD_ID`, IP address, ad interaction events, and diagnostics under Google Privacy Policy. Suppressed during onboarding. |
| Google Firebase Analytics (`firebase-analytics` via BoM `33.12.0`) | Yes (Opt-in) | Disabled by manifest default (`false`). Collects only when configured + opted in (`Usage Analytics`). Manifest disables `AD_ID`, analytics `SSAID`, `ad_personalization_signals`, and `ad_user_data`. |
| Google Firebase Crashlytics (`firebase-crashlytics:19.4.2`) | Yes (Opt-in) | Disabled by manifest default (`false`). Collects only when configured + opted in (`Crash Diagnostics`). Uses `TelemetrySanitizer` + `ExpectedCancellationFilter`. |
| Firebase Performance Monitoring (`firebase-perf`) | **No (Inactive)** | **Not integrated.** Registered in `ConsentPurposeRegistry` with `isActive = false`; zero performance traces or data collected. |
| Google Play In-App Review (`play:review-ktx:2.0.2`) | Yes | Opens Google Play native review UI / Play Store listing (`PlayReviewHelper.kt`). RideSync stores zero ratings or review content; Google Play handles submissions directly. |
| Email Feedback (`ACTION_SENDTO` `mailto:`) | Yes | Opens local email draft to `support@thinkingparts.com`. RideSync operates no backend feedback server. |
| Android Accessibility Service (`RideAccessibilityService`) | Yes (User-enabled) | Runs strictly on-device; reads UI nodes of supported ride apps only during user-initiated scan/booking. In-memory circular log capped at 30 entries; `Log.d`/`v`/`i` stripped in release builds. |

---

## 2. Purpose-Specific Disclosure Summary

### Active Purposes (`ConsentPurposeRegistry.activePurposes()`)

1. **Location Services (`LOCATION_SERVICES`)**
   - **Data Points:** Latitude & Longitude (`FusedLocationProviderClient` / `LocationManager` / map pin), Pickup & Destination addresses/Place IDs, and automatic Maps/Places SDK request metadata (OS, device model, SDK version, internal usage attribution ID, IP address).
   - **Local Retention:** In-memory session caches (`BoundedTtlCache`, 3–5 min); transient pickup & unlabeled recent entries auto-expire within **24 hours** (`RetentionCleanupManager`) and persistent `last_dropoff` is disabled/cleared. Explicitly labeled **Saved Places** remain locally until deleted.
   - **Third-Party Retention:** Governed by Google Privacy Policy and Google Maps Platform Terms. RideSync does **not** promise immediate deletion by Google after a search ends.

2. **Ride Provider Integration (`RIDE_PROVIDER_INTEGRATION`)**
   - **Local Retention:** Active ride search session only (RAM-only Intent extras and `AutomationStateRepository`).
   - **Third-Party Retention:** Governed by each selected provider's privacy policy once transferred.
   - **Verified Per-Provider Transfers (`ProviderDeepLinkBuilder` & `RideAccessibilityService`):**
     - **Uber (`com.ubercab`):** `https://m.uber.com/ul/` transfers `pickup[latitude]`, `pickup[longitude]`, `pickup[nickname]`, `pickup[formatted_address]`, `dropoff[latitude]`, `dropoff[longitude]`, `dropoff[nickname]`, `dropoff[formatted_address]` (`uber://` fallback omits `formatted_address`); plus optional on-device Accessibility automation.
     - **Ola (`com.olacabs.customer`):** `olacabs://app/launch` transfers `lat`, `lng`, `drop_lat`, `drop_lng`, `landing_page=bk` (`book.olacabs.com` fallback omits `landing_page`); plus optional on-device Accessibility automation.
     - **Rapido (`com.rapido.passenger`), Bharat Taxi (`in.mobility.bharatTaxi`), Namma Yatri (`in.juspay.nammayatri`):** Package launch Intent only (**zero** coordinates or addresses in URI); pickup/dropoff text & vehicle category entered on-device only when `RideAccessibilityService` is enabled.

3. **Usage Analytics (`USAGE_ANALYTICS`) — Optional**
   - **Data Points:** Manual events (`screen_view`, `onboarding_*`, `permission_*`, `ride_search_*`, `pickup_selected` / `destination_selected` coarse `"saved_place"` or `"map_or_search"` only, `provider_*`, `fare_comparison_viewed`, `map_*_failed`, `map_error_retry`, `language_changed`, `feedback_*`, `rating_prompt_*`), automatic Firebase Analytics events (`app_open`, `first_open`, `session_start`), language code, app version, OS version, device model, Firebase App Instance / Installation IDs, and coarse IP-derived geography. Zero GPS coordinates, street addresses, saved place labels, emails, phones, ADID, or SSAID.
   - **Processor & Retention:** Google Firebase Analytics configured for **2 months** event-level & user-level data retention with **Reset user data on new activity = OFF**. Standard aggregated reports in GA4 are **not** subject to the 2-month user/event retention expiry (**Configurable in Firebase Console**).

4. **Crash Diagnostics (`CRASH_DIAGNOSTICS`) — Optional**
   - **Data Points:** Stack traces, crash timestamp, sanitized non-fatal exception details (`SanitizedDiagnosticException`), sanitized breadcrumb logs, app state custom keys (`current_screen`, `ride_provider`, `language_code`, `error_category`, `operation_name`, `network_available`), device model, OS version, app version, and Crashlytics / Firebase Installation UUIDs.
   - **Processor & Retention:** Google Firebase Crashlytics retains crash traces and identifiers for **90 days** before Google's deletion workflow begins across live and backup systems (**Provider-managed**; cannot guarantee instantaneous backup removal).

5. **Consent Management (`CONSENT_MANAGEMENT`) — Local Only**
   - **Data Points:** `purposeId`, `status` (`GRANTED`/`DECLINED`/`WITHDRAWN`/`NOT_SET`), `decisionTimestampMillis`, `noticeVersion`, `consentSource`.
   - **Retention:** Active consent records stay on-device while installed (`ridesync_consent_ledger`); superseded audit records are retained for **12 months (365 days)** and automatically purged upon expiration (`RetentionCleanupManager` + `ConsentLedgerCodec`).

6. **Application Feedback (`APPLICATION_FEEDBACK`) — Optional**
   - **Data Points:** Feedback drafts composed voluntarily in your email app (`support@thinkingparts.com`) including category, description, optional contact email, and opt-in device diagnostics; Google Play ratings submitted directly to Google Play via `ReviewManager` / Play Store listing.
   - **Retention:** RideSync stores **zero** ratings or feedback messages locally. Target **90 days** post-resolution for support emails stored under ThinkingParts control unless statutory retention requires longer; Google Play and external email providers follow their own retention policies.

7. **Advertising (`ADVERTISING`)**
   - **Data Points:** `AD_ID`, IP address, ad interaction events, and diagnostic telemetry collected automatically by Google Mobile Ads SDK (`play-services-ads`).
   - **Retention:** Governed by Google Privacy Policy (`Provider-managed`).

### Inactive / Reserved Purpose
- **Performance Monitoring (`PERFORMANCE_MONITORING`, `isActive = false`):** Planned retention once integrated is **30 days** for IP-associated events and **60 days** for installation-associated/de-identified performance traces. **Currently unimplemented and inactive.**

---

## 3. Android Backup, Temporary Files, Caches & Deletion

- **Android Backup Exclusion:** `AndroidManifest.xml` sets `android:allowBackup="false"` along with explicit `res/xml/backup_rules.xml` (`fullBackupContent`) and `res/xml/data_extraction_rules.xml` (`dataExtractionRules`) excluding `ridesync_locations.xml`, `ridesync_consent_ledger.xml`, files, and databases from cloud backup and device transfer.
- **Automated Startup Cleanup (`RetentionCleanupManager.runScheduledStartupCleanup`):**
  - Removes any legacy persistent `last_dropoff`.
  - Expires unlabeled transient `last_pickup` and unlabeled recent locations older than **24 hours**.
  - Purges superseded consent audit records older than **12 months (365 days)**.
  - Prunes stale temporary files inside `cacheDir` older than **24 hours** (sparing active Google Maps/WebView caches).
- **Manual Deletion:**
  - **Options ▾ → Privacy Settings → Clear Transient Search & Cache** (or inside **Data Disclosures & Retention**) clears transient locations, in-memory quotes/automation state, and temporary caches immediately while leaving explicitly labeled **Saved Places** untouched until deleted individually.
  - **Data deletion requests** for support emails or Firebase assistance: contact **support@thinkingparts.com**. Third-party processors (Google Maps, Google Mobile Ads, Firebase, Uber, Ola, Rapido, Bharat Taxi, Namma Yatri) process deletions under their own policies.

---

## 4. Google Play Data Safety Declaration Matrix

| Data Type | Collected / Shared by App & SDKs? | Ephemeral / User Control | Notes for Play Console Form |
|---|---|---|---|
| **Location — Approximate / Precise** | Collected & Transferred (Google Maps/Places & user-chosen ride app) | User permission prompt; search-session ephemeral unless saved locally as Saved Place | Do **not** declare collection of raw Location to ThinkingParts servers (we operate none); declare transfer/processing by Google Maps Platform & user-selected ride providers. |
| **App Activity (App interactions)** | Collected (when Usage Analytics consented) + AdMob ad interactions | Optional opt-in switch in Privacy Settings for Analytics | Zero search queries or addresses are sent to Analytics (`pickup_selected`/`destination_selected` send coarse enum only). |
| **App Info & Performance (Crash logs, Diagnostics)** | Collected (when Crash Diagnostics consented) + SDK diagnostics | Optional opt-in switch in Privacy Settings | Sanitized crash traces & diagnostic keys only; Firebase Performance is **inactive/not bundled**. |
| **Device or Other IDs** | Collected (AdMob `AD_ID`; Firebase Installation / App Instance IDs when opted in; Maps internal SDK ID) | Analytics ADID/SSAID disabled; Android Settings controls Advertising ID | Required whenever AdMob / Google Maps / opt-in Firebase are included. |
| **Financial / Messages / Contacts / Calendar / Photos / Audio** | **No** | — | Accessibility Service stays strictly on-device and never transmits screen data off-device. |
