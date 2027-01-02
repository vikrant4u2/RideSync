# RideSync (Android)

RideSync (`com.thinkingparts.ridesync`) is a Material 3 Android ride-booking aggregator that compares and automates rides across **Uber**, **Ola**, **Rapido**, **Bharat Taxi**, and **Namma Yatri** from a single screen using **Google Maps & Places**, **deep-link handoffs**, and an on-device **Android AccessibilityService** automation engine.

## Features
- **Five-Provider Aggregation (`Uber`, `Ola`, `Rapido`, `Bharat Taxi`, `Namma Yatri`)**:
  - **Five Ride Categories**: Compare `Bike`, `Auto`, `Mini / Go`, `Sedan`, and `SUV` (`UberXL`, `Prime SUV`, `Cab XL`, `XL Cab`) with distance-based fare estimates upfront and live fares fetched directly from installed provider apps.
  - **Single-Category Best-First Ranking**: When one category is selected, provider cards are automatically sorted to show the best result (lowest live fare, then shortest ETA / lowest installed estimate) at the top.
  - **Multi-Category Comparison Grid**: Select multiple categories to compare all 5 providers side-by-side in one unified table with per-category and overall best-fare highlights plus individual scan buttons.
  - **Scan Selected / Default Apps**: Choose which installed ride apps run by default in **Default Apps to Scan**; fare cards and comparison columns automatically filter to your selected apps.
  - **Smart Category Ordering**: Remembers your last used category selection and moves selected chips to the front on app relaunch.
- **First-Time User Experience (FTUE) & Contextual Product Tour**:
  - **5-Step Onboarding Flow (`OnboardingActivity`)**: Covers English (`en`) / Hindi (`hi`) welcome selection, illustrative 5-provider fare comparison, installed app discovery with Google Play install links, foreground location setup (or manual entry), and Play-compliant prominent Accessibility Service disclosure.
  - **Guided Home Walkthrough & Replay Tutorial**: Interactive `SpotlightTourOverlay` highlighting pickup, dropoff, categories, default apps, scan action, live results, and saved places (smart-skipping already completed steps), with **Options ▾ → Replay Tutorial** and upgrade-safe persistence.
- **Appearance & Multilingual Support**:
  - **Light, Dark & System Themes**: Switch between Light Mode, Dark Mode, or **Use Device Settings** (`DayNight`) with instant theme updates.
  - **English & Hindi UI**: Built on an extensible localization catalog (`en` default, conversational `hi` / `हिन्दी`) with in-app language switching that preserves active routes, saved places, and fare results.
- **Google Maps & Places Integration**:
  - Interactive `SupportMapFragment` with a floating Pickup/Dropoff overlay card, route polyline, and distance calculation.
  - **Startup Location Check & Closest Saved Pickup**: Prompts to enable device location when off, selects your closest saved pickup based on current GPS, and leaves Dropoff empty on cold launch.
  - **Focused Adjust Pin Mode**: Drag Pickup/Dropoff markers or tap **Adjust Pin** to expand the map view and hide lower panels (keeping the bottom ad banner visible) for accurate crosshair pin placement with live reverse-geocoding.
  - Uses Google **Places API (New)** (`PlaceAutocomplete`) when `MAPS_API_KEY` is configured in `local.properties`, falling back to Android `Geocoder` search if unavailable.
  - Current GPS pickup detection via `FusedLocationProviderClient` with `LocationManager` fallback.
- **Local Persistence & Saved Places**:
  - Saves and restores your saved locations and selected ride categories (app version shown in the footer).
  - **Saved Places & App Shortcuts**: Reuse, label (unique labels enforced, e.g. `Home`, `Work`, `Gym`, `Airport`), or delete saved places in a redesigned Material 3 bottom sheet, access labeled places directly when searching locations, and long-press the RideSync launcher icon to open straight into a labeled place as your Dropoff.
- **Deep Link + Accessibility Automation**:
  - **Uber (`com.ubercab`)**: Launches `https://m.uber.com/ul/` (and `uber://` fallback) pre-filled with pickup/drop coordinates, dismisses prompts, selects the requested ride option, and scans live fares/ETAs via `RideAccessibilityService`.
  - **Ola (`com.olacabs.customer`)**: Launches `olacabs://app/launch` with coordinates + Accessibility fare/category automation across `Mini`, `Auto`, `Prime Sedan`, and `Prime SUV`.
  - **Rapido (`com.rapido.passenger`)**: Launches Rapido directly and automates pickup, destination entry, category selection, and fare extraction.
  - **Bharat Taxi (`in.mobility.bharatTaxi`)**: Launches Bharat Taxi and automates modal dismissal, pickup/destination entry, pickup confirmation, scroll pagination, and fare extraction across `Auto`, `Cab Economy`, `Cab Sedan`, and `Cab XL`.
  - **Namma Yatri (`in.juspay.nammayatri`)**: Launches Namma Yatri directly and automates destination entry, pickup confirmation, scroll pagination, and fare extraction across `Auto`, `Mini` (`Non-AC Mini` / `AC Mini`), `Sedan`, and `XL Cab`.
