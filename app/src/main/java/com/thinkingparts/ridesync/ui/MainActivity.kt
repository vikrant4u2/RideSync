package com.thinkingparts.ridesync.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.core.widget.ImageViewCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.LatLngBounds
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.android.gms.maps.model.PolylineOptions
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.widget.Autocomplete
import com.google.android.libraries.places.widget.AutocompleteActivity
import com.google.android.libraries.places.widget.model.AutocompleteActivityMode
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.thinkingparts.ridesync.R
import com.thinkingparts.ridesync.RideSyncApp
import com.thinkingparts.ridesync.databinding.ActivityMainBinding
import com.thinkingparts.ridesync.databinding.ItemProviderCardBinding
import com.thinkingparts.ridesync.model.LocationPoint
import com.thinkingparts.ridesync.model.RideCategory
import com.thinkingparts.ridesync.model.RideProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity(), OnMapReadyCallback {

    private enum class SearchTarget { PICKUP, DROPOFF }

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()

    private var googleMap: GoogleMap? = null
    private var mapTopPaddingPx: Int = 0
    private var mapBottomPaddingPx: Int = 0
    private var activeSearchTarget: SearchTarget = SearchTarget.DROPOFF
    private var isPinAdjustMode = false
    private var activePinTarget: SearchTarget = SearchTarget.PICKUP
    private var pinResolveJob: Job? = null
    private var pendingPinPoint: LocationPoint? = null
    private var lastRenderedPickup: LocationPoint? = null
    private var lastRenderedDropoff: LocationPoint? = null
    private var suppressAutoConfirmSwitch = false
    private var suppressCategorySelection = false
    private var isAutomationExpanded = false

    private val locationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            viewModel.fetchCurrentLocationAsPickup()
        } else {
            Toast.makeText(this, "Location permission denied", Toast.LENGTH_SHORT).show()
        }
    }

    private val placesAutocompleteLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data ?: return@registerForActivityResult
        when (result.resultCode) {
            RESULT_OK -> {
                val place = Autocomplete.getPlaceFromIntent(data)
                val latLng = place.location
                if (latLng != null) {
                    val point = LocationPoint(
                        name = place.displayName ?: place.formattedAddress ?: "Selected Place",
                        address = place.formattedAddress ?: place.displayName ?: "",
                        latitude = latLng.latitude,
                        longitude = latLng.longitude
                    )
                    applySearchResult(point)
                }
            }
            AutocompleteActivity.RESULT_ERROR -> {
                val status = Autocomplete.getStatusFromIntent(data)
                Toast.makeText(
                    this,
                    "Places API error (${status.statusMessage ?: status.statusCode}). Using Geocoder fallback.",
                    Toast.LENGTH_LONG
                ).show()
                showFallbackSearchDialog(activeSearchTarget)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applySystemBarInsets()

        val mapFragment = supportFragmentManager.findFragmentById(R.id.mapFragment) as SupportMapFragment
        mapFragment.getMapAsync(this)

        binding.tvMapsKeyNotice.visibility =
            if (RideSyncApp.hasConfiguredMapsKey()) View.GONE else View.VISIBLE

        setupControls()
        observeUiState()

        if (!viewModel.hasSavedPickup() && hasLocationPermission()) {
            viewModel.fetchCurrentLocationAsPickup()
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshSystemStatus()
    }

    override fun onMapReady(map: GoogleMap) {
        googleMap = map
        map.uiSettings.isZoomControlsEnabled = true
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
                        Toast.makeText(this@MainActivity, "Pickup pin adjusted", Toast.LENGTH_SHORT).show()
                    }
                    SearchTarget.DROPOFF -> {
                        viewModel.updateDropoffFromPin(pos.latitude, pos.longitude)
                        Toast.makeText(this@MainActivity, "Drop pin adjusted", Toast.LENGTH_SHORT).show()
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
            if (hasLocationPermission()) {
                viewModel.fetchCurrentLocationAsPickup()
            } else {
                locationPermissionLauncher.launch(
                    arrayOf(
                        Manifest.permission.ACCESS_FINE_LOCATION,
                        Manifest.permission.ACCESS_COARSE_LOCATION
                    )
                )
            }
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
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        binding.btnStopAutomation.setOnClickListener {
            viewModel.stopAutomation()
        }

        binding.btnLogs.setOnClickListener { showLogsDialog() }

        binding.switchAutoConfirm.setOnCheckedChangeListener { _, isChecked ->
            if (suppressAutoConfirmSwitch) return@setOnCheckedChangeListener
            if (isChecked) {
                MaterialAlertDialogBuilder(this)
                    .setTitle("Enable Auto-Confirm Booking?")
                    .setMessage(
                        "When enabled, RideSync will automatically tap the final Confirm/Book button inside Uber, Ola, or Rapido after selecting your ride category. Keep this OFF if you prefer to review and tap Book yourself."
                    )
                    .setPositiveButton("Enable") { _, _ ->
                        viewModel.setAutoConfirmEnabled(true)
                    }
                    .setNegativeButton("Cancel") { _, _ ->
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

        binding.chipGroupCategory.setOnCheckedStateChangeListener { _, checkedIds ->
            if (suppressCategorySelection) return@setOnCheckedStateChangeListener
            val category = when (checkedIds.firstOrNull()) {
                R.id.chipBike -> RideCategory.BIKE
                R.id.chipAuto -> RideCategory.AUTO
                R.id.chipMini -> RideCategory.MINI
                R.id.chipSedan -> RideCategory.SEDAN
                else -> RideCategory.AUTO
            }
            viewModel.selectCategory(category)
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
            ?: if (state.isFetchingLocation) "Detecting current GPS..." else getString(R.string.pickup_hint)

        binding.tvDropoff.text = state.dropoff?.let { "${it.displayTitle()}\n${it.address}" }
            ?: getString(R.string.dropoff_hint)

        if (state.distanceKm != null) {
            binding.tvDistanceSummary.visibility = View.VISIBLE
            binding.tvDistanceSummary.text = "Route distance: ${"%.1f".format(state.distanceKm)} km"
        } else {
            binding.tvDistanceSummary.visibility = View.GONE
        }

        if (state.recentLocations.isNotEmpty()) {
            binding.btnRecentLocations.visibility = View.VISIBLE
            binding.btnRecentLocations.text = "Saved (${state.recentLocations.size})"
        } else {
            binding.btnRecentLocations.visibility = View.GONE
        }

        syncCategoryChip(state.selectedCategory)

        val autoBookLabel = if (state.autoConfirmEnabled) "On" else "Off"
        if (state.isAccessibilityEnabled) {
            binding.tvAccessibilityStatus.text = "Accessibility Automation: Enabled"
            binding.tvAccessibilityStatus.setTextColor(getColor(R.color.status_success_fg))
            binding.btnAccessibilitySettings.text = "Settings"
            binding.tvAutomationSummary.text = if (state.automationState.isRunning) {
                state.automationState.statusMessage
            } else {
                "Automation: Enabled · Auto-Book: $autoBookLabel"
            }
            binding.tvAutomationSummary.setTextColor(getColor(R.color.status_success_fg))
        } else {
            binding.tvAccessibilityStatus.text = "Accessibility Automation: Off (Deep-link only)"
            binding.tvAccessibilityStatus.setTextColor(getColor(R.color.status_warn_fg))
            binding.btnAccessibilitySettings.text = getString(R.string.enable_accessibility)
            binding.tvAutomationSummary.text = "Automation: Off · Auto-Book: $autoBookLabel"
            binding.tvAutomationSummary.setTextColor(getColor(R.color.status_warn_fg))
        }

        updateAutomationSectionVisibility()

        binding.btnStopAutomation.visibility =
            if (state.automationState.isRunning) View.VISIBLE else View.GONE
        binding.tvAutomationStatus.text = state.automationState.statusMessage

        renderProviderCards(state.providerCards)
        if (state.pickup != lastRenderedPickup || state.dropoff != lastRenderedDropoff) {
            lastRenderedPickup = state.pickup
            lastRenderedDropoff = state.dropoff
            if (!isPinAdjustMode) {
                updateMapMarkers(state.pickup, state.dropoff)
            }
        }

        state.userBannerMessage?.let { msg ->
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
            viewModel.clearBanner()
        }
    }

    private fun updateAutomationSectionVisibility() {
        binding.layoutAutomationBody.visibility = if (isAutomationExpanded) View.VISIBLE else View.GONE
        binding.tvAutomationToggle.text = if (isAutomationExpanded) "Hide ▴" else "Options ▾"
    }

    private fun syncCategoryChip(category: RideCategory) {
        val targetId = when (category) {
            RideCategory.BIKE -> R.id.chipBike
            RideCategory.AUTO -> R.id.chipAuto
            RideCategory.MINI -> R.id.chipMini
            RideCategory.SEDAN -> R.id.chipSedan
        }
        if (binding.chipGroupCategory.checkedChipId != targetId) {
            suppressCategorySelection = true
            binding.chipGroupCategory.check(targetId)
            suppressCategorySelection = false
        }
    }

    private fun renderProviderCards(cards: List<ProviderCardUi>) {
        binding.containerProviders.removeAllViews()
        val inflater = LayoutInflater.from(this)
        cards.forEach { card ->
            val itemBinding = ItemProviderCardBinding.inflate(inflater, binding.containerProviders, false)
            itemBinding.tvProviderName.text = card.provider.displayName
            itemBinding.tvFare.text = if (card.isLiveQuote) {
                "${card.fareDisplay} (Live)"
            } else {
                card.fareDisplay
            }
            itemBinding.tvEta.text = card.etaDisplay
            itemBinding.tvBestBadge.visibility = if (card.isBestPrice) View.VISIBLE else View.GONE

            val dotColor = when (card.provider) {
                RideProvider.UBER -> getColor(R.color.uber_brand)
                RideProvider.OLA -> getColor(R.color.ola_brand)
                RideProvider.RAPIDO -> getColor(R.color.rapido_brand)
            }
            itemBinding.viewBrandDot.setBackgroundColor(dotColor)

            itemBinding.btnScan.isEnabled = card.isInstalled
            itemBinding.btnBook.text = if (card.isInstalled) {
                getString(R.string.book_ride)
            } else {
                "Install"
            }

            itemBinding.btnScan.setOnClickListener { viewModel.scanProviderFare(card.provider) }
            itemBinding.btnBook.setOnClickListener { viewModel.bookProviderRide(card.provider) }

            binding.containerProviders.addView(itemBinding.root)
        }
    }

    private fun openLocationSearch(target: SearchTarget) {
        activeSearchTarget = target
        if (RideSyncApp.hasConfiguredMapsKey()) {
            val fields = listOf(
                Place.Field.ID,
                Place.Field.DISPLAY_NAME,
                Place.Field.FORMATTED_ADDRESS,
                Place.Field.LOCATION
            )
            val intent = Autocomplete.IntentBuilder(AutocompleteActivityMode.OVERLAY, fields)
                .build(this)
            placesAutocompleteLauncher.launch(intent)
        } else {
            showFallbackSearchDialog(target)
        }
    }

    private fun showFallbackSearchDialog(target: SearchTarget) {
        val input = EditText(this).apply {
            hint = if (target == SearchTarget.PICKUP) "Enter pickup area or address" else "Enter destination address"
            setPadding(48, 32, 48, 32)
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(input)
        }

        val dialog = MaterialAlertDialogBuilder(this)
            .setTitle(if (target == SearchTarget.PICKUP) "Search Pickup" else "Search Dropoff")
            .setMessage("Using Android Geocoder fallback (add MAPS_API_KEY in local.properties for Google Places Autocomplete).")
            .setView(container)
            .setPositiveButton("Search", null)
            .setNegativeButton("Cancel", null)
            .create()

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val query = input.text.toString().trim()
                if (query.isBlank()) return@setOnClickListener

                lifecycleScope.launch {
                    val matches = viewModel.searchFallbackLocations(query)
                    if (matches.isEmpty()) {
                        Toast.makeText(this@MainActivity, "No matching places found", Toast.LENGTH_SHORT).show()
                    } else {
                        dialog.dismiss()
                        showMatchPickerDialog(matches)
                    }
                }
            }
        }
        dialog.show()
    }

    private fun showMatchPickerDialog(matches: List<LocationPoint>) {
        val labels = matches.map { "${it.name}\n${it.address}" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Select Location")
            .setItems(labels) { _, which ->
                applySearchResult(matches[which])
            }
            .show()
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

        val pickupLatLng = pickup?.let { LatLng(it.latitude, it.longitude) }
        val dropoffLatLng = dropoff?.let { LatLng(it.latitude, it.longitude) }

        if (pickupLatLng != null) {
            map.addMarker(
                MarkerOptions()
                    .position(pickupLatLng)
                    .title("Pickup: ${pickup.displayTitle()}")
                    .draggable(true)
                    .icon(BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_GREEN))
            )?.tag = SearchTarget.PICKUP
            boundsBuilder.include(pickupLatLng)
            pointCount++
        }

        if (dropoffLatLng != null) {
            map.addMarker(
                MarkerOptions()
                    .position(dropoffLatLng)
                    .title("Drop: ${dropoff.displayTitle()}")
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
                    .color(Color.parseColor("#0F52BA"))
            )
        }

        when (pointCount) {
            1 -> {
                val target = pickupLatLng ?: dropoffLatLng ?: return
                map.animateCamera(CameraUpdateFactory.newLatLngZoom(target, 15f))
            }
            2 -> {
                map.animateCamera(CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 120))
            }
        }
    }

    private fun showLogsDialog() {
        val logs = viewModel.uiState.value.automationState.logs
        val message = if (logs.isEmpty()) "No automation events yet." else logs.joinToString("\n")
        MaterialAlertDialogBuilder(this)
            .setTitle("Automation Activity Log")
            .setMessage(message)
            .setPositiveButton("Close", null)
            .show()
    }

    private fun showRecentLocationsDialog() {
        val recent = viewModel.uiState.value.recentLocations
        if (recent.isEmpty()) {
            Toast.makeText(this, "No saved locations yet.", Toast.LENGTH_SHORT).show()
            return
        }

        val labels = recent.map { "${it.displayTitle()}\n${it.address}" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("Saved & Recent Locations")
            .setItems(labels) { _, which ->
                showSavedPlaceActionsDialog(recent[which])
            }
            .setNeutralButton("Clear Saved") { _, _ ->
                viewModel.clearSavedLocations()
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun showSavedPlaceActionsDialog(chosen: LocationPoint) {
        val actions = arrayOf(
            "Set as Dropoff",
            "Set as Pickup",
            if (chosen.label.isNullOrBlank()) "Add Label" else "Edit Label (${chosen.label})",
            "Delete Saved Place"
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
                        Toast.makeText(this, "Deleted ${chosen.displayTitle()}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun showEditLabelDialog(point: LocationPoint) {
        val density = resources.displayMetrics.density
        val padH = (20 * density).toInt()
        val padV = (8 * density).toInt()

        val input = EditText(this).apply {
            hint = "Custom label (e.g. Home, Work, Gym)"
            setText(point.label.orEmpty())
            setSelection(text.length)
        }

        val presets = listOf("Home", "Work", "Gym", "Airport")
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
            .setTitle("Label Saved Place")
            .setMessage(point.name)
            .setView(container)
            .setPositiveButton("Save", null)
            .setNegativeButton("Cancel", null)

        if (!point.label.isNullOrBlank()) {
            builder.setNeutralButton("Remove Label") { _, _ ->
                viewModel.labelSavedLocation(point, null)
            }
        }
        val dialog = builder.create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val error = viewModel.labelSavedLocation(point, input.text.toString())
                if (error != null) {
                    input.error = error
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

    @Suppress("MissingPermission")
    private fun enableMyLocationLayerIfPermitted() {
        if (hasLocationPermission()) {
            googleMap?.isMyLocationEnabled = true
        }
    }

    private fun applySystemBarInsets() {
        val baseTopPad = (8 * resources.displayMetrics.density).toInt()
        val baseBottomPadding = (12 * resources.displayMetrics.density).toInt()

        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.topMapOverlay.updatePadding(top = baseTopPad + bars.top)
            binding.scrollControls.updatePadding(bottom = baseBottomPadding + bars.bottom)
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
            val barHeight = if (isPinAdjustMode) view.height + (16 * resources.displayMetrics.density).toInt() else 0
            if (barHeight != mapBottomPaddingPx) {
                mapBottomPaddingPx = barHeight
                updateMapViewportPadding()
            }
        }
    }

    private fun enterPinAdjustMode(target: SearchTarget) {
        isPinAdjustMode = true
        activePinTarget = target
        pendingPinPoint = null

        binding.btnAdjustPins.text = "Done"
        binding.pinCrosshairContainer.visibility = View.VISIBLE
        binding.cardPinAdjustBar.visibility = View.VISIBLE

        val isPickup = target == SearchTarget.PICKUP
        binding.btnTogglePinTarget.text = if (isPickup) "Pickup" else "Drop"
        binding.btnConfirmPin.text = if (isPickup) "Set Pickup" else "Set Drop"
        val pinColor = Color.parseColor(if (isPickup) "#16A34A" else "#DC2626")
        ImageViewCompat.setImageTintList(binding.ivCrosshairPin, ColorStateList.valueOf(pinColor))

        val existing = if (isPickup) viewModel.uiState.value.pickup else viewModel.uiState.value.dropoff
        val fallback = if (isPickup) viewModel.uiState.value.dropoff else viewModel.uiState.value.pickup
        val focusPoint = existing ?: fallback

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
        updateMapViewportPadding()
    }

    private fun exitPinAdjustMode() {
        isPinAdjustMode = false
        pinResolveJob?.cancel()
        pendingPinPoint = null
        mapBottomPaddingPx = 0

        binding.btnAdjustPins.text = "Adjust Pin"
        binding.pinCrosshairContainer.visibility = View.GONE
        binding.cardPinAdjustBar.visibility = View.GONE
        updateMapViewportPadding()
        updateMapMarkers(viewModel.uiState.value.pickup, viewModel.uiState.value.dropoff)
    }

    private fun refreshPinPreview(latLng: LatLng) {
        val coordText = "${"%.5f".format(latLng.latitude)}, ${"%.5f".format(latLng.longitude)}"
        val prefix = if (activePinTarget == SearchTarget.PICKUP) "Pickup" else "Drop"
        binding.tvPinPreview.text = "Move map ($prefix): $coordText"

        pinResolveJob?.cancel()
        pinResolveJob = lifecycleScope.launch {
            val resolved = viewModel.resolveMapPin(
                latitude = latLng.latitude,
                longitude = latLng.longitude,
                fallbackTitle = if (activePinTarget == SearchTarget.PICKUP) "Pinned Pickup" else "Pinned Drop"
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
            if (targetMode == SearchTarget.PICKUP) "Pickup pin updated" else "Drop pin updated",
            Toast.LENGTH_SHORT
        ).show()
        exitPinAdjustMode()
    }

    private fun updateMapViewportPadding() {
        val effectiveBottom = if (isPinAdjustMode) mapBottomPaddingPx else 0
        googleMap?.setPadding(0, mapTopPaddingPx, 0, effectiveBottom)
        binding.pinCrosshairContainer.updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = mapTopPaddingPx
            bottomMargin = effectiveBottom
        }
    }
}
