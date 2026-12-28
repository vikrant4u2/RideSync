package com.thinkingparts.ridesync.onboarding

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * Persists FTUE progress independently inside the shared `ridesync_locations` preferences
 * without altering saved places or user settings.
 */
class FtueStorage(private val context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadState(): FtueState = FtueState(
        onboardingStarted = prefs.getBoolean(KEY_ONBOARDING_STARTED, false),
        onboardingDismissed = prefs.getBoolean(KEY_ONBOARDING_DISMISSED, false),
        languageSelected = prefs.getBoolean(KEY_LANGUAGE_SELECTED, false),
        welcomeCompleted = prefs.getBoolean(KEY_WELCOME_COMPLETED, false),
        compareIntroCompleted = prefs.getBoolean(KEY_COMPARE_INTRO_COMPLETED, false),
        providerDiscoveryCompleted = prefs.getBoolean(KEY_PROVIDER_DISCOVERY_COMPLETED, false),
        locationPermissionStatus = decodeEnum(
            prefs.getString(KEY_LOCATION_STATUS, null),
            FtuePermissionStatus.NOT_ASKED
        ),
        accessibilityDisclosureStatus = decodeEnum(
            prefs.getString(KEY_ACCESSIBILITY_DISCLOSURE, null),
            FtueConsentStatus.NOT_ASKED
        ),
        accessibilityServiceEnabled = prefs.getBoolean(KEY_ACCESSIBILITY_ENABLED, false),
        productTourStatus = decodeEnum(
            prefs.getString(KEY_PRODUCT_TOUR_STATUS, null),
            FtueTourStatus.NOT_STARTED
        ),
        firstComparisonCompleted = prefs.getBoolean(KEY_FIRST_COMPARISON_COMPLETED, false)
    )

    fun resolveEligibilityAndPrepare(): FtueLaunchDecision {
        val current = loadState()
        val (firstInstall, lastUpdate) = readInstallTimestamps()
        val decision = FtuePolicy.resolveLaunchEligibility(
            state = current,
            hasExistingUserData = hasExistingUserData(),
            firstInstallTimeMillis = firstInstall,
            lastUpdateTimeMillis = lastUpdate
        )
        when (decision) {
            FtueLaunchDecision.SHOW_FTUE -> {
                if (!current.onboardingStarted) {
                    prefs.edit().putBoolean(KEY_ONBOARDING_STARTED, true).apply()
                }
            }
            FtueLaunchDecision.SKIP_UPGRADE -> {
                prefs.edit()
                    .putBoolean(KEY_ONBOARDING_DISMISSED, true)
                    .putString(KEY_PRODUCT_TOUR_STATUS, FtueTourStatus.SKIPPED.name)
                    .putBoolean(KEY_FIRST_COMPARISON_COMPLETED, true)
                    .apply()
            }
            FtueLaunchDecision.ALREADY_DONE -> Unit
        }
        return decision
    }

    fun markLanguageSelected() {
        prefs.edit().putBoolean(KEY_LANGUAGE_SELECTED, true).apply()
    }

    fun markWelcomeCompleted() {
        prefs.edit()
            .putBoolean(KEY_ONBOARDING_STARTED, true)
            .putBoolean(KEY_WELCOME_COMPLETED, true)
            .apply()
    }

    fun markCompareIntroCompleted() {
        prefs.edit().putBoolean(KEY_COMPARE_INTRO_COMPLETED, true).apply()
    }

    fun markProviderDiscoveryCompleted() {
        prefs.edit().putBoolean(KEY_PROVIDER_DISCOVERY_COMPLETED, true).apply()
    }

    fun setLocationPermissionStatus(status: FtuePermissionStatus) {
        prefs.edit().putString(KEY_LOCATION_STATUS, status.name).apply()
    }

    fun setAccessibilityDisclosureStatus(status: FtueConsentStatus) {
        prefs.edit().putString(KEY_ACCESSIBILITY_DISCLOSURE, status.name).apply()
    }

    fun setAccessibilityServiceEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ACCESSIBILITY_ENABLED, enabled).apply()
    }

    fun markOnboardingFlowDismissed() {
        prefs.edit().putBoolean(KEY_ONBOARDING_DISMISSED, true).apply()
    }

    fun setProductTourStatus(status: FtueTourStatus) {
        prefs.edit().putString(KEY_PRODUCT_TOUR_STATUS, status.name).apply()
    }

    fun markFirstComparisonCompleted() {
        prefs.edit().putBoolean(KEY_FIRST_COMPARISON_COMPLETED, true).apply()
    }

    fun prepareFullOnboardingReplay() {
        prefs.edit()
            .putBoolean(KEY_ONBOARDING_STARTED, true)
            .putBoolean(KEY_ONBOARDING_DISMISSED, false)
            .putBoolean(KEY_WELCOME_COMPLETED, false)
            .putBoolean(KEY_COMPARE_INTRO_COMPLETED, false)
            .putBoolean(KEY_PROVIDER_DISCOVERY_COMPLETED, false)
            .putString(KEY_LOCATION_STATUS, FtuePermissionStatus.NOT_ASKED.name)
            .putString(KEY_PRODUCT_TOUR_STATUS, FtueTourStatus.NOT_STARTED.name)
            .apply()
    }

    private fun hasExistingUserData(): Boolean =
        LEGACY_KEYS.any { key -> prefs.contains(key) }

    private fun readInstallTimestamps(): Pair<Long, Long> = runCatching {
        val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(0)
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, 0)
        }
        info.firstInstallTime to info.lastUpdateTime
    }.getOrDefault(0L to 0L)

    companion object {
        private const val PREFS_NAME = "ridesync_locations"
        private val LEGACY_KEYS = listOf(
            "last_pickup",
            "last_dropoff",
            "recent_locations",
            "last_ride_category",
            "selected_ride_categories",
            "preferred_scan_providers",
            "app_appearance_mode",
            "app_language_tag"
        )

        private const val KEY_ONBOARDING_STARTED = "ftue_onboarding_started"
        private const val KEY_ONBOARDING_DISMISSED = "ftue_onboarding_dismissed"
        private const val KEY_LANGUAGE_SELECTED = "ftue_language_selected"
        private const val KEY_WELCOME_COMPLETED = "ftue_welcome_completed"
        private const val KEY_COMPARE_INTRO_COMPLETED = "ftue_compare_intro_completed"
        private const val KEY_PROVIDER_DISCOVERY_COMPLETED = "ftue_provider_discovery_completed"
        private const val KEY_LOCATION_STATUS = "ftue_location_permission_status"
        private const val KEY_ACCESSIBILITY_DISCLOSURE = "ftue_accessibility_disclosure_status"
        private const val KEY_ACCESSIBILITY_ENABLED = "ftue_accessibility_service_enabled"
        private const val KEY_PRODUCT_TOUR_STATUS = "ftue_product_tour_status"
        private const val KEY_FIRST_COMPARISON_COMPLETED = "ftue_first_comparison_completed"

        private inline fun <reified T : Enum<T>> decodeEnum(raw: String?, default: T): T =
            enumValues<T>().firstOrNull { it.name == raw } ?: default
    }
}
