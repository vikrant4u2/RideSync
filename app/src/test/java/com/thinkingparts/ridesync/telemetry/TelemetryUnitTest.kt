package com.thinkingparts.ridesync.telemetry

import com.thinkingparts.ridesync.maps.FailureClassification
import com.thinkingparts.ridesync.maps.MapsOperation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CancellationException

class TelemetryUnitTest {

    private class FakeAnalyticsBackend : AnalyticsBackend {
        var enabledState: Boolean = false
        var defaultParams: Map<String, Any>? = null
        val events = mutableListOf<Pair<String, Map<String, Any>>>()

        override fun setCollectionEnabled(enabled: Boolean) {
            enabledState = enabled
        }

        override fun logEvent(name: String, params: Map<String, Any>) {
            events += name to params
        }

        override fun setDefaultEventParameters(params: Map<String, Any>?) {
            defaultParams = params
        }
    }

    private class FakeCrashBackend : CrashDiagnosticsBackend {
        var enabledState: Boolean = false
        val customKeys = mutableMapOf<String, Any>()
        val logs = mutableListOf<String>()
        val exceptions = mutableListOf<Throwable>()

        override fun setCollectionEnabled(enabled: Boolean) {
            enabledState = enabled
        }

        override fun setCustomKey(key: String, value: String) {
            customKeys[key] = value
        }

        override fun setCustomKey(key: String, value: Boolean) {
            customKeys[key] = value
        }

        override fun log(message: String) {
            logs += message
        }

        override fun recordException(throwable: Throwable) {
            exceptions += throwable
        }
    }

    private lateinit var analytics: FakeAnalyticsBackend
    private lateinit var crash: FakeCrashBackend
    private var fakeClockMs = 1_000_000L

    @Before
    fun setUp() {
        analytics = FakeAnalyticsBackend()
        crash = FakeCrashBackend()
        fakeClockMs = 1_000_000L
    }

    @Test
    fun unconfiguredOpenSourceBuildBlocksAllTelemetryEvenIfConsented() {
        val coordinator = TelemetryCoordinator(
            firebaseConfigured = false,
            isDebugBuild = false,
            debugBuildOptIn = false,
            rateLimiter = TelemetryRateLimiter(clockMs = { fakeClockMs })
        )
        coordinator.configure(
            privacy = TelemetryPrivacyState(usageAnalyticsEnabled = true, crashDiagnosticsEnabled = true),
            analytics = analytics,
            crashDiagnostics = crash,
            versionName = "1.4.2"
        )

        coordinator.logEvent(AnalyticsEvents.RIDE_SEARCH_STARTED, mapOf(AnalyticsParams.PROVIDER_COUNT to 5))
        coordinator.recordRecoverableException("map_render", "NETWORK", RuntimeException("offline"))

        assertFalse(coordinator.isBuildEligibleForTelemetry())
        assertFalse(analytics.enabledState)
        assertFalse(crash.enabledState)
        assertTrue(analytics.events.isEmpty())
        assertTrue(crash.exceptions.isEmpty())
    }

    @Test
    fun debugBuildBlocksTelemetryUnlessExplicitlyOptedIn() {
        val blockedDebug = TelemetryCoordinator(
            firebaseConfigured = true,
            isDebugBuild = true,
            debugBuildOptIn = false
        )
        blockedDebug.configure(
            privacy = TelemetryPrivacyState(usageAnalyticsEnabled = true, crashDiagnosticsEnabled = true),
            analytics = analytics,
            crashDiagnostics = crash
        )
        blockedDebug.logEvent(AnalyticsEvents.SCREEN_VIEW, mapOf(AnalyticsParams.SCREEN_NAME to "home"))
        assertFalse(blockedDebug.canCollectAnalytics())
        assertTrue(analytics.events.isEmpty())

        val optedInDebug = TelemetryCoordinator(
            firebaseConfigured = true,
            isDebugBuild = true,
            debugBuildOptIn = true
        )
        optedInDebug.configure(
            privacy = TelemetryPrivacyState(usageAnalyticsEnabled = true, crashDiagnosticsEnabled = false),
            analytics = analytics,
            crashDiagnostics = crash
        )
        optedInDebug.logEvent(AnalyticsEvents.SCREEN_VIEW, mapOf(AnalyticsParams.SCREEN_NAME to "home"))
        assertTrue(optedInDebug.canCollectAnalytics())
        assertFalse(optedInDebug.canCollectCrashDiagnostics())
        assertEquals(1, analytics.events.size)
    }

