package com.thinkingparts.ridesync.telemetry

import com.thinkingparts.ridesync.BuildConfig
import com.thinkingparts.ridesync.maps.FailureClassification
import com.thinkingparts.ridesync.maps.MapsOperation

interface AnalyticsBackend {
    fun setCollectionEnabled(enabled: Boolean)
    fun logEvent(name: String, params: Map<String, Any>)
    fun setDefaultEventParameters(params: Map<String, Any>?)
}

interface CrashDiagnosticsBackend {
    fun setCollectionEnabled(enabled: Boolean)
    fun setCustomKey(key: String, value: String)
    fun setCustomKey(key: String, value: Boolean)
    fun log(message: String)
    fun recordException(throwable: Throwable)
}

object NoOpAnalyticsBackend : AnalyticsBackend {
    override fun setCollectionEnabled(enabled: Boolean) = Unit
    override fun logEvent(name: String, params: Map<String, Any>) = Unit
    override fun setDefaultEventParameters(params: Map<String, Any>?) = Unit
}

object NoOpCrashDiagnosticsBackend : CrashDiagnosticsBackend {
    override fun setCollectionEnabled(enabled: Boolean) = Unit
    override fun setCustomKey(key: String, value: String) = Unit
    override fun setCustomKey(key: String, value: Boolean) = Unit
    override fun log(message: String) = Unit
    override fun recordException(throwable: Throwable) = Unit
}

/**
 * Pure-Kotlin telemetry coordinator that enforces configuration readiness, build-variant opt-in rules,
 * independent user privacy toggles, PII redaction, event deduplication, and non-fatal rate limits.
 */
