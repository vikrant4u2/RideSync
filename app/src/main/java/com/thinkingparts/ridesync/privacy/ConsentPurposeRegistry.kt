package com.thinkingparts.ridesync.privacy

/**
 * Centralized, version-controlled consent purpose and data processing registry for RideSync.
 * Audited directly against RideSync source code, manifest permissions, and Gradle SDK dependencies.
 */
object ConsentPurposeRegistry {

    const val NOTICE_VERSION = "2027.01"

    // Retention constants
    const val TRANSIENT_SEARCH_TTL_MILLIS = 24L * 60L * 60L * 1000L // 24 hours max fallback cap for transient spots
    const val SUPERSEDED_CONSENT_RETENTION_DAYS = 365L // 12 months for superseded audit records
    const val SUPERSEDED_CONSENT_RETENTION_MILLIS = SUPERSEDED_CONSENT_RETENTION_DAYS * 24L * 60L * 60L * 1000L
    const val ANALYTICS_RETENTION_MONTHS = 2
    const val CRASHLYTICS_RETENTION_DAYS = 90
    const val PERF_IP_RETENTION_DAYS = 30
    const val PERF_DATA_RETENTION_DAYS = 60
    const val FEEDBACK_RESOLUTION_TARGET_DAYS = 90

    val allPurposes: List<ConsentPurpose> = listOf(
        ConsentPurpose(
            purposeId = ConsentPurposeId.LOCATION_SERVICES,
            title = "Location Services",
            description = "Determines your pickup point, displays nearby map context, searches places, reverse-geocodes pinned spots, and calculates straight-line route estimates.",
            dataPoints = listOf(
                ConsentDataPoint(
                    dataPointName = "Latitude & Longitude Coordinates",
                    description = "Current device coordinates retrieved via FusedLocationProviderClient / Android LocationManager, or pinned on the map.",
                    collectionSource = "Device GPS / Wi-Fi / Network location sensors (only when foreground location permission is granted) or map pin / place selection.",
                    processingReason = "Center the map, match your nearest saved pickup spot, compute distance estimates, and pre-fill pickup/dropoff points.",
                    storageLocation = "In-memory active session caches (BoundedTtlCache, 3–5 min) and transient local pickup state (auto-cleared on expiry or manual reset); user-labeled Saved Places remain on-device until deleted.",
                    retentionPeriod = "Transient route coordinates: active session / max 24h auto-purge. Labeled Saved Places: until deleted by user."
                ),
                ConsentDataPoint(
                    dataPointName = "Pickup & Destination Addresses",
                    description = "Place names, formatted addresses, and Place IDs searched or reverse-geocoded.",
                    collectionSource = "User search input, map pin reverse-geocoding, Places SDK (New), or Android Geocoder.",
                    processingReason = "Display human-readable locations and supply location context when opening ride apps.",
                    storageLocation = "In-memory session cache (BoundedTtlCache) on device; Android backup disabled.",
                    retentionPeriod = "Active ride search session only (unlabeled recent entries auto-expire within 24h; no persistent dropoff storage)."
                ),
                ConsentDataPoint(
                    dataPointName = "Maps & Places SDK Request Metadata",
                    description = "Technical request metadata (OS version, device model, Maps/Places SDK version, internal usage attribution ID, and IP address).",
                    collectionSource = "Collected automatically by Google Maps SDK for Android and Places SDK when initializing or querying.",
                    processingReason = "Map rendering, autocomplete API delivery, abuse prevention, and Google SDK troubleshooting.",
                    storageLocation = "Processed by Google Maps Platform / Google Play Services.",
                    retentionPeriod = "Governed by Google Privacy Policy and Google Maps Platform Terms."
                )
            ),
            processingReason = "Core route selection, place lookup, map display, and distance estimation.",
            storageLocation = "On-device RAM caches + local SharedPreferences (excluded from Android Auto Backup).",
            dataRecipients = listOf(
                "Google Maps Platform (Maps SDK for Android, Places SDK for Android)",
                "Google Play Services (FusedLocationProviderClient)"
            ),
            retentionPolicy = ConsentRetentionPolicy(
                localRetention = "Transient pickup/dropoff route data is held for the active search session only and pruned automatically; explicitly labeled Saved Places stay locally until deleted.",
                thirdPartyRetention = "As defined by Google's applicable Google Maps Platform and Google Privacy Policy retention rules. RideSync does not claim Google deletes location queries immediately after a search ends.",
                controlType = RetentionControlType.PROVIDER_MANAGED,
                notes = "RideSync never requests ACCESS_BACKGROUND_LOCATION and does not read Location.getAccuracy() in app code."
            ),
            deletionMechanism = "Tap 'Clear Search & Telemetry Data' in Data & Privacy Disclosures, delete saved spots in Saved Locations, revoke Location permission in Android Settings, or uninstall the app.",
            consequencesOfDeclining = "Automatic GPS pickup detection is skipped; you can still search or enter pickup and dropoff addresses manually and use Saved Places.",
            isOptional = true,
            isActive = true,
            noticeVersion = NOTICE_VERSION
        ),
        ConsentPurpose(
            purposeId = ConsentPurposeId.RIDE_PROVIDER_INTEGRATION,
            title = "Ride Provider Integration",
            description = "Transfers route details to the ride-hailing app you select via deep links / package launch intents, and optionally reads fares on-device via RideSync Ride Automation.",
            dataPoints = listOf(
                ConsentDataPoint(
                    dataPointName = "Pickup & Destination Coordinates",
                    description = "Latitude and longitude of chosen pickup and dropoff spots.",
                    collectionSource = "Active RideSync search session.",
                    processingReason = "Pre-fill pickup and destination inside supported provider links where accepted.",
                    storageLocation = "Held in-memory during active handoff and passed locally via Android Intent.",
                    retentionPeriod = "Active ride search session only on-device."
                ),
                ConsentDataPoint(
                    dataPointName = "Pickup & Destination Addresses / Names",
                    description = "Place name and formatted address string for pickup and dropoff.",
                    collectionSource = "Active RideSync search session.",
                    processingReason = "Transferred via Uber deep-link query params or entered on-device via RideAccessibilityService when enabled.",
                    storageLocation = "Held in-memory during active handoff only.",
                    retentionPeriod = "Active ride search session only on-device."
                ),
                ConsentDataPoint(
                    dataPointName = "Selected Ride Provider & Vehicle Category",
                    description = "Chosen ride app (Uber, Ola, Rapido, Bharat Taxi, Namma Yatri) and requested category (Bike, Auto, Mini, Sedan, SUV).",
                    collectionSource = "User selection in RideSync UI.",
                    processingReason = "Launch the selected provider app or execute sequential on-device fare scanning.",
                    storageLocation = "In-memory session state and local preference list (preferred_scan_providers).",
                    retentionPeriod = "Scan request: active session only. Default app filter preference: locally until changed."
                )
            ),
            processingReason = "Launch third-party ride apps with your route or retrieve live quotes on-device using Accessibility Service.",
            storageLocation = "On-device Intent handoff and RAM-only AutomationStateRepository (zero external ThinkingParts servers).",
            dataRecipients = listOf(
                "User-selected third-party ride app: Uber, Ola, Rapido, Bharat Taxi, or Namma Yatri"
            ),
            retentionPolicy = ConsentRetentionPolicy(
                localRetention = "Active ride search session only; extracted live quotes and last 30 in-memory automation status lines remain in RAM only.",
                thirdPartyRetention = "Governed by the selected ride provider's privacy policy once RideSync hands off your request or enters data into their app.",
                controlType = RetentionControlType.PROVIDER_MANAGED,
                notes = "RideSync never uploads Accessibility screen contents, credentials, or booking identifiers to ThinkingParts or Firebase."
            ),
            deletionMechanism = "Clear transient session data in Data & Privacy Disclosures, close RideSync, or disable RideSync Ride Automation in Android Accessibility Settings.",
            consequencesOfDeclining = "If RideSync Ride Automation is declined, automated live fare scans are skipped, while estimated fares and manual provider app launches continue working.",
            isOptional = false,
            isActive = true,
            noticeVersion = NOTICE_VERSION,
            providerTransfers = listOf(
                ProviderTransferDisclosure(
                    providerId = "uber",
                    providerName = "Uber",
                    transferredFields = "pickup[latitude], pickup[longitude], pickup[nickname], pickup[formatted_address], dropoff[latitude], dropoff[longitude], dropoff[nickname], dropoff[formatted_address] (app scheme omits formatted_address)",
                    transportMechanism = "Android VIEW Intent (https://m.uber.com/ul/ or uber:// fallback) + optional local Accessibility UI automation"
                ),
                ProviderTransferDisclosure(
                    providerId = "ola",
                    providerName = "Ola",
                    transferredFields = "lat, lng (pickup coords), drop_lat, drop_lng (dropoff coords), landing_page=bk (book.olacabs.com fallback uses coords only)",
                    transportMechanism = "Android VIEW Intent (olacabs://app/launch or https://book.olacabs.com/ fallback) + optional local Accessibility UI automation"
                ),
                ProviderTransferDisclosure(
                    providerId = "rapido",
                    providerName = "Rapido",
                    transferredFields = "No coordinates or addresses sent in launch Intent URI; pickup/dropoff addresses and vehicle category entered locally in app UI only if RideAccessibilityService is enabled",
                    transportMechanism = "Package launcher Intent + optional on-device Accessibility UI automation"
                ),
                ProviderTransferDisclosure(
                    providerId = "bharat_taxi",
                    providerName = "Bharat Taxi",
                    transferredFields = "No coordinates or addresses sent in launch Intent URI; pickup/dropoff addresses and vehicle category entered locally in app UI only if RideAccessibilityService is enabled",
                    transportMechanism = "Package launcher Intent + optional on-device Accessibility UI automation"
                ),
                ProviderTransferDisclosure(
                    providerId = "namma_yatri",
                    providerName = "Namma Yatri",
                    transferredFields = "No coordinates or addresses sent in launch Intent URI; pickup/dropoff addresses and vehicle category entered locally in app UI only if RideAccessibilityService is enabled",
                    transportMechanism = "Package launcher Intent + optional on-device Accessibility UI automation"
                )
            )
        ),
        ConsentPurpose(
            purposeId = ConsentPurposeId.USAGE_ANALYTICS,
            title = "Usage Analytics",
            description = "Measures screen views, onboarding progress, coarse ride comparison funnels, provider selections, and language changes to improve RideSync without tracking personal addresses or identity.",
            dataPoints = listOf(
                ConsentDataPoint(
                    dataPointName = "App Interaction, Onboarding, Search & Provider Events",
                    description = "Custom events: screen_view, onboarding_*, permission_*, ride_search_*, pickup_selected / destination_selected (coarse 'saved_place' or 'map_or_search' only), provider_*, fare_comparison_viewed, map_*_failed, map_error_retry, language_changed, feedback_*, rating_prompt_*; plus automatic Firebase Analytics lifecycle events (app_open, first_open, session_start).",
                    collectionSource = "AppTelemetry facade and Firebase Analytics SDK (active only when Firebase is configured, release/opted-in build, and Usage Analytics toggle is ON).",
                    processingReason = "Understand feature adoption, onboarding drop-offs, provider launch reliability, and map fallback frequency.",
                    storageLocation = "Google Firebase Analytics servers (Google LLC).",
                    retentionPeriod = "2 months for event-level and user-level data with reset-on-new-activity disabled (standard aggregated reports are exempt from the 2-month expiry)."
                ),
                ConsentDataPoint(
                    dataPointName = "Language, App Version, OS & Device Model Metadata",
                    description = "Active UI language code ('en' or 'hi'), RideSync app version, Android OS version, and device model.",
                    collectionSource = "AppTelemetry default parameters & Firebase Analytics SDK.",
                    processingReason = "Segment stability and funnel metrics across Android versions and English/Hindi localizations.",
                    storageLocation = "Google Firebase Analytics servers.",
                    retentionPeriod = "2 months for user/event-level data (aggregated overview reports retained independently by Google Analytics)."
                ),
                ConsentDataPoint(
                    dataPointName = "App Instance & Firebase Installation Identifiers + Coarse Geo",
                    description = "Firebase App Instance ID, Firebase Installation ID, and IP-derived approximate geographic region (ADID, analytics SSAID, and ad personalization signals are disabled in manifest).",
                    collectionSource = "Collected automatically by Firebase Analytics SDK upon opt-in.",
                    processingReason = "Session attribution and country/region usage grouping without Advertising ID tracking.",
                    storageLocation = "Google Firebase Analytics servers.",
                    retentionPeriod = "2 months for event/user-level data with reset-on-new-activity disabled; unlinked when consent is withdrawn."
                )
            ),
            processingReason = "Optional anonymized product analytics and funnel measurement.",
            storageLocation = "Google Firebase Analytics (when opted in); zero data sent when OFF or unconfigured.",
            dataRecipients = listOf("Google LLC (Firebase Analytics — free Spark tier)"),
            retentionPolicy = ConsentRetentionPolicy(
                localRetention = "Rate-limiter keys held in RAM only during current app process.",
                thirdPartyRetention = "2 months configured in Firebase / Google Analytics for user-level and event-level data with reset-on-new-activity disabled; standard aggregated reports are not governed by this 2-month user/event deletion window.",
                controlType = RetentionControlType.CONFIGURABLE_IN_FIREBASE_CONSOLE,
                notes = "Exact GPS coordinates, street addresses, saved place labels, search text, emails, phones, tokens, and API keys are never sent to Analytics."
            ),
            deletionMechanism = "Switch OFF 'Usage Analytics' anytime in Privacy Settings or Data & Privacy Disclosures, tap 'Withdraw Optional Consents', or email support@thinkingparts.com for assistance.",
            consequencesOfDeclining = "None. All fare comparison, maps, saved places, accessibility automation, and ride booking flows work identically.",
            isOptional = true,
            isActive = true,
            noticeVersion = NOTICE_VERSION
        ),
        ConsentPurpose(
            purposeId = ConsentPurposeId.CRASH_DIAGNOSTICS,
            title = "Crash Diagnostics",
            description = "Captures fatal crashes, ANRs, and sanitized recoverable exceptions so stability regressions can be diagnosed.",
            dataPoints = listOf(
                ConsentDataPoint(
                    dataPointName = "Crash Stack Traces, ANRs & Sanitized Non-Fatal Exceptions",
                    description = "Stack traces, crash timestamp, sanitized exception messages (SanitizedDiagnosticException with API keys/tokens/emails/phones/coords stripped), and sanitized diagnostic breadcrumbs.",
                    collectionSource = "Firebase Crashlytics SDK and AppTelemetry.recordNonFatal (when Crash Diagnostics toggle is ON).",
                    processingReason = "Fix crashes, ANRs, provider launch errors, and Maps/Places SDK failures.",
                    storageLocation = "Google Firebase Crashlytics servers (Google LLC).",
                    retentionPeriod = "90 days before Google Firebase begins deletion across live and backup systems."
                ),
                ConsentDataPoint(
                    dataPointName = "App State Keys, Device Metadata & Installation UUID",
                    description = "Low-cardinality keys (current_screen, ride_provider, language_code, error_category, operation_name, network_available), app version, Android OS version, device model, and Crashlytics / Firebase Installation ID.",
                    collectionSource = "Collected automatically by Crashlytics SDK and AppTelemetry context updates.",
                    processingReason = "Reproduce release crashes by screen, provider, connectivity, or language.",
                    storageLocation = "Google Firebase Crashlytics servers.",
                    retentionPeriod = "90 days before Firebase deletion workflow begins (complete removal across geo-redundant backups follows Google retention schedules)."
                )
            ),
            processingReason = "Optional stability monitoring and crash remediation.",
            storageLocation = "Google Firebase Crashlytics (when opted in); disabled by default.",
            dataRecipients = listOf("Google LLC (Firebase Crashlytics — free Spark tier)"),
            retentionPolicy = ConsentRetentionPolicy(
                localRetention = "Crashlytics local pending crash cache on device until uploaded or cleared; zero crash uploads when consent is OFF.",
                thirdPartyRetention = "90 days before Firebase Crashlytics begins deletion of crash traces and installation identifiers from live and backup systems (cannot promise instant deletion from Google backups).",
                controlType = RetentionControlType.PROVIDER_MANAGED,
                notes = "Routine cancellations and permission denials are filtered out by ExpectedCancellationFilter and never reported."
            ),
            deletionMechanism = "Switch OFF 'Crash Diagnostics' anytime in Privacy Settings or Data & Privacy Disclosures, or withdraw optional consents.",
            consequencesOfDeclining = "None. All core ride comparison and booking features continue normally without sending crash telemetry.",
            isOptional = true,
            isActive = true,
            noticeVersion = NOTICE_VERSION
        ),
        ConsentPurpose(
            purposeId = ConsentPurposeId.PERFORMANCE_MONITORING,
            title = "Performance Monitoring",
            description = "Reserved configuration for future Firebase Performance Monitoring integration. Currently NOT implemented and NOT active in RideSync.",
            dataPoints = listOf(
                ConsentDataPoint(
                    dataPointName = "App Startup, Screen Rendering, Network Metrics & Metadata (Planned / Inactive)",
                    description = "Would cover startup/screen trace durations, HTTP response codes/payload sizes, device/app metadata, IP address, and Firebase installation IDs once integrated.",
                    collectionSource = "Not collected — firebase-perf SDK is not included in RideSync.",
                    processingReason = "Reserved for future opt-in latency diagnostics once implemented.",
                    storageLocation = "None currently (not collected).",
                    retentionPeriod = "Target Firebase defaults once activated: 30 days for IP-associated events; 60 days for installation-associated/de-identified performance data."
                )
            ),
            processingReason = "Inactive — registered for governance consistency; not active until SDK integration is shipped.",
            storageLocation = "None (not implemented).",
            dataRecipients = emptyList(),
            retentionPolicy = ConsentRetentionPolicy(
                localRetention = "None stored locally.",
                thirdPartyRetention = "Firebase Performance Monitoring defaults (30 days IP-associated events; 60 days de-identified performance data) will apply only if/when activated in a future release.",
                controlType = RetentionControlType.PROVIDER_MANAGED,
                notes = "Inactive purpose: no consent is solicited and zero data is collected in the current release."
            ),
            deletionMechanism = "Not applicable while inactive.",
            consequencesOfDeclining = "Not applicable while inactive.",
            isOptional = true,
            isActive = false,
            noticeVersion = NOTICE_VERSION
        ),
        ConsentPurpose(
            purposeId = ConsentPurposeId.CONSENT_MANAGEMENT,
            title = "Consent Management",
            description = "Maintains an on-device verifiable audit trail of your privacy choices, disclosure version, and consent timestamps.",
            dataPoints = listOf(
                ConsentDataPoint(
                    dataPointName = "Consent Purpose, Status, Timestamp, Notice Version & Source",
                    description = "Purpose ID, granted/declined/withdrawn status, UTC epoch timestamp, disclosure notice version (e.g., 2027.01), and entry source (Onboarding, Privacy Settings, Data Disclosures, System Permission).",
                    collectionSource = "User interaction with RideSync consent switches, permission prompts, and onboarding disclosures.",
                    processingReason = "Enforce user opt-in/opt-out choices at runtime and preserve accountable proof of consent changes.",
                    storageLocation = "Local device storage only (SharedPreferences 'ridesync_consent_ledger', excluded from Android backup).",
                    retentionPeriod = "Current active consent record: kept while RideSync remains installed. Superseded historical records: 12 months (365 days), then automatically purged."
                )
            ),
            processingReason = "Honor privacy preferences locally and satisfy verifiable consent recordkeeping without external tracking.",
            storageLocation = "Local device SharedPreferences only (never uploaded).",
            dataRecipients = listOf("None (stored strictly on your device)"),
            retentionPolicy = ConsentRetentionPolicy(
                localRetention = "Current decision retained while installed; superseded records retained for 12 months (365 days) and automatically purged on expiration by RetentionCleanupManager.",
                thirdPartyRetention = "None — consent ledger records stay strictly on-device.",
                controlType = RetentionControlType.LOCAL_CONFIGURED_TTL,
                notes = "Backed-up exclusion prevents superseded consent logs from lingering in Google Drive backups."
            ),
            deletionMechanism = "Clear app storage or uninstall RideSync (or clear expired/non-essential local records from Data & Privacy Disclosures).",
            consequencesOfDeclining = "Required locally in order to remember and enforce your consent choices.",
            isOptional = false,
            isActive = true,
            noticeVersion = NOTICE_VERSION
        ),
        ConsentPurpose(
            purposeId = ConsentPurposeId.APPLICATION_FEEDBACK,
            title = "Application Feedback",
            description = "Lets you voluntarily send support/feedback emails via your email client or rate RideSync on Google Play. RideSync has no feedback server.",
            dataPoints = listOf(
                ConsentDataPoint(
                    dataPointName = "Feedback Message, Category & Optional Contact Email / Device Diagnostics",
                    description = "User-composed feedback category, message description, optional reply email, app version/language, and optional device model/Android version (only when user switches ON diagnostics toggle).",
                    collectionSource = "Typed voluntarily by you in the Feedback bottom sheet to pre-fill an ACTION_SENDTO email draft in your own email app; NOT stored by RideSync.",
                    processingReason = "Allow you to review and send support inquiries to support@thinkingparts.com.",
                    storageLocation = "Drafted transiently in RAM to populate your email app; sent emails reside in ThinkingParts support inbox and your email provider.",
                    retentionPeriod = "Zero local retention by RideSync; target 90 days after resolution for support emails under ThinkingParts' control (external email providers follow their own policies)."
                ),
                ConsentDataPoint(
                    dataPointName = "Google Play Ratings (via Official ReviewManager / Play Store)",
                    description = "Ratings or reviews submitted directly inside Google Play's native In-App Review dialog or Play Store listing.",
                    collectionSource = "Submitted directly to Google Play by the user (RideSync only tracks local non-personal prompt eligibility counters).",
                    processingReason = "Allow users to rate RideSync publicly on Google Play without pre-screening.",
                    storageLocation = "Processed and stored by Google Play (Google LLC); RideSync never receives rating scores or review content via the In-App Review API.",
                    retentionPeriod = "Governed by Google Play's retention and developer console policies."
                )
            ),
            processingReason = "Respond to user support requests and enable optional Play Store ratings.",
            storageLocation = "No RideSync database or feedback server; email drafts handed to user's email app (`support@thinkingparts.com`); ratings handled by Google Play.",
            dataRecipients = listOf(
                "User-selected Email App → ThinkingParts Support (support@thinkingparts.com)",
                "Google Play (native ReviewManager / Play Store listing)"
            ),
            retentionPolicy = ConsentRetentionPolicy(
                localRetention = "RideSync stores zero feedback messages or rating values locally (only non-personal review prompt counters & cooldown timestamps).",
                thirdPartyRetention = "Target 90 days following issue resolution for emails received at support@thinkingparts.com unless legal retention applies; external email providers and Google Play follow their respective policies.",
                controlType = RetentionControlType.LOCAL_CONFIGURED_TTL,
                notes = "Audit verified: RideSync never attaches GPS coordinates, street addresses, saved place labels, credentials, or raw Accessibility logs to email drafts."
            ),
            deletionMechanism = "Email support@thinkingparts.com to request deletion of prior support correspondence, or clear Play Store reviews directly in your Google Play account.",
            consequencesOfDeclining = "Completely optional; no impact on any app functionality.",
            isOptional = true,
            isActive = true,
            noticeVersion = NOTICE_VERSION
        ),
        ConsentPurpose(
            purposeId = ConsentPurposeId.ADVERTISING,
            title = "Advertising (Google AdMob)",
            description = "Displays adaptive banner ads and occasional pre-scan interstitial ads via Google Mobile Ads SDK to keep RideSync free.",
            dataPoints = listOf(
                ConsentDataPoint(
                    dataPointName = "Ad Identifiers (AD_ID), IP Address, Ad Interactions & Ad Diagnostics",
                    description = "Android Advertising ID, IP address, banner/interstitial impressions & clicks, and ad-load diagnostic telemetry.",
                    collectionSource = "Collected automatically by Google Mobile Ads SDK (`com.google.android.gms:play-services-ads`).",
                    processingReason = "Serve banner/interstitial ads, measure ad performance, and prevent ad fraud.",
                    storageLocation = "Processed by Google Mobile Ads (Google LLC).",
                    retentionPeriod = "Governed by Google's Privacy Policy and Google AdMob data retention schedules."
                )
            ),
            processingReason = "Monetize RideSync with free-to-use ride comparisons.",
            storageLocation = "Google Mobile Ads SDK servers (Google LLC).",
            dataRecipients = listOf("Google LLC (Google Mobile Ads / AdMob)"),
            retentionPolicy = ConsentRetentionPolicy(
                localRetention = "AdMob SDK manages its own local SDK cache.",
                thirdPartyRetention = "Governed by Google Privacy Policy (`https://policies.google.com/privacy`).",
                controlType = RetentionControlType.PROVIDER_MANAGED,
                notes = "FTUE onboarding screens suppress interstitial ads; Firebase Analytics AD_ID/ad personalization flags remain disabled separately."
            ),
            deletionMechanism = "Reset or delete your Advertising ID in Android Settings → Privacy → Ads, or manage Google ad personalization in your Google Account.",
            consequencesOfDeclining = "Ads remain visible as non-personalized / contextual ads when Advertising ID or ad personalization is restricted in Android Settings.",
            isOptional = false,
            isActive = true,
            noticeVersion = NOTICE_VERSION
        )
    )

    fun activePurposes(): List<ConsentPurpose> =
        allPurposes.filter { it.isActive }

    fun findPurpose(purposeId: ConsentPurposeId): ConsentPurpose? =
        allPurposes.firstOrNull { it.purposeId == purposeId }
}
