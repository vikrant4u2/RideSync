package com.thinkingparts.ridesync.location

import android.content.Context
import com.thinkingparts.ridesync.model.AppAppearanceMode
import com.thinkingparts.ridesync.model.LocationPoint
import com.thinkingparts.ridesync.model.RideCategory
import com.thinkingparts.ridesync.model.RideProvider
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.math.abs

/**
 * Pure-Kotlin lossless serializer for [LocationPoint] and recent-location lists.
 */
object LocationPointCodec {

    private const val FIELD_SEP = "\t"
    private const val RECORD_SEP = "\n"

    fun encode(point: LocationPoint): String {
        val name = URLEncoder.encode(point.name, StandardCharsets.UTF_8.name())
        val address = URLEncoder.encode(point.address, StandardCharsets.UTF_8.name())
        val label = point.label?.trim()?.takeIf { it.isNotEmpty() }
            ?.let { URLEncoder.encode(it, StandardCharsets.UTF_8.name()) }
            .orEmpty()
        return listOf(
            name,
            address,
            point.latitude.toString(),
            point.longitude.toString(),
            label
        ).joinToString(FIELD_SEP)
    }

    fun decode(raw: String?): LocationPoint? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split(FIELD_SEP)
        if (parts.size != 4 && parts.size != 5) return null
        val lat = parts[2].toDoubleOrNull() ?: return null
        val lng = parts[3].toDoubleOrNull() ?: return null
        return try {
            val rawLabel = parts.getOrNull(4)?.takeIf { it.isNotBlank() }
            val decodedLabel = rawLabel?.let { URLDecoder.decode(it, StandardCharsets.UTF_8.name()) }
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
            LocationPoint(
                name = URLDecoder.decode(parts[0], StandardCharsets.UTF_8.name()),
                address = URLDecoder.decode(parts[1], StandardCharsets.UTF_8.name()),
                latitude = lat,
                longitude = lng,
                label = decodedLabel
            )
        } catch (_: Exception) {
            null
        }
    }

    fun encodeList(points: List<LocationPoint>): String =
        points.joinToString(RECORD_SEP) { encode(it) }

    fun decodeList(raw: String?): List<LocationPoint> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(RECORD_SEP).mapNotNull { decode(it) }
    }

    fun prependUnique(
        existing: List<LocationPoint>,
        newPoint: LocationPoint,
        maxSize: Int = 8
    ): List<LocationPoint> {
        val matching = existing.firstOrNull { isSameSpot(it, newPoint) }
        val resolvedPoint = if (newPoint.label.isNullOrBlank() && !matching?.label.isNullOrBlank()) {
            newPoint.copy(label = matching?.label)
        } else {
            newPoint
        }
        val filtered = existing.filterNot { isSameSpot(it, newPoint) }
        return (listOf(resolvedPoint) + filtered).take(maxSize)
    }

    fun findDuplicateLabelOwner(
        existing: List<LocationPoint>,
        target: LocationPoint,
        candidateLabel: String?
    ): LocationPoint? {
        val cleanLabel = candidateLabel?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return existing.firstOrNull { point ->
            !isSameSpot(point, target) &&
                point.label?.trim()?.equals(cleanLabel, ignoreCase = true) == true
        }
    }

    fun updateLabel(
        existing: List<LocationPoint>,
        target: LocationPoint,
        newLabel: String?
    ): List<LocationPoint> {
        val cleanLabel = newLabel?.trim()?.takeIf { it.isNotEmpty() }
        if (findDuplicateLabelOwner(existing, target, cleanLabel) != null) {
            return existing
        }
        return existing.map { point ->
            if (isSameSpot(point, target)) point.copy(label = cleanLabel) else point
        }
    }

    fun removeSpot(
        existing: List<LocationPoint>,
        target: LocationPoint
    ): List<LocationPoint> = existing.filterNot { isSameSpot(it, target) }

    fun isSameSpot(a: LocationPoint, b: LocationPoint): Boolean {
        val closeCoords = a.hasValidCoordinates() && b.hasValidCoordinates() &&
            abs(a.latitude - b.latitude) < 0.0001 &&
            abs(a.longitude - b.longitude) < 0.0001
        return closeCoords || (a.name.equals(b.name, ignoreCase = true) && a.address.equals(b.address, ignoreCase = true))
    }

    /** Returns the candidate saved location nearest to [target], or null when [candidates] has no valid coordinates. */
    fun findClosest(
        target: LocationPoint,
        candidates: List<LocationPoint>
    ): LocationPoint? {
        if (!target.hasValidCoordinates()) return null
        return candidates
            .filter { it.hasValidCoordinates() }
            .minByOrNull { candidate -> LocationHelper.distanceKm(target, candidate) }
    }

    /** Returns saved locations that have an explicit user label for quick access. */
    fun labeledPlaces(candidates: List<LocationPoint>): List<LocationPoint> =
        candidates.filter { !it.label.isNullOrBlank() }
}