- **Guided Accessibility FTU, Safety Controls & AdMob Integration**:
  - **Picture-in-Picture Accessibility Setup Guide**: Before scanning when Automation is disabled, `AccessibilityGuideActivity` presents the prominent Accessibility disclosure and enters a compact Picture-in-Picture walkthrough over Android Accessibility Settings, automatically returning to RideSync once enabled.
  - **Compare & Pre-fill (Default)**: Scans live fares/ETAs and selects your chosen category, pausing before final booking confirmation.
  - **Auto-Confirm Booking (Opt-in)**: Optional switch (with confirmation dialog) to automatically tap the final Confirm/Book button.
  - **Stop Automation** button and live activity log dialog.
  - Configurable bottom Google AdMob (`ADMOB_APP_ID`, `ADMOB_BANNER_AD_UNIT_ID`, and `ADMOB_INTERSTITIAL_AD_UNIT_ID`) adaptive banner and pre-scan interstitial.

- **Automated License Reporting & SBOM**: Generates CycloneDX v1.6 SBOMs, dependency CSVs, and `THIRD_PARTY_NOTICES.md` with in-app **Open-Source Licenses** viewer.
- **Privacy-First Firebase Analytics & Crashlytics (Opt-In)**:
  - Integrates `firebase-analytics` and `firebase-crashlytics` via Firebase BoM (`com.google.firebase:firebase-bom:33.12.0`) on the free Spark tier with **zero paid services**.
  - **Open-source compatible**: builds, runs, and passes all CI gates cleanly without `google-services.json` (using safe `NoOp` telemetry backends).
  - **Disabled by default**: Advertising ID (`AD_ID`), analytics SSAID, and ad personalization are off, and users control **Usage Analytics** and **Crash Diagnostics** independently inside **Options ▾ → Privacy Settings**.
  - **Purpose-Specific Disclosures & Automated Retention**: Centralized [`ConsentPurposeRegistry`](app/src/main/java/com/thinkingparts/ridesync/privacy/ConsentPurposeRegistry.kt), in-app **Data Disclosures & Retention** center (`DataDisclosuresActivity`), automated transient location / 12-month superseded consent cleanup (`RetentionCleanupManager`), and `allowBackup="false"` cloud backup exclusions.
  - Setup, inventory & compliance guides: [Firebase Setup](docs/FIREBASE_SETUP.md), [Analytics Event Catalog](docs/ANALYTICS_EVENT_CATALOG.md), [Crashlytics Guide](docs/CRASHLYTICS_GUIDE.md), [Data Processing Inventory & Play Data Safety Matrix](docs/DATA_PROCESSING_INVENTORY.md), and [Privacy Policy](PRIVACY_POLICY.md).

## Setup
1. Open the project in **Android Studio** (or build via Gradle).
2. Copy `local.properties.example` to `local.properties` and set your SDK path, Google Maps & Places API key, and optional production AdMob IDs:
   ```properties
   sdk.dir=/Users/silicon/Library/Android/sdk
   MAPS_API_KEY=YOUR_REAL_API_KEY
   # Optional production AdMob IDs (defaults to Google test ad IDs when omitted)
   # ADMOB_APP_ID=ca-app-pub-xxxxxxxxxxxxxxxx~xxxxxxxxxx
   # ADMOB_BANNER_AD_UNIT_ID=ca-app-pub-xxxxxxxxxxxxxxxx/xxxxxxxxxx
   # ADMOB_INTERSTITIAL_AD_UNIT_ID=ca-app-pub-xxxxxxxxxxxxxxxx/xxxxxxxxxx
   ```
   Enable **Maps SDK for Android** and **Places API (New)** in your Google Cloud project (if restricting to Android apps, use package `com.thinkingparts.ridesync`).
3. Run the app on an Android device (API 26+) with Uber, Ola, Rapido, Bharat Taxi, and/or Namma Yatri installed.
4. Tap **Scan All Apps** (or expand **Options** → **Enable Automation**) to open the guided Picture-in-Picture walkthrough and enable **RideSync Ride Automation** in Android Accessibility Settings.

## Automated License Reporting & SBOM
Every release build (`assembleRelease` / `bundleRelease`) and CI run automatically validates dependency licenses and produces updated SBOMs, inventories, and third-party notices:
- **License Policy Validation (`app.cash.licensee`)**: Validates `androidRelease` runtime dependencies against approved SPDX licenses and official Google SDK terms via `./gradlew :app:licenseeAndroidRelease`.
- **CycloneDX v1.6 SBOM (`org.cyclonedx.bom`)**: Generates `app/build/reports/compliance/ridesync-release-sbom.json` and `.xml` for `releaseRuntimeClasspath` via `./gradlew :app:cyclonedxDirectBom`.
- **Dependency Inventory & Notices (`:app:generateReleaseCompliance` / `:app:syncThirdPartyNotices`)**:
  - Embeds `assets/third_party_notices.txt` inside every release APK and AAB.
  - Writes `app/build/reports/compliance/ridesync-dependency-inventory.csv` and `app/build/reports/compliance/THIRD_PARTY_NOTICES.md`.
  - Automatically syncs [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) at the repository root after `assembleRelease` and `bundleRelease`.
- **CI Quality Gates (`.github/workflows/ci-quality-gates.yml`)**: Runs mandatory Debug/Release builds (`assembleDebug`, `assembleRelease`, `bundleRelease`), unit tests (`testDebugUnitTest`), Android Lint (`lintDebug`), Licensee license checks, and SBOM/notice generation on every PR/push within a single cached Linux job, and attaches compliance artifacts automatically to `v*` GitHub Releases.

> Note: Accessibility node selectors rely on visible UI labels inside third-party apps (Uber, Ola, Rapido, Bharat Taxi, Namma Yatri) and may require heuristic updates in `ProviderUiProfiles` / `RideAutomationEngine` if a provider redesigns its UI.

## License

RideSync is licensed under the [Apache License 2.0](LICENSE).
