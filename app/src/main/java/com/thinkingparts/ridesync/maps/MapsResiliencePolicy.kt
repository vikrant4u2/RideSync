package com.thinkingparts.ridesync.maps

import kotlinx.coroutines.delay
import kotlin.math.min
import kotlin.random.Random

enum class CircuitState {
    CLOSED,
    OPEN,
    HALF_OPEN
}

/**
 * Lightweight per-operation circuit breaker preventing repeated failing SDK calls.
 */
class MapsCircuitBreaker(
    private val failureThreshold: Int = DEFAULT_FAILURE_THRESHOLD,
    private val cooldownMillis: Long = DEFAULT_COOLDOWN_MILLIS,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    private val telemetry: MapsTelemetryHook = MapsTelemetryTracker
) {
    private data class Entry(
        var consecutiveFailures: Int = 0,
        var openedAtMillis: Long = 0L,
        var suspendedPermanently: Boolean = false,
        var halfOpenProbeInFlight: Boolean = false
    )

    private val entries = mutableMapOf<MapsOperation, Entry>()

    @Synchronized
    fun stateOf(operation: MapsOperation): CircuitState {
        val entry = entries[operation] ?: return CircuitState.CLOSED
        if (entry.suspendedPermanently) return CircuitState.OPEN
        if (entry.consecutiveFailures < failureThreshold) return CircuitState.CLOSED
        val elapsed = clockMillis() - entry.openedAtMillis
        return if (elapsed >= cooldownMillis) CircuitState.HALF_OPEN else CircuitState.OPEN
    }

    @Synchronized
    fun allowRequest(operation: MapsOperation): Boolean {
        val entry = entries.getOrPut(operation) { Entry() }
        if (entry.suspendedPermanently) return false
        if (entry.consecutiveFailures < failureThreshold) return true
        val elapsed = clockMillis() - entry.openedAtMillis
        if (elapsed >= cooldownMillis && !entry.halfOpenProbeInFlight) {
            entry.halfOpenProbeInFlight = true
            return true
        }
        return false
    }

    @Synchronized
    fun recordSuccess(operation: MapsOperation) {
        val prev = entries[operation]
        val wasDegraded = prev != null && (prev.consecutiveFailures > 0 || prev.suspendedPermanently)
        entries.remove(operation)
        if (wasDegraded) {
            telemetry.onServiceRecovered(operation)
        }
    }

    @Synchronized
    fun recordFailure(
        operation: MapsOperation,
        classification: FailureClassification,
        isPermanent: Boolean
    ) {
        val entry = entries.getOrPut(operation) { Entry() }
        entry.halfOpenProbeInFlight = false
        if (isPermanent) {
            entry.suspendedPermanently = true
            entry.consecutiveFailures = failureThreshold
            entry.openedAtMillis = clockMillis()
            telemetry.onCircuitOpened(operation, classification)
            return
        }
        entry.consecutiveFailures++
        if (entry.consecutiveFailures >= failureThreshold) {
            entry.openedAtMillis = clockMillis()
            telemetry.onCircuitOpened(operation, classification)
        }
    }

    @Synchronized
    fun resetRecoverable() {
        val iterator = entries.entries.iterator()
        while (iterator.hasNext()) {
            val (op, entry) = iterator.next()
            if (!entry.suspendedPermanently) {
                iterator.remove()
                telemetry.onServiceRecovered(op)
            }
        }
    }

    @Synchronized
    fun resetAll() {
        val existingOps = entries.keys.toList()
        entries.clear()
        existingOps.forEach { telemetry.onServiceRecovered(it) }
    }

    companion object {
        const val DEFAULT_FAILURE_THRESHOLD = 3
        const val DEFAULT_COOLDOWN_MILLIS = 45_000L
    }
}

/**
 * Bounded exponential backoff retry runner that honors server retry guidance and never auto-retries permanent errors.
 */
