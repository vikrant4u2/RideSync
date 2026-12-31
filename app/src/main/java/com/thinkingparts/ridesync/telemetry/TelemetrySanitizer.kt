package com.thinkingparts.ridesync.telemetry

import java.util.concurrent.CancellationException

/**
 * Enforces privacy-first filtering, PII/credential redaction, event deduplication,
 * and non-fatal exception rate limiting across analytics and crash diagnostics.
 */
object TelemetrySanitizer {

    private const val MAX_NAME_LENGTH = 40
    private const val MAX_VALUE_LENGTH = 100
    private const val MAX_MESSAGE_LENGTH = 240

    private val EMAIL_REGEX = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val PHONE_REGEX = Regex("""\+?\d[\d\s\-()]{7,}\d""")
    private val COORD_REGEX = Regex("""-?\d{1,2}\.\d{3,}\s*,\s*-?\d{1,3}\.\d{3,}""")
    private val API_KEY_REGEX = Regex("""AIza[0-9A-Za-z_-]{10,}""")
    private val TOKEN_REGEX = Regex("""(?i)(bearer\s+|key=|token=|Authorization:\s*)[^\s&]+""")
    private val VALID_IDENTIFIER_REGEX = Regex("""^[a-z][a-z0-9_]*$""")

    fun sanitizeEventName(rawName: String): String {
        val normalized = rawName.trim().lowercase().take(MAX_NAME_LENGTH)
        return if (VALID_IDENTIFIER_REGEX.matches(normalized)) normalized else "custom_event"
    }

    fun sanitizeParams(params: Map<String, Any?>): Map<String, Any> {
        if (params.isEmpty()) return emptyMap()
        val sanitized = linkedMapOf<String, Any>()
        params.forEach { (key, value) ->
            if (key !in AnalyticsParams.ALLOWED_KEYS || value == null) return@forEach
            when (value) {
                is Long -> sanitized[key] = value
                is Int -> sanitized[key] = value.toLong()
                is Double -> if (value.isFinite()) sanitized[key] = value
                is Float -> if (value.isFinite()) sanitized[key] = value.toDouble()
                is Boolean -> sanitized[key] = if (value) "true" else "false"
                else -> {
                    val clean = sanitizeValue(value.toString())
                    if (clean.isNotBlank()) {
                        sanitized[key] = clean
                    }
                }
            }
        }
        return sanitized
    }

    fun sanitizeValue(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val redacted = redactSensitive(raw)
        return redacted.trim().take(MAX_VALUE_LENGTH)
    }

    fun sanitizeExceptionMessage(raw: String?): String {
        if (raw.isNullOrBlank()) return "unexpected_failure"
        return redactSensitive(raw)
            .replace('\n', ' ')
            .replace('\r', ' ')
            .trim()
            .take(MAX_MESSAGE_LENGTH)
            .ifBlank { "unexpected_failure" }
    }

    fun redactSensitive(input: String): String = input
        .replace(API_KEY_REGEX, "[REDACTED_KEY]")
        .replace(TOKEN_REGEX, "[REDACTED_TOKEN]")
        .replace(EMAIL_REGEX, "[REDACTED_EMAIL]")
        .replace(PHONE_REGEX, "[REDACTED_PHONE]")
        .replace(COORD_REGEX, "[REDACTED_COORDS]")

    fun sanitizeThrowable(throwable: Throwable): Throwable {
        val cleanMsg = "${throwable.javaClass.simpleName}: ${sanitizeExceptionMessage(throwable.message)}"
        return SanitizedDiagnosticException(cleanMsg).apply {
            stackTrace = throwable.stackTrace
        }
    }
}

class SanitizedDiagnosticException(message: String) : RuntimeException(message)

/**
 * Prevents reporting expected cancellations, routine offline states, or normal denials to Crashlytics.
 */
object ExpectedCancellationFilter {
    private val IGNORED_CLASS_TOKENS = setOf("CancellationException", "TimeoutCancellationException")
    private val IGNORED_CATEGORIES = setOf("CANCELLED", "USER_CANCELLED", "PERMISSION_DENIED")

    fun shouldReport(errorCategory: String, throwable: Throwable?): Boolean {
        if (errorCategory.uppercase() in IGNORED_CATEGORIES) return false
        if (throwable is CancellationException) return false
        val name = throwable?.javaClass?.simpleName.orEmpty()
        return IGNORED_CLASS_TOKENS.none { name.contains(it, ignoreCase = true) }
    }
}

/**
 * Bounded event & exception deduplicator / rate limiter to avoid high-volume telemetry spikes.
 */
class TelemetryRateLimiter(
    private val eventDedupWindowMs: Long = DEFAULT_EVENT_DEDUP_MS,
    private val exceptionCooldownMs: Long = DEFAULT_EXCEPTION_COOLDOWN_MS,
    private val maxExceptionsPerSession: Int = DEFAULT_MAX_EXCEPTIONS_PER_SESSION,
    private val clockMs: () -> Long = { System.currentTimeMillis() }
) {
    private val recentEvents = object : LinkedHashMap<String, Long>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
            size > 64
    }
    private val recentExceptions = mutableMapOf<String, Long>()
    private var sessionExceptionCount = 0

    @Synchronized
    fun shouldRecordEvent(signature: String): Boolean {
        val now = clockMs()
        val last = recentEvents[signature]
        if (last != null && now - last < eventDedupWindowMs) {
            return false
        }
        recentEvents[signature] = now
        return true
    }

    @Synchronized
    fun shouldRecordException(signature: String): Boolean {
        if (sessionExceptionCount >= maxExceptionsPerSession) return false
        val now = clockMs()
        val last = recentExceptions[signature]
        if (last != null && now - last < exceptionCooldownMs) {
            return false
        }
        recentExceptions[signature] = now
        sessionExceptionCount++
        return true
    }

    @Synchronized
    fun reset() {
        recentEvents.clear()
        recentExceptions.clear()
        sessionExceptionCount = 0
    }

    companion object {
        const val DEFAULT_EVENT_DEDUP_MS = 1_500L
        const val DEFAULT_EXCEPTION_COOLDOWN_MS = 60_000L
        const val DEFAULT_MAX_EXCEPTIONS_PER_SESSION = 20
    }
}
