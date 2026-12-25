package com.thinkingparts.ridesync.ui

import com.thinkingparts.ridesync.model.QuoteKey
import com.thinkingparts.ridesync.model.QuoteSource
import com.thinkingparts.ridesync.model.RideCategory
import com.thinkingparts.ridesync.model.RideProvider
import com.thinkingparts.ridesync.model.RideQuote
import org.junit.Assert.assertEquals
import org.junit.Test

class ProviderCardRankerTest {

    @Test
    fun `places cheapest live fare first ahead of higher live fares and estimates`() {
        val category = RideCategory.AUTO
        val cards = listOf(
            card(RideProvider.UBER, isInstalled = true, isLive = true, isBestPrice = false),
            card(RideProvider.OLA, isInstalled = true, isLive = false, isBestPrice = false),
            card(RideProvider.RAPIDO, isInstalled = false, isLive = false, isBestPrice = false),
            card(RideProvider.BHARAT_TAXI, isInstalled = true, isLive = true, isBestPrice = true)
        )
        val quotes = mapOf(
            QuoteKey(RideProvider.UBER, category) to RideQuote(
                provider = RideProvider.UBER,
                category = category,
                isAppInstalled = true,
                fareText = "₹275",
                fareAmountInr = 275.0,
                etaText = "4 min",
                source = QuoteSource.LIVE_ACCESSIBILITY_SCAN
            ),
            QuoteKey(RideProvider.BHARAT_TAXI, category) to RideQuote(
                provider = RideProvider.BHARAT_TAXI,
                category = category,
                isAppInstalled = true,
                fareText = "₹241",
                fareAmountInr = 241.0,
                source = QuoteSource.LIVE_ACCESSIBILITY_SCAN
            )
        )

        val sorted = ProviderCardRanker.sortForCategory(
            cards = cards,
            category = category,
            liveQuotes = quotes,
            distanceKm = 11.1
        )

        assertEquals(
            listOf(
                RideProvider.BHARAT_TAXI,
                RideProvider.UBER,
                RideProvider.OLA,
                RideProvider.RAPIDO
            ),
            sorted.map { it.provider }
        )
    }

    @Test
    fun `breaks equal live fare ties by shorter eta`() {
        val category = RideCategory.MINI
        val cards = listOf(
            card(RideProvider.UBER, isInstalled = true, isLive = true, isBestPrice = true),
            card(RideProvider.OLA, isInstalled = true, isLive = true, isBestPrice = false)
        )
        val quotes = mapOf(
            QuoteKey(RideProvider.UBER, category) to RideQuote(
                provider = RideProvider.UBER,
                category = category,
                isAppInstalled = true,
                fareText = "₹250",
                fareAmountInr = 250.0,
                etaText = "8 min",
                source = QuoteSource.LIVE_ACCESSIBILITY_SCAN
            ),
            QuoteKey(RideProvider.OLA, category) to RideQuote(
                provider = RideProvider.OLA,
                category = category,
                isAppInstalled = true,
                fareText = "₹250",
                fareAmountInr = 250.0,
                etaText = "3 min",
                source = QuoteSource.LIVE_ACCESSIBILITY_SCAN
            )
        )

        val sorted = ProviderCardRanker.sortForCategory(cards, category, quotes, 8.0)

        assertEquals(listOf(RideProvider.OLA, RideProvider.UBER), sorted.map { it.provider })
    }

    @Test
    fun `ranks installed estimates cheapest first and keeps uninstalled providers last`() {
        val category = RideCategory.SEDAN
        val cards = listOf(
            card(RideProvider.UBER, isInstalled = true, isLive = false, isBestPrice = false),
            card(RideProvider.OLA, isInstalled = true, isLive = false, isBestPrice = false),
            card(RideProvider.RAPIDO, isInstalled = false, isLive = false, isBestPrice = false),
            card(RideProvider.BHARAT_TAXI, isInstalled = true, isLive = false, isBestPrice = false)
        )

        val sorted = ProviderCardRanker.sortForCategory(
            cards = cards,
            category = category,
            liveQuotes = emptyMap(),
            distanceKm = 10.0
        )

        assertEquals(
            listOf(
                RideProvider.BHARAT_TAXI,
                RideProvider.OLA,
                RideProvider.UBER,
                RideProvider.RAPIDO
            ),
            sorted.map { it.provider }
        )
    }

    @Test
    fun `visibleProviders keeps only selected providers in display order and falls back to all when empty`() {
        assertEquals(
            listOf(RideProvider.UBER, RideProvider.RAPIDO, RideProvider.NAMMA_YATRI),
            ProviderCardRanker.visibleProviders(
                setOf(RideProvider.NAMMA_YATRI, RideProvider.UBER, RideProvider.RAPIDO)
            )
        )
        assertEquals(RideProvider.entries, ProviderCardRanker.visibleProviders(emptySet()))
    }

    private fun card(
        provider: RideProvider,
        isInstalled: Boolean,
        isLive: Boolean,
        isBestPrice: Boolean
    ) = ProviderCardUi(
        provider = provider,
        isInstalled = isInstalled,
        fareDisplay = if (isLive) "₹241" else "₹200–₹250",
        etaDisplay = if (isInstalled) "Ready to launch" else "Not installed",
        isLiveQuote = isLive,
        isBestPrice = isBestPrice
    )
}
