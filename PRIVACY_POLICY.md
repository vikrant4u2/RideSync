# Privacy Policy for RideSync

**Effective Date:** December 24, 2026  
**Developer:** ThinkingParts (`support@thinkingparts.com`)  
**App Package:** `com.thinkingparts.ridesync`

RideSync is an Android ride-booking comparison utility that helps you compare fares and launch Uber, Ola, Rapido, Bharat Taxi, and Namma Yatri from one screen.

## 1. Information We Access and How It Is Used

### Location Data
- RideSync accesses approximate and precise device location (`ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`) only when you grant permission in order to detect your current pickup location, center the map, reverse-geocode map pins, and compute estimated route distance.
- Coordinates and selected pickup/dropoff addresses are sent to **Google Maps SDK for Android** and **Google Places API** to display map tiles, search places, and resolve addresses, and are passed locally to whichever third-party ride app you choose to launch or scan.

### Accessibility Service (`RideAccessibilityService`)
- RideSync includes an optional Android Accessibility Service (**RideSync Ride Automation**) that you explicitly enable in Android Settings.
- When you trigger a fare scan or booking handoff, `RideAccessibilityService` reads visible UI elements inside supported third-party ride apps (Uber, Ola, Rapido, Bharat Taxi, Namma Yatri) solely on your device to enter your selected pickup/dropoff locations, choose your selected vehicle category, and extract displayed fare and ETA values back into RideSync.
- **No screen contents, personal messages, passwords, payment details, or accessibility logs are transmitted to ThinkingParts servers.** Accessibility diagnostics stay strictly on your device.

### Advertising, Usage Analytics & Crash Diagnostics
- RideSync uses **Google Mobile Ads (AdMob)** to display banner and interstitial ads. Google Mobile Ads may collect device identifiers (including the Android Advertising ID / `AD_ID`), IP address, ad interaction events, and diagnostic information in accordance with Google's Privacy Policy (`https://policies.google.com/privacy`).
- RideSync supports optional, opt-in **Firebase Analytics** and **Firebase Crashlytics** (both **disabled by default** on new installations and debug/unconfigured open-source builds).
- **Independent Privacy Controls**: Inside **Options ▾ → Privacy Settings**, you can independently enable or disable **Usage Analytics** and **Crash Diagnostics** at any time.
- **Strict Data Minimization**: When you opt in, RideSync explicitly disables Advertising ID (`AD_ID`), app-set/analytics SSAID, and ad personalization signals for Firebase Analytics. RideSync never logs or transmits phone numbers, emails, names, exact GPS coordinates, street addresses, search queries, saved place labels, authentication tokens, booking IDs, API keys, or feedback message text to Firebase. Non-fatal diagnostic messages are sanitized on-device before reporting.

### Local Storage
- Your saved places, custom place labels (`Home`, `Work`, etc.), app preferences (including Privacy Settings toggles), and non-personal review-prompt eligibility counters (session count, comparison count, cooldown timestamps) are stored locally on your device using Android `SharedPreferences` and can be deleted anytime inside the app.

### User Feedback & In-App Reviews
- **Email Feedback (`support@thinkingparts.com`)**: Sending feedback is completely optional and initiated by you via your device's email app (`ACTION_SENDTO`). RideSync never attaches GPS coordinates, pickup/destination addresses, saved-place labels, ride credentials, payment info, or raw accessibility logs to feedback drafts. Optional device manufacturer/model info is included only if you explicitly enable the diagnostics toggle.
- **Google Play In-App Review**: RideSync uses Google Play's native In-App Review API (`ReviewManager`) without collecting or transmitting sentiment pre-screening or rating data.

## 2. Data Sharing and Sale
- ThinkingParts does **not** operate user accounts, does **not** collect ride history on external servers, and does **not** sell your personal data.
- Data processed by third-party SDKs (Google Maps Platform, Google Mobile Ads, and opt-in Firebase Analytics / Firebase Crashlytics) and third-party ride apps (Uber, Ola, Rapido, Bharat Taxi, Namma Yatri) is governed by their respective privacy policies.

## 3. Data Retention & Deletion
- You can clear saved places anytime using the **Saved** places dialog in RideSync or by clearing app data / uninstalling the app.
- You can enable or disable **Usage Analytics** and **Crash Diagnostics** anytime inside **Options ▾ → Privacy Settings**.
- You can disable **RideSync Ride Automation** anytime in **Android Settings → Accessibility** and revoke location permissions in **Android App Settings**.

## 4. Children's Privacy
- RideSync is intended for users aged 18 and older and is not directed to children.

## 5. Contact Us
If you have questions about this Privacy Policy, contact us at **support@thinkingparts.com**.