class TelemetryCoordinator(
    private val firebaseConfigured: Boolean = BuildConfig.FIREBASE_CONFIGURED,
    private val isDebugBuild: Boolean = BuildConfig.DEBUG,
    private val debugBuildOptIn: Boolean = BuildConfig.FIREBASE_DEBUG_OPT_IN,
    private var analyticsBackend: AnalyticsBackend = NoOpAnalyticsBackend,
    private var crashBackend: CrashDiagnosticsBackend = NoOpCrashDiagnosticsBackend,
    private val rateLimiter: TelemetryRateLimiter = TelemetryRateLimiter()
) {
    private var privacyState = TelemetryPrivacyState(
        usageAnalyticsEnabled = false,
        crashDiagnosticsEnabled = false
    )
    private var currentScreen: String = ""
    private var currentLanguage: String = "en"
    private var appVersion: String = BuildConfig.VERSION_NAME

    fun isBuildEligibleForTelemetry(): Boolean =
        firebaseConfigured && (!isDebugBuild || debugBuildOptIn)

    fun canCollectAnalytics(): Boolean =
        isBuildEligibleForTelemetry() && privacyState.usageAnalyticsEnabled

    fun canCollectCrashDiagnostics(): Boolean =
        isBuildEligibleForTelemetry() && privacyState.crashDiagnosticsEnabled

    @Synchronized
    fun configure(
        privacy: TelemetryPrivacyState,
        analytics: AnalyticsBackend,
        crashDiagnostics: CrashDiagnosticsBackend,
        versionName: String = BuildConfig.VERSION_NAME
    ) {
        analyticsBackend = analytics
        crashBackend = crashDiagnostics
        appVersion = TelemetrySanitizer.sanitizeValue(versionName).ifBlank { "unknown" }
        applyPrivacyPreferences(privacy)
    }

    @Synchronized
    fun applyPrivacyPreferences(privacy: TelemetryPrivacyState) {
        privacyState = privacy
        val analyticsActive = canCollectAnalytics()
        val crashActive = canCollectCrashDiagnostics()

        runCatching {
            analyticsBackend.setCollectionEnabled(analyticsActive)
            analyticsBackend.setDefaultEventParameters(
                if (analyticsActive) {
                    mapOf(
                        AnalyticsParams.APP_VERSION to appVersion,
                        AnalyticsParams.LANGUAGE_CODE to currentLanguage
                    )
                } else {
                    null
                }
            )
        }
        runCatching {
            crashBackend.setCollectionEnabled(crashActive)
            if (crashActive) {
                crashBackend.setCustomKey(CrashlyticsKeys.LANGUAGE_CODE, currentLanguage)
                if (currentScreen.isNotBlank()) {
                    crashBackend.setCustomKey(CrashlyticsKeys.CURRENT_SCREEN, currentScreen)
                }
            }
        }
    }

    fun updateDiagnosticContext(
        screenName: String? = null,
        languageCode: String? = null,
        networkAvailable: Boolean? = null,
        rideProvider: String? = null,
        errorCategory: String? = null,
        operationName: String? = null
    ) {
        screenName?.let { currentScreen = TelemetrySanitizer.sanitizeValue(it) }
        languageCode?.let { currentLanguage = TelemetrySanitizer.sanitizeValue(it).ifBlank { "en" } }

        if (canCollectAnalytics() && languageCode != null) {
            runCatching {
                analyticsBackend.setDefaultEventParameters(
                    mapOf(
                        AnalyticsParams.APP_VERSION to appVersion,
                        AnalyticsParams.LANGUAGE_CODE to currentLanguage
                    )
                )
            }
        }

        if (!canCollectCrashDiagnostics()) return
        runCatching {
            screenName?.let { crashBackend.setCustomKey(CrashlyticsKeys.CURRENT_SCREEN, currentScreen) }
            languageCode?.let { crashBackend.setCustomKey(CrashlyticsKeys.LANGUAGE_CODE, currentLanguage) }
            networkAvailable?.let { crashBackend.setCustomKey(CrashlyticsKeys.NETWORK_AVAILABLE, it) }
            rideProvider?.let { crashBackend.setCustomKey(CrashlyticsKeys.RIDE_PROVIDER, TelemetrySanitizer.sanitizeValue(it)) }
            errorCategory?.let { crashBackend.setCustomKey(CrashlyticsKeys.ERROR_CATEGORY, TelemetrySanitizer.sanitizeValue(it)) }
            operationName?.let { crashBackend.setCustomKey(CrashlyticsKeys.OPERATION_NAME, TelemetrySanitizer.sanitizeValue(it)) }
        }
    }

    fun logEvent(
        eventName: String,
        params: Map<String, Any?> = emptyMap(),
        dedupKey: String? = null
    ) {
        if (!canCollectAnalytics()) return
        val cleanName = TelemetrySanitizer.sanitizeEventName(eventName)
        val enriched = params.toMutableMap().apply {
            putIfAbsent(AnalyticsParams.APP_VERSION, appVersion)
            putIfAbsent(AnalyticsParams.LANGUAGE_CODE, currentLanguage)
        }
        val cleanParams = TelemetrySanitizer.sanitizeParams(enriched)
        val signature = dedupKey ?: "$cleanName|${cleanParams.entries.sortedBy { it.key }.joinToString(",") { "${it.key}=${it.value}" }}"
        if (!rateLimiter.shouldRecordEvent(signature)) return
        runCatching {
            analyticsBackend.logEvent(cleanName, cleanParams)
        }
    }

    fun logScreenView(screenName: String, screenClass: String) {
        updateDiagnosticContext(screenName = screenName)
        logEvent(
            AnalyticsEvents.SCREEN_VIEW,
            mapOf(
                AnalyticsParams.SCREEN_NAME to screenName,
                AnalyticsParams.SCREEN_CLASS to screenClass
            ),
            dedupKey = "screen:$screenName:$screenClass"
        )
    }

    fun recordRecoverableException(
        operationName: String,
        errorCategory: String,
        throwable: Throwable? = null,
        rideProvider: String? = null,
        detail: String? = null
    ) {
        if (!canCollectCrashDiagnostics()) return
        if (!ExpectedCancellationFilter.shouldReport(errorCategory, throwable)) return
        val cleanOp = TelemetrySanitizer.sanitizeValue(operationName).ifBlank { "unknown_operation" }
        val cleanCat = TelemetrySanitizer.sanitizeValue(errorCategory).ifBlank { "UNKNOWN" }
        val sig = "$cleanOp|$cleanCat|${rideProvider.orEmpty()}"
        if (!rateLimiter.shouldRecordException(sig)) return

        runCatching {
            crashBackend.setCustomKey(CrashlyticsKeys.OPERATION_NAME, cleanOp)
            crashBackend.setCustomKey(CrashlyticsKeys.ERROR_CATEGORY, cleanCat)
            rideProvider?.let {
                crashBackend.setCustomKey(CrashlyticsKeys.RIDE_PROVIDER, TelemetrySanitizer.sanitizeValue(it))
            }
            val breadcrumb = buildString {
                append(cleanOp)
                append(" [")
                append(cleanCat)
                append("]")
                if (!rideProvider.isNullOrBlank()) {
                    append(" provider=")
                    append(TelemetrySanitizer.sanitizeValue(rideProvider))
                }
                if (!detail.isNullOrBlank()) {
                    append(" detail=")
                    append(TelemetrySanitizer.sanitizeExceptionMessage(detail))
                }
            }
            crashBackend.log(breadcrumb)
            val safeThrowable = throwable?.let { TelemetrySanitizer.sanitizeThrowable(it) }
                ?: SanitizedDiagnosticException("$cleanOp ($cleanCat)")
            crashBackend.recordException(safeThrowable)
        }
    }
}

