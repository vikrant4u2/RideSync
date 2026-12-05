package com.thinkingparts.ridesync.accessibility

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.thinkingparts.ridesync.model.AutomationPhase
import com.thinkingparts.ridesync.model.BookingRequest

/**
 * Android AccessibilityService that monitors Uber, Ola, and Rapido UI windows when
 * initiated by the user, extracts live fare/ETA quotes, and automates ride selection.
 */
class RideAccessibilityService : AccessibilityService() {

    private val engine = RideAutomationEngine()
    private val nodeRegistry = mutableMapOf<Int, AccessibilityNodeInfo>()
    private var activeRequest: BookingRequest? = null

    override fun onServiceConnected() {
        super.onServiceConnected()
        AutomationStateRepository.setServiceConnected(true)
        AutomationStateRepository.registerEngineHandler { request ->
            activeRequest = request
            if (request != null) {
                engine.start(request)
            } else {
                engine.cancel()
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val request = activeRequest ?: return
        if (!engine.hasActiveSession()) return

        val rootInfo = rootInActiveWindow ?: return
        val activePackage = event?.packageName?.toString() ?: rootInfo.packageName?.toString()

        recycleRegistry()
        var nextId = 1
        val snapshot = captureTree(rootInfo) { node ->
            val id = nextId++
            nodeRegistry[id] = node
            id
        }

        val command = engine.evaluateWindow(
            packageName = activePackage,
            root = snapshot
        )

        executeCommand(command, request)
    }

    override fun onInterrupt() {
        AutomationStateRepository.cancelAutomation("Accessibility service interrupted")
        recycleRegistry()
    }

    override fun onDestroy() {
        AutomationStateRepository.registerEngineHandler {}
        AutomationStateRepository.setServiceConnected(false)
        recycleRegistry()
        super.onDestroy()
    }

    private fun executeCommand(command: AutomationCommand, request: BookingRequest) {
        when (command) {
            is AutomationCommand.ClickNode -> {
                val target = findClickableAncestorOrSelf(nodeRegistry[command.nodeId])
                val clicked = target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) ?: false
                AutomationStateRepository.updatePhase(
                    phase = AutomationPhase.SELECTING_CATEGORY,
                    provider = request.provider,
                    message = if (clicked) command.reason else "Failed tap: ${command.reason}"
                )
            }

            is AutomationCommand.SetText -> {
                val target = nodeRegistry[command.nodeId]
                val args = Bundle().apply {
                    putCharSequence(
                        AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE,
                        command.text
                    )
                }
                target?.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
                val typed = target?.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args) ?: false
                AutomationStateRepository.updatePhase(
                    phase = AutomationPhase.ENTERING_DROPOFF,
                    provider = request.provider,
                    message = if (typed) command.reason else "Could not enter text into field"
                )
            }

            is AutomationCommand.ReportQuote -> {
                AutomationStateRepository.recordQuote(command.quote)
                AutomationStateRepository.updatePhase(
                    phase = AutomationPhase.SCANNING_FARES,
                    provider = request.provider,
                    message = "Found ${command.quote.fareText ?: "fare"} on ${request.provider.displayName}"
                )
            }

            is AutomationCommand.PauseForUserConfirmation -> {
                command.quote?.let { AutomationStateRepository.recordQuote(it) }
                activeRequest = null
                AutomationStateRepository.updatePhase(
                    phase = AutomationPhase.AWAITING_USER_CONFIRM,
                    provider = request.provider,
                    message = command.message
                )
            }

            is AutomationCommand.FinishSuccess -> {
                command.quote?.let { AutomationStateRepository.recordQuote(it) }
                activeRequest = null
                AutomationStateRepository.updatePhase(
                    phase = AutomationPhase.BOOKING_TRIGGERED,
                    provider = request.provider,
                    message = command.message
                )
            }

            is AutomationCommand.FinishFailure -> {
                activeRequest = null
                AutomationStateRepository.updatePhase(
                    phase = AutomationPhase.FAILED,
                    provider = request.provider,
                    message = command.reason
                )
            }

            is AutomationCommand.UpdateStatus -> {
                AutomationStateRepository.updatePhase(
                    phase = command.phase,
                    provider = request.provider,
                    message = command.message
                )
            }

            AutomationCommand.NoOp -> Unit
        }
    }

    private fun captureTree(
        info: AccessibilityNodeInfo,
        register: (AccessibilityNodeInfo) -> Int
    ): UiNode {
        val id = register(info)
        val children = buildList {
            for (i in 0 until info.childCount) {
                val child = info.getChild(i) ?: continue
                add(captureTree(child, register))
            }
        }
        return UiNode(
            nodeId = id,
            viewId = info.viewIdResourceName,
            text = info.text?.toString(),
            contentDescription = info.contentDescription?.toString(),
            className = info.className?.toString(),
            isClickable = info.isClickable,
            isEditable = info.isEditable,
            isVisible = info.isVisibleToUser,
            children = children
        )
    }

    private fun findClickableAncestorOrSelf(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        var current = node
        var depth = 0
        while (current != null && depth < 5) {
            if (current.isClickable) return current
            current = current.parent
            depth++
        }
        return node
    }

    private fun recycleRegistry() {
        nodeRegistry.clear()
    }
}
