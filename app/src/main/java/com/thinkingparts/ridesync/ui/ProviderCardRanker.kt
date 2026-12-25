package com.thinkingparts.ridesync.ui

import com.thinkingparts.ridesync.model.FareEstimator
import com.thinkingparts.ridesync.model.QuoteKey
import com.thinkingparts.ridesync.model.RideCategory
import com.thinkingparts.ridesync.model.RideProvider
import com.thinkingparts.ridesync.model.RideQuote

/** Ranks single-category provider cards so the best result appears first. */
internal object ProviderCardRanker {

    /** Returns only user-selected providers in display order, falling back to all if empty. */
    fun visibleProviders(preferredProviders: Set<RideProvider>): List<RideProvider> =
        RideProvider.entries.filter { it in preferredProviders }.ifEmpty { RideProvider.entries }

    fun sortForCategory(
        cards: List<ProviderCardUi>,
        category: RideCategory,
        liveQuotes: Map<QuoteKey, RideQuote>,
        distanceKm: Double?
    ): List<ProviderCardUi> {
        return cards.sortedWith(
            compareBy<ProviderCardUi>(
                { card -> if (card.isLiveQuote) 0 else if (card.isInstalled) 1 else 2 },
                { card ->
                    if (card.isLiveQuote) {
                        liveQuotes[QuoteKey(card.provider, category)]?.fareAmountInr ?: Double.MAX_VALUE
                    } else {
                        0.0
                    }
                },
                { card ->
                    if (card.isLiveQuote) {
                        parseEtaMinutes(liveQuotes[QuoteKey(card.provider, category)]?.etaText)
                            ?: Int.MAX_VALUE
                    } else {
                        0
                    }
                },
                { card ->
                    distanceKm?.let { FareEstimator.estimate(card.provider, category, it).minInr }
                        ?: Int.MAX_VALUE
                },
                { card ->
                    distanceKm?.let { FareEstimator.estimate(card.provider, category, it).maxInr }
                        ?: Int.MAX_VALUE
                },
                { card -> card.provider.ordinal }
            )
        )
    }

    private fun parseEtaMinutes(etaText: String?): Int? {
        if (etaText.isNullOrBlank()) return null
        return Regex("""\d+""").find(etaText)?.value?.toIntOrNull()
    }
}
