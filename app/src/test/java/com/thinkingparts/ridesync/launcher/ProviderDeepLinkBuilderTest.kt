package com.thinkingparts.ridesync.launcher

import com.thinkingparts.ridesync.model.LocationPoint
import com.thinkingparts.ridesync.model.RideProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderDeepLinkBuilderTest {

    private val pickup = LocationPoint(
        name = "Indiranagar",
        address = "100 Feet Rd, Bengaluru",
        latitude = 12.9784,
        longitude = 77.6408
    )

    private val dropoff = LocationPoint(
        name = "Koramangala",
        address = "80 Feet Rd, Bengaluru",
        latitude = 12.9352,
        longitude = 77.6245
    )

    @Test
    fun `uber primary uri includes pickup and dropoff coordinates`() {
        val uri = ProviderDeepLinkBuilder.buildPrimaryUri(RideProvider.UBER, pickup, dropoff)
        assertTrue(uri.startsWith("https://m.uber.com/ul/?action=setPickup"))
        assertTrue(uri.contains("pickup[latitude]=12.9784"))
        assertTrue(uri.contains("dropoff[longitude]=77.6245"))
        assertTrue(uri.contains("Indiranagar"))
        assertTrue(uri.contains("Koramangala"))
    }

    @Test
    fun `ola primary uri includes lat lng and drop coordinates`() {
        val uri = ProviderDeepLinkBuilder.buildPrimaryUri(RideProvider.OLA, pickup, dropoff)
        assertEquals(
            "olacabs://app/launch?lat=12.9784&lng=77.6408&drop_lat=12.9352&drop_lng=77.6245&landing_page=bk",
            uri
        )
    }

    @Test
    fun `rapido play store uri targets passenger package`() {
        assertEquals(
            "market://details?id=com.rapido.passenger",
            ProviderDeepLinkBuilder.buildPlayStoreUri(RideProvider.RAPIDO)
        )
    }

    @Test
    fun `bharat taxi play store and primary uris target bharatTaxi package`() {
        assertEquals(
            "market://details?id=in.mobility.bharatTaxi",
            ProviderDeepLinkBuilder.buildPlayStoreUri(RideProvider.BHARAT_TAXI)
        )
        assertEquals(
            "https://bharattaxiapp.com/",
            ProviderDeepLinkBuilder.buildPrimaryUri(RideProvider.BHARAT_TAXI, pickup, dropoff)
        )
    }

    @Test
    fun `namma yatri play store and primary uris target nammayatri package`() {
        assertEquals(
            "market://details?id=in.juspay.nammayatri",
            ProviderDeepLinkBuilder.buildPlayStoreUri(RideProvider.NAMMA_YATRI)
        )
        assertEquals(
            "https://nammayatri.in/",
            ProviderDeepLinkBuilder.buildPrimaryUri(RideProvider.NAMMA_YATRI, pickup, dropoff)
        )
    }
}
