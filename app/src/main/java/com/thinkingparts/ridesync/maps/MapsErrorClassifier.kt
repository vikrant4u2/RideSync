package com.thinkingparts.ridesync.maps

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.CancellationException
import java.util.concurrent.TimeoutException

/**
 * Classifies Maps SDK, Places SDK, Play Services, Geocoder, and Location exceptions/status codes
 * into structured states while redacting sensitive key material.
 */
object MapsErrorClassifier {

    private val API_KEY_PATTERN = Regex("""AIza[0-9A-Za-z_-]{10,}""")

    // Standard Google Play Services CommonStatusCodes & PlacesStatusCodes numeric values
    private const val STATUS_SERVICE_MISSING = 1
    private const val STATUS_SERVICE_VERSION_UPDATE_REQUIRED = 2
    private const val STATUS_SERVICE_DISABLED = 3
    private const val STATUS_SIGN_IN_REQUIRED = 4
    private const val STATUS_NETWORK_ERROR = 7
    private const val STATUS_DEVELOPER_ERROR = 10
    private const val STATUS_INTERRUPTED = 14
    private const val STATUS_TIMEOUT = 15
    private const val STATUS_CANCELED = 16
    private const val STATUS_API_NOT_CONNECTED = 17
    private const val STATUS_PLACES_OVER_QUERY_LIMIT = 9001
    private const val STATUS_PLACES_REQUEST_DENIED = 9002
    private const val STATUS_PLACES_INVALID_REQUEST = 9003
    private const val STATUS_PLACES_NOT_FOUND = 9012

    fun redactSensitive(message: String?): String {
        if (message.isNullOrBlank()) return ""
        return message.replace(API_KEY_PATTERN, "[REDACTED_KEY]")
    }

    fun classifyThrowable(
        operation: MapsOperation,
        throwable: Throwable,
        statusCode: Int? = null,
        retryAfterMillis: Long? = null,
        isNetworkAvailable: Boolean = true
    ): MapsOperationState<Nothing> {
        if (throwable is CancellationException) {
            val isTimeoutCancellation = throwable.javaClass.simpleName.contains("Timeout", ignoreCase = true)
            if (!isTimeoutCancellation) {
                return MapsOperationState.Cancelled
            }
        }

        if (!isNetworkAvailable) {
            return MapsOperationState.RecoverableError(
                operation = operation,
                classification = FailureClassification.NETWORK,
                reasonCode = "OFFLINE",
                bannerType = MapsUiBannerType.NETWORK_UNAVAILABLE,
                canAutoRetry = false
            )
        }

        if (statusCode != null) {
            return classifyStatusCode(
                operation = operation,
                statusCode = statusCode,
                rawMessage = throwable.message,
                retryAfterMillis = retryAfterMillis,
                isNetworkAvailable = isNetworkAvailable
            )
        }

        return when (throwable) {
            is SecurityException -> MapsOperationState.PermanentError(
                operation = operation,
                classification = FailureClassification.LOCATION,
                reasonCode = "PERMISSION_DENIED",
                bannerType = MapsUiBannerType.GPS_DISABLED
            )
            is SocketTimeoutException, is TimeoutException -> MapsOperationState.RecoverableError(
                operation = operation,
                classification = FailureClassification.TIMEOUT,
                reasonCode = "TIMEOUT",
                bannerType = MapsUiBannerType.REQUEST_TIMEOUT,
                retryAfterMillis = retryAfterMillis
            )
            is UnknownHostException, is ConnectException -> MapsOperationState.RecoverableError(
                operation = operation,
                classification = FailureClassification.NETWORK,
                reasonCode = "NETWORK_UNREACHABLE",
                bannerType = MapsUiBannerType.NETWORK_UNAVAILABLE
            )
            is IOException -> classifyMessageOrDefault(
                operation = operation,
                message = throwable.message,
                defaultClassification = FailureClassification.NETWORK,
                defaultBanner = MapsUiBannerType.NETWORK_UNAVAILABLE,
                reasonCode = "IO_ERROR"
            )
            else -> {
                if (throwable.javaClass.simpleName.contains("Timeout", ignoreCase = true)) {
                    MapsOperationState.RecoverableError(
                        operation = operation,
                        classification = FailureClassification.TIMEOUT,
                        reasonCode = "COROUTINE_TIMEOUT",
                        bannerType = MapsUiBannerType.REQUEST_TIMEOUT,
                        retryAfterMillis = retryAfterMillis
                    )
                } else {
                    classifyMessageOrDefault(
                        operation = operation,
                        message = throwable.message,
                        defaultClassification = FailureClassification.UNKNOWN,
                        defaultBanner = defaultBannerFor(operation),
                        reasonCode = "SDK_EXCEPTION"
                    )
                }
            }
        }
    }

