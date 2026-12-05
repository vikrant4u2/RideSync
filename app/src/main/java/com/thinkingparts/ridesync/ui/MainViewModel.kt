package com.thinkingparts.ridesync.ui

import android.app.Application
import android.content.Context
import android.provider.Settings
import android.text.TextUtils
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thinkingparts.ridesync.accessibility.AutomationStateRepository
import com.thinkingparts.ridesync.accessibility.RideAccessibilityService
import com.thinkingparts.ridesync.launcher.LaunchResult
import com.thinkingparts.ridesync.launcher.ProviderAppLauncher
import com.thinkingparts.ridesync.location.LocationHelper
import com.thinkingparts.ridesync.location.LocationPointCodec
import com.thinkingparts.ridesync.location.LocationStorage
import com.thinkingparts.ridesync.model.AutomationMode
import com.thinkingparts.ridesync.model.AutomationPhase
import com.thinkingparts.ridesync.model.AutomationState
import com.thinkingparts.ridesync.model.BookingRequest
import com.thinkingparts.ridesync.model.FareEstimator
import com.thinkingparts.ridesync.model.LocationPoint
import com.thinkingparts.ridesync.model.QuoteSource
import com.thinkingparts.ridesync.model.RideCategory
import com.thinkingparts.ridesync.model.RideProvider
import com.thinkingparts.ridesync.model.RideQuote
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class ProviderCardUi(
    val provider: RideProvider,
    val isInstalled: Boolean,
    val fareDisplay: String,
    val etaDisplay: String,
    val isLiveQuote: Boolean,
    val isBestPrice: Boolean
)

