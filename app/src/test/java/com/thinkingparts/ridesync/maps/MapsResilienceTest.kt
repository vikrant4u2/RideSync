package com.thinkingparts.ridesync.maps

import com.thinkingparts.ridesync.launcher.ProviderDeepLinkBuilder
import com.thinkingparts.ridesync.location.LocationHelper
import com.thinkingparts.ridesync.model.LocationPoint
import com.thinkingparts.ridesync.model.RideProvider
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class MapsResilienceTest {

    @Test
    fun `classifier maps permanent auth billing config errors without auto-retry and redacts keys`() {
        val redacted = MapsErrorClassifier.redactSensitive("Denied for key AIzaSyD1234567890ABCDEFG")
        assertFalse(redacted.contains("AIzaSy"))
        assertTrue(redacted.contains("[REDACTED_KEY]"))

        val restricted = MapsErrorClassifier.classifyStatusCode(
            operation = MapsOperation.PLACES_AUTOCOMPLETE,
            statusCode = 9011,
            rawMessage = "Android package restriction mismatch"
        )
        assertTrue(restricted is MapsOperationState.PermanentError)
        assertEquals(FailureClassification.AUTHORIZATION, (restricted as MapsOperationState.PermanentError).classification)

        val billing = MapsErrorClassifier.classifyStatusCode(
            operation = MapsOperation.PLACES_AUTOCOMPLETE,
            statusCode = 9002,
            rawMessage = "Billing must be enabled on this project"
        )
        assertTrue(billing is MapsOperationState.PermanentError)
        assertEquals(FailureClassification.BILLING, (billing as MapsOperationState.PermanentError).classification)

        val devError = MapsErrorClassifier.classifyStatusCode(
            operation = MapsOperation.PLACES_FETCH_DETAILS,
            statusCode = 10,
            rawMessage = "Developer error"
        )
        assertTrue(devError is MapsOperationState.PermanentError)
        assertEquals(FailureClassification.CONFIGURATION, (devError as MapsOperationState.PermanentError).classification)
    }

    @Test
    fun `classifier distinguishes quota rate limit network timeout and play services unavailable`() {
        val quota = MapsErrorClassifier.classifyStatusCode(MapsOperation.PLACES_AUTOCOMPLETE, 9001, "OVER_QUERY_LIMIT")
        assertTrue(quota is MapsOperationState.RecoverableError)
        assertEquals(FailureClassification.QUOTA, (quota as MapsOperationState.RecoverableError).classification)

        val timeout = MapsErrorClassifier.classifyThrowable(MapsOperation.GEOCODE, SocketTimeoutException("read timed out"))
        assertTrue(timeout is MapsOperationState.RecoverableError)
        assertEquals(FailureClassification.TIMEOUT, (timeout as MapsOperationState.RecoverableError).classification)
        assertEquals(MapsUiBannerType.REQUEST_TIMEOUT, timeout.bannerType)

        val offline = MapsErrorClassifier.classifyThrowable(
            MapsOperation.PLACES_AUTOCOMPLETE,
            UnknownHostException("maps.googleapis.com"),
            isNetworkAvailable = false
        )
        assertTrue(offline is MapsOperationState.RecoverableError)
        assertEquals(MapsUiBannerType.NETWORK_UNAVAILABLE, (offline as MapsOperationState.RecoverableError).bannerType)
        assertFalse(offline.canAutoRetry)

        val playMissing = MapsErrorClassifier.classifyStatusCode(MapsOperation.MAP_RENDER, 1)
        assertTrue(playMissing is MapsOperationState.ServiceUnavailable)
        assertEquals(MapsUiBannerType.PLAY_SERVICES_UNAVAILABLE, (playMissing as MapsOperationState.ServiceUnavailable).bannerType)
    }

    @Test
    fun `retry executor caps retries at 3, honors server retryAfter, and skips permanent errors`() = runBlocking {
        val recordedDelays = mutableListOf<Long>()
        val executor = MapsRetryExecutor(
            maxRetries = 3,
            baseDelayMillis = 100L,
            maxDelayMillis = 5_000L,
            randomFraction = { 0.5 }, // 1.0x multiplier -> deterministic exponential delays
            waitFn = { ms -> recordedDelays.add(ms) }
        )

        val permanentBreaker = MapsCircuitBreaker()
        var permAttempts = 0
        val permResult = executor.execute<String>(MapsOperation.PLACES_AUTOCOMPLETE, permanentBreaker) {
            permAttempts++
            MapsOperationState.PermanentError(
                MapsOperation.PLACES_AUTOCOMPLETE,
                FailureClassification.AUTHENTICATION,
                "INVALID_KEY",
                MapsUiBannerType.PERMANENT_CONFIG_ISSUE
            )
        }
        assertTrue(permResult is MapsOperationState.PermanentError)
        assertEquals(1, permAttempts)
        assertEquals(CircuitState.OPEN, permanentBreaker.stateOf(MapsOperation.PLACES_AUTOCOMPLETE))

        val recoverableBreaker = MapsCircuitBreaker(failureThreshold = 5)
        var recAttempts = 0
        val recResult = executor.execute<String>(MapsOperation.PLACES_AUTOCOMPLETE, recoverableBreaker) {
            recAttempts++
            MapsOperationState.RecoverableError(
                MapsOperation.PLACES_AUTOCOMPLETE,
                FailureClassification.QUOTA,
                "429",
                MapsUiBannerType.PLACES_UNAVAILABLE,
                retryAfterMillis = if (recAttempts == 1) 1_500L else null
            )
        }
        assertTrue(recResult is MapsOperationState.RecoverableError)
        assertEquals(4, recAttempts) // initial try + 3 retries
        assertEquals(listOf(1_500L, 200L, 400L), recordedDelays)
    }

    @Test
    fun `circuit breaker trips, recovers on cooldown half-open probe, and resets on connectivity`() {
        var now = 1_000L
        val cb = MapsCircuitBreaker(
            failureThreshold = 3,
            cooldownMillis = 10_000L,
            clockMillis = { now }
        )
        repeat(3) {
            cb.recordFailure(MapsOperation.GEOCODE, FailureClassification.TIMEOUT, isPermanent = false)
        }
        assertEquals(CircuitState.OPEN, cb.stateOf(MapsOperation.GEOCODE))
        assertFalse(cb.allowRequest(MapsOperation.GEOCODE))

        now += 10_001L
        assertEquals(CircuitState.HALF_OPEN, cb.stateOf(MapsOperation.GEOCODE))
        assertTrue(cb.allowRequest(MapsOperation.GEOCODE))
        assertFalse(cb.allowRequest(MapsOperation.GEOCODE)) // single probe only

        cb.recordSuccess(MapsOperation.GEOCODE)
        assertEquals(CircuitState.CLOSED, cb.stateOf(MapsOperation.GEOCODE))

        // Permanent failure stays open even after resetRecoverable()
        cb.recordFailure(MapsOperation.MAP_RENDER, FailureClassification.BILLING, isPermanent = true)
        cb.recordFailure(MapsOperation.PLACES_AUTOCOMPLETE, FailureClassification.NETWORK, isPermanent = false)
        cb.resetRecoverable()
        assertEquals(CircuitState.OPEN, cb.stateOf(MapsOperation.MAP_RENDER))
        assertEquals(CircuitState.CLOSED, cb.stateOf(MapsOperation.PLACES_AUTOCOMPLETE))
    }

    @Test
    fun `bounded ttl cache expires entries after ttl`() {
        var now = 5_000L
        val cache = BoundedTtlCache<String, String>(maxEntries = 2, ttlMillis = 1_000L, clockMillis = { now })
        cache.put("a", "first")
        assertEquals("first", cache.get("a"))
        now += 1_500L
        assertNull(cache.get("a"))
    }

    @Test
    fun `coordinate validation, address-only distance suppression, and provider deep link fallback`() {
        assertFalse(LocationPoint.isValidCoordinates(0.0, 0.0))
        assertFalse(LocationPoint.isValidCoordinates(Double.NaN, 77.5))
        assertFalse(LocationPoint.isValidCoordinates(95.0, 77.5))
        assertTrue(LocationPoint.isValidCoordinates(12.9716, 77.5946))

        assertNull(LocationPoint.parseManualCoordinates("95.0, 77.5"))
        assertNull(LocationPoint.parseManualCoordinates("abc, 77.5"))
        assertEquals(12.9716 to 77.5946, LocationPoint.parseManualCoordinates("12.9716, 77.5946"))

        val manualPickup = LocationPoint.addressOnly("MG Road, Bengaluru")
        val gpsDropoff = LocationPoint("Airport", "Kempegowda Int'l Airport", 13.1986, 77.7066)
        assertNull(LocationHelper.safeDistanceKm(manualPickup, gpsDropoff))

        val uberLink = ProviderDeepLinkBuilder.buildPrimaryUri(RideProvider.UBER, manualPickup, gpsDropoff)
        assertFalse(uberLink.contains("NaN"))
        assertFalse(uberLink.contains("pickup[latitude]"))
        assertTrue(uberLink.contains("pickup[formatted_address]="))
        assertTrue(uberLink.contains("dropoff[latitude]=13.1986"))

        assertEquals("olacabs://app/launch", ProviderDeepLinkBuilder.buildPrimaryUri(RideProvider.OLA, manualPickup, gpsDropoff))
        assertNull(ProviderDeepLinkBuilder.buildFallbackUri(RideProvider.UBER, manualPickup, gpsDropoff))
    }
}