/**
 * Persists the last set Pickup, Dropoff, and recent locations locally in SharedPreferences.
 */
class LocationStorage(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveLastPickup(point: LocationPoint?) {
        prefs.edit().apply {
            if (point == null) remove(KEY_LAST_PICKUP)
            else putString(KEY_LAST_PICKUP, LocationPointCodec.encode(point))
        }.apply()
    }

    fun loadLastPickup(): LocationPoint? =
        LocationPointCodec.decode(prefs.getString(KEY_LAST_PICKUP, null))

    fun saveLastDropoff(point: LocationPoint?) {
        prefs.edit().apply {
            if (point == null) remove(KEY_LAST_DROPOFF)
            else putString(KEY_LAST_DROPOFF, LocationPointCodec.encode(point))
        }.apply()
    }

    fun loadLastDropoff(): LocationPoint? =
        LocationPointCodec.decode(prefs.getString(KEY_LAST_DROPOFF, null))

    fun addRecentLocation(point: LocationPoint): List<LocationPoint> {
        val updated = LocationPointCodec.prependUnique(loadRecentLocations(), point)
        prefs.edit()
            .putString(KEY_RECENT_LOCATIONS, LocationPointCodec.encodeList(updated))
            .apply()
        return updated
    }

    fun resolveWithSavedLabel(point: LocationPoint): LocationPoint {
        if (!point.label.isNullOrBlank()) return point
        val match = loadRecentLocations().firstOrNull { LocationPointCodec.isSameSpot(it, point) }
        return if (!match?.label.isNullOrBlank()) point.copy(label = match?.label) else point
    }

    sealed interface LabelUpdateResult {
        data class Updated(val locations: List<LocationPoint>) : LabelUpdateResult
        data class DuplicateLabel(val existingOwner: LocationPoint) : LabelUpdateResult
    }

    fun updateLocationLabel(target: LocationPoint, newLabel: String?): LabelUpdateResult {
        val cleanLabel = newLabel?.trim()?.takeIf { it.isNotEmpty() }
        val existing = loadRecentLocations()
        val duplicateOwner = LocationPointCodec.findDuplicateLabelOwner(existing, target, cleanLabel)
        if (duplicateOwner != null) {
            return LabelUpdateResult.DuplicateLabel(duplicateOwner)
        }

        val updatedList = LocationPointCodec.updateLabel(existing, target, cleanLabel)
        val editor = prefs.edit()
            .putString(KEY_RECENT_LOCATIONS, LocationPointCodec.encodeList(updatedList))

        loadLastPickup()?.let { pickup ->
            if (LocationPointCodec.isSameSpot(pickup, target)) {
                editor.putString(KEY_LAST_PICKUP, LocationPointCodec.encode(pickup.copy(label = cleanLabel)))
            }
        }
        loadLastDropoff()?.let { dropoff ->
            if (LocationPointCodec.isSameSpot(dropoff, target)) {
                editor.putString(KEY_LAST_DROPOFF, LocationPointCodec.encode(dropoff.copy(label = cleanLabel)))
            }
        }
        editor.apply()
        return LabelUpdateResult.Updated(updatedList)
    }

    fun removeSavedLocation(target: LocationPoint): List<LocationPoint> {
        val updatedList = LocationPointCodec.removeSpot(loadRecentLocations(), target)
        val editor = prefs.edit()
            .putString(KEY_RECENT_LOCATIONS, LocationPointCodec.encodeList(updatedList))

        loadLastPickup()?.let { pickup ->
            if (LocationPointCodec.isSameSpot(pickup, target)) {
                editor.remove(KEY_LAST_PICKUP)
            }
        }
        loadLastDropoff()?.let { dropoff ->
            if (LocationPointCodec.isSameSpot(dropoff, target)) {
                editor.remove(KEY_LAST_DROPOFF)
            }
        }
        editor.apply()
        return updatedList
    }

    fun loadRecentLocations(): List<LocationPoint> =
        LocationPointCodec.decodeList(prefs.getString(KEY_RECENT_LOCATIONS, null))

    fun saveLastCategory(category: RideCategory) {
        prefs.edit().putString(KEY_LAST_CATEGORY, category.name).apply()
    }

    fun loadLastCategory(): RideCategory =
        decodeCategory(prefs.getString(KEY_LAST_CATEGORY, null))

    fun saveSelectedCategories(categories: Set<RideCategory>) {
        val safe = categories.ifEmpty { setOf(loadLastCategory()) }
        prefs.edit().putString(KEY_SELECTED_CATEGORIES, encodeCategories(safe)).apply()
    }

    fun loadSelectedCategories(): Set<RideCategory> =
        decodeCategories(prefs.getString(KEY_SELECTED_CATEGORIES, null), fallback = loadLastCategory())

    fun savePreferredScanProviders(providers: Set<RideProvider>) {
        val safe = providers.ifEmpty { RideProvider.entries.toSet() }
        prefs.edit().putString(KEY_PREFERRED_SCAN_PROVIDERS, encodeProviders(safe)).apply()
    }

    fun loadPreferredScanProviders(): Set<RideProvider> =
        decodeProviders(prefs.getString(KEY_PREFERRED_SCAN_PROVIDERS, null))

    fun saveAppearanceMode(mode: AppAppearanceMode) {
        prefs.edit().putString(KEY_APPEARANCE_MODE, mode.name).apply()
    }

    fun loadAppearanceMode(): AppAppearanceMode =
        decodeAppearanceMode(prefs.getString(KEY_APPEARANCE_MODE, null))

    fun saveLanguageTag(tag: String) {
        prefs.edit().putString(KEY_APP_LANGUAGE, AppLanguageCatalog.resolveTag(tag)).apply()
    }

    fun loadLanguageTag(): String =
        AppLanguageCatalog.resolveTag(prefs.getString(KEY_APP_LANGUAGE, null))

    fun clearAll() {
        prefs.edit()
            .remove(KEY_LAST_PICKUP)
            .remove(KEY_LAST_DROPOFF)
            .remove(KEY_RECENT_LOCATIONS)
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "ridesync_locations"
        private const val KEY_LAST_PICKUP = "last_pickup"
        private const val KEY_LAST_DROPOFF = "last_dropoff"
        private const val KEY_RECENT_LOCATIONS = "recent_locations"
        private const val KEY_LAST_CATEGORY = "last_ride_category"
        private const val KEY_SELECTED_CATEGORIES = "selected_ride_categories"
        private const val KEY_PREFERRED_SCAN_PROVIDERS = "preferred_scan_providers"
        private const val KEY_APPEARANCE_MODE = "app_appearance_mode"
        private const val KEY_APP_LANGUAGE = "app_language_tag"

        fun decodeAppearanceMode(raw: String?): AppAppearanceMode =
            AppAppearanceMode.entries.firstOrNull { it.name == raw } ?: AppAppearanceMode.SYSTEM

        fun decodeCategory(raw: String?): RideCategory =
            RideCategory.entries.firstOrNull { it.name == raw } ?: RideCategory.AUTO

        fun encodeCategories(categories: Set<RideCategory>): String =
            categories.joinToString(",") { it.name }

        fun decodeCategories(raw: String?, fallback: RideCategory = RideCategory.AUTO): Set<RideCategory> {
            if (raw.isNullOrBlank()) return setOf(fallback)
            val parsed = raw.split(",")
                .mapNotNull { token -> RideCategory.entries.firstOrNull { it.name == token.trim() } }
                .toSet()
            return parsed.ifEmpty { setOf(fallback) }
        }

        fun encodeProviders(providers: Set<RideProvider>): String =
            RideProvider.entries.filter { it in providers }.joinToString(",") { it.name }

        fun decodeProviders(raw: String?): Set<RideProvider> {
            if (raw.isNullOrBlank()) return RideProvider.entries.toSet()
            val parsed = raw.split(",")
                .mapNotNull { token -> RideProvider.entries.firstOrNull { it.name == token.trim() } }
                .toSet()
            return parsed.ifEmpty { RideProvider.entries.toSet() }
        }
    }
}