    fun classifyStatusCode(
        operation: MapsOperation,
        statusCode: Int,
        rawMessage: String? = null,
        retryAfterMillis: Long? = null,
        isNetworkAvailable: Boolean = true
    ): MapsOperationState<Nothing> {
        if (!isNetworkAvailable) {
            return MapsOperationState.RecoverableError(
                operation = operation,
                classification = FailureClassification.NETWORK,
                reasonCode = "OFFLINE_$statusCode",
                bannerType = MapsUiBannerType.NETWORK_UNAVAILABLE,
                canAutoRetry = false
            )
        }

        val lower = rawMessage.orEmpty().lowercase()
        return when (statusCode) {
            STATUS_SERVICE_MISSING,
            STATUS_SERVICE_VERSION_UPDATE_REQUIRED,
            STATUS_SERVICE_DISABLED -> MapsOperationState.ServiceUnavailable(
                operation = operation,
                classification = FailureClassification.SERVICE_UNAVAILABLE,
                reasonCode = "PLAY_SERVICES_$statusCode",
                bannerType = MapsUiBannerType.PLAY_SERVICES_UNAVAILABLE
            )
            STATUS_SIGN_IN_REQUIRED -> MapsOperationState.PermanentError(
                operation = operation,
                classification = FailureClassification.AUTHENTICATION,
                reasonCode = "AUTH_$statusCode",
                bannerType = defaultBannerFor(operation)
            )
            STATUS_NETWORK_ERROR -> MapsOperationState.RecoverableError(
                operation = operation,
                classification = FailureClassification.NETWORK,
                reasonCode = "NETWORK_$statusCode",
                bannerType = MapsUiBannerType.NETWORK_UNAVAILABLE
            )
            STATUS_TIMEOUT, STATUS_INTERRUPTED -> MapsOperationState.RecoverableError(
                operation = operation,
                classification = FailureClassification.TIMEOUT,
                reasonCode = "TIMEOUT_$statusCode",
                bannerType = MapsUiBannerType.REQUEST_TIMEOUT,
                retryAfterMillis = retryAfterMillis
            )
            STATUS_CANCELED -> MapsOperationState.Cancelled
            STATUS_DEVELOPER_ERROR,
            STATUS_PLACES_INVALID_REQUEST -> MapsOperationState.PermanentError(
                operation = operation,
                classification = FailureClassification.CONFIGURATION,
                reasonCode = "CONFIG_$statusCode",
                bannerType = defaultBannerFor(operation)
            )
            STATUS_PLACES_REQUEST_DENIED, 9011, 403, 401 -> {
                val isBilling = "billing" in lower
                val isRestriction = "restrict" in lower || "referer" in lower || "android" in lower || "signature" in lower
                val isQuota = "quota" in lower || "rate" in lower || "limit" in lower
                when {
                    isBilling -> MapsOperationState.PermanentError(
                        operation = operation,
                        classification = FailureClassification.BILLING,
                        reasonCode = "BILLING_$statusCode",
                        bannerType = defaultBannerFor(operation)
                    )
                    isQuota -> MapsOperationState.RecoverableError(
                        operation = operation,
                        classification = FailureClassification.QUOTA,
                        reasonCode = "QUOTA_$statusCode",
                        bannerType = defaultBannerFor(operation),
                        retryAfterMillis = retryAfterMillis
                    )
                    isRestriction || statusCode == 403 -> MapsOperationState.PermanentError(
                        operation = operation,
                        classification = FailureClassification.AUTHORIZATION,
                        reasonCode = "AUTHZ_$statusCode",
                        bannerType = defaultBannerFor(operation)
                    )
                    else -> MapsOperationState.PermanentError(
                        operation = operation,
                        classification = FailureClassification.AUTHENTICATION,
                        reasonCode = "DENIED_$statusCode",
                        bannerType = defaultBannerFor(operation)
                    )
                }
            }
            STATUS_PLACES_OVER_QUERY_LIMIT, 429 -> MapsOperationState.RecoverableError(
                operation = operation,
                classification = FailureClassification.QUOTA,
                reasonCode = "QUOTA_$statusCode",
                bannerType = defaultBannerFor(operation),
                retryAfterMillis = retryAfterMillis
            )
            STATUS_API_NOT_CONNECTED, STATUS_PLACES_NOT_FOUND -> MapsOperationState.ServiceUnavailable(
                operation = operation,
                classification = FailureClassification.SERVICE_UNAVAILABLE,
                reasonCode = "UNAVAILABLE_$statusCode",
                bannerType = defaultBannerFor(operation)
            )
            in 500..599 -> MapsOperationState.RecoverableError(
                operation = operation,
                classification = FailureClassification.SERVICE_UNAVAILABLE,
                reasonCode = "SERVER_$statusCode",
                bannerType = defaultBannerFor(operation),
                retryAfterMillis = retryAfterMillis
            )
            else -> classifyMessageOrDefault(
                operation = operation,
                message = rawMessage,
                defaultClassification = FailureClassification.UNKNOWN,
                defaultBanner = defaultBannerFor(operation),
                reasonCode = "CODE_$statusCode"
            )
        }
    }

