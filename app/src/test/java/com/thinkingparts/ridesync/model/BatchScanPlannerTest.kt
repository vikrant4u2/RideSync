package com.thinkingparts.ridesync.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BatchScanPlannerTest {

    @Test
    fun `buildQueue includes only installed providers in display order`() {
        val installed = mapOf(
            RideProvider.UBER to true,
            RideProvider.OLA to false,
            RideProvider.RAPIDO to true,
            RideProvider.BHARAT_TAXI to true,
            RideProvider.NAMMA_YATRI to true
        )

        assertEquals(
            listOf(RideProvider.UBER, RideProvider.RAPIDO, RideProvider.BHARAT_TAXI, RideProvider.NAMMA_YATRI),
            BatchScanPlanner.buildQueue(installed)
        )
    }

    @Test
    fun `buildQueue returns empty when no providers are installed`() {
        val none = RideProvider.entries.associateWith { false }
        assertTrue(BatchScanPlanner.buildQueue(none).isEmpty())
    }

    @Test
    fun `buildQueue filters out installed providers excluded from user default preferences`() {
        val installed = RideProvider.entries.associateWith { true }
        val preferred = setOf(RideProvider.OLA, RideProvider.NAMMA_YATRI)

        assertEquals(
            listOf(RideProvider.OLA, RideProvider.NAMMA_YATRI),
            BatchScanPlanner.buildQueue(installed, preferred)
        )
    }

    @Test
    fun `buildQueue returns empty when preferred providers are not installed`() {
        val installed = mapOf(
            RideProvider.UBER to true,
            RideProvider.OLA to true,
            RideProvider.RAPIDO to false,
            RideProvider.BHARAT_TAXI to false,
            RideProvider.NAMMA_YATRI to false
        )
        val preferred = setOf(RideProvider.RAPIDO, RideProvider.NAMMA_YATRI)

        assertTrue(BatchScanPlanner.buildQueue(installed, preferred).isEmpty())
    }
}
