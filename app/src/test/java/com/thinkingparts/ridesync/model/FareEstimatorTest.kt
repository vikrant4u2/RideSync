package com.thinkingparts.ridesync.model

import org.junit.Assert.assertTrue
import org.junit.Test

class FareEstimatorTest {

    @Test
    fun `bike estimate is cheaper than sedan and sedan is cheaper than suv`() {
        val bike = FareEstimator.estimate(RideProvider.UBER, RideCategory.BIKE, 8.0)
        val sedan = FareEstimator.estimate(RideProvider.UBER, RideCategory.SEDAN, 8.0)
        val suv = FareEstimator.estimate(RideProvider.UBER, RideCategory.SUV, 8.0)
        assertTrue(bike.maxInr < sedan.minInr)
        assertTrue(sedan.maxInr < suv.minInr)
    }
}
