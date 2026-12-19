package com.thinkingparts.ridesync.accessibility

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.InputMethod
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import androidx.annotation.RequiresApi
import com.thinkingparts.ridesync.model.AutomationPhase
import com.thinkingparts.ridesync.model.BookingRequest

/**
 * Android AccessibilityService that monitors Uber, Ola, and Rapido UI windows when
 * initiated by the user, extracts live fare/ETA quotes, and automates ride selection.
 */
class RideAccessibilityService : AccessibilityService() {

    private val engine = RideAutomationEngine()
    private val nodeRegistry = mutableMapOf<Int, AccessibilityNodeInfo>()
    private val snapshotRegistry = mutableMapOf<Int, UiNode>()
    private var activeRequest: BookingRequest? = null
    private var activeInputMethod: InputMethod? = null
    private var gestureInFlight = false
    private var gestureStartedAtMillis = 0L
    private val mainHandler = Handler(Looper.getMainLooper())
    private val recheckRunnable = Runnable { evaluateActiveWindow(null) }

    override fun onServiceConnected() {
        super.onServiceConnected()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            serviceInfo = serviceInfo?.apply {
                flags = flags or AccessibilityServiceInfo.FLAG_INPUT_METHOD_EDITOR
            }
        }
        AutomationStateRepository.setServiceConnected(true)
        AutomationStateRepository.registerEngineHandler { request ->
            Log.d("RideAccessibility", "registerEngineHandler req=${request?.provider} cats=${request?.targetCategories}")
            mainHandler.removeCallbacks(recheckRunnable)
            gestureInFlight = false
            activeRequest = request
            if (request != null) {
                engine.start(request)
            } else {
                engine.cancel()
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    override fun onCreateInputMethod(): InputMethod {
        return object : InputMethod(this) {
            override fun onStartInput(attribute: EditorInfo, restarting: Boolean) {
                super.onStartInput(attribute, restarting)
                Log.d(
                    "RideAccessibility",
                    "IME onStartInput pkg=${attribute.packageName} fieldId=${attribute.fieldId}"
                )
            }
        }.also { activeInputMethod = it }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        evaluateActiveWindow(event?.packageName?.toString())
    }

    private fun evaluateActiveWindow(eventPackage: String?) {
        val request = activeRequest ?: return
        if (!engine.hasActiveSession()) return
        if (gestureInFlight && System.currentTimeMillis() - gestureStartedAtMillis < 2_500L) {
            scheduleRecheck(600L)
            return
        }
        gestureInFlight = false

        val rootInfo = rootInActiveWindow
        if (rootInfo == null) {
            scheduleRecheck(950L)
            return
        }
        val activePackage = eventPackage ?: rootInfo.packageName?.toString()

        recycleRegistry()
        var nextId = 1
        val snapshot = captureTree(rootInfo) { node ->
            val id = nextId++
            nodeRegistry[id] = node
            id
        }

        val command = engine.evaluateWindow(
            packageName = activePackage,
            root = snapshot,
            timeoutMillis = request.timeoutMillis
        )
        if (command !is AutomationCommand.NoOp && command !is AutomationCommand.UpdateStatus) {
            Log.d("RideAccessibility", "pkg=$activePackage cmd=${command::class.simpleName}")
        }

        mainHandler.removeCallbacks(recheckRunnable)
        executeCommand(command, request)
        if (activeRequest != null && engine.hasActiveSession()) {
            scheduleRecheck(950L)
        }
    }

    private fun scheduleRecheck(delayMillis: Long) {
        if (activeRequest == null || !engine.hasActiveSession()) return
        mainHandler.removeCallbacks(recheckRunnable)
        mainHandler.postDelayed(recheckRunnable, delayMillis)
    }

    override fun onInterrupt() {
        mainHandler.removeCallbacks(recheckRunnable)
        AutomationStateRepository.cancelAutomation("Accessibility service interrupted")
        recycleRegistry()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(recheckRunnable)
        AutomationStateRepository.registerEngineHandler {}
        AutomationStateRepository.setServiceConnected(false)
        recycleRegistry()
        super.onDestroy()
    }

    private fun executeCommand(command: AutomationCommand, request: BookingRequest) {
        when (command) {
            is AutomationCommand.ClickNode -> {
                val rawNode = nodeRegistry[command.nodeId]
                val snapshot = snapshotRegistry[command.nodeId]
                val target = findClickableAncestorOrSelf(rawNode)
                val clickedByAction = if (target?.isClickable == true) {
                    target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                } else {
                    false
                }
                Log.d("RideAccessibility", "ClickNode(${command.reason}) action=$clickedByAction bounds=${snapshot?.centerX},${snapshot?.centerY}")
                if (clickedByAction) {
                    engine.reportCommandOutcome(command, true)
                    AutomationStateRepository.updatePhase(
                        phase = AutomationPhase.SELECTING_CATEGORY,
                        provider = request.provider,
                        message = command.reason
                    )
                    return
                }

                val tappedByGesture = dispatchTapGesture(snapshot) { gestureSucceeded ->
                    Log.d("RideAccessibility", "ClickNode gesture=${gestureSucceeded} at ${snapshot?.centerX},${snapshot?.centerY}")
                    engine.reportCommandOutcome(command, gestureSucceeded)
                    AutomationStateRepository.updatePhase(
                        phase = AutomationPhase.SELECTING_CATEGORY,
                        provider = request.provider,
                        message = if (gestureSucceeded) command.reason else "Failed tap: ${command.reason}"
                    )
                }
                if (!tappedByGesture) {
                    engine.reportCommandOutcome(command, false)
                    AutomationStateRepository.updatePhase(
                        phase = AutomationPhase.SELECTING_CATEGORY,
                        provider = request.provider,
                        message = "Failed tap: ${command.reason}"
                    )
                }
            }

            is AutomationCommand.ScrollForward -> {
                val rawNode = nodeRegistry[command.nodeId]
                val snapshot = snapshotRegistry[command.nodeId]
                val scrolledByAction = if (rawNode?.isScrollable == true) {
                    rawNode.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                } else {
                    false
                }
                Log.d("RideAccessibility", "ScrollForward(${command.reason}) action=$scrolledByAction")
                if (scrolledByAction) {
                    engine.reportCommandOutcome(command, true)
                    AutomationStateRepository.updatePhase(
                        phase = AutomationPhase.SCANNING_FARES,
                        provider = request.provider,
                        message = command.reason
                    )
                    return
                }

                val swiped = dispatchSwipeUpGesture(snapshot) { gestureSucceeded ->
                    Log.d("RideAccessibility", "ScrollForward swipe=$gestureSucceeded")
                    engine.reportCommandOutcome(command, gestureSucceeded)
                    AutomationStateRepository.updatePhase(
                        phase = AutomationPhase.SCANNING_FARES,
                        provider = request.provider,
                        message = command.reason
                    )
                }
                if (!swiped) {
                    engine.reportCommandOutcome(command, false)
                }
            }

            is AutomationCommand.SetText -> {
                val target = nodeRegistry[command.nodeId]
                val snapshot = snapshotRegistry[command.nodeId]
                if (trySetOrPasteText(target, command.text)) {
                    Log.d("RideAccessibility", "SetText succeeded directly on nodeId=${command.nodeId}")
                    engine.reportCommandOutcome(command, true)
                    AutomationStateRepository.updatePhase(
                        phase = AutomationPhase.ENTERING_DROPOFF,
                        provider = request.provider,
                        message = command.reason
                    )
                    return
                }

                Log.d("RideAccessibility", "SetText direct failed (editable=${snapshot?.isEditable}, setText=${snapshot?.supportsSetText}), tapping (${snapshot?.centerX},${snapshot?.centerY})")
                // Compose drop fields (like Rapido) sometimes need a coordinate tap before FOCUS_INPUT/IME accepts text.
                val tappedForFocus = dispatchTapGesture(snapshot) { gestureSucceeded ->
                    val enteredAfterTap = gestureSucceeded &&
                        (tryCommitViaInputMethod(command.text) || tryPasteIntoFocusedInput(command.text))
                    Log.d("RideAccessibility", "SetText after tap gesture=$gestureSucceeded entered=$enteredAfterTap")
                    engine.reportCommandOutcome(command, enteredAfterTap)
                    AutomationStateRepository.updatePhase(
                        phase = AutomationPhase.ENTERING_DROPOFF,
                        provider = request.provider,
                        message = if (enteredAfterTap) command.reason else "Focusing input field for ${request.dropoff.name}"
                    )
                }
                if (!tappedForFocus) {
                    engine.reportCommandOutcome(command, false)
                    AutomationStateRepository.updatePhase(
                        phase = AutomationPhase.ENTERING_DROPOFF,
                        provider = request.provider,
                        message = "Could not enter text into field"
                    )
                }
            }

            is AutomationCommand.ReportQuote -> {
                AutomationStateRepository.recordQuotes(command.quotes)
                AutomationStateRepository.updatePhase(
                    phase = AutomationPhase.SCANNING_FARES,
                    provider = request.provider,
                    message = "Found ${command.quote.fareText ?: "fare"} on ${request.provider.displayName}"
                )
            }

            is AutomationCommand.PauseForUserConfirmation -> {
                Log.d("RideAccessibility", "PauseForUserConfirmation quotes=${command.quotes.map { "${it.category}:${it.fareText}" }}")
                AutomationStateRepository.recordQuotes(command.quotes)
                activeRequest = null
                AutomationStateRepository.updatePhase(
                    phase = AutomationPhase.AWAITING_USER_CONFIRM,
                    provider = request.provider,
                    message = command.message
                )
            }

            is AutomationCommand.FinishSuccess -> {
                AutomationStateRepository.recordQuotes(command.quotes)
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
        val rect = Rect()
        info.getBoundsInScreen(rect)
        val supportsSetText = info.actionList.any { it.id == AccessibilityNodeInfo.ACTION_SET_TEXT }
        val node = UiNode(
            nodeId = id,
            viewId = info.viewIdResourceName,
            text = info.text?.toString(),
            contentDescription = info.contentDescription?.toString(),
            hintText = info.hintText?.toString(),
            className = info.className?.toString(),
            isClickable = info.isClickable,
            isEditable = info.isEditable,
            isFocused = info.isFocused,
            supportsSetText = supportsSetText,
            isScrollable = info.isScrollable,
            isVisible = info.isVisibleToUser,
            boundsLeft = rect.left,
            boundsTop = rect.top,
            boundsRight = rect.right,
            boundsBottom = rect.bottom,
            children = children
        )
        snapshotRegistry[id] = node
        return node
    }

    private fun trySetOrPasteText(target: AccessibilityNodeInfo?, text: String): Boolean {
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        if (target != null) {
            target.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            if (target.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
                return true
            }
        }
        val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        if (focused != null && focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) {
            return true
        }
        if (tryCommitViaInputMethod(text)) {
            return true
        }
        return tryPasteOnNodes(text, focused, target)
    }

    private fun tryCommitViaInputMethod(text: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        val ime = inputMethod ?: activeInputMethod ?: return false
        val ic = ime.currentInputConnection ?: return false
        val started = ime.currentInputStarted
        Log.d("RideAccessibility", "tryCommitViaInputMethod started=$started")
        if (!started) return false
        val surrounding = ic.getSurroundingText(1000, 1000, 0)
        if (surrounding != null && surrounding.selectionStart == surrounding.selectionEnd && surrounding.text.isNotEmpty()) {
            ic.deleteSurroundingText(1000, 1000)
        }
        ic.commitText(text, 1, null)
        return true
    }

    private fun tryPasteIntoFocusedInput(text: String): Boolean {
        val focused = rootInActiveWindow?.findFocus(AccessibilityNodeInfo.FOCUS_INPUT)
        return tryPasteOnNodes(text, focused, null)
    }

    private fun tryPasteOnNodes(text: String, vararg candidates: AccessibilityNodeInfo?): Boolean {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return false
        clipboard.setPrimaryClip(ClipData.newPlainText("RideSync Destination", text))
        for (candidate in candidates) {
            if (candidate == null) continue
            candidate.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            if (candidate.performAction(AccessibilityNodeInfo.ACTION_PASTE)) {
                return true
            }
        }
        return false
    }

    private fun dispatchTapGesture(node: UiNode?, onResult: (Boolean) -> Unit): Boolean {
        if (gestureInFlight && System.currentTimeMillis() - gestureStartedAtMillis < 2_500L) {
            return false
        }
        if (node == null || !node.hasBounds) return false
        val x = node.centerX.toFloat()
        val y = node.centerY.toFloat()
        if (x <= 0f || y <= 0f) return false

        val path = Path().apply { moveTo(x, y) }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 45L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        gestureInFlight = true
        gestureStartedAtMillis = System.currentTimeMillis()
        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    gestureInFlight = false
                    onResult(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    gestureInFlight = false
                    onResult(false)
                }
            },
            null
        )
        if (!dispatched) {
            gestureInFlight = false
        }
        return dispatched
    }

    private fun dispatchSwipeUpGesture(node: UiNode?, onResult: (Boolean) -> Unit): Boolean {
        if (gestureInFlight && System.currentTimeMillis() - gestureStartedAtMillis < 2_500L) {
            return false
        }
        val target = node ?: return false
        val startX = if (target.hasBounds) target.centerX.toFloat() else 540f
        val startY = if (target.hasBounds) (target.boundsBottom - (target.boundsBottom - target.boundsTop) * 0.14f) else 1700f
        val endY = if (target.hasBounds) (target.boundsTop + (target.boundsBottom - target.boundsTop) * 0.14f).coerceAtLeast(250f) else 700f
        if (startY <= endY) return false

        val path = Path().apply {
            moveTo(startX, startY)
            lineTo(startX, endY)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, 320L)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        gestureInFlight = true
        gestureStartedAtMillis = System.currentTimeMillis()
        val dispatched = dispatchGesture(
            gesture,
            object : GestureResultCallback() {
                override fun onCompleted(gestureDescription: GestureDescription?) {
                    gestureInFlight = false
                    onResult(true)
                }

                override fun onCancelled(gestureDescription: GestureDescription?) {
                    gestureInFlight = false
                    onResult(false)
                }
            },
            null
        )
        if (!dispatched) {
            gestureInFlight = false
        }
        return dispatched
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
        snapshotRegistry.clear()
    }
}
