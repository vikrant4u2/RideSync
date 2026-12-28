package com.thinkingparts.ridesync.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import com.thinkingparts.ridesync.R
import com.thinkingparts.ridesync.databinding.ViewSpotlightTourBinding

/**
 * Lightweight contextual spotlight & tooltip overlay highlighting target views without blocking
 * direct interaction with the highlighted control.
 */
class SpotlightTourOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    private val cardBinding = ViewSpotlightTourBinding.inflate(LayoutInflater.from(context), this, false)
    private val highlightRect = RectF()
    private val holePath = Path()
    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(165, 11, 17, 32)
        style = Paint.Style.FILL
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = context.getColor(R.color.brand_primary)
        style = Paint.Style.STROKE
        strokeWidth = dp(2).toFloat()
    }

    private var hasTargetRect = false
    private var topSafeInsetPx = 0
    private var bottomSafeInsetPx = 0

    init {
        setWillNotDraw(false)
        visibility = View.GONE
        addView(cardBinding.root)
    }

    fun setSafeInsets(topPx: Int, bottomPx: Int) {
        topSafeInsetPx = topPx
        bottomSafeInsetPx = bottomPx
    }

    fun showStep(
        targetView: View,
        title: String,
        description: String,
        stepIndex: Int,
        totalSteps: Int,
        isLastStep: Boolean,
        onNext: () -> Unit,
        onSkip: () -> Unit
    ) {
        cardBinding.tvTourTitle.text = title
        cardBinding.tvTourDescription.text = description
        cardBinding.tvTourProgress.text = context.getString(R.string.tour_step_counter, stepIndex + 1, totalSteps)
        cardBinding.btnTourNext.text = context.getString(if (isLastStep) R.string.tour_done else R.string.tour_next)
        cardBinding.btnTourNext.setOnClickListener { onNext() }
        cardBinding.btnTourSkip.setOnClickListener { onSkip() }

        visibility = View.VISIBLE
        post {
            if (visibility != View.VISIBLE) return@post
            computeHighlightRect(targetView)
            positionTooltipCard()
            invalidate()
            cardBinding.cardTourTooltip.announceForAccessibility("$title. $description")
        }
    }

    fun dismiss() {
        visibility = View.GONE
        hasTargetRect = false
    }

    private fun computeHighlightRect(targetView: View) {
        val overlayLoc = IntArray(2)
        val targetLoc = IntArray(2)
        getLocationInWindow(overlayLoc)
        targetView.getLocationInWindow(targetLoc)

        val pad = dp(6).toFloat()
        val left = (targetLoc[0] - overlayLoc[0]).toFloat() - pad
        val top = (targetLoc[1] - overlayLoc[1]).toFloat() - pad
        val right = left + targetView.width.toFloat() + pad * 2f
        val bottom = top + targetView.height.toFloat() + pad * 2f

        highlightRect.set(
            left.coerceAtLeast(dp(4).toFloat()),
            top.coerceAtLeast(dp(4).toFloat()),
            right.coerceAtMost((width - dp(4)).toFloat()),
            bottom.coerceAtMost((height - dp(4)).toFloat())
        )
        hasTargetRect = highlightRect.width() > 0f && highlightRect.height() > 0f
    }

    private fun positionTooltipCard() {
        val card = cardBinding.root
        val cardHeight = card.height.takeIf { it > 0 } ?: dp(170)
        val gap = dp(12)
        val availableBelow = (height - bottomSafeInsetPx - dp(12)) - (highlightRect.bottom + gap)
        val targetY = if (availableBelow >= cardHeight || highlightRect.top < height * 0.4f) {
            (highlightRect.bottom + gap).coerceAtMost((height - bottomSafeInsetPx - cardHeight - dp(12)).toFloat())
        } else {
            (highlightRect.top - gap - cardHeight).coerceAtLeast((topSafeInsetPx + dp(12)).toFloat())
        }
        card.translationY = targetY.coerceAtLeast((topSafeInsetPx + dp(8)).toFloat())
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!hasTargetRect) {
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)
            return
        }
        val radius = dp(12).toFloat()
        holePath.reset()
        holePath.addRoundRect(highlightRect, radius, radius, Path.Direction.CW)

        canvas.save()
        canvas.clipOutPath(holePath)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)
        canvas.restore()

        canvas.drawRoundRect(highlightRect, radius, radius, ringPaint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (visibility != View.VISIBLE) return false
        // Allow direct interaction with the spotlighted control while keeping outer scrim calm.
        if (hasTargetRect && highlightRect.contains(event.x, event.y)) {
            return false
        }
        return true
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
