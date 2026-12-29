package com.thinkingparts.ridesync.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import androidx.core.location.LocationManagerCompat
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.google.android.libraries.places.api.Places
import com.google.android.libraries.places.api.model.AutocompletePrediction
import com.google.android.libraries.places.api.model.AutocompleteSessionToken
import com.google.android.libraries.places.api.model.Place
import com.google.android.libraries.places.api.net.FetchPlaceRequest
import com.google.android.libraries.places.api.net.FindAutocompletePredictionsRequest
import com.thinkingparts.ridesync.R
import com.thinkingparts.ridesync.RideSyncApp
import com.thinkingparts.ridesync.maps.BoundedTtlCache
import com.thinkingparts.ridesync.maps.FailureClassification
import com.thinkingparts.ridesync.maps.MapsCircuitBreaker
import com.thinkingparts.ridesync.maps.MapsErrorClassifier
import com.thinkingparts.ridesync.maps.MapsOperation
import com.thinkingparts.ridesync.maps.MapsOperationState
import com.thinkingparts.ridesync.maps.MapsRetryExecutor
import com.thinkingparts.ridesync.maps.MapsTelemetryTracker
import com.thinkingparts.ridesync.maps.MapsUiBannerType
import com.thinkingparts.ridesync.model.LocationPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class PlaceSearchSuggestion(
    val title: String,
    val subtitle: String,
    val placeId: String? = null,
    val resolvedPoint: LocationPoint? = null
)

