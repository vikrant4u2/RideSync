package com.thinkingparts.ridesync.accessibility

import com.thinkingparts.ridesync.model.AutomationMode
import com.thinkingparts.ridesync.model.AutomationPhase
import com.thinkingparts.ridesync.model.BookingRequest
import com.thinkingparts.ridesync.model.LocationPoint
import com.thinkingparts.ridesync.model.QuoteSource
import com.thinkingparts.ridesync.model.RideQuote

sealed interface AutomationCommand {
    data class ClickNode(val nodeId: Int, val reason: String) : AutomationCommand
    data class SetText(val nodeId: Int, val text: String, val reason: String) : AutomationCommand
    data class ScrollForward(val nodeId: Int, val reason: String) : AutomationCommand
    data class UpdateStatus(val phase: AutomationPhase, val message: String) : AutomationCommand
    data class ReportQuote(
        val quote: RideQuote,
        val quotes: List<RideQuote> = listOf(quote)
    ) : AutomationCommand

    data class PauseForUserConfirmation(
        val quote: RideQuote?,
        val message: String,
        val quotes: List<RideQuote> = listOfNotNull(quote)
    ) : AutomationCommand

    data class FinishSuccess(
        val quote: RideQuote?,
        val message: String,
        val quotes: List<RideQuote> = listOfNotNull(quote)
    ) : AutomationCommand

    data class FinishFailure(val reason: String) : AutomationCommand
    data object NoOp : AutomationCommand
}

/**
 * Pure state machine driving UI inspection and interaction steps for Uber, Ola, and Rapido.
 */
