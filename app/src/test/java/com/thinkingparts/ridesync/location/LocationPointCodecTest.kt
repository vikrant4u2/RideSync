package com.thinkingparts.ridesync.location

import com.thinkingparts.ridesync.model.LocationPoint
import com.thinkingparts.ridesync.model.RideCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocationPointCodecTest {

    @Test
    fun `encodes and decodes location point preserving special characters`() {
        val original = LocationPoint(
            name = "Cafe\t& Co\nHub",
            address = "100 Feet Rd, Indiranagar, Bengaluru",
            latitude = 12.978412,
            longitude = 77.640834,
            label = "Work"
        )

        val decoded = LocationPointCodec.decode(LocationPointCodec.encode(original))
        assertEquals(original, decoded)
        assertEquals("Work · Cafe\t& Co\nHub", decoded?.displayTitle())
    }

    @Test
    fun `decodes legacy 4-field payload without label`() {
        val legacy = "Home\tIndiranagar\t12.9784\t77.6408"
        val decoded = LocationPointCodec.decode(legacy)
        assertEquals(LocationPoint("Home", "Indiranagar", 12.9784, 77.6408, label = null), decoded)
    }

    @Test
    fun `prependUnique preserves existing label and updateLabel updates matching spot`() {
        val labeledHome = LocationPoint("Indiranagar", "100 Feet Rd", 12.9784, 77.6408, label = "Home")
        val office = LocationPoint("MG Road", "Church St", 12.9756, 77.6066)

        val reselectedHome = LocationPoint("Indiranagar", "100 Feet Rd", 12.97841, 77.64081, label = null)
        val updated = LocationPointCodec.prependUnique(listOf(office, labeledHome), reselectedHome)
        assertEquals("Home", updated.first().label)

        val relabeled = LocationPointCodec.updateLabel(updated, office, "  Work ")
        assertEquals("Work", relabeled[1].label)

        // Duplicate label (case-insensitive) for a different spot is rejected.
        val duplicateOwner = LocationPointCodec.findDuplicateLabelOwner(relabeled, office, "home")
        assertEquals("Indiranagar", duplicateOwner?.name)
        val afterDuplicateAttempt = LocationPointCodec.updateLabel(relabeled, office, "home")
        assertEquals("Work", afterDuplicateAttempt[1].label)

        // Re-saving the same label on the same spot is allowed.
        assertNull(LocationPointCodec.findDuplicateLabelOwner(relabeled, reselectedHome, "HOME"))

        // Deleting a saved place removes only that matching spot.
        val afterDelete = LocationPointCodec.removeSpot(relabeled, reselectedHome)
        assertEquals(1, afterDelete.size)
        assertEquals("MG Road", afterDelete.first().name)
        assertEquals("Work", afterDelete.first().label)
    }

    @Test
    fun `decodes null or malformed payload as null`() {
        assertNull(LocationPointCodec.decode(null))
        assertNull(LocationPointCodec.decode("broken|payload"))
    }

    @Test
    fun `prependUnique moves existing match to front and caps list size`() {
        val p1 = LocationPoint("Home", "Street 1", 12.9700, 77.6400)
        val p2 = LocationPoint("Office", "Street 2", 12.9300, 77.6200)
        val p1Again = LocationPoint("Home", "Street 1", 12.97001, 77.64001)

        val updated = LocationPointCodec.prependUnique(listOf(p2, p1), p1Again, maxSize = 2)
        assertEquals(2, updated.size)
        assertEquals(p1Again, updated.first())
        assertEquals(p2, updated[1])

        val listEncoded = LocationPointCodec.encodeList(updated)
        assertEquals(updated, LocationPointCodec.decodeList(listEncoded))
    }

    @Test
    fun `decodeCategory restores saved ride type and falls back to auto`() {
        assertEquals(RideCategory.BIKE, LocationStorage.decodeCategory(RideCategory.BIKE.name))
        assertEquals(RideCategory.SEDAN, LocationStorage.decodeCategory(RideCategory.SEDAN.name))
        assertEquals(RideCategory.AUTO, LocationStorage.decodeCategory(null))
        assertEquals(RideCategory.AUTO, LocationStorage.decodeCategory("UNKNOWN"))
    }
}
