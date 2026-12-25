package com.thinkingparts.ridesync.location

import com.thinkingparts.ridesync.model.LocationPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LabeledPlaceShortcutPlannerTest {

    @Test
    fun `buildSpecs creates bounded deduplicated shortcuts and round-trips dropoff payload`() {
        val home = LocationPoint("WING-A15", "Borivali East", 19.2220, 72.8630, label = "Home")
        val recent = LocationPoint("Dadar", "Mumbai", 19.0178, 72.8478, label = null)
        val duplicateHome = LocationPoint("Alt Home", "Mira Rd", 19.2813, 72.8562, label = "home")
        val work = LocationPoint("FT Tower", "Andheri East", 19.1150, 72.8550, label = "  Work  ")
        val airport = LocationPoint("Terminal 2", "Sahar Rd", 19.0896, 72.8656, label = "Airport")

        val specs = LabeledPlaceShortcutPlanner.buildSpecs(
            savedLocations = listOf(home, recent, duplicateHome, work, airport),
            maxCount = 2
        )

        assertEquals(2, specs.size)
        assertEquals("Home", specs[0].shortLabel)
        assertEquals("Home · WING-A15", specs[0].longLabel)
        assertEquals("Work", specs[1].shortLabel)
        assertEquals("Work · FT Tower", specs[1].longLabel)
        assertEquals(home, LocationPointCodec.decode(specs[0].payload))
        assertEquals(work.copy(label = "Work"), LocationPointCodec.decode(specs[1].payload)?.let {
            it.copy(label = it.label?.trim())
        })
    }

    @Test
    fun `buildSpecs returns empty when maxCount is zero or no labeled places exist`() {
        val unlabeled = LocationPoint("Andheri", "Mumbai", 19.1197, 72.8464)
        assertTrue(LabeledPlaceShortcutPlanner.buildSpecs(listOf(unlabeled), maxCount = 4).isEmpty())

        val labeled = LocationPoint("FT Tower", "Andheri", 19.1150, 72.8550, label = "Work")
        assertTrue(LabeledPlaceShortcutPlanner.buildSpecs(listOf(labeled), maxCount = 0).isEmpty())
    }
}