/**
 * Application-wide singleton facade used across UI, ViewModel, Onboarding, Accessibility, and Maps.
 */
object AppTelemetry {

    @Volatile
    var coordinator: TelemetryCoordinator = TelemetryCoordinator()

    fun applyPrivacyPreferences(privacy: TelemetryPrivacyState) {
        coordinator.applyPrivacyPreferences(privacy)
    }

    fun updateContext(
        screenName: String? = null,
        languageCode: String? = null,
        networkAvailable: Boolean? = null,
        rideProvider: String? = null
    ) {
        coordinator.updateDiagnosticContext(
            screenName = screenName,
            languageCode = languageCode,
            networkAvailable = networkAvailable,
            rideProvider = rideProvider
        )
    }

    fun trackScreenView(screenName: String, screenClass: String) =
        coordinator.logScreenView(screenName, screenClass)

    // FTUE
    fun trackOnboardingStarted(isReplay: Boolean) = coordinator.logEvent(
        AnalyticsEvents.ONBOARDING_STARTED,
        mapOf(AnalyticsParams.RESULT_STATUS to if (isReplay) "replay" else "fresh")
    )

    fun trackOnboardingStepViewed(stepName: String) = coordinator.logEvent(
        AnalyticsEvents.ONBOARDING_STEP_VIEWED,
        mapOf(AnalyticsParams.ONBOARDING_STEP to stepName)
    )

    fun trackOnboardingCompleted() = coordinator.logEvent(AnalyticsEvents.ONBOARDING_COMPLETED)

    fun trackOnboardingSkipped(stepName: String) = coordinator.logEvent(
        AnalyticsEvents.ONBOARDING_SKIPPED,
        mapOf(AnalyticsParams.ONBOARDING_STEP to stepName)
    )

    fun trackPermissionRequested(permissionType: String) = coordinator.logEvent(
        AnalyticsEvents.PERMISSION_REQUESTED,
        mapOf(AnalyticsParams.PERMISSION_TYPE to permissionType)
    )

    fun trackPermissionGranted(permissionType: String) = coordinator.logEvent(
        AnalyticsEvents.PERMISSION_GRANTED,
        mapOf(AnalyticsParams.PERMISSION_TYPE to permissionType)
    )

    fun trackPermissionDenied(permissionType: String) = coordinator.logEvent(
        AnalyticsEvents.PERMISSION_DENIED,
        mapOf(AnalyticsParams.PERMISSION_TYPE to permissionType)
    )

    // Ride Search Journey
    fun trackRideSearchStarted(providerCount: Int, mode: String) = coordinator.logEvent(
        AnalyticsEvents.RIDE_SEARCH_STARTED,
        mapOf(
            AnalyticsParams.PROVIDER_COUNT to providerCount.toLong(),
            AnalyticsParams.RESULT_STATUS to mode
        )
    )

