package com.thinkingparts.ridesync.feedback

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class FeedbackAndReviewTest {

    @Test
    fun `review eligibility requires age comparisons sessions and booking handoff`() {
        val dayMs = TimeUnit.DAYS.toMillis(1)
        val start = 1_000_000_000L
        val clearContext = ReviewSuppressionContext()

        val tooYoung = ReviewState(
            firstLaunchTimestampMillis = start,
            successfulComparisonCount = 10,
            successfulBookingHandoffCount = 2,
            distinctSessionCount = 5
        )
        assertEquals(
            ReviewTriggerDecision.NOT_ELIGIBLE,
            ReviewPolicy.evaluateTrigger(tooYoung, clearContext, start + 2 * dayMs)
        )

        val missingBooking = tooYoung.copy(successfulBookingHandoffCount = 0)
        assertEquals(
            ReviewTriggerDecision.NOT_ELIGIBLE,
            ReviewPolicy.evaluateTrigger(missingBooking, clearContext, start + 4 * dayMs)
        )

        val eligible = tooYoung
        assertEquals(
            ReviewTriggerDecision.TRIGGER_NOW,
            ReviewPolicy.evaluateTrigger(eligible, clearContext, start + 3 * dayMs)
        )
    }

    @Test
    fun `review triggers defer during critical flows and obey cooldown plus rolling year cap`() {
        val dayMs = TimeUnit.DAYS.toMillis(1)
        val start = 1_000_000_000L
        val now = start + 100 * dayMs
        val eligible = ReviewState(
            firstLaunchTimestampMillis = start,
            successfulComparisonCount = 6,
            successfulBookingHandoffCount = 1,
            distinctSessionCount = 4
        )

        assertEquals(
            ReviewTriggerDecision.DEFER,
            ReviewPolicy.evaluateTrigger(eligible, ReviewSuppressionContext(isScanningActive = true), now)
        )
        assertEquals(
            ReviewTriggerDecision.DEFER,
            ReviewPolicy.evaluateTrigger(eligible, ReviewSuppressionContext(isAccessibilityAutomationRunning = true), now)
        )
        assertEquals(
            ReviewTriggerDecision.DEFER,
            ReviewPolicy.evaluateTrigger(eligible, ReviewSuppressionContext(isFtueActive = true), now)
        )
        assertEquals(
            ReviewTriggerDecision.DEFER,
            ReviewPolicy.evaluateTrigger(eligible, ReviewSuppressionContext(isErrorRecoveryActive = true), now)
        )
        assertEquals(
            ReviewTriggerDecision.DEFER,
            ReviewPolicy.evaluateTrigger(eligible, ReviewSuppressionContext(isInterstitialAdShowing = true), now)
        )

        // 90-day cooldown active
        val inCooldown = eligible.copy(
            lastReviewRequestAttemptMillis = now - 45 * dayMs,
            attemptTimestampsInRollingYearMillis = listOf(now - 45 * dayMs)
        )
        assertEquals(
            ReviewTriggerDecision.NOT_ELIGIBLE,
            ReviewPolicy.evaluateTrigger(inCooldown, ReviewSuppressionContext(), now)
        )

        // Cooldown expired, 3 attempts in rolling year already reached
        val capped = eligible.copy(
            lastReviewRequestAttemptMillis = now - 95 * dayMs,
            attemptTimestampsInRollingYearMillis = listOf(now - 300 * dayMs, now - 200 * dayMs, now - 95 * dayMs)
        )
        assertEquals(
            ReviewTriggerDecision.NOT_ELIGIBLE,
            ReviewPolicy.evaluateTrigger(capped, ReviewSuppressionContext(), now)
        )

        // Oldest attempt fell out of rolling 365-day window -> eligible again
        val unblocked = capped.copy(
            attemptTimestampsInRollingYearMillis = listOf(now - 370 * dayMs, now - 200 * dayMs, now - 95 * dayMs)
        )
        assertEquals(
            ReviewTriggerDecision.TRIGGER_NOW,
            ReviewPolicy.evaluateTrigger(unblocked, ReviewSuppressionContext(), now)
        )
    }

    @Test
    fun `feedback validator enforces required category description and valid optional email`() {
        val invalid = FeedbackFormValidator.validate(null, "short", "bad-email") as FeedbackValidationResult.Invalid
        assertTrue(invalid.missingCategory)
        assertTrue(invalid.invalidDescription)
        assertTrue(invalid.invalidEmail)

        val validWithoutEmail = FeedbackFormValidator.validate(
            FeedbackCategory.FARE_ACCURACY,
            "Uber fare estimate differed significantly from app.",
            ""
        )
        assertEquals(FeedbackValidationResult.Valid, validWithoutEmail)
    }

    @Test
    fun `feedback email builder formats subject redacts keys and respects device info opt-in`() {
        val subject = FeedbackEmailBuilder.buildSubject("Fare accuracy")
        assertEquals("[RideSync Feedback] - Fare accuracy", subject)

        val diagnostics = FeedbackDiagnostics(
            providerName = "Ola",
            errorCategory = "PROVIDER_SCAN_PARTIAL",
            appVersion = "1.4.1 (10)",
            androidVersion = "Android 16 (API 36)",
            deviceManufacturerAndModel = "OnePlus CPH2573",
            languageTag = "en",
            scanDurationMillis = 4200L,
            attemptedProviders = 3,
            successfulProviders = 2
        )

        val withoutConsent = FeedbackEmailBuilder.buildBody(
            categoryLabel = "Fare accuracy",
            description = "Sample issue with key AIzaSyD1234567890ABCDEFG",
            selectedProviderName = "Ola",
            contactEmail = null,
            diagnostics = diagnostics,
            includeDeviceDiagnostics = false
        )
        assertFalse(withoutConsent.contains("AIzaSy"))
        assertTrue(withoutConsent.contains("[REDACTED_KEY]"))
        assertFalse(withoutConsent.contains("OnePlus CPH2573"))
        assertTrue(withoutConsent.contains("Scan Duration: 4200 ms"))
        assertTrue(withoutConsent.contains("Attempted Providers: 3"))

        val withConsent = FeedbackEmailBuilder.buildBody(
            categoryLabel = "Fare accuracy",
            description = "Prices were stale during rush hour.",
            selectedProviderName = "Ola",
            contactEmail = "user@example.com",
            diagnostics = diagnostics,
            includeDeviceDiagnostics = true
        )
        assertTrue(withConsent.contains("OnePlus CPH2573"))
        assertTrue(withConsent.contains("Android 16 (API 36)"))
        assertTrue(withConsent.contains("Reply Email: user@example.com"))

        val mailto = FeedbackEmailBuilder.buildMailtoUriString(subject = subject, body = "Line 1\nLine 2")
        assertTrue(mailto.startsWith("mailto:support@thinkingparts.com?subject=%5BRideSync%20Feedback%5D"))
        assertFalse(mailto.contains("+"))
    }
}
