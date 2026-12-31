# Analytics Event Catalog — RideSync

All custom analytics events flow through [`AppTelemetry`](../app/src/main/java/com/thinkingparts/ridesync/telemetry/AppTelemetry.kt) and [`TelemetryCoordinator`](../app/src/main/java/com/thinkingparts/ridesync/telemetry/AppTelemetry.kt) using constants defined in [`AnalyticsContract.kt`](../app/src/main/java/com/thinkingparts/ridesync/telemetry/AnalyticsContract.kt).

Firebase automatic lifecycle events (`app_open`, `first_open`) are **not** manually duplicated.

---

## 1. Privacy & Sanitization Rules

Before any event leaves [`TelemetryCoordinator`](../app/src/main/java/com/thinkingparts/ridesync/telemetry/AppTelemetry.kt):
1. **Opt-in Check:** Ignored unless `BuildConfig.FIREBASE_CONFIGURED == true`, build variant is eligible (`!DEBUG || FIREBASE_DEBUG_OPT_IN`), **and** `Usage Analytics` toggle is enabled.
2. **Allowlisted Parameters Only (`AnalyticsParams.ALLOWED_KEYS`):** Unrecognized parameter keys are dropped.
3. **Zero PII / Credentials (`TelemetrySanitizer`):**
   - Values matching API keys (`AIza...`), bearer/auth tokens, email addresses, phone numbers, or `lat, lng` coordinates are redacted to `[REDACTED_*]`.
   - Values are capped at 100 characters; event names are lowercase snake_case capped at 40 characters.
   - Pickup/dropoff events pass only coarse source categories (`"saved_place"` or `"map_or_search"`), **never** street addresses, coordinates, or user-defined saved-place names.
   - Feedback events pass only category & optional provider ID, **never** message body text or contact email.
4. **Deduplication (`TelemetryRateLimiter`):** Identical event signatures within `1500 ms` are collapsed.

---

## 2. Standard Parameters (`AnalyticsParams`)

Default parameters automatically attached when analytics collection is active:
- `app_version` (`String`): Build version name (e.g. `1.4.2`).
- `language_code` (`String`): Active UI language tag (`en` or `hi`).

Additional allowlisted parameters:
- `screen_name` (`String`): Logical screen identifier (`home`, `onboarding`, `accessibility_guide`, `open_source_licenses`).
- `screen_class` (`String`): Activity class name.
- `provider_name` (`String`): Canonical provider ID (`uber`, `ola`, `rapido`, `bharat_taxi`, `namma_yatri`).
- `result_status` (`String`): Low-cardinality outcome/mode token (e.g. `batch`, `single`, `deep_link`, `play_store`, `all_succeeded`, `partial`, `live`, `estimate_only`).
- `error_category` (`String`): Normalized non-sensitive failure classification or feedback category.
- `onboarding_step` (`String`): FTUE step key (`welcome`, `compare_demo`, `connect_apps`, `location`, `accessibility`).
- `permission_type` (`String`): Permission type (`location`, `accessibility`).
- `response_time_ms` (`Long`): Operation duration in milliseconds.
- `retry_count` (`Long`): Retry count for recoverable map/location retries.
- `provider_count` (`Long`): Number of providers targeted or displayed.

---

## 3. Custom Event Reference

### Application Lifecycle
| Event Name | Trigger Condition | Parameters |
|---|---|---|
| `screen_view` | `onResume()` of `MainActivity`, `OnboardingActivity`, `AccessibilityGuideActivity`, `OpenSourceLicensesActivity` | `screen_name`, `screen_class`, `app_version`, `language_code` |

### First-Time User Experience (Onboarding)
| Event Name | Trigger Condition | Parameters |
|---|---|---|
| `onboarding_started` | `OnboardingActivity` launches | `result_status` (`fresh` \| `replay`) |
| `onboarding_step_viewed` | User navigates to an onboarding step | `onboarding_step` |
| `onboarding_completed` | User completes Step 5 (`Accessibility`) in FTUE | `app_version`, `language_code` |
| `onboarding_skipped` | User taps **Skip** during onboarding | `onboarding_step` |
| `permission_requested` | App launches runtime Location permission dialog or opens Accessibility setup | `permission_type` (`location` \| `accessibility`) |
| `permission_granted` | User grants foreground location permission or enables `RideAccessibilityService` | `permission_type` |
| `permission_denied` | User declines location permission prompt | `permission_type` |

