package com.thinkingparts.ridesync.telemetry

/**
 * Centralized event, parameter, and Crashlytics custom key constants.
 * Automatic Firebase lifecycle events (app_open, first_open) are intentionally omitted.
 */
object AnalyticsEvents {
    const val SCREEN_VIEW = "screen_view"

    // First-Time User Experience (Onboarding)
    const val ONBOARDING_STARTED = "onboarding_started"
    const val ONBOARDING_STEP_VIEWED = "onboarding_step_viewed"
    const val ONBOARDING_COMPLETED = "onboarding_completed"
    const val ONBOARDING_SKIPPED = "onboarding_skipped"
    const val PERMISSION_REQUESTED = "permission_requested"
    const val PERMISSION_GRANTED = "permission_granted"
    const val PERMISSION_DENIED = "permission_denied"

    // Ride Search Journey
    const val RIDE_SEARCH_STARTED = "ride_search_started"
    const val PICKUP_SELECTED = "pickup_selected"
    const val DESTINATION_SELECTED = "destination_selected"
    const val RIDE_SEARCH_COMPLETED = "ride_search_completed"
    const val RIDE_SEARCH_FAILED = "ride_search_failed"
    const val RIDE_SEARCH_CANCELLED = "ride_search_cancelled"

    // Ride Provider Engagement
    const val PROVIDER_VIEWED = "provider_viewed"
    const val PROVIDER_SELECTED = "provider_selected"
    const val PROVIDER_LAUNCH_ATTEMPTED = "provider_launch_attempted"
    const val PROVIDER_LAUNCH_SUCCESS = "provider_launch_success"
    const val PROVIDER_LAUNCH_FAILED = "provider_launch_failed"
    const val PROVIDER_UNAVAILABLE = "provider_unavailable"
    const val FARE_COMPARISON_VIEWED = "fare_comparison_viewed"

    // Google Maps Integration
    const val MAP_LOAD_FAILED = "map_load_failed"
    const val LOCATION_FETCH_FAILED = "location_fetch_failed"
    const val ADDRESS_SEARCH_FAILED = "address_search_failed"
    const val ROUTE_FETCH_FAILED = "route_fetch_failed"
    const val MAP_ERROR_RETRY = "map_error_retry"

    // Language Settings
    const val LANGUAGE_CHANGED = "language_changed"

    // Feedback & Rating
    const val FEEDBACK_OPENED = "feedback_opened"
    const val FEEDBACK_SUBMITTED = "feedback_submitted"
    const val FEEDBACK_FAILED = "feedback_failed"
    const val RATING_PROMPT_REQUESTED = "rating_prompt_requested"
    const val RATING_PROMPT_SHOWN = "rating_prompt_shown"
    const val RATING_PROMPT_FAILED = "rating_prompt_failed"
}

object AnalyticsParams {
    const val SCREEN_NAME = "screen_name"
    const val SCREEN_CLASS = "screen_class"
    const val PROVIDER_NAME = "provider_name"
    const val RESULT_STATUS = "result_status"
    const val ERROR_CATEGORY = "error_category"
    const val LANGUAGE_CODE = "language_code"
    const val ONBOARDING_STEP = "onboarding_step"
    const val PERMISSION_TYPE = "permission_type"
    const val RESPONSE_TIME_MS = "response_time_ms"
    const val RETRY_COUNT = "retry_count"
    const val PROVIDER_COUNT = "provider_count"
    const val APP_VERSION = "app_version"

    val ALLOWED_KEYS: Set<String> = setOf(
        SCREEN_NAME,
        SCREEN_CLASS,
        PROVIDER_NAME,
        RESULT_STATUS,
        ERROR_CATEGORY,
        LANGUAGE_CODE,
        ONBOARDING_STEP,
        PERMISSION_TYPE,
        RESPONSE_TIME_MS,
        RETRY_COUNT,
        PROVIDER_COUNT,
        APP_VERSION
    )
}

object CrashlyticsKeys {
    const val CURRENT_SCREEN = "current_screen"
    const val RIDE_PROVIDER = "ride_provider"
    const val LANGUAGE_CODE = "language_code"
    const val ERROR_CATEGORY = "error_category"
    const val OPERATION_NAME = "operation_name"
    const val NETWORK_AVAILABLE = "network_available"
}
