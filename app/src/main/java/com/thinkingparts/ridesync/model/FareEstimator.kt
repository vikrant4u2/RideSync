package com.thinkingparts.ridesync.model

import kotlin.math.roundToInt

/**
 * Computes baseline rough fare ranges by distance and category before live Accessibility scans run.
 */
object FareEstimator {

    data class EstimateRange(
        val minInr: Int,
        val maxInr: Int
    ) {
        fun formatted(): String = "Est. ₹$minInr–₹$maxInr"
    }

    fun estimate(
        provider: RideProvider,
        category: RideCategory,
        distanceKm: Double
    ): EstimateRange {
        val safeKm = distanceKm.coerceAtLeast(1.0)
        val (base, perKm) = when (category) {
            RideCategory.BIKE -> when (provider) {
                RideProvider.RAPIDO -> 20.0 to 6.5
                RideProvider.BHARAT_TAXI -> 20.0 to 6.5
                RideProvider.NAMMA_YATRI -> 20.0 to 6.5
                RideProvider.OLA -> 22.0 to 7.0
                RideProvider.UBER -> 24.0 to 7.5
            }
            RideCategory.AUTO -> when (provider) {
                RideProvider.BHARAT_TAXI -> 27.0 to 10.5
                RideProvider.NAMMA_YATRI -> 28.0 to 10.5
                RideProvider.RAPIDO -> 28.0 to 11.0
                RideProvider.OLA -> 30.0 to 12.0
                RideProvider.UBER -> 32.0 to 12.5
            }
            RideCategory.MINI -> when (provider) {
                RideProvider.BHARAT_TAXI -> 44.0 to 13.5
                RideProvider.NAMMA_YATRI -> 45.0 to 13.5
                RideProvider.RAPIDO -> 45.0 to 14.0
                RideProvider.OLA -> 48.0 to 15.0
                RideProvider.UBER -> 50.0 to 15.5
            }
            RideCategory.SEDAN -> when (provider) {
                RideProvider.BHARAT_TAXI -> 64.0 to 17.5
                RideProvider.NAMMA_YATRI -> 65.0 to 17.5
                RideProvider.RAPIDO -> 65.0 to 18.0
                RideProvider.OLA -> 70.0 to 19.0
                RideProvider.UBER -> 75.0 to 20.0
            }
            RideCategory.SUV -> when (provider) {
                RideProvider.BHARAT_TAXI -> 102.0 to 25.5
                RideProvider.NAMMA_YATRI -> 104.0 to 25.5
                RideProvider.RAPIDO -> 105.0 to 26.0
                RideProvider.OLA -> 110.0 to 27.5
                RideProvider.UBER -> 115.0 to 29.0
            }
        }

        val mid = base + safeKm * perKm
        val min = (mid * 0.9).roundToInt().coerceAtLeast(20)
        val max = (mid * 1.15).roundToInt().coerceAtLeast(min + 10)
        return EstimateRange(minInr = min, maxInr = max)
    }
}
