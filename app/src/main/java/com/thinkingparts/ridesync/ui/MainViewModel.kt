package com.thinkingparts.ridesync.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.thinkingparts.ridesync.R
import com.thinkingparts.ridesync.RideSyncApp
import com.thinkingparts.ridesync.accessibility.AutomationStateRepository
import com.thinkingparts.ridesync.accessibility.RideAccessibilityService
import com.thinkingparts.ridesync.feedback.ReviewPolicy
import com.thinkingparts.ridesync.feedback.ReviewStorage
import com.thinkingparts.ridesync.feedback.ReviewSuppressionContext
import com.thinkingparts.ridesync.feedback.ReviewTriggerDecision
import com.thinkingparts.ridesync.launcher.LaunchResult
import com.thinkingparts.ridesync.launcher.ProviderAppLauncher
import com.thinkingparts.ridesync.location.AppLanguageCatalog
import com.thinkingparts.ridesync.location.LabeledPlaceShortcutManager
import com.thinkingparts.ridesync.location.LocationHelper
import com.thinkingparts.ridesync.location.LocationPointCodec
import com.thinkingparts.ridesync.location.LocationStorage
import com.thinkingparts.ridesync.location.PlaceSearchSuggestion
import com.thinkingparts.ridesync.maps.FailureClassification
import com.thinkingparts.ridesync.maps.MapsBannerUi
import com.thinkingparts.ridesync.maps.MapsOperation
import com.thinkingparts.ridesync.maps.MapsOperationState
import com.thinkingparts.ridesync.maps.MapsTelemetryTracker
import com.thinkingparts.ridesync.maps.MapsUiBannerType
import com.thinkingparts.ridesync.model.AppAppearanceMode
import com.thinkingparts.ridesync.model.AutomationMode
import com.thinkingparts.ridesync.model.AutomationPhase
import com.thinkingparts.ridesync.model.AutomationState
import com.thinkingparts.ridesync.model.BatchScanPlanner
import com.thinkingparts.ridesync.model.BatchScanState
import com.thinkingparts.ridesync.model.BookingRequest
import com.thinkingparts.ridesync.model.FareEstimator
import com.thinkingparts.ridesync.model.LocationPoint
import com.thinkingparts.ridesync.model.QuoteKey
import com.thinkingparts.ridesync.model.QuoteSource
import com.thinkingparts.ridesync.model.RideCategory
import com.thinkingparts.ridesync.model.RideProvider
import com.thinkingparts.ridesync.privacy.CleanupSummary
import com.thinkingparts.ridesync.privacy.ConsentPurposeId
import com.thinkingparts.ridesync.privacy.ConsentRecordStorage
import com.thinkingparts.ridesync.privacy.ConsentSource
import com.thinkingparts.ridesync.privacy.ConsentStatus
import com.thinkingparts.ridesync.privacy.RetentionCleanupManager
import com.thinkingparts.ridesync.telemetry.AppTelemetry
import com.thinkingparts.ridesync.telemetry.PrivacySettingsStorage
import com.thinkingparts.ridesync.telemetry.TelemetryPrivacyState
import com.thinkingparts.ridesync.model.RideQuote
import com.thinkingparts.ridesync.onboarding.FtueConsentStatus
import com.thinkingparts.ridesync.onboarding.FtuePermissionStatus
import com.thinkingparts.ridesync.onboarding.FtuePolicy
import com.thinkingparts.ridesync.onboarding.FtueState
import com.thinkingparts.ridesync.onboarding.FtueStorage
import com.thinkingparts.ridesync.onboarding.FtueTourStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

data class ProviderCardUi(
    val provider: RideProvider,
    val isInstalled: Boolean,
    val fareDisplay: String,
    val etaDisplay: String,
    val isLiveQuote: Boolean,
    val isBestPrice: Boolean,
    val liveFareText: String? = null,
    val liveEtaText: String? = null,
    val estimateRange: FareEstimator.EstimateRange? = null
)

data class CategoryFareCellUi(
    val provider: RideProvider,
    val category: RideCategory,
    val isInstalled: Boolean,
    val fareDisplay: String,
    val compactFareDisplay: String,
    val etaDisplay: String,
    val isLiveQuote: Boolean,
    val isBestInCategory: Boolean,
    val isBestOverall: Boolean,
    val liveFareText: String? = null,
    val liveEtaText: String? = null,
    val estimateRange: FareEstimator.EstimateRange? = null
)

data class BestQuoteSummaryUi(
    val provider: RideProvider,
    val category: RideCategory,
    val liveFareText: String? = null,
    val estimateRange: FareEstimator.EstimateRange? = null
)

data class ComparisonCategoryRowUi(
    val category: RideCategory,
    val cells: Map<RideProvider, CategoryFareCellUi>
)

data class ScanReportMetadata(
    val providerName: String? = null,
    val errorCategory: String? = null,
    val scanDurationMillis: Long? = null,
    val attemptedProviders: Int? = null,
    val successfulProviders: Int? = null
)

