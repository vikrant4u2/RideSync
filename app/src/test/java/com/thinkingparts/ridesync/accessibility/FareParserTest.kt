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

    @Test
    fun `maps updated uber compose categories excluding parcels and rentals while resolving clickable parent`() {
        val uberScreen = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(
                    nodeId = 10,
                    isClickable = true,
                    children = listOf(
                        UiNode(
                            nodeId = 11,
                            isClickable = false,
                            contentDescription = "selected,Premier XL,Fare ₹406.15,Discounted from ₹428.88,driver is 8 minutes away,estimated capacity 6"
                        )
                    )
                ),
                UiNode(
                    nodeId = 20,
                    isClickable = true,
                    children = listOf(
                        UiNode(
                            nodeId = 21,
                            isClickable = false,
                            contentDescription = "Go Sedan,Fare ₹516.83,driver is 9 minutes away,Affordable sedans"
                        )
                    )
                ),
                UiNode(
                    nodeId = 30,
                    isClickable = true,
                    children = listOf(
                        UiNode(
                            nodeId = 31,
                            isClickable = false,
                            contentDescription = "Uber Go AC,Fare ₹507.20,driver is 9 minutes away,Affordable compact rides"
                        )
                    )
                ),
                UiNode(
                    nodeId = 40,
                    isClickable = true,
                    children = listOf(
                        UiNode(
                            nodeId = 41,
                            isClickable = false,
                            contentDescription = "Auto,Fare ₹182.23,driver is 4 minutes away"
                        )
                    )
                ),
                UiNode(
                    nodeId = 50,
                    isClickable = true,
                    children = listOf(
                        UiNode(
                            nodeId = 51,
                            isClickable = false,
                            contentDescription = "Go Rentals,Fare ₹654.27,4 min away,Hire Hatchbacks by the hour"
                        )
                    )
                ),
                UiNode(
                    nodeId = 60,
                    isClickable = true,
                    children = listOf(
                        UiNode(
                            nodeId = 61,
                            isClickable = false,
                            contentDescription = "Premier Rentals,Fare ₹774.67,5 min away,Hire Sedans by the hour"
                        )
                    )
                ),
                UiNode(
                    nodeId = 70,
                    isClickable = true,
                    children = listOf(
                        UiNode(
                            nodeId = 71,
                            isClickable = false,
                            contentDescription = "Parcel Bike,Fare ₹19.79,driver is 8 minutes away,Send packages up to 20 kg"
                        )
                    )
                ),
                UiNode(
                    nodeId = 80,
                    isClickable = true,
                    children = listOf(
                        UiNode(
                            nodeId = 81,
                            isClickable = false,
                            contentDescription = "Scooty,Fare ₹92.34,driver is 6 minutes away,Comfortable 2 wheeler rides"
                        )
                    )
                ),
                UiNode(
                    nodeId = 90,
                    isClickable = true,
                    children = listOf(
                        UiNode(
                            nodeId = 91,
                            isClickable = false,
                            contentDescription = "Parcel Scooter,Fare ₹60.61,driver is 8 minutes away,Send packages up to 25 kg"
                        )
                    )
                )
            )
        )

        val results = FareParser.findMultiCategoryFareOptions(
            root = uberScreen,
            provider = RideProvider.UBER,
            targetCategories = RideCategory.entries
        )

        assertEquals(5, results.size)
        assertEquals("₹92.34", results[RideCategory.BIKE]?.fareText)
        assertEquals(80, results[RideCategory.BIKE]?.clickableNodeId)
        assertEquals("₹182.23", results[RideCategory.AUTO]?.fareText)
        assertEquals(40, results[RideCategory.AUTO]?.clickableNodeId)
        assertEquals("₹507.20", results[RideCategory.MINI]?.fareText)
        assertEquals(30, results[RideCategory.MINI]?.clickableNodeId)
        assertEquals("₹516.83", results[RideCategory.SEDAN]?.fareText)
        assertEquals(20, results[RideCategory.SEDAN]?.clickableNodeId)
        assertEquals("₹406.15", results[RideCategory.SUV]?.fareText)
        assertEquals(10, results[RideCategory.SUV]?.clickableNodeId)
    }

    @Test
    fun `finds visible compose fare rows nested inside non-visible layout wrappers`() {
        val wrappedTree = UiNode(
            nodeId = 1,
            isVisible = false,
            children = listOf(
                UiNode(
                    nodeId = 2,
                    isVisible = false,
                    children = listOf(
                        UiNode(
                            nodeId = 10,
                            isClickable = true,
                            isVisible = true,
                            children = listOf(
                                UiNode(
                                    nodeId = 11,
                                    isVisible = true,
                                    contentDescription = "Bike,Fare ₹134.61,driver is 7 minutes away"
                                )
                            )
                        )
                    )
                )
            )
        )

        val matches = FareParser.findCategoryFareOptions(wrappedTree, RideProvider.UBER, RideCategory.BIKE)
        assertEquals(1, matches.size)
        assertEquals("₹134.61", matches.first().fareText)
        assertEquals(10, matches.first().clickableNodeId)
    }

    @Test
    fun `does not match uber scooty description comfortable 2 wheeler rides as sedan`() {
        val tree = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(
                    nodeId = 10,
                    isClickable = true,
                    children = listOf(
                        UiNode(
                            nodeId = 11,
                            contentDescription = "Scooty,Fare ₹142.93,driver is 6 minutes away,estimated capacity 1,Comfortable 2 wheeler rides"
                        )
                    )
                )
            )
        )

        assertEquals(0, FareParser.findCategoryFareOptions(tree, RideProvider.UBER, RideCategory.SEDAN).size)
        assertEquals("₹142.93", FareParser.findCategoryFareOptions(tree, RideProvider.UBER, RideCategory.BIKE).first().fareText)
    }

    @Test
    fun `never parses uber cash payment balance as a mini or category fare`() {
        val paymentSheet = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(nodeId = 10, isClickable = true, text = "Uber Go AC · ₹267.21"),
                UiNode(
                    nodeId = 20,
                    children = listOf(
                        UiNode(nodeId = 21, text = "Uber Cash: ₹301.08 & UPI Scan and Pay", isClickable = true),
                        UiNode(nodeId = 22, text = "Choose Uber Go", isClickable = true)
                    )
                )
            )
        )

        val miniMatches = FareParser.findCategoryFareOptions(paymentSheet, RideProvider.UBER, RideCategory.MINI)
        assertEquals(1, miniMatches.size)
        assertEquals("₹267.21", miniMatches.first().fareText)
    }

    @Test
    fun `parses bharat taxi choose a ride cards across auto mini sedan and suv`() {
        val bharatTaxiScreen = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(
                    nodeId = 10,
                    viewId = "choose_ride_card_auto",
                    isClickable = true,
                    contentDescription = "Auto, ₹ 245, capacity 3"
                ),
                UiNode(
                    nodeId = 20,
                    viewId = "choose_ride_card_cab_economy",
                    isClickable = true,
                    contentDescription = "Cab Economy, ₹ 287, capacity 4"
                ),
                UiNode(
                    nodeId = 30,
                    viewId = "choose_ride_card_cab_sedan",
                    isClickable = true,
                    contentDescription = "Cab Sedan, ₹ 299, capacity 4"
                ),
                UiNode(
                    nodeId = 40,
                    viewId = "choose_ride_card_cab_xl",
                    isClickable = true,
                    contentDescription = "Cab XL, ₹ 385, capacity 6"
                )
            )
        )

        val results = FareParser.findMultiCategoryFareOptions(
            root = bharatTaxiScreen,
            provider = RideProvider.BHARAT_TAXI,
            targetCategories = listOf(
                RideCategory.AUTO,
                RideCategory.MINI,
                RideCategory.SEDAN,
                RideCategory.SUV
            )
        )

        assertEquals(4, results.size)
        assertEquals("₹245", results[RideCategory.AUTO]?.fareText)
        assertEquals("₹287", results[RideCategory.MINI]?.fareText)
        assertEquals("₹299", results[RideCategory.SEDAN]?.fareText)
        assertEquals("₹385", results[RideCategory.SUV]?.fareText)
    }

    @Test
    fun `ola sedan never steals mini price from scrollable list with offscreen prime sedan`() {
        val olaFirstScreen = UiNode(
            nodeId = 1,
            isScrollable = true,
            children = listOf(
                UiNode(
                    nodeId = 10,
                    isClickable = true,
                    children = listOf(
                        UiNode(nodeId = 11, text = "Book Any"),
                        UiNode(nodeId = 12, text = "₹239 - ₹347")
                    )
                ),
                UiNode(
                    nodeId = 20,
                    isClickable = true,
                    children = listOf(
                        UiNode(nodeId = 21, text = "Mini"),
                        UiNode(nodeId = 22, text = "3 min"),
                        UiNode(nodeId = 23, text = "₹239")
                    )
                ),
                UiNode(
                    nodeId = 30,
                    isClickable = true,
                    isVisible = false,
                    children = listOf(
                        UiNode(nodeId = 31, isVisible = false, text = "Prime Sedan")
                    )
                )
            )
        )

        val beforeScroll = FareParser.findMultiCategoryFareOptions(
            root = olaFirstScreen,
            provider = RideProvider.OLA,
            targetCategories = listOf(RideCategory.MINI, RideCategory.SEDAN)
        )
        assertEquals("₹239", beforeScroll[RideCategory.MINI]?.fareText)
        assertEquals(null, beforeScroll[RideCategory.SEDAN])

        val olaScrolledScreen = UiNode(
            nodeId = 100,
            isScrollable = true,
            children = listOf(
                UiNode(
                    nodeId = 110,
                    isClickable = true,
                    children = listOf(
                        UiNode(nodeId = 111, text = "Prime Sedan"),
                        UiNode(nodeId = 112, text = "3 min"),
                        UiNode(nodeId = 113, text = "₹318")
                    )
                ),
                UiNode(
                    nodeId = 120,
                    isClickable = true,
                    children = listOf(
                        UiNode(nodeId = 121, text = "Prime SUV"),
                        UiNode(nodeId = 122, text = "2 min"),
                        UiNode(nodeId = 123, text = "₹415")
                    )
                )
            )
        )

        val afterScroll = FareParser.findMultiCategoryFareOptions(
            root = olaScrolledScreen,
            provider = RideProvider.OLA,
            targetCategories = listOf(RideCategory.MINI, RideCategory.SEDAN, RideCategory.SUV)
        )
        assertEquals("₹318", afterScroll[RideCategory.SEDAN]?.fareText)
        assertEquals("₹415", afterScroll[RideCategory.SUV]?.fareText)
        assertEquals(110, afterScroll[RideCategory.SEDAN]?.clickableNodeId)
    }

    @Test
    fun `parses namma yatri cards across auto mini sedan and xl cab`() {
        val nammaYatriScreen = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(
                    nodeId = 10,
                    isClickable = true,
                    contentDescription = "Auto, ₹ 215, 2 mins away"
                ),
                UiNode(
                    nodeId = 20,
                    isClickable = true,
                    contentDescription = "Non-AC Mini, ₹ 274, 4 mins away"
                ),
                UiNode(
                    nodeId = 30,
                    isClickable = true,
                    contentDescription = "Sedan, ₹ 332, 3 mins away"
                ),
                UiNode(
                    nodeId = 40,
                    isClickable = true,
                    contentDescription = "XL Cab, ₹ 428, 5 mins away"
                )
            )
        )

        val results = FareParser.findMultiCategoryFareOptions(
            root = nammaYatriScreen,
            provider = RideProvider.NAMMA_YATRI,
            targetCategories = listOf(
                RideCategory.AUTO,
                RideCategory.MINI,
                RideCategory.SEDAN,
                RideCategory.SUV
            )
        )

        assertEquals(4, results.size)
        assertEquals("₹215", results[RideCategory.AUTO]?.fareText)
        assertEquals("₹274", results[RideCategory.MINI]?.fareText)
        assertEquals("₹332", results[RideCategory.SEDAN]?.fareText)
        assertEquals("₹428", results[RideCategory.SUV]?.fareText)
    }
}
