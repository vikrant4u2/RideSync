package com.thinkingparts.ridesync.onboarding

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FtuePolicyTest {

    @Test
    fun `shows FTUE only for fresh install and skips automatic FTUE on upgrade`() {
        val fresh = FtuePolicy.resolveLaunchEligibility(
            state = FtueState(),
            hasExistingUserData = false,
            firstInstallTimeMillis = 1_000L,
            lastUpdateTimeMillis = 1_000L
        )
        assertEquals(FtueLaunchDecision.SHOW_FTUE, fresh)

        val existingUserUpgrade = FtuePolicy.resolveLaunchEligibility(
            state = FtueState(),
            hasExistingUserData = true,
            firstInstallTimeMillis = 1_000L,
            lastUpdateTimeMillis = 1_000L
        )
        assertEquals(FtueLaunchDecision.SKIP_UPGRADE, existingUserUpgrade)

        val packageUpdatedUpgrade = FtuePolicy.resolveLaunchEligibility(
            state = FtueState(),
            hasExistingUserData = false,
            firstInstallTimeMillis = 1_000L,
            lastUpdateTimeMillis = 2_000L
        )
        assertEquals(FtueLaunchDecision.SKIP_UPGRADE, packageUpdatedUpgrade)
    }

    @Test
    fun `resumes incomplete onboarding from exact interrupted step even on upgrade timestamp`() {
        val incomplete = FtueState(
            onboardingStarted = true,
            onboardingDismissed = false,
            welcomeCompleted = true,
            compareIntroCompleted = true,
            providerDiscoveryCompleted = false
        )

        assertEquals(
            FtueLaunchDecision.SHOW_FTUE,
            FtuePolicy.resolveLaunchEligibility(
                state = incomplete,
                hasExistingUserData = true,
                firstInstallTimeMillis = 1_000L,
                lastUpdateTimeMillis = 2_000L
            )
        )
        assertEquals(FtueStep.CONNECT_APPS, FtuePolicy.nextResumeStep(incomplete))
    }

    @Test
    fun `denied location and declined accessibility do not block progression`() {
        val state = FtueState(
            onboardingStarted = true,
            welcomeCompleted = true,
            compareIntroCompleted = true,
            providerDiscoveryCompleted = true,
            locationPermissionStatus = FtuePermissionStatus.DENIED,
            accessibilityDisclosureStatus = FtueConsentStatus.DECLINED,
            accessibilityServiceEnabled = false
        )

        assertEquals(FtueStep.FIRST_COMPARISON, FtuePolicy.nextResumeStep(state, liveAccessibilityEnabled = false))
    }

    @Test
    fun `returning before enabling accepted accessibility resumes accessibility screen until enabled`() {
        val awaitingSettings = FtueState(
            onboardingStarted = true,
            welcomeCompleted = true,
            compareIntroCompleted = true,
            providerDiscoveryCompleted = true,
            locationPermissionStatus = FtuePermissionStatus.GRANTED_PRECISE,
            accessibilityDisclosureStatus = FtueConsentStatus.ACCEPTED,
            accessibilityServiceEnabled = false
        )

        assertEquals(
            FtueStep.ENABLE_ACCESSIBILITY,
            FtuePolicy.nextResumeStep(awaitingSettings, liveAccessibilityEnabled = false)
        )
        assertEquals(
            FtueStep.FIRST_COMPARISON,
            FtuePolicy.nextResumeStep(awaitingSettings, liveAccessibilityEnabled = true)
        )
    }

    @Test
    fun `contextual tour skips already completed actions unless replaying manually`() {
        val context = FtueTourContext(
            hasPickup = true,
            hasDropoff = true,
            hasMultipleCategoriesOrChanged = false,
            hasSavedPlaces = false,
            hasLiveQuotes = false
        )

        val smartSteps = FtuePolicy.buildTourSteps(context, isReplay = false)
        assertFalse(FtueTourStepId.PICKUP in smartSteps)
        assertFalse(FtueTourStepId.DROPOFF in smartSteps)
        assertFalse(FtueTourStepId.SAVED_PLACES in smartSteps)
        assertTrue(FtueTourStepId.SCAN_ALL in smartSteps)

        val replaySteps = FtuePolicy.buildTourSteps(context, isReplay = true)
        assertEquals(FtueTourStepId.entries, replaySteps)
    }

    @Test
    fun `suppresses interstitial ads and auto-confirm during onboarding and first comparison`() {
        val duringFirstScan = FtueState(onboardingDismissed = true, firstComparisonCompleted = false)
        assertTrue(FtuePolicy.shouldBlockInterstitialAd(duringFirstScan))
        assertFalse(FtuePolicy.canUseAutoConfirmBooking(duringFirstScan))

        val completed = FtueState(onboardingDismissed = true, firstComparisonCompleted = true)
        assertFalse(FtuePolicy.shouldBlockInterstitialAd(completed))
        assertTrue(FtuePolicy.canUseAutoConfirmBooking(completed))
    }
}
