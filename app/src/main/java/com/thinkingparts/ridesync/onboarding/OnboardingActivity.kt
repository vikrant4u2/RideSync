package com.thinkingparts.ridesync.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.location.LocationManager
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.thinkingparts.ridesync.R
import com.thinkingparts.ridesync.RideSyncApp
import com.thinkingparts.ridesync.databinding.ActivityOnboardingBinding
import com.thinkingparts.ridesync.databinding.ItemAppearanceOptionBinding
import com.thinkingparts.ridesync.databinding.ItemFtueProviderStatusBinding
import com.thinkingparts.ridesync.launcher.ProviderAppLauncher
import com.thinkingparts.ridesync.location.AppLanguageCatalog
import com.thinkingparts.ridesync.location.LocationStorage
import com.thinkingparts.ridesync.model.RideProvider
import com.thinkingparts.ridesync.privacy.ConsentPurposeId
import com.thinkingparts.ridesync.privacy.ConsentRecordStorage
import com.thinkingparts.ridesync.privacy.ConsentSource
import com.thinkingparts.ridesync.privacy.ConsentStatus
import com.thinkingparts.ridesync.telemetry.AppTelemetry
import com.thinkingparts.ridesync.ui.AccessibilityGuideActivity
import com.thinkingparts.ridesync.ui.MainViewModel

/**
 * 5-step First-Time User Experience covering language selection, value proposition,
 * ride-app discovery, foreground location consent, and Play-compliant Accessibility disclosure.
 */
class OnboardingActivity : AppCompatActivity() {

    private lateinit var binding: ActivityOnboardingBinding
    private lateinit var ftueStorage: FtueStorage
    private lateinit var locationStorage: LocationStorage
    private lateinit var appLauncher: ProviderAppLauncher