class RideAutomationEngine(
    private val clockMillis: () -> Long = { System.currentTimeMillis() }
) {
    private enum class ActionKind {
        TRIGGER_DROPOFF,
        DISMISS_MODAL,
        FOCUS_PICKUP,
        SET_PICKUP_TEXT,
        PICKUP_SUGGESTION,
        FOCUS_DROPOFF,
        SET_DROPOFF_TEXT,
        AUTOCOMPLETE_SUGGESTION,
        SELECT_CATEGORY,
        SCROLL_FARES,
        FINAL_CONFIRM
    }

    private var activeRequest: BookingRequest? = null
    private var startedAtMillis: Long = 0L
    private var lastActionAtMillis: Long = 0L

    private var clickedDropoffTriggerCount = 0
    private var lastTriggerTapMillis: Long = 0L

    private var completedPickup = false
    private var focusedPickupCount = 0
    private var lastPickupFocusMillis: Long = 0L
    private var typedPickupText = false
    private var typedPickupTextCount = 0
    private var lastPickupTextEntryMillis: Long = 0L
    private var clickedPickupSuggestion = false

    private var lastDropFocusMillis: Long = 0L
    private var typedDropoffText = false
    private var typedDropoffTextCount = 0
    private var lastTextEntryMillis: Long = 0L
    private var clickedAutocompleteSuggestion = false
    private var selectedCategoryNode = false
    private var tappedFinalConfirm = false
    private var latestQuote: RideQuote? = null
    private val discoveredQuotes = linkedMapOf<com.thinkingparts.ridesync.model.RideCategory, RideQuote>()
    private val discoveredPriorities = mutableMapOf<com.thinkingparts.ridesync.model.RideCategory, Int>()
    private var scrollAttempts = 0
    private var lastDispatchedCommand: AutomationCommand? = null
    private var lastActionKind: ActionKind? = null

    fun start(request: BookingRequest) {
        activeRequest = request
        val now = clockMillis()
        startedAtMillis = now
        lastActionAtMillis = 0L
        clickedDropoffTriggerCount = 0
        lastTriggerTapMillis = 0L
        completedPickup = false
        focusedPickupCount = 0
        lastPickupFocusMillis = 0L
        typedPickupText = false
        typedPickupTextCount = 0
        lastPickupTextEntryMillis = 0L
        clickedPickupSuggestion = false
        lastDropFocusMillis = 0L
        typedDropoffText = false
        typedDropoffTextCount = 0
        lastTextEntryMillis = 0L
        clickedAutocompleteSuggestion = false
        selectedCategoryNode = false
        tappedFinalConfirm = false
        latestQuote = null
        discoveredQuotes.clear()
        discoveredPriorities.clear()
        scrollAttempts = 0
        lastDispatchedCommand = null
        lastActionKind = null
    }

    fun cancel() {
        activeRequest = null
        lastDispatchedCommand = null
        lastActionKind = null
    }

    fun reportCommandOutcome(command: AutomationCommand, success: Boolean) {
        if (lastDispatchedCommand !== command) return
        if (success) {
            // Reset cooldown from actual completion time (important for async gesture/IME actions).
            lastActionAtMillis = clockMillis()
        } else {
            when (lastActionKind) {
                ActionKind.TRIGGER_DROPOFF -> {
                    if (clickedDropoffTriggerCount > 0) clickedDropoffTriggerCount--
                    lastTriggerTapMillis = 0L
                }
                ActionKind.DISMISS_MODAL -> Unit
                ActionKind.FOCUS_PICKUP -> {
                    if (focusedPickupCount > 0) focusedPickupCount--
                    lastPickupFocusMillis = 0L
                }
                ActionKind.SET_PICKUP_TEXT -> {
                    typedPickupText = false
                    if (typedPickupTextCount > 0) typedPickupTextCount--
                    lastPickupTextEntryMillis = 0L
                }
                ActionKind.PICKUP_SUGGESTION -> clickedPickupSuggestion = false
                ActionKind.FOCUS_DROPOFF -> lastDropFocusMillis = 0L
                ActionKind.SET_DROPOFF_TEXT -> {
                    typedDropoffText = false
                    if (typedDropoffTextCount > 0) typedDropoffTextCount--
                    lastTextEntryMillis = 0L
                }
                ActionKind.AUTOCOMPLETE_SUGGESTION -> clickedAutocompleteSuggestion = false
                ActionKind.SELECT_CATEGORY -> selectedCategoryNode = false
                ActionKind.SCROLL_FARES -> if (scrollAttempts > 0) scrollAttempts--
                ActionKind.FINAL_CONFIRM -> tappedFinalConfirm = false
                null -> Unit
            }
        }
        lastDispatchedCommand = null
        lastActionKind = null
    }

    private fun trackDispatch(kind: ActionKind, command: AutomationCommand): AutomationCommand {
        lastActionKind = kind
        lastDispatchedCommand = command
        return command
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

        // 1. Check if ride fare options for any requested categories are already visible on screen.
        val requestedCategories = request.targetCategories.ifEmpty { listOf(request.category) }.distinct()
        val parsedByCategory = FareParser.findMultiCategoryFareOptions(
            root = root,
            provider = request.provider,
            targetCategories = requestedCategories
        )
        parsedByCategory.forEach { (category, option) ->
            val quote = RideQuote(
                provider = request.provider,
                category = category,
                isAppInstalled = true,
                fareText = option.fareText,
                fareAmountInr = option.fareAmountInr,
                etaText = option.etaText,
                matchedLabel = option.matchedLabel,
                source = QuoteSource.LIVE_ACCESSIBILITY_SCAN,
                updatedAtMillis = now
            )
            val existing = discoveredQuotes[category]
            val existingPriority = discoveredPriorities[category] ?: Int.MAX_VALUE
            if (existing == null ||
                option.keywordPriority < existingPriority ||
                (option.keywordPriority == existingPriority && quote.fareText != existing.fareText)
            ) {
                discoveredQuotes[category] = quote
                discoveredPriorities[category] = option.keywordPriority
            }
        }

        val hasAllCategories = requestedCategories.all { it in discoveredQuotes }
        val scrollableFareList = if (scrollAttempts < 4) {
            findScrollableFareContainer(
                nodes = allNodes,
                hasMatchedFares = parsedByCategory.isNotEmpty() || discoveredQuotes.isNotEmpty(),
                triggerKeywords = profile.dropoffTriggerKeywords
            )
        } else {
            null
        }

        // Scroll through the fare sheet when any requested category is not yet visible.
        val shouldScrollForMore = when (request.mode) {
            AutomationMode.COMPARE_AND_PREFILL -> !hasAllCategories && scrollableFareList != null
            AutomationMode.AUTO_CONFIRM_BOOKING -> !parsedByCategory.containsKey(request.category) && scrollableFareList != null
        }
        if (shouldScrollForMore && scrollableFareList != null) {
            scrollAttempts++
            lastActionAtMillis = now
            return trackDispatch(
                ActionKind.SCROLL_FARES,
                AutomationCommand.ScrollForward(
                    nodeId = scrollableFareList.nodeId,
                    reason = "Scrolling ${request.provider.displayName} options for remaining categories"
                )
            )
        }

        if (discoveredQuotes.isNotEmpty()) {
            val allQuotes = requestedCategories.mapNotNull { discoveredQuotes[it] }
            val primaryCategory = if (discoveredQuotes.containsKey(request.category)) {
                request.category
            } else {
                allQuotes.first().category
            }
            val visibleOption = parsedByCategory[primaryCategory]
            val quote = discoveredQuotes.getValue(primaryCategory)
            latestQuote = quote

            if (!selectedCategoryNode && visibleOption != null &&
                (request.mode == AutomationMode.AUTO_CONFIRM_BOOKING || hasAllCategories || allQuotes.size == 1)
            ) {
                selectedCategoryNode = true
                lastActionAtMillis = now
                return trackDispatch(
                    ActionKind.SELECT_CATEGORY,
                    AutomationCommand.ClickNode(
                        nodeId = visibleOption.clickableNodeId,
                        reason = "Selected ${visibleOption.matchedLabel} (${visibleOption.fareText})"
                    )
                )
            }

            // Look for an explicit final confirm/book button once the category has been selected.
            val finalButton = findMatchingButton(allNodes, profile.finalBookKeywords)
            val selectButton = findMatchingButton(allNodes, profile.selectRideButtonKeywords)

            return when (request.mode) {
                AutomationMode.COMPARE_AND_PREFILL -> {
                    activeRequest = null
                    val summary = if (allQuotes.size > 1) {
                        val cheapest = allQuotes.minByOrNull { it.fareAmountInr ?: Double.MAX_VALUE }?.fareText
                            ?: quote.fareText
                        "Scanned ${allQuotes.size} categories on ${request.provider.displayName} (from $cheapest)."
                    } else {
                        "Fare scanned on ${request.provider.displayName}: ${quote.fareText}. Ready for your confirmation."
                    }
                    AutomationCommand.PauseForUserConfirmation(
                        quote = quote,
                        message = summary,
                        quotes = allQuotes
                    )
                }

                AutomationMode.AUTO_CONFIRM_BOOKING -> {
                    val targetButton = finalButton ?: selectButton
                    if (targetButton != null && !tappedFinalConfirm) {
                        tappedFinalConfirm = true
                        lastActionAtMillis = now
                        trackDispatch(
                            ActionKind.FINAL_CONFIRM,
                            AutomationCommand.ClickNode(
                                nodeId = targetButton.nodeId,
                                reason = "Confirming ${request.provider.displayName} booking"
                            )
                        )
                    } else if (tappedFinalConfirm) {
                        activeRequest = null
                        AutomationCommand.FinishSuccess(
                            quote = quote,
                            message = "Triggered booking confirmation on ${request.provider.displayName} (${quote.fareText}).",
                            quotes = allQuotes
                        )
                    } else {
                        AutomationCommand.ReportQuote(
                            quote = quote,
                            quotes = allQuotes
                        )
                    }
                }
            }
        }

        // 1b. Dismiss blocking "Booking for someone else?" sheet after picking a remote pickup.
        val confirmForMeNode = findConfirmForMeButton(allNodes)
        if (confirmForMeNode != null) {
            if (clickedPickupSuggestion) {
                completedPickup = true
            }
            lastActionAtMillis = now
            return trackDispatch(
                ActionKind.DISMISS_MODAL,
                AutomationCommand.ClickNode(
                    nodeId = confirmForMeNode.nodeId,
                    reason = "Confirming ride is for me in ${request.provider.displayName}"
                )
            )
        }

        val pickupNode = findPickupInput(allNodes)
        val editableDropoff = findEditableInput(allNodes, profile.dropoffInputKeywords)
        val pickupFocusActive = isPickupFocusActive(allNodes)
        val dropFocusActive = isDropFocusActive(allNodes)

        // Check whether pickup still needs to be updated when an explicit pickup input exists alongside drop.
        if (!completedPickup && pickupNode != null && editableDropoff != null) {
            if (clickedPickupSuggestion && !pickupFocusActive && dropFocusActive) {
                completedPickup = true
            } else if (!typedPickupText && focusedPickupCount == 0 &&
                (isCurrentLocationRequest(request.pickup) || locationAlreadyMatches(request.pickup, pickupNode.combinedLabel()))
            ) {
                completedPickup = true
            }
        }

        if (!completedPickup && pickupNode != null && editableDropoff != null) {
            val pickupQuery = buildLocationQuery(request.pickup)
            val pickupShowsQuery = locationHasQueryTokens(pickupNode.combinedLabel(), pickupQuery)

            // 2a. If pickup query has been typed and reflected in pickup_text, pick top pickup suggestion.
            if (typedPickupText && !clickedPickupSuggestion && pickupShowsQuery) {
                val pickupSuggestion = findAutocompleteSuggestion(allNodes, request.pickup)
                if (pickupSuggestion != null) {
                    clickedPickupSuggestion = true
                    lastActionAtMillis = now
                    return trackDispatch(
                        ActionKind.PICKUP_SUGGESTION,
                        AutomationCommand.ClickNode(
                            nodeId = pickupSuggestion.nodeId,
                            reason = "Selecting pickup suggestion for ${request.pickup.name}"
                        )
                    )
                }
            }

            // 2b. Focus pickup field first if drop (or neither) currently holds Compose focus.
            if (!pickupFocusActive && !clickedPickupSuggestion &&
                focusedPickupCount < 3 &&
                (lastPickupFocusMillis == 0L || now - lastPickupFocusMillis >= 1_500L)
            ) {
                focusedPickupCount++
                lastPickupFocusMillis = now
                lastActionAtMillis = now
                return trackDispatch(
                    ActionKind.FOCUS_PICKUP,
                    AutomationCommand.ClickNode(
                        nodeId = pickupNode.nodeId,
                        reason = "Focusing pickup field in ${request.provider.displayName}"
                    )
                )
            }

            // 2c. Enter custom pickup query once pickup field has focus.
            val canRetryPickup = typedPickupText &&
                !clickedPickupSuggestion &&
                !pickupShowsQuery &&
                typedPickupTextCount < 3 &&
                now - lastPickupTextEntryMillis >= 2_000L

            if (pickupFocusActive && (!typedPickupText || canRetryPickup)) {
                typedPickupText = true
                typedPickupTextCount++
                lastPickupTextEntryMillis = now
                lastActionAtMillis = now
                return trackDispatch(
                    ActionKind.SET_PICKUP_TEXT,
                    AutomationCommand.SetText(
                        nodeId = pickupNode.nodeId,
                        text = pickupQuery,
                        reason = "Entering pickup: ${request.pickup.name}"
                    )
                )
            }

            return AutomationCommand.UpdateStatus(
                phase = AutomationPhase.SCANNING_FARES,
                message = "Setting pickup in ${request.provider.displayName}..."
            )
        }

        val inputAppearsEmpty = editableDropoff != null && isInputStillEmpty(editableDropoff)

        // 3. If user typed dropoff text (and input is no longer empty), try clicking the top autocomplete suggestion row.
        if (typedDropoffText && !clickedAutocompleteSuggestion && !inputAppearsEmpty &&
            now - lastTextEntryMillis >= 1_200L
        ) {
            val suggestionNode = findAutocompleteSuggestion(allNodes, request.dropoff)
            if (suggestionNode != null) {
                clickedAutocompleteSuggestion = true
                lastActionAtMillis = now
                return trackDispatch(
                    ActionKind.AUTOCOMPLETE_SUGGESTION,
                    AutomationCommand.ClickNode(
                        nodeId = suggestionNode.nodeId,
                        reason = "Selecting destination suggestion for ${request.dropoff.name}"
                    )
                )
            }
        }

        // 3b. If pickup still holds focus after completion, tap drop field before entering destination text.
        if (editableDropoff != null && !typedDropoffText && pickupFocusActive &&
            (lastDropFocusMillis == 0L || now - lastDropFocusMillis >= 1_500L)
        ) {
            lastDropFocusMillis = now
            lastActionAtMillis = now
            return trackDispatch(
                ActionKind.FOCUS_DROPOFF,
                AutomationCommand.ClickNode(
                    nodeId = editableDropoff.nodeId,
                    reason = "Focusing destination field in ${request.provider.displayName}"
                )
            )
        }

        // 4. Look for an editable (or Compose semantic) dropoff input field to fill the destination text.
        val canRetryEmptyInput = typedDropoffText &&
            !clickedAutocompleteSuggestion &&
            inputAppearsEmpty &&
            typedDropoffTextCount < 3 &&
            now - lastTextEntryMillis >= 2_000L

        if ((!typedDropoffText || canRetryEmptyInput) && editableDropoff != null) {
            typedDropoffText = true
            typedDropoffTextCount++
            lastTextEntryMillis = now
            lastActionAtMillis = now
            val destinationQuery = buildLocationQuery(request.dropoff)
            return trackDispatch(
                ActionKind.SET_DROPOFF_TEXT,
                AutomationCommand.SetText(
                    nodeId = editableDropoff.nodeId,
                    text = destinationQuery,
                    reason = "Entering destination: ${request.dropoff.name}"
                )
            )
        }

        // 5. Otherwise look for a "Where to?" / "Enter drop" trigger on the home screen.
        val canRetryTrigger = editableDropoff == null &&
            clickedDropoffTriggerCount < 4 &&
            (lastTriggerTapMillis == 0L || now - lastTriggerTapMillis >= 1_600L)
        if (canRetryTrigger) {
            val triggerNode = findMatchingClickableNode(allNodes, profile.dropoffTriggerKeywords)
            if (triggerNode != null) {
                clickedDropoffTriggerCount++
                lastTriggerTapMillis = now
                lastActionAtMillis = now
                return trackDispatch(
                    ActionKind.TRIGGER_DROPOFF,
                    AutomationCommand.ClickNode(
                        nodeId = triggerNode.nodeId,
                        reason = "Opening destination search in ${request.provider.displayName}"
                    )
                )
            }
        }

        return AutomationCommand.UpdateStatus(
            phase = AutomationPhase.SCANNING_FARES,
            message = "Inspecting ${request.provider.displayName} screen..."
        )
    }

    private fun isInputStillEmpty(node: UiNode): Boolean {
        val textValue = node.text?.trim()?.lowercase().orEmpty()
        val placeholders = setOf(
            "",
            "enter drop",
            "enter drop location",
            "where to",
            "where to?",
            "where are you going",
            "where are you going?",
            "where do you want to go?",
            "select destination"
        )
        if (textValue.isNotEmpty() && textValue !in placeholders && !textValue.startsWith("add stop")) {
            return false
        }

        val label = node.combinedLabel().lowercase()
        if (label.isEmpty()) return true
        if (label.contains("enter drop") || label.contains("input field") ||
            label.contains("where to") || label.contains("where are you going") ||
            label.contains("add stop") || label.contains("select destination")
        ) {
            return true
        }
        return textValue.isEmpty() && !label.startsWith("drop location is")
    }

    private fun buildLocationQuery(location: LocationPoint): String {
        val plusCodeSegment = Regex("""^[23456789CFGHJMPQRVWX]{4,8}\+[23456789CFGHJMPQRVWX]{2,4}$""", RegexOption.IGNORE_CASE)
        val rawAddress = location.address.trim()
        val addressSegments = rawAddress.split(",").map { it.trim() }.filter { it.isNotEmpty() }
        val hadLeadingPlusCode = addressSegments.firstOrNull()?.let { plusCodeSegment.matches(it) } == true
        val cleanedSegments = addressSegments.filterNot { plusCodeSegment.matches(it) }

        val cleanName = location.name.substringAfter(" · ", location.name).trim()
        val usableName = cleanName.takeIf {
            it.isNotEmpty() &&
                !plusCodeSegment.matches(it) &&
                !it.equals("Current GPS", ignoreCase = true) &&
                !it.equals("Current Location", ignoreCase = true) &&
                !it.equals("Selected Place", ignoreCase = true) &&
                !it.equals("Pinned Location", ignoreCase = true)
        }

        val combinedSegments = if (hadLeadingPlusCode && usableName != null) {
            listOf(usableName) + cleanedSegments.filterNot { it.equals(usableName, ignoreCase = true) }
        } else {
            cleanedSegments.ifEmpty { listOfNotNull(usableName) }
        }

        if (combinedSegments.isEmpty()) return rawAddress.take(55)
        val builder = StringBuilder()
        for (segment in combinedSegments) {
            if (builder.isEmpty()) {
                builder.append(segment)
            } else if (builder.length + segment.length + 2 <= 55) {
                builder.append(", ").append(segment)
            } else {
                break
            }
        }
        return builder.toString().ifBlank { rawAddress.take(55) }
    }

    private fun isCurrentLocationRequest(location: LocationPoint): Boolean {
        val nameLower = location.name.trim().lowercase()
        return nameLower == "current gps" || nameLower == "current location"
    }

    private fun locationAlreadyMatches(target: LocationPoint, displayedLabel: String): Boolean {
        val labelLower = displayedLabel.lowercase()
        val primaryTokens = tokenize(target.name.substringAfter(" · ", target.name))
            .ifEmpty { tokenize(target.address) }
            .take(2)
        if (primaryTokens.isEmpty()) return false
        return primaryTokens.all { labelLower.contains(it) }
    }

    private fun locationHasQueryTokens(displayedLabel: String, query: String): Boolean {
        val labelLower = displayedLabel.lowercase()
        val tokens = tokenize(query).take(2)
        if (tokens.isEmpty()) return false
        return tokens.any { labelLower.contains(it) }
    }

    private fun findPickupInput(nodes: List<UiNode>): UiNode? {
        return nodes.firstOrNull { node ->
            val idLower = node.viewId?.lowercase().orEmpty()
            val label = node.combinedLabel().lowercase()
            !label.contains("select on map") &&
                (idLower.endsWith("pickup_text") ||
                    idLower.endsWith("ub__location_edit_search_pickup_view") ||
                    label.startsWith("pickup location") ||
                    label.startsWith("currently selected source") ||
                    label.contains("starting from"))
        }
    }

    private fun isPickupFocusActive(nodes: List<UiNode>): Boolean =
        nodes.any { node ->
            val label = node.combinedLabel().lowercase()
            label == "pickup location select on map" ||
                (node.isEditable && node.isFocused && label.contains("starting from"))
        }

    private fun isDropFocusActive(nodes: List<UiNode>): Boolean =
        nodes.any { node ->
            val label = node.combinedLabel().lowercase()
            label == "drop location select on map" ||
                (node.isEditable && node.isFocused && !isPickupNode(node))
        }

    private fun findConfirmForMeButton(nodes: List<UiNode>): UiNode? {
        val exactById = nodes.firstOrNull { node ->
            val idLower = node.viewId?.lowercase().orEmpty()
            idLower.endsWith("bfse_dismiss_btn") ||
                idLower.endsWith("schedule_ride_info_got_it") ||
                idLower.endsWith("confirm_footer_src")
        }
        if (exactById != null) return exactById

        return nodes.lastOrNull { node ->
            val label = node.combinedLabel().trim().lowercase()
            val subtree = node.subtreeText().lowercase()
            (node.isClickable || node.children.isEmpty()) &&
                (label.contains("no, booking for me") ||
                    label.contains("got it, dismiss") ||
                    label == "confirm pickup location" ||
                    label == "confirm location" ||
                    (subtree.contains("no, booking for me") &&
                        !subtree.contains("booking for someone else") &&
                        subtree.length <= 60))
        }
    }

    private fun isPickupNode(node: UiNode): Boolean {
        val idLower = node.viewId?.lowercase().orEmpty()
        val label = node.combinedLabel().lowercase()
        return idLower.contains("pickup") ||
            label.startsWith("pickup ") ||
            label.contains("pickup location") ||
            label.startsWith("currently selected source") ||
            label.contains("starting from")
    }

    private fun isSemanticDropInput(node: UiNode): Boolean {
        if (isPickupNode(node)) return false
        val idLower = node.viewId?.lowercase().orEmpty()
        val label = node.combinedLabel().lowercase()
        if (label.contains("select on map")) return false
        return idLower.endsWith("drop_text") ||
            label.contains("input field") ||
            label.startsWith("drop location is") ||
            label == "where are you going?" ||
            label == "select destination"
    }

    private fun findEditableInput(nodes: List<UiNode>, keywords: List<String>): UiNode? {
        val editables = nodes.filter {
            (it.isEditable || it.supportsSetText || it.className?.contains("EditText", ignoreCase = true) == true) &&
                !isPickupNode(it)
        }
        val keywordMatched = editables.firstOrNull { node ->
            val label = node.combinedLabel().lowercase()
            val idLower = node.viewId?.lowercase().orEmpty()
            keywords.any { label.contains(it) || idLower.contains(it) }
        }
        if (keywordMatched != null) return keywordMatched
        if (editables.isNotEmpty()) return editables.lastOrNull()

        return nodes.firstOrNull { isSemanticDropInput(it) }
    }

    private fun findMatchingClickableNode(nodes: List<UiNode>, keywords: List<String>): UiNode? {
        return nodes.firstOrNull { node ->
            if (isPickupNode(node)) return@firstOrNull false
            val directLabel = node.combinedLabel().lowercase()
            val label = directLabel.ifBlank {
                if (node.isClickable && node.children.size <= 4) node.subtreeText().lowercase() else ""
            }
            if (label.isEmpty() || label.contains("select on map")) return@firstOrNull false
            keywords.any { label.contains(it) } && (node.isClickable || node.children.isEmpty())
        }
    }

    private fun findMatchingButton(nodes: List<UiNode>, keywords: List<String>): UiNode? {
        return nodes.firstOrNull { node ->
            if (!node.isClickable) return@firstOrNull false
            val directLabel = node.combinedLabel().lowercase()
            val label = directLabel.ifBlank {
                if (node.children.size <= 4) node.subtreeText().lowercase() else ""
            }
            label.isNotEmpty() && keywords.any { label.contains(it) }
        }
    }

    private fun findScrollableFareContainer(
        nodes: List<UiNode>,
        hasMatchedFares: Boolean,
        triggerKeywords: List<String>
    ): UiNode? {
        val scrollable = nodes.filter { it.isScrollable }
        if (scrollable.isEmpty()) return null

        val isHomeScreenWithTrigger = !hasMatchedFares && nodes.any { node ->
            val label = node.combinedLabel().lowercase()
            triggerKeywords.any { label.contains(it) }
        }
        if (isHomeScreenWithTrigger) return null

        val isFareSheetScreen = hasMatchedFares || nodes.any { node ->
            val idLower = node.viewId?.lowercase().orEmpty()
            val labelLower = node.combinedLabel().lowercase()
            idLower == "order_selection_order_list" ||
                idLower == "order_selection_request_button" ||
                idLower.startsWith("choose_ride_card_") ||
                labelLower.contains("choose a ride") ||
                (FareParser.extractFareText(labelLower) != null &&
                    !labelLower.contains("cashback") &&
                    !labelLower.contains("offer") &&
                    !labelLower.contains("credits applied"))
        }
        if (!isFareSheetScreen) return null

        return scrollable.maxByOrNull { node ->
            val subtreeFareHit = if (FareParser.extractFareText(node.subtreeText()) != null) 10_000 else 0
            val height = if (node.hasBounds) (node.boundsBottom - node.boundsTop) else 0
            subtreeFareHit + height
        }
    }

    private fun findAutocompleteSuggestion(nodes: List<UiNode>, dropoff: LocationPoint): UiNode? {
        val primaryTokens = tokenize(dropoff.name.substringAfter(" · ", dropoff.name))
        val secondaryTokens = tokenize(dropoff.address)
        val allTokens = (primaryTokens + secondaryTokens).distinct()
        if (allTokens.isEmpty()) return null

        val minMatchesRequired = if (allTokens.size >= 2) 2 else 1

        return nodes.asSequence()
            .filter { node ->
                if (!node.isClickable || node.isEditable) return@filter false
                val idLower = node.viewId?.lowercase().orEmpty()
                !idLower.contains("bottom_nav") &&
                    !idLower.contains("pickup") &&
                    !idLower.contains("discovery_widget") &&
                    !idLower.contains("favourite") &&
                    !idLower.contains("schedule") &&
                    !idLower.contains("got_it") &&
                    !idLower.contains("promo")
            }
            .mapNotNull { node ->
                val subtree = node.subtreeText().lowercase()
                if (subtree.length !in 4..320) return@mapNotNull null
                val primaryHits = primaryTokens.count { subtree.contains(it) }
                val totalHits = allTokens.count { subtree.contains(it) }
                if (primaryHits >= 1 || totalHits >= minMatchesRequired) {
                    Triple(node, primaryHits, totalHits)
                } else {
                    null
                }
            }
            .sortedWith(compareByDescending<Triple<UiNode, Int, Int>> { it.second }.thenByDescending { it.third })
            .firstOrNull()
            ?.first
    }

    private fun tokenize(text: String): List<String> {
        val ignored = setOf(
            "road", "india", "maharashtra", "karnataka", "delhi", "mumbai",
            "bengaluru", "bangalore", "near", "street", "pinned", "location",
            "drop", "pickup", "current", "home", "work", "other", "nagar",
            "complex", "colony", "sector", "phase", "east", "west", "north", "south"
        )
        return text.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 && it !in ignored }
            .distinct()
    }
}
