package com.thinkingparts.ridesync.feedback

import java.util.concurrent.TimeUnit

data class ReviewThresholds(
    val minDaysSinceFirstLaunch: Int = DEFAULT_MIN_DAYS_SINCE_FIRST_LAUNCH,
    val minSuccessfulComparisons: Int = DEFAULT_MIN_SUCCESSFUL_COMPARISONS,
    val minDistinctSessions: Int = DEFAULT_MIN_DISTINCT_SESSIONS,
    val minSuccessfulBookingHandoffs: Int = DEFAULT_MIN_SUCCESSFUL_BOOKING_HANDOFFS,
    val cooldownDays: Int = DEFAULT_COOLDOWN_DAYS,
    val maxAttemptsPerRollingYear: Int = DEFAULT_MAX_ATTEMPTS_PER_ROLLING_YEAR
) {
    companion object {
        const val DEFAULT_MIN_DAYS_SINCE_FIRST_LAUNCH = 3
        const val DEFAULT_MIN_SUCCESSFUL_COMPARISONS = 5
        const val DEFAULT_MIN_DISTINCT_SESSIONS = 3
        const val DEFAULT_MIN_SUCCESSFUL_BOOKING_HANDOFFS = 1
        const val DEFAULT_COOLDOWN_DAYS = 90
        const val DEFAULT_MAX_ATTEMPTS_PER_ROLLING_YEAR = 3
    }
}

data class ReviewState(
    val firstLaunchTimestampMillis: Long = 0L,
    val successfulComparisonCount: Int = 0,
    val successfulBookingHandoffCount: Int = 0,
    val distinctSessionCount: Int = 0,
    val lastReviewRequestAttemptMillis: Long = 0L,
    val reviewRequestAttemptCount: Int = 0,
    val attemptTimestampsInRollingYearMillis: List<Long> = emptyList(),
    val lastEligibleOpportunityMillis: Long = 0L,
    val deferredEligibleOpportunity: Boolean = false
)

data class ReviewSuppressionContext(
    val isFtueActive: Boolean = false,
    val isScanningActive: Boolean = false,
    val isAccessibilityAutomationRunning: Boolean = false,
    val isBookingHandoffActive: Boolean = false,
    val isPermissionRequestActive: Boolean = false,
    val isErrorRecoveryActive: Boolean = false,
    val isInterstitialAdShowing: Boolean = false,
    val isMapInteracting: Boolean = false,
    val isAppStartupInProgress: Boolean = false
) {
    fun canDisplayAtCurrentMoment(): Boolean =
        !isFtueActive &&
            !isScanningActive &&
            !isAccessibilityAutomationRunning &&
            !isBookingHandoffActive &&
            !isPermissionRequestActive &&
            !isErrorRecoveryActive &&
            !isInterstitialAdShowing &&
            !isMapInteracting &&
            !isAppStartupInProgress
}

enum class ReviewTriggerDecision {
    TRIGGER_NOW,
    DEFER,
    NOT_ELIGIBLE
}

/**
 * Pure-Kotlin smart review eligibility and frequency controller compliant with Google Play policies.
 */
object ReviewPolicy {

    private const val ROLLING_YEAR_DAYS = 365L

    fun meetsEligibilityThresholds(
        state: ReviewState,
        nowMillis: Long,
        thresholds: ReviewThresholds = ReviewThresholds()
    ): Boolean {
        if (state.firstLaunchTimestampMillis <= 0L) return false
        val minAgeMillis = TimeUnit.DAYS.toMillis(thresholds.minDaysSinceFirstLaunch.toLong())
        val elapsedSinceFirstLaunch = nowMillis - state.firstLaunchTimestampMillis
        if (elapsedSinceFirstLaunch < minAgeMillis) return false
        if (state.successfulComparisonCount < thresholds.minSuccessfulComparisons) return false
        if (state.distinctSessionCount < thresholds.minDistinctSessions) return false
        if (state.successfulBookingHandoffCount < thresholds.minSuccessfulBookingHandoffs) return false
        return true
    }

    fun passesFrequencyCap(
        state: ReviewState,
        nowMillis: Long,
        thresholds: ReviewThresholds = ReviewThresholds()
    ): Boolean {
        if (state.lastReviewRequestAttemptMillis > 0L) {
            val cooldownMillis = TimeUnit.DAYS.toMillis(thresholds.cooldownDays.toLong())
            if (nowMillis - state.lastReviewRequestAttemptMillis < cooldownMillis) {
                return false
            }
        }
        val rollingCutoff = nowMillis - TimeUnit.DAYS.toMillis(ROLLING_YEAR_DAYS)
        val recentAttempts = state.attemptTimestampsInRollingYearMillis.count { it >= rollingCutoff }
        return recentAttempts < thresholds.maxAttemptsPerRollingYear
    }

    fun pruneRollingYearAttempts(
        timestampsMillis: List<Long>,
        nowMillis: Long
    ): List<Long> {
        val cutoff = nowMillis - TimeUnit.DAYS.toMillis(ROLLING_YEAR_DAYS)
        return timestampsMillis.filter { it >= cutoff }
    }

    fun evaluateTrigger(
        state: ReviewState,
        suppressionContext: ReviewSuppressionContext,
        nowMillis: Long,
        thresholds: ReviewThresholds = ReviewThresholds()
    ): ReviewTriggerDecision {
        if (!meetsEligibilityThresholds(state, nowMillis, thresholds)) {
            return ReviewTriggerDecision.NOT_ELIGIBLE
        }
        if (!passesFrequencyCap(state, nowMillis, thresholds)) {
            return ReviewTriggerDecision.NOT_ELIGIBLE
        }
        return if (suppressionContext.canDisplayAtCurrentMoment()) {
            ReviewTriggerDecision.TRIGGER_NOW
        } else {
            ReviewTriggerDecision.DEFER
        }
    }
}
