# RideSync (Android)

RideSync (`com.thinkingparts.ridesync`) is a Material 3 Android ride-booking aggregator that connects **Uber**, **Ola**, and **Rapido** from a single screen using **Google Maps & Places**, **deep-link handoffs**, and an on-device **Android AccessibilityService** automation engine.

## Features
- **Google Maps & Places Integration**:
  - Interactive `SupportMapFragment` with a floating Pickup/Dropoff overlay card, route polyline, and distance calculation.
  - **Map Pin Adjustment**: Drag Pickup/Dropoff markers directly or use **Adjust Pin** crosshair mode with live reverse-geocoding for exact placement.
  - Uses Google Places Autocomplete when `MAPS_API_KEY` is configured in `local.properties`, and falls back to Android `Geocoder` search on error or missing key.
  - Current GPS pickup detection via `FusedLocationProviderClient` with `LocationManager` fallback.
- **Local Persistence & Saved Places**:
  - Automatically saves and restores your last Pickup, Dropoff, and selected ride category (`Bike`, `Auto`, `Mini / Go`, `Sedan`).
  - **Saved Places**: Reuse, label (unique labels enforced, e.g. `Home`, `Work`, `Gym`, `Airport`), or delete saved places.
- **Deep Link + Accessibility Automation**:
  - **Uber (`com.ubercab`)**: Launches with `https://m.uber.com/ul/` (and `uber://` fallback) pre-filled with pickup/drop coordinates, then scans fares or confirms category via `RideAccessibilityService`.
  - **Ola (`com.olacabs.customer`)**: Launches with `olacabs://app/launch` coordinates + Accessibility automation.
  - **Rapido (`com.rapido.passenger`)**: Launches Rapido and automates destination entry, category selection, and fare extraction via `RideAccessibilityService`.
- **Safety Controls (Collapsible Panel)**:
  - **Compare & Pre-fill (Default)**: Scans live fares/ETAs and selects your chosen category, pausing before final booking confirmation.
  - **Auto-Confirm Booking (Opt-in)**: Optional switch (with confirmation dialog) to automatically tap the final Confirm/Book button.
  - **Stop Automation** button and live activity log dialog.

## Setup
1. Open the project in **Android Studio** (or build via Gradle).
2. Copy `local.properties.example` to `local.properties` and set your SDK path and Google Maps & Places API key:
   ```properties
   sdk.dir=/Users/silicon/Library/Android/sdk
   MAPS_API_KEY=YOUR_REAL_API_KEY
   ```
   Enable **Maps SDK for Android** and **Places API** in your Google Cloud project (if restricting to Android apps, use package `com.thinkingparts.ridesync`).
3. Run the app on an Android device (API 26+) with Uber, Ola, and/or Rapido installed.
4. Expand **Options** on the Automation card and tap **Enable Automation** to turn on **RideSync Ride Automation** in Android Accessibility Settings.

> Note: Accessibility node selectors rely on visible UI labels inside third-party apps (Uber, Ola, Rapido) and may require heuristic updates in `ProviderUiProfiles` if a provider redesigns its UI.