    fun trackPickupSelected(source: String) = coordinator.logEvent(
        AnalyticsEvents.PICKUP_SELECTED,
        mapOf(AnalyticsParams.RESULT_STATUS to source)
    )

    fun trackDestinationSelected(source: String) = coordinator.logEvent(
        AnalyticsEvents.DESTINATION_SELECTED,
        mapOf(AnalyticsParams.RESULT_STATUS to source)
    )

    fun trackRideSearchCompleted(
        providerCount: Int,
        succeededCount: Int,
        responseTimeMs: Long
    ) = coordinator.logEvent(
        AnalyticsEvents.RIDE_SEARCH_COMPLETED,
        mapOf(
            AnalyticsParams.PROVIDER_COUNT to providerCount.toLong(),
            AnalyticsParams.RESULT_STATUS to if (succeededCount == providerCount) "all_succeeded" else "partial",
            AnalyticsParams.RESPONSE_TIME_MS to responseTimeMs
        )
    )

    fun trackRideSearchFailed(errorCategory: String, responseTimeMs: Long, providerName: String? = null) {
        coordinator.logEvent(
            AnalyticsEvents.RIDE_SEARCH_FAILED,
            buildMap {
                put(AnalyticsParams.ERROR_CATEGORY, errorCategory)
                put(AnalyticsParams.RESPONSE_TIME_MS, responseTimeMs)
                if (!providerName.isNullOrBlank()) put(AnalyticsParams.PROVIDER_NAME, providerName)
            }
        )
    }

    fun trackRideSearchCancelled() = coordinator.logEvent(AnalyticsEvents.RIDE_SEARCH_CANCELLED)

    // Provider Engagement
    fun trackProviderViewed(providerName: String) = coordinator.logEvent(
        AnalyticsEvents.PROVIDER_VIEWED,
        mapOf(AnalyticsParams.PROVIDER_NAME to providerName),
        dedupKey = "provider_viewed:$providerName"
    )

    fun trackProviderSelected(providerName: String, actionType: String) = coordinator.logEvent(
        AnalyticsEvents.PROVIDER_SELECTED,
        mapOf(
            AnalyticsParams.PROVIDER_NAME to providerName,
            AnalyticsParams.RESULT_STATUS to actionType
        )
    )

    fun trackProviderLaunchAttempted(providerName: String, isInstalled: Boolean) = coordinator.logEvent(
        AnalyticsEvents.PROVIDER_LAUNCH_ATTEMPTED,
        mapOf(
            AnalyticsParams.PROVIDER_NAME to providerName,
            AnalyticsParams.RESULT_STATUS to if (isInstalled) "installed" else "not_installed"
        )
    )

    fun trackProviderLaunchSuccess(providerName: String, launchMode: String) = coordinator.logEvent(
        AnalyticsEvents.PROVIDER_LAUNCH_SUCCESS,
        mapOf(
            AnalyticsParams.PROVIDER_NAME to providerName,
            AnalyticsParams.RESULT_STATUS to launchMode
        )
    )

    fun trackProviderLaunchFailed(providerName: String, errorCategory: String, throwable: Throwable? = null) {
        coordinator.logEvent(
            AnalyticsEvents.PROVIDER_LAUNCH_FAILED,
            mapOf(
                AnalyticsParams.PROVIDER_NAME to providerName,
                AnalyticsParams.ERROR_CATEGORY to errorCategory
            )
        )
        coordinator.recordRecoverableException(
            operationName = "provider_launch",
            errorCategory = errorCategory,
            throwable = throwable,
            rideProvider = providerName
        )
    }

    fun trackProviderUnavailable(providerName: String) = coordinator.logEvent(
        AnalyticsEvents.PROVIDER_UNAVAILABLE,
        mapOf(AnalyticsParams.PROVIDER_NAME to providerName)
    )

    fun trackFareComparisonViewed(providerCount: Int, hasLiveQuotes: Boolean) = coordinator.logEvent(
        AnalyticsEvents.FARE_COMPARISON_VIEWED,
        mapOf(
            AnalyticsParams.PROVIDER_COUNT to providerCount.toLong(),
            AnalyticsParams.RESULT_STATUS to if (hasLiveQuotes) "live" else "estimate_only"
        )
    )