    private var currentStepIndex = 0

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val fineGranted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        when {
            fineGranted -> {
                AppTelemetry.trackPermissionGranted("location_precise")
                ftueStorage.setLocationPermissionStatus(FtuePermissionStatus.GRANTED_PRECISE)
                ConsentRecordStorage(this).recordDecision(
                    purposeId = ConsentPurposeId.LOCATION_SERVICES,
                    status = ConsentStatus.GRANTED,
                    source = ConsentSource.ONBOARDING
                )
                promptDeviceGpsAndAdvanceIfReady()
            }
            coarseGranted -> {
                AppTelemetry.trackPermissionGranted("location_approximate")
                ftueStorage.setLocationPermissionStatus(FtuePermissionStatus.GRANTED_APPROXIMATE)
                ConsentRecordStorage(this).recordDecision(
                    purposeId = ConsentPurposeId.LOCATION_SERVICES,
                    status = ConsentStatus.GRANTED,
                    source = ConsentSource.ONBOARDING
                )
                promptDeviceGpsAndAdvanceIfReady()
            }
            else -> {
                AppTelemetry.trackPermissionDenied("location")
                ftueStorage.setLocationPermissionStatus(FtuePermissionStatus.DENIED)
                ConsentRecordStorage(this).recordDecision(
                    purposeId = ConsentPurposeId.LOCATION_SERVICES,
                    status = ConsentStatus.DECLINED,
                    source = ConsentSource.ONBOARDING
                )
                refreshLocationStepUi()
            }
        }
    }

    private val locationSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        refreshLocationStepUi()
        if (result.resultCode == RESULT_OK || isDeviceLocationEnabled()) {
            goToStep(STEP_ACCESSIBILITY)
        }
    }

    private val accessibilityGuideLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        refreshAccessibilityStepUi()
        if (MainViewModel.isAccessibilityServiceEnabled(this)) {
            AppTelemetry.trackPermissionGranted("accessibility")
            ftueStorage.setAccessibilityServiceEnabled(true)
            completeOnboardingFlow()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityOnboardingBinding.inflate(layoutInflater)
        setContentView(binding.root)

        ftueStorage = FtueStorage(this)
        locationStorage = LocationStorage(this)
        appLauncher = ProviderAppLauncher(this)

        applyInsets()
        setupControls()
        renderLanguageCards()
        renderCompareProviderPills()

        val restoredStep = savedInstanceState?.getInt(KEY_STEP_INDEX, -1) ?: -1
        val isReplay = intent.getBooleanExtra(EXTRA_REPLAY, false)
        if (savedInstanceState == null) {
            AppTelemetry.trackOnboardingStarted(isReplay)
        }
        val startStep = when {
            restoredStep in 0..MAX_STEP_INDEX -> restoredStep
            isReplay -> STEP_WELCOME
            else -> mapStepToIndex(
                FtuePolicy.nextResumeStep(
                    ftueStorage.loadState(),
                    MainViewModel.isAccessibilityServiceEnabled(this)
                )
            )
        }
        showStep(startStep)
        animateWelcomeHero()
    }

    override fun onResume() {
        super.onResume()
        refreshInstalledProviders()
        refreshLocationStepUi()
        refreshAccessibilityStepUi()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(KEY_STEP_INDEX, currentStepIndex)
    }

    private fun applyInsets() {
        val density = resources.displayMetrics.density
        ViewCompat.setOnApplyWindowInsetsListener(binding.onboardingRoot) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(
                left = bars.left,
                top = bars.top,
                right = bars.right,
                bottom = bars.bottom + (8 * density).toInt()
            )
            insets
        }
    }

    private fun setupControls() {
        binding.btnOnboardingBack.setOnClickListener { handleStepBack() }
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (currentStepIndex > STEP_WELCOME) {
                        handleStepBack()
                    } else {
                        setResult(RESULT_CANCELED)
                        finish()
                    }
                }
            }
        )

        // Screen 1
        binding.btnGetStarted.setOnClickListener {
            ftueStorage.markWelcomeCompleted()
            goToStep(STEP_COMPARE)
        }

        // Screen 2
        binding.btnContinueCompare.setOnClickListener {
            ftueStorage.markCompareIntroCompleted()
            goToStep(STEP_CONNECT)
        }

        // Screen 3
        binding.btnContinueConnect.setOnClickListener {
            ftueStorage.markProviderDiscoveryCompleted()
            goToStep(STEP_LOCATION)
        }

        // Screen 4
        binding.btnEnableLocationFtue.setOnClickListener {
            handleEnableLocationClick()
        }
        binding.btnEnterManuallyLocation.setOnClickListener {
            val current = ftueStorage.loadState().locationPermissionStatus
            if (current == FtuePermissionStatus.NOT_ASKED) {
                ftueStorage.setLocationPermissionStatus(FtuePermissionStatus.MANUAL_ENTRY)
            }
            goToStep(STEP_ACCESSIBILITY)
        }

        // Screen 5
        binding.btnConsentAccessibility.setOnClickListener {
            if (MainViewModel.isAccessibilityServiceEnabled(this)) {
                ftueStorage.setAccessibilityServiceEnabled(true)
                completeOnboardingFlow()
            } else {
                AppTelemetry.trackPermissionRequested("accessibility")
                ftueStorage.setAccessibilityDisclosureStatus(FtueConsentStatus.ACCEPTED)
                ConsentRecordStorage(this).recordDecision(
                    purposeId = ConsentPurposeId.RIDE_PROVIDER_INTEGRATION,
                    status = ConsentStatus.GRANTED,
                    source = ConsentSource.ONBOARDING
                )
                accessibilityGuideLauncher.launch(Intent(this, AccessibilityGuideActivity::class.java))
            }
        }
        binding.btnSkipAccessibility.setOnClickListener {
            AppTelemetry.trackPermissionDenied("accessibility")
            AppTelemetry.trackOnboardingSkipped("accessibility")
            ftueStorage.setAccessibilityDisclosureStatus(FtueConsentStatus.DECLINED)
            ConsentRecordStorage(this).recordDecision(
                purposeId = ConsentPurposeId.RIDE_PROVIDER_INTEGRATION,
                status = ConsentStatus.DECLINED,
                source = ConsentSource.ONBOARDING
            )
            ftueStorage.setAccessibilityServiceEnabled(MainViewModel.isAccessibilityServiceEnabled(this))
            completeOnboardingFlow()
        }
    }

    private fun handleStepBack() {
        if (currentStepIndex > STEP_WELCOME) {
            showStep(currentStepIndex - 1)
        }
    }

    private fun goToStep(stepIndex: Int) {
        if (stepIndex > MAX_STEP_INDEX) {
            completeOnboardingFlow()
            return
        }
        showStep(stepIndex)
    }

    private fun showStep(stepIndex: Int) {
        currentStepIndex = stepIndex.coerceIn(0, MAX_STEP_INDEX)
        binding.onboardingFlipper.displayedChild = currentStepIndex
        binding.progressOnboarding.progress = currentStepIndex + 1
        binding.tvStepCounter.text = getString(R.string.ftue_step_counter, currentStepIndex + 1, TOTAL_STEPS)
        binding.btnOnboardingBack.visibility =
            if (currentStepIndex > STEP_WELCOME) View.VISIBLE else View.INVISIBLE
        binding.scrollOnboarding.scrollTo(0, 0)

        val stepName = when (currentStepIndex) {
            STEP_WELCOME -> "welcome"
            STEP_COMPARE -> "compare_and_save"
            STEP_CONNECT -> "connect_apps"
            STEP_LOCATION -> "enable_location"
            STEP_ACCESSIBILITY -> "enable_accessibility"
            else -> "unknown"
        }
        AppTelemetry.trackScreenView("onboarding_$stepName", "OnboardingActivity")
        AppTelemetry.trackOnboardingStepViewed(stepName)

        when (currentStepIndex) {
            STEP_WELCOME -> binding.cardWelcomeLogo.announceForAccessibility(getString(R.string.ftue_tagline))
            STEP_COMPARE -> binding.onboardingFlipper.announceForAccessibility(getString(R.string.ftue_compare_title))
            STEP_CONNECT -> {
                refreshInstalledProviders()
                binding.onboardingFlipper.announceForAccessibility(getString(R.string.ftue_connect_title))
            }
            STEP_LOCATION -> {
                refreshLocationStepUi()
                binding.onboardingFlipper.announceForAccessibility(getString(R.string.ftue_location_title))
            }
            STEP_ACCESSIBILITY -> {
                refreshAccessibilityStepUi()
                binding.onboardingFlipper.announceForAccessibility(getString(R.string.ftue_accessibility_title))
            }
        }
    }

    private fun animateWelcomeHero() {
        binding.cardWelcomeLogo.scaleX = 0.88f
        binding.cardWelcomeLogo.scaleY = 0.88f
        binding.cardWelcomeLogo.alpha = 0f
        binding.cardWelcomeLogo.animate()
            .scaleX(1f)
            .scaleY(1f)
            .alpha(1f)
            .setDuration(320L)
            .setInterpolator(DecelerateInterpolator())
            .start()
    }

    private fun renderLanguageCards() {
        binding.containerWelcomeLanguages.removeAllViews()
        val currentTag = locationStorage.loadLanguageTag()
        AppLanguageCatalog.supported.forEach { language ->
            val cardBinding = ItemAppearanceOptionBinding.inflate(
                layoutInflater,
                binding.containerWelcomeLanguages,
                false
            )
            val isSelected = language.tag == currentTag
            cardBinding.tvOptionTitle.text = language.nativeName
            cardBinding.tvOptionSubtitle.visibility = View.GONE
            cardBinding.tvSelectedBadge.visibility = if (isSelected) View.VISIBLE else View.GONE
            cardBinding.cardAppearanceOption.strokeColor = getColor(
                if (isSelected) R.color.brand_primary else R.color.brand_outline
            )
            cardBinding.cardAppearanceOption.strokeWidth = dp(if (isSelected) 2 else 1)

            cardBinding.cardAppearanceOption.setOnClickListener {
                locationStorage.saveLanguageTag(language.tag)
                ftueStorage.markLanguageSelected()
                if (language.tag != currentTag) {
                    AppTelemetry.trackLanguageChanged(language.tag)
                    RideSyncApp.applyLanguageTag(language.tag)
                } else {
                    renderLanguageCards()
                }
            }
            binding.containerWelcomeLanguages.addView(cardBinding.root)
        }
    }

    private fun renderCompareProviderPills() {
        binding.containerCompareProviders.removeAllViews()
        val chipGroup = ChipGroup(this).apply {
            isSingleSelection = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        RideProvider.entries.forEach { provider ->
            val chip = Chip(this).apply {
                text = provider.displayName
                isClickable = false
                isFocusable = false
                isCheckable = false
                chipIcon = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(providerColor(provider))
                    setSize(dp(10), dp(10))
                }
                chipIconSize = dp(10).toFloat()
            }
            chipGroup.addView(chip)
        }
        binding.containerCompareProviders.addView(chipGroup)
    }

    private fun refreshInstalledProviders() {
        val installedMap = RideProvider.entries.associateWith { appLauncher.isInstalled(it) }
        val installedCount = installedMap.values.count { it }

        val bannerText = when (FtuePolicy.recommendProviderStatus(installedCount)) {
            0 -> getString(R.string.ftue_connect_none_installed)
            1 -> getString(R.string.ftue_connect_one_installed)
            else -> getString(R.string.ftue_connect_ready_count, installedCount, RideProvider.entries.size)
        }
        binding.tvConnectRecommendation.text = bannerText

        binding.containerInstalledApps.removeAllViews()
        RideProvider.entries.forEach { provider ->
            val isInstalled = installedMap[provider] == true
            val rowBinding = ItemFtueProviderStatusBinding.inflate(
                layoutInflater,
                binding.containerInstalledApps,
                false
            )
            rowBinding.viewProviderDot.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(providerColor(provider))
            }
            rowBinding.tvProviderTitle.text = provider.displayName
            rowBinding.tvProviderInstallState.text = getString(
                if (isInstalled) R.string.ready_to_launch else R.string.not_installed
            )
            rowBinding.tvInstalledBadge.visibility = if (isInstalled) View.VISIBLE else View.GONE
            rowBinding.btnInstallProvider.visibility = if (isInstalled) View.GONE else View.VISIBLE
            rowBinding.btnInstallProvider.setOnClickListener {
                appLauncher.openPlayStore(provider)
            }
            binding.containerInstalledApps.addView(rowBinding.root)
        }
    }

    private fun handleEnableLocationClick() {
        val fineGranted = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
        val coarseGranted = hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (!fineGranted && !coarseGranted) {
            AppTelemetry.trackPermissionRequested("location")
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
            return
        }

        val status = if (fineGranted) {
            FtuePermissionStatus.GRANTED_PRECISE
        } else {
            FtuePermissionStatus.GRANTED_APPROXIMATE
        }
        ftueStorage.setLocationPermissionStatus(status)
        promptDeviceGpsAndAdvanceIfReady()
    }

    private fun promptDeviceGpsAndAdvanceIfReady() {
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10_000L).build()
        val settingsRequest = LocationSettingsRequest.Builder()
            .addLocationRequest(locationRequest)
            .setAlwaysShow(true)
            .build()

        LocationServices.getSettingsClient(this)
            .checkLocationSettings(settingsRequest)
            .addOnSuccessListener {
                refreshLocationStepUi()
                goToStep(STEP_ACCESSIBILITY)
            }
            .addOnFailureListener { exception ->
                if (exception is ResolvableApiException) {
                    try {
                        locationSettingsLauncher.launch(
                            IntentSenderRequest.Builder(exception.resolution).build()
                        )
                    } catch (_: Exception) {
                        if (isDeviceLocationEnabled()) {
                            refreshLocationStepUi()
                            goToStep(STEP_ACCESSIBILITY)
                        } else {
                            openDeviceLocationSettingsFallback()
                        }
                    }
                } else if (isDeviceLocationEnabled()) {
                    refreshLocationStepUi()
                    goToStep(STEP_ACCESSIBILITY)
                } else {
                    openDeviceLocationSettingsFallback()
                }
            }
    }

    private fun openDeviceLocationSettingsFallback() {
        runCatching { startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) }
        refreshLocationStepUi()
    }

    private fun refreshLocationStepUi() {
        val fineGranted = hasPermission(Manifest.permission.ACCESS_FINE_LOCATION)
        val coarseGranted = hasPermission(Manifest.permission.ACCESS_COARSE_LOCATION)
        val gpsEnabled = isDeviceLocationEnabled()
        val savedStatus = ftueStorage.loadState().locationPermissionStatus

        if (fineGranted) {
            ftueStorage.setLocationPermissionStatus(FtuePermissionStatus.GRANTED_PRECISE)
        } else if (coarseGranted) {
            ftueStorage.setLocationPermissionStatus(FtuePermissionStatus.GRANTED_APPROXIMATE)
        }

        binding.tvLocationStepStatus.text = when {
            fineGranted && gpsEnabled -> getString(R.string.ftue_location_status_precise)
            coarseGranted && gpsEnabled -> getString(R.string.ftue_location_status_approx)
            fineGranted || coarseGranted -> getString(R.string.ftue_location_status_gps_off)
            savedStatus == FtuePermissionStatus.DENIED -> getString(R.string.ftue_location_status_denied)
            else -> getString(R.string.ftue_location_status_not_asked)
        }

        binding.btnEnableLocationFtue.text = when {
            (fineGranted || coarseGranted) && gpsEnabled -> getString(R.string.ftue_continue)
            fineGranted || coarseGranted -> getString(R.string.ftue_turn_on_gps_cta)
            else -> getString(R.string.ftue_enable_location_cta)
        }
    }

    private fun refreshAccessibilityStepUi() {
        val enabled = MainViewModel.isAccessibilityServiceEnabled(this)
        ftueStorage.setAccessibilityServiceEnabled(enabled)
        if (enabled) {
            binding.tvAccessibilityFtueStatus.text = getString(R.string.ftue_accessibility_status_enabled)
            binding.tvAccessibilityFtueStatus.setBackgroundColor(getColor(R.color.status_success_bg))
            binding.tvAccessibilityFtueStatus.setTextColor(getColor(R.color.status_success_fg))
            binding.btnConsentAccessibility.text = getString(R.string.ftue_finish_setup)
            binding.btnSkipAccessibility.visibility = View.GONE
        } else {
            binding.tvAccessibilityFtueStatus.text = getString(R.string.ftue_accessibility_status_disabled)
            binding.tvAccessibilityFtueStatus.setBackgroundColor(getColor(R.color.status_warn_bg))
            binding.tvAccessibilityFtueStatus.setTextColor(getColor(R.color.status_warn_fg))
            binding.btnConsentAccessibility.text = getString(R.string.agree_open_settings)
            binding.btnSkipAccessibility.visibility = View.VISIBLE
        }
    }

    private fun completeOnboardingFlow() {
        AppTelemetry.trackOnboardingCompleted()
        ftueStorage.markOnboardingFlowDismissed()
        setResult(RESULT_OK)
        finish()
    }

    private fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

    private fun isDeviceLocationEnabled(): Boolean {
        val locationManager = getSystemService(LocationManager::class.java) ?: return false
        return LocationManagerCompat.isLocationEnabled(locationManager)
    }

    private fun mapStepToIndex(step: FtueStep): Int = when (step) {
        FtueStep.WELCOME -> STEP_WELCOME
        FtueStep.COMPARE_AND_SAVE -> STEP_COMPARE
        FtueStep.CONNECT_APPS -> STEP_CONNECT
        FtueStep.ENABLE_LOCATION -> STEP_LOCATION
        FtueStep.ENABLE_ACCESSIBILITY -> STEP_ACCESSIBILITY
        FtueStep.FIRST_COMPARISON -> STEP_ACCESSIBILITY
    }

    private fun providerColor(provider: RideProvider): Int = when (provider) {
        RideProvider.UBER -> getColor(R.color.uber_brand)
        RideProvider.OLA -> getColor(R.color.ola_brand)
        RideProvider.RAPIDO -> getColor(R.color.rapido_brand)
        RideProvider.BHARAT_TAXI -> getColor(R.color.bharat_taxi_brand)
        RideProvider.NAMMA_YATRI -> getColor(R.color.namma_yatri_brand)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    companion object {
        const val EXTRA_REPLAY = "extra_ftue_replay"
        private const val KEY_STEP_INDEX = "key_ftue_step_index"
        private const val STEP_WELCOME = 0
        private const val STEP_COMPARE = 1
        private const val STEP_CONNECT = 2
        private const val STEP_LOCATION = 3
        private const val STEP_ACCESSIBILITY = 4
        private const val MAX_STEP_INDEX = 4
        private const val TOTAL_STEPS = 5
    }
}
