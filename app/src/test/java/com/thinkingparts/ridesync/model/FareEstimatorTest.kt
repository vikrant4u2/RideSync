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

    @Test
    fun `bharat taxi estimates scale monotonically from auto to suv`() {
        val auto = FareEstimator.estimate(RideProvider.BHARAT_TAXI, RideCategory.AUTO, 10.0)
        val mini = FareEstimator.estimate(RideProvider.BHARAT_TAXI, RideCategory.MINI, 10.0)
        val sedan = FareEstimator.estimate(RideProvider.BHARAT_TAXI, RideCategory.SEDAN, 10.0)
        val suv = FareEstimator.estimate(RideProvider.BHARAT_TAXI, RideCategory.SUV, 10.0)
        assertTrue(auto.minInr < mini.minInr)
        assertTrue(mini.minInr < sedan.minInr)
        assertTrue(sedan.maxInr < suv.minInr)
    }

    @Test
    fun `namma yatri estimates scale monotonically from auto to suv`() {
        val auto = FareEstimator.estimate(RideProvider.NAMMA_YATRI, RideCategory.AUTO, 10.0)
        val mini = FareEstimator.estimate(RideProvider.NAMMA_YATRI, RideCategory.MINI, 10.0)
        val sedan = FareEstimator.estimate(RideProvider.NAMMA_YATRI, RideCategory.SEDAN, 10.0)
        val suv = FareEstimator.estimate(RideProvider.NAMMA_YATRI, RideCategory.SUV, 10.0)
        assertTrue(auto.minInr < mini.minInr)
        assertTrue(mini.minInr < sedan.minInr)
        assertTrue(sedan.maxInr < suv.minInr)
    }
}