    private fun classifyMessageOrDefault(
        operation: MapsOperation,
        message: String?,
        defaultClassification: FailureClassification,
        defaultBanner: MapsUiBannerType,
        reasonCode: String
    ): MapsOperationState<Nothing> {
        val lower = message.orEmpty().lowercase()
        return when {
            "billing" in lower -> MapsOperationState.PermanentError(
                operation = operation,
                classification = FailureClassification.BILLING,
                reasonCode = "BILLING_MSG",
                bannerType = defaultBannerFor(operation)
            )
            "api key" in lower || "expired" in lower || "invalid key" in lower || "unauthorized" in lower ->
                MapsOperationState.PermanentError(
                    operation = operation,
                    classification = FailureClassification.AUTHENTICATION,
                    reasonCode = "KEY_MSG",
                    bannerType = defaultBannerFor(operation)
                )
            "restriction" in lower || "permission denied" in lower || "not authorized" in lower || "request_denied" in lower ->
                MapsOperationState.PermanentError(
                    operation = operation,
                    classification = FailureClassification.AUTHORIZATION,
                    reasonCode = "AUTHZ_MSG",
                    bannerType = defaultBannerFor(operation)
                )
            "quota" in lower || "over_query_limit" in lower || "rate limit" in lower || "resource_exhausted" in lower ->
                MapsOperationState.RecoverableError(
                    operation = operation,
                    classification = FailureClassification.QUOTA,
                    reasonCode = "QUOTA_MSG",
                    bannerType = defaultBannerFor(operation)
                )
            "timeout" in lower || "timed out" in lower || "deadline" in lower ->
                MapsOperationState.RecoverableError(
                    operation = operation,
                    classification = FailureClassification.TIMEOUT,
                    reasonCode = "TIMEOUT_MSG",
                    bannerType = MapsUiBannerType.REQUEST_TIMEOUT
                )
            "network" in lower || "unable to resolve host" in lower || "offline" in lower || "connection" in lower ->
                MapsOperationState.RecoverableError(
                    operation = operation,
                    classification = FailureClassification.NETWORK,
                    reasonCode = "NETWORK_MSG",
                    bannerType = MapsUiBannerType.NETWORK_UNAVAILABLE
                )
            "unavailable" in lower || "grpc" in lower || "service" in lower && "not" in lower ->
                MapsOperationState.ServiceUnavailable(
                    operation = operation,
                    classification = FailureClassification.SERVICE_UNAVAILABLE,
                    reasonCode = "SERVICE_MSG",
                    bannerType = defaultBannerFor(operation)
                )
            else -> MapsOperationState.RecoverableError(
                operation = operation,
                classification = defaultClassification,
                reasonCode = reasonCode,
                bannerType = defaultBanner,
                canAutoRetry = defaultClassification != FailureClassification.UNKNOWN
            )
        }
    }

    private fun defaultBannerFor(operation: MapsOperation): MapsUiBannerType = when (operation) {
        MapsOperation.MAP_RENDER -> MapsUiBannerType.MAPS_UNAVAILABLE
        MapsOperation.PLACES_AUTOCOMPLETE, MapsOperation.PLACES_FETCH_DETAILS, MapsOperation.GEOCODE ->
            MapsUiBannerType.PLACES_UNAVAILABLE
        MapsOperation.REVERSE_GEOCODE -> MapsUiBannerType.PLACES_UNAVAILABLE
        MapsOperation.LOCATION_FETCH -> MapsUiBannerType.GPS_DISABLED
        MapsOperation.DISTANCE_CALCULATION -> MapsUiBannerType.DISTANCE_UNAVAILABLE
        MapsOperation.PROVIDER_SCAN -> MapsUiBannerType.PARTIAL_RESULTS
    }
}