    @Test
    fun independentPrivacyControlsGateAnalyticsAndCrashSeparately() {
        val coordinator = TelemetryCoordinator(
            firebaseConfigured = true,
            isDebugBuild = false,
            debugBuildOptIn = false,
            rateLimiter = TelemetryRateLimiter(clockMs = { fakeClockMs })
        )
        // Default state: both disabled
        coordinator.configure(TelemetryPrivacyState(), analytics, crash, "1.4.2")
        coordinator.logEvent(AnalyticsEvents.LANGUAGE_CHANGED, mapOf(AnalyticsParams.LANGUAGE_CODE to "hi"))
        coordinator.recordRecoverableException("provider_launch", "INTENT", RuntimeException("fail"))
        assertTrue(analytics.events.isEmpty())
        assertTrue(crash.exceptions.isEmpty())

        // Enable analytics only
        coordinator.applyPrivacyPreferences(
            TelemetryPrivacyState(usageAnalyticsEnabled = true, crashDiagnosticsEnabled = false)
        )
        assertTrue(analytics.enabledState)
        assertFalse(crash.enabledState)
        coordinator.logEvent(AnalyticsEvents.LANGUAGE_CHANGED, mapOf(AnalyticsParams.LANGUAGE_CODE to "hi"))
        coordinator.recordRecoverableException("provider_launch", "INTENT", RuntimeException("fail"))
        assertEquals(1, analytics.events.size)
        assertTrue(crash.exceptions.isEmpty())

        // Enable crash diagnostics only
        coordinator.applyPrivacyPreferences(
            TelemetryPrivacyState(usageAnalyticsEnabled = false, crashDiagnosticsEnabled = true)
        )
        assertFalse(analytics.enabledState)
        assertTrue(crash.enabledState)
        coordinator.logEvent(AnalyticsEvents.FEEDBACK_OPENED)
        coordinator.recordRecoverableException("provider_launch", "INTENT", RuntimeException("fail"))
        assertEquals(1, analytics.events.size)
        assertEquals(1, crash.exceptions.size)
    }

    @Test
    fun sanitizerRedactsPiiAndDropsDisallowedParameters() {
        val dirtyMessage =
            "Error for user@example.com +91 9876543210 at 12.9716, 77.5946 AIzaSyD1234567890abcdef Bearer secret_jwt_token"
        val clean = TelemetrySanitizer.sanitizeExceptionMessage(dirtyMessage)
        assertFalse(clean.contains("user@example.com"))
        assertFalse(clean.contains("9876543210"))
        assertFalse(clean.contains("12.9716"))
        assertFalse(clean.contains("AIzaSy"))
        assertFalse(clean.contains("secret_jwt_token"))
        assertTrue(clean.contains("[REDACTED_EMAIL]"))
        assertTrue(clean.contains("[REDACTED_PHONE]"))
        assertTrue(clean.contains("[REDACTED_COORDS]"))
        assertTrue(clean.contains("[REDACTED_KEY]"))
        assertTrue(clean.contains("[REDACTED_TOKEN]"))

        val params = TelemetrySanitizer.sanitizeParams(
            mapOf(
                AnalyticsParams.PROVIDER_NAME to "namma_yatri",
                "pickup_address" to "MG Road Bengaluru",
                "gps_lat_lng" to "12.9716, 77.5946",
                "user_email" to "user@example.com",
                AnalyticsParams.ERROR_CATEGORY to "failed user@example.com"
            )
        )
        assertEquals(setOf(AnalyticsParams.PROVIDER_NAME, AnalyticsParams.ERROR_CATEGORY), params.keys)
        assertEquals("namma_yatri", params[AnalyticsParams.PROVIDER_NAME])
        assertFalse(params[AnalyticsParams.ERROR_CATEGORY].toString().contains("user@example.com"))
    }

    @Test
    fun cancellationAndPermissionDenialsAreExcludedFromCrashlytics() {
        val coordinator = TelemetryCoordinator(
            firebaseConfigured = true,
            isDebugBuild = false,
            debugBuildOptIn = false,
            rateLimiter = TelemetryRateLimiter(clockMs = { fakeClockMs })
        )
        coordinator.configure(
            TelemetryPrivacyState(usageAnalyticsEnabled = true, crashDiagnosticsEnabled = true),
            analytics,
            crash
        )

        coordinator.recordRecoverableException("scan", "CANCELLED", CancellationException("user stopped"))
        coordinator.recordRecoverableException("location", "PERMISSION_DENIED", SecurityException("denied"))
        assertTrue(crash.exceptions.isEmpty())

        coordinator.recordRecoverableException("geocode", "TIMEOUT", RuntimeException("timed out at 12.9716, 77.5946"))
        assertEquals(1, crash.exceptions.size)
        assertTrue(crash.exceptions.first().message!!.contains("[REDACTED_COORDS]"))
    }