data class MainUiState(
    val pickup: LocationPoint? = null,
    val dropoff: LocationPoint? = null,
    val recentLocations: List<LocationPoint> = emptyList(),
    val distanceKm: Double? = null,
    val selectedCategory: RideCategory = RideCategory.AUTO,
    val selectedCategories: Set<RideCategory> = setOf(RideCategory.AUTO),
    val orderedSelectedCategories: List<RideCategory> = listOf(RideCategory.AUTO),
    val preferredScanProviders: Set<RideProvider> = RideProvider.entries.toSet(),
    val visibleProviders: List<RideProvider> = RideProvider.entries,
    val installedProviders: Map<RideProvider, Boolean> = emptyMap(),
    val scanTargetCount: Int = 0,
    val hasAnyInstalledProvider: Boolean = false,
    val appearanceMode: AppAppearanceMode = AppAppearanceMode.SYSTEM,
    val languageTag: String = AppLanguageCatalog.DEFAULT_TAG,
    val autoConfirmEnabled: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val isFetchingLocation: Boolean = false,
    val providerCards: List<ProviderCardUi> = emptyList(),
    val comparisonRows: List<ComparisonCategoryRowUi> = emptyList(),
    val bestQuoteSummary: BestQuoteSummaryUi? = null,
    val bestOverallSummary: String? = null,
    val automationState: AutomationState = AutomationState(),
    val batchScanState: BatchScanState = BatchScanState(),
    val userBannerMessage: UiText? = null,
    val ftueState: FtueState = FtueState(),
    val isMapAvailable: Boolean = true,
    val isNetworkAvailable: Boolean = true,
    val mapsBanner: MapsBannerUi? = null,
    val lastScanReportMetadata: ScanReportMetadata? = null,
    val privacyState: TelemetryPrivacyState = TelemetryPrivacyState()
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appLauncher = ProviderAppLauncher(application)
    private val locationHelper = LocationHelper(application)
    private val locationStorage = LocationStorage(application)
    private val ftueStorage = FtueStorage(application)
    private val reviewStorage = ReviewStorage(application)
    private val privacyStorage = PrivacySettingsStorage(application)
    private val consentStorage = ConsentRecordStorage(application)

    private val _pickup = MutableStateFlow(locationStorage.loadLastPickup())
    private val _dropoff = MutableStateFlow<LocationPoint?>(null)
    private val _recentLocations = MutableStateFlow(locationStorage.loadRecentLocations())
    private val _selectedCategories = MutableStateFlow(locationStorage.loadSelectedCategories())
    private val _preferredScanProviders = MutableStateFlow(locationStorage.loadPreferredScanProviders())
    private val _appearanceMode = MutableStateFlow(locationStorage.loadAppearanceMode())
    private val _languageTag = MutableStateFlow(locationStorage.loadLanguageTag())
    private val _category = MutableStateFlow(
        locationStorage.loadLastCategory().let { last ->
            if (last in _selectedCategories.value) last else _selectedCategories.value.first()
        }
    )
    private val _autoConfirm = MutableStateFlow(false)
    private val _accessibilityEnabled = MutableStateFlow(isAccessibilityServiceEnabled(application))
    private val _fetchingLocation = MutableStateFlow(false)
    private val _installedMap = MutableStateFlow<Map<RideProvider, Boolean>>(emptyMap())
    private val _batchScanState = MutableStateFlow(BatchScanState())
    private val _bannerMessage = MutableStateFlow<UiText?>(null)
    private val _ftueState = MutableStateFlow(ftueStorage.loadState())
    private val _isMapAvailable = MutableStateFlow(RideSyncApp.hasConfiguredMapsKey())
    private val _isNetworkAvailable = MutableStateFlow(true)
    private val _mapsBanner = MutableStateFlow<MapsBannerUi?>(null)
    private val _lastScanMetadata = MutableStateFlow<ScanReportMetadata?>(null)
    private val _privacyState = MutableStateFlow(privacyStorage.loadState())
    private var batchScanJob: Job? = null
    private var singleScanJob: Job? = null
    private var pickupSetInSession = false

    init {
        reviewStorage.recordSessionStart()
        viewModelScope.launch {
            _installedMap.value = withContext(Dispatchers.IO) { loadInstalledMap() }
        }
    }

    private val formInputs = combine(
        _pickup,
        _dropoff,
        _category,
        _selectedCategories,
        _preferredScanProviders,
        _appearanceMode,
        _languageTag,
        _autoConfirm,
        _accessibilityEnabled
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val selectedCats = values[3] as Set<RideCategory>
        @Suppress("UNCHECKED_CAST")
        val preferredProviders = values[4] as Set<RideProvider>
        FormSnapshot(
            pickup = values[0] as LocationPoint?,
            dropoff = values[1] as LocationPoint?,
            category = values[2] as RideCategory,
            selectedCategories = selectedCats,
            preferredScanProviders = preferredProviders,
            appearanceMode = values[5] as AppAppearanceMode,
            languageTag = values[6] as String,
            autoConfirm = values[7] as Boolean,
            accessibilityEnabled = values[8] as Boolean
        )
    }

    val uiState: StateFlow<MainUiState> = combine(
        formInputs,
        _recentLocations,
        _fetchingLocation,
        _installedMap,
        AutomationStateRepository.quotes,
        AutomationStateRepository.automationState,
        _batchScanState,
        _bannerMessage,
        _ftueState,
        _isMapAvailable,
        _isNetworkAvailable,
        _mapsBanner,
        _privacyState
    ) { values ->
        val form = values[0] as FormSnapshot
        @Suppress("UNCHECKED_CAST")
        val recentLocations = values[1] as List<LocationPoint>
        val fetchingLocation = values[2] as Boolean
        @Suppress("UNCHECKED_CAST")
        val installed = values[3] as Map<RideProvider, Boolean>
        @Suppress("UNCHECKED_CAST")
        val quotes = values[4] as Map<QuoteKey, RideQuote>
        val automationState = values[5] as AutomationState
        val batchScanState = values[6] as BatchScanState
        val banner = values[7] as UiText?
        val ftueState = values[8] as FtueState
        val isMapAvailable = values[9] as Boolean
        val isNetworkAvailable = values[10] as Boolean
        val explicitMapsBanner = values[11] as MapsBannerUi?
        val privacyState = values[12] as TelemetryPrivacyState

        val distance = if (form.pickup != null && form.dropoff != null) {
            LocationHelper.safeDistanceKm(form.pickup, form.dropoff)
        } else {
            null
        }

        val orderedSelected = RideCategory.orderedWithFirst(form.category)
            .filter { it in form.selectedCategories }
            .ifEmpty { listOf(form.category) }
        val visibleProviders = ProviderCardRanker.visibleProviders(form.preferredScanProviders)

        val liveQuotesForSelected = buildMap<QuoteKey, RideQuote> {
            orderedSelected.forEach { cat ->
                visibleProviders.forEach { provider ->
                    val q = quotes[QuoteKey(provider, cat)]
                    if (q != null && q.source == QuoteSource.LIVE_ACCESSIBILITY_SCAN) {
                        put(QuoteKey(provider, cat), q)
                    }
                }
            }
        }

        val bestOverallKey = if (liveQuotesForSelected.isNotEmpty()) {
            liveQuotesForSelected.entries
                .filter { it.value.fareAmountInr != null }
                .minByOrNull { it.value.fareAmountInr ?: Double.MAX_VALUE }
                ?.key
        } else if (distance != null) {
            orderedSelected.flatMap { cat ->
                visibleProviders.map { provider ->
                    QuoteKey(provider, cat) to FareEstimator.estimate(provider, cat, distance).minInr.toDouble()
                }
            }.minByOrNull { it.second }?.first
        } else {
            null
        }

        val bestQuoteSummary = bestOverallKey?.let { key ->
            val live = liveQuotesForSelected[key]
            if (live?.fareText != null) {
                BestQuoteSummaryUi(
                    provider = key.provider,
                    category = key.category,
                    liveFareText = live.fareText
                )
            } else if (distance != null) {
                BestQuoteSummaryUi(
                    provider = key.provider,
                    category = key.category,
                    estimateRange = FareEstimator.estimate(key.provider, key.category, distance)
                )
            } else {
                null
            }
        }

        val bestOverallSummary = bestQuoteSummary?.let { summary ->
            if (summary.liveFareText != null) {
                "Best live fare: ${summary.provider.displayName} ${summary.category.displayName} · ${summary.liveFareText}"
            } else {
                summary.estimateRange?.let { est ->
                    "Lowest estimate: ${summary.provider.displayName} ${summary.category.displayName} · ₹${est.minInr}–₹${est.maxInr}"
                }
            }
        }

        val comparisonRows = orderedSelected.map { cat ->
            val liveForRow = visibleProviders.mapNotNull { provider ->
                val q = liveQuotesForSelected[QuoteKey(provider, cat)]
                if (q?.fareAmountInr != null) provider to q.fareAmountInr else null
            }
            val bestInRowProvider = if (liveForRow.isNotEmpty()) {
                liveForRow.minByOrNull { it.second }?.first
            } else if (distance != null) {
                visibleProviders.minByOrNull { provider ->
                    FareEstimator.estimate(provider, cat, distance).minInr
                }
            } else {
                null
            }

            val cells = visibleProviders.associateWith { provider ->
                val isInstalled = installed[provider] == true
                val quote = liveQuotesForSelected[QuoteKey(provider, cat)]
                val isLive = quote != null
                val estRange = distance?.let { FareEstimator.estimate(provider, cat, it) }

                val fareText = when {
                    isLive && quote?.fareText != null -> quote.fareText
                    estRange != null -> estRange.formatted()
                    else -> ""
                }
                val compactFare = when {
                    isLive && quote?.fareText != null -> quote.fareText
                    estRange != null -> "₹${estRange.minInr}–${estRange.maxInr}"
                    else -> "--"
                }
                val etaText = when {
                    isLive && quote?.etaText != null -> quote.etaText
                    else -> ""
                }

                CategoryFareCellUi(
                    provider = provider,
                    category = cat,
                    isInstalled = isInstalled,
                    fareDisplay = fareText,
                    compactFareDisplay = compactFare,
                    etaDisplay = etaText,
                    isLiveQuote = isLive,
                    isBestInCategory = provider == bestInRowProvider,
                    isBestOverall = QuoteKey(provider, cat) == bestOverallKey,
                    liveFareText = quote?.fareText,
                    liveEtaText = quote?.etaText,
                    estimateRange = estRange
                )
            }
            ComparisonCategoryRowUi(category = cat, cells = cells)
        }

        val primaryRow = comparisonRows.firstOrNull { it.category == form.category }
            ?: comparisonRows.firstOrNull()

        val unorderedCards = visibleProviders.map { provider ->
            val cell = primaryRow?.cells?.get(provider)
            val isInstalled = installed[provider] == true
            val isLive = cell?.isLiveQuote == true
            ProviderCardUi(
                provider = provider,
                isInstalled = isInstalled,
                fareDisplay = cell?.fareDisplay.orEmpty(),
                etaDisplay = cell?.etaDisplay.orEmpty(),
                isLiveQuote = isLive,
                isBestPrice = isLive && (cell?.isBestInCategory == true),
                liveFareText = cell?.liveFareText,
                liveEtaText = cell?.liveEtaText,
                estimateRange = cell?.estimateRange
            )
        }
        val cards = if (orderedSelected.size <= 1 && primaryRow != null) {
            ProviderCardRanker.sortForCategory(
                cards = unorderedCards,
                category = primaryRow.category,
                liveQuotes = liveQuotesForSelected,
                distanceKm = distance
            )
        } else {
            unorderedCards
        }

        val scanTargetCount = BatchScanPlanner.buildQueue(installed, form.preferredScanProviders).size
        val hasAnyInstalled = installed.values.any { it }

        val effectiveMapsBanner = explicitMapsBanner ?: if (
            form.pickup != null &&
            form.dropoff != null &&
            distance == null &&
            liveQuotesForSelected.isEmpty()
        ) {
            buildMapsBanner(MapsUiBannerType.DISTANCE_UNAVAILABLE, recentLocations.isNotEmpty())
        } else {
            null
        }

        MainUiState(
            pickup = form.pickup,
            dropoff = form.dropoff,
            recentLocations = recentLocations,
            distanceKm = distance,
            selectedCategory = form.category,
            selectedCategories = form.selectedCategories,
            orderedSelectedCategories = orderedSelected,
            preferredScanProviders = form.preferredScanProviders,
            visibleProviders = visibleProviders,
            installedProviders = installed,
            scanTargetCount = scanTargetCount,
            hasAnyInstalledProvider = hasAnyInstalled,
            appearanceMode = form.appearanceMode,
            languageTag = form.languageTag,
            autoConfirmEnabled = form.autoConfirm,
            isAccessibilityEnabled = form.accessibilityEnabled,
            isFetchingLocation = fetchingLocation,
            providerCards = cards,
            comparisonRows = comparisonRows,
            bestQuoteSummary = bestQuoteSummary,
            bestOverallSummary = bestOverallSummary,
            automationState = automationState,
            batchScanState = batchScanState,
            userBannerMessage = banner,
            ftueState = ftueState,
            isMapAvailable = isMapAvailable,
            isNetworkAvailable = isNetworkAvailable,
            mapsBanner = effectiveMapsBanner,
            lastScanReportMetadata = _lastScanMetadata.value,
            privacyState = privacyState
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainUiState(
            selectedCategory = _category.value,
            selectedCategories = _selectedCategories.value,
            preferredScanProviders = _preferredScanProviders.value,
            installedProviders = _installedMap.value,
            appearanceMode = _appearanceMode.value,
            languageTag = _languageTag.value,
            ftueState = _ftueState.value,
            isMapAvailable = _isMapAvailable.value,
            isNetworkAvailable = _isNetworkAvailable.value,
            mapsBanner = _mapsBanner.value,
            privacyState = _privacyState.value
        )
    )

    fun startupCategory(): RideCategory = _category.value
    fun startupSelectedCategories(): Set<RideCategory> = _selectedCategories.value

    fun refreshSystemStatus() {
        val context = getApplication<Application>()
        viewModelScope.launch {
            _installedMap.value = withContext(Dispatchers.IO) { loadInstalledMap() }
        }
        val accessibilityActive = isAccessibilityServiceEnabled(context) ||
            AutomationStateRepository.serviceConnected.value
        _accessibilityEnabled.value = accessibilityActive
        ftueStorage.setAccessibilityServiceEnabled(accessibilityActive)
        _ftueState.value = ftueStorage.loadState()
        if (!FtuePolicy.canUseAutoConfirmBooking(_ftueState.value) && _autoConfirm.value) {
            _autoConfirm.value = false
        }
        val persistedPrivacy = privacyStorage.loadState()
        if (_privacyState.value != persistedPrivacy) {
            _privacyState.value = persistedPrivacy
            AppTelemetry.applyPrivacyPreferences(persistedPrivacy)
        }
        val persistedRecents = locationStorage.loadRecentLocations()
        if (_recentLocations.value != persistedRecents) {
            applyRecentLocations(persistedRecents)
        }
        if (_pickup.value?.label.isNullOrBlank() && locationStorage.loadLastPickup() == null) {
            _pickup.value = null
        }
    }

    fun refreshFtueState(
        hasFineLocation: Boolean? = null,
        hasCoarseLocation: Boolean? = null
    ): FtueState {
        if (hasFineLocation != null && hasCoarseLocation != null) {
            val currentStatus = ftueStorage.loadState().locationPermissionStatus
            when {
                hasFineLocation -> ftueStorage.setLocationPermissionStatus(FtuePermissionStatus.GRANTED_PRECISE)
                hasCoarseLocation -> ftueStorage.setLocationPermissionStatus(FtuePermissionStatus.GRANTED_APPROXIMATE)
                currentStatus == FtuePermissionStatus.GRANTED_PRECISE ||
                    currentStatus == FtuePermissionStatus.GRANTED_APPROXIMATE ->
                    ftueStorage.setLocationPermissionStatus(FtuePermissionStatus.DENIED)
            }
        }
        val accessibilityActive = isAccessibilityServiceEnabled(getApplication()) ||
            AutomationStateRepository.serviceConnected.value
        _accessibilityEnabled.value = accessibilityActive
        ftueStorage.setAccessibilityServiceEnabled(accessibilityActive)
        val updated = ftueStorage.loadState()
        _ftueState.value = updated
        if (!FtuePolicy.canUseAutoConfirmBooking(updated) && _autoConfirm.value) {
            _autoConfirm.value = false
        }
        return updated
    }

    fun startProductTour(): FtueState {
        ftueStorage.setProductTourStatus(FtueTourStatus.IN_PROGRESS)
        return ftueStorage.loadState().also { _ftueState.value = it }
    }

    fun completeProductTour(): FtueState {
        ftueStorage.setProductTourStatus(FtueTourStatus.COMPLETED)
        return ftueStorage.loadState().also { _ftueState.value = it }
    }

    fun skipProductTour(): FtueState {
        ftueStorage.setProductTourStatus(FtueTourStatus.SKIPPED)
        return ftueStorage.loadState().also { _ftueState.value = it }
    }

    fun markFirstComparisonCompleted(): FtueState {
        if (!ftueStorage.loadState().firstComparisonCompleted) {
            ftueStorage.markFirstComparisonCompleted()
        }
        return ftueStorage.loadState().also { _ftueState.value = it }
    }

    fun prepareFullOnboardingReplay(): FtueState {
        ftueStorage.prepareFullOnboardingReplay()
        return ftueStorage.loadState().also { _ftueState.value = it }
    }

    fun hasSavedPickup(): Boolean = _pickup.value != null

    fun setPickup(point: LocationPoint) {
        pickupSetInSession = true
        val resolved = locationStorage.resolveWithSavedLabel(point)
        _pickup.value = resolved
        locationStorage.saveLastPickup(resolved)
        applyRecentLocations(locationStorage.addRecentLocation(resolved))
        _bannerMessage.value = null
        AppTelemetry.trackPickupSelected(source = if (!point.label.isNullOrBlank()) "saved_place" else "map_or_search")
    }

    fun setDropoff(point: LocationPoint) {
        val resolved = locationStorage.resolveWithSavedLabel(point)
        _dropoff.value = resolved
        locationStorage.saveLastDropoff(resolved)
        applyRecentLocations(locationStorage.addRecentLocation(resolved))
        _bannerMessage.value = null
        AppTelemetry.trackDestinationSelected(source = if (!point.label.isNullOrBlank()) "saved_place" else "map_or_search")
    }

    /**
     * Returns null when the label was saved (or removed), or an error message if another
     * saved place already uses that label.
     */
    fun labelSavedLocation(target: LocationPoint, newLabel: String?): UiText? {
        val cleanLabel = newLabel?.trim()?.takeIf { it.isNotEmpty() }
        return when (val result = locationStorage.updateLocationLabel(target, cleanLabel)) {
            is LocationStorage.LabelUpdateResult.DuplicateLabel -> {
                UiText(R.string.banner_duplicate_label, cleanLabel.orEmpty(), result.existingOwner.name)
            }
            is LocationStorage.LabelUpdateResult.Updated -> {
                applyRecentLocations(result.locations)
                _pickup.value?.let { current ->
                    if (LocationPointCodec.isSameSpot(current, target)) {
                        _pickup.value = current.copy(label = cleanLabel)
                    }
                }
                _dropoff.value?.let { current ->
                    if (LocationPointCodec.isSameSpot(current, target)) {
                        _dropoff.value = current.copy(label = cleanLabel)
                    }
                }
                null
            }
        }
    }

    fun swapLocations() {
        pickupSetInSession = true
        val currentPickup = _pickup.value
        val currentDropoff = _dropoff.value
        _pickup.value = currentDropoff
        _dropoff.value = currentPickup
        locationStorage.saveLastPickup(currentDropoff)
        locationStorage.saveLastDropoff(currentPickup)
    }

    fun clearSavedLocations() {
        locationStorage.clearAll()
        _pickup.value = null
        _dropoff.value = null
        applyRecentLocations(emptyList())
    }

    fun deleteSavedLocation(target: LocationPoint) {
        applyRecentLocations(locationStorage.removeSavedLocation(target))
        _pickup.value?.let { current ->
            if (LocationPointCodec.isSameSpot(current, target)) {
                _pickup.value = null
            }
        }
        _dropoff.value?.let { current ->
            if (LocationPointCodec.isSameSpot(current, target)) {
                _dropoff.value = null
            }
        }
    }

    private fun applyRecentLocations(updated: List<LocationPoint>) {
        _recentLocations.value = updated
        LabeledPlaceShortcutManager.sync(getApplication(), updated)
    }

    fun selectCategory(category: RideCategory) {
        selectCategories(setOf(category))
    }

    fun selectCategories(selected: Set<RideCategory>) {
        if (selected.isEmpty()) return
        val added = (selected - _selectedCategories.value).firstOrNull()
        val nextPrimary = when {
            added != null -> added
            _category.value in selected -> _category.value
            else -> selected.first()
        }
        _category.value = nextPrimary
        _selectedCategories.value = selected
        locationStorage.saveLastCategory(nextPrimary)
        locationStorage.saveSelectedCategories(selected)
    }

    private fun orderedSelectedCategories(): List<RideCategory> =
        RideCategory.orderedWithFirst(_category.value)
            .filter { it in _selectedCategories.value }
            .ifEmpty { listOf(_category.value) }

    fun setPreferredScanProviders(providers: Set<RideProvider>) {
        if (providers.isEmpty()) return
        _preferredScanProviders.value = providers
        locationStorage.savePreferredScanProviders(providers)
    }

    fun setAppearanceMode(mode: AppAppearanceMode) {
        _appearanceMode.value = mode
        locationStorage.saveAppearanceMode(mode)
    }

    fun canSwitchLanguage(): Boolean =
        !(_batchScanState.value.isScanning || AutomationStateRepository.automationState.value.isRunning)

    fun setLanguageTag(tag: String): Boolean {
        if (!canSwitchLanguage()) return false
        val resolved = AppLanguageCatalog.resolveTag(tag)
        _languageTag.value = resolved
        locationStorage.saveLanguageTag(resolved)
        AppTelemetry.trackLanguageChanged(resolved)
        return true
    }

    fun setUsageAnalyticsEnabled(enabled: Boolean) {
        val updated = privacyStorage.setUsageAnalyticsEnabled(enabled)
        _privacyState.value = updated
        AppTelemetry.applyPrivacyPreferences(updated)
        consentStorage.recordDecision(
            purposeId = ConsentPurposeId.USAGE_ANALYTICS,
            status = if (enabled) ConsentStatus.GRANTED else ConsentStatus.WITHDRAWN,
            source = ConsentSource.PRIVACY_SETTINGS
        )
    }

    fun setCrashDiagnosticsEnabled(enabled: Boolean) {
        val updated = privacyStorage.setCrashDiagnosticsEnabled(enabled)
        _privacyState.value = updated
        AppTelemetry.applyPrivacyPreferences(updated)
        consentStorage.recordDecision(
            purposeId = ConsentPurposeId.CRASH_DIAGNOSTICS,
            status = if (enabled) ConsentStatus.GRANTED else ConsentStatus.WITHDRAWN,
            source = ConsentSource.PRIVACY_SETTINGS
        )
    }

    fun recordLocationConsentDecision(granted: Boolean, source: ConsentSource) {
        consentStorage.recordDecision(
            purposeId = ConsentPurposeId.LOCATION_SERVICES,
            status = if (granted) ConsentStatus.GRANTED else ConsentStatus.DECLINED,
            source = source
        )
    }

    fun clearTransientAndCacheData(): CleanupSummary {
        val summary = RetentionCleanupManager.clearAllTransientAndCacheData(getApplication())
        applyRecentLocations(locationStorage.loadRecentLocations())
        if (_pickup.value?.label.isNullOrBlank()) {
            _pickup.value = null
        }
        _dropoff.value = null
        return summary
    }

    fun setAutoConfirmEnabled(enabled: Boolean) {
        if (enabled && !FtuePolicy.canUseAutoConfirmBooking(_ftueState.value)) {
            _autoConfirm.value = false
            return
        }
        _autoConfirm.value = enabled
    }

    fun fetchCurrentLocationAsPickup() {
        viewModelScope.launch {
            _fetchingLocation.value = true
            when (val result = locationHelper.getCurrentLocationPointWithState(_isNetworkAvailable.value)) {
                is MapsOperationState.Success -> {
                    _fetchingLocation.value = false
                    clearMapsBannerIfType(MapsUiBannerType.GPS_DISABLED, MapsUiBannerType.REQUEST_TIMEOUT)
                    setPickup(result.data)
                }
                is MapsOperationState.PartialSuccess -> {
                    _fetchingLocation.value = false
                    setPickup(result.data)
                }
                is MapsOperationState.PermanentError -> {
                    _fetchingLocation.value = false
                    reportBannerType(result.bannerType)
                    _bannerMessage.value = UiText(R.string.banner_gps_failed)
                }
                is MapsOperationState.RecoverableError -> {
                    _fetchingLocation.value = false
                    reportBannerType(result.bannerType)
                    _bannerMessage.value = UiText(R.string.banner_gps_failed)
                }
                is MapsOperationState.ServiceUnavailable -> {
                    _fetchingLocation.value = false
                    reportBannerType(result.bannerType)
                    _bannerMessage.value = UiText(R.string.banner_gps_failed)
                }
                is MapsOperationState.Cancelled, is MapsOperationState.Loading -> {
                    _fetchingLocation.value = false
                }
            }
        }
    }

    /** Auto-fills pickup from the saved place closest to current GPS on launch, falling back to current GPS. */
    fun autoFillClosestPickupFromCurrentLocation() {
        viewModelScope.launch {
            _fetchingLocation.value = true
            val result = locationHelper.getCurrentLocationPointWithState(_isNetworkAvailable.value)
            _fetchingLocation.value = false
            val gpsPoint = when (result) {
                is MapsOperationState.Success -> result.data
                is MapsOperationState.PartialSuccess -> result.data
                is MapsOperationState.RecoverableError -> {
                    reportBannerType(result.bannerType)
                    if (_pickup.value == null) _bannerMessage.value = UiText(R.string.banner_gps_failed)
                    return@launch
                }
                is MapsOperationState.ServiceUnavailable -> {
                    reportBannerType(result.bannerType)
                    if (_pickup.value == null) _bannerMessage.value = UiText(R.string.banner_gps_failed)
                    return@launch
                }
                else -> {
                    if (_pickup.value == null) _bannerMessage.value = UiText(R.string.banner_gps_failed)
                    return@launch
                }
            }
            if (pickupSetInSession) return@launch
            val closestSaved = LocationPointCodec.findClosest(gpsPoint, _recentLocations.value)
            setPickup(closestSaved ?: gpsPoint)
        }
    }

    suspend fun searchPlacesWithState(
        query: String,
        sessionToken: AutocompleteSessionToken?
    ): MapsOperationState<List<PlaceSearchSuggestion>> {
        val state = locationHelper.searchPlacesAndFallback(
            query = query,
            sessionToken = sessionToken,
            isNetworkAvailable = _isNetworkAvailable.value
        )
        when (state) {
            is MapsOperationState.RecoverableError -> reportBannerType(state.bannerType)
            is MapsOperationState.PermanentError -> reportBannerType(state.bannerType)
            is MapsOperationState.ServiceUnavailable -> reportBannerType(state.bannerType)
            else -> Unit
        }
        return state
    }

    suspend fun fetchPlaceDetailsWithState(
        placeId: String,
        fallbackTitle: String,
        fallbackAddress: String,
        sessionToken: AutocompleteSessionToken?
    ): MapsOperationState<LocationPoint> {
        return locationHelper.fetchPlaceDetailsResilient(
            placeId = placeId,
            fallbackTitle = fallbackTitle,
            fallbackAddress = fallbackAddress,
            sessionToken = sessionToken,
            isNetworkAvailable = _isNetworkAvailable.value
        )
    }

    fun onConnectivityChanged(available: Boolean) {
        val wasAvailable = _isNetworkAvailable.value
        _isNetworkAvailable.value = available
        AppTelemetry.updateContext(networkAvailable = available)
        if (available && !wasAvailable) {
            locationHelper.circuitBreaker.resetRecoverable()
            clearMapsBannerIfType(
                MapsUiBannerType.NETWORK_UNAVAILABLE,
                MapsUiBannerType.REQUEST_TIMEOUT,
                MapsUiBannerType.PLACES_UNAVAILABLE
            )
            if (!_isMapAvailable.value &&
                locationHelper.circuitBreaker.allowRequest(MapsOperation.MAP_RENDER) &&
                RideSyncApp.hasConfiguredMapsKey()
            ) {
                _isMapAvailable.value = true
                MapsTelemetryTracker.onServiceRecovered(MapsOperation.MAP_RENDER)
            }
        } else if (!available) {
            reportBannerType(MapsUiBannerType.NETWORK_UNAVAILABLE)
        }
    }

    fun reportMapReady() {
        locationHelper.circuitBreaker.recordSuccess(MapsOperation.MAP_RENDER)
        _isMapAvailable.value = true
        clearMapsBannerIfType(
            MapsUiBannerType.MAPS_UNAVAILABLE,
            MapsUiBannerType.PLAY_SERVICES_UNAVAILABLE,
            MapsUiBannerType.REQUEST_TIMEOUT
        )
    }

    fun reportMapUnavailable(
        bannerType: MapsUiBannerType,
        classification: FailureClassification = FailureClassification.SERVICE_UNAVAILABLE,
        isPermanent: Boolean = false
    ) {
        _isMapAvailable.value = false
        locationHelper.circuitBreaker.recordFailure(MapsOperation.MAP_RENDER, classification, isPermanent)
        MapsTelemetryTracker.onFallbackActivated(MapsOperation.MAP_RENDER, "ROUTE_ONLY_UI")
        reportBannerType(bannerType)
    }

    fun reportBannerType(bannerType: MapsUiBannerType) {
        _mapsBanner.value = buildMapsBanner(bannerType, _recentLocations.value.isNotEmpty())
    }

    fun retryMapsAndLocation(): Boolean {
        locationHelper.circuitBreaker.resetAll()
        _mapsBanner.value = null
        val canAttemptMap = RideSyncApp.hasConfiguredMapsKey() && _isNetworkAvailable.value
        _isMapAvailable.value = canAttemptMap
        return canAttemptMap
    }

    private fun clearMapsBannerIfType(vararg types: MapsUiBannerType) {
        val current = _mapsBanner.value ?: return
        if (current.type in types) {
            _mapsBanner.value = null
        }
    }

    private fun buildMapsBanner(type: MapsUiBannerType, hasSavedPlaces: Boolean): MapsBannerUi =
        when (type) {
            MapsUiBannerType.MAPS_UNAVAILABLE -> MapsBannerUi(
                type = type,
                messageResId = R.string.maps_error_unavailable,
                showRetry = true,
                showEnterManually = true,
                showUseSaved = hasSavedPlaces
            )
            MapsUiBannerType.NETWORK_UNAVAILABLE -> MapsBannerUi(
                type = type,
                messageResId = R.string.maps_error_network_unavailable,
                showRetry = true,
                showEnterManually = true,
                showUseSaved = hasSavedPlaces
            )
            MapsUiBannerType.PLACES_UNAVAILABLE -> MapsBannerUi(
                type = type,
                messageResId = R.string.maps_error_places_unavailable,
                showRetry = true,
                showEnterManually = true,
                showUseSaved = hasSavedPlaces
            )
            MapsUiBannerType.GPS_DISABLED -> MapsBannerUi(
                type = type,
                messageResId = R.string.maps_error_gps_disabled,
                showEnterManually = true,
                showUseSaved = hasSavedPlaces,
                showEnableLocation = true
            )
            MapsUiBannerType.REQUEST_TIMEOUT -> MapsBannerUi(
                type = type,
                messageResId = R.string.maps_error_timeout,
                showRetry = true,
                showEnterManually = true
            )
            MapsUiBannerType.DISTANCE_UNAVAILABLE -> MapsBannerUi(
                type = type,
                messageResId = R.string.maps_error_distance_unavailable
            )
            MapsUiBannerType.PARTIAL_RESULTS -> MapsBannerUi(
                type = type,
                messageResId = R.string.maps_error_partial_results,
                showRetry = true
            )
            MapsUiBannerType.PLAY_SERVICES_UNAVAILABLE -> MapsBannerUi(
                type = type,
                messageResId = R.string.maps_error_play_services_unavailable,
                showRetry = true,
                showEnterManually = true,
                showUseSaved = hasSavedPlaces
            )
            MapsUiBannerType.PERMANENT_CONFIG_ISSUE -> MapsBannerUi(
                type = type,
                messageResId = R.string.maps_error_config_issue,
                showEnterManually = true,
                showUseSaved = hasSavedPlaces
            )
        }

    suspend fun searchFallbackLocations(query: String): List<LocationPoint> =
        locationHelper.searchAddressFallback(query)

    suspend fun resolveMapPin(
        latitude: Double,
        longitude: Double,
        fallbackTitle: String
    ): LocationPoint = locationHelper.reverseGeocodePoint(latitude, longitude, fallbackTitle)

    fun updatePickupFromPin(latitude: Double, longitude: Double) {
        viewModelScope.launch {
            val point = locationHelper.reverseGeocodePoint(
                latitude,
                longitude,
                appStr(R.string.pinned_pickup)
            )
            setPickup(point)
        }
    }

    fun updateDropoffFromPin(latitude: Double, longitude: Double) {
        viewModelScope.launch {
            val point = locationHelper.reverseGeocodePoint(
                latitude,
                longitude,
                appStr(R.string.pinned_drop)
            )
            setDropoff(point)
        }
    }

    enum class ScanAllStartStatus {
        STARTED,
        MISSING_ROUTE,
        NO_PROVIDERS_INSTALLED,
        ACCESSIBILITY_REQUIRED
    }

    fun checkScanAllPrerequisites(): ScanAllStartStatus = checkScanPrerequisites(singleProvider = null)

    fun checkProviderScanPrerequisites(provider: RideProvider): ScanAllStartStatus =
        checkScanPrerequisites(singleProvider = provider)

    private fun checkScanPrerequisites(singleProvider: RideProvider?): ScanAllStartStatus {
        val pickup = _pickup.value
        val dropoff = _dropoff.value
        if (pickup == null || dropoff == null) {
            _bannerMessage.value = UiText(R.string.banner_missing_route)
            return ScanAllStartStatus.MISSING_ROUTE
        }

        val installed = loadInstalledMap()
        _installedMap.value = installed
        if (singleProvider == null) {
            val preferred = _preferredScanProviders.value
            val queue = BatchScanPlanner.buildQueue(installed, preferred)
            if (queue.isEmpty()) {
                _bannerMessage.value = if (installed.values.none { it }) {
                    UiText(R.string.banner_install_apps_to_scan)
                } else {
                    UiText(R.string.banner_no_default_apps_installed)
                }
                return ScanAllStartStatus.NO_PROVIDERS_INSTALLED
            }
        } else if (installed[singleProvider] != true) {
            _bannerMessage.value = UiText(R.string.banner_provider_not_installed, singleProvider.displayName)
            return ScanAllStartStatus.NO_PROVIDERS_INSTALLED
        }

        val accessibilityActive = isAccessibilityServiceEnabled(getApplication()) ||
            AutomationStateRepository.serviceConnected.value
        _accessibilityEnabled.value = accessibilityActive
        if (!accessibilityActive) {
            return ScanAllStartStatus.ACCESSIBILITY_REQUIRED
        }

        return ScanAllStartStatus.STARTED
    }

    fun scanAllApps(): ScanAllStartStatus {
        val prereq = checkScanAllPrerequisites()
        if (prereq != ScanAllStartStatus.STARTED) return prereq

        val pickup = _pickup.value ?: return ScanAllStartStatus.MISSING_ROUTE
        val dropoff = _dropoff.value ?: return ScanAllStartStatus.MISSING_ROUTE
        val queue = BatchScanPlanner.buildQueue(_installedMap.value, _preferredScanProviders.value)

        batchScanJob?.cancel()
        singleScanJob?.cancel()
        singleScanJob = null
        val category = _category.value
        val targetCategories = orderedSelectedCategories()
        AppTelemetry.trackRideSearchStarted(providerCount = queue.size, mode = "batch")
        batchScanJob = viewModelScope.launch {
            val scanStartedAtMillis = System.currentTimeMillis()
            var completedCount = 0
            var succeededCount = 0
            var failedCount = 0
            var firstFailedProvider: RideProvider? = null
            var cancelled = false

            for ((index, provider) in queue.withIndex()) {
                _batchScanState.value = BatchScanState(
                    isScanning = true,
                    currentIndex = index + 1,
                    totalCount = queue.size,
                    currentProvider = provider
                )

                val request = BookingRequest(
                    provider = provider,
                    pickup = pickup,
                    dropoff = dropoff,
                    category = category,
                    mode = AutomationMode.COMPARE_AND_PREFILL,
                    timeoutMillis = 25_000L,
                    targetCategories = targetCategories
                )
                AutomationStateRepository.startAutomation(request)

                val launched = appLauncher.launchProvider(provider, pickup, dropoff)
                if (launched !is LaunchResult.LaunchedApp) {
                    failedCount++
                    if (firstFailedProvider == null) firstFailedProvider = provider
                    AutomationStateRepository.updatePhase(
                        phase = AutomationPhase.FAILED,
                        provider = provider,
                        message = appStr(R.string.status_scan_skipped, provider.displayName)
                    )
                    continue
                }

                val stepResult = withTimeoutOrNull(27_000L) {
                    AutomationStateRepository.automationState.first { state ->
                        state.phase in setOf(
                            AutomationPhase.AWAITING_USER_CONFIRM,
                            AutomationPhase.FAILED,
                            AutomationPhase.CANCELLED
                        )
                    }
                }

                if (stepResult?.phase == AutomationPhase.CANCELLED) {
                    cancelled = true
                    AppTelemetry.trackRideSearchCancelled()
                    break
                }

                if (stepResult == null) {
                    failedCount++
                    if (firstFailedProvider == null) firstFailedProvider = provider
                    AppTelemetry.recordNonFatal(
                        operationName = "batch_provider_scan",
                        errorCategory = "timeout",
                        rideProvider = provider.name.lowercase(),
                        detail = "Provider scan timed out during batch scan"
                    )
                    AutomationStateRepository.updatePhase(
                        phase = AutomationPhase.FAILED,
                        provider = provider,
                        message = appStr(R.string.status_scan_timeout, provider.displayName)
                    )
                } else {
                    completedCount++
                    if (stepResult.phase == AutomationPhase.FAILED) {
                        failedCount++
                        if (firstFailedProvider == null) firstFailedProvider = provider
                    } else {
                        succeededCount++
                    }
                }

                if (index < queue.lastIndex) {
                    delay(600L)
                }
            }

            _batchScanState.value = BatchScanState()
            if (!cancelled) {
                val durationMs = (System.currentTimeMillis() - scanStartedAtMillis).coerceAtLeast(0L)
                _lastScanMetadata.value = ScanReportMetadata(
                    providerName = firstFailedProvider?.displayName,
                    errorCategory = when {
                        failedCount > 0 && succeededCount == 0 -> "PROVIDER_SCAN_FAILED"
                        failedCount > 0 -> "PROVIDER_SCAN_PARTIAL"
                        else -> "SCAN_COMPLETED"
                    },
                    scanDurationMillis = durationMs,
                    attemptedProviders = queue.size,
                    successfulProviders = succeededCount
                )
                if (succeededCount > 0) {
                    AppTelemetry.trackRideSearchCompleted(
                        providerCount = queue.size,
                        succeededCount = succeededCount,
                        responseTimeMs = durationMs
                    )
                    reviewStorage.recordSuccessfulComparison()
                } else if (queue.isNotEmpty()) {
                    AppTelemetry.trackRideSearchFailed(
                        errorCategory = "provider_scan_failed",
                        responseTimeMs = durationMs,
                        providerName = firstFailedProvider?.name?.lowercase()
                    )
                }
                AutomationStateRepository.updatePhase(
                    phase = AutomationPhase.IDLE,
                    provider = null,
                    message = appStr(R.string.status_scan_complete, completedCount, queue.size)
                )
                if (succeededCount > 0 && failedCount > 0) {
                    reportBannerType(MapsUiBannerType.PARTIAL_RESULTS)
                }
                bringAppToForeground()
            }
        }
        return ScanAllStartStatus.STARTED
    }

    fun scanProviderFare(provider: RideProvider) {
        AppTelemetry.trackProviderSelected(provider.name.lowercase(), "scan")
        launchRideFlow(
            provider = provider,
            category = _category.value,
            targetCategories = orderedSelectedCategories(),
            mode = AutomationMode.COMPARE_AND_PREFILL
        )
    }

    fun bookProviderRide(provider: RideProvider, category: RideCategory = _category.value) {
        AppTelemetry.trackProviderSelected(provider.name.lowercase(), "book")
        val allowAutoConfirm = FtuePolicy.canUseAutoConfirmBooking(_ftueState.value)
        val mode = if (_autoConfirm.value && allowAutoConfirm) {
            AutomationMode.AUTO_CONFIRM_BOOKING
        } else {
            AutomationMode.COMPARE_AND_PREFILL
        }
        launchRideFlow(
            provider = provider,
            category = category,
            targetCategories = listOf(category),
            mode = mode,
            countAsBookingHandoff = true
        )
    }

    fun evaluateReviewEligibility(suppressionContext: ReviewSuppressionContext): ReviewTriggerDecision {
        val current = reviewStorage.loadState()
        val now = System.currentTimeMillis()
        val decision = ReviewPolicy.evaluateTrigger(current, suppressionContext, now)
        if (decision == ReviewTriggerDecision.DEFER) {
            reviewStorage.markEligibleOpportunityDeferred(now)
        }
        return decision
    }

    fun recordReviewAttemptStarted() {
        reviewStorage.recordReviewRequestAttempt(System.currentTimeMillis())
    }

    fun hasDeferredReviewOpportunity(): Boolean =
        reviewStorage.loadState().deferredEligibleOpportunity

    fun openBestEstimateProviderDirect(): RideProvider? {
        val installed = loadInstalledMap()
        val queue = BatchScanPlanner.buildQueue(installed, _preferredScanProviders.value)
        val target = queue.firstOrNull() ?: return null
        scanProviderFare(target)
        return target
    }

    fun stopAutomation() {
        val wasActive = batchScanJob?.isActive == true ||
            singleScanJob?.isActive == true ||
            AutomationStateRepository.automationState.value.isRunning
        if (wasActive) {
            AppTelemetry.trackRideSearchCancelled()
        }
        batchScanJob?.cancel()
        batchScanJob = null
        singleScanJob?.cancel()
        singleScanJob = null
        _batchScanState.value = BatchScanState()
        AutomationStateRepository.cancelAutomation()
    }

    private fun bringAppToForeground() {
        val app = getApplication<Application>()
        val intent = Intent(app, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        }
        runCatching { app.startActivity(intent) }
    }

    fun clearBanner() {
        _bannerMessage.value = null
    }

    private fun launchRideFlow(
        provider: RideProvider,
        category: RideCategory,
        targetCategories: List<RideCategory>,
        mode: AutomationMode,
        countAsBookingHandoff: Boolean = false
    ) {
        val pickup = _pickup.value
        val dropoff = _dropoff.value
        if (pickup == null || dropoff == null) {
            _bannerMessage.value = UiText(R.string.banner_missing_route)
            return
        }

        val accessibilityActive = isAccessibilityServiceEnabled(getApplication()) ||
            AutomationStateRepository.serviceConnected.value
        _accessibilityEnabled.value = accessibilityActive

        singleScanJob?.cancel()
        singleScanJob = null
        if (accessibilityActive) {
            AutomationStateRepository.startAutomation(
                BookingRequest(
                    provider = provider,
                    pickup = pickup,
                    dropoff = dropoff,
                    category = category,
                    mode = mode,
                    targetCategories = targetCategories
                )
            )
        } else {
            AutomationStateRepository.updatePhase(
                phase = AutomationPhase.IDLE,
                provider = provider,
                message = appStr(R.string.status_launched_deep_link, provider.displayName)
            )
        }

        val startedAtMillis = System.currentTimeMillis()
        if (!countAsBookingHandoff) {
            AppTelemetry.trackRideSearchStarted(providerCount = 1, mode = "single")
        }
        when (val result = appLauncher.launchProvider(provider, pickup, dropoff)) {
            is LaunchResult.LaunchedApp -> {
                if (countAsBookingHandoff) {
                    reviewStorage.recordSuccessfulBookingHandoff()
                } else if (accessibilityActive && mode == AutomationMode.COMPARE_AND_PREFILL) {
                    singleScanJob = viewModelScope.launch {
                        val stepResult = withTimeoutOrNull(27_000L) {
                            AutomationStateRepository.automationState.first { state ->
                                state.phase in setOf(
                                    AutomationPhase.AWAITING_USER_CONFIRM,
                                    AutomationPhase.FAILED,
                                    AutomationPhase.CANCELLED
                                )
                            }
                        }
                        if (stepResult?.phase == AutomationPhase.CANCELLED) {
                            AppTelemetry.trackRideSearchCancelled()
                            return@launch
                        }
                        val durationMs = (System.currentTimeMillis() - startedAtMillis).coerceAtLeast(0L)
                        if (stepResult == null) {
                            AppTelemetry.trackRideSearchFailed(
                                errorCategory = "timeout",
                                responseTimeMs = durationMs,
                                providerName = provider.name.lowercase()
                            )
                            AppTelemetry.recordNonFatal(
                                operationName = "single_provider_scan",
                                errorCategory = "timeout",
                                rideProvider = provider.name.lowercase(),
                                detail = "Single provider scan timed out"
                            )
                            _lastScanMetadata.value = ScanReportMetadata(
                                providerName = provider.displayName,
                                errorCategory = "PROVIDER_SCAN_TIMEOUT",
                                scanDurationMillis = durationMs,
                                attemptedProviders = 1,
                                successfulProviders = 0
                            )
                            AutomationStateRepository.updatePhase(
                                phase = AutomationPhase.FAILED,
                                provider = provider,
                                message = appStr(R.string.status_scan_timeout, provider.displayName)
                            )
                            bringAppToForeground()
                            return@launch
                        }
                        val succeeded = stepResult.phase == AutomationPhase.AWAITING_USER_CONFIRM
                        _lastScanMetadata.value = ScanReportMetadata(
                            providerName = provider.displayName,
                            errorCategory = if (succeeded) "SCAN_COMPLETED" else "PROVIDER_SCAN_FAILED",
                            scanDurationMillis = durationMs,
                            attemptedProviders = 1,
                            successfulProviders = if (succeeded) 1 else 0
                        )
                        if (succeeded) {
                            AppTelemetry.trackRideSearchCompleted(
                                providerCount = 1,
                                succeededCount = 1,
                                responseTimeMs = durationMs
                            )
                            reviewStorage.recordSuccessfulComparison()
                            AutomationStateRepository.updatePhase(
                                phase = AutomationPhase.IDLE,
                                provider = null,
                                message = stepResult.statusMessage
                            )
                        } else {
                            AppTelemetry.trackRideSearchFailed(
                                errorCategory = "provider_scan_failed",
                                responseTimeMs = durationMs,
                                providerName = provider.name.lowercase()
                            )
                        }
                        bringAppToForeground()
                    }
                }
                if (!accessibilityActive &&
                    (provider == RideProvider.RAPIDO ||
                        provider == RideProvider.BHARAT_TAXI ||
                        provider == RideProvider.NAMMA_YATRI)
                ) {
                    _bannerMessage.value =
                        UiText(R.string.banner_opened_enable_accessibility, provider.displayName)
                }
            }
            is LaunchResult.OpenedPlayStore -> {
                AutomationStateRepository.cancelAutomation(
                    appStr(R.string.status_not_installed_playstore, provider.displayName)
                )
                _bannerMessage.value = UiText(R.string.banner_provider_not_installed, provider.displayName)
            }
            is LaunchResult.Failed -> {
                AppTelemetry.trackRideSearchFailed(
                    errorCategory = "provider_launch_failed",
                    responseTimeMs = (System.currentTimeMillis() - startedAtMillis).coerceAtLeast(0L),
                    providerName = provider.name.lowercase()
                )
                _lastScanMetadata.value = ScanReportMetadata(
                    providerName = provider.displayName,
                    errorCategory = "PROVIDER_LAUNCH_FAILED"
                )
                AutomationStateRepository.cancelAutomation(result.reason)
                _bannerMessage.value = UiText(R.string.banner_unable_to_launch, provider.displayName)
            }
        }
    }

    private fun appStr(resId: Int, vararg args: Any): String =
        RideSyncApp.localizedContext(getApplication()).getString(resId, *args)

    private fun loadInstalledMap(): Map<RideProvider, Boolean> =
        RideProvider.entries.associateWith { appLauncher.isInstalled(it) }

    private data class FormSnapshot(
        val pickup: LocationPoint?,
        val dropoff: LocationPoint?,
        val category: RideCategory,
        val selectedCategories: Set<RideCategory>,
        val preferredScanProviders: Set<RideProvider>,
        val appearanceMode: AppAppearanceMode,
        val languageTag: String,
        val autoConfirm: Boolean,
        val accessibilityEnabled: Boolean
    )

    companion object {
        fun isAccessibilityServiceEnabled(context: Context): Boolean {
            val expectedComponent = "${context.packageName}/${RideAccessibilityService::class.java.name}"
            val enabledServices = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false

            val splitter = TextUtils.SimpleStringSplitter(':')
            splitter.setString(enabledServices)
            while (splitter.hasNext()) {
                val component = splitter.next()
                if (component.equals(expectedComponent, ignoreCase = true)) {
                    return true
                }
            }
            return false
        }
    }
}
