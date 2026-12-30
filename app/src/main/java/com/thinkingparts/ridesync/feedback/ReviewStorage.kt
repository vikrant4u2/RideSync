package com.thinkingparts.ridesync.feedback

import android.content.Context

/**
 * Persists In-App Review eligibility counters and frequency timestamps inside shared preferences
 * across restarts, language changes, and upgrades.
 */
class ReviewStorage(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadState(): ReviewState {
        val rawList = prefs.getString(KEY_ATTEMPT_TIMESTAMPS, "").orEmpty()
        val parsedTimestamps = rawList
            .split(",")
            .mapNotNull { it.trim().toLongOrNull() }
        return ReviewState(
            firstLaunchTimestampMillis = prefs.getLong(KEY_FIRST_LAUNCH_MILLIS, 0L),
            successfulComparisonCount = prefs.getInt(KEY_SUCCESSFUL_COMPARISONS, 0),
            successfulBookingHandoffCount = prefs.getInt(KEY_SUCCESSFUL_BOOKINGS, 0),
            distinctSessionCount = prefs.getInt(KEY_DISTINCT_SESSIONS, 0),
            lastReviewRequestAttemptMillis = prefs.getLong(KEY_LAST_REVIEW_ATTEMPT_MILLIS, 0L),
            reviewRequestAttemptCount = prefs.getInt(KEY_REVIEW_ATTEMPT_COUNT, 0),
            attemptTimestampsInRollingYearMillis = parsedTimestamps,
            lastEligibleOpportunityMillis = prefs.getLong(KEY_LAST_ELIGIBLE_OPPORTUNITY_MILLIS, 0L),
            deferredEligibleOpportunity = prefs.getBoolean(KEY_DEFERRED_OPPORTUNITY, false)
        )
    }

    fun recordSessionStart(nowMillis: Long = System.currentTimeMillis()): ReviewState {
        val current = loadState()
        val firstLaunch = if (current.firstLaunchTimestampMillis <= 0L) {
            nowMillis
        } else {
            current.firstLaunchTimestampMillis
        }
        val nextSessions = current.distinctSessionCount + 1
        prefs.edit()
            .putLong(KEY_FIRST_LAUNCH_MILLIS, firstLaunch)
            .putInt(KEY_DISTINCT_SESSIONS, nextSessions)
            .apply()
        return loadState()
    }

    fun recordSuccessfulComparison(): ReviewState {
        val current = loadState()
        prefs.edit()
            .putInt(KEY_SUCCESSFUL_COMPARISONS, current.successfulComparisonCount + 1)
            .apply()
        return loadState()
    }

    fun recordSuccessfulBookingHandoff(): ReviewState {
        val current = loadState()
        prefs.edit()
            .putInt(KEY_SUCCESSFUL_BOOKINGS, current.successfulBookingHandoffCount + 1)
            .apply()
        return loadState()
    }

    fun markEligibleOpportunityDeferred(nowMillis: Long = System.currentTimeMillis()): ReviewState {
        prefs.edit()
            .putLong(KEY_LAST_ELIGIBLE_OPPORTUNITY_MILLIS, nowMillis)
            .putBoolean(KEY_DEFERRED_OPPORTUNITY, true)
            .apply()
        return loadState()
    }

    fun recordReviewRequestAttempt(nowMillis: Long = System.currentTimeMillis()): ReviewState {
        val current = loadState()
        val pruned = ReviewPolicy.pruneRollingYearAttempts(
            current.attemptTimestampsInRollingYearMillis + nowMillis,
            nowMillis
        )
        prefs.edit()
            .putLong(KEY_LAST_REVIEW_ATTEMPT_MILLIS, nowMillis)
            .putInt(KEY_REVIEW_ATTEMPT_COUNT, current.reviewRequestAttemptCount + 1)
            .putString(KEY_ATTEMPT_TIMESTAMPS, pruned.joinToString(","))
            .putLong(KEY_LAST_ELIGIBLE_OPPORTUNITY_MILLIS, nowMillis)
            .putBoolean(KEY_DEFERRED_OPPORTUNITY, false)
            .apply()
        return loadState()
    }

    companion object {
        private const val PREFS_NAME = "ridesync_locations"
        private const val KEY_FIRST_LAUNCH_MILLIS = "review_first_launch_millis"
        private const val KEY_SUCCESSFUL_COMPARISONS = "review_successful_comparisons"
        private const val KEY_SUCCESSFUL_BOOKINGS = "review_successful_bookings"
        private const val KEY_DISTINCT_SESSIONS = "review_distinct_sessions"
        private const val KEY_LAST_REVIEW_ATTEMPT_MILLIS = "review_last_attempt_millis"
        private const val KEY_REVIEW_ATTEMPT_COUNT = "review_attempt_count"
        private const val KEY_ATTEMPT_TIMESTAMPS = "review_attempt_timestamps"
        private const val KEY_LAST_ELIGIBLE_OPPORTUNITY_MILLIS = "review_last_eligible_opportunity_millis"
        private const val KEY_DEFERRED_OPPORTUNITY = "review_deferred_opportunity"
    }
}
