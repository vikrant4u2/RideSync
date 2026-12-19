package com.thinkingparts.ridesync.accessibility

import com.thinkingparts.ridesync.model.AutomationMode
import com.thinkingparts.ridesync.model.BookingRequest
import com.thinkingparts.ridesync.model.LocationPoint
import com.thinkingparts.ridesync.model.RideCategory
import com.thinkingparts.ridesync.model.RideProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RideAutomationEngineTest {

    private val pickup = LocationPoint("Home", "Indiranagar, Bengaluru", 12.9784, 77.6408)
    private val dropoff = LocationPoint("Office", "MG Road, Bengaluru", 12.9756, 77.6066)

    @Test
    fun `compare mode selects category and pauses before final booking confirmation`() {
        var now = 1_000L
        val engine = RideAutomationEngine(clockMillis = { now })

        engine.start(
            BookingRequest(
                provider = RideProvider.OLA,
                pickup = pickup,
                dropoff = dropoff,
                category = RideCategory.AUTO,
                mode = AutomationMode.COMPARE_AND_PREFILL
            )
        )

        val fareScreen = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(
                    nodeId = 10,
                    isClickable = true,
                    children = listOf(
                        UiNode(nodeId = 11, text = "Ola Auto"),
                        UiNode(nodeId = 12, text = "5 min"),
                        UiNode(nodeId = 13, text = "₹135")
                    )
                ),
                UiNode(nodeId = 20, text = "Book Auto", isClickable = true)
            )
        )

        val firstCommand = engine.evaluateWindow(RideProvider.OLA.packageName, fareScreen)
        assertTrue(firstCommand is AutomationCommand.ClickNode)
        assertEquals(10, (firstCommand as AutomationCommand.ClickNode).nodeId)

        now += 1_500L
        val secondCommand = engine.evaluateWindow(RideProvider.OLA.packageName, fareScreen)
        assertTrue(secondCommand is AutomationCommand.PauseForUserConfirmation)
        val paused = secondCommand as AutomationCommand.PauseForUserConfirmation
        assertEquals("₹135", paused.quote?.fareText)
        assertFalse(engine.hasActiveSession())
    }

    @Test
    fun `auto confirm mode taps final confirm button after selecting category`() {
        var now = 1_000L
        val engine = RideAutomationEngine(clockMillis = { now })

        engine.start(
            BookingRequest(
                provider = RideProvider.UBER,
                pickup = pickup,
                dropoff = dropoff,
                category = RideCategory.MINI,
                mode = AutomationMode.AUTO_CONFIRM_BOOKING
            )
        )

        val fareScreen = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(
                    nodeId = 30,
                    isClickable = true,
                    children = listOf(
                        UiNode(nodeId = 31, text = "Uber Go"),
                        UiNode(nodeId = 32, text = "3 min"),
                        UiNode(nodeId = 33, text = "₹210")
                    )
                ),
                UiNode(nodeId = 40, text = "Confirm Pickup", isClickable = true)
            )
        )

        val cmd1 = engine.evaluateWindow(RideProvider.UBER.packageName, fareScreen)
        assertTrue(cmd1 is AutomationCommand.ClickNode)
        assertEquals(30, (cmd1 as AutomationCommand.ClickNode).nodeId)

        now += 1_200L
        val cmd2 = engine.evaluateWindow(RideProvider.UBER.packageName, fareScreen)
        assertTrue(cmd2 is AutomationCommand.ClickNode)
        assertEquals(40, (cmd2 as AutomationCommand.ClickNode).nodeId)

        now += 1_200L
        val cmd3 = engine.evaluateWindow(RideProvider.UBER.packageName, fareScreen)
        assertTrue(cmd3 is AutomationCommand.FinishSuccess)
        assertFalse(engine.hasActiveSession())
    }

    @Test
    fun `enters destination text when dropoff input is visible`() {
        val now = 1_000L
        val engine = RideAutomationEngine(clockMillis = { now })

        engine.start(
            BookingRequest(
                provider = RideProvider.RAPIDO,
                pickup = pickup,
                dropoff = dropoff,
                category = RideCategory.BIKE,
                mode = AutomationMode.COMPARE_AND_PREFILL
            )
        )

        val searchScreen = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(
                    nodeId = 50,
                    text = "Enter drop location",
                    className = "android.widget.EditText",
                    isEditable = true
                )
            )
        )

        val cmd = engine.evaluateWindow(RideProvider.RAPIDO.packageName, searchScreen)
        assertTrue(cmd is AutomationCommand.SetText)
        assertEquals(50, (cmd as AutomationCommand.SetText).nodeId)
        assertEquals("MG Road, Bengaluru", cmd.text)
    }

    @Test
    fun `rapido compose flow clicks non-clickable home trigger sets semantic drop_text and selects long address suggestion`() {
        var now = 1_000L
        val engine = RideAutomationEngine(clockMillis = { now })
        val pinnedDrop = com.thinkingparts.ridesync.model.LocationPoint(
            name = "Pinned Drop",
            address = "Indraprastha Shopping Center, Borivali West, Mumbai, Maharashtra 400092, India",
            latitude = 19.2288,
            longitude = 72.8542
        )

        engine.start(
            BookingRequest(
                provider = RideProvider.RAPIDO,
                pickup = pickup,
                dropoff = pinnedDrop,
                category = RideCategory.SUV,
                mode = AutomationMode.COMPARE_AND_PREFILL
            )
        )

        // 1. Rapido Home Screen with non-clickable Compose Button
        val homeScreen = UiNode(
            nodeId = 1,
            contentDescription = "Home Screen",
            children = listOf(
                UiNode(
                    nodeId = 2,
                    contentDescription = "Where do you want to go?",
                    className = "android.widget.Button",
                    isClickable = false,
                    boundsLeft = 66,
                    boundsTop = 489,
                    boundsRight = 1014,
                    boundsBottom = 603
                )
            )
        )

        val triggerCmd = engine.evaluateWindow(RideProvider.RAPIDO.packageName, homeScreen)
        assertTrue(triggerCmd is AutomationCommand.ClickNode)
        assertEquals(2, (triggerCmd as AutomationCommand.ClickNode).nodeId)

        // If the first trigger attempt fails, reporting failure allows retrying after cooldown.
        engine.reportCommandOutcome(triggerCmd, false)
        now += 1_000L
        val retryCmd = engine.evaluateWindow(RideProvider.RAPIDO.packageName, homeScreen)
        assertTrue(retryCmd is AutomationCommand.ClickNode)
        assertEquals(2, (retryCmd as AutomationCommand.ClickNode).nodeId)
        engine.reportCommandOutcome(retryCmd, true)

        // 2. Rapido Pickup and Drop Screen where pickup already matches request.pickup
        now += 1_000L
        val pickupDropScreen = UiNode(
            nodeId = 10,
            contentDescription = "Pickup and Drop Screen",
            children = listOf(
                UiNode(
                    nodeId = 11,
                    viewId = "pickup_text",
                    contentDescription = "Pickup Location is Indiranagar, Bengaluru. Double tap to change",
                    className = "android.view.View"
                ),
                UiNode(
                    nodeId = 12,
                    viewId = "drop_text",
                    contentDescription = "Enter Drop location Input Field. Enter at least 4 characters to start searching.",
                    className = "android.view.View",
                    boundsLeft = 192,
                    boundsTop = 462,
                    boundsRight = 936,
                    boundsBottom = 582
                ),
                UiNode(
                    nodeId = 13,
                    contentDescription = "DROP location Select on map",
                    className = "android.view.View"
                )
            )
        )

        val setTextCmd = engine.evaluateWindow(RideProvider.RAPIDO.packageName, pickupDropScreen)
        assertTrue(setTextCmd is AutomationCommand.SetText)
        assertEquals(12, (setTextCmd as AutomationCommand.SetText).nodeId)
        engine.reportCommandOutcome(setTextCmd, true)

        // If recent locations are shown while drop_text is still empty, engine must NOT pick them prematurely.
        now += 1_000L
        val prematureListScreen = UiNode(
            nodeId = 15,
            contentDescription = "Pickup and Drop Screen",
            children = listOf(
                UiNode(
                    nodeId = 12,
                    viewId = "drop_text",
                    contentDescription = "Enter Drop location Input Field. Enter at least 4 characters to start searching.",
                    className = "android.view.View"
                ),
                UiNode(
                    nodeId = 21,
                    viewId = "address_list_item0",
                    children = listOf(
                        UiNode(
                            nodeId = 22,
                            isClickable = true,
                            children = listOf(
                                UiNode(nodeId = 24, text = "Indraprastha Shopping Center"),
                                UiNode(nodeId = 25, text = "Borivali West, Mumbai")
                            )
                        )
                    )
                )
            )
        )
        val waitingCmd = engine.evaluateWindow(RideProvider.RAPIDO.packageName, prematureListScreen)
        assertTrue(waitingCmd is AutomationCommand.UpdateStatus)

        // 3. Suggestion list appears after drop_text contains entered destination
        now += 1_000L
        val suggestionsScreen = UiNode(
            nodeId = 20,
            contentDescription = "Pickup and Drop Screen",
            children = listOf(
                UiNode(
                    nodeId = 12,
                    viewId = "drop_text",
                    contentDescription = "Drop Location is Indraprastha Shopping Center. Double tap to change",
                    className = "android.view.View"
                ),
                UiNode(
                    nodeId = 21,
                    viewId = "address_list_item0",
                    children = listOf(
                        UiNode(
                            nodeId = 22,
                            isClickable = true,
                            children = listOf(
                                UiNode(nodeId = 23, contentDescription = "Item 1 of 5"),
                                UiNode(nodeId = 24, text = "Indraprastha Shopping Center"),
                                UiNode(
                                    nodeId = 25,
                                    text = "Swami Vivekanand Rd, near Station Road, Mangal Kunj, Datta Park, Borivali West, Mumbai, Maharashtra, India"
                                )
                            )
                        )
                    )
                )
            )
        )

        val suggestionCmd = engine.evaluateWindow(RideProvider.RAPIDO.packageName, suggestionsScreen)
        assertTrue(suggestionCmd is AutomationCommand.ClickNode)
        assertEquals(22, (suggestionCmd as AutomationCommand.ClickNode).nodeId)
    }

    @Test
    fun `rapido sets custom pickup dismisses someone else modal and then enters dropoff`() {
        var now = 1_000L
        val engine = RideAutomationEngine(clockMillis = { now })
        val customPickup = LocationPoint(
            name = "Work · metro",
            address = "FT Tower, Suren Road, Gundavali, Andheri East, Mumbai, Maharashtra 400093, India",
            latitude = 19.1136,
            longitude = 72.8697
        )
        val customDrop = LocationPoint(
            name = "Home · WING-A15",
            address = "WING-A15, Siddharth Nagar, Borivali East, Mumbai, Maharashtra 400066, India",
            latitude = 19.2307,
            longitude = 72.8567
        )

        engine.start(
            BookingRequest(
                provider = RideProvider.RAPIDO,
                pickup = customPickup,
                dropoff = customDrop,
                category = RideCategory.MINI,
                mode = AutomationMode.COMPARE_AND_PREFILL
            )
        )

        // 1. Rapido Pickup and Drop screen initially defaults to GPS pickup and focuses drop
        val initialPickupDropScreen = UiNode(
            nodeId = 1,
            contentDescription = "Pickup and Drop Screen",
            children = listOf(
                UiNode(
                    nodeId = 11,
                    viewId = "pickup_text",
                    contentDescription = "Pickup Location is A-16, A17, 120 Feet Rd, Borivali East. Double tap to change",
                    className = "android.view.View",
                    boundsLeft = 192,
                    boundsTop = 336,
                    boundsRight = 924,
                    boundsBottom = 456
                ),
                UiNode(
                    nodeId = 12,
                    viewId = "drop_text",
                    contentDescription = "Enter Drop location Input Field. Enter at least 4 characters to start searching.",
                    className = "android.view.View",
                    boundsLeft = 192,
                    boundsTop = 462,
                    boundsRight = 936,
                    boundsBottom = 582
                ),
                UiNode(
                    nodeId = 13,
                    contentDescription = "DROP location Select on map",
                    className = "android.view.View"
                )
            )
        )

        val focusPickupCmd = engine.evaluateWindow(RideProvider.RAPIDO.packageName, initialPickupDropScreen)
        assertTrue(focusPickupCmd is AutomationCommand.ClickNode)
        assertEquals(11, (focusPickupCmd as AutomationCommand.ClickNode).nodeId)
        engine.reportCommandOutcome(focusPickupCmd, true)

        // 2. Pickup field now holds focus -> SetText into pickup_text
        now += 1_000L
        val pickupFocusedScreen = UiNode(
            nodeId = 2,
            contentDescription = "Pickup and Drop Screen",
            children = listOf(
                UiNode(
                    nodeId = 11,
                    viewId = "pickup_text",
                    contentDescription = "Pickup Location is A-16, A17, 120 Feet Rd, Borivali East. Double tap to change",
                    className = "android.view.View"
                ),
                UiNode(
                    nodeId = 12,
                    viewId = "drop_text",
                    contentDescription = "Enter Drop location Input Field. Enter at least 4 characters to start searching.",
                    className = "android.view.View"
                ),
                UiNode(
                    nodeId = 14,
                    contentDescription = "PICKUP location Select on map",
                    className = "android.view.View"
                )
            )
        )

        val setPickupCmd = engine.evaluateWindow(RideProvider.RAPIDO.packageName, pickupFocusedScreen)
        assertTrue(setPickupCmd is AutomationCommand.SetText)
        assertEquals(11, (setPickupCmd as AutomationCommand.SetText).nodeId)
        assertTrue(setPickupCmd.text.contains("FT Tower"))
        engine.reportCommandOutcome(setPickupCmd, true)

        // 3. Pickup query reflected and suggestion appears
        now += 1_000L
        val pickupSuggestionsScreen = UiNode(
            nodeId = 3,
            contentDescription = "Pickup and Drop Screen",
            children = listOf(
                UiNode(
                    nodeId = 11,
                    viewId = "pickup_text",
                    contentDescription = "Pickup Location is FT Tower. Double tap to change",
                    className = "android.view.View"
                ),
                UiNode(
                    nodeId = 12,
                    viewId = "drop_text",
                    contentDescription = "Enter Drop location Input Field. Enter at least 4 characters to start searching.",
                    className = "android.view.View"
                ),
                UiNode(
                    nodeId = 14,
                    contentDescription = "PICKUP location Select on map",
                    className = "android.view.View"
                ),
                UiNode(
                    nodeId = 31,
                    viewId = "address_list_item0",
                    children = listOf(
                        UiNode(
                            nodeId = 32,
                            isClickable = true,
                            children = listOf(
                                UiNode(nodeId = 33, text = "FT Tower"),
                                UiNode(nodeId = 34, text = "Suren Road, Gundavali, Andheri East, Mumbai")
                            )
                        )
                    )
                )
            )
        )

        val pickupSuggestionCmd = engine.evaluateWindow(RideProvider.RAPIDO.packageName, pickupSuggestionsScreen)
        assertTrue(pickupSuggestionCmd is AutomationCommand.ClickNode)
        assertEquals(32, (pickupSuggestionCmd as AutomationCommand.ClickNode).nodeId)
        engine.reportCommandOutcome(pickupSuggestionCmd, true)

        // 4. Remote pickup prompts "Booking for someone else?" sheet -> dismiss with "No, booking for me"
        // Include outer clickable scrim and sheet containers (as Rapido Compose does) to verify exact button targeting.
        now += 1_000L
        val someoneElseSheet = UiNode(
            nodeId = 4,
            isClickable = true,
            children = listOf(
                UiNode(
                    nodeId = 40,
                    isClickable = true,
                    children = listOf(
                        UiNode(nodeId = 41, viewId = "bfse_title", text = "Booking for someone else?"),
                        UiNode(
                            nodeId = 44,
                            viewId = "bfse_confirm_btn",
                            isClickable = true,
                            children = listOf(UiNode(nodeId = 45, text = "Yes, for someone else"))
                        ),
                        UiNode(
                            nodeId = 42,
                            viewId = "bfse_dismiss_btn",
                            isClickable = true,
                            children = listOf(UiNode(nodeId = 43, text = "No, booking for me"))
                        )
                    )
                )
            )
        )

        val dismissCmd = engine.evaluateWindow(RideProvider.RAPIDO.packageName, someoneElseSheet)
        assertTrue(dismissCmd is AutomationCommand.ClickNode)
        assertEquals(42, (dismissCmd as AutomationCommand.ClickNode).nodeId)
        engine.reportCommandOutcome(dismissCmd, true)

        // 5. Back on Pickup & Drop with updated pickup and drop focus active -> SetText on drop_text
        now += 1_000L
        val readyForDropScreen = UiNode(
            nodeId = 5,
            contentDescription = "Pickup and Drop Screen",
            children = listOf(
                UiNode(
                    nodeId = 11,
                    viewId = "pickup_text",
                    contentDescription = "Pickup Location is FT Tower, Suren Road, Gundavali, Andheri East. Double tap to change",
                    className = "android.view.View"
                ),
                UiNode(
                    nodeId = 12,
                    viewId = "drop_text",
                    contentDescription = "Enter Drop location Input Field. Enter at least 4 characters to start searching.",
                    className = "android.view.View"
                ),
                UiNode(
                    nodeId = 13,
                    contentDescription = "DROP location Select on map",
                    className = "android.view.View"
                )
            )
        )

        val setDropCmd = engine.evaluateWindow(RideProvider.RAPIDO.packageName, readyForDropScreen)
        assertTrue(setDropCmd is AutomationCommand.SetText)
        assertEquals(12, (setDropCmd as AutomationCommand.SetText).nodeId)
        assertTrue(setDropCmd.text.contains("WING-A15"))
    }

    @Test
    fun `scans multiple target categories in a single screen visit and pauses with all quotes`() {
        var now = 1_000L
        val engine = RideAutomationEngine(clockMillis = { now })

        engine.start(
            BookingRequest(
                provider = RideProvider.RAPIDO,
                pickup = pickup,
                dropoff = dropoff,
                category = RideCategory.MINI,
                mode = AutomationMode.COMPARE_AND_PREFILL,
                targetCategories = listOf(RideCategory.AUTO, RideCategory.MINI, RideCategory.SEDAN)
            )
        )

        val multiFareScreen = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(nodeId = 10, contentDescription = "Auto ride. Estimated fare ₹189in 3 mins."),
                UiNode(nodeId = 20, contentDescription = "Cab Economy ride. Estimated fare ₹278in 3 mins."),
                UiNode(nodeId = 30, contentDescription = "Cab Sedan ride. Estimated fare ₹363in 4 mins.")
            )
        )

        val selectCmd = engine.evaluateWindow(RideProvider.RAPIDO.packageName, multiFareScreen)
        assertTrue(selectCmd is AutomationCommand.ClickNode)
        assertEquals(20, (selectCmd as AutomationCommand.ClickNode).nodeId)

        now += 1_000L
        val pauseCmd = engine.evaluateWindow(RideProvider.RAPIDO.packageName, multiFareScreen)
        assertTrue(pauseCmd is AutomationCommand.PauseForUserConfirmation)
        val paused = pauseCmd as AutomationCommand.PauseForUserConfirmation
        assertEquals(3, paused.quotes.size)
        assertEquals("₹189", paused.quotes.first { it.category == RideCategory.AUTO }.fareText)
        assertEquals("₹278", paused.quotes.first { it.category == RideCategory.MINI }.fareText)
        assertEquals("₹363", paused.quotes.first { it.category == RideCategory.SEDAN }.fareText)
        assertFalse(engine.hasActiveSession())
    }

    @Test
    fun `uber scrolls fare list for missing categories and matches child button text`() {
        var now = 1_000L
        val engine = RideAutomationEngine(clockMillis = { now })

        engine.start(
            BookingRequest(
                provider = RideProvider.UBER,
                pickup = pickup,
                dropoff = dropoff,
                category = RideCategory.MINI,
                targetCategories = listOf(RideCategory.BIKE, RideCategory.MINI, RideCategory.SUV),
                mode = AutomationMode.COMPARE_AND_PREFILL
            )
        )

        val collapsedSheet = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(
                    nodeId = 100,
                    isScrollable = true,
                    boundsLeft = 0,
                    boundsTop = 1173,
                    boundsRight = 1080,
                    boundsBottom = 2376,
                    children = listOf(
                        UiNode(
                            nodeId = 10,
                            isClickable = true,
                            children = listOf(UiNode(nodeId = 11, contentDescription = "Premier XL,Fare ₹406.15,6 minutes away"))
                        ),
                        UiNode(
                            nodeId = 20,
                            isClickable = true,
                            children = listOf(UiNode(nodeId = 21, contentDescription = "Uber Go AC,Fare ₹507.20,9 minutes away"))
                        )
                    )
                ),
                UiNode(
                    nodeId = 200,
                    viewId = "order_selection_request_button",
                    isClickable = true,
                    children = listOf(UiNode(nodeId = 201, text = "Choose Premier XL"))
                )
            )
        )

        val scrollCmd = engine.evaluateWindow(RideProvider.UBER.packageName, collapsedSheet)
        assertTrue(scrollCmd is AutomationCommand.ScrollForward)
        assertEquals(100, (scrollCmd as AutomationCommand.ScrollForward).nodeId)

        now += 1_200L
        val bottomSheet = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(
                    nodeId = 100,
                    isScrollable = true,
                    boundsLeft = 0,
                    boundsTop = 252,
                    boundsRight = 1080,
                    boundsBottom = 1821,
                    children = listOf(
                        UiNode(
                            nodeId = 30,
                            isClickable = true,
                            children = listOf(UiNode(nodeId = 31, contentDescription = "Scooty,Fare ₹92.34,6 minutes away"))
                        )
                    )
                )
            )
        )

        val pauseCmd = engine.evaluateWindow(RideProvider.UBER.packageName, bottomSheet)
        assertTrue(pauseCmd is AutomationCommand.PauseForUserConfirmation)
        val paused = pauseCmd as AutomationCommand.PauseForUserConfirmation
        assertEquals(3, paused.quotes.size)
        assertEquals("₹92.34", paused.quotes.first { it.category == RideCategory.BIKE }.fareText)
        assertEquals("₹507.20", paused.quotes.first { it.category == RideCategory.MINI }.fareText)
        assertEquals("₹406.15", paused.quotes.first { it.category == RideCategory.SUV }.fareText)
        assertFalse(engine.hasActiveSession())
    }

    @Test
    fun `bharat taxi dismisses promo modal, enters destination, and extracts ride options`() {
        var now = 1_000L
        val engine = RideAutomationEngine(clockMillis = { now })

        engine.start(
            BookingRequest(
                provider = RideProvider.BHARAT_TAXI,
                pickup = LocationPoint("Current GPS", "Indiranagar, Bengaluru", 12.9784, 77.6408),
                dropoff = dropoff,
                category = RideCategory.SEDAN,
                targetCategories = listOf(RideCategory.AUTO, RideCategory.MINI, RideCategory.SEDAN, RideCategory.SUV),
                mode = AutomationMode.COMPARE_AND_PREFILL
            )
        )

        val homeScreen = UiNode(
            nodeId = 1,
            isScrollable = true,
            children = listOf(
                UiNode(
                    nodeId = 9,
                    contentDescription = "Get Flat ₹50 Cashback on Your First Ride"
                ),
                UiNode(
                    nodeId = 10,
                    viewId = "home_where_are_you_going",
                    isClickable = true,
                    contentDescription = "Where are you going ",
                    children = listOf(UiNode(nodeId = 11, text = "Where would you like to go?"))
                )
            )
        )
        val triggerCmd = engine.evaluateWindow(RideProvider.BHARAT_TAXI.packageName, homeScreen)
        assertTrue(triggerCmd is AutomationCommand.ClickNode)
        assertEquals(10, (triggerCmd as AutomationCommand.ClickNode).nodeId)

        now += 1_200L
        val gotItModal = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(nodeId = 20, text = "Introducing Scheduled Rides"),
                UiNode(
                    nodeId = 21,
                    viewId = "schedule_ride_info_got_it",
                    isClickable = true,
                    contentDescription = "Got it, dismiss"
                )
            )
        )
        val dismissCmd = engine.evaluateWindow(RideProvider.BHARAT_TAXI.packageName, gotItModal)
        assertTrue(dismissCmd is AutomationCommand.ClickNode)
        assertEquals(21, (dismissCmd as AutomationCommand.ClickNode).nodeId)

        now += 1_200L
        val searchScreen = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(
                    nodeId = 30,
                    isClickable = true,
                    contentDescription = "Currently selected source is Indiranagar change source"
                ),
                UiNode(
                    nodeId = 31,
                    text = "Where are you going?",
                    hintText = "Where are you going?",
                    className = "android.widget.EditText",
                    isEditable = true,
                    isFocused = true
                )
            )
        )
        val setDropCmd = engine.evaluateWindow(RideProvider.BHARAT_TAXI.packageName, searchScreen)
        assertTrue(setDropCmd is AutomationCommand.SetText)
        assertEquals(31, (setDropCmd as AutomationCommand.SetText).nodeId)

        now += 1_200L
        val suggestionsScreen = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(
                    nodeId = 31,
                    text = "MG Road, Bengaluru",
                    contentDescription = "Where are you going?",
                    hintText = "Where are you going?",
                    className = "android.widget.EditText",
                    isEditable = true,
                    isFocused = true
                ),
                UiNode(
                    nodeId = 40,
                    viewId = "home_favourite_item",
                    isClickable = true,
                    contentDescription = "Work location, Office Tower click here to book"
                ),
                UiNode(
                    nodeId = 41,
                    isClickable = true,
                    contentDescription = "Office Tower, Residency Area, Bengaluru, 4.2 km"
                )
            )
        )
        val pickCmd = engine.evaluateWindow(RideProvider.BHARAT_TAXI.packageName, suggestionsScreen)
        assertTrue(pickCmd is AutomationCommand.ClickNode)
        assertEquals(41, (pickCmd as AutomationCommand.ClickNode).nodeId)

        now += 1_200L
        val confirmPickupScreen = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(nodeId = 45, text = "Confirm pick up location"),
                UiNode(
                    nodeId = 46,
                    viewId = "confirm_footer_src",
                    isClickable = true,
                    contentDescription = " confirm pickup location",
                    children = listOf(UiNode(nodeId = 47, text = "Confirm Location"))
                )
            )
        )
        val confirmPinCmd = engine.evaluateWindow(RideProvider.BHARAT_TAXI.packageName, confirmPickupScreen)
        assertTrue(confirmPinCmd is AutomationCommand.ClickNode)
        assertEquals(46, (confirmPinCmd as AutomationCommand.ClickNode).nodeId)

        now += 1_200L
        val fareScreen = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(nodeId = 50, viewId = "choose_ride_card_auto", isClickable = true, contentDescription = "Auto, ₹ 245, capacity 3"),
                UiNode(nodeId = 51, viewId = "choose_ride_card_cab_economy", isClickable = true, contentDescription = "Cab Economy, ₹ 287, capacity 4"),
                UiNode(nodeId = 52, viewId = "choose_ride_card_cab_sedan", isClickable = true, contentDescription = "Cab Sedan, ₹ 299, capacity 4"),
                UiNode(nodeId = 53, viewId = "choose_ride_card_cab_xl", isClickable = true, contentDescription = "Cab XL, ₹ 385, capacity 6")
            )
        )
        val selectCmd = engine.evaluateWindow(RideProvider.BHARAT_TAXI.packageName, fareScreen)
        assertTrue(selectCmd is AutomationCommand.ClickNode)
        assertEquals(52, (selectCmd as AutomationCommand.ClickNode).nodeId)

        now += 1_200L
        val pauseCmd = engine.evaluateWindow(RideProvider.BHARAT_TAXI.packageName, fareScreen)
        assertTrue(pauseCmd is AutomationCommand.PauseForUserConfirmation)
        val paused = pauseCmd as AutomationCommand.PauseForUserConfirmation
        assertEquals(4, paused.quotes.size)
        assertEquals("₹299", paused.quote?.fareText)
        assertFalse(engine.hasActiveSession())
    }

    @Test
    fun `replaces leading plus code with landmark name when entering dropoff query`() {
        val now = 1_000L
        val engine = RideAutomationEngine(clockMillis = { now })

        engine.start(
            BookingRequest(
                provider = RideProvider.BHARAT_TAXI,
                pickup = LocationPoint("Current GPS", "Borivali, Mumbai", 19.2288, 72.8541),
                dropoff = LocationPoint(
                    "FT Tower",
                    "4V94+4M7, Suren Rd, Gundavali, Andheri East, Mumbai, Maharashtra 400093, India",
                    19.1180,
                    72.8567
                ),
                category = RideCategory.SEDAN,
                mode = AutomationMode.COMPARE_AND_PREFILL
            )
        )

        val searchScreen = UiNode(
            nodeId = 1,
            children = listOf(
                UiNode(
                    nodeId = 31,
                    text = "Where are you going?",
                    hintText = "Where are you going?",
                    className = "android.widget.EditText",
                    isEditable = true,
                    isFocused = true
                )
            )
        )

        val cmd = engine.evaluateWindow(RideProvider.BHARAT_TAXI.packageName, searchScreen)
        assertTrue(cmd is AutomationCommand.SetText)
        assertEquals("FT Tower, Suren Rd, Gundavali, Andheri East, Mumbai", (cmd as AutomationCommand.SetText).text)
    }
}
