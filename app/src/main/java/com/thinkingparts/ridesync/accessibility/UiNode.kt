package com.thinkingparts.ridesync.accessibility

import com.thinkingparts.ridesync.model.RideCategory
import com.thinkingparts.ridesync.model.RideProvider

/**
 * Lightweight, framework-independent UI node snapshot used by [RideAutomationEngine]
 * so matching, fare extraction, and state transitions can be unit-tested on the JVM.
 */
data class UiNode(
    val nodeId: Int,
    val viewId: String? = null,
    val text: String? = null,
    val contentDescription: String? = null,
    val hintText: String? = null,
    val className: String? = null,
    val isClickable: Boolean = false,
    val isEditable: Boolean = false,
    val isFocused: Boolean = false,
    val supportsSetText: Boolean = false,
    val isScrollable: Boolean = false,
    val isVisible: Boolean = true,
    val boundsLeft: Int = 0,
    val boundsTop: Int = 0,
    val boundsRight: Int = 0,
    val boundsBottom: Int = 0,
    val children: List<UiNode> = emptyList()
) {
    val hasBounds: Boolean
        get() = boundsRight > boundsLeft && boundsBottom > boundsTop

    val centerX: Int
        get() = (boundsLeft + boundsRight) / 2

    val centerY: Int
        get() = (boundsTop + boundsBottom) / 2

    fun combinedLabel(): String =
        listOfNotNull(text, contentDescription, hintText)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")

    fun flatten(): List<UiNode> = buildList {
        add(this@UiNode)
        children.forEach { addAll(it.flatten()) }
    }

    fun flattenVisible(): List<UiNode> = buildList {
        if (!isVisible) return@buildList
        add(this@UiNode)
        children.forEach { addAll(it.flattenVisible()) }
    }

    fun subtreeText(): String =
        flatten()
            .map { it.combinedLabel() }
            .filter { it.isNotEmpty() }
            .joinToString(" | ")

    fun visibleSubtreeText(): String =
        flattenVisible()
            .map { it.combinedLabel() }
            .filter { it.isNotEmpty() }
            .joinToString(" | ")
}

/**
 * Provider-specific UI heuristics for Uber, Ola, and Rapido Android apps.
 */
object ProviderUiProfiles {

    data class Profile(
        val provider: RideProvider,
        val dropoffTriggerKeywords: List<String>,
        val dropoffInputKeywords: List<String>,
        val categoryKeywords: Map<RideCategory, List<String>>,
        val selectRideButtonKeywords: List<String>,
        val finalBookKeywords: List<String>
    )

    private val profiles: Map<RideProvider, Profile> = mapOf(
        RideProvider.UBER to Profile(
            provider = RideProvider.UBER,
            dropoffTriggerKeywords = listOf("where to", "enter destination", "search destination"),
            dropoffInputKeywords = listOf("where to", "destination", "drop-off", "dropoff"),
            categoryKeywords = mapOf(
                RideCategory.BIKE to listOf("uber moto", "moto", "scooty", "uber bike", "bike"),
                RideCategory.AUTO to listOf("uber auto", "auto"),
                RideCategory.MINI to listOf("uber go", "ubergo", "go priority", "go non-ac", "go non ac", "uber mini", "mini"),
                RideCategory.SEDAN to listOf("go sedan", "premier ac", "premier sedan", "premier", "uber comfort", "sedan", "electric"),
                RideCategory.SUV to listOf("uberxl", "uber xl", "premier xl", "suv", "xl")
            ),
            selectRideButtonKeywords = listOf("choose ", "select ", "request "),
            finalBookKeywords = listOf("confirm pickup", "confirm uber", "confirm & request", "book now")
        ),
        RideProvider.OLA to Profile(
            provider = RideProvider.OLA,
            dropoffTriggerKeywords = listOf("search destination", "where to", "enter drop", "drop location"),
            dropoffInputKeywords = listOf("enter drop", "drop location", "destination", "search"),
            categoryKeywords = mapOf(
                RideCategory.BIKE to listOf("ola bike", "bike"),
                RideCategory.AUTO to listOf("ola auto", "auto"),
                RideCategory.MINI to listOf("ola mini", "mini", "book mini"),
                RideCategory.SEDAN to listOf("prime sedan", "prime play", "sedan"),
                RideCategory.SUV to listOf("prime suv", "suv", "innova", "ertiga")
            ),
            selectRideButtonKeywords = listOf("book ", "select ", "continue"),
            finalBookKeywords = listOf("confirm booking", "confirm & book", "book now", "confirm ride")
        ),
        RideProvider.RAPIDO to Profile(
            provider = RideProvider.RAPIDO,
            dropoffTriggerKeywords = listOf(
                "where are you going",
                "where do you want to go",
                "enter drop",
                "drop location",
                "search drop"
            ),
            dropoffInputKeywords = listOf(
                "enter drop",
                "drop location",
                "where are you going",
                "where do you want to go",
                "drop_text",
                "search"
            ),
            categoryKeywords = mapOf(
                RideCategory.BIKE to listOf("rapido bike", "bike lite", "scooty", "bike"),
                RideCategory.AUTO to listOf("rapido auto", "auto"),
                RideCategory.MINI to listOf("cab economy", "cab non ac", "mini", "cab"),
                RideCategory.SEDAN to listOf("cab sedan", "cab premium", "cab ac", "sedan"),
                RideCategory.SUV to listOf("cab xl", "rapido cab xl", "suv", "xl")
            ),
            selectRideButtonKeywords = listOf("book ", "select ", "proceed"),
            finalBookKeywords = listOf("confirm booking", "book ride", "confirm pickup", "book now")
        ),
        RideProvider.BHARAT_TAXI to movingTechProfile(RideProvider.BHARAT_TAXI),
        RideProvider.NAMMA_YATRI to movingTechProfile(RideProvider.NAMMA_YATRI)
    )

    private fun movingTechProfile(provider: RideProvider): Profile = Profile(
        provider = provider,
        dropoffTriggerKeywords = listOf(
            "where would you like to go",
            "where are you going",
            "select destination",
            "enter destination"
        ),
        dropoffInputKeywords = listOf(
            "where are you going",
            "select destination",
            "add stop",
            "destination",
            "drop"
        ),
        categoryKeywords = mapOf(
            RideCategory.BIKE to listOf("bike taxi", "bike", "scooty", "moto"),
            RideCategory.AUTO to listOf("auto", "auto priority", "namma auto", "spot auto"),
            RideCategory.MINI to listOf(
                "non-ac mini",
                "non ac mini",
                "ac mini",
                "cab economy",
                "mini",
                "hatchback",
                "spot cab",
                "cab priority"
            ),
            RideCategory.SEDAN to listOf("ac sedan", "cab sedan", "sedan", "sedan priority", "prime sedan"),
            RideCategory.SUV to listOf("xl cab", "cab xl", "suv", "xl")
        ),
        selectRideButtonKeywords = listOf("book ride", "choose ", "continue"),
        finalBookKeywords = listOf("book ride", "confirm booking", "confirm ride", "book now")
    )

    fun forProvider(provider: RideProvider): Profile =
        profiles.getValue(provider)
}
