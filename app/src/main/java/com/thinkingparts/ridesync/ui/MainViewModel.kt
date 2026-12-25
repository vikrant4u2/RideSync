package com.thinkingparts.ridesync.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.text.TextUtils
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thinkingparts.ridesync.accessibility.AutomationStateRepository
import com.thinkingparts.ridesync.accessibility.RideAccessibilityService
import com.thinkingparts.ridesync.launcher.LaunchResult
import com.thinkingparts.ridesync.launcher.ProviderAppLauncher
import com.thinkingparts.ridesync.location.LabeledPlaceShortcutManager
import com.thinkingparts.ridesync.location.LocationHelper
import com.thinkingparts.ridesync.location.LocationPointCodec
import com.thinkingparts.ridesync.location.LocationStorage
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
import com.thinkingparts.ridesync.model.RideQuote
import kotlinx.coroutines.Job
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
    val isBestPrice: Boolean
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
    val isBestOverall: Boolean
)

data class ComparisonCategoryRowUi(
    val category: RideCategory,
    val cells: Map<RideProvider, CategoryFareCellUi>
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
    val scanTargetCount: Int = 0,
    val hasAnyInstalledProvider: Boolean = false,
    val appearanceMode: AppAppearanceMode = AppAppearanceMode.SYSTEM,
    val autoConfirmEnabled: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val isFetchingLocation: Boolean = false,
    val providerCards: List<ProviderCardUi> = emptyList(),
    val comparisonRows: List<ComparisonCategoryRowUi> = emptyList(),
    val bestOverallSummary: String? = null,
    val automationState: AutomationState = AutomationState(),
    val batchScanState: BatchScanState = BatchScanState(),
    val userBannerMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appLauncher = ProviderAppLauncher(application)
    private val locationHelper = LocationHelper(application)
    private val locationStorage = LocationStorage(application)

    private val _pickup = MutableStateFlow(locationStorage.loadLastPickup())
    private val _dropoff = MutableStateFlow<LocationPoint?>(null)
    private val _recentLocations = MutableStateFlow(locationStorage.loadRecentLocations())
    private val _selectedCategories = MutableStateFlow(locationStorage.loadSelectedCategories())
    private val _preferredScanProviders = MutableStateFlow(locationStorage.loadPreferredScanProviders())
    private val _appearanceMode = MutableStateFlow(locationStorage.loadAppearanceMode())
    private val _category = MutableStateFlow(
        locationStorage.loadLastCategory().let { last ->
            if (last in _selectedCategories.value) last else _selectedCategories.value.first()
        }
    )
    private val _autoConfirm = MutableStateFlow(false)
    private val _accessibilityEnabled = MutableStateFlow(isAccessibilityServiceEnabled(application))
    private val _fetchingLocation = MutableStateFlow(false)
    private val _installedMap = MutableStateFlow(loadInstalledMap())
    private val _batchScanState = MutableStateFlow(BatchScanState())
    private val _bannerMessage = MutableStateFlow<String?>(null)
    private var batchScanJob: Job? = null
    private var pickupSetInSession = false

    private val formInputs = combine(
        _pickup,
        _dropoff,
        _category,
        _selectedCategories,
        _preferredScanProviders,
        _appearanceMode,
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
            autoConfirm = values[6] as Boolean,
            accessibilityEnabled = values[7] as Boolean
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
        _bannerMessage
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
        val banner = values[7] as String?

        val distance = if (form.pickup != null && form.dropoff != null) {
            LocationHelper.distanceKm(form.pickup, form.dropoff)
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

        val bestOverallSummary = bestOverallKey?.let { key ->
            val live = liveQuotesForSelected[key]
            if (live?.fareText != null) {
                "Best live fare: ${key.provider.displayName} ${key.category.displayName} · ${live.fareText}"
            } else if (distance != null) {
                val est = FareEstimator.estimate(key.provider, key.category, distance)
                "Lowest estimate: ${key.provider.displayName} ${key.category.displayName} · ₹${est.minInr}–₹${est.maxInr}"
            } else {
                null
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
                    else -> "Set route to estimate"
                }
                val compactFare = when {
                    isLive && quote?.fareText != null -> quote.fareText
                    estRange != null -> "₹${estRange.minInr}–${estRange.maxInr}"
                    else -> "--"
                }
                val etaText = when {
                    isLive && quote?.etaText != null -> quote.etaText
                    isLive -> ""
                    isInstalled -> "Ready to launch"
                    else -> "Not installed"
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
                    isBestOverall = QuoteKey(provider, cat) == bestOverallKey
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
                fareDisplay = cell?.fareDisplay ?: "Set route to estimate",
                etaDisplay = cell?.etaDisplay ?: if (isInstalled) "Ready to launch" else "Not installed",
                isLiveQuote = isLive,
                isBestPrice = isLive && (cell?.isBestInCategory == true)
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
            scanTargetCount = scanTargetCount,
            hasAnyInstalledProvider = hasAnyInstalled,
            appearanceMode = form.appearanceMode,
            autoConfirmEnabled = form.autoConfirm,
            isAccessibilityEnabled = form.accessibilityEnabled,
            isFetchingLocation = fetchingLocation,
            providerCards = cards,
            comparisonRows = comparisonRows,
            bestOverallSummary = bestOverallSummary,
            automationState = automationState,
            batchScanState = batchScanState,
            userBannerMessage = banner
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainUiState(
            selectedCategory = _category.value,
            selectedCategories = _selectedCategories.value,
            preferredScanProviders = _preferredScanProviders.value,
            appearanceMode = _appearanceMode.value
        )
    )

    fun startupCategory(): RideCategory = _category.value
    fun startupSelectedCategories(): Set<RideCategory> = _selectedCategories.value

    fun refreshSystemStatus() {
        val context = getApplication<Application>()
        _installedMap.value = loadInstalledMap()
        _accessibilityEnabled.value = isAccessibilityServiceEnabled(context) ||
            AutomationStateRepository.serviceConnected.value
    }

    fun hasSavedPickup(): Boolean = _pickup.value != null

    fun setPickup(point: LocationPoint) {
        pickupSetInSession = true
        val resolved = locationStorage.resolveWithSavedLabel(point)
        _pickup.value = resolved
        locationStorage.saveLastPickup(resolved)
        applyRecentLocations(locationStorage.addRecentLocation(resolved))
        _bannerMessage.value = null
    }

    fun setDropoff(point: LocationPoint) {
        val resolved = locationStorage.resolveWithSavedLabel(point)
        _dropoff.value = resolved
        locationStorage.saveLastDropoff(resolved)
        applyRecentLocations(locationStorage.addRecentLocation(resolved))
        _bannerMessage.value = null
    }

    /**
     * Returns null when the label was saved (or removed), or an error message if another
     * saved place already uses that label.
     */
    fun labelSavedLocation(target: LocationPoint, newLabel: String?): String? {
        val cleanLabel = newLabel?.trim()?.takeIf { it.isNotEmpty() }
        return when (val result = locationStorage.updateLocationLabel(target, cleanLabel)) {
            is LocationStorage.LabelUpdateResult.DuplicateLabel -> {
                "Label \"$cleanLabel\" is already used by ${result.existingOwner.name}."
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

    fun setAutoConfirmEnabled(enabled: Boolean) {
        _autoConfirm.value = enabled
    }

    fun fetchCurrentLocationAsPickup() {
        viewModelScope.launch {
            _fetchingLocation.value = true
            val point = locationHelper.getCurrentLocationPoint()
            _fetchingLocation.value = false
            if (point != null) {
                setPickup(point)
            } else {
                _bannerMessage.value = "Could not detect current GPS location. Tap Pickup to search."
            }
        }
    }

    /** Auto-fills pickup from the saved place closest to current GPS on launch, falling back to current GPS. */
    fun autoFillClosestPickupFromCurrentLocation() {
        viewModelScope.launch {
            _fetchingLocation.value = true
            val gpsPoint = locationHelper.getCurrentLocationPoint()
            _fetchingLocation.value = false
            if (gpsPoint == null) {
                if (_pickup.value == null) {
                    _bannerMessage.value = "Could not detect current GPS location. Tap Pickup to search."
                }
                return@launch
            }
            if (pickupSetInSession) return@launch
            val closestSaved = LocationPointCodec.findClosest(gpsPoint, _recentLocations.value)
            setPickup(closestSaved ?: gpsPoint)
        }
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
            val point = locationHelper.reverseGeocodePoint(latitude, longitude, "Pinned Pickup")
            setPickup(point)
        }
    }

    fun updateDropoffFromPin(latitude: Double, longitude: Double) {
        viewModelScope.launch {
            val point = locationHelper.reverseGeocodePoint(latitude, longitude, "Pinned Drop")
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
            _bannerMessage.value = "Please select both Pickup and Dropoff locations first."
            return ScanAllStartStatus.MISSING_ROUTE
        }

        val installed = loadInstalledMap()
        _installedMap.value = installed
        if (singleProvider == null) {
            val preferred = _preferredScanProviders.value
            val queue = BatchScanPlanner.buildQueue(installed, preferred)
            if (queue.isEmpty()) {
                _bannerMessage.value = if (installed.values.none { it }) {
                    "Install Uber, Ola, Rapido, Bharat Taxi, or Namma Yatri to scan live fares."
                } else {
                    "None of your selected default apps are installed. Update your choice in Default Apps."
                }
                return ScanAllStartStatus.NO_PROVIDERS_INSTALLED
            }
        } else if (installed[singleProvider] != true) {
            _bannerMessage.value = "${singleProvider.displayName} is not installed on this device."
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
        val category = _category.value
        val targetCategories = orderedSelectedCategories()
        batchScanJob = viewModelScope.launch {
            var completedCount = 0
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
                    AutomationStateRepository.updatePhase(
                        phase = AutomationPhase.FAILED,
                        provider = provider,
                        message = "Skipped ${provider.displayName} (unable to launch)."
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
                    break
                }

                if (stepResult == null) {
                    AutomationStateRepository.updatePhase(
                        phase = AutomationPhase.FAILED,
                        provider = provider,
                        message = "Timed out scanning ${provider.displayName}; moving to next app."
                    )
                } else {
                    completedCount++
                }

                if (index < queue.lastIndex) {
                    delay(600L)
                }
            }

            _batchScanState.value = BatchScanState()
            if (!cancelled) {
                AutomationStateRepository.updatePhase(
                    phase = AutomationPhase.IDLE,
                    provider = null,
                    message = "Scan complete: checked $completedCount of ${queue.size} app(s)."
                )
                bringAppToForeground()
            }
        }
        return ScanAllStartStatus.STARTED
    }

    fun scanProviderFare(provider: RideProvider) {
        launchRideFlow(
            provider = provider,
            category = _category.value,
            targetCategories = orderedSelectedCategories(),
            mode = AutomationMode.COMPARE_AND_PREFILL
        )
    }

    fun bookProviderRide(provider: RideProvider, category: RideCategory = _category.value) {
        val mode = if (_autoConfirm.value) {
            AutomationMode.AUTO_CONFIRM_BOOKING
        } else {
            AutomationMode.COMPARE_AND_PREFILL
        }
        launchRideFlow(
            provider = provider,
            category = category,
            targetCategories = listOf(category),
            mode = mode
        )
    }

    fun stopAutomation() {
        batchScanJob?.cancel()
        batchScanJob = null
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
        mode: AutomationMode
    ) {
        val pickup = _pickup.value
        val dropoff = _dropoff.value
        if (pickup == null || dropoff == null) {
            _bannerMessage.value = "Please select both Pickup and Dropoff locations first."
            return
        }

        val accessibilityActive = isAccessibilityServiceEnabled(getApplication()) ||
            AutomationStateRepository.serviceConnected.value
        _accessibilityEnabled.value = accessibilityActive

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
                message = "Opened ${provider.displayName} via deep link (enable Accessibility for auto-fill & fare scan)."
            )
        }

        when (val result = appLauncher.launchProvider(provider, pickup, dropoff)) {
            is LaunchResult.LaunchedApp -> {
                if (!accessibilityActive &&
                    (provider == RideProvider.RAPIDO ||
                        provider == RideProvider.BHARAT_TAXI ||
                        provider == RideProvider.NAMMA_YATRI)
                ) {
                    _bannerMessage.value =
                        "Opened ${provider.displayName}. Enable Accessibility Service to auto-fill destination & scan fares."
                }
            }
            is LaunchResult.OpenedPlayStore -> {
                AutomationStateRepository.cancelAutomation("${provider.displayName} is not installed; opened Play Store.")
                _bannerMessage.value = "${provider.displayName} is not installed on this device."
            }
            is LaunchResult.Failed -> {
                AutomationStateRepository.cancelAutomation(result.reason)
                _bannerMessage.value = result.reason
            }
        }
    }

    private fun loadInstalledMap(): Map<RideProvider, Boolean> =
        RideProvider.entries.associateWith { appLauncher.isInstalled(it) }

    private data class FormSnapshot(
        val pickup: LocationPoint?,
        val dropoff: LocationPoint?,
        val category: RideCategory,
        val selectedCategories: Set<RideCategory>,
        val preferredScanProviders: Set<RideProvider>,
        val appearanceMode: AppAppearanceMode,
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
