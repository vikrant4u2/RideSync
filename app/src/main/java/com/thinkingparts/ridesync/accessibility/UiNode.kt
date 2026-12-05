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
    val className: String? = null,
    val isClickable: Boolean = false,
    val isEditable: Boolean = false,
    val isVisible: Boolean = true,
    val children: List<UiNode> = emptyList()
) {
    fun combinedLabel(): String =
        listOfNotNull(text, contentDescription)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" ")

    fun flatten(): List<UiNode> = buildList {
        add(this@UiNode)
        children.forEach { addAll(it.flatten()) }
    }

    fun subtreeText(): String =
        flatten()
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
                RideCategory.BIKE to listOf("uber moto", "moto", "bike"),
                RideCategory.AUTO to listOf("uber auto", "auto"),
                RideCategory.MINI to listOf("uber go", "ubergo", "go sedan", "mini"),
                RideCategory.SEDAN to listOf("premier", "comfort", "uber xl", "sedan")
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
                RideCategory.SEDAN to listOf("prime sedan", "prime play", "prime", "sedan")
            ),
            selectRideButtonKeywords = listOf("book ", "select ", "continue"),
            finalBookKeywords = listOf("confirm booking", "confirm & book", "book now", "confirm ride")
        ),
        RideProvider.RAPIDO to Profile(
            provider = RideProvider.RAPIDO,
            dropoffTriggerKeywords = listOf("where are you going", "enter drop", "drop location", "search drop"),
            dropoffInputKeywords = listOf("enter drop", "drop location", "where are you going", "search"),
            categoryKeywords = mapOf(
                RideCategory.BIKE to listOf("rapido bike", "bike lite", "bike"),
                RideCategory.AUTO to listOf("rapido auto", "auto"),
                RideCategory.MINI to listOf("cab economy", "cab non ac", "cab", "mini"),
                RideCategory.SEDAN to listOf("cab premium", "cab ac", "sedan")
            ),
            selectRideButtonKeywords = listOf("book ", "select ", "proceed"),
            finalBookKeywords = listOf("confirm booking", "book ride", "confirm pickup", "book now")
        )
    )

    fun forProvider(provider: RideProvider): Profile =
        profiles.getValue(provider)
}
