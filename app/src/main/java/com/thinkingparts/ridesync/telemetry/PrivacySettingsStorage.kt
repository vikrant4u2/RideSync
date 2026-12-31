package com.thinkingparts.ridesync.telemetry

import android.content.Context

data class TelemetryPrivacyState(
    val usageAnalyticsEnabled: Boolean = false,
    val crashDiagnosticsEnabled: Boolean = false
)

/**
 * Persists independent privacy consent flags for Usage Analytics and Crash Diagnostics.
 * Collection defaults to disabled until explicit user consent is stored.
 */
class PrivacySettingsStorage(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadState(): TelemetryPrivacyState = TelemetryPrivacyState(
        usageAnalyticsEnabled = prefs.getBoolean(KEY_USAGE_ANALYTICS_ENABLED, false),
        crashDiagnosticsEnabled = prefs.getBoolean(KEY_CRASH_DIAGNOSTICS_ENABLED, false)
    )

    fun setUsageAnalyticsEnabled(enabled: Boolean): TelemetryPrivacyState {
        prefs.edit().putBoolean(KEY_USAGE_ANALYTICS_ENABLED, enabled).apply()
        return loadState()
    }

    fun setCrashDiagnosticsEnabled(enabled: Boolean): TelemetryPrivacyState {
        prefs.edit().putBoolean(KEY_CRASH_DIAGNOSTICS_ENABLED, enabled).apply()
        return loadState()
    }

    companion object {
        private const val PREFS_NAME = "ridesync_locations"
        const val KEY_USAGE_ANALYTICS_ENABLED = "privacy_usage_analytics_enabled"
        const val KEY_CRASH_DIAGNOSTICS_ENABLED = "privacy_crash_diagnostics_enabled"
    }
}
