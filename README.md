# RideSync (Android)

RideSync (`com.thinkingparts.ridesync`) is a Material 3 Android ride-booking aggregator that compares and automates rides across **Uber**, **Ola**, **Rapido**, and **Bharat Taxi** from a single screen using **Google Maps & Places**, **deep-link handoffs**, and an on-device **Android AccessibilityService** automation engine.

## Features
- **Four-Provider Aggregation (`Uber`, `Ola`, `Rapido`, `Bharat Taxi`)**:
  - **Five Ride Categories**: Compare `Bike`, `Auto`, `Mini / Go`, `Sedan`, and `SUV` (`UberXL`, `Prime SUV`, `Cab XL`) with distance-based fare estimates upfront and live fares fetched directly from installed provider apps.
  - **Single-Category Best-First Ranking**: When one category is selected, provider cards are automatically sorted to show the best result (lowest live fare, then shortest ETA / lowest installed estimate) at the top.
  - **Multi-Category Comparison Grid**: Select multiple categories to compare all providers side-by-side in one unified table with per-category and overall best-fare highlights plus individual scan buttons.
  - **Scan All Apps**: Batch-scan installed ride apps in a single tap.
  - **Smart Category Ordering**: Remembers your last used category selection and moves selected chips to the front on app relaunch.
- **Google Maps & Places Integration**:
  - Interactive `SupportMapFragment` with a floating Pickup/Dropoff overlay card, route polyline, and distance calculation.
  - **Focused Adjust Pin Mode**: Drag Pickup/Dropoff markers or tap **Adjust Pin** to expand the map view and hide lower panels (keeping the bottom ad banner visible) for accurate crosshair pin placement with live reverse-geocoding.
  - Uses Google **Places API (New)** (`PlaceAutocomplete`) when `MAPS_API_KEY` is configured in `local.properties`, falling back to Android `Geocoder` search if unavailable.
  - Current GPS pickup detection via `FusedLocationProviderClient` with `LocationManager` fallback.
- **Local Persistence & Saved Places**:
  - Saves and restores your last Pickup, Dropoff, and selected ride categories (`RideSync v1.2.0` shown in the app footer).
  - **Saved Places**: Reuse, label (unique labels enforced, e.g. `Home`, `Work`, `Gym`, `Airport`), or delete saved places.
- **Deep Link + Accessibility Automation**:
  - **Uber (`com.ubercab`)**: Launches `https://m.uber.com/ul/` (and `uber://` fallback) pre-filled with pickup/drop coordinates, dismisses prompts, selects the requested ride option, and scans live fares/ETAs via `RideAccessibilityService`.
  - **Ola (`com.olacabs.customer`)**: Launches `olacabs://app/launch` with coordinates + Accessibility fare/category automation.
  - **Rapido (`com.rapido.passenger`)**: Launches Rapido directly and automates pickup, destination entry, category selection, and fare extraction.
  - **Bharat Taxi (`in.mobility.bharatTaxi`)**: Launches Bharat Taxi and automates modal dismissal, pickup/destination entry, pickup confirmation, scroll pagination, and fare extraction across `Auto`, `Cab Economy`, `Cab Sedan`, and `Cab XL`.
- **Safety Controls & AdMob Integration**:
  - **Compare & Pre-fill (Default)**: Scans live fares/ETAs and selects your chosen category, pausing before final booking confirmation.
  - **Auto-Confirm Booking (Opt-in)**: Optional switch (with confirmation dialog) to automatically tap the final Confirm/Book button.
  - **Stop Automation** button and live activity log dialog.
  - Configurable bottom Google AdMob (`ADMOB_APP_ID` / `ADMOB_BANNER_AD_UNIT_ID`) adaptive banner.

## Setup
1. Open the project in **Android Studio** (or build via Gradle).
2. Copy `local.properties.example` to `local.properties` and set your SDK path, Google Maps & Places API key, and optional production AdMob IDs:
   ```properties
   sdk.dir=/Users/silicon/Library/Android/sdk
   MAPS_API_KEY=YOUR_REAL_API_KEY
   # Optional production AdMob IDs (defaults to Google test ad IDs when omitted)
   # ADMOB_APP_ID=ca-app-pub-xxxxxxxxxxxxxxxx~xxxxxxxxxx
   # ADMOB_BANNER_AD_UNIT_ID=ca-app-pub-xxxxxxxxxxxxxxxx/xxxxxxxxxx
   ```
   Enable **Maps SDK for Android** and **Places API (New)** in your Google Cloud project (if restricting to Android apps, use package `com.thinkingparts.ridesync`).
3. Run the app on an Android device (API 26+) with Uber, Ola, Rapido, and/or Bharat Taxi installed.
4. Expand **Options** on the Automation card and tap **Enable Automation** to turn on **RideSync Ride Automation** in Android Accessibility Settings.

> Note: Accessibility node selectors rely on visible UI labels inside third-party apps (Uber, Ola, Rapido, Bharat Taxi) and may require heuristic updates in `ProviderUiProfiles` / `RideAutomationEngine` if a provider redesigns its UI.