### Ride Search Journey
| Event Name | Trigger Condition | Parameters |
|---|---|---|
| `ride_search_started` | User triggers batch scan (`Scan All Apps`) or single-provider fare scan | `provider_count`, `result_status` (`batch` \| `single`) |
| `pickup_selected` | Pickup point set or updated | `result_status` (`saved_place` \| `map_or_search`) |
| `destination_selected` | Dropoff point set or updated | `result_status` (`saved_place` \| `map_or_search`) |
| `ride_search_completed` | Batch or single live fare scan completes with `>= 1` provider result | `provider_count`, `result_status` (`all_succeeded` \| `partial`), `response_time_ms` |
| `ride_search_failed` | Scan fails or times out across targeted providers | `error_category`, `response_time_ms`, optional `provider_name` |
| `ride_search_cancelled` | User stops automation or scan cancels mid-flight | `app_version`, `language_code` |

### Ride Provider Engagement
| Event Name | Trigger Condition | Parameters |
|---|---|---|
| `provider_viewed` | Provider card renders in comparison UI (deduped per route state) | `provider_name` (`uber`, `ola`, `rapido`, `bharat_taxi`, `namma_yatri`) |
| `provider_selected` | User taps **Scan** or **Book / Install** on a provider card | `provider_name`, `result_status` (`scan` \| `book`) |
| `provider_launch_attempted` | `ProviderAppLauncher.launchProvider` initiates app or store handoff | `provider_name`, `result_status` (`installed` \| `not_installed`) |
| `provider_launch_success` | Deep link, package launcher, or Play Store intent opens cleanly (**never** recorded as a confirmed booking) | `provider_name`, `result_status` (`deep_link` \| `deep_link_fallback` \| `package_launcher` \| `play_store` \| `play_store_web`) |
| `provider_launch_failed` | Intent launch fails with exception | `provider_name`, `error_category` |
| `provider_unavailable` | Provider app not installed or has no launchable activity | `provider_name` |
| `fare_comparison_viewed` | Fare cards / matrix rendered for active route | `provider_count`, `result_status` (`live` \| `estimate_only`) |

### Google Maps & Location Resilience
| Event Name | Trigger Condition | Parameters |
|---|---|---|
| `map_load_failed` | Maps SDK load failure / timeout reported via `MapsTelemetryTracker` | `error_category`, `result_status` (`permanent` \| `recoverable`) |
| `location_fetch_failed` | Fused / LocationManager location lookup fails | `error_category`, `result_status` |
| `address_search_failed` | Places Autocomplete, Place Details, Geocode, or Reverse Geocode fails | `error_category`, `result_status` |
| `route_fetch_failed` | Route/distance calculation fails | `error_category`, `result_status` |
| `map_error_retry` | User taps **Retry** on fallback maps/location banner | `result_status` (banner type), `retry_count` |

### Language Settings
| Event Name | Trigger Condition | Parameters |
|---|---|---|
| `language_changed` | User selects English (`en`) or Hindi (`hi`) in Settings or FTUE | `language_code` |

### Feedback & In-App Review
| Event Name | Trigger Condition | Parameters |
|---|---|---|
| `feedback_opened` | Feedback bottom sheet opens | `result_status` (`send_feedback` \| `report_problem` \| `suggest_feature` \| error banner type) |
| `feedback_submitted` | User launches email chooser cleanly with validated feedback form | `error_category` (selected feedback category), optional `provider_name` |
| `feedback_failed` | Email composer unavailable (`no_email_app`) or failed (`email_launch_failed`) | `error_category` |
| `rating_prompt_requested` | Eligible In-App Review flow initiated via `ReviewManager` | `app_version`, `language_code` |
| `rating_prompt_shown` | Google Play `ReviewManager.launchReviewFlow` completed cleanly (does **not** imply user submitted a rating) | `app_version`, `language_code` |
| `rating_prompt_failed` | In-App Review flow request or launch failed | `error_category` |

---

## 4. Product Analytics Funnels

Configure these closed/open funnels in **Firebase Console → Analytics → Funnels** (or GA4 Explorations):

1. **Onboarding Funnel**
   `first_open` → `onboarding_started` → `onboarding_completed` → `ride_search_started`
2. **Ride Discovery Funnel**
   `ride_search_started` → `pickup_selected` → `destination_selected` → `ride_search_completed` → `provider_selected` → `provider_launch_success`
3. **Feedback Funnel**
   `feedback_opened` → `feedback_submitted`
