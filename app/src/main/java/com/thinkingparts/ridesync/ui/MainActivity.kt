package com.thinkingparts.ridesync.ui

import android.Manifest
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.constraintlayout.widget.ConstraintSet
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdListener
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import com.google.android.gms.location.Priority
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.MapsInitializer
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.PolylineOptions
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.thinkingparts.ridesync.BuildConfig
import com.thinkingparts.ridesync.R
import com.thinkingparts.ridesync.RideSyncApp
import com.thinkingparts.ridesync.databinding.ActivityMainBinding
import com.thinkingparts.ridesync.privacy.ConsentSource
import com.thinkingparts.ridesync.privacy.DataDisclosuresActivity
import com.thinkingparts.ridesync.telemetry.AppTelemetry
import com.thinkingparts.ridesync.databinding.DialogAppearanceBinding
import com.thinkingparts.ridesync.databinding.DialogFeedbackBinding
import com.thinkingparts.ridesync.databinding.DialogLocationQuickSearchBinding
import com.thinkingparts.ridesync.databinding.DialogSavedLocationsBinding
import com.thinkingparts.ridesync.databinding.DialogScanAppsBinding
import com.thinkingparts.ridesync.databinding.ItemAppearanceOptionBinding
import com.thinkingparts.ridesync.databinding.ItemProviderCardBinding
import com.thinkingparts.ridesync.databinding.ItemSavedLocationBinding
import com.thinkingparts.ridesync.databinding.ItemScanAppOptionBinding
import com.thinkingparts.ridesync.feedback.FeedbackCategory
import com.thinkingparts.ridesync.feedback.FeedbackDiagnostics
import com.thinkingparts.ridesync.feedback.FeedbackEmailBuilder
import com.thinkingparts.ridesync.feedback.FeedbackEntryMode
import com.thinkingparts.ridesync.feedback.FeedbackFormValidator
import com.thinkingparts.ridesync.feedback.FeedbackValidationResult
import com.thinkingparts.ridesync.feedback.OpenSourceLicensesActivity
import com.thinkingparts.ridesync.feedback.PlayReviewHelper
import com.thinkingparts.ridesync.feedback.ReviewSuppressionContext
import com.thinkingparts.ridesync.feedback.ReviewTriggerDecision
import com.thinkingparts.ridesync.location.AppLanguageCatalog
import com.thinkingparts.ridesync.location.LabeledPlaceShortcutManager
import com.thinkingparts.ridesync.location.LocationPointCodec
import com.thinkingparts.ridesync.location.PlaceSearchSuggestion
import com.thinkingparts.ridesync.maps.FailureClassification
import com.thinkingparts.ridesync.maps.MapsBannerUi
import com.thinkingparts.ridesync.maps.MapsOperationState
import com.thinkingparts.ridesync.maps.MapsRetryExecutor
import com.thinkingparts.ridesync.maps.MapsUiBannerType
import com.thinkingparts.ridesync.model.AppAppearanceMode
import com.thinkingparts.ridesync.model.AutomationPhase
import com.thinkingparts.ridesync.model.LocationPoint
import com.thinkingparts.ridesync.model.RideCategory
import com.thinkingparts.ridesync.model.RideProvider
import kotlinx.coroutines.delay
import com.thinkingparts.ridesync.onboarding.FtueConsentStatus
import com.thinkingparts.ridesync.onboarding.FtueLaunchDecision
import com.thinkingparts.ridesync.onboarding.FtuePolicy
import com.thinkingparts.ridesync.onboarding.FtueState
import com.thinkingparts.ridesync.onboarding.FtueStep
import com.thinkingparts.ridesync.onboarding.FtueStorage
import com.thinkingparts.ridesync.onboarding.FtueTourContext
import com.thinkingparts.ridesync.onboarding.FtueTourStatus
import com.thinkingparts.ridesync.onboarding.FtueTourStepId
import com.thinkingparts.ridesync.onboarding.OnboardingActivity
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity(), OnMapReadyCallback {

    private sealed class PendingScanAction {
        data object ScanAll : PendingScanAction()
        data class SingleProvider(val provider: RideProvider) : PendingScanAction()
    }

    private enum class SearchTarget { PICKUP, DROPOFF }

    private enum class LocationAction { NONE, LAUNCH_AUTO_FILL_SAVED, FETCH_EXACT_GPS }

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()

    private var googleMap: GoogleMap? = null
    private var bannerAdView: AdView? = null
    private var scanAllInterstitialAd: InterstitialAd? = null
    private var isLoadingInterstitialAd = false
    private var mapTopPaddingPx: Int = 0
    private var mapBottomPaddingPx: Int = 0
    private var navBarBottomInsetPx: Int = 0
    private var activeSearchTarget: SearchTarget = SearchTarget.DROPOFF
    private var isPinAdjustMode = false
    private var activePinTarget: SearchTarget = SearchTarget.PICKUP
    private var pinResolveJob: Job? = null
    private var pendingPinPoint: LocationPoint? = null
    private var lastRenderedPickup: LocationPoint? = null
    private var lastRenderedDropoff: LocationPoint? = null
    private var suppressAutoConfirmSwitch = false
    private var suppressPrivacySwitches = false
    private var lastTrackedComparisonSignature: String? = null
    private var suppressCategorySelection = false
    private var isAutomationExpanded = false
    private var pendingLocationAction = LocationAction.NONE
    private var pendingScanAction: PendingScanAction? = null
    private var awaitingAccessibilityGuideReturn = false
    private var isOnboardingActive = false
    private var pendingReplayTourAfterOnboarding = false
    private var showCompletedComparisonBannerInSession = false
    private var ftueTourSteps: List<FtueTourStepId> = emptyList()
    private var ftueTourIndex = 0
    private var mapLoadTimeoutJob: Job? = null
    private var networkCallbackRegistered = false
    private var lastAppliedMapAvailable: Boolean? = null
    private var isInterstitialShowing = false
    private var isPermissionPromptActive = false
    private var isStartupSettled = false
    private var hasEvaluatedReviewInCurrentCycle = false
    private var wasAutomationOrScanBusy = false
    private var statusBarTopInsetPx: Int = 0
    private var isMapCollapsedForScroll = false
    private var mapCollapseAnimator: ValueAnimator? = null
    private var lastMapCollapseTransitionMs: Long = 0L
    private var scrollTouchStartY: Float = 0f

    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                viewModel.onConnectivityChanged(true)
                if (googleMap == null && viewModel.uiState.value.isMapAvailable) {
                    requestMapInitialization()
                }
            }
        }

        override fun onLost(network: Network) {
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                viewModel.onConnectivityChanged(isCurrentlyOnline())
            }
        }
    }

    private val onboardingLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        isOnboardingActive = false
        val updatedFtue = refreshFtueFromViewModel()
        val replayTour = pendingReplayTourAfterOnboarding
        pendingReplayTourAfterOnboarding = false

        if (hasLocationPermission() && viewModel.uiState.value.pickup == null) {
            ensureLocationEnabled(LocationAction.LAUNCH_AUTO_FILL_SAVED)
        }
        if (updatedFtue.onboardingDismissed &&
            (replayTour || updatedFtue.productTourStatus == FtueTourStatus.NOT_STARTED)
        ) {
            binding.root.post {
                if (!isFinishing && !isDestroyed) {
                    maybeStartContextualTour(forceReplay = replayTour)
                }
            }
        }
    }

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        isPermissionPromptActive = false
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        refreshFtueFromViewModel()
        viewModel.recordLocationConsentDecision(granted, ConsentSource.SYSTEM_PERMISSION)
        if (granted) {
            AppTelemetry.trackPermissionGranted("location")
            enableMyLocationLayerIfPermitted()
            ensureDeviceLocationEnabled(pendingLocationAction)
        } else {
            AppTelemetry.trackPermissionDenied("location")
            pendingLocationAction = LocationAction.NONE
            viewModel.reportBannerType(MapsUiBannerType.GPS_DISABLED)
            Toast.makeText(this, getString(R.string.location_permission_denied), Toast.LENGTH_SHORT).show()
        }
    }

    private val locationSettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        isPermissionPromptActive = false
        val action = pendingLocationAction
        pendingLocationAction = LocationAction.NONE
        if (result.resultCode == RESULT_OK) {
            enableMyLocationLayerIfPermitted()
            runLocationAction(action)
        } else if (!isDeviceLocationEnabled()) {
            viewModel.reportBannerType(MapsUiBannerType.GPS_DISABLED)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applySystemBarInsets()

        viewModel.onConnectivityChanged(isCurrentlyOnline())
        requestMapInitialization()

        binding.tvMapsKeyNotice.visibility =
            if (RideSyncApp.hasConfiguredMapsKey()) View.GONE else View.VISIBLE
        binding.tvAppVersion.text = getString(R.string.app_version_format, BuildConfig.VERSION_NAME)

        setupControls()
        setupMapScrollCollapse()
        loadAdsAfterSdkInit()
        observeUiState()
        handleDropoffShortcutIntent(intent)
        binding.root.postDelayed({ isStartupSettled = true }, 2_500L)

        if (savedInstanceState == null) {
            val ftueStorage = FtueStorage(this)
            val launchDecision = ftueStorage.resolveEligibilityAndPrepare()
            val refreshedState = refreshFtueFromViewModel()
            val resumeStep = FtuePolicy.nextResumeStep(
                state = refreshedState,
                liveAccessibilityEnabled = MainViewModel.isAccessibilityServiceEnabled(this)
            )
            val shouldOpenOnboarding = launchDecision == FtueLaunchDecision.SHOW_FTUE &&
                !refreshedState.onboardingDismissed &&
                resumeStep != FtueStep.FIRST_COMPARISON

            if (shouldOpenOnboarding) {
                isOnboardingActive = true
                onboardingLauncher.launch(Intent(this, OnboardingActivity::class.java))
            } else {
                if (launchDecision == FtueLaunchDecision.SHOW_FTUE && !refreshedState.onboardingDismissed) {
                    ftueStorage.markOnboardingFlowDismissed()
                    refreshFtueFromViewModel()
                }
                binding.root.post {
                    if (!isFinishing && !isDestroyed) {
                        if (launchDecision != FtueLaunchDecision.SHOW_FTUE || hasLocationPermission()) {
                            ensureLocationEnabled(LocationAction.LAUNCH_AUTO_FILL_SAVED)
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDropoffShortcutIntent(intent)
    }

    private fun handleDropoffShortcutIntent(shortcutIntent: Intent?) {
        val dropoff = LabeledPlaceShortcutManager.extractDropoff(shortcutIntent) ?: return
        shortcutIntent?.removeExtra(LabeledPlaceShortcutManager.EXTRA_DROPOFF_PAYLOAD)
        if (isPinAdjustMode) {
            exitPinAdjustMode()
        }
        viewModel.setDropoff(dropoff)
        Toast.makeText(
            this,
            getString(R.string.dropoff_set_to_format, dropoff.displayTitle()),
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onStart() {
        super.onStart()
        registerConnectivityMonitoring()
    }

    override fun onStop() {
        unregisterConnectivityMonitoring()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        AppTelemetry.trackScreenView("home", "MainActivity")
        bannerAdView?.resume()
        viewModel.onConnectivityChanged(isCurrentlyOnline())
        enableMyLocationLayerIfPermitted()
        viewModel.refreshSystemStatus()
        refreshFtueFromViewModel()
        consumePendingScanAfterAccessibilityReturn()
    }

    override fun onPause() {
        bannerAdView?.pause()
        super.onPause()
    }

    override fun onDestroy() {
        mapLoadTimeoutJob?.cancel()
        mapCollapseAnimator?.cancel()
        mapCollapseAnimator = null
        bannerAdView?.destroy()
        bannerAdView = null
        scanAllInterstitialAd?.fullScreenContentCallback = null
        scanAllInterstitialAd = null
        super.onDestroy()
    }

    override fun onMapReady(map: GoogleMap) {
        mapLoadTimeoutJob?.cancel()
        googleMap = map
        viewModel.reportMapReady()
        map.uiSettings.isZoomControlsEnabled = false
        map.uiSettings.isMapToolbarEnabled = false
        map.uiSettings.isMyLocationButtonEnabled = true
        map.setOnMapLoadedCallback {
            viewModel.reportMapReady()
        }
        updateMapViewportPadding()
        val defaultCity = LatLng(12.9716, 77.5946) // Bengaluru default center
        map.moveCamera(CameraUpdateFactory.newLatLngZoom(defaultCity, 12f))
        enableMyLocationLayerIfPermitted()

        map.setOnMarkerDragListener(object : GoogleMap.OnMarkerDragListener {
            override fun onMarkerDragStart(marker: Marker) = Unit
            override fun onMarkerDrag(marker: Marker) = Unit
            override fun onMarkerDragEnd(marker: Marker) {
                val pos = marker.position
                when (marker.tag as? SearchTarget) {
                    SearchTarget.PICKUP -> {
                        viewModel.updatePickupFromPin(pos.latitude, pos.longitude)
                        Toast.makeText(this@MainActivity, getString(R.string.pickup_pin_adjusted), Toast.LENGTH_SHORT).show()
                    }
                    SearchTarget.DROPOFF -> {
                        viewModel.updateDropoffFromPin(pos.latitude, pos.longitude)
                        Toast.makeText(this@MainActivity, getString(R.string.drop_pin_adjusted), Toast.LENGTH_SHORT).show()
                    }
                    null -> Unit
                }
            }
        })

        map.setOnMapClickListener { latLng ->
            if (isPinAdjustMode) {
                map.animateCamera(CameraUpdateFactory.newLatLng(latLng))
            }
        }

        map.setOnCameraIdleListener {
            if (isPinAdjustMode) {
                refreshPinPreview(map.cameraPosition.target)
            }
        }

        updateMapMarkers(viewModel.uiState.value.pickup, viewModel.uiState.value.dropoff)
    }

    private fun setupControls() {
        binding.tvPickup.setOnClickListener { openLocationSearch(SearchTarget.PICKUP) }
        binding.tvDropoff.setOnClickListener { openLocationSearch(SearchTarget.DROPOFF) }
        binding.tvPickup.setOnLongClickListener {
            viewModel.uiState.value.pickup?.let { showEditLabelDialog(it) }
            true
        }
        binding.tvDropoff.setOnLongClickListener {
            viewModel.uiState.value.dropoff?.let { showEditLabelDialog(it) }
            true
        }

        binding.btnCurrentLocation.setOnClickListener {
            ensureLocationEnabled(LocationAction.FETCH_EXACT_GPS)
        }

        binding.btnSwap.setOnClickListener { viewModel.swapLocations() }
        binding.btnRecentLocations.setOnClickListener { showRecentLocationsDialog() }
        binding.btnAdjustPins.setOnClickListener {
            if (isPinAdjustMode) {
                exitPinAdjustMode()
            } else {
                val state = viewModel.uiState.value
                val defaultTarget = if (state.pickup != null && state.dropoff == null) {
                    SearchTarget.DROPOFF
                } else {
                    SearchTarget.PICKUP
                }
                enterPinAdjustMode(defaultTarget)
            }
        }
        binding.btnTogglePinTarget.setOnClickListener {
            val next = if (activePinTarget == SearchTarget.PICKUP) {
                SearchTarget.DROPOFF
            } else {
                SearchTarget.PICKUP
            }
            enterPinAdjustMode(next)
        }
        binding.btnCancelPin.setOnClickListener { exitPinAdjustMode() }
        binding.btnConfirmPin.setOnClickListener { confirmCurrentMapPin() }

        binding.layoutAutomationHeader.setOnClickListener {
            isAutomationExpanded = !isAutomationExpanded
            updateAutomationSectionVisibility()
        }

        binding.btnAccessibilitySettings.setOnClickListener {
            if (viewModel.uiState.value.isAccessibilityEnabled) {
                startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
            } else {
                pendingScanAction = null
                openAccessibilityFtuGuide()
            }
        }

        binding.btnStopAutomation.setOnClickListener {
            viewModel.stopAutomation()
        }

        binding.btnLogs.setOnClickListener { showLogsDialog() }
        binding.rowScanAppPrefs.setOnClickListener { showScanAppsPreferenceDialog() }
        binding.btnScanAppPrefs.setOnClickListener { showScanAppsPreferenceDialog() }
        binding.btnScanAppPrefsShortcut.setOnClickListener { showScanAppsPreferenceDialog() }
        binding.rowAppearance.setOnClickListener { showAppearanceDialog() }
        binding.btnAppearance.setOnClickListener { showAppearanceDialog() }
        binding.rowLanguage.setOnClickListener { showLanguageDialog() }
        binding.btnLanguage.setOnClickListener { showLanguageDialog() }
        binding.rowReplayTutorial.setOnClickListener { showReplayTutorialDialog() }
        binding.btnReplayTutorial.setOnClickListener { showReplayTutorialDialog() }

        binding.rowSendFeedback.setOnClickListener { openFeedbackSheet(FeedbackEntryMode.SEND_FEEDBACK) }
        binding.btnSendFeedback.setOnClickListener { openFeedbackSheet(FeedbackEntryMode.SEND_FEEDBACK) }
        binding.rowRateRideSync.setOnClickListener { openPlayStoreForRating() }
        binding.btnRateRideSync.setOnClickListener { openPlayStoreForRating() }
        binding.rowContactSupport.setOnClickListener { openSupportEmailComposer() }
        binding.btnContactSupport.setOnClickListener { openSupportEmailComposer() }
        binding.rowPrivacyPolicy.setOnClickListener { showPrivacyPolicyDialog() }
        binding.btnPrivacyPolicy.setOnClickListener { showPrivacyPolicyDialog() }
        binding.rowOpenSourceLicenses.setOnClickListener { openOpenSourceLicenses() }
        binding.btnOpenSourceLicenses.setOnClickListener { openOpenSourceLicenses() }

        binding.btnScanAll.setOnClickListener {
            if (viewModel.uiState.value.batchScanState.isScanning) {
                viewModel.stopAutomation()
                return@setOnClickListener
            }
            handleScanTrigger(null)
        }

        binding.switchAutoConfirm.setOnCheckedChangeListener { _, isChecked ->
            if (suppressAutoConfirmSwitch) return@setOnCheckedChangeListener
            if (isChecked) {
                MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.auto_confirm_dialog_title)
                    .setMessage(R.string.auto_confirm_dialog_message)
                    .setPositiveButton(R.string.enable) { _, _ ->
                        viewModel.setAutoConfirmEnabled(true)
                    }
                    .setNegativeButton(R.string.cancel) { _, _ ->
                        suppressAutoConfirmSwitch = true
                        binding.switchAutoConfirm.isChecked = false
                        suppressAutoConfirmSwitch = false
                        viewModel.setAutoConfirmEnabled(false)
                    }
                    .show()
            } else {
                viewModel.setAutoConfirmEnabled(false)
            }
        }

        binding.switchUsageAnalytics.setOnCheckedChangeListener { _, isChecked ->
            if (suppressPrivacySwitches) return@setOnCheckedChangeListener
            viewModel.setUsageAnalyticsEnabled(isChecked)
            Toast.makeText(
                this,
                getString(
                    if (isChecked) R.string.privacy_analytics_enabled_toast
                    else R.string.privacy_analytics_disabled_toast
                ),
                Toast.LENGTH_SHORT
            ).show()
        }

        binding.switchCrashDiagnostics.setOnCheckedChangeListener { _, isChecked ->
            if (suppressPrivacySwitches) return@setOnCheckedChangeListener
            viewModel.setCrashDiagnosticsEnabled(isChecked)
            Toast.makeText(
                this,
                getString(
                    if (isChecked) R.string.privacy_crash_enabled_toast
                    else R.string.privacy_crash_disabled_toast
                ),
                Toast.LENGTH_SHORT
            ).show()
        }

        val openDisclosuresClick = View.OnClickListener {
            startActivity(Intent(this, DataDisclosuresActivity::class.java))
        }
        binding.rowDataDisclosures.setOnClickListener(openDisclosuresClick)
        binding.btnDataDisclosures.setOnClickListener(openDisclosuresClick)

        val clearTransientClick = View.OnClickListener {
            val summary = viewModel.clearTransientAndCacheData()
            Toast.makeText(
                this,
                getString(
                    R.string.transient_data_cleared_format,
                    summary.clearedTransientLocations,
                    summary.deletedTempCacheFiles
                ),
                Toast.LENGTH_LONG
            ).show()
        }
        binding.rowClearTransientData.setOnClickListener(clearTransientClick)
        binding.btnClearTransientData.setOnClickListener(clearTransientClick)

        reorderCategoryChips(viewModel.startupCategory(), viewModel.startupSelectedCategories())

        binding.chipGroupCategory.setOnCheckedStateChangeListener { _, checkedIds ->
            if (suppressCategorySelection) return@setOnCheckedStateChangeListener
            val selected = checkedIds.mapNotNull { id ->
                when (id) {
                    R.id.chipBike -> RideCategory.BIKE
                    R.id.chipAuto -> RideCategory.AUTO
                    R.id.chipMini -> RideCategory.MINI
                    R.id.chipSedan -> RideCategory.SEDAN
                    R.id.chipSuv -> RideCategory.SUV
                    else -> null
                }
            }.toSet()
            if (selected.isEmpty()) {
                syncCategoryChips(viewModel.uiState.value.selectedCategories)
                return@setOnCheckedStateChangeListener
            }
            viewModel.selectCategories(selected)
        }
    }

    private fun observeUiState() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.uiState.collect { state ->
                    renderState(state)
                }
            }
        }
    }

    private fun renderState(state: MainUiState) {
        binding.tvPickup.text = state.pickup?.let { "${it.displayTitle()}\n${it.address}" }
            ?: if (state.isFetchingLocation) getString(R.string.detecting_current_gps) else getString(R.string.pickup_hint)

        binding.tvDropoff.text = state.dropoff?.let { "${it.displayTitle()}\n${it.address}" }
            ?: getString(R.string.dropoff_hint)

        if (state.distanceKm != null) {
            binding.tvDistanceSummary.visibility = View.VISIBLE
            binding.tvDistanceSummary.text = getString(R.string.route_distance_format, state.distanceKm)
        } else {
            binding.tvDistanceSummary.visibility = View.GONE
        }
        binding.tvCollapsedRoute.text = when {
            state.pickup != null && state.dropoff != null ->
                getString(R.string.collapsed_route_format, state.pickup.displayTitle(), state.dropoff.displayTitle())
            state.pickup != null -> state.pickup.displayTitle()
            state.dropoff != null -> state.dropoff.displayTitle()
            else -> getString(R.string.collapsed_route_fallback)
        }

        applyMapAvailabilityUi(state)
        renderMapsFallbackBanner(state)

        if (state.recentLocations.isNotEmpty()) {
            binding.btnRecentLocations.visibility = View.VISIBLE
            binding.btnRecentLocations.text = getString(R.string.saved_count_format, state.recentLocations.size)
        } else {
            binding.btnRecentLocations.visibility = View.GONE
        }

        syncCategoryChips(state.selectedCategories)

        val allowAutoConfirm = FtuePolicy.canUseAutoConfirmBooking(state.ftueState)
        binding.switchAutoConfirm.isEnabled = allowAutoConfirm
        if (binding.switchAutoConfirm.isChecked != state.autoConfirmEnabled) {
            suppressAutoConfirmSwitch = true
            binding.switchAutoConfirm.isChecked = state.autoConfirmEnabled
            suppressAutoConfirmSwitch = false
        }

        suppressPrivacySwitches = true
        if (binding.switchUsageAnalytics.isChecked != state.privacyState.usageAnalyticsEnabled) {
            binding.switchUsageAnalytics.isChecked = state.privacyState.usageAnalyticsEnabled
        }
        if (binding.switchCrashDiagnostics.isChecked != state.privacyState.crashDiagnosticsEnabled) {
            binding.switchCrashDiagnostics.isChecked = state.privacyState.crashDiagnosticsEnabled
        }
        suppressPrivacySwitches = false

        if (state.bestQuoteSummary?.liveFareText != null && !state.ftueState.firstComparisonCompleted) {
            showCompletedComparisonBannerInSession = true
            viewModel.markFirstComparisonCompleted()
        }
        renderFtueGuideBanner(state)

        val autoBookLabel = getString(if (state.autoConfirmEnabled) R.string.status_on else R.string.status_off)
        val localizedStatus = if (
            state.automationState.phase == AutomationPhase.IDLE &&
            state.automationState.logs.isEmpty()
        ) {
            getString(R.string.status_ready)
        } else {
            state.automationState.statusMessage
        }

        if (state.isAccessibilityEnabled) {
            binding.tvAccessibilityStatus.text = getString(R.string.accessibility_status_enabled)
            binding.tvAccessibilityStatus.setTextColor(getColor(R.color.status_success_fg))
            binding.btnAccessibilitySettings.text = getString(R.string.settings_action)
            binding.tvAutomationSummary.text = if (state.automationState.isRunning) {
                localizedStatus
            } else {
                getString(R.string.automation_summary_enabled_format, autoBookLabel)
            }
            binding.tvAutomationSummary.setTextColor(getColor(R.color.status_success_fg))
        } else {
            binding.tvAccessibilityStatus.text = getString(R.string.accessibility_status_off)
            binding.tvAccessibilityStatus.setTextColor(getColor(R.color.status_warn_fg))
            binding.btnAccessibilitySettings.text = getString(R.string.enable_accessibility)
            binding.tvAutomationSummary.text = getString(R.string.automation_summary_off_format, autoBookLabel)
            binding.tvAutomationSummary.setTextColor(getColor(R.color.status_warn_fg))
        }

        updateAutomationSectionVisibility()

        binding.btnStopAutomation.visibility =
            if (state.automationState.isRunning) View.VISIBLE else View.GONE
        binding.tvAutomationStatus.text = localizedStatus
        binding.tvAutomationStatus.visibility =
            if (localizedStatus.isNotBlank()) View.VISIBLE else View.GONE

        renderScanFailureBanner(state)

        val hasAnyInstalled = state.hasAnyInstalledProvider
        val totalProviders = RideProvider.entries.size
        val preferredCount = state.preferredScanProviders.size
        val scanTargetCount = state.scanTargetCount
        val scanState = state.batchScanState
        val isBusy = scanState.isScanning || state.automationState.isRunning

        binding.tvScanAppsSummary.text = formatScanAppsSummary(state.preferredScanProviders, scanTargetCount)
        binding.tvAppearanceSummary.text = state.appearanceMode.localizedLabel(this)
        binding.tvLanguageSummary.text = AppLanguageCatalog.findByTag(state.languageTag).nativeName
        binding.btnLanguage.alpha = if (isBusy) 0.5f else 1f
        binding.btnScanAppPrefsShortcut.visibility = if (scanState.isScanning) View.GONE else View.VISIBLE
        binding.btnScanAppPrefsShortcut.text = getString(R.string.apps_shortcut_format, preferredCount, totalProviders)

        binding.btnScanAll.text = when {
            scanState.isScanning -> {
                val activeName = scanState.currentProvider?.displayName ?: getString(R.string.generic_app_name)
                getString(R.string.scan_progress_format, scanState.currentIndex, scanState.totalCount, activeName)
            }
            preferredCount < totalProviders && scanTargetCount > 0 ->
                getString(R.string.scan_selected_apps_count, scanTargetCount)
            hasAnyInstalled && scanTargetCount == 0 ->
                getString(R.string.scan_apps_zero_installed)
            hasAnyInstalled ->
                getString(R.string.scan_all_apps_count, scanTargetCount)
            else ->
                getString(R.string.scan_all_apps)
        }

        renderProviderResults(state)
        if (state.pickup != lastRenderedPickup || state.dropoff != lastRenderedDropoff) {
            lastRenderedPickup = state.pickup
            lastRenderedDropoff = state.dropoff
            if (!isPinAdjustMode) {
                updateMapMarkers(state.pickup, state.dropoff)
            }
        }

        state.userBannerMessage?.let { msg ->
            Toast.makeText(this, msg.resolve(this), Toast.LENGTH_LONG).show()
            viewModel.clearBanner()
        }

        if (!isOnboardingActive &&
            !isPinAdjustMode &&
            state.ftueState.onboardingDismissed &&
            state.ftueState.productTourStatus == FtueTourStatus.NOT_STARTED
        ) {
            binding.root.post {
                if (!isFinishing && !isDestroyed && !isOnboardingActive) {
                    maybeStartContextualTour(forceReplay = false)
                }
            }
        }

        val isBusyNow = state.batchScanState.isScanning || state.automationState.isRunning
        if (isBusyNow) {
            wasAutomationOrScanBusy = true
            hasEvaluatedReviewInCurrentCycle = false
        } else if ((wasAutomationOrScanBusy && state.bestQuoteSummary?.liveFareText != null) ||
            viewModel.hasDeferredReviewOpportunity()
        ) {
            wasAutomationOrScanBusy = false
            maybeTriggerSmartReviewIfReady(state)
        }
    }

    private fun updateAutomationSectionVisibility() {
        binding.layoutAutomationBody.visibility = if (isAutomationExpanded) View.VISIBLE else View.GONE
        binding.tvAutomationToggle.text = getString(
            if (isAutomationExpanded) R.string.options_toggle_hide else R.string.options_toggle_show
        )
    }

    private fun categoryChipMap(): Map<RideCategory, Chip> = mapOf(
        RideCategory.BIKE to binding.chipBike,
        RideCategory.AUTO to binding.chipAuto,
        RideCategory.MINI to binding.chipMini,
        RideCategory.SEDAN to binding.chipSedan,
        RideCategory.SUV to binding.chipSuv
    )

    private fun reorderCategoryChips(firstCategory: RideCategory, selectedCategories: Set<RideCategory>) {
        val chipByCategory = categoryChipMap()
        suppressCategorySelection = true
        binding.chipGroupCategory.removeAllViews()
        RideCategory.orderedWithSelectedFirst(firstCategory, selectedCategories).forEach { category ->
            chipByCategory[category]?.let { chip ->
                chip.isChecked = category in selectedCategories
                binding.chipGroupCategory.addView(chip)
            }
        }
        suppressCategorySelection = false
    }

    private fun syncCategoryChips(selectedCategories: Set<RideCategory>) {
        val chipByCategory = categoryChipMap()
        val needsSync = chipByCategory.any { (category, chip) ->
            chip.isChecked != (category in selectedCategories)
        }
        if (!needsSync) return
        suppressCategorySelection = true
        chipByCategory.forEach { (category, chip) ->
            val shouldCheck = category in selectedCategories
            if (chip.isChecked != shouldCheck) {
                chip.isChecked = shouldCheck
            }
        }
        suppressCategorySelection = false
    }

    private fun renderProviderResults(state: MainUiState) {
        val hasLiveQuotes = state.providerCards.any { it.isLiveQuote } ||
            state.comparisonRows.any { row -> row.cells.values.any { it.isLiveQuote } }
        if (state.pickup != null && state.dropoff != null) {
            val signature = "${state.pickup.hashCode()}|${state.dropoff.hashCode()}|${state.selectedCategory.name}|${state.providerCards.size}|$hasLiveQuotes"
            if (signature != lastTrackedComparisonSignature) {
                lastTrackedComparisonSignature = signature
                AppTelemetry.trackFareComparisonViewed(
                    providerCount = state.providerCards.size,
                    hasLiveQuotes = hasLiveQuotes
                )
                state.providerCards.forEach { card ->
                    AppTelemetry.trackProviderViewed(card.provider.name.lowercase())
                }
            }
        }
        if (state.comparisonRows.size <= 1) {
            renderProviderCards(state.providerCards)
            return
        }
        renderUnifiedComparisonView(state)
    }

    private fun renderUnifiedComparisonView(state: MainUiState) {
        binding.containerProviders.removeAllViews()
        val card = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setCardBackgroundColor(getColor(R.color.brand_card))
            radius = dp(14).toFloat()
            cardElevation = dp(1).toFloat()
            strokeColor = getColor(R.color.brand_outline)
            strokeWidth = dp(1)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }

        // Summary header row
        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val titleTv = TextView(this).apply {
            text = resources.getQuantityString(
                R.plurals.all_results_title,
                state.comparisonRows.size,
                state.comparisonRows.size
            )
            setTextColor(getColor(R.color.text_primary))
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        titleRow.addView(titleTv)
        root.addView(titleRow)

        val localizedBestSummary = state.bestQuoteSummary?.let { summary ->
            val catName = summary.category.fullLabel(this)
            if (summary.liveFareText != null) {
                getString(
                    R.string.best_live_fare_format,
                    summary.provider.displayName,
                    catName,
                    summary.liveFareText
                )
            } else {
                summary.estimateRange?.let { est ->
                    getString(
                        R.string.lowest_estimate_format,
                        summary.provider.displayName,
                        catName,
                        est.minInr,
                        est.maxInr
                    )
                }
            }
        }

        localizedBestSummary?.let { summary ->
            val bestBanner = TextView(this).apply {
                text = summary
                setTextColor(getColor(R.color.status_success_fg))
                background = GradientDrawable().apply {
                    setColor(getColor(R.color.status_success_bg))
                    cornerRadius = dp(8).toFloat()
                }
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setPadding(dp(8), dp(4), dp(8), dp(4))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(6) }
            }
            root.addView(bestBanner)
        }

        val visibleProviders = state.visibleProviders
        root.addView(buildComparisonHeaderRow(visibleProviders))
        root.addView(buildDividerView())

        state.comparisonRows.forEachIndexed { index, row ->
            root.addView(buildComparisonCategoryRow(row, visibleProviders))
            if (index < state.comparisonRows.lastIndex) {
                root.addView(buildDividerView())
            }
        }

        root.addView(buildDividerView())
        root.addView(buildComparisonFooter(state.providerCards))

        card.addView(root)
        binding.containerProviders.addView(card)
    }

    private fun buildComparisonHeaderRow(providers: List<RideProvider>): LinearLayout {
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(8), 0, dp(6))
        }
        header.addView(TextView(this).apply {
            text = getString(R.string.comparison_col_type)
            setTextColor(getColor(R.color.text_secondary))
            textSize = 10.5f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.68f)
        })
        providers.forEach { provider ->
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                setPadding(dp(2), 0, dp(2), 0)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            }
            val dot = View(this).apply {
                val size = dp(6)
                layoutParams = LinearLayout.LayoutParams(size, size).apply { marginEnd = dp(2) }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(providerBrandColor(provider))
                }
            }
            val label = TextView(this).apply {
                text = provider.displayName
                setTextColor(getColor(R.color.text_primary))
                textSize = 9f
                maxLines = 2
                gravity = Gravity.CENTER
                setTypeface(null, Typeface.BOLD)
            }
            col.addView(dot)
            col.addView(label)
            header.addView(col)
        }
        return header
    }

    private fun buildComparisonCategoryRow(
        row: ComparisonCategoryRowUi,
        providers: List<RideProvider>
    ): LinearLayout {
        val rowLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        val catLabel = TextView(this).apply {
            text = row.category.shortLabel(this@MainActivity)
            setTextColor(getColor(R.color.text_primary))
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.68f)
        }
        rowLayout.addView(catLabel)

        providers.forEach { provider ->
            val cell = row.cells.getValue(provider)
            val isHighlighted = cell.isBestOverall || cell.isBestInCategory
            val cellContainer = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(6), dp(2), dp(6))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginStart = dp(2)
                }
                background = GradientDrawable().apply {
                    cornerRadius = dp(8).toFloat()
                    when {
                        cell.isBestOverall -> {
                            setColor(getColor(R.color.status_success_bg))
                            setStroke(dp(1), getColor(R.color.status_success_fg))
                        }
                        cell.isBestInCategory -> setColor(getColor(R.color.status_success_bg))
                        else -> setColor(Color.TRANSPARENT)
                    }
                }
                setOnClickListener { viewModel.bookProviderRide(provider, row.category) }
            }

            val fareTv = TextView(this).apply {
                text = cell.compactFareDisplay
                gravity = Gravity.CENTER
                textSize = 10.5f
                maxLines = 1
                setTypeface(null, Typeface.BOLD)
                setTextColor(
                    getColor(if (isHighlighted) R.color.status_success_fg else R.color.text_primary)
                )
            }
            val subTv = TextView(this).apply {
                text = when {
                    cell.isLiveQuote -> {
                        val formattedEta = (cell.liveEtaText ?: cell.etaDisplay)
                            .replace(Regex("""\s*(?:minutes?|mins?)\b""", RegexOption.IGNORE_CASE), "m")
                            .trim()
                        if (formattedEta.isNotEmpty()) {
                            getString(R.string.live_eta_short_format, formattedEta)
                        } else {
                            getString(R.string.live_short_badge)
                        }
                    }
                    cell.isInstalled && cell.compactFareDisplay != "--" -> getString(R.string.estimate_short)
                    !cell.isInstalled -> getString(R.string.install_app)
                    else -> getString(R.string.tap_short)
                }
                gravity = Gravity.CENTER
                textSize = 9.5f
                setTypeface(null, if (cell.isLiveQuote) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(
                    getColor(if (cell.isLiveQuote) R.color.status_success_fg else R.color.text_secondary)
                )
            }
            cellContainer.addView(fareTv)
            cellContainer.addView(subTv)
            rowLayout.addView(cellContainer)
        }
        return rowLayout
    }

    private fun buildComparisonFooter(cards: List<ProviderCardUi>): LinearLayout {
        val footer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(8), 0, 0)
        }
        val hintTv = TextView(this).apply {
            text = getString(R.string.comparison_footer_hint)
            setTextColor(getColor(R.color.text_secondary))
            textSize = 11f
        }
        footer.addView(hintTv)

        val orderedCards = cards.sortedBy { it.provider.ordinal }
        val rows = if (orderedCards.size > 3) orderedCards.chunked(2) else listOf(orderedCards)
        rows.forEachIndexed { rowIndex, rowCards ->
            val scanRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(if (rowIndex == 0) 6 else 4) }
            }
            rowCards.forEachIndexed { index, card ->
                val btn = MaterialButton(
                    this,
                    null,
                    com.google.android.material.R.attr.materialButtonOutlinedStyle
                ).apply {
                    text = getString(R.string.scan_provider_format, card.provider.displayName)
                    textSize = 11f
                    isEnabled = card.isInstalled
                    insetTop = 0
                    insetBottom = 0
                    minHeight = 0
                    setPadding(dp(6), 0, dp(6), 0)
                    layoutParams = LinearLayout.LayoutParams(0, dp(34), 1f).apply {
                        if (index > 0) marginStart = dp(6)
                    }
                    setOnClickListener { handleScanTrigger(card.provider) }
                }
                scanRow.addView(btn)
            }
            footer.addView(scanRow)
        }
        return footer
    }

    private fun buildDividerView(): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
        setBackgroundColor(getColor(R.color.brand_outline))
    }

    private fun providerBrandColor(provider: RideProvider): Int = when (provider) {
        RideProvider.UBER -> getColor(R.color.uber_brand)
        RideProvider.OLA -> getColor(R.color.ola_brand)
        RideProvider.RAPIDO -> getColor(R.color.rapido_brand)
        RideProvider.BHARAT_TAXI -> getColor(R.color.bharat_taxi_brand)
        RideProvider.NAMMA_YATRI -> getColor(R.color.namma_yatri_brand)
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun renderProviderCards(cards: List<ProviderCardUi>) {
        binding.containerProviders.removeAllViews()
        val inflater = LayoutInflater.from(this)
        cards.forEach { card ->
            val itemBinding = ItemProviderCardBinding.inflate(inflater, binding.containerProviders, false)
            itemBinding.tvProviderName.text = card.provider.displayName
            itemBinding.tvFare.text = when {
                card.isLiveQuote && !card.liveFareText.isNullOrBlank() ->
                    getString(R.string.live_fare_suffix_format, card.liveFareText)
                card.isLiveQuote ->
                    getString(R.string.live_fare_suffix_format, card.fareDisplay)
                card.estimateRange != null ->
                    getString(R.string.fare_estimate_range, card.estimateRange.minInr, card.estimateRange.maxInr)
                else ->
                    getString(R.string.set_route_to_estimate)
            }
            val etaDisplay = when {
                card.isLiveQuote -> card.liveEtaText.orEmpty()
                card.isInstalled -> getString(R.string.ready_to_launch)
                else -> getString(R.string.not_installed)
            }
            itemBinding.tvEta.text = etaDisplay
            itemBinding.tvEta.visibility = if (etaDisplay.isBlank()) View.GONE else View.VISIBLE
            itemBinding.tvBestBadge.visibility = if (card.isBestPrice) View.VISIBLE else View.GONE

            itemBinding.viewBrandDot.setBackgroundColor(providerBrandColor(card.provider))

            itemBinding.btnScan.isEnabled = card.isInstalled
            itemBinding.btnBook.text = getString(
                if (card.isInstalled) R.string.book_ride else R.string.install_app
            )

            itemBinding.btnScan.setOnClickListener { handleScanTrigger(card.provider) }
            itemBinding.btnBook.setOnClickListener { viewModel.bookProviderRide(card.provider) }

            binding.containerProviders.addView(itemBinding.root)
        }
    }

    private fun openLocationSearch(target: SearchTarget) {
        activeSearchTarget = target
        showLocationSearchSheet(target)
    }

    private fun showLocationSearchSheet(target: SearchTarget) {
        val labeledPlaces = LocationPointCodec.labeledPlaces(viewModel.uiState.value.recentLocations)
        val sheet = BottomSheetDialog(this)
        val sheetBinding = DialogLocationQuickSearchBinding.inflate(layoutInflater)
        sheetBinding.tvQuickSearchTitle.text = getString(
            if (target == SearchTarget.PICKUP) R.string.set_pickup_location_title
            else R.string.set_dropoff_location_title
        )
        sheetBinding.etLocationQuery.hint = getString(
            if (target == SearchTarget.PICKUP) R.string.search_pickup_address_hint
            else R.string.search_dropoff_address_hint
        )

        var searchJob: Job? = null
        var sessionToken: AutocompleteSessionToken? = if (RideSyncApp.hasConfiguredMapsKey()) {
            AutocompleteSessionToken.newInstance()
        } else {
            null
        }

        fun runSearch(rawQuery: String) {
            searchJob?.cancel()
            val clean = rawQuery.trim()
            if (clean.length < MapsRetryExecutor.MIN_SEARCH_QUERY_LENGTH) {
                sheetBinding.progressSearchPlaces.visibility = View.GONE
                sheetBinding.scrollSearchSuggestions.visibility = View.GONE
                sheetBinding.rowSearchFallbackActions.visibility = View.GONE
                sheetBinding.tvSearchStatusBanner.text = getString(R.string.search_min_chars_hint)
                return
            }

            searchJob = lifecycleScope.launch {
                delay(MapsRetryExecutor.AUTOCOMPLETE_DEBOUNCE_MS)
                sheetBinding.progressSearchPlaces.visibility = View.VISIBLE
                sheetBinding.tvSearchStatusBanner.text = getString(R.string.search_searching_hint)
                sheetBinding.rowSearchFallbackActions.visibility = View.GONE

                when (val result = viewModel.searchPlacesWithState(clean, sessionToken)) {
                    is MapsOperationState.Success -> {
                        sheetBinding.progressSearchPlaces.visibility = View.GONE
                        renderSearchSuggestions(sheet, sheetBinding, result.data, clean, sessionToken) {
                            sessionToken = AutocompleteSessionToken.newInstance()
                        }
                        if (result.data.isEmpty()) {
                            sheetBinding.tvSearchStatusBanner.text = getString(R.string.no_matching_places)
                            showManualAddressOption(sheet, sheetBinding, clean, showRetry = false) {
                                runSearch(clean)
                            }
                        } else {
                            sheetBinding.tvSearchStatusBanner.visibility = View.GONE
                        }
                    }
                    is MapsOperationState.PartialSuccess -> {
                        sheetBinding.progressSearchPlaces.visibility = View.GONE
                        sheetBinding.tvSearchStatusBanner.visibility = View.VISIBLE
                        sheetBinding.tvSearchStatusBanner.text = getString(R.string.search_places_fallback_notice)
                        renderSearchSuggestions(sheet, sheetBinding, result.data, clean, sessionToken) {
                            sessionToken = AutocompleteSessionToken.newInstance()
                        }
                    }
                    is MapsOperationState.RecoverableError,
                    is MapsOperationState.PermanentError,
                    is MapsOperationState.ServiceUnavailable -> {
                        sheetBinding.progressSearchPlaces.visibility = View.GONE
                        sheetBinding.scrollSearchSuggestions.visibility = View.GONE
                        sheetBinding.tvSearchStatusBanner.visibility = View.VISIBLE
                        sheetBinding.tvSearchStatusBanner.text = when (result) {
                            is MapsOperationState.RecoverableError -> bannerMessageForType(result.bannerType)
                            is MapsOperationState.PermanentError -> bannerMessageForType(result.bannerType)
                            is MapsOperationState.ServiceUnavailable -> bannerMessageForType(result.bannerType)
                            else -> getString(R.string.maps_error_places_unavailable)
                        }
                        val canRetry = result is MapsOperationState.RecoverableError
                        showManualAddressOption(sheet, sheetBinding, clean, showRetry = canRetry) {
                            runSearch(clean)
                        }
                    }
                    is MapsOperationState.Cancelled, is MapsOperationState.Loading -> {
                        sheetBinding.progressSearchPlaces.visibility = View.GONE
                    }
                }
            }
        }

        sheetBinding.etLocationQuery.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                sheetBinding.tvSearchStatusBanner.visibility = View.VISIBLE
                runSearch(s?.toString().orEmpty())
            }
        })

        sheetBinding.btnToggleManualCoords.setOnClickListener {
            val isVisible = sheetBinding.layoutManualCoords.visibility == View.VISIBLE
            sheetBinding.layoutManualCoords.visibility = if (isVisible) View.GONE else View.VISIBLE
        }
        sheetBinding.btnApplyManualCoords.setOnClickListener {
            val parsed = LocationPoint.parseManualCoordinates(sheetBinding.etManualCoords.text.toString())
            if (parsed == null) {
                Toast.makeText(this, getString(R.string.manual_coords_invalid), Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val (lat, lng) = parsed
            sheetBinding.progressSearchPlaces.visibility = View.VISIBLE
            lifecycleScope.launch {
                val point = viewModel.resolveMapPin(
                    latitude = lat,
                    longitude = lng,
                    fallbackTitle = getString(R.string.manual_coords_title_format, lat, lng)
                )
                sheetBinding.progressSearchPlaces.visibility = View.GONE
                sheet.dismiss()
                applySearchResult(point)
            }
        }

        if (labeledPlaces.isEmpty()) {
            sheetBinding.tvLabeledPlacesHeader.visibility = View.GONE
        } else {
            sheetBinding.tvLabeledPlacesHeader.visibility = View.VISIBLE
            labeledPlaces.forEachIndexed { index, point ->
                sheetBinding.containerLabeledPlaces.addView(
                    buildLabeledPlaceQuickRow(point) {
                        sheet.dismiss()
                        applySearchResult(point)
                    }
                )
                if (index < labeledPlaces.lastIndex) {
                    sheetBinding.containerLabeledPlaces.addView(buildDividerView())
                }
            }
        }

        sheet.setOnDismissListener { searchJob?.cancel() }
        sheet.setContentView(sheetBinding.root)
        sheet.show()
    }

    private fun showManualAddressOption(
        sheet: BottomSheetDialog,
        sheetBinding: DialogLocationQuickSearchBinding,
        rawAddress: String,
        showRetry: Boolean,
        onRetry: () -> Unit
    ) {
        val clean = LocationPoint.sanitizeManualAddress(rawAddress)
        if (clean == null) {
            sheetBinding.rowSearchFallbackActions.visibility = View.GONE
            return
        }
        sheetBinding.rowSearchFallbackActions.visibility = View.VISIBLE
        sheetBinding.btnUseManualAddress.text = getString(R.string.search_use_manual_address, clean)
        sheetBinding.btnUseManualAddress.setOnClickListener {
            sheet.dismiss()
            applySearchResult(LocationPoint.addressOnly(clean))
        }
        sheetBinding.btnRetrySearch.visibility = if (showRetry) View.VISIBLE else View.GONE
        sheetBinding.btnRetrySearch.setOnClickListener { onRetry() }
    }

    private fun renderSearchSuggestions(
        sheet: BottomSheetDialog,
        sheetBinding: DialogLocationQuickSearchBinding,
        suggestions: List<PlaceSearchSuggestion>,
        rawQuery: String,
        sessionToken: AutocompleteSessionToken?,
        onPlaceResolved: () -> Unit
    ) {
        sheetBinding.containerSearchSuggestions.removeAllViews()
        if (suggestions.isEmpty()) {
            sheetBinding.scrollSearchSuggestions.visibility = View.GONE
            return
        }
        sheetBinding.scrollSearchSuggestions.visibility = View.VISIBLE
        suggestions.forEachIndexed { index, suggestion ->
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(4), dp(10), dp(4), dp(10))
                isClickable = true
                isFocusable = true
                val outValue = android.util.TypedValue()
                context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
                setBackgroundResource(outValue.resourceId)
                setOnClickListener {
                    val resolved = suggestion.resolvedPoint
                    if (resolved != null) {
                        sheet.dismiss()
                        applySearchResult(resolved)
                        return@setOnClickListener
                    }
                    val placeId = suggestion.placeId ?: return@setOnClickListener
                    sheetBinding.progressSearchPlaces.visibility = View.VISIBLE
                    lifecycleScope.launch {
                        val details = viewModel.fetchPlaceDetailsWithState(
                            placeId = placeId,
                            fallbackTitle = suggestion.title,
                            fallbackAddress = suggestion.subtitle,
                            sessionToken = sessionToken
                        )
                        sheetBinding.progressSearchPlaces.visibility = View.GONE
                        onPlaceResolved()
                        when (details) {
                            is MapsOperationState.Success -> {
                                sheet.dismiss()
                                applySearchResult(details.data)
                            }
                            is MapsOperationState.PartialSuccess -> {
                                sheet.dismiss()
                                applySearchResult(details.data)
                            }
                            else -> {
                                val fallbackText = LocationPoint.sanitizeManualAddress(
                                    "${suggestion.title}, ${suggestion.subtitle}".ifBlank { rawQuery }
                                )
                                if (fallbackText != null) {
                                    sheet.dismiss()
                                    applySearchResult(
                                        LocationPoint.addressOnly(
                                            address = fallbackText,
                                            name = suggestion.title.ifBlank { fallbackText }
                                        )
                                    )
                                } else {
                                    Toast.makeText(
                                        this@MainActivity,
                                        getString(R.string.place_lookup_failed),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    }
                }
            }
            val titleTv = TextView(this).apply {
                text = suggestion.title
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                setTextColor(getColor(R.color.text_primary))
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
            }
            val subTv = TextView(this).apply {
                text = suggestion.subtitle
                textSize = 12f
                setTextColor(getColor(R.color.text_secondary))
                maxLines = 2
                ellipsize = TextUtils.TruncateAt.END
            }
            row.addView(titleTv)
            row.addView(subTv)
            sheetBinding.containerSearchSuggestions.addView(row)
            if (index < suggestions.lastIndex) {
                sheetBinding.containerSearchSuggestions.addView(buildDividerView())
            }
        }
    }

    private fun buildLabeledPlaceQuickRow(
        point: LocationPoint,
        onSelected: () -> Unit
    ): LinearLayout {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(10), dp(4), dp(10))
            isClickable = true
            isFocusable = true
            val outValue = android.util.TypedValue()
            context.theme.resolveAttribute(android.R.attr.selectableItemBackground, outValue, true)
            setBackgroundResource(outValue.resourceId)
            setOnClickListener { onSelected() }
        }

        val labelPill = TextView(this).apply {
            text = point.label.orEmpty()
            textSize = 11.5f
            setTypeface(null, Typeface.BOLD)
            setTextColor(getColor(R.color.brand_primary))
            setPadding(dp(10), dp(4), dp(10), dp(4))
            setBackgroundResource(R.drawable.bg_label_pill)
        }

        val textCol = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(12)
            }
        }
        val titleTv = TextView(this).apply {
            text = point.name
            textSize = 14f
            setTypeface(null, Typeface.BOLD)
            setTextColor(getColor(R.color.text_primary))
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        val addressTv = TextView(this).apply {
            text = point.address
            textSize = 12f
            setTextColor(getColor(R.color.text_secondary))
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }
        textCol.addView(titleTv)
        textCol.addView(addressTv)

        row.addView(labelPill)
        row.addView(textCol)
        return row
    }

    private fun applySearchResult(point: LocationPoint) {
        when (activeSearchTarget) {
            SearchTarget.PICKUP -> viewModel.setPickup(point)
            SearchTarget.DROPOFF -> viewModel.setDropoff(point)
        }
    }

    private fun updateMapMarkers(pickup: LocationPoint?, dropoff: LocationPoint?) {
        val map = googleMap ?: return
        map.clear()

        val boundsBuilder = LatLngBounds.Builder()
        var pointCount = 0

        val pickupLatLng = pickup?.takeIf { it.hasValidCoordinates() }?.let { LatLng(it.latitude, it.longitude) }
        val dropoffLatLng = dropoff?.takeIf { it.hasValidCoordinates() }?.let { LatLng(it.latitude, it.longitude) }

        if (pickupLatLng != null && pickup != null) {
            map.addMarker(
                MarkerOptions()
                    .position(pickupLatLng)
                    .title(getString(R.string.marker_pickup_title, pickup.displayTitle()))
                    .draggable(true)
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN))
            )?.tag = SearchTarget.PICKUP
            boundsBuilder.include(pickupLatLng)
            pointCount++
        }

        if (dropoffLatLng != null && dropoff != null) {
            map.addMarker(
                MarkerOptions()
                    .position(dropoffLatLng)
                    .title(getString(R.string.marker_drop_title, dropoff.displayTitle()))
                    .draggable(true)
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_RED))
            )?.tag = SearchTarget.DROPOFF
            boundsBuilder.include(dropoffLatLng)
            pointCount++
        }

        if (pickupLatLng != null && dropoffLatLng != null) {
            map.addPolyline(
                PolylineOptions()
                    .add(pickupLatLng, dropoffLatLng)
                    .width(10f)
                    .color(getColor(R.color.brand_primary))
            )
        }

        when (pointCount) {
            1 -> {
                val target = pickupLatLng ?: dropoffLatLng ?: return
                map.animateCamera(CameraUpdateFactory.newLatLngZoom(target, 15f))
            }
            2 -> {
                runCatching {
                    map.animateCamera(CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), dp(24)))
                }
            }
        }
    }

    private fun showLogsDialog() {
        val logs = viewModel.uiState.value.automationState.logs
        val message = if (logs.isEmpty()) getString(R.string.automation_log_empty) else logs.joinToString("\n")
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.automation_log_title)
            .setMessage(message)
            .setPositiveButton(R.string.close, null)
            .show()
    }

    private fun showRecentLocationsDialog() {
        val recent = viewModel.uiState.value.recentLocations
        if (recent.isEmpty()) {
            Toast.makeText(this, getString(R.string.no_saved_locations), Toast.LENGTH_SHORT).show()
            return
        }

        val sheet = BottomSheetDialog(this)
        val sheetBinding = DialogSavedLocationsBinding.inflate(layoutInflater)

        fun renderItems(items: List<LocationPoint>) {
            if (items.isEmpty()) {
                sheet.dismiss()
                return
            }
            sheetBinding.tvSavedSubtitle.text = resources.getQuantityString(
                R.plurals.saved_locations_subtitle,
                items.size,
                items.size
            )
            sheetBinding.containerSavedLocations.removeAllViews()
            items.forEach { point ->
                val itemBinding = ItemSavedLocationBinding.inflate(
                    layoutInflater,
                    sheetBinding.containerSavedLocations,
                    false
                )
                val hasLabel = !point.label.isNullOrBlank()
                itemBinding.tvLocationBadge.text = if (hasLabel) point.label else getString(R.string.recent_badge)
                itemBinding.tvLocationBadge.setBackgroundResource(
                    if (hasLabel) R.drawable.bg_label_pill else R.drawable.bg_recent_pill
                )
                itemBinding.tvLocationBadge.setTextColor(
                    getColor(if (hasLabel) R.color.brand_primary else R.color.text_secondary)
                )
                itemBinding.tvLocationName.text = point.name
                itemBinding.tvLocationAddress.text = point.address
                itemBinding.btnEditLabel.text = getString(
                    if (hasLabel) R.string.edit_action else R.string.label_action
                )

                itemBinding.cardSavedLocation.setOnClickListener {
                    sheet.dismiss()
                    showSavedPlaceActionsDialog(point)
                }
                itemBinding.btnSetPickup.setOnClickListener {
                    sheet.dismiss()
                    viewModel.setPickup(point)
                }
                itemBinding.btnSetDropoff.setOnClickListener {
                    sheet.dismiss()
                    viewModel.setDropoff(point)
                }
                itemBinding.btnEditLabel.setOnClickListener {
                    sheet.dismiss()
                    showEditLabelDialog(point)
                }
                itemBinding.btnDeletePlace.setOnClickListener {
                    viewModel.deleteSavedLocation(point)
                    Toast.makeText(
                        this,
                        getString(R.string.deleted_place_format, point.displayTitle()),
                        Toast.LENGTH_SHORT
                    ).show()
                    renderItems(items.filterNot { it == point })
                }

                sheetBinding.containerSavedLocations.addView(itemBinding.root)
            }
        }

        sheetBinding.btnClearSaved.setOnClickListener {
            sheet.dismiss()
            viewModel.clearSavedLocations()
        }

        renderItems(recent)
        sheet.setContentView(sheetBinding.root)
        sheet.show()
    }

    private fun formatScanAppsSummary(
        preferred: Set<RideProvider>,
        scanTargetCount: Int
    ): String {
        val total = RideProvider.entries.size
        return if (preferred.size == total) {
            getString(R.string.scan_apps_summary_all, total, scanTargetCount)
        } else {
            val names = RideProvider.entries.filter { it in preferred }.joinToString(", ") { it.displayName }
            getString(R.string.scan_apps_summary_selected, names, scanTargetCount)
        }
    }

    private fun showScanAppsPreferenceDialog() {
        val state = viewModel.uiState.value
        val installedByProvider = state.installedProviders
        val draftSelected = state.preferredScanProviders.toMutableSet()

        val sheet = BottomSheetDialog(this)
        val sheetBinding = DialogScanAppsBinding.inflate(layoutInflater)
        val switchesByProvider = mutableMapOf<RideProvider, com.google.android.material.materialswitch.MaterialSwitch>()
        val statusByProvider = mutableMapOf<RideProvider, TextView>()
        var suppressSwitchEvents = false

        fun updateRowVisuals() {
            RideProvider.entries.forEach { provider ->
                val isSelected = provider in draftSelected
                val isInstalled = installedByProvider[provider] == true
                switchesByProvider[provider]?.let { sw ->
                    if (sw.isChecked != isSelected) {
                        suppressSwitchEvents = true
                        sw.isChecked = isSelected
                        suppressSwitchEvents = false
                    }
                }
                statusByProvider[provider]?.text = getString(
                    when {
                        isInstalled && isSelected -> R.string.app_status_installed_included
                        isInstalled -> R.string.app_status_installed_skipped
                        isSelected -> R.string.app_status_not_installed_selected
                        else -> R.string.app_status_not_installed
                    }
                )
            }
            val selectedCount = draftSelected.size
            val installedSelected = draftSelected.count { installedByProvider[it] == true }
            sheetBinding.tvScanAppsSheetSubtitle.text = getString(
                R.string.scan_apps_sheet_subtitle,
                selectedCount,
                RideProvider.entries.size,
                installedSelected
            )
        }

        fun toggleProvider(provider: RideProvider, checked: Boolean) {
            if (!checked && draftSelected.size <= 1 && provider in draftSelected) {
                Toast.makeText(this, getString(R.string.keep_one_app_toast), Toast.LENGTH_SHORT).show()
                updateRowVisuals()
                return
            }
            if (checked) draftSelected.add(provider) else draftSelected.remove(provider)
            updateRowVisuals()
        }

        RideProvider.entries.forEach { provider ->
            val optionBinding = ItemScanAppOptionBinding.inflate(
                layoutInflater,
                sheetBinding.containerScanAppOptions,
                false
            )
            optionBinding.viewBrandDot.setBackgroundColor(providerBrandColor(provider))
            optionBinding.tvAppName.text = provider.displayName
            optionBinding.switchIncludeApp.isChecked = provider in draftSelected

            switchesByProvider[provider] = optionBinding.switchIncludeApp
            statusByProvider[provider] = optionBinding.tvAppStatus

            optionBinding.switchIncludeApp.setOnCheckedChangeListener { _, isChecked ->
                if (!suppressSwitchEvents) {
                    toggleProvider(provider, isChecked)
                }
            }
            optionBinding.cardScanAppOption.setOnClickListener {
                toggleProvider(provider, provider !in draftSelected)
            }

            sheetBinding.containerScanAppOptions.addView(optionBinding.root)
        }

        sheetBinding.btnSelectAllScanApps.setOnClickListener {
            draftSelected.clear()
            draftSelected.addAll(RideProvider.entries)
            updateRowVisuals()
        }
        sheetBinding.btnCancelScanApps.setOnClickListener { sheet.dismiss() }
        sheetBinding.btnSaveScanApps.setOnClickListener {
            viewModel.setPreferredScanProviders(draftSelected.toSet())
            sheet.dismiss()
        }

        updateRowVisuals()
        sheet.setContentView(sheetBinding.root)
        sheet.show()
    }

    private data class PickerOption<T>(
        val value: T,
        val title: String,
        val subtitle: String? = null
    )

    private fun <T> showOptionPickerSheet(
        title: String,
        subtitle: String,
        options: List<PickerOption<T>>,
        selectedValue: T,
        onSelected: (T) -> Unit
    ) {
        val sheet = BottomSheetDialog(this)
        val sheetBinding = DialogAppearanceBinding.inflate(layoutInflater)
        sheetBinding.tvOptionSheetTitle.text = title
        sheetBinding.tvOptionSheetSubtitle.text = subtitle

        options.forEach { option ->
            val optionBinding = ItemAppearanceOptionBinding.inflate(
                layoutInflater,
                sheetBinding.containerAppearanceOptions,
                false
            )
            val isSelected = option.value == selectedValue
            optionBinding.tvOptionTitle.text = option.title
            if (option.subtitle.isNullOrBlank()) {
                optionBinding.tvOptionSubtitle.visibility = View.GONE
            } else {
                optionBinding.tvOptionSubtitle.visibility = View.VISIBLE
                optionBinding.tvOptionSubtitle.text = option.subtitle
            }
            optionBinding.tvSelectedBadge.visibility = if (isSelected) View.VISIBLE else View.GONE
            optionBinding.cardAppearanceOption.strokeColor = getColor(
                if (isSelected) R.color.brand_primary else R.color.brand_outline
            )
            optionBinding.cardAppearanceOption.strokeWidth = dp(if (isSelected) 2 else 1)

            optionBinding.cardAppearanceOption.setOnClickListener {
                sheet.dismiss()
                if (!isSelected) {
                    onSelected(option.value)
                }
            }
            sheetBinding.containerAppearanceOptions.addView(optionBinding.root)
        }

        sheet.setContentView(sheetBinding.root)
        sheet.show()
    }

    private fun showAppearanceDialog() {
        val currentMode = viewModel.uiState.value.appearanceMode
        val options = AppAppearanceMode.entries.map { mode ->
            PickerOption(
                value = mode,
                title = mode.localizedLabel(this),
                subtitle = mode.localizedDescription(this)
            )
        }
        showOptionPickerSheet(
            title = getString(R.string.appearance_label),
            subtitle = getString(R.string.appearance_subtitle),
            options = options,
            selectedValue = currentMode
        ) { mode ->
            viewModel.setAppearanceMode(mode)
            RideSyncApp.applyAppearanceMode(mode)
        }
    }

    private fun showLanguageDialog() {
        if (!viewModel.canSwitchLanguage()) {
            Toast.makeText(this, getString(R.string.language_switch_blocked_busy), Toast.LENGTH_SHORT).show()
            return
        }
        val currentTag = AppLanguageCatalog.resolveTag(viewModel.uiState.value.languageTag)
        val options = AppLanguageCatalog.supported.map { language ->
            PickerOption(
                value = language.tag,
                title = language.nativeName,
                subtitle = null
            )
        }
        showOptionPickerSheet(
            title = getString(R.string.language_label),
            subtitle = getString(R.string.language_subtitle),
            options = options,
            selectedValue = currentTag
        ) { tag ->
            if (!viewModel.canSwitchLanguage()) {
                Toast.makeText(this, getString(R.string.language_switch_blocked_busy), Toast.LENGTH_SHORT).show()
                return@showOptionPickerSheet
            }
            if (viewModel.setLanguageTag(tag)) {
                RideSyncApp.applyLanguageTag(tag)
            }
        }
    }

    private fun showSavedPlaceActionsDialog(chosen: LocationPoint) {
        val actions = arrayOf(
            getString(R.string.action_set_dropoff),
            getString(R.string.action_set_pickup),
            if (chosen.label.isNullOrBlank()) getString(R.string.action_add_label)
            else getString(R.string.action_edit_label_format, chosen.label),
            getString(R.string.action_delete_place)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(chosen.displayTitle())
            .setItems(actions) { _, index ->
                when (index) {
                    0 -> viewModel.setDropoff(chosen)
                    1 -> viewModel.setPickup(chosen)
                    2 -> showEditLabelDialog(chosen)
                    3 -> {
                        viewModel.deleteSavedLocation(chosen)
                        Toast.makeText(
                            this,
                            getString(R.string.deleted_place_format, chosen.displayTitle()),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun showEditLabelDialog(point: LocationPoint) {
        val density = resources.displayMetrics.density
        val padH = (20 * density).toInt()
        val padV = (8 * density).toInt()

        val input = EditText(this).apply {
            hint = getString(R.string.label_input_hint)
            setText(point.label.orEmpty())
            setSelection(text.length)
        }

        val presets = listOf(
            getString(R.string.label_preset_home),
            getString(R.string.label_preset_work),
            getString(R.string.label_preset_gym),
            getString(R.string.label_preset_airport)
        )
        val chipGroup = ChipGroup(this).apply {
            isSingleSelection = false
            presets.forEach { preset ->
                val chip = Chip(this@MainActivity).apply {
                    text = preset
                    setOnClickListener {
                        input.setText(preset)
                        input.setSelection(preset.length)
                    }
                }
                addView(chip)
            }
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, 0)
            addView(chipGroup)
            addView(input)
        }

        val builder = MaterialAlertDialogBuilder(this)
            .setTitle(R.string.label_dialog_title)
            .setMessage(point.name)
            .setView(container)
            .setPositiveButton(R.string.save, null)
            .setNegativeButton(R.string.cancel, null)

        if (!point.label.isNullOrBlank()) {
            builder.setNeutralButton(R.string.remove_label) { _, _ ->
                viewModel.labelSavedLocation(point, null)
            }
        }
        val dialog = builder.create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val error = viewModel.labelSavedLocation(point, input.text.toString())
                if (error != null) {
                    input.error = error.resolve(this)
                } else {
                    dialog.dismiss()
                }
            }
        }
        dialog.show()
    }

    private fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
        val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
        return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
    }

    private fun isDeviceLocationEnabled(): Boolean {
        val locationManager = getSystemService(LocationManager::class.java) ?: return false
        return LocationManagerCompat.isLocationEnabled(locationManager)
    }

    private fun ensureLocationEnabled(action: LocationAction) {
        if (!hasLocationPermission()) {
            pendingLocationAction = action
            isPermissionPromptActive = true
            AppTelemetry.trackPermissionRequested("location")
            locationPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
            return
        }
        ensureDeviceLocationEnabled(action)
    }

    private fun ensureDeviceLocationEnabled(action: LocationAction) {
        val locationRequest = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 10_000L).build()
        val settingsRequest = LocationSettingsRequest.Builder()
            .addLocationRequest(locationRequest)
            .setAlwaysShow(true)
            .build()

        LocationServices.getSettingsClient(this)
            .checkLocationSettings(settingsRequest)
            .addOnSuccessListener {
                pendingLocationAction = LocationAction.NONE
                enableMyLocationLayerIfPermitted()
                runLocationAction(action)
            }
            .addOnFailureListener { exception ->
                if (exception is ResolvableApiException) {
                    try {
                        pendingLocationAction = action
                        isPermissionPromptActive = true
                        locationSettingsLauncher.launch(
                            IntentSenderRequest.Builder(exception.resolution).build()
                        )
                    } catch (_: Exception) {
                        isPermissionPromptActive = false
                        pendingLocationAction = LocationAction.NONE
                        if (!isDeviceLocationEnabled()) {
                            viewModel.reportBannerType(MapsUiBannerType.GPS_DISABLED)
                            showLocationSettingsFallbackDialog()
                        }
                    }
                } else {
                    pendingLocationAction = LocationAction.NONE
                    if (!isDeviceLocationEnabled()) {
                        viewModel.reportBannerType(MapsUiBannerType.GPS_DISABLED)
                        showLocationSettingsFallbackDialog()
                    }
                }
            }
    }

    private fun runLocationAction(action: LocationAction) {
        when (action) {
            LocationAction.LAUNCH_AUTO_FILL_SAVED -> viewModel.autoFillClosestPickupFromCurrentLocation()
            LocationAction.FETCH_EXACT_GPS -> viewModel.fetchCurrentLocationAsPickup()
            LocationAction.NONE -> Unit
        }
    }

    private fun handleScanTrigger(provider: RideProvider?) {
        val status = if (provider == null) {
            viewModel.checkScanAllPrerequisites()
        } else {
            viewModel.checkProviderScanPrerequisites(provider)
        }
        when (status) {
            MainViewModel.ScanAllStartStatus.ACCESSIBILITY_REQUIRED -> {
                val ftueState = viewModel.uiState.value.ftueState
                if (!ftueState.firstComparisonCompleted &&
                    ftueState.accessibilityDisclosureStatus == FtueConsentStatus.DECLINED
                ) {
                    if (provider != null) {
                        viewModel.scanProviderFare(provider)
                    } else {
                        val launched = viewModel.openBestEstimateProviderDirect()
                        if (launched == null) {
                            Toast.makeText(
                                this,
                                getString(R.string.ftue_first_scan_banner_no_auto),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                    viewModel.markFirstComparisonCompleted()
                    return
                }
                pendingScanAction = if (provider == null) {
                    PendingScanAction.ScanAll
                } else {
                    PendingScanAction.SingleProvider(provider)
                }
                openAccessibilityFtuGuide()
            }
            MainViewModel.ScanAllStartStatus.STARTED -> {
                executeScan(provider)
            }
            else -> Unit
        }
    }

    private fun executeScan(provider: RideProvider?) {
        if (provider == null) {
            showScanAllInterstitialThenStart()
        } else {
            viewModel.scanProviderFare(provider)
        }
    }

    private fun openAccessibilityFtuGuide() {
        awaitingAccessibilityGuideReturn = true
        startActivity(Intent(this, AccessibilityGuideActivity::class.java))
    }

    private fun consumePendingScanAfterAccessibilityReturn() {
        if (!awaitingAccessibilityGuideReturn) return
        awaitingAccessibilityGuideReturn = false
        val action = pendingScanAction
        pendingScanAction = null
        if (action != null && MainViewModel.isAccessibilityServiceEnabled(this)) {
            Toast.makeText(this, getString(R.string.accessibility_enabled_toast), Toast.LENGTH_SHORT).show()
            when (action) {
                PendingScanAction.ScanAll -> executeScan(null)
                is PendingScanAction.SingleProvider -> executeScan(action.provider)
            }
        }
    }

    private fun showLocationSettingsFallbackDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.enable_location_title)
            .setMessage(R.string.enable_location_message)
            .setPositiveButton(R.string.open_settings) { _, _ ->
                startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    @Suppress("MissingPermission")
    private fun enableMyLocationLayerIfPermitted() {
        if (hasLocationPermission()) {
            googleMap?.isMyLocationEnabled = true
        }
    }

    private fun applySystemBarInsets() {
        val baseTopPad = (8 * resources.displayMetrics.density).toInt()

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            statusBarTopInsetPx = bars.top
            navBarBottomInsetPx = bars.bottom
            binding.topMapOverlay.updatePadding(top = baseTopPad + bars.top)
            binding.layoutCollapsedMapInner.updatePadding(top = bars.top + dp(6))
            binding.spotlightTourOverlay.setSafeInsets(bars.top, bars.bottom)
            updateBottomBarInsets()
            windowInsets
        }

        binding.topMapOverlay.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            val overlayBottom = view.bottom
            if (overlayBottom > 0 && overlayBottom != mapTopPaddingPx) {
                mapTopPaddingPx = overlayBottom
                updateMapViewportPadding()
            }
        }

        binding.cardPinAdjustBar.addOnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            val bottomMargin = (view.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0
            val barHeight = if (isPinAdjustMode) view.height + bottomMargin + dp(6) else 0
            if (barHeight != mapBottomPaddingPx) {
                mapBottomPaddingPx = barHeight
                updateMapViewportPadding()
            }
        }
    }

    private fun setExpandedMapMode(expanded: Boolean) {
        if (expanded) {
            setMapCollapsedForScroll(collapsed = false, animate = false)
        }
        binding.scrollControls.visibility = if (expanded) View.GONE else View.VISIBLE
        val rootLayout = binding.root as? ConstraintLayout ?: return
        ConstraintSet().apply {
            clone(rootLayout)
            clear(R.id.mapContainer, ConstraintSet.BOTTOM)
            if (expanded) {
                connect(
                    R.id.mapContainer,
                    ConstraintSet.BOTTOM,
                    R.id.adBannerContainer,
                    ConstraintSet.TOP
                )
            } else {
                connect(
                    R.id.mapContainer,
                    ConstraintSet.BOTTOM,
                    R.id.guidelineMapSplit,
                    ConstraintSet.TOP
                )
            }
            applyTo(rootLayout)
        }
        updateBottomBarInsets()
    }

    private fun enterPinAdjustMode(target: SearchTarget) {
        isPinAdjustMode = true
        activePinTarget = target
        pendingPinPoint = null

        binding.btnAdjustPins.text = getString(R.string.done)
        binding.pinCrosshairContainer.visibility = View.VISIBLE
        binding.cardPinAdjustBar.visibility = View.VISIBLE
        setExpandedMapMode(true)

        val isPickup = target == SearchTarget.PICKUP
        binding.btnTogglePinTarget.text = getString(
            if (isPickup) R.string.pin_target_pickup else R.string.pin_target_drop
        )
        binding.btnConfirmPin.text = getString(
            if (isPickup) R.string.set_pickup else R.string.set_drop
        )
        val pinColor = Color.parseColor(if (isPickup) "#16A34A" else "#DC2626")
        ImageViewCompat.setImageTintList(binding.ivCrosshairPin, ColorStateList.valueOf(pinColor))

        val existing = if (isPickup) viewModel.uiState.value.pickup else viewModel.uiState.value.dropoff
        val fallback = if (isPickup) viewModel.uiState.value.dropoff else viewModel.uiState.value.pickup
        val focusPoint = existing ?: fallback

        binding.mapContainer.post {
            if (!isPinAdjustMode) return@post
            updateMapViewportPadding()
            googleMap?.let { map ->
                if (focusPoint != null) {
                    val targetLatLng = LatLng(focusPoint.latitude, focusPoint.longitude)
                    val targetZoom = map.cameraPosition.zoom.coerceAtLeast(16f)
                    map.animateCamera(CameraUpdateFactory.newLatLngZoom(targetLatLng, targetZoom))
                    refreshPinPreview(targetLatLng)
                } else {
                    refreshPinPreview(map.cameraPosition.target)
                }
            }
        }
    }

    private fun exitPinAdjustMode() {
        isPinAdjustMode = false
        pinResolveJob?.cancel()
        pendingPinPoint = null
        mapBottomPaddingPx = 0

        binding.btnAdjustPins.text = getString(R.string.adjust_pin)
        binding.pinCrosshairContainer.visibility = View.GONE
        binding.cardPinAdjustBar.visibility = View.GONE
        setExpandedMapMode(false)

        binding.mapContainer.post {
            updateMapViewportPadding()
            updateMapMarkers(viewModel.uiState.value.pickup, viewModel.uiState.value.dropoff)
        }
    }

    private fun refreshPinPreview(latLng: LatLng) {
        val coordText = "${"%.5f".format(latLng.latitude)}, ${"%.5f".format(latLng.longitude)}"
        val prefix = getString(
            if (activePinTarget == SearchTarget.PICKUP) R.string.pin_target_pickup else R.string.pin_target_drop
        )
        binding.tvPinPreview.text = getString(R.string.pin_moving_coords_format, prefix, coordText)

        pinResolveJob?.cancel()
        pinResolveJob = lifecycleScope.launch {
            val resolved = viewModel.resolveMapPin(
                latitude = latLng.latitude,
                longitude = latLng.longitude,
                fallbackTitle = getString(
                    if (activePinTarget == SearchTarget.PICKUP) R.string.pinned_pickup else R.string.pinned_drop
                )
            )
            pendingPinPoint = resolved
            binding.tvPinPreview.text = resolved.address.ifBlank { resolved.name }
        }
    }

    private fun confirmCurrentMapPin() {
        val map = googleMap ?: return
        val targetLatLng = map.cameraPosition.target
        val targetMode = activePinTarget
        val resolved = pendingPinPoint?.takeIf {
            kotlin.math.abs(it.latitude - targetLatLng.latitude) < 0.0001 &&
                kotlin.math.abs(it.longitude - targetLatLng.longitude) < 0.0001
        }

        if (resolved != null) {
            if (targetMode == SearchTarget.PICKUP) {
                viewModel.setPickup(resolved)
            } else {
                viewModel.setDropoff(resolved)
            }
        } else {
            if (targetMode == SearchTarget.PICKUP) {
                viewModel.updatePickupFromPin(targetLatLng.latitude, targetLatLng.longitude)
            } else {
                viewModel.updateDropoffFromPin(targetLatLng.latitude, targetLatLng.longitude)
            }
        }

        Toast.makeText(
            this,
            getString(
                if (targetMode == SearchTarget.PICKUP) R.string.pickup_pin_updated else R.string.drop_pin_updated
            ),
            Toast.LENGTH_SHORT
        ).show()
        exitPinAdjustMode()
    }

    private fun updateBottomBarInsets() {
        val baseBottomPadding = dp(10)
        val bannerVisible = binding.adBannerContainer.visibility == View.VISIBLE
        if (bannerVisible) {
            binding.adBannerContainer.updatePadding(bottom = navBarBottomInsetPx)
            binding.scrollControls.updatePadding(bottom = baseBottomPadding)
        } else {
            binding.scrollControls.updatePadding(bottom = baseBottomPadding + navBarBottomInsetPx)
        }
        binding.cardPinAdjustBar.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = dp(10) + if (!bannerVisible && isPinAdjustMode) navBarBottomInsetPx else 0
        }
    }

    private fun loadAdsAfterSdkInit() {
        lifecycleScope.launch {
            RideSyncApp.awaitAdsInitialized()
            if (isFinishing || isDestroyed) return@launch
            setupBottomBannerAd()
            loadScanAllInterstitialAd()
        }
    }

    private fun setupBottomBannerAd() {
        if (!RideSyncApp.isAdsInitialized() || bannerAdView != null) return
        binding.adBannerContainer.post {
            if (isFinishing || isDestroyed || bannerAdView != null) return@post
            val density = resources.displayMetrics.density
            val containerWidthPx = binding.adBannerContainer.width
                .takeIf { it > 0 }
                ?: resources.displayMetrics.widthPixels
            val adWidthDp = (containerWidthPx / density).toInt().coerceAtLeast(320)
            val adSize = AdSize.getCurrentOrientationAnchoredAdaptiveBannerAdSize(this, adWidthDp)

            val adView = AdView(this).apply {
                adUnitId = BuildConfig.ADMOB_BANNER_AD_UNIT_ID
                setAdSize(adSize)
                adListener = object : AdListener() {
                    override fun onAdLoaded() {
                        binding.adBannerContainer.visibility = View.VISIBLE
                        updateBottomBarInsets()
                    }

                    override fun onAdFailedToLoad(error: LoadAdError) {
                        binding.adBannerContainer.visibility = View.GONE
                        updateBottomBarInsets()
                    }
                }
            }
            binding.adBannerContainer.removeAllViews()
            binding.adBannerContainer.addView(adView)
            bannerAdView = adView
            adView.loadAd(AdRequest.Builder().build())
        }
    }

    private fun loadScanAllInterstitialAd() {
        if (!RideSyncApp.isAdsInitialized() || isLoadingInterstitialAd || scanAllInterstitialAd != null) return
        isLoadingInterstitialAd = true
        InterstitialAd.load(
            this,
            BuildConfig.ADMOB_INTERSTITIAL_AD_UNIT_ID,
            AdRequest.Builder().build(),
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    isLoadingInterstitialAd = false
                    if (isFinishing || isDestroyed) return
                    scanAllInterstitialAd = ad
                }

                override fun onAdFailedToLoad(error: LoadAdError) {
                    isLoadingInterstitialAd = false
                    scanAllInterstitialAd = null
                    Log.w("RideSyncAds", "Interstitial load failed (${error.code}): ${error.message}")
                }
            }
        )
    }

    private fun showScanAllInterstitialThenStart() {
        if (FtuePolicy.shouldBlockInterstitialAd(viewModel.uiState.value.ftueState)) {
            viewModel.scanAllApps()
            return
        }
        val ad = scanAllInterstitialAd
        if (ad == null) {
            viewModel.scanAllApps()
            loadScanAllInterstitialAd()
            return
        }
        scanAllInterstitialAd = null
        isInterstitialShowing = true
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                ad.fullScreenContentCallback = null
                isInterstitialShowing = false
                if (!isFinishing && !isDestroyed) {
                    loadScanAllInterstitialAd()
                    viewModel.scanAllApps()
                }
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                ad.fullScreenContentCallback = null
                isInterstitialShowing = false
                Log.w("RideSyncAds", "Interstitial show failed (${adError.code}): ${adError.message}")
                if (!isFinishing && !isDestroyed) {
                    loadScanAllInterstitialAd()
                    viewModel.scanAllApps()
                }
            }
        }
        ad.show(this)
    }

    private fun updateMapViewportPadding() {
        val effectiveBottom = if (isPinAdjustMode) mapBottomPaddingPx else 0
        googleMap?.setPadding(0, mapTopPaddingPx, 0, effectiveBottom)
        binding.pinCrosshairContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = mapTopPaddingPx
            bottomMargin = effectiveBottom
        }
    }

    private fun refreshFtueFromViewModel(): FtueState {
        val hasFine = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        return viewModel.refreshFtueState(hasFineLocation = hasFine, hasCoarseLocation = hasCoarse)
    }

    private fun renderFtueGuideBanner(state: MainUiState) {
        val summary = state.bestQuoteSummary
        if (showCompletedComparisonBannerInSession && summary?.liveFareText != null) {
            binding.tvFtueGuideBanner.visibility = View.VISIBLE
            binding.tvFtueGuideBanner.setTextColor(getColor(R.color.status_success_fg))
            binding.tvFtueGuideBanner.setBackgroundColor(getColor(R.color.status_success_bg))
            binding.tvFtueGuideBanner.text = getString(
                R.string.ftue_first_comparison_done_banner,
                summary.category.fullLabel(this),
                summary.provider.displayName,
                summary.liveFareText
            )
            return
        }

        if (state.ftueState.onboardingDismissed && !state.ftueState.firstComparisonCompleted) {
            binding.tvFtueGuideBanner.visibility = View.VISIBLE
            binding.tvFtueGuideBanner.setTextColor(getColor(R.color.text_primary))
            binding.tvFtueGuideBanner.setBackgroundColor(getColor(R.color.pill_label_bg))
            binding.tvFtueGuideBanner.text = if (state.isAccessibilityEnabled) {
                getString(R.string.ftue_first_scan_banner_ready)
            } else {
                getString(R.string.ftue_first_scan_banner_no_auto)
            }
            return
        }

        binding.tvFtueGuideBanner.visibility = View.GONE
    }

    private fun showReplayTutorialDialog() {
        val options = arrayOf(
            getString(R.string.replay_choice_tour),
            getString(R.string.replay_choice_full)
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.replay_choice_title)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> {
                        if (isPinAdjustMode) exitPinAdjustMode()
                        binding.root.post { maybeStartContextualTour(forceReplay = true) }
                    }
                    1 -> {
                        binding.spotlightTourOverlay.dismiss()
                        viewModel.prepareFullOnboardingReplay()
                        pendingReplayTourAfterOnboarding = true
                        isOnboardingActive = true
                        onboardingLauncher.launch(
                            Intent(this, OnboardingActivity::class.java)
                                .putExtra(OnboardingActivity.EXTRA_REPLAY, true)
                        )
                    }
                }
            }
            .setNegativeButton(R.string.cancel, null)
            .show()
    }

    private fun maybeStartContextualTour(forceReplay: Boolean) {
        if (isFinishing || isDestroyed || isPinAdjustMode || isOnboardingActive) return
        val state = viewModel.uiState.value
        val tourContext = FtueTourContext(
            hasPickup = state.pickup != null,
            hasDropoff = state.dropoff != null,
            hasMultipleCategoriesOrChanged = state.selectedCategories.size > 1 ||
                state.selectedCategory != RideCategory.AUTO,
            hasSavedPlaces = state.recentLocations.isNotEmpty(),
            hasLiveQuotes = state.bestQuoteSummary?.liveFareText != null
        )
        val steps = FtuePolicy.buildTourSteps(tourContext, isReplay = forceReplay)
        if (steps.isEmpty()) {
            viewModel.completeProductTour()
            return
        }
        ftueTourSteps = steps
        ftueTourIndex = 0
        setMapCollapsedForScroll(collapsed = false, animate = false)
        viewModel.startProductTour()
        showCurrentTourStep()
    }

    private fun showCurrentTourStep() {
        while (ftueTourIndex < ftueTourSteps.size) {
            val stepId = ftueTourSteps[ftueTourIndex]
            val targetInfo = resolveTourTarget(stepId)
            val targetView = targetInfo?.first
            if (targetView == null || targetView.visibility != View.VISIBLE || targetView.width == 0) {
                ftueTourIndex++
                continue
            }
            val (_, titleRes, descRes) = targetInfo
            val currentIdx = ftueTourIndex
            val total = ftueTourSteps.size
            scrollTargetIntoView(targetView) {
                if (isFinishing || isDestroyed || isOnboardingActive) return@scrollTargetIntoView
                binding.spotlightTourOverlay.showStep(
                    targetView = targetView,
                    title = getString(titleRes),
                    description = getString(descRes),
                    stepIndex = currentIdx,
                    totalSteps = total,
                    isLastStep = currentIdx == total - 1,
                    onNext = {
                        ftueTourIndex++
                        if (ftueTourIndex >= ftueTourSteps.size) {
                            binding.spotlightTourOverlay.dismiss()
                            viewModel.completeProductTour()
                        } else {
                            showCurrentTourStep()
                        }
                    },
                    onSkip = {
                        binding.spotlightTourOverlay.dismiss()
                        viewModel.skipProductTour()
                    }
                )
            }
            return
        }
        binding.spotlightTourOverlay.dismiss()
        viewModel.completeProductTour()
    }

    private fun resolveTourTarget(stepId: FtueTourStepId): Triple<View, Int, Int>? = when (stepId) {
        FtueTourStepId.PICKUP -> Triple(
            binding.tvPickup,
            R.string.tour_pickup_title,
            R.string.tour_pickup_desc
        )
        FtueTourStepId.DROPOFF -> Triple(
            binding.tvDropoff,
            R.string.tour_dropoff_title,
            R.string.tour_dropoff_desc
        )
        FtueTourStepId.CATEGORY -> Triple(
            binding.chipGroupCategory,
            R.string.tour_category_title,
            R.string.tour_category_desc
        )
        FtueTourStepId.PROVIDERS -> Triple(
            binding.btnScanAppPrefsShortcut,
            R.string.tour_providers_title,
            R.string.tour_providers_desc
        )
        FtueTourStepId.SCAN_ALL -> Triple(
            binding.btnScanAll,
            R.string.tour_scan_title,
            R.string.tour_scan_desc
        )
        FtueTourStepId.RESULTS_AND_CHEAPEST -> Triple(
            binding.containerProviders,
            R.string.tour_results_title,
            R.string.tour_results_desc
        )
        FtueTourStepId.SAVED_PLACES -> Triple(
            binding.btnRecentLocations,
            R.string.tour_saved_title,
            R.string.tour_saved_desc
        )
    }

    private fun requestMapInitialization() {
        if (!RideSyncApp.hasConfiguredMapsKey()) {
            viewModel.reportMapUnavailable(
                MapsUiBannerType.PERMANENT_CONFIG_ISSUE,
                FailureClassification.CONFIGURATION,
                isPermanent = true
            )
            return
        }
        val playStatus = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this)
        if (playStatus != ConnectionResult.SUCCESS) {
            viewModel.reportMapUnavailable(
                MapsUiBannerType.PLAY_SERVICES_UNAVAILABLE,
                FailureClassification.SERVICE_UNAVAILABLE,
                isPermanent = !GoogleApiAvailability.getInstance().isUserResolvableError(playStatus)
            )
            return
        }
        try {
            MapsInitializer.initialize(applicationContext)
        } catch (_: Exception) {
            viewModel.reportMapUnavailable(
                MapsUiBannerType.MAPS_UNAVAILABLE,
                FailureClassification.CONFIGURATION,
                isPermanent = true
            )
            return
        }

        if (googleMap != null) {
            viewModel.reportMapReady()
            return
        }

        val mapFragment = supportFragmentManager.findFragmentById(R.id.mapFragment) as? SupportMapFragment
        if (mapFragment == null) {
            viewModel.reportMapUnavailable(MapsUiBannerType.MAPS_UNAVAILABLE)
            return
        }
        mapFragment.getMapAsync(this)

        mapLoadTimeoutJob?.cancel()
        mapLoadTimeoutJob = lifecycleScope.launch {
            delay(MAP_LOAD_TIMEOUT_MS)
            if (googleMap == null && !isFinishing && !isDestroyed) {
                val bannerType = if (isCurrentlyOnline()) {
                    MapsUiBannerType.MAPS_UNAVAILABLE
                } else {
                    MapsUiBannerType.NETWORK_UNAVAILABLE
                }
                viewModel.reportMapUnavailable(
                    bannerType,
                    if (isCurrentlyOnline()) FailureClassification.TIMEOUT else FailureClassification.NETWORK
                )
            }
        }
    }

    private fun applyMapAvailabilityUi(state: MainUiState) {
        val available = state.isMapAvailable
        binding.btnAdjustPins.visibility = if (available) View.VISIBLE else View.GONE
        if (!available && isPinAdjustMode) {
            exitPinAdjustMode()
        }
        if (lastAppliedMapAvailable == available) return
        lastAppliedMapAvailable = available

        if (!available) {
            setMapCollapsedForScroll(collapsed = false, animate = false)
        }
        binding.mapFragment.visibility = if (available) View.VISIBLE else View.GONE
        if (!isPinAdjustMode) {
            val rootLayout = binding.root as? ConstraintLayout ?: return
            ConstraintSet().apply {
                clone(rootLayout)
                clear(R.id.mapContainer, ConstraintSet.BOTTOM)
                clear(R.id.scrollControls, ConstraintSet.TOP)
                if (available) {
                    constrainHeight(R.id.mapContainer, 0)
                    connect(R.id.mapContainer, ConstraintSet.BOTTOM, R.id.guidelineMapSplit, ConstraintSet.TOP)
                    connect(R.id.scrollControls, ConstraintSet.TOP, R.id.guidelineMapSplit, ConstraintSet.BOTTOM)
                } else {
                    constrainHeight(R.id.mapContainer, ConstraintSet.WRAP_CONTENT)
                    connect(R.id.scrollControls, ConstraintSet.TOP, R.id.mapContainer, ConstraintSet.BOTTOM)
                }
                applyTo(rootLayout)
            }
        }
    }

    private fun renderMapsFallbackBanner(state: MainUiState) {
        val banner: MapsBannerUi? = state.mapsBanner
        if (banner == null) {
            binding.cardMapsFallbackBanner.visibility = View.GONE
            return
        }
        binding.cardMapsFallbackBanner.visibility = View.VISIBLE
        binding.tvMapsFallbackMessage.text = getString(banner.messageResId)

        binding.btnFallbackRetry.visibility = if (banner.showRetry) View.VISIBLE else View.GONE
        binding.btnFallbackManual.visibility = if (banner.showEnterManually) View.VISIBLE else View.GONE
        binding.btnFallbackSaved.visibility = if (banner.showUseSaved) View.VISIBLE else View.GONE
        binding.btnFallbackEnableLocation.visibility = if (banner.showEnableLocation) View.VISIBLE else View.GONE
        val showReport = banner.type != MapsUiBannerType.DISTANCE_UNAVAILABLE
        binding.btnFallbackReportProblem.visibility = if (showReport) View.VISIBLE else View.GONE
        binding.btnFallbackReportProblem.setOnClickListener {
            val cat = when (banner.type) {
                MapsUiBannerType.PARTIAL_RESULTS -> FeedbackCategory.PROVIDER_INTEGRATION
                else -> FeedbackCategory.LOCATION_OR_MAP
            }
            openFeedbackSheet(
                mode = FeedbackEntryMode.REPORT_PROBLEM,
                preselectedCategory = cat,
                explicitErrorCategory = banner.type.name
            )
        }

        binding.btnFallbackRetry.setOnClickListener {
            AppTelemetry.trackMapErrorRetry(banner.type.name, retryCount = 1)
            viewModel.onConnectivityChanged(isCurrentlyOnline())
            if (viewModel.retryMapsAndLocation()) {
                requestMapInitialization()
            } else if (!isCurrentlyOnline()) {
                Toast.makeText(this, getString(R.string.maps_error_network_unavailable), Toast.LENGTH_SHORT).show()
            }
            if (state.pickup == null && hasLocationPermission() && isDeviceLocationEnabled()) {
                viewModel.fetchCurrentLocationAsPickup()
            }
        }
        binding.btnFallbackManual.setOnClickListener {
            val target = if (viewModel.uiState.value.pickup == null) SearchTarget.PICKUP else SearchTarget.DROPOFF
            openLocationSearch(target)
        }
        binding.btnFallbackSaved.setOnClickListener {
            showRecentLocationsDialog()
        }
        binding.btnFallbackEnableLocation.setOnClickListener {
            ensureLocationEnabled(LocationAction.FETCH_EXACT_GPS)
        }
    }

    private fun bannerMessageForType(type: MapsUiBannerType): String = when (type) {
        MapsUiBannerType.MAPS_UNAVAILABLE -> getString(R.string.maps_error_unavailable)
        MapsUiBannerType.NETWORK_UNAVAILABLE -> getString(R.string.maps_error_network_unavailable)
        MapsUiBannerType.PLACES_UNAVAILABLE -> getString(R.string.maps_error_places_unavailable)
        MapsUiBannerType.GPS_DISABLED -> getString(R.string.maps_error_gps_disabled)
        MapsUiBannerType.REQUEST_TIMEOUT -> getString(R.string.maps_error_timeout)
        MapsUiBannerType.DISTANCE_UNAVAILABLE -> getString(R.string.maps_error_distance_unavailable)
        MapsUiBannerType.PARTIAL_RESULTS -> getString(R.string.maps_error_partial_results)
        MapsUiBannerType.PLAY_SERVICES_UNAVAILABLE -> getString(R.string.maps_error_play_services_unavailable)
        MapsUiBannerType.PERMANENT_CONFIG_ISSUE -> getString(R.string.maps_error_config_issue)
    }

    private fun isCurrentlyOnline(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return true
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun registerConnectivityMonitoring() {
        if (networkCallbackRegistered) return
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        runCatching {
            cm.registerDefaultNetworkCallback(networkCallback)
            networkCallbackRegistered = true
        }
    }

    private fun unregisterConnectivityMonitoring() {
        if (!networkCallbackRegistered) return
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        runCatching { cm.unregisterNetworkCallback(networkCallback) }
        networkCallbackRegistered = false
    }

    private fun scrollTargetIntoView(targetView: View, onReady: () -> Unit) {
        val scroll = binding.scrollControls
        var parent = targetView.parent
        var insideScroll = false
        while (parent is View) {
            if (parent === scroll) {
                insideScroll = true
                break
            }
            parent = parent.parent
        }
        if (!insideScroll) {
            targetView.post { onReady() }
            return
        }
        val rect = Rect()
        targetView.getDrawingRect(rect)
        scroll.offsetDescendantRectToMyCoords(targetView, rect)
        val scrollTop = scroll.scrollY
        val scrollBottom = scrollTop + scroll.height
        val margin = dp(16)
        if (rect.top - margin < scrollTop) {
            scroll.smoothScrollTo(0, (rect.top - margin).coerceAtLeast(0))
            scroll.postDelayed(onReady, 220L)
        } else if (rect.bottom + margin > scrollBottom) {
            scroll.smoothScrollTo(0, (rect.bottom + margin - scroll.height).coerceAtLeast(0))
            scroll.postDelayed(onReady, 220L)
        } else {
            targetView.post { onReady() }
        }
    }

    private fun renderScanFailureBanner(state: MainUiState) {
        val failed = state.automationState.phase == AutomationPhase.FAILED &&
            !state.batchScanState.isScanning &&
            !state.automationState.isRunning
        if (!failed) {
            binding.cardScanFailureReport.visibility = View.GONE
            return
        }
        binding.cardScanFailureReport.visibility = View.VISIBLE
        val failedProvider = state.automationState.activeProvider
        binding.tvScanFailureSummary.text = if (failedProvider != null) {
            getString(R.string.scan_failed_banner_text, failedProvider.displayName)
        } else {
            getString(R.string.scan_failed_generic_text)
        }
        binding.btnReportScanFailure.setOnClickListener {
            val category = if (state.isAccessibilityEnabled) {
                FeedbackCategory.PROVIDER_INTEGRATION
            } else {
                FeedbackCategory.ACCESSIBILITY_AUTOMATION
            }
            openFeedbackSheet(
                mode = FeedbackEntryMode.REPORT_PROBLEM,
                preselectedCategory = category,
                preselectedProvider = failedProvider,
                explicitErrorCategory = state.lastScanReportMetadata?.errorCategory ?: "AUTOMATION_FAILED"
            )
        }
    }

    private fun maybeTriggerSmartReviewIfReady(state: MainUiState) {
        if (hasEvaluatedReviewInCurrentCycle || isFinishing || isDestroyed) return
        val suppressionContext = ReviewSuppressionContext(
            isFtueActive = !state.ftueState.onboardingDismissed ||
                state.ftueState.productTourStatus == FtueTourStatus.IN_PROGRESS ||
                isOnboardingActive,
            isScanningActive = state.batchScanState.isScanning,
            isAccessibilityAutomationRunning = state.automationState.isRunning,
            isBookingHandoffActive = false,
            isPermissionRequestActive = isPermissionPromptActive,
            isErrorRecoveryActive = state.mapsBanner != null || state.automationState.phase == AutomationPhase.FAILED,
            isInterstitialAdShowing = isInterstitialShowing,
            isMapInteracting = isPinAdjustMode,
            isAppStartupInProgress = !isStartupSettled
        )
        when (viewModel.evaluateReviewEligibility(suppressionContext)) {
            ReviewTriggerDecision.TRIGGER_NOW -> {
                hasEvaluatedReviewInCurrentCycle = true
                lifecycleScope.launch {
                    PlayReviewHelper.launchNativeInAppReview(this@MainActivity) {
                        viewModel.recordReviewAttemptStarted()
                    }
                }
            }
            ReviewTriggerDecision.DEFER -> Unit
            ReviewTriggerDecision.NOT_ELIGIBLE -> {
                hasEvaluatedReviewInCurrentCycle = true
            }
        }
    }

    private fun openPlayStoreForRating() {
        if (!PlayReviewHelper.openPlayStoreListing(this)) {
            Toast.makeText(this, getString(R.string.play_listing_unavailable), Toast.LENGTH_LONG).show()
        }
    }

    private fun openSupportEmailComposer() {
        val mailto = FeedbackEmailBuilder.buildMailtoUriString(
            subject = FeedbackEmailBuilder.buildSupportSubject(),
            body = ""
        )
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse(mailto))
        val launched = try {
            if (intent.resolveActivity(packageManager) != null) {
                startActivity(Intent.createChooser(intent, getString(R.string.feedback_email_chooser_title)))
                true
            } else {
                false
            }
        } catch (_: ActivityNotFoundException) {
            false
        }
        if (launched) {
            Toast.makeText(this, getString(R.string.feedback_email_opened), Toast.LENGTH_LONG).show()
        } else {
            MaterialAlertDialogBuilder(this)
                .setTitle(R.string.help_contact_support)
                .setMessage("${getString(R.string.email_app_unavailable)}\n\n${FeedbackEmailBuilder.SUPPORT_EMAIL}")
                .setPositiveButton(R.string.copy_support_email) { _, _ ->
                    copyToClipboard("support_email", FeedbackEmailBuilder.SUPPORT_EMAIL, R.string.copied_email_toast)
                }
                .setNegativeButton(R.string.close, null)
                .show()
        }
    }

    private fun openOpenSourceLicenses() {
        startActivity(Intent(this, OpenSourceLicensesActivity::class.java))
    }

    private fun showPrivacyPolicyDialog() {
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.privacy_dialog_title)
            .setMessage(R.string.privacy_dialog_summary)
            .setPositiveButton(R.string.privacy_open_full) { _, _ ->
                val browserIntent = Intent(Intent.ACTION_VIEW, Uri.parse(PlayReviewHelper.PRIVACY_POLICY_URL))
                try {
                    if (browserIntent.resolveActivity(packageManager) != null) {
                        startActivity(browserIntent)
                    } else {
                        Toast.makeText(this, PlayReviewHelper.PRIVACY_POLICY_URL, Toast.LENGTH_LONG).show()
                    }
                } catch (_: Throwable) {
                    Toast.makeText(this, PlayReviewHelper.PRIVACY_POLICY_URL, Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(R.string.close, null)
            .show()
    }

    private fun openFeedbackSheet(
        mode: FeedbackEntryMode = FeedbackEntryMode.SEND_FEEDBACK,
        preselectedCategory: FeedbackCategory? = null,
        preselectedProvider: RideProvider? = null,
        explicitErrorCategory: String? = null
    ) {
        AppTelemetry.trackFeedbackOpened(source = explicitErrorCategory ?: mode.name.lowercase())
        val sheet = BottomSheetDialog(this)
        val fb = DialogFeedbackBinding.inflate(layoutInflater)
        fb.tvFeedbackTitle.text = getString(R.string.feedback_title)

        val categories = FeedbackCategory.entries
        val categoryLabels = categories.map { getString(it.labelResId) }
        fb.actvFeedbackCategory.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_list_item_1, categoryLabels)
        )
        var selectedCategory: FeedbackCategory? = preselectedCategory ?: when (mode) {
            FeedbackEntryMode.SUGGEST_FEATURE -> FeedbackCategory.FEATURE_SUGGESTION
            FeedbackEntryMode.REPORT_PROBLEM, FeedbackEntryMode.SEND_FEEDBACK -> null
        }

        fun applyCategorySelection(category: FeedbackCategory?) {
            selectedCategory = category
            if (category != null) {
                fb.actvFeedbackCategory.setText(getString(category.labelResId), false)
                fb.tilFeedbackCategory.error = null
            } else {
                fb.actvFeedbackCategory.setText("", false)
            }
        }

        applyCategorySelection(selectedCategory)
        fb.actvFeedbackCategory.setOnItemClickListener { _, _, position, _ ->
            selectedCategory = categories.getOrNull(position)
            fb.tilFeedbackCategory.error = null
            when (selectedCategory) {
                FeedbackCategory.FEATURE_SUGGESTION -> fb.chipTypeFeature.isChecked = true
                FeedbackCategory.APP_CRASH,
                FeedbackCategory.ACCESSIBILITY_AUTOMATION,
                FeedbackCategory.LOCATION_OR_MAP,
                FeedbackCategory.PROVIDER_INTEGRATION,
                FeedbackCategory.SLOW_COMPARISON,
                FeedbackCategory.FARE_ACCURACY -> fb.chipTypeProblem.isChecked = true
                else -> Unit
            }
        }

        when (mode) {
            FeedbackEntryMode.REPORT_PROBLEM -> fb.chipTypeProblem.isChecked = true
            FeedbackEntryMode.SUGGEST_FEATURE -> fb.chipTypeFeature.isChecked = true
            FeedbackEntryMode.SEND_FEEDBACK -> fb.chipTypeFeedback.isChecked = true
        }
        fb.chipGroupFeedbackType.setOnCheckedStateChangeListener { _, checkedIds ->
            when (checkedIds.firstOrNull()) {
                R.id.chipTypeFeature -> {
                    applyCategorySelection(FeedbackCategory.FEATURE_SUGGESTION)
                }
                R.id.chipTypeProblem -> {
                    if (selectedCategory == FeedbackCategory.FEATURE_SUGGESTION || selectedCategory == null) {
                        applyCategorySelection(preselectedCategory)
                    }
                }
                R.id.chipTypeFeedback -> {
                    if (selectedCategory == FeedbackCategory.FEATURE_SUGGESTION && preselectedCategory == null) {
                        applyCategorySelection(null)
                    }
                }
            }
        }

        val providers = listOf<RideProvider?>(null) + RideProvider.entries
        val providerLabels = providers.map { it?.displayName ?: getString(R.string.feedback_provider_none) }
        fb.actvFeedbackProvider.setAdapter(
            ArrayAdapter(this, android.R.layout.simple_list_item_1, providerLabels)
        )
        var selectedProvider: RideProvider? = preselectedProvider ?: viewModel.uiState.value.lastScanReportMetadata
            ?.providerName?.let { name -> RideProvider.entries.firstOrNull { it.displayName == name } }
        val initialProviderLabel = selectedProvider?.displayName ?: getString(R.string.feedback_provider_none)
        fb.actvFeedbackProvider.setText(initialProviderLabel, false)
        fb.actvFeedbackProvider.setOnItemClickListener { _, _, position, _ ->
            selectedProvider = providers.getOrNull(position)
        }

        val scanMeta = viewModel.uiState.value.lastScanReportMetadata
        val diagnostics = FeedbackDiagnostics(
            providerName = selectedProvider?.displayName ?: scanMeta?.providerName,
            errorCategory = explicitErrorCategory ?: scanMeta?.errorCategory,
            appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            androidVersion = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
            deviceManufacturerAndModel = "${Build.MANUFACTURER} ${Build.MODEL}",
            languageTag = viewModel.uiState.value.languageTag,
            scanDurationMillis = scanMeta?.scanDurationMillis,
            attemptedProviders = scanMeta?.attemptedProviders,
            successfulProviders = scanMeta?.successfulProviders
        )

        fun refreshDiagnosticsPreview() {
            val includeDevice = fb.switchIncludeDeviceInfo.isChecked
            val preview = buildString {
                append("App: ${diagnostics.appVersion} · Lang: ${diagnostics.languageTag}")
                diagnostics.errorCategory?.let { append("\nIssue: $it") }
                diagnostics.scanDurationMillis?.let { append(" · Scan: ${it}ms") }
                if (diagnostics.attemptedProviders != null) {
                    append(" · Providers: ${diagnostics.successfulProviders ?: 0}/${diagnostics.attemptedProviders}")
                }
                if (includeDevice) {
                    append("\nDevice: ${diagnostics.deviceManufacturerAndModel} (${diagnostics.androidVersion})")
                }
            }
            fb.tvDiagnosticsPreview.text = preview
        }

        refreshDiagnosticsPreview()
        fb.switchIncludeDeviceInfo.setOnCheckedChangeListener { _, _ -> refreshDiagnosticsPreview() }

        fb.btnCancelFeedback.setOnClickListener { sheet.dismiss() }
        fb.btnSubmitFeedback.setOnClickListener {
            val description = fb.etFeedbackDescription.text?.toString().orEmpty()
            val email = fb.etFeedbackEmail.text?.toString()?.trim().orEmpty()
            when (val validation = FeedbackFormValidator.validate(selectedCategory, description, email)) {
                is FeedbackValidationResult.Invalid -> {
                    fb.tilFeedbackCategory.error =
                        if (validation.missingCategory) getString(R.string.feedback_err_category) else null
                    fb.tilFeedbackDescription.error =
                        if (validation.invalidDescription) getString(R.string.feedback_err_description) else null
                    fb.tilFeedbackEmail.error =
                        if (validation.invalidEmail) getString(R.string.feedback_err_email) else null
                    return@setOnClickListener
                }
                FeedbackValidationResult.Valid -> {
                    fb.tilFeedbackCategory.error = null
                    fb.tilFeedbackDescription.error = null
                    fb.tilFeedbackEmail.error = null
                }
            }

            val cat = selectedCategory ?: return@setOnClickListener
            val catLabel = getString(cat.labelResId)
            val subject = FeedbackEmailBuilder.buildSubject(catLabel)
            val body = FeedbackEmailBuilder.buildBody(
                categoryLabel = catLabel,
                description = description,
                selectedProviderName = selectedProvider?.displayName,
                contactEmail = email.takeIf { it.isNotEmpty() },
                diagnostics = diagnostics,
                includeDeviceDiagnostics = fb.switchIncludeDeviceInfo.isChecked
            )
            val mailto = FeedbackEmailBuilder.buildMailtoUriString(
                subject = subject,
                body = body
            )
            val mailIntent = Intent(Intent.ACTION_SENDTO, Uri.parse(mailto))
            val opened = try {
                if (mailIntent.resolveActivity(packageManager) != null) {
                    startActivity(Intent.createChooser(mailIntent, getString(R.string.feedback_email_chooser_title)))
                    true
                } else {
                    false
                }
            } catch (_: ActivityNotFoundException) {
                false
            } catch (e: Exception) {
                AppTelemetry.trackFeedbackFailed("email_launch_failed", e)
                false
            }

            if (opened) {
                AppTelemetry.trackFeedbackSubmitted(
                    categoryName = cat.name.lowercase(),
                    providerName = selectedProvider?.name?.lowercase()
                )
                Toast.makeText(this, getString(R.string.feedback_email_opened), Toast.LENGTH_LONG).show()
                sheet.dismiss()
            } else {
                AppTelemetry.trackFeedbackFailed("no_email_app")
                fb.cardEmailFallback.visibility = View.VISIBLE
                fb.btnCopyFeedbackDraft.setOnClickListener {
                    copyToClipboard("feedback_draft", "$subject\n\n$body", R.string.copied_feedback_toast)
                }
                fb.btnCopySupportEmail.setOnClickListener {
                    copyToClipboard("support_email", FeedbackEmailBuilder.SUPPORT_EMAIL, R.string.copied_email_toast)
                }
            }
        }

        sheet.setContentView(fb.root)
        sheet.show()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupMapScrollCollapse() {
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop

        val restoreMap = View.OnClickListener {
            setMapCollapsedForScroll(collapsed = false, animate = true)
        }
        binding.btnShowMap.setOnClickListener(restoreMap)
        binding.cardCollapsedMapBar.setOnClickListener(restoreMap)

        binding.scrollControls.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    scrollTouchStartY = event.y
                }
                MotionEvent.ACTION_MOVE -> {
                    if (canToggleMapScrollCollapse()) {
                        val fingerDeltaY = event.y - scrollTouchStartY
                        val sinceLastTransition = SystemClock.elapsedRealtime() - lastMapCollapseTransitionMs
                        if (fingerDeltaY < -touchSlop && !isMapCollapsedForScroll) {
                            setMapCollapsedForScroll(collapsed = true, animate = true)
                            scrollTouchStartY = event.y
                        } else if (
                            fingerDeltaY > touchSlop * 1.5f &&
                            isMapCollapsedForScroll &&
                            binding.scrollControls.scrollY == 0 &&
                            sinceLastTransition > MAP_COLLAPSE_GRACE_MS
                        ) {
                            setMapCollapsedForScroll(collapsed = false, animate = true)
                            scrollTouchStartY = event.y
                        }
                    }
                }
            }
            false
        }

        binding.scrollControls.setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
            if (!canToggleMapScrollCollapse() || mapCollapseAnimator?.isRunning == true) return@setOnScrollChangeListener
            val dy = scrollY - oldScrollY
            val sinceLastTransition = SystemClock.elapsedRealtime() - lastMapCollapseTransitionMs
            if (dy > dp(2) && scrollY > dp(4) && !isMapCollapsedForScroll) {
                setMapCollapsedForScroll(collapsed = true, animate = true)
            } else if (
                dy < -dp(2) &&
                scrollY == 0 &&
                isMapCollapsedForScroll &&
                sinceLastTransition > MAP_COLLAPSE_GRACE_MS
            ) {
                setMapCollapsedForScroll(collapsed = false, animate = true)
            }
        }
    }

    private fun canToggleMapScrollCollapse(): Boolean =
        viewModel.uiState.value.isMapAvailable &&
            !isPinAdjustMode &&
            binding.spotlightTourOverlay.visibility != View.VISIBLE

    private fun setMapCollapsedForScroll(collapsed: Boolean, animate: Boolean) {
        if (isMapCollapsedForScroll == collapsed && mapCollapseAnimator?.isRunning != true) {
            return
        }
        val rootHeight = binding.root.height
        if (binding.cardCollapsedMapBar.height == 0 && binding.root.width > 0) {
            binding.cardCollapsedMapBar.measure(
                View.MeasureSpec.makeMeasureSpec(binding.root.width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
        }
        val barHeight = when {
            binding.cardCollapsedMapBar.height > 0 -> binding.cardCollapsedMapBar.height
            binding.cardCollapsedMapBar.measuredHeight > 0 -> binding.cardCollapsedMapBar.measuredHeight
            else -> statusBarTopInsetPx + dp(52)
        }
        val collapsedPercent = if (rootHeight > 0) {
            (barHeight.toFloat() / rootHeight.toFloat()).coerceIn(0.06f, 0.18f)
        } else {
            COLLAPSED_MAP_SPLIT_PERCENT
        }
        val targetPercent = if (collapsed) collapsedPercent else DEFAULT_MAP_SPLIT_PERCENT
        val currentPercent = (binding.guidelineMapSplit.layoutParams as? ConstraintLayout.LayoutParams)
            ?.guidePercent
            ?: DEFAULT_MAP_SPLIT_PERCENT

        mapCollapseAnimator?.cancel()
        isMapCollapsedForScroll = collapsed
        lastMapCollapseTransitionMs = SystemClock.elapsedRealtime()

        fun applyVisualFraction(guidelinePercent: Float) {
            binding.guidelineMapSplit.setGuidelinePercent(guidelinePercent)
            val span = (DEFAULT_MAP_SPLIT_PERCENT - collapsedPercent).coerceAtLeast(0.01f)
            val hiddenFraction = ((DEFAULT_MAP_SPLIT_PERCENT - guidelinePercent) / span).coerceIn(0f, 1f)
            binding.mapContainer.alpha = 1f - hiddenFraction
            binding.mapContainer.translationY = -dp(18) * hiddenFraction
            binding.cardCollapsedMapBar.alpha = hiddenFraction
        }

        fun finalizeState() {
            lastMapCollapseTransitionMs = SystemClock.elapsedRealtime()
            binding.guidelineMapSplit.setGuidelinePercent(targetPercent)
            if (collapsed) {
                binding.mapContainer.visibility = View.GONE
                binding.mapContainer.alpha = 0f
                binding.mapContainer.translationY = 0f
                binding.cardCollapsedMapBar.visibility = View.VISIBLE
                binding.cardCollapsedMapBar.alpha = 1f
            } else {
                binding.cardCollapsedMapBar.visibility = View.GONE
                binding.cardCollapsedMapBar.alpha = 0f
                binding.mapContainer.visibility = View.VISIBLE
                binding.mapContainer.alpha = 1f
                binding.mapContainer.translationY = 0f
                binding.mapContainer.post { updateMapViewportPadding() }
            }
        }

        if (!animate || kotlin.math.abs(currentPercent - targetPercent) < 0.005f) {
            finalizeState()
            return
        }

        binding.mapContainer.visibility = View.VISIBLE
        binding.cardCollapsedMapBar.visibility = View.VISIBLE
        mapCollapseAnimator = ValueAnimator.ofFloat(currentPercent, targetPercent).apply {
            duration = MAP_COLLAPSE_ANIMATION_MS
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener { animator ->
                if (!isFinishing && !isDestroyed) {
                    applyVisualFraction(animator.animatedValue as Float)
                }
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                private var wasCancelled = false
                override fun onAnimationCancel(animation: android.animation.Animator) {
                    wasCancelled = true
                }
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    mapCollapseAnimator = null
                    if (!wasCancelled && !isFinishing && !isDestroyed) {
                        finalizeState()
                    }
                }
            })
            start()
        }
    }

    private fun copyToClipboard(label: String, text: String, toastResId: Int) {
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(this, getString(toastResId), Toast.LENGTH_SHORT).show()
    }

    companion object {
        private const val MAP_LOAD_TIMEOUT_MS = 8_000L
        private const val DEFAULT_MAP_SPLIT_PERCENT = 0.36f
        private const val COLLAPSED_MAP_SPLIT_PERCENT = 0.09f
        private const val MAP_COLLAPSE_ANIMATION_MS = 220L
        private const val MAP_COLLAPSE_GRACE_MS = 380L
    }
}
