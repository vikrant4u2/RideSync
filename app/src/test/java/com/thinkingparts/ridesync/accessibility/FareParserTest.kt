package com.thinkingparts.ridesync.accessibility

import com.thinkingparts.ridesync.model.RideCategory
import com.thinkingparts.ridesync.model.RideProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class FareParserTest {

    @Test
    fun `extracts rupee fare amount and eta from text`() {
        val text = "Uber Auto • 3 mins away • ₹ 142.50"
        assertEquals("₹142.50", FareParser.extractFareText(text))
        assertEquals(142.50, FareParser.extractFareAmount(text)!!, 0.001)
        assertEquals("3 mins away", FareParser.extractEtaText(text))
    }

    @Test
    fun `finds matching category row inside simulated provider ui tree`() {
        val tree = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(
                    nodeId = 2,
                    isClickable = true,
                    children = listOf(
                        UiNode(nodeId = 3, text = "Rapido Bike"),
                        UiNode(nodeId = 4, text = "2 min"),
                        UiNode(nodeId = 5, text = "₹64")
                    )
                ),
                UiNode(
                    nodeId = 6,
                    isClickable = true,
                    children = listOf(
                        UiNode(nodeId = 7, text = "Rapido Auto"),
                        UiNode(nodeId = 8, text = "4 min"),
                        UiNode(nodeId = 9, text = "₹118")
                    )
                )
            )
        )

        val autoMatches = FareParser.findCategoryFareOptions(tree, RideProvider.RAPIDO, RideCategory.AUTO)
        assertEquals(1, autoMatches.size)
        val match = autoMatches.first()
        assertEquals("₹118", match.fareText)
        assertEquals(118.0, match.fareAmountInr!!, 0.001)
        assertEquals("4 min", match.etaText)
        assertEquals(6, match.clickableNodeId)
        assertNotNull(match.matchedLabel)
    }
}