data class MainUiState(
    val pickup: LocationPoint? = null,
    val dropoff: LocationPoint? = null,
    val recentLocations: List<LocationPoint> = emptyList(),
    val distanceKm: Double? = null,
    val selectedCategory: RideCategory = RideCategory.AUTO,
    val autoConfirmEnabled: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val isFetchingLocation: Boolean = false,
    val providerCards: List<ProviderCardUi> = emptyList(),
    val automationState: AutomationState = AutomationState(),
    val userBannerMessage: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appLauncher = ProviderAppLauncher(application)
    private val locationHelper = LocationHelper(application)
    private val locationStorage = LocationStorage(application)

    private val _pickup = MutableStateFlow(locationStorage.loadLastPickup())
    private val _dropoff = MutableStateFlow(locationStorage.loadLastDropoff())
    private val _recentLocations = MutableStateFlow(locationStorage.loadRecentLocations())
    private val _category = MutableStateFlow(locationStorage.loadLastCategory())
    private val _autoConfirm = MutableStateFlow(false)
    private val _accessibilityEnabled = MutableStateFlow(isAccessibilityServiceEnabled(application))
    private val _fetchingLocation = MutableStateFlow(false)
    private val _installedMap = MutableStateFlow(loadInstalledMap())
    private val _bannerMessage = MutableStateFlow<String?>(null)

    private val formInputs = combine(
        _pickup,
        _dropoff,
        _category,
        _autoConfirm,
        _accessibilityEnabled
    ) { pickup, dropoff, category, autoConfirm, accessibilityEnabled ->
        FormSnapshot(pickup, dropoff, category, autoConfirm, accessibilityEnabled)
    }

    val uiState: StateFlow<MainUiState> = combine(
        formInputs,
        _recentLocations,
        _fetchingLocation,
        _installedMap,
        AutomationStateRepository.quotes,
        AutomationStateRepository.automationState,
        _bannerMessage
    ) { values ->
        val form = values[0] as FormSnapshot
        @Suppress("UNCHECKED_CAST")
        val recentLocations = values[1] as List<LocationPoint>
        val fetchingLocation = values[2] as Boolean
        @Suppress("UNCHECKED_CAST")
        val installed = values[3] as Map<RideProvider, Boolean>
        @Suppress("UNCHECKED_CAST")
        val quotes = values[4] as Map<RideProvider, RideQuote>
        val automationState = values[5] as AutomationState
        val banner = values[6] as String?

        val distance = if (form.pickup != null && form.dropoff != null) {
            LocationHelper.distanceKm(form.pickup, form.dropoff)
        } else {
            null
        }

        val livePrices = RideProvider.entries.mapNotNull { provider ->
            val q = quotes[provider]
            if (q != null && q.category == form.category && q.fareAmountInr != null) {
                provider to q.fareAmountInr
            } else {
                null
            }
        }
        val cheapestProvider = livePrices.minByOrNull { it.second }?.first

        val cards = RideProvider.entries.map { provider ->
            val isInstalled = installed[provider] == true
            val quote = quotes[provider]?.takeIf { it.category == form.category }
            val isLive = quote != null && quote.source == QuoteSource.LIVE_ACCESSIBILITY_SCAN

            val fareText = when {
                isLive && quote?.fareText != null -> quote.fareText
                distance != null -> FareEstimator.estimate(provider, form.category, distance).formatted()
                else -> "Set route to estimate"
            }

            val etaText = when {
                isLive && quote?.etaText != null -> quote.etaText
                isInstalled -> "Ready to launch"
                else -> "Not installed"
            }

            ProviderCardUi(
                provider = provider,
                isInstalled = isInstalled,
                fareDisplay = fareText,
                etaDisplay = etaText,
                isLiveQuote = isLive,
                isBestPrice = provider == cheapestProvider
            )
        }

        MainUiState(
            pickup = form.pickup,
            dropoff = form.dropoff,
            recentLocations = recentLocations,
            distanceKm = distance,
            selectedCategory = form.category,
            autoConfirmEnabled = form.autoConfirm,
            isAccessibilityEnabled = form.accessibilityEnabled,
            isFetchingLocation = fetchingLocation,
            providerCards = cards,
            automationState = automationState,
            userBannerMessage = banner
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = MainUiState()
    )

    fun refreshSystemStatus() {
        val context = getApplication<Application>()
        _installedMap.value = loadInstalledMap()
        _accessibilityEnabled.value = isAccessibilityServiceEnabled(context) ||
            AutomationStateRepository.serviceConnected.value
    }

    fun hasSavedPickup(): Boolean = _pickup.value != null

    fun setPickup(point: LocationPoint) {
        val resolved = locationStorage.resolveWithSavedLabel(point)
        _pickup.value = resolved
        locationStorage.saveLastPickup(resolved)
        _recentLocations.value = locationStorage.addRecentLocation(resolved)
        _bannerMessage.value = null
    }

    fun setDropoff(point: LocationPoint) {
        val resolved = locationStorage.resolveWithSavedLabel(point)
        _dropoff.value = resolved
        locationStorage.saveLastDropoff(resolved)
        _recentLocations.value = locationStorage.addRecentLocation(resolved)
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
                _recentLocations.value = result.locations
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
        _recentLocations.value = emptyList()
    }

    fun deleteSavedLocation(target: LocationPoint) {
        _recentLocations.value = locationStorage.removeSavedLocation(target)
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

    fun selectCategory(category: RideCategory) {
        _category.value = category
        locationStorage.saveLastCategory(category)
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

    fun scanProviderFare(provider: RideProvider) {
        launchRideFlow(provider = provider, mode = AutomationMode.COMPARE_AND_PREFILL)
    }

    fun bookProviderRide(provider: RideProvider) {
        val mode = if (_autoConfirm.value) {
            AutomationMode.AUTO_CONFIRM_BOOKING
        } else {
            AutomationMode.COMPARE_AND_PREFILL
        }
        launchRideFlow(provider = provider, mode = mode)
    }

    fun stopAutomation() {
        AutomationStateRepository.cancelAutomation()
    }

    fun clearBanner() {
        _bannerMessage.value = null
    }

    private fun launchRideFlow(provider: RideProvider, mode: AutomationMode) {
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
                    category = _category.value,
                    mode = mode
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
                if (!accessibilityActive && provider == RideProvider.RAPIDO) {
                    _bannerMessage.value = "Opened Rapido. Enable Accessibility Service to auto-fill destination & scan fares."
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
