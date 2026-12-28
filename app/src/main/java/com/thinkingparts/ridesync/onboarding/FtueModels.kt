package com.thinkingparts.ridesync.onboarding

enum class FtueStep {
    WELCOME,
    COMPARE_AND_SAVE,
    CONNECT_APPS,
    ENABLE_LOCATION,
    ENABLE_ACCESSIBILITY,
    FIRST_COMPARISON
}

enum class FtuePermissionStatus {
    NOT_ASKED,
    GRANTED_PRECISE,
    GRANTED_APPROXIMATE,
    DENIED,
    MANUAL_ENTRY
}

enum class FtueConsentStatus {
    NOT_ASKED,
    ACCEPTED,
    DECLINED
}

enum class FtueTourStatus {
    NOT_STARTED,
    IN_PROGRESS,
    COMPLETED,
    SKIPPED
}

enum class FtueTourStepId {
    PICKUP,
    DROPOFF,
    CATEGORY,
    PROVIDERS,
    SCAN_ALL,
    RESULTS_AND_CHEAPEST,
    SAVED_PLACES
}

data class FtueState(
    val onboardingStarted: Boolean = false,
    val onboardingDismissed: Boolean = false,
    val languageSelected: Boolean = false,
    val welcomeCompleted: Boolean = false,
    val compareIntroCompleted: Boolean = false,
    val providerDiscoveryCompleted: Boolean = false,
    val locationPermissionStatus: FtuePermissionStatus = FtuePermissionStatus.NOT_ASKED,
    val accessibilityDisclosureStatus: FtueConsentStatus = FtueConsentStatus.NOT_ASKED,
    val accessibilityServiceEnabled: Boolean = false,
    val productTourStatus: FtueTourStatus = FtueTourStatus.NOT_STARTED,
    val firstComparisonCompleted: Boolean = false
)

enum class FtueLaunchDecision {
    SHOW_FTUE,
    SKIP_UPGRADE,
    ALREADY_DONE
}

data class FtueTourContext(
    val hasPickup: Boolean,
    val hasDropoff: Boolean,
    val hasMultipleCategoriesOrChanged: Boolean,
    val hasSavedPlaces: Boolean,
    val hasLiveQuotes: Boolean
)

/**
 * Pure-Kotlin state machine governing FTUE eligibility, step resumption, and contextual tour filtering.
 */
object FtuePolicy {

    fun resolveLaunchEligibility(
        state: FtueState,
        hasExistingUserData: Boolean,
        firstInstallTimeMillis: Long,
        lastUpdateTimeMillis: Long
    ): FtueLaunchDecision {
        if (state.onboardingDismissed) {
            return FtueLaunchDecision.ALREADY_DONE
        }
        if (state.onboardingStarted) {
            return FtueLaunchDecision.SHOW_FTUE
        }
        val isUpgradeByTimestamps =
            firstInstallTimeMillis > 0L && lastUpdateTimeMillis > firstInstallTimeMillis
        if (hasExistingUserData || isUpgradeByTimestamps) {
            return FtueLaunchDecision.SKIP_UPGRADE
        }
        return FtueLaunchDecision.SHOW_FTUE
    }

    fun nextResumeStep(
        state: FtueState,
        liveAccessibilityEnabled: Boolean = state.accessibilityServiceEnabled
    ): FtueStep = when {
        !state.welcomeCompleted -> FtueStep.WELCOME
        !state.compareIntroCompleted -> FtueStep.COMPARE_AND_SAVE
        !state.providerDiscoveryCompleted -> FtueStep.CONNECT_APPS
        state.locationPermissionStatus == FtuePermissionStatus.NOT_ASKED -> FtueStep.ENABLE_LOCATION
        !liveAccessibilityEnabled &&
            state.accessibilityDisclosureStatus != FtueConsentStatus.DECLINED &&
            state.accessibilityDisclosureStatus != FtueConsentStatus.ACCEPTED -> FtueStep.ENABLE_ACCESSIBILITY
        !liveAccessibilityEnabled &&
            state.accessibilityDisclosureStatus == FtueConsentStatus.ACCEPTED -> FtueStep.ENABLE_ACCESSIBILITY
        else -> FtueStep.FIRST_COMPARISON
    }

    fun buildTourSteps(
        context: FtueTourContext,
        isReplay: Boolean
    ): List<FtueTourStepId> {
        if (isReplay) {
            return FtueTourStepId.entries
        }
        return FtueTourStepId.entries.filter { step ->
            when (step) {
                FtueTourStepId.PICKUP -> !context.hasPickup
                FtueTourStepId.DROPOFF -> !context.hasDropoff
                FtueTourStepId.CATEGORY -> !context.hasMultipleCategoriesOrChanged
                FtueTourStepId.PROVIDERS -> true
                FtueTourStepId.SCAN_ALL -> true
                FtueTourStepId.RESULTS_AND_CHEAPEST -> true
                FtueTourStepId.SAVED_PLACES -> context.hasSavedPlaces
            }
        }
    }

    fun shouldBlockInterstitialAd(state: FtueState): Boolean =
        !state.firstComparisonCompleted || !state.onboardingDismissed

    fun canUseAutoConfirmBooking(state: FtueState): Boolean =
        state.onboardingDismissed && state.firstComparisonCompleted

    fun recommendProviderStatus(installedCount: Int): Int = when {
        installedCount <= 0 -> 0
        installedCount == 1 -> 1
        else -> 2
    }
}