    @Test
    fun rateLimiterDeduplicatesRapidEventsAndCapsSessionExceptions() {
        val coordinator = TelemetryCoordinator(
            firebaseConfigured = true,
            isDebugBuild = false,
            debugBuildOptIn = false,
            rateLimiter = TelemetryRateLimiter(
                eventDedupWindowMs = 1_500L,
                exceptionCooldownMs = 60_000L,
                maxExceptionsPerSession = 2,
                clockMs = { fakeClockMs }
            )
        )
        coordinator.configure(
            TelemetryPrivacyState(usageAnalyticsEnabled = true, crashDiagnosticsEnabled = true),
            analytics,
            crash
        )

        coordinator.logEvent(AnalyticsEvents.PROVIDER_VIEWED, mapOf(AnalyticsParams.PROVIDER_NAME to "namma_yatri"))
        coordinator.logEvent(AnalyticsEvents.PROVIDER_VIEWED, mapOf(AnalyticsParams.PROVIDER_NAME to "namma_yatri"))
        assertEquals(1, analytics.events.size)

        fakeClockMs += 2_000L
        coordinator.logEvent(AnalyticsEvents.PROVIDER_VIEWED, mapOf(AnalyticsParams.PROVIDER_NAME to "namma_yatri"))
        assertEquals(2, analytics.events.size)

        coordinator.recordRecoverableException("op1", "NET", RuntimeException("1"))
        coordinator.recordRecoverableException("op1", "NET", RuntimeException("duplicate within cooldown"))
        assertEquals(1, crash.exceptions.size)

        coordinator.recordRecoverableException("op2", "TIMEOUT", RuntimeException("2"))
        coordinator.recordRecoverableException("op3", "OTHER", RuntimeException("over session cap"))
        assertEquals(2, crash.exceptions.size)
    }

    @Test
    fun appTelemetryEmitsExpectedFunnelAndMapsEvents() {
        val previous = AppTelemetry.coordinator
        try {
            val coordinator = TelemetryCoordinator(
                firebaseConfigured = true,
                isDebugBuild = false,
                debugBuildOptIn = false,
                rateLimiter = TelemetryRateLimiter(clockMs = { fakeClockMs })
            )
            coordinator.configure(
                TelemetryPrivacyState(usageAnalyticsEnabled = true, crashDiagnosticsEnabled = true),
                analytics,
                crash,
                versionName = "1.4.2"
            )
            AppTelemetry.coordinator = coordinator

            // Onboarding Funnel
            AppTelemetry.trackOnboardingStarted(isReplay = false)
            AppTelemetry.trackOnboardingStepViewed("welcome")
            AppTelemetry.trackOnboardingCompleted()

            // Ride Discovery Funnel (with Namma Yatri)
            AppTelemetry.trackRideSearchStarted(providerCount = 5, mode = "batch")
            AppTelemetry.trackPickupSelected("saved_place")
            AppTelemetry.trackDestinationSelected("map_or_search")
            AppTelemetry.trackRideSearchCompleted(providerCount = 5, succeededCount = 5, responseTimeMs = 1400L)
            AppTelemetry.trackProviderSelected("namma_yatri", "book")
            AppTelemetry.trackProviderLaunchAttempted("namma_yatri", isInstalled = true)
            AppTelemetry.trackProviderLaunchSuccess("namma_yatri", "package_launcher")

            // Feedback Funnel & Maps Error
            AppTelemetry.trackFeedbackOpened("send_feedback")
            AppTelemetry.trackFeedbackSubmitted("fare_accuracy", "uber")
            AppTelemetry.trackMapsFailure(
                operation = MapsOperation.LOCATION_FETCH,
                classification = FailureClassification.LOCATION,
                reasonCode = "GPS_DISABLED",
                isPermanent = false
            )

            val recordedNames = analytics.events.map { it.first }
            assertEquals(
                listOf(
                    AnalyticsEvents.ONBOARDING_STARTED,
                    AnalyticsEvents.ONBOARDING_STEP_VIEWED,
                    AnalyticsEvents.ONBOARDING_COMPLETED,
                    AnalyticsEvents.RIDE_SEARCH_STARTED,
                    AnalyticsEvents.PICKUP_SELECTED,
                    AnalyticsEvents.DESTINATION_SELECTED,
                    AnalyticsEvents.RIDE_SEARCH_COMPLETED,
                    AnalyticsEvents.PROVIDER_SELECTED,
                    AnalyticsEvents.PROVIDER_LAUNCH_ATTEMPTED,
                    AnalyticsEvents.PROVIDER_LAUNCH_SUCCESS,
                    AnalyticsEvents.FEEDBACK_OPENED,
                    AnalyticsEvents.FEEDBACK_SUBMITTED,
                    AnalyticsEvents.LOCATION_FETCH_FAILED
                ),
                recordedNames
            )
            // Routine FailureClassification.LOCATION must not spam Crashlytics
            assertTrue(crash.exceptions.isEmpty())
        } finally {
            AppTelemetry.coordinator = previous
        }
    }
}
