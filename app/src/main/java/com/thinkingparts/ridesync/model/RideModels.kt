package com.thinkingparts.ridesync.model

enum class RideProvider(
    val displayName: String,
    val packageName: String,
    val brandColorHex: Long
) {
    UBER(
        displayName = "Uber",
        packageName = "com.ubercab",
        brandColorHex = 0xFF000000
    ),
    OLA(
        displayName = "Ola",
        packageName = "com.olacabs.customer",
        brandColorHex = 0xFF1C8E3E
    ),
    RAPIDO(
        displayName = "Rapido",
        packageName = "com.rapido.passenger",
        brandColorHex = 0xFFF9C935
    ),
    BHARAT_TAXI(
        displayName = "Bharat Taxi",
        packageName = "in.mobility.bharatTaxi",
        brandColorHex = 0xFF1D4ED8
    ),
    NAMMA_YATRI(
        displayName = "Namma Yatri",
        packageName = "in.juspay.nammayatri",
        brandColorHex = 0xFFEA580C
    );

    companion object {
        fun fromPackageName(pkg: String?): RideProvider? =
            entries.firstOrNull { it.packageName == pkg }
    }
}

enum class RideCategory(
    val displayName: String,
    val keywords: List<String>
) {
    BIKE("Bike", listOf("bike", "moto", "uber moto", "rapido bike")),
    AUTO("Auto", listOf("auto", "uber auto", "ola auto", "auto rickshaw")),
    MINI("Mini / Go", listOf("uber go", "ubergo", "mini", "cab", "cab economy", "go")),
    SEDAN("Sedan / Prime", listOf("premier", "prime", "sedan", "comfort")),
    SUV("SUV", listOf("uberxl", "uber xl", "prime suv", "cab xl", "suv", "xl"));

    companion object {
        fun orderedWithFirst(first: RideCategory): List<RideCategory> =
            listOf(first) + entries.filterNot { it == first }

        fun orderedWithSelectedFirst(
            first: RideCategory,
            selected: Set<RideCategory>
        ): List<RideCategory> {
            val selectedOrdered = orderedWithFirst(first).filter { it in selected }
            val unselectedOrdered = entries.filterNot { it in selected }
            return selectedOrdered + unselectedOrdered
        }
    }
}

data class LocationPoint(
    val name: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val label: String? = null
) {
    fun displayTitle(): String =
        if (!label.isNullOrBlank()) "$label · $name" else name

    fun hasValidCoordinates(): Boolean = isValidCoordinates(latitude, longitude)

    companion object {
        fun isValidCoordinates(lat: Double, lng: Double): Boolean =
            lat.isFinite() &&
                lng.isFinite() &&
                lat in -90.0..90.0 &&
                lng in -180.0..180.0 &&
                !(lat == 0.0 && lng == 0.0)

        fun addressOnly(
            address: String,
            name: String = address.substringBefore(",").trim().ifBlank { address }
        ): LocationPoint = LocationPoint(
            name = name.trim(),
            address = address.trim(),
            latitude = Double.NaN,
            longitude = Double.NaN
        )

        /** Parses `"lat, lng"` or `"lat lng"` strings and rejects out-of-range or null-island coordinates. */
        fun parseManualCoordinates(raw: String): Pair<Double, Double>? {
            val cleaned = raw.trim()
            if (cleaned.isEmpty()) return null
            val parts = cleaned.split(Regex("""\s*[,;\s]\s*"""))
            if (parts.size != 2) return null
            val lat = parts[0].toDoubleOrNull() ?: return null
            val lng = parts[1].toDoubleOrNull() ?: return null
            return if (isValidCoordinates(lat, lng)) lat to lng else null
        }

        fun sanitizeManualAddress(raw: String): String? {
            val trimmed = raw.trim()
            if (trimmed.length < 3) return null
            return trimmed
        }
    }
}

enum class QuoteSource {
    NOT_SCANNED,
    LIVE_ACCESSIBILITY_SCAN,
    ESTIMATED_FALLBACK
}

data class QuoteKey(
    val provider: RideProvider,
    val category: RideCategory
)

data class RideQuote(
    val provider: RideProvider,
    val category: RideCategory,
    val isAppInstalled: Boolean,
    val fareText: String? = null,
    val fareAmountInr: Double? = null,
    val etaText: String? = null,
    val matchedLabel: String? = null,
    val source: QuoteSource = QuoteSource.NOT_SCANNED,
    val updatedAtMillis: Long = 0L
)

enum class AutomationMode {
    /** Pre-fills destination, scans fare, selects ride category, and pauses before final Confirm/Book tap. */
    COMPARE_AND_PREFILL,

    /** Same as COMPARE_AND_PREFILL, plus automatically taps the final Confirm/Book button. */
    AUTO_CONFIRM_BOOKING
}

enum class AppAppearanceMode(val displayName: String) {
    LIGHT("Light Mode"),
    DARK("Dark Mode"),
    SYSTEM("Use Device Settings")
}

data class BookingRequest(
    val provider: RideProvider,
    val pickup: LocationPoint,
    val dropoff: LocationPoint,
    val category: RideCategory,
    val mode: AutomationMode,
    val timeoutMillis: Long = 30_000L,
    val targetCategories: List<RideCategory> = listOf(category)
)

data class BatchScanState(
    val isScanning: Boolean = false,
    val currentIndex: Int = 0,
    val totalCount: Int = 0,
    val currentProvider: RideProvider? = null
)

object BatchScanPlanner {
    fun buildQueue(
        installedMap: Map<RideProvider, Boolean>,
        preferredProviders: Set<RideProvider> = RideProvider.entries.toSet()
    ): List<RideProvider> =
        RideProvider.entries.filter { installedMap[it] == true && it in preferredProviders }
}

enum class AutomationPhase {
    IDLE,
    LAUNCHING_APP,
    ENTERING_PICKUP,
    ENTERING_DROPOFF,
    SCANNING_FARES,
    SELECTING_CATEGORY,
    AWAITING_USER_CONFIRM,
    TAPPING_BOOK,
    BOOKING_TRIGGERED,
    FAILED,
    CANCELLED
}

data class AutomationState(
    val phase: AutomationPhase = AutomationPhase.IDLE,
    val activeProvider: RideProvider? = null,
    val statusMessage: String = "Ready",
    val logs: List<String> = emptyList(),
    val lastQuote: RideQuote? = null
) {
    val isRunning: Boolean
        get() = phase in setOf(
            AutomationPhase.LAUNCHING_APP,
            AutomationPhase.ENTERING_PICKUP,
            AutomationPhase.ENTERING_DROPOFF,
            AutomationPhase.SCANNING_FARES,
            AutomationPhase.SELECTING_CATEGORY,
            AutomationPhase.TAPPING_BOOK
        )
}
