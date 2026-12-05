package com.thinkingparts.ridesync.accessibility

import com.thinkingparts.ridesync.model.AutomationPhase
import com.thinkingparts.ridesync.model.AutomationState
import com.thinkingparts.ridesync.model.BookingRequest
import com.thinkingparts.ridesync.model.RideProvider
import com.thinkingparts.ridesync.model.RideQuote
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Process-wide reactive bridge between [RideAccessibilityService] and the app UI/ViewModel.
 */
object AutomationStateRepository {

    private val _serviceConnected = MutableStateFlow(false)
    val serviceConnected: StateFlow<Boolean> = _serviceConnected.asStateFlow()

    private val _automationState = MutableStateFlow(AutomationState())
    val automationState: StateFlow<AutomationState> = _automationState.asStateFlow()

    private val _quotes = MutableStateFlow<Map<RideProvider, RideQuote>>(emptyMap())
    val quotes: StateFlow<Map<RideProvider, RideQuote>> = _quotes.asStateFlow()

    private var pendingRequestListener: ((BookingRequest?) -> Unit)? = null

    fun setServiceConnected(connected: Boolean) {
        _serviceConnected.value = connected
        appendLog(if (connected) "Accessibility service connected" else "Accessibility service disconnected")
    }

    fun registerEngineHandler(handler: (BookingRequest?) -> Unit) {
        pendingRequestListener = handler
    }

    fun startAutomation(request: BookingRequest) {
        _automationState.value = AutomationState(
            phase = AutomationPhase.LAUNCHING_APP,
            activeProvider = request.provider,
            statusMessage = "Launching ${request.provider.displayName} (${request.category.displayName})...",
            logs = listOf(timestamped("Started ${request.mode.name} for ${request.provider.displayName}"))
        )
        pendingRequestListener?.invoke(request)
    }

    fun cancelAutomation(reason: String = "Automation stopped by user") {
        pendingRequestListener?.invoke(null)
        _automationState.update { current ->
            current.copy(
                phase = AutomationPhase.CANCELLED,
                activeProvider = null,
                statusMessage = reason,
                logs = (current.logs + timestamped(reason)).takeLast(30)
            )
        }
    }

    fun updatePhase(phase: AutomationPhase, provider: RideProvider?, message: String) {
        _automationState.update { current ->
            current.copy(
                phase = phase,
                activeProvider = provider ?: current.activeProvider,
                statusMessage = message,
                logs = (current.logs + timestamped(message)).takeLast(30)
            )
        }
    }

    fun recordQuote(quote: RideQuote) {
        _quotes.update { current ->
            current + (quote.provider to quote)
        }
        _automationState.update { current ->
            current.copy(lastQuote = quote)
        }
    }

    fun seedQuotes(initial: Map<RideProvider, RideQuote>) {
        _quotes.update { current ->
            initial + current
        }
    }

    private fun appendLog(message: String) {
        _automationState.update { current ->
            current.copy(logs = (current.logs + timestamped(message)).takeLast(30))
        }
    }

    private fun timestamped(msg: String): String {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        return "[$time] $msg"
    }
}
