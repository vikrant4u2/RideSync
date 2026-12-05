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
}