class LocationHelper(
    private val context: Context,
    val circuitBreaker: MapsCircuitBreaker = MapsCircuitBreaker(),
    private val retryExecutor: MapsRetryExecutor = MapsRetryExecutor()
) {

    private val fusedClient by lazy { LocationServices.getFusedLocationProviderClient(context) }

    // Session-scoped bounded caches to avoid redundant API/Geocoder calls while honoring platform caching limits.
    private val reverseGeocodeCache = BoundedTtlCache<String, LocationPoint>(maxEntries = 30, ttlMillis = 300_000L)
    private val searchCache = BoundedTtlCache<String, List<PlaceSearchSuggestion>>(maxEntries = 30, ttlMillis = 180_000L)
    private val placeDetailsCache = BoundedTtlCache<String, LocationPoint>(maxEntries = 30, ttlMillis = 300_000L)

    fun isDeviceLocationEnabled(): Boolean {
        val manager = context.getSystemService(LocationManager::class.java) ?: return false
        return LocationManagerCompat.isLocationEnabled(manager)
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocationPoint(): LocationPoint? =
        when (val result = getCurrentLocationPointWithState(isNetworkAvailable = true)) {
            is MapsOperationState.Success -> result.data
            is MapsOperationState.PartialSuccess -> result.data
            else -> null
        }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocationPointWithState(
        isNetworkAvailable: Boolean
    ): MapsOperationState<LocationPoint> {
        if (!isDeviceLocationEnabled()) {
            MapsTelemetryTracker.onOperationFailure(
                MapsOperation.LOCATION_FETCH,
                FailureClassification.LOCATION,
                "GPS_DISABLED",
                isPermanent = false
            )
            return MapsOperationState.ServiceUnavailable(
                operation = MapsOperation.LOCATION_FETCH,
                classification = FailureClassification.LOCATION,
                reasonCode = "GPS_DISABLED",
                bannerType = MapsUiBannerType.GPS_DISABLED
            )
        }

        val locationResult: MapsOperationState<Location> = retryExecutor.execute(
            operation = MapsOperation.LOCATION_FETCH,
            circuitBreaker = circuitBreaker
        ) {
            fetchRawLocationOnce()
        }

        val location = when (locationResult) {
            is MapsOperationState.Success -> locationResult.data
            is MapsOperationState.PartialSuccess -> locationResult.data
            is MapsOperationState.Cancelled -> return MapsOperationState.Cancelled
            is MapsOperationState.PermanentError -> return locationResult
            is MapsOperationState.RecoverableError -> {
                val fallbackLast = getPlatformLastKnownLocation()
                if (fallbackLast != null && LocationPoint.isValidCoordinates(fallbackLast.latitude, fallbackLast.longitude)) {
                    MapsTelemetryTracker.onFallbackActivated(MapsOperation.LOCATION_FETCH, "PLATFORM_LAST_KNOWN")
                    fallbackLast
                } else {
                    return locationResult
                }
            }
            is MapsOperationState.ServiceUnavailable -> {
                val fallbackLast = getPlatformLastKnownLocation()
                if (fallbackLast != null && LocationPoint.isValidCoordinates(fallbackLast.latitude, fallbackLast.longitude)) {
                    MapsTelemetryTracker.onFallbackActivated(MapsOperation.LOCATION_FETCH, "PLATFORM_LAST_KNOWN")
                    fallbackLast
                } else {
                    return locationResult
                }
            }
            is MapsOperationState.Loading -> return MapsOperationState.Cancelled
        }

        if (!LocationPoint.isValidCoordinates(location.latitude, location.longitude)) {
            return MapsOperationState.PermanentError(
                operation = MapsOperation.LOCATION_FETCH,
                classification = FailureClassification.LOCATION,
                reasonCode = "INVALID_COORDS",
                bannerType = MapsUiBannerType.GPS_DISABLED
            )
        }

        val fallbackTitle = RideSyncApp.localizedContext(context).getString(R.string.current_location_title)
        return when (
            val reversed = reverseGeocodeWithState(
                lat = location.latitude,
                lng = location.longitude,
                fallbackTitle = fallbackTitle,
                isNetworkAvailable = isNetworkAvailable
            )
        ) {
            is MapsOperationState.Success -> MapsOperationState.Success(reversed.data)
            is MapsOperationState.PartialSuccess -> MapsOperationState.Success(reversed.data)
            else -> MapsOperationState.Success(
                buildLocationPoint(location.latitude, location.longitude, null, fallbackTitle)
            )
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun fetchRawLocationOnce(): MapsOperationState<Location> {
        var failureState: MapsOperationState<Location>? = null
        val location = withTimeoutOrNull(LOCATION_TIMEOUT_MS) {
            suspendCancellableCoroutine<Location?> { cont ->
                val cts = CancellationTokenSource()
                cont.invokeOnCancellation { cts.cancel() }

                try {
                    fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                        .addOnSuccessListener { loc ->
                            if (loc != null) {
                                cont.resume(loc)
                            } else {
                                fusedClient.lastLocation
                                    .addOnSuccessListener { last -> cont.resume(last) }
                                    .addOnFailureListener { e ->
                                        val code = (e as? ApiException)?.statusCode
                                        failureState = MapsErrorClassifier.classifyThrowable(
                                            MapsOperation.LOCATION_FETCH,
                                            e,
                                            statusCode = code
                                        )
                                        cont.resume(null)
                                    }
                            }
                        }
                        .addOnFailureListener { e ->
                            val code = (e as? ApiException)?.statusCode
                            failureState = MapsErrorClassifier.classifyThrowable(
                                MapsOperation.LOCATION_FETCH,
                                e,
                                statusCode = code
                            )
                            cont.resume(null)
                        }
                } catch (sec: SecurityException) {
                    failureState = MapsErrorClassifier.classifyThrowable(MapsOperation.LOCATION_FETCH, sec)
                    cont.resume(null)
                } catch (e: Exception) {
                    failureState = MapsErrorClassifier.classifyThrowable(MapsOperation.LOCATION_FETCH, e)
                    cont.resume(null)
                }
            }
        }
        return when {
            location != null -> MapsOperationState.Success(location)
            failureState != null -> failureState!!
            else -> MapsOperationState.RecoverableError(
                operation = MapsOperation.LOCATION_FETCH,
                classification = FailureClassification.TIMEOUT,
                reasonCode = "LOCATION_TIMEOUT",
                bannerType = MapsUiBannerType.REQUEST_TIMEOUT
            )
        }
    }

    suspend fun searchPlacesAndFallback(
        query: String,
        sessionToken: AutocompleteSessionToken?,
        isNetworkAvailable: Boolean
    ): MapsOperationState<List<PlaceSearchSuggestion>> {
        val clean = query.trim()
        if (clean.length < MapsRetryExecutor.MIN_SEARCH_QUERY_LENGTH) {
            return MapsOperationState.Success(emptyList())
        }

        val cacheKey = "search:${clean.lowercase(Locale.US)}"
        searchCache.get(cacheKey)?.let { cached ->
            return MapsOperationState.Success(cached)
        }

        if (!isNetworkAvailable) {
            return searchAddressFallbackWithState(clean, isNetworkAvailable = false)
        }

        val hasMapsKey = RideSyncApp.hasConfiguredMapsKey()
        if (hasMapsKey && circuitBreaker.allowRequest(MapsOperation.PLACES_AUTOCOMPLETE)) {
            val placesState = retryExecutor.execute(
                operation = MapsOperation.PLACES_AUTOCOMPLETE,
                circuitBreaker = circuitBreaker
            ) {
                fetchPlacesPredictionsOnce(clean, sessionToken, isNetworkAvailable)
            }
            when (placesState) {
                is MapsOperationState.Success -> {
                    val suggestions = placesState.data
                    if (suggestions.isNotEmpty()) {
                        searchCache.put(cacheKey, suggestions)
                        return MapsOperationState.Success(suggestions)
                    }
                    // Empty Places result: try Geocoder fallback before returning empty
                    val geoFallback = searchAddressFallbackWithState(clean, isNetworkAvailable)
                    if (geoFallback is MapsOperationState.Success && geoFallback.data.isNotEmpty()) {
                        searchCache.put(cacheKey, geoFallback.data)
                        return geoFallback
                    }
                    return MapsOperationState.Success(emptyList())
                }
                is MapsOperationState.Cancelled -> return MapsOperationState.Cancelled
                else -> {
                    MapsTelemetryTracker.onFallbackActivated(
                        MapsOperation.PLACES_AUTOCOMPLETE,
                        "ANDROID_GEOCODER"
                    )
                    val geoFallback = searchAddressFallbackWithState(clean, isNetworkAvailable)
                    if (geoFallback is MapsOperationState.Success && geoFallback.data.isNotEmpty()) {
                        searchCache.put(cacheKey, geoFallback.data)
                        return MapsOperationState.PartialSuccess(
                            data = geoFallback.data,
                            bannerType = MapsUiBannerType.PLACES_UNAVAILABLE
                        )
                    }
                    return placesState
                }
            }
        }

        MapsTelemetryTracker.onFallbackActivated(MapsOperation.PLACES_AUTOCOMPLETE, "ANDROID_GEOCODER")
        val geoFallback = searchAddressFallbackWithState(clean, isNetworkAvailable)
        if (geoFallback is MapsOperationState.Success && geoFallback.data.isNotEmpty()) {
            searchCache.put(cacheKey, geoFallback.data)
            return if (hasMapsKey) {
                MapsOperationState.PartialSuccess(geoFallback.data, MapsUiBannerType.PLACES_UNAVAILABLE)
            } else {
                geoFallback
            }
        }
        return geoFallback
    }

    private suspend fun fetchPlacesPredictionsOnce(
        query: String,
        sessionToken: AutocompleteSessionToken?,
        isNetworkAvailable: Boolean
    ): MapsOperationState<List<PlaceSearchSuggestion>> {
        RideSyncApp.ensurePlacesInitialized(context)
        val request = FindAutocompletePredictionsRequest.builder()
            .setQuery(query)
            .apply {
                if (sessionToken != null) setSessionToken(sessionToken)
            }
            .build()

        var errorState: MapsOperationState<List<PlaceSearchSuggestion>>? = null
        val predictions = withTimeoutOrNull(PLACES_TIMEOUT_MS) {
            suspendCancellableCoroutine<List<AutocompletePrediction>?> { cont ->
                try {
                    Places.createClient(context)
                        .findAutocompletePredictions(request)
                        .addOnSuccessListener { response ->
                            cont.resume(response.autocompletePredictions)
                        }
                        .addOnFailureListener { error ->
                            val statusCode = (error as? ApiException)?.statusCode
                            errorState = MapsErrorClassifier.classifyThrowable(
                                operation = MapsOperation.PLACES_AUTOCOMPLETE,
                                throwable = error,
                                statusCode = statusCode,
                                isNetworkAvailable = isNetworkAvailable
                            )
                            cont.resume(null)
                        }
                } catch (t: Throwable) {
                    errorState = MapsErrorClassifier.classifyThrowable(
                        operation = MapsOperation.PLACES_AUTOCOMPLETE,
                        throwable = t,
                        isNetworkAvailable = isNetworkAvailable
                    )
                    cont.resume(null)
                }
            }
        }

        if (predictions != null) {
            return MapsOperationState.Success(
                predictions.map { pred ->
                    PlaceSearchSuggestion(
                        title = pred.getPrimaryText(null).toString(),
                        subtitle = pred.getSecondaryText(null).toString().ifBlank {
                            pred.getFullText(null).toString()
                        },
                        placeId = pred.placeId
                    )
                }
            )
        }
        return errorState ?: MapsOperationState.RecoverableError(
            operation = MapsOperation.PLACES_AUTOCOMPLETE,
            classification = FailureClassification.TIMEOUT,
            reasonCode = "PLACES_TIMEOUT",
            bannerType = MapsUiBannerType.REQUEST_TIMEOUT
        )
    }

    suspend fun fetchPlaceDetailsResilient(
        placeId: String,
        fallbackTitle: String,
        fallbackAddress: String,
        sessionToken: AutocompleteSessionToken?,
        isNetworkAvailable: Boolean
    ): MapsOperationState<LocationPoint> {
        placeDetailsCache.get(placeId)?.let { cached ->
            return MapsOperationState.Success(cached)
        }

        val state = retryExecutor.execute(
            operation = MapsOperation.PLACES_FETCH_DETAILS,
            circuitBreaker = circuitBreaker
        ) {
            fetchPlaceDetailsOnce(placeId, fallbackTitle, fallbackAddress, sessionToken, isNetworkAvailable)
        }
        if (state is MapsOperationState.Success) {
            placeDetailsCache.put(placeId, state.data)
            return state
        }
        // Fallback to Geocoder by address before failing
        val cleanAddr = fallbackAddress.ifBlank { fallbackTitle }
        val geo = searchAddressFallback(cleanAddr).firstOrNull()
        if (geo != null && geo.hasValidCoordinates()) {
            MapsTelemetryTracker.onFallbackActivated(MapsOperation.PLACES_FETCH_DETAILS, "ANDROID_GEOCODER")
            return MapsOperationState.PartialSuccess(geo, MapsUiBannerType.PLACES_UNAVAILABLE)
        }
        return state
    }

    private suspend fun fetchPlaceDetailsOnce(
        placeId: String,
        fallbackTitle: String,
        fallbackAddress: String,
        sessionToken: AutocompleteSessionToken?,
        isNetworkAvailable: Boolean
    ): MapsOperationState<LocationPoint> {
        RideSyncApp.ensurePlacesInitialized(context)
        // Request only minimum required Place fields to keep billing tier minimal.
        val fields = listOf(
            Place.Field.ID,
            Place.Field.DISPLAY_NAME,
            Place.Field.FORMATTED_ADDRESS,
            Place.Field.LOCATION
        )
        val request = FetchPlaceRequest.builder(placeId, fields)
            .apply {
                if (sessionToken != null) setSessionToken(sessionToken)
            }
            .build()

        var errorState: MapsOperationState<LocationPoint>? = null
        val point = withTimeoutOrNull(PLACES_TIMEOUT_MS) {
            suspendCancellableCoroutine<LocationPoint?> { cont ->
                try {
                    Places.createClient(context)
                        .fetchPlace(request)
                        .addOnSuccessListener { response ->
                            val place = response.place
                            val latLng = place.location
                            if (latLng != null && LocationPoint.isValidCoordinates(latLng.latitude, latLng.longitude)) {
                                cont.resume(
                                    LocationPoint(
                                        name = place.displayName ?: fallbackTitle.ifBlank {
                                            RideSyncApp.localizedContext(context).getString(R.string.selected_place_fallback)
                                        },
                                        address = place.formattedAddress ?: fallbackAddress.ifBlank { fallbackTitle },
                                        latitude = latLng.latitude,
                                        longitude = latLng.longitude
                                    )
                                )
                            } else {
                                errorState = MapsOperationState.PermanentError(
                                    operation = MapsOperation.PLACES_FETCH_DETAILS,
                                    classification = FailureClassification.LOCATION,
                                    reasonCode = "MISSING_OR_INVALID_PLACE_COORDS",
                                    bannerType = MapsUiBannerType.PLACES_UNAVAILABLE
                                )
                                cont.resume(null)
                            }
                        }
                        .addOnFailureListener { error ->
                            val statusCode = (error as? ApiException)?.statusCode
                            errorState = MapsErrorClassifier.classifyThrowable(
                                operation = MapsOperation.PLACES_FETCH_DETAILS,
                                throwable = error,
                                statusCode = statusCode,
                                isNetworkAvailable = isNetworkAvailable
                            )
                            cont.resume(null)
                        }
                } catch (t: Throwable) {
                    errorState = MapsErrorClassifier.classifyThrowable(
                        operation = MapsOperation.PLACES_FETCH_DETAILS,
                        throwable = t,
                        isNetworkAvailable = isNetworkAvailable
                    )
                    cont.resume(null)
                }
            }
        }

        if (point != null) return MapsOperationState.Success(point)
        return errorState ?: MapsOperationState.RecoverableError(
            operation = MapsOperation.PLACES_FETCH_DETAILS,
            classification = FailureClassification.TIMEOUT,
            reasonCode = "FETCH_PLACE_TIMEOUT",
            bannerType = MapsUiBannerType.REQUEST_TIMEOUT
        )
    }

    @SuppressLint("MissingPermission")
    private fun getPlatformLastKnownLocation(): Location? {
        val manager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
        val providers = listOf(
            LocationManager.GPS_PROVIDER,
            LocationManager.NETWORK_PROVIDER,
            LocationManager.PASSIVE_PROVIDER
        )
        return providers.mapNotNull { provider ->
            runCatching { manager.getLastKnownLocation(provider) }.getOrNull()
        }.maxByOrNull { it.time }
    }

    suspend fun searchAddressFallback(query: String): List<LocationPoint> =
        when (val res = searchAddressFallbackWithState(query, isNetworkAvailable = true)) {
            is MapsOperationState.Success -> res.data.mapNotNull { it.resolvedPoint }
            is MapsOperationState.PartialSuccess -> res.data.mapNotNull { it.resolvedPoint }
            else -> emptyList()
        }

    suspend fun searchAddressFallbackWithState(
        query: String,
        isNetworkAvailable: Boolean
    ): MapsOperationState<List<PlaceSearchSuggestion>> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isBlank()) return@withContext MapsOperationState.Success(emptyList())
        if (!Geocoder.isPresent()) {
            return@withContext MapsOperationState.ServiceUnavailable(
                operation = MapsOperation.GEOCODE,
                classification = FailureClassification.SERVICE_UNAVAILABLE,
                reasonCode = "GEOCODER_ABSENT",
                bannerType = MapsUiBannerType.PLACES_UNAVAILABLE
            )
        }
        if (!isNetworkAvailable) {
            return@withContext MapsOperationState.RecoverableError(
                operation = MapsOperation.GEOCODE,
                classification = FailureClassification.NETWORK,
                reasonCode = "GEOCODE_OFFLINE",
                bannerType = MapsUiBannerType.NETWORK_UNAVAILABLE,
                canAutoRetry = false
            )
        }

        val geocoder = Geocoder(context, Locale.getDefault())
        try {
            val addresses = withTimeoutOrNull(GEOCODE_TIMEOUT_MS) {
                geocodeFromName(geocoder, clean, maxResults = 5)
            } ?: return@withContext MapsOperationState.RecoverableError(
                operation = MapsOperation.GEOCODE,
                classification = FailureClassification.TIMEOUT,
                reasonCode = "GEOCODE_TIMEOUT",
                bannerType = MapsUiBannerType.REQUEST_TIMEOUT
            )

            val points = addresses
                .filter { LocationPoint.isValidCoordinates(it.latitude, it.longitude) }
                .map { addr ->
                    val fullAddress = addr.getAddressLine(0).orEmpty()
                    val point = LocationPoint(
                        name = addr.featureName ?: fullAddress.substringBefore(",").ifBlank { clean },
                        address = fullAddress.ifBlank { clean },
                        latitude = addr.latitude,
                        longitude = addr.longitude
                    )
                    PlaceSearchSuggestion(
                        title = point.name,
                        subtitle = point.address,
                        resolvedPoint = point
                    )
                }
            MapsOperationState.Success(points)
        } catch (t: Throwable) {
            MapsErrorClassifier.classifyThrowable(
                operation = MapsOperation.GEOCODE,
                throwable = t,
                isNetworkAvailable = isNetworkAvailable
            )
        }
    }

    suspend fun reverseGeocodePoint(
        lat: Double,
        lng: Double,
        fallbackTitle: String = RideSyncApp.localizedContext(context).getString(R.string.pinned_location_title)
    ): LocationPoint =
        when (val result = reverseGeocodeWithState(lat, lng, fallbackTitle, isNetworkAvailable = true)) {
            is MapsOperationState.Success -> result.data
            is MapsOperationState.PartialSuccess -> result.data
            else -> buildLocationPoint(lat, lng, null, fallbackTitle)
        }

    suspend fun reverseGeocodeWithState(
        lat: Double,
        lng: Double,
        fallbackTitle: String,
        isNetworkAvailable: Boolean
    ): MapsOperationState<LocationPoint> {
        if (!LocationPoint.isValidCoordinates(lat, lng)) {
            return MapsOperationState.PermanentError(
                operation = MapsOperation.REVERSE_GEOCODE,
                classification = FailureClassification.LOCATION,
                reasonCode = "INVALID_COORDS",
                bannerType = MapsUiBannerType.PLACES_UNAVAILABLE
            )
        }

        val cacheKey = "${"%.4f".format(Locale.US, lat)},${"%.4f".format(Locale.US, lng)}"
        reverseGeocodeCache.get(cacheKey)?.let { cached ->
            return MapsOperationState.Success(cached)
        }

        if (!Geocoder.isPresent() || !isNetworkAvailable) {
            return MapsOperationState.PartialSuccess(
                data = buildLocationPoint(lat, lng, null, fallbackTitle),
                bannerType = if (!isNetworkAvailable) {
                    MapsUiBannerType.NETWORK_UNAVAILABLE
                } else {
                    MapsUiBannerType.PLACES_UNAVAILABLE
                }
            )
        }

        val address = withTimeoutOrNull(GEOCODE_TIMEOUT_MS) {
            reverseGeocode(lat, lng)
        }
        val point = buildLocationPoint(lat, lng, address, fallbackTitle)
        if (address != null) {
            reverseGeocodeCache.put(cacheKey, point)
            return MapsOperationState.Success(point)
        }
        return MapsOperationState.PartialSuccess(point, MapsUiBannerType.PLACES_UNAVAILABLE)
    }

    private fun buildLocationPoint(
        lat: Double,
        lng: Double,
        address: Address?,
        fallbackTitle: String
    ): LocationPoint {
        val formattedCoords = if (LocationPoint.isValidCoordinates(lat, lng)) {
            "${"%.5f".format(Locale.US, lat)}, ${"%.5f".format(Locale.US, lng)}"
        } else {
            fallbackTitle
        }
        return LocationPoint(
            name = address?.featureName ?: fallbackTitle,
            address = address?.getAddressLine(0) ?: formattedCoords,
            latitude = lat,
            longitude = lng
        )
    }

    private suspend fun reverseGeocode(lat: Double, lng: Double): Address? = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext null
        val geocoder = Geocoder(context, Locale.getDefault())
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine<Address?> { cont ->
                    geocoder.getFromLocation(lat, lng, 1) { list ->
                        cont.resume(list.firstOrNull())
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
            }
        } catch (_: Exception) {
            null
        }
    }

    private suspend fun geocodeFromName(
        geocoder: Geocoder,
        query: String,
        maxResults: Int
    ): List<Address> {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                suspendCancellableCoroutine<List<Address>> { cont ->
                    geocoder.getFromLocationName(query, maxResults) { list ->
                        cont.resume(list)
                    }
                }
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocationName(query, maxResults).orEmpty()
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val EARTH_RADIUS_KM = 6371.0
        private const val LOCATION_TIMEOUT_MS = 5_000L
        private const val PLACES_TIMEOUT_MS = 8_000L
        private const val GEOCODE_TIMEOUT_MS = 6_000L

        fun safeDistanceKm(a: LocationPoint, b: LocationPoint): Double? {
            if (!a.hasValidCoordinates() || !b.hasValidCoordinates()) return null
            return distanceKm(a, b)
        }

        fun distanceKm(a: LocationPoint, b: LocationPoint): Double {
            val dLat = Math.toRadians(b.latitude - a.latitude)
            val dLng = Math.toRadians(b.longitude - a.longitude)
            val sinLat = sin(dLat / 2).pow(2)
            val sinLng = sin(dLng / 2).pow(2)
            val h = sinLat + cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sinLng
            val c = 2 * atan2(sqrt(h), sqrt(1 - h))
            return EARTH_RADIUS_KM * c
        }
    }
}
