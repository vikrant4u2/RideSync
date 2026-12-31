package com.thinkingparts.ridesync.maps

import androidx.annotation.StringRes
import com.thinkingparts.ridesync.telemetry.AppTelemetry

enum class MapsOperation {
    MAP_RENDER,
    PLACES_AUTOCOMPLETE,
    PLACES_FETCH_DETAILS,
    GEOCODE,
    REVERSE_GEOCODE,
    LOCATION_FETCH,
    DISTANCE_CALCULATION,
    PROVIDER_SCAN
}

enum class FailureClassification {
    AUTHENTICATION,
    AUTHORIZATION,
    CONFIGURATION,
    BILLING,
    QUOTA,
    NETWORK,
    TIMEOUT,
    LOCATION,
    SERVICE_UNAVAILABLE,
    UNKNOWN
}

enum class MapsUiBannerType {
    MAPS_UNAVAILABLE,
    NETWORK_UNAVAILABLE,
    PLACES_UNAVAILABLE,
    GPS_DISABLED,
    REQUEST_TIMEOUT,
    DISTANCE_UNAVAILABLE,
    PARTIAL_RESULTS,
    PLAY_SERVICES_UNAVAILABLE,
    PERMANENT_CONFIG_ISSUE
}

sealed interface MapsOperationState<out T> {
    data class Loading(val operation: MapsOperation, val attempt: Int = 1) : MapsOperationState<Nothing>
    data class Success<T>(val data: T) : MapsOperationState<T>
    data class PartialSuccess<T>(
        val data: T,
        val bannerType: MapsUiBannerType
    ) : MapsOperationState<T>

    data class RecoverableError(
        val operation: MapsOperation,
        val classification: FailureClassification,
        val reasonCode: String,
        val bannerType: MapsUiBannerType,
        val retryAfterMillis: Long? = null,
        val canAutoRetry: Boolean = true
    ) : MapsOperationState<Nothing>

    data class PermanentError(
        val operation: MapsOperation,
        val classification: FailureClassification,
        val reasonCode: String,
        val bannerType: MapsUiBannerType
    ) : MapsOperationState<Nothing>

    data class ServiceUnavailable(
        val operation: MapsOperation,
        val classification: FailureClassification,
        val reasonCode: String,
        val bannerType: MapsUiBannerType
    ) : MapsOperationState<Nothing>

    data object Cancelled : MapsOperationState<Nothing>
}

data class MapsBannerUi(
    val type: MapsUiBannerType,
    @StringRes val messageResId: Int,
    val showRetry: Boolean = false,
    val showEnterManually: Boolean = false,
    val showUseSaved: Boolean = false,
    val showEnableLocation: Boolean = false
)

data class MapsTelemetryEvent(
    val timestampMillis: Long,
    val operation: MapsOperation,
    val eventType: String,
    val classification: FailureClassification? = null,
    val detail: String
)

interface MapsTelemetryHook {
    fun onOperationFailure(
        operation: MapsOperation,
        classification: FailureClassification,
        reasonCode: String,
        isPermanent: Boolean
    )

    fun onRetryScheduled(operation: MapsOperation, attempt: Int, delayMillis: Long)
    fun onCircuitOpened(operation: MapsOperation, classification: FailureClassification)
    fun onFallbackActivated(operation: MapsOperation, fallbackName: String)
    fun onServiceRecovered(operation: MapsOperation)
}

/**
 * In-memory, non-PII diagnostic recorder for Maps, Places, and location reliability events.
 */
object MapsTelemetryTracker : MapsTelemetryHook {
    private const val MAX_EVENTS = 40
    private val events = ArrayDeque<MapsTelemetryEvent>(MAX_EVENTS)

    @Synchronized
    override fun onOperationFailure(
        operation: MapsOperation,
        classification: FailureClassification,
        reasonCode: String,
        isPermanent: Boolean
    ) {
        append(
            MapsTelemetryEvent(
                timestampMillis = System.currentTimeMillis(),
                operation = operation,
                eventType = if (isPermanent) "PERMANENT_ERROR" else "RECOVERABLE_ERROR",
                classification = classification,
                detail = "${operation.name}:${classification.name}:$reasonCode"
            )
        )
        AppTelemetry.trackMapsFailure(operation, classification, reasonCode, isPermanent)
    }

    @Synchronized
    override fun onRetryScheduled(operation: MapsOperation, attempt: Int, delayMillis: Long) {
        append(
            MapsTelemetryEvent(
                timestampMillis = System.currentTimeMillis(),
                operation = operation,
                eventType = "RETRY",
                detail = "${operation.name}:attempt=$attempt:delayMs=$delayMillis"
            )
        )
    }

    @Synchronized
    override fun onCircuitOpened(operation: MapsOperation, classification: FailureClassification) {
        append(
            MapsTelemetryEvent(
                timestampMillis = System.currentTimeMillis(),
                operation = operation,
                eventType = "CIRCUIT_OPEN",
                classification = classification,
                detail = "${operation.name}:${classification.name}"
            )
        )
    }

    @Synchronized
    override fun onFallbackActivated(operation: MapsOperation, fallbackName: String) {
        append(
            MapsTelemetryEvent(
                timestampMillis = System.currentTimeMillis(),
                operation = operation,
                eventType = "FALLBACK",
                detail = "${operation.name}:$fallbackName"
            )
        )
    }

    @Synchronized
    override fun onServiceRecovered(operation: MapsOperation) {
        append(
            MapsTelemetryEvent(
                timestampMillis = System.currentTimeMillis(),
                operation = operation,
                eventType = "RECOVERED",
                detail = operation.name
            )
        )
    }

    @Synchronized
    fun snapshot(): List<MapsTelemetryEvent> = events.toList()

    @Synchronized
    fun clear() {
        events.clear()
    }

    private fun append(event: MapsTelemetryEvent) {
        if (events.size >= MAX_EVENTS) {
            events.removeFirst()
        }
        events.addLast(event)
    }
}
