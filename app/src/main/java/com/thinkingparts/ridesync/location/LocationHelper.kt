package com.thinkingparts.ridesync.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import com.thinkingparts.ridesync.R
import com.thinkingparts.ridesync.RideSyncApp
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

class LocationHelper(private val context: Context) {

    private val fusedClient by lazy { LocationServices.getFusedLocationProviderClient(context) }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocationPoint(): LocationPoint? {
        val location = withTimeoutOrNull(4_000L) {
            suspendCancellableCoroutine<Location?> { cont ->
                val cts = CancellationTokenSource()
                cont.invokeOnCancellation { cts.cancel() }

                fusedClient.getCurrentLocation(Priority.PRIORITY_HIGH_ACCURACY, cts.token)
                    .addOnSuccessListener { loc ->
                        if (loc != null) {
                            cont.resume(loc)
                        } else {
                            fusedClient.lastLocation
                                .addOnSuccessListener { last -> cont.resume(last) }
                                .addOnFailureListener { cont.resume(null) }
                        }
                    }
                    .addOnFailureListener {
                        cont.resume(null)
                    }
            }
        } ?: getPlatformLastKnownLocation() ?: return null

        val address = reverseGeocode(location.latitude, location.longitude)
        return buildLocationPoint(
            lat = location.latitude,
            lng = location.longitude,
            address = address,
            fallbackTitle = RideSyncApp.localizedContext(context).getString(R.string.current_location_title)
        )
    }

    suspend fun reverseGeocodePoint(
        lat: Double,
        lng: Double,
        fallbackTitle: String = RideSyncApp.localizedContext(context).getString(R.string.pinned_location_title)
    ): LocationPoint {
        val address = reverseGeocode(lat, lng)
        return buildLocationPoint(
            lat = lat,
            lng = lng,
            address = address,
            fallbackTitle = fallbackTitle
        )
    }

    private fun buildLocationPoint(
        lat: Double,
        lng: Double,
        address: Address?,
        fallbackTitle: String
    ): LocationPoint {
        val formattedCoords = "${"%.5f".format(lat)}, ${"%.5f".format(lng)}"
        return LocationPoint(
            name = address?.featureName ?: fallbackTitle,
            address = address?.getAddressLine(0) ?: formattedCoords,
            latitude = lat,
            longitude = lng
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

    suspend fun searchAddressFallback(query: String): List<LocationPoint> = withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent() || query.isBlank()) return@withContext emptyList()
        val geocoder = Geocoder(context, Locale.getDefault())
        val addresses = geocodeFromName(geocoder, query, maxResults = 5)
        addresses.map { addr ->
            val fullAddress = addr.getAddressLine(0).orEmpty()
            LocationPoint(
                name = addr.featureName ?: fullAddress.substringBefore(",").ifBlank { query },
                address = fullAddress.ifBlank { query },
                latitude = addr.latitude,
                longitude = addr.longitude
            )
        }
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
