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

    @Test
    fun `matches suv options for uberxl prime suv and cab xl without colliding with sedan`() {
        val uberTree = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(nodeId = 2, isClickable = true, children = listOf(UiNode(nodeId = 3, text = "UberXL"), UiNode(nodeId = 4, text = "₹420")))
            )
        )
        val olaTree = UiNode(
            nodeId = 10,
            children = listOf(
                UiNode(nodeId = 11, isClickable = true, children = listOf(UiNode(nodeId = 12, text = "Prime SUV"), UiNode(nodeId = 13, text = "₹395")))
            )
        )
        val rapidoTree = UiNode(
            nodeId = 20,
            children = listOf(
                UiNode(nodeId = 21, isClickable = true, children = listOf(UiNode(nodeId = 22, text = "Cab XL"), UiNode(nodeId = 23, text = "₹360")))
            )
        )

        assertEquals("₹420", FareParser.findCategoryFareOptions(uberTree, RideProvider.UBER, RideCategory.SUV).first().fareText)
        assertEquals("₹395", FareParser.findCategoryFareOptions(olaTree, RideProvider.OLA, RideCategory.SUV).first().fareText)
        assertEquals("₹360", FareParser.findCategoryFareOptions(rapidoTree, RideProvider.RAPIDO, RideCategory.SUV).first().fareText)

        assertEquals(0, FareParser.findCategoryFareOptions(uberTree, RideProvider.UBER, RideCategory.SEDAN).size)
        assertEquals(0, FareParser.findCategoryFareOptions(olaTree, RideProvider.OLA, RideCategory.SEDAN).size)
    }

    @Test
    fun `extracts multiple selected categories from one fare screen prioritizing exact cab labels`() {
        val rapidoScreen = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(nodeId = 10, contentDescription = "Auto ride. Estimated fare ₹247in 3 mins."),
                UiNode(nodeId = 20, contentDescription = "Cab Sedan ride. Estimated fare ₹363in 3 mins."),
                UiNode(nodeId = 30, contentDescription = "Cab Economy ride. Estimated fare ₹278in 4 mins.")
            )
        )

        val results = FareParser.findMultiCategoryFareOptions(
            root = rapidoScreen,
            provider = RideProvider.RAPIDO,
            targetCategories = listOf(RideCategory.AUTO, RideCategory.MINI, RideCategory.SEDAN)
        )

        assertEquals(3, results.size)
        assertEquals("₹247", results[RideCategory.AUTO]?.fareText)
        assertEquals("₹278", results[RideCategory.MINI]?.fareText)
        assertEquals("₹363", results[RideCategory.SEDAN]?.fareText)
    }
}
