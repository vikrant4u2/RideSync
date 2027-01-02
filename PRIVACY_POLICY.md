# Privacy Policy for RideSync

**Effective Date:** January 2, 2027 · **Notice Version:** `2027.01`  
**Developer:** ThinkingParts (`support@thinkingparts.com`)  
**App Package:** `com.thinkingparts.ridesync`

RideSync is an Android ride-booking comparison utility that helps you compare fares and launch Uber, Ola, Rapido, Bharat Taxi, and Namma Yatri from one screen.

## 1. Information We Access and How It Is Used

### Location Data
- RideSync accesses approximate and precise device location (`ACCESS_COARSE_LOCATION`, `ACCESS_FINE_LOCATION`) only when you grant permission in order to extract latitude/longitude coordinates, detect your current pickup location, center the map, reverse-geocode map pins, and compute straight-line route estimates. RideSync never requests background location (`ACCESS_BACKGROUND_LOCATION`).
- Coordinates and selected pickup/dropoff addresses are sent to **Google Maps SDK for Android** and **Google Places API**, and transferred locally to whichever third-party ride app you choose to launch: **Uber** (`pickup`/`dropoff` coordinates, names, and formatted addresses via URI), **Ola** (`lat`/`lng`, `drop_lat`/`drop_lng`, and landing page via URI), and **Rapido**, **Bharat Taxi**, or **Namma Yatri** via package launch Intent (entered in-app locally only when you enable Accessibility automation).
- Google Maps Platform and Google Play Services automatically collect technical request metadata (device model, OS version, SDK version, internal usage attribution ID, and IP address) governed by Google's Privacy Policy and Maps Terms. RideSync does **not** claim Google deletes location queries immediately after a search ends.

### Accessibility Service (`RideAccessibilityService`)
- RideSync includes an optional Android Accessibility Service (**RideSync Ride Automation**) that you explicitly enable in Android Settings.
- When you trigger a fare scan or booking handoff, `RideAccessibilityService` reads visible UI elements inside supported third-party ride apps (Uber, Ola, Rapido, Bharat Taxi, Namma Yatri) solely on your device to enter your selected pickup/dropoff locations, choose your selected vehicle category, and extract displayed fare and ETA values back into RideSync.
- **No screen contents, personal messages, passwords, payment details, or accessibility logs are transmitted to ThinkingParts servers.** Accessibility diagnostics stay strictly on your device.

### Advertising, Usage Analytics & Crash Diagnostics
- RideSync uses **Google Mobile Ads (AdMob)** to display banner and interstitial ads. Google Mobile Ads may collect device identifiers (including the Android Advertising ID / `AD_ID`), IP address, ad interaction events, and diagnostic information in accordance with Google's Privacy Policy (`https://policies.google.com/privacy`).
- RideSync supports optional, opt-in **Firebase Analytics** and **Firebase Crashlytics** (both **disabled by default** on new installations and debug/unconfigured open-source builds).
- **Independent Privacy Controls & Disclosure Center**: Inside **Options ▾ → Privacy Settings** and **Data Disclosures & Retention**, you can inspect purpose-specific data points, recipients, and retention schedules, independently enable or disable **Usage Analytics** and **Crash Diagnostics**, or withdraw optional consents at any time. **Firebase Performance Monitoring** is **not integrated / inactive** in RideSync.
- **Strict Data Minimization**: When you opt in, RideSync explicitly disables Advertising ID (`AD_ID`), app-set/analytics SSAID, and ad personalization signals for Firebase Analytics. RideSync never logs or transmits phone numbers, emails, names, exact GPS coordinates, street addresses, search queries, saved place labels, authentication tokens, booking IDs, API keys, or feedback message text to Firebase. Non-fatal diagnostic messages are sanitized on-device before reporting.

### Local Storage, Consent Ledger & Backup Exclusions
- Your explicitly labeled Saved Places (`Home`, `Work`, etc.), app preferences, privacy consent choices (purpose, status, timestamp, notice version, and source), and non-personal review-prompt eligibility counters stay locally on your device using Android `SharedPreferences`.
- Dropoff locations are transient to the active search session and are not saved persistently on disk; unlabeled recent searches and stale caches auto-expire within **24 hours**. Superseded consent audit records are kept locally for **12 months (365 days)** and automatically purged upon expiration.
- **Android Auto Backup is disabled (`allowBackup="false"`)** with explicit backup/transfer exclusion rules so location history and consent logs are excluded from cloud backups.

### User Feedback & In-App Reviews
- **Email Feedback (`support@thinkingparts.com`)**: Sending feedback is completely optional and drafts an email locally inside your email app (`ACTION_SENDTO`). RideSync operates no feedback backend and never attaches GPS coordinates, pickup/destination addresses, saved-place labels, ride credentials, payment info, or raw accessibility logs. Emails received at `support@thinkingparts.com` target deletion **90 days** after resolution unless legal retention is required; external email providers follow their own policies.
- **Google Play In-App Review**: RideSync uses Google Play's native In-App Review API (`ReviewManager`) without pre-screening; any ratings or reviews are processed directly by Google Play under Google's retention policies.

## 2. Data Sharing and Sale
- ThinkingParts does **not** operate user accounts, does **not** collect ride history on external servers, and does **not** sell your personal data.
- Data processed by third-party SDKs (Google Maps Platform, Google Mobile Ads, and opt-in Firebase Analytics / Firebase Crashlytics) and third-party ride apps (Uber, Ola, Rapido, Bharat Taxi, Namma Yatri) is governed by their respective privacy policies.

## 3. Data Retention & Deletion
- **Local Retention & Automated Cleanup**: Transient location searches expire automatically within **24 hours**, current consent choices stay while installed, and superseded consent logs expire after **12 months (365 days)**. Tap **Clear Transient Search & Cache** inside **Options ▾ → Privacy Settings** (or **Data Disclosures & Retention**) to clear transient data immediately while keeping Saved Places.
- **Third-Party Retention**:
  - **Firebase Analytics** (when opted in): Configured for **2 months** user-level and event-level retention with reset-on-new-activity disabled (standard aggregated reports are not subject to the 2-month expiry).
  - **Firebase Crashlytics** (when opted in): Retains crash traces and installation identifiers for **90 days** before Google's deletion workflow begins across live and backup systems (instant deletion from Google backups cannot be guaranteed).
  - **Google Maps Platform, AdMob, Google Play & Ride Providers**: Governed by their respective privacy policies.
- **Deleting Data & Revoking Controls**: Delete saved places anytime in **Saved** locations, disable **Usage Analytics** / **Crash Diagnostics** or tap **Withdraw Optional Consents** anytime in **Options ▾ → Privacy Settings / Data Disclosures**, disable **RideSync Ride Automation** in Android Accessibility Settings, revoke Location permission in Android App Settings, or email **support@thinkingparts.com** for support-correspondence deletion requests.

## 4. Children's Privacy
- RideSync is intended for users aged 18 and older and is not directed to children.

## 5. Contact Us
If you have questions about this Privacy Policy, contact us at **support@thinkingparts.com**.
