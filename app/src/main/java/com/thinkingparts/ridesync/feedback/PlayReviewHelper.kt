package com.thinkingparts.ridesync.feedback

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import com.google.android.play.core.review.ReviewManagerFactory
import com.google.android.play.core.ktx.launchReview
import com.google.android.play.core.ktx.requestReview
import com.thinkingparts.ridesync.telemetry.AppTelemetry

/**
 * Integrates Google Play's native In-App Review flow and official Play Store listing links
 * without assuming display/rating outcomes or crashing on non-Play distributions.
 */
object PlayReviewHelper {

    private const val PACKAGE_ID = "com.thinkingparts.ridesync"
    private const val PLAY_STORE_PACKAGE = "com.android.vending"
    private const val MARKET_URI = "market://details?id=$PACKAGE_ID"
    private const val WEB_LISTING_URI = "https://play.google.com/store/apps/details?id=$PACKAGE_ID"
    const val PRIVACY_POLICY_URL = "https://vikrant4u2.github.io/RideSync/privacy-policy.html"

    /**
     * Triggers the official Google Play In-App Review flow. Never assumes the dialog was shown
     * or a rating was submitted, and handles non-Play-Store or quota failures silently.
     */
    suspend fun launchNativeInAppReview(
        activity: Activity,
        onAttemptInitiated: () -> Unit
    ) {
        if (activity.isFinishing || activity.isDestroyed) return
        try {
            AppTelemetry.trackRatingPromptRequested()
            val manager = ReviewManagerFactory.create(activity.applicationContext)
            val reviewInfo = manager.requestReview()
            if (activity.isFinishing || activity.isDestroyed) return
            onAttemptInitiated()
            manager.launchReview(activity, reviewInfo)
            AppTelemetry.trackRatingPromptShown()
        } catch (t: Throwable) {
            AppTelemetry.trackRatingPromptFailed(t.javaClass.simpleName)
            Log.w("RideSyncReview", "In-App Review unavailable or suppressed", t)
        }
    }

    /**
     * Opens the official Google Play listing for user-initiated "Rate RideSync" actions.
     * Falls back to browser if Play Store is missing and returns false cleanly if neither works.
     */
    fun openPlayStoreListing(context: Context): Boolean {
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse(MARKET_URI)).apply {
            setPackage(PLAY_STORE_PACKAGE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            if (marketIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(marketIntent)
                return true
            }
        } catch (_: ActivityNotFoundException) {
            // Fall through to generic market/web intent.
        } catch (_: Throwable) {
            // Fall through safely.
        }

        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(WEB_LISTING_URI)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            if (webIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(webIntent)
                true
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }
}
