package com.thinkingparts.ridesync.location

import com.thinkingparts.ridesync.model.AppAppearanceMode
import com.thinkingparts.ridesync.model.LocationPoint
import com.thinkingparts.ridesync.model.RideCategory
import com.thinkingparts.ridesync.model.RideProvider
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
        assertEquals(RideCategory.SUV, LocationStorage.decodeCategory(RideCategory.SUV.name))
        assertEquals(RideCategory.AUTO, LocationStorage.decodeCategory(null))
        assertEquals(RideCategory.AUTO, LocationStorage.decodeCategory("UNKNOWN"))
    }

    @Test
    fun `orderedWithFirst places last used category first while preserving order of others`() {
        val ordered = RideCategory.orderedWithFirst(RideCategory.SUV)
        assertEquals(
            listOf(
                RideCategory.SUV,
                RideCategory.BIKE,
                RideCategory.AUTO,
                RideCategory.MINI,
                RideCategory.SEDAN
            ),
            ordered
        )
    }

    @Test
    fun `encodeCategories and decodeCategories persist multi chip selection with fallback`() {
        val selected = setOf(RideCategory.BIKE, RideCategory.MINI, RideCategory.SUV)
        val encoded = LocationStorage.encodeCategories(selected)

        assertEquals(selected, LocationStorage.decodeCategories(encoded, fallback = RideCategory.AUTO))
        assertEquals(setOf(RideCategory.SEDAN), LocationStorage.decodeCategories(null, fallback = RideCategory.SEDAN))
        assertEquals(setOf(RideCategory.MINI), LocationStorage.decodeCategories("INVALID", fallback = RideCategory.MINI))
    }

    @Test
    fun `orderedWithSelectedFirst places all selected chips before unselected ones`() {
        val ordered = RideCategory.orderedWithSelectedFirst(
            first = RideCategory.SEDAN,
            selected = setOf(RideCategory.SEDAN, RideCategory.MINI)
        )
        assertEquals(
            listOf(
                RideCategory.SEDAN,
                RideCategory.MINI,
                RideCategory.BIKE,
                RideCategory.AUTO,
                RideCategory.SUV
            ),
            ordered
        )
    }

    @Test
    fun `findClosest returns saved place nearest to current gps and null when empty`() {
        val borivaliHome = LocationPoint("WING-A15", "Borivali East", 19.2220, 72.8630, label = "Home")
        val andheriOffice = LocationPoint("FT Tower", "Andheri East", 19.1150, 72.8550, label = "Work")
        val dadarStation = LocationPoint("Dadar", "Mumbai", 19.0178, 72.8478)

        val currentNearAndheri = LocationPoint("Current Location", "Suren Rd", 19.1162, 72.8561)
        val currentNearBorivali = LocationPoint("Current Location", "Siddharth Nagar", 19.2215, 72.8622)

        assertEquals(
            andheriOffice,
            LocationPointCodec.findClosest(currentNearAndheri, listOf(borivaliHome, andheriOffice, dadarStation))
        )
        assertEquals(
            borivaliHome,
            LocationPointCodec.findClosest(currentNearBorivali, listOf(borivaliHome, andheriOffice, dadarStation))
        )
        assertNull(LocationPointCodec.findClosest(currentNearBorivali, emptyList()))
    }

    @Test
    fun `labeledPlaces returns only non-blank labeled locations preserving order`() {
        val home = LocationPoint("WING-A15", "Borivali East", 19.2220, 72.8630, label = "Home")
        val unlabeled = LocationPoint("Dadar", "Mumbai", 19.0178, 72.8478, label = null)
        val blankLabel = LocationPoint("Station", "Andheri", 19.1197, 72.8464, label = "   ")
        val work = LocationPoint("FT Tower", "Andheri East", 19.1150, 72.8550, label = "Work")

        val labeled = LocationPointCodec.labeledPlaces(listOf(home, unlabeled, blankLabel, work))
        assertEquals(listOf(home, work), labeled)
    }

    @Test
    fun `decodeProviders defaults to all providers and round-trips custom selection`() {
        assertEquals(RideProvider.entries.toSet(), LocationStorage.decodeProviders(null))
        assertEquals(RideProvider.entries.toSet(), LocationStorage.decodeProviders("   "))
        assertEquals(RideProvider.entries.toSet(), LocationStorage.decodeProviders("UNKNOWN_APP"))

        val selected = setOf(RideProvider.NAMMA_YATRI, RideProvider.UBER)
        val encoded = LocationStorage.encodeProviders(selected)
        assertEquals("UBER,NAMMA_YATRI", encoded)
        assertEquals(selected, LocationStorage.decodeProviders(encoded))
    }

    @Test
    fun `decodeAppearanceMode defaults to SYSTEM and round-trips all modes`() {
        assertEquals(AppAppearanceMode.SYSTEM, LocationStorage.decodeAppearanceMode(null))
        assertEquals(AppAppearanceMode.SYSTEM, LocationStorage.decodeAppearanceMode("invalid"))
        assertEquals(AppAppearanceMode.LIGHT, LocationStorage.decodeAppearanceMode("LIGHT"))
        assertEquals(AppAppearanceMode.DARK, LocationStorage.decodeAppearanceMode("DARK"))
        assertEquals(AppAppearanceMode.SYSTEM, LocationStorage.decodeAppearanceMode("SYSTEM"))
    }
}
