# RideSync (Android)

RideSync is a Material 3 Android ride-booking aggregator that connects **Uber**, **Ola**, and **Rapido** from a single screen using **Google Maps & Places**, **deep-link handoffs**, and an on-device **Android AccessibilityService** automation engine.

## Features
- **Google Maps & Places Integration**:
  - Displays Pickup, Dropoff, and route polyline on an interactive `SupportMapFragment`.
  - Uses Google Places Autocomplete when `MAPS_API_KEY` is configured in `local.properties`, and falls back to Android `Geocoder` search if no key is added yet.
  - Current GPS pickup detection via `FusedLocationProviderClient`.
- **Deep Link + Accessibility Automation**:
  - **Uber (`com.ubercab`)**: Launches with `https://m.uber.com/ul/` (and `uber://` fallback) pre-filled with pickup/drop coordinates, then scans fares or confirms category via `RideAccessibilityService`.
  - **Ola (`com.olacabs.customer`)**: Launches with `olacabs://app/launch` coordinates + Accessibility automation.
  - **Rapido (`com.rapido.passenger`)**: Launches Rapido and automates destination entry, category selection, and fare extraction via `RideAccessibilityService`.
- **Safety Controls**:
  - **Compare & Pre-fill (Default)**: Scans live fares/ETAs and selects your chosen category (`Bike`, `Auto`, `Mini / Go`, `Sedan`), pausing before final booking confirmation.
  - **Auto-Confirm Booking (Opt-in)**: Optional switch (with confirmation dialog) to automatically tap the final Confirm/Book button.
  - **Stop Automation** button and live activity log dialog.

## Setup
1. Open the project in **Android Studio** (or build via Gradle).
2. Edit `local.properties` in the project root and set your Google Maps & Places API key:
   ```properties
   sdk.dir=/Users/silicon/Library/Android/sdk
   MAPS_API_KEY=YOUR_REAL_API_KEY
   ```
   Make sure **Maps SDK for Android** and **Places API (New)** are enabled in your Google Cloud project.
3. Run the app on an Android device (API 26+) with Uber, Ola, and/or Rapido installed.
4. Tap **Enable Automation** in the app to turn on **RideSync Ride Automation** in Android Accessibility Settings.

> Note: Accessibility node selectors rely on visible UI labels inside third-party apps (Uber, Ola, Rapido) and may require heuristic updates in `ProviderUiProfiles` if a provider redesigns its UI.