class MapsRetryExecutor(
    private val maxRetries: Int = DEFAULT_MAX_RETRIES,
    private val baseDelayMillis: Long = DEFAULT_BASE_DELAY_MS,
    private val maxDelayMillis: Long = DEFAULT_MAX_DELAY_MS,
    private val randomFraction: () -> Double = { Random.nextDouble() },
    private val waitFn: suspend (Long) -> Unit = { delay(it) },
    private val telemetry: MapsTelemetryHook = MapsTelemetryTracker
) {

    fun computeDelayMillis(attempt: Int, retryAfterMillis: Long? = null): Long {
        val exp = baseDelayMillis * (1L shl (attempt - 1).coerceIn(0, 6))
        val capped = min(exp, maxDelayMillis)
        val jitterFactor = 0.8 + (randomFraction().coerceIn(0.0, 1.0) * 0.4)
        val withJitter = (capped * jitterFactor).toLong().coerceAtLeast(50L)
        return if (retryAfterMillis != null && retryAfterMillis > 0L) {
            maxOf(withJitter, min(retryAfterMillis, maxDelayMillis))
        } else {
            withJitter
        }
    }

    suspend fun <T> execute(
        operation: MapsOperation,
        circuitBreaker: MapsCircuitBreaker,
        block: suspend (attempt: Int) -> MapsOperationState<T>
    ): MapsOperationState<T> {
        if (!circuitBreaker.allowRequest(operation)) {
            return MapsOperationState.ServiceUnavailable(
                operation = operation,
                classification = FailureClassification.SERVICE_UNAVAILABLE,
                reasonCode = "CIRCUIT_OPEN",
                bannerType = when (operation) {
                    MapsOperation.MAP_RENDER -> MapsUiBannerType.MAPS_UNAVAILABLE
                    MapsOperation.LOCATION_FETCH -> MapsUiBannerType.GPS_DISABLED
                    else -> MapsUiBannerType.PLACES_UNAVAILABLE
                }
            )
        }

        var attempt = 1
        while (true) {
            val result = block(attempt)
            when (result) {
                is MapsOperationState.Success, is MapsOperationState.PartialSuccess -> {
                    circuitBreaker.recordSuccess(operation)
                    return result
                }
                is MapsOperationState.Cancelled -> return result
                is MapsOperationState.PermanentError -> {
                    telemetry.onOperationFailure(operation, result.classification, result.reasonCode, isPermanent = true)
                    circuitBreaker.recordFailure(operation, result.classification, isPermanent = true)
                    return result
                }
                is MapsOperationState.ServiceUnavailable -> {
                    telemetry.onOperationFailure(operation, result.classification, result.reasonCode, isPermanent = false)
                    circuitBreaker.recordFailure(operation, result.classification, isPermanent = false)
                    return result
                }
                is MapsOperationState.RecoverableError -> {
                    telemetry.onOperationFailure(operation, result.classification, result.reasonCode, isPermanent = false)
                    if (!result.canAutoRetry || attempt > maxRetries) {
                        circuitBreaker.recordFailure(operation, result.classification, isPermanent = false)
                        return result
                    }
                    val delayMs = computeDelayMillis(attempt, result.retryAfterMillis)
                    telemetry.onRetryScheduled(operation, attempt, delayMs)
                    waitFn(delayMs)
                    attempt++
                }
                is MapsOperationState.Loading -> return MapsOperationState.Cancelled
            }
        }
    }

    companion object {
        const val DEFAULT_MAX_RETRIES = 3
        const val DEFAULT_BASE_DELAY_MS = 450L
        const val DEFAULT_MAX_DELAY_MS = 6_000L
        const val MIN_SEARCH_QUERY_LENGTH = 3
        const val AUTOCOMPLETE_DEBOUNCE_MS = 400L
    }
}

/**
 * Session-scoped bounded in-memory cache honoring short-lived deduplication within Maps storage constraints.
 */
class BoundedTtlCache<K, V>(
    private val maxEntries: Int = 30,
    private val ttlMillis: Long = 300_000L,
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    private data class CachedValue<V>(val value: V, val expiresAtMillis: Long)

    private val map = object : LinkedHashMap<K, CachedValue<V>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, CachedValue<V>>?): Boolean =
            size > maxEntries
    }

    @Synchronized
    fun get(key: K): V? {
        val entry = map[key] ?: return null
        if (clockMillis() > entry.expiresAtMillis) {
            map.remove(key)
            return null
        }
        return entry.value
    }

    @Synchronized
    fun put(key: K, value: V) {
        map[key] = CachedValue(value, clockMillis() + ttlMillis)
    }

    @Synchronized
    fun clear() {
        map.clear()
    }
}
