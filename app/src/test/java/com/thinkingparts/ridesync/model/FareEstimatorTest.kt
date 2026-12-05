package com.thinkingparts.ridesync.model

import org.junit.Assert.assertTrue
import org.junit.Test

class FareEstimatorTest {

    @Test
    fun `bike estimate is cheaper than sedan estimate for same distance`() {
        val bike = FareEstimator.estimate(RideProvider.UBER, RideCategory.BIKE, 8.0)
        val sedan = FareEstimator.estimate(RideProvider.UBER, RideCategory.SEDAN, 8.0)
        assertTrue(bike.maxInr < sedan.minInr)
    }
}
