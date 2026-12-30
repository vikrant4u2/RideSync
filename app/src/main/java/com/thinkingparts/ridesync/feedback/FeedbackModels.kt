package com.thinkingparts.ridesync.feedback

import androidx.annotation.StringRes
import com.thinkingparts.ridesync.R
import com.thinkingparts.ridesync.maps.MapsErrorClassifier
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class FeedbackCategory(@StringRes val labelResId: Int) {
    FARE_ACCURACY(R.string.feedback_cat_fare_accuracy),
    SLOW_COMPARISON(R.string.feedback_cat_slow_comparison),
    PROVIDER_INTEGRATION(R.string.feedback_cat_provider_integration),
    LOCATION_OR_MAP(R.string.feedback_cat_location_map),
    ACCESSIBILITY_AUTOMATION(R.string.feedback_cat_accessibility),
    APP_CRASH(R.string.feedback_cat_crash),
    UI_ISSUE(R.string.feedback_cat_ui),
    LANGUAGE_TRANSLATION(R.string.feedback_cat_language),
    FEATURE_SUGGESTION(R.string.feedback_cat_feature),
    ADVERTISING(R.string.feedback_cat_advertising),
    OTHER(R.string.feedback_cat_other)
}

enum class FeedbackEntryMode {
    SEND_FEEDBACK,
    REPORT_PROBLEM,
    SUGGEST_FEATURE
}

/**
 * Strictly non-sensitive diagnostic summary shown to the user before drafting feedback.
 */
data class FeedbackDiagnostics(
    val providerName: String? = null,
    val errorCategory: String? = null,
    val appVersion: String,
    val androidVersion: String,
    val deviceManufacturerAndModel: String,
    val languageTag: String,
    val scanDurationMillis: Long? = null,
    val attemptedProviders: Int? = null,
    val successfulProviders: Int? = null
) {
    fun hasContextualScanOrErrorDetails(): Boolean =
        !errorCategory.isNullOrBlank() ||
            !providerName.isNullOrBlank() ||
            scanDurationMillis != null ||
            attemptedProviders != null
}

sealed interface FeedbackValidationResult {
    data object Valid : FeedbackValidationResult
    data class Invalid(
        val missingCategory: Boolean = false,
        val invalidDescription: Boolean = false,
        val invalidEmail: Boolean = false
    ) : FeedbackValidationResult
}

object FeedbackFormValidator {
    private const val MIN_DESCRIPTION_LENGTH = 10
    private val EMAIL_REGEX = Regex("""^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}$""")

    fun validate(
        category: FeedbackCategory?,
        description: String,
        contactEmail: String?
    ): FeedbackValidationResult {
        val missingCat = category == null
        val badDesc = description.trim().length < MIN_DESCRIPTION_LENGTH
        val trimmedEmail = contactEmail?.trim().orEmpty()
        val badEmail = trimmedEmail.isNotEmpty() && !EMAIL_REGEX.matches(trimmedEmail)

        return if (missingCat || badDesc || badEmail) {
            FeedbackValidationResult.Invalid(
                missingCategory = missingCat,
                invalidDescription = badDesc,
                invalidEmail = badEmail
            )
        } else {
            FeedbackValidationResult.Valid
        }
    }
}

object FeedbackEmailBuilder {

    const val SUPPORT_EMAIL = "support@thinkingparts.com"

    fun buildSubject(categoryLabel: String): String =
        "[RideSync Feedback] - $categoryLabel"

    fun buildSupportSubject(): String = "[RideSync Support]"

    fun buildBody(
        categoryLabel: String,
        description: String,
        selectedProviderName: String?,
        contactEmail: String?,
        diagnostics: FeedbackDiagnostics,
        includeDeviceDiagnostics: Boolean
    ): String {
        val cleanDescription = MapsErrorClassifier.redactSensitive(description.trim())
        return buildString {
            appendLine("Feedback Category: $categoryLabel")
            if (!selectedProviderName.isNullOrBlank()) {
                appendLine("Ride Provider: $selectedProviderName")
            }
            if (!contactEmail.isNullOrBlank()) {
                appendLine("Reply Email: ${contactEmail.trim()}")
            }
            appendLine()
            appendLine("Description:")
            appendLine(cleanDescription)
            appendLine()
            appendLine("--- App & Diagnostic Info ---")
            appendLine("App Version: ${diagnostics.appVersion}")
            appendLine("Language: ${diagnostics.languageTag}")
            if (!diagnostics.errorCategory.isNullOrBlank()) {
                appendLine("Issue Category: ${diagnostics.errorCategory}")
            }
            if (diagnostics.scanDurationMillis != null) {
                appendLine("Scan Duration: ${diagnostics.scanDurationMillis} ms")
            }
            if (diagnostics.attemptedProviders != null) {
                appendLine("Attempted Providers: ${diagnostics.attemptedProviders}")
            }
            if (diagnostics.successfulProviders != null) {
                appendLine("Successful Providers: ${diagnostics.successfulProviders}")
            }
            if (includeDeviceDiagnostics) {
                appendLine("Android Version: ${diagnostics.androidVersion}")
                appendLine("Device: ${diagnostics.deviceManufacturerAndModel}")
            }
        }.trim()
    }

    fun buildMailtoUriString(
        emailAddress: String = SUPPORT_EMAIL,
        subject: String,
        body: String
    ): String {
        val encSubject = encodeMailtoComponent(subject)
        val encBody = encodeMailtoComponent(body)
        return "mailto:$emailAddress?subject=$encSubject&body=$encBody"
    }

    private fun encodeMailtoComponent(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
}
