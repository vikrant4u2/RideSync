package com.thinkingparts.ridesync.accessibility

import com.thinkingparts.ridesync.model.AutomationMode
import com.thinkingparts.ridesync.model.AutomationPhase
import com.thinkingparts.ridesync.model.BookingRequest
import com.thinkingparts.ridesync.model.QuoteSource
import com.thinkingparts.ridesync.model.RideQuote

sealed interface AutomationCommand {
    data class ClickNode(val nodeId: Int, val reason: String) : AutomationCommand
    data class SetText(val nodeId: Int, val text: String, val reason: String) : AutomationCommand
    data class UpdateStatus(val phase: AutomationPhase, val message: String) : AutomationCommand
    data class ReportQuote(val quote: RideQuote) : AutomationCommand
    data class PauseForUserConfirmation(val quote: RideQuote?, val message: String) : AutomationCommand
    data class FinishSuccess(val quote: RideQuote?, val message: String) : AutomationCommand
    data class FinishFailure(val reason: String) : AutomationCommand
    data object NoOp : AutomationCommand
}

/**
 * Pure state machine driving UI inspection and interaction steps for Uber, Ola, and Rapido.
 */
class RideAutomationEngine(
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    private var activeRequest: BookingRequest? = null
    private var startedAtMillis: Long = 0L
    private var lastActionAtMillis: Long = 0L

    private var clickedDropoffTrigger = false
    private var typedDropoffText = false
    private var clickedAutocompleteSuggestion = false
    private var selectedCategoryNode = false
    private var tappedFinalConfirm = false
    private var latestQuote: RideQuote? = null

    fun start(request: BookingRequest) {
        activeRequest = request
        val now = clockMillis()
        startedAtMillis = now
        lastActionAtMillis = 0L
        clickedDropoffTrigger = false
        typedDropoffText = false
        clickedAutocompleteSuggestion = false
        selectedCategoryNode = false
        tappedFinalConfirm = false
        latestQuote = null
    }

    fun cancel() {
        activeRequest = null
    }

    fun hasActiveSession(): Boolean = activeRequest != null

    fun evaluateWindow(
        packageName: String?,
        root: UiNode,
        timeoutMillis: Long = 30_000L,
        actionCooldownMillis: Long = 900L
    ): AutomationCommand {
        val request = activeRequest ?: return AutomationCommand.NoOp
        val now = clockMillis()

        if (now - startedAtMillis > timeoutMillis) {
            activeRequest = null
            return AutomationCommand.FinishFailure(
                "Timed out waiting for ${request.provider.displayName} booking screen."
            )
        }

        if (packageName != request.provider.packageName) {
            return AutomationCommand.NoOp
        }

        if (lastActionAtMillis != 0L && now - lastActionAtMillis < actionCooldownMillis) {
            return AutomationCommand.NoOp
        }

        val profile = ProviderUiProfiles.forProvider(request.provider)
        val allNodes = root.flatten().filter { it.isVisible }

        // 1. Check if ride fare options for the requested category are already visible on screen.
        val fareOptions = FareParser.findCategoryFareOptions(
            root = root,
            provider = request.provider,
            targetCategory = request.category
        )
        if (fareOptions.isNotEmpty()) {
            val bestOption = fareOptions.first()
            val quote = RideQuote(
                provider = request.provider,
                category = request.category,
                isAppInstalled = true,
                fareText = bestOption.fareText,
                fareAmountInr = bestOption.fareAmountInr,
                etaText = bestOption.etaText,
                matchedLabel = bestOption.matchedLabel,
                source = QuoteSource.LIVE_ACCESSIBILITY_SCAN,
                updatedAtMillis = now
            )
            latestQuote = quote

            if (!selectedCategoryNode) {
                selectedCategoryNode = true
                lastActionAtMillis = now
                return AutomationCommand.ClickNode(
                    nodeId = bestOption.clickableNodeId,
                    reason = "Selected ${bestOption.matchedLabel} (${bestOption.fareText})"
                )
            }

            // Look for an explicit final confirm/book button once the category has been selected.
            val finalButton = findMatchingButton(allNodes, profile.finalBookKeywords)
            val selectButton = findMatchingButton(allNodes, profile.selectRideButtonKeywords)

            return when (request.mode) {
                AutomationMode.COMPARE_AND_PREFILL -> {
                    activeRequest = null
                    AutomationCommand.PauseForUserConfirmation(
                        quote = quote,
                        message = "Fare scanned on ${request.provider.displayName}: ${bestOption.fareText}. Ready for your confirmation."
                    )
                }

                AutomationMode.AUTO_CONFIRM_BOOKING -> {
                    val targetButton = finalButton ?: selectButton
                    if (targetButton != null && !tappedFinalConfirm) {
                        tappedFinalConfirm = true
                        lastActionAtMillis = now
                        AutomationCommand.ClickNode(
                            nodeId = targetButton.nodeId,
                            reason = "Confirming ${request.provider.displayName} booking"
                        )
                    } else if (tappedFinalConfirm) {
                        activeRequest = null
                        AutomationCommand.FinishSuccess(
                            quote = quote,
                            message = "Triggered booking confirmation on ${request.provider.displayName} (${bestOption.fareText})."
                        )
                    } else {
                        AutomationCommand.ReportQuote(quote)
                    }
                }
            }
        }

        // 2. If user typed dropoff text, try clicking the top autocomplete suggestion row.
        if (typedDropoffText && !clickedAutocompleteSuggestion) {
            val suggestionNode = findAutocompleteSuggestion(allNodes, request.dropoff.name)
            if (suggestionNode != null) {
                clickedAutocompleteSuggestion = true
                lastActionAtMillis = now
                return AutomationCommand.ClickNode(
                    nodeId = suggestionNode.nodeId,
                    reason = "Selecting destination suggestion for ${request.dropoff.name}"
                )
            }
        }

        // 3. Look for an editable dropoff input field to fill the destination text.
        if (!typedDropoffText) {
            val editableDropoff = findEditableInput(allNodes, profile.dropoffInputKeywords)
            if (editableDropoff != null) {
                typedDropoffText = true
                lastActionAtMillis = now
                val destinationQuery = request.dropoff.address.ifBlank { request.dropoff.name }
                return AutomationCommand.SetText(
                    nodeId = editableDropoff.nodeId,
                    text = destinationQuery,
                    reason = "Entering destination: ${request.dropoff.name}"
                )
            }
        }

        // 4. Otherwise look for a "Where to?" / "Enter drop" trigger on the home screen.
        if (!clickedDropoffTrigger) {
            val triggerNode = findMatchingClickableNode(allNodes, profile.dropoffTriggerKeywords)
            if (triggerNode != null) {
                clickedDropoffTrigger = true
                lastActionAtMillis = now
                return AutomationCommand.ClickNode(
                    nodeId = triggerNode.nodeId,
                    reason = "Opening destination search in ${request.provider.displayName}"
                )
            }
        }

        return AutomationCommand.UpdateStatus(
            phase = AutomationPhase.SCANNING_FARES,
            message = "Inspecting ${request.provider.displayName} screen..."
        )
    }

    private fun findEditableInput(nodes: List<UiNode>, keywords: List<String>): UiNode? {
        val editables = nodes.filter {
            it.isEditable || it.className?.contains("EditText", ignoreCase = true) == true
        }
        val keywordMatched = editables.firstOrNull { node ->
            val label = node.combinedLabel().lowercase()
            keywords.any { label.contains(it) }
        }
        return keywordMatched ?: editables.lastOrNull()
    }

    private fun findMatchingClickableNode(nodes: List<UiNode>, keywords: List<String>): UiNode? {
        return nodes.firstOrNull { node ->
            val label = node.combinedLabel().lowercase()
            label.isNotEmpty() && keywords.any { label.contains(it) } && (node.isClickable || node.children.isEmpty())
        }
    }

    private fun findMatchingButton(nodes: List<UiNode>, keywords: List<String>): UiNode? {
        return nodes.firstOrNull { node ->
            if (!node.isClickable) return@firstOrNull false
            val label = node.combinedLabel().lowercase()
            label.isNotEmpty() && keywords.any { label.contains(it) }
        }
    }

    private fun findAutocompleteSuggestion(nodes: List<UiNode>, dropoffName: String): UiNode? {
        val token = dropoffName.trim().lowercase().split(" ").firstOrNull().orEmpty()
        if (token.length < 2) return null

        return nodes.firstOrNull { node ->
            node.isClickable &&
                !node.isEditable &&
                node.subtreeText().lowercase().contains(token) &&
                node.subtreeText().length in 4..180
        }
    }
}