    // Google Maps Integration
    fun trackMapsFailure(
        operation: MapsOperation,
        classification: FailureClassification,
        reasonCode: String,
        isPermanent: Boolean
    ) {
        val eventName = when (operation) {
            MapsOperation.MAP_RENDER -> AnalyticsEvents.MAP_LOAD_FAILED
            MapsOperation.LOCATION_FETCH -> AnalyticsEvents.LOCATION_FETCH_FAILED
            MapsOperation.PLACES_AUTOCOMPLETE,
            MapsOperation.PLACES_FETCH_DETAILS,
            MapsOperation.GEOCODE,
            MapsOperation.REVERSE_GEOCODE -> AnalyticsEvents.ADDRESS_SEARCH_FAILED
            MapsOperation.DISTANCE_CALCULATION -> AnalyticsEvents.ROUTE_FETCH_FAILED
            MapsOperation.PROVIDER_SCAN -> AnalyticsEvents.RIDE_SEARCH_FAILED
        }
        coordinator.logEvent(
            eventName,
            mapOf(
                AnalyticsParams.ERROR_CATEGORY to classification.name,
                AnalyticsParams.RESULT_STATUS to if (isPermanent) "permanent" else "recoverable"
            )
        )
        if (classification != FailureClassification.LOCATION) {
            coordinator.recordRecoverableException(
                operationName = operation.name.lowercase(),
                errorCategory = classification.name,
                detail = reasonCode
            )
        }
    }

    fun trackMapErrorRetry(operation: String, retryCount: Int) = coordinator.logEvent(
        AnalyticsEvents.MAP_ERROR_RETRY,
        mapOf(
            AnalyticsParams.RESULT_STATUS to operation,
            AnalyticsParams.RETRY_COUNT to retryCount.toLong()
        )
    )

    // Language Settings
    fun trackLanguageChanged(languageCode: String) {
        coordinator.updateDiagnosticContext(languageCode = languageCode)
        coordinator.logEvent(
            AnalyticsEvents.LANGUAGE_CHANGED,
            mapOf(AnalyticsParams.LANGUAGE_CODE to languageCode)
        )
    }

    // Feedback & Rating
    fun trackFeedbackOpened(source: String) = coordinator.logEvent(
        AnalyticsEvents.FEEDBACK_OPENED,
        mapOf(AnalyticsParams.RESULT_STATUS to source)
    )

    fun trackFeedbackSubmitted(categoryName: String, providerName: String?) = coordinator.logEvent(
        AnalyticsEvents.FEEDBACK_SUBMITTED,
        buildMap {
            put(AnalyticsParams.ERROR_CATEGORY, categoryName)
            if (!providerName.isNullOrBlank()) put(AnalyticsParams.PROVIDER_NAME, providerName)
        }
    )

    fun trackFeedbackFailed(errorCategory: String, throwable: Throwable? = null) {
        coordinator.logEvent(
            AnalyticsEvents.FEEDBACK_FAILED,
            mapOf(AnalyticsParams.ERROR_CATEGORY to errorCategory)
        )
        if (throwable != null) {
            coordinator.recordRecoverableException(
                operationName = "feedback_submission",
                errorCategory = errorCategory,
                throwable = throwable
            )
        }
    }

    fun trackRatingPromptRequested() =
        coordinator.logEvent(AnalyticsEvents.RATING_PROMPT_REQUESTED)

    fun trackRatingPromptShown() =
        coordinator.logEvent(AnalyticsEvents.RATING_PROMPT_SHOWN)

    fun trackRatingPromptFailed(errorCategory: String) = coordinator.logEvent(
        AnalyticsEvents.RATING_PROMPT_FAILED,
        mapOf(AnalyticsParams.ERROR_CATEGORY to errorCategory)
    )

    fun recordNonFatal(
        operationName: String,
        errorCategory: String,
        throwable: Throwable? = null,
        rideProvider: String? = null,
        detail: String? = null
    ) = coordinator.recordRecoverableException(
        operationName = operationName,
        errorCategory = errorCategory,
        throwable = throwable,
        rideProvider = rideProvider,
        detail = detail
    )
}
