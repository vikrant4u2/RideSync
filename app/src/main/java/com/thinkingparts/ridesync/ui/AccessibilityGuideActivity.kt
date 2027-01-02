package com.thinkingparts.ridesync.ui

import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.thinkingparts.ridesync.R
import com.thinkingparts.ridesync.databinding.ActivityAccessibilityGuideBinding
import com.thinkingparts.ridesync.privacy.ConsentPurposeId
import com.thinkingparts.ridesync.privacy.ConsentRecordStorage
import com.thinkingparts.ridesync.privacy.ConsentSource
import com.thinkingparts.ridesync.telemetry.AppTelemetry
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Interactive Accessibility setup FTU that guides users to enable RideSync Ride Automation
 * and stays visible as a Picture-in-Picture floating checklist over Android Accessibility Settings.
 */
class AccessibilityGuideActivity : AppCompatActivity() {

    private lateinit var binding: ActivityAccessibilityGuideBinding
    private var monitorJob: Job? = null
    private var hasOpenedSettings = false
    private var completedReturnScheduled = false
    private var lastRenderedPipStep = -1

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityAccessibilityGuideBinding.inflate(layoutInflater)
        setContentView(binding.root)

        applyInsets()
        setupControls()
        updatePipLayout(isInPictureInPictureMode)
    }

    override fun onStart() {
        super.onStart()
        startMonitoringAccessibilityStatus()
    }

    override fun onStop() {
        super.onStop()
        monitorJob?.cancel()
        monitorJob = null
    }

    override fun onResume() {
        super.onResume()
        AppTelemetry.trackScreenView("accessibility_guide", "AccessibilityGuideActivity")
        if (MainViewModel.isAccessibilityServiceEnabled(this) && !isInPictureInPictureMode) {
            AppTelemetry.trackPermissionGranted("accessibility")
            returnToRideSync()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        updatePipLayout(isInPictureInPictureMode)
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!hasOpenedSettings && !MainViewModel.isAccessibilityServiceEnabled(this)) {
            tryEnterPipGuide()
        }
    }

    private fun setupControls() {
        binding.btnDeclineGuide.setOnClickListener {
            ConsentRecordStorage(this).recordDecision(
                purposeId = ConsentPurposeId.RIDE_PROVIDER_INTEGRATION,
                status = com.thinkingparts.ridesync.privacy.ConsentStatus.DECLINED,
                source = ConsentSource.ONBOARDING
            )
            setResult(RESULT_CANCELED)
            finish()
        }

        binding.btnOpenAccessibilitySettings.setOnClickListener {
            ConsentRecordStorage(this).recordDecision(
                purposeId = ConsentPurposeId.RIDE_PROVIDER_INTEGRATION,
                status = com.thinkingparts.ridesync.privacy.ConsentStatus.GRANTED,
                source = ConsentSource.ONBOARDING
            )
            openSettingsWithPipGuide()
        }
    }

    private fun applyInsets() {
        val density = resources.displayMetrics.density
        val padH = (20 * density).toInt()
        val padTop = (20 * density).toInt()
        val padBottom = (24 * density).toInt()

        ViewCompat.setOnApplyWindowInsetsListener(binding.fullGuideInner) { view, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.updatePadding(
                left = padH,
                top = padTop + bars.top,
                right = padH,
                bottom = padBottom + bars.bottom
            )
            windowInsets
        }
    }

    private fun openSettingsWithPipGuide() {
        hasOpenedSettings = true
        binding.tvGuideSubtitle.text = getString(R.string.accessibility_ftu_waiting_hint)

        val settingsIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(settingsIntent)

        if (!tryEnterPipGuide()) {
            Toast.makeText(
                this,
                getString(R.string.accessibility_ftu_pip_fallback_toast),
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun tryEnterPipGuide(): Boolean {
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
            return false
        }
        val params = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(4, 3))
            .build()
        return runCatching { enterPictureInPictureMode(params) }.getOrDefault(false)
    }

    private fun updatePipLayout(inPip: Boolean) {
        binding.fullGuideContainer.visibility = if (inPip) View.GONE else View.VISIBLE
        binding.pipGuideContainer.visibility = if (inPip) View.VISIBLE else View.GONE
        if (inPip && !completedReturnScheduled) {
            lastRenderedPipStep = 0
            renderActivePipStep(0)
        }
    }

    private fun startMonitoringAccessibilityStatus() {
        monitorJob?.cancel()
        monitorJob = lifecycleScope.launch {
            var tick = 0
            while (isActive) {
                val enabled = MainViewModel.isAccessibilityServiceEnabled(this@AccessibilityGuideActivity)
                if (enabled) {
                    showEnabledConfirmation()
                    if (!completedReturnScheduled) {
                        completedReturnScheduled = true
                        delay(700L)
                        returnToRideSync()
                    }
                    break
                } else if (isInPictureInPictureMode) {
                    val step = (tick / 4) % 3
                    if (step != lastRenderedPipStep) {
                        lastRenderedPipStep = step
                        renderActivePipStep(step)
                    }
                }
                tick++
                delay(500L)
            }
        }
    }

    private fun renderActivePipStep(activeIndex: Int) {
        val rows = listOf(
            Triple(binding.pipStep1Row, binding.pipStep1Badge, binding.pipStep1Text),
            Triple(binding.pipStep2Row, binding.pipStep2Badge, binding.pipStep2Text),
            Triple(binding.pipStep3Row, binding.pipStep3Badge, binding.pipStep3Text)
        )
        val density = resources.displayMetrics.density
        rows.forEachIndexed { index, (row, badge, label) ->
            val isActive = index == activeIndex
            applyPipStepRowStyle(row, badge, label, isActive, density)
        }
    }

    private fun applyPipStepRowStyle(
        row: LinearLayout,
        badge: TextView,
        label: TextView,
        isActive: Boolean,
        density: Float
    ) {
        row.background = GradientDrawable().apply {
            cornerRadius = 10f * density
            if (isActive) {
                setColor(getColor(R.color.pill_label_bg))
                setStroke((1.5f * density).toInt(), getColor(R.color.brand_primary))
            } else {
                setColor(Color.TRANSPARENT)
            }
        }
        badge.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(
                getColor(if (isActive) R.color.brand_primary else R.color.text_secondary)
            )
        }
        label.setTextColor(
            getColor(if (isActive) R.color.brand_primary else R.color.text_primary)
        )
    }

    private fun showEnabledConfirmation() {
        binding.pipHeaderContainer.setBackgroundColor(getColor(R.color.ola_brand))
        binding.tvPipHeader.text = getString(R.string.accessibility_pip_enabled_header)

        val rows = listOf(
            Triple(binding.pipStep1Row, binding.pipStep1Badge, binding.pipStep1Text),
            Triple(binding.pipStep2Row, binding.pipStep2Badge, binding.pipStep2Text),
            Triple(binding.pipStep3Row, binding.pipStep3Badge, binding.pipStep3Text)
        )
        val density = resources.displayMetrics.density
        rows.forEach { (row, badge, label) ->
            row.background = GradientDrawable().apply {
                cornerRadius = 10f * density
                setColor(getColor(R.color.status_success_bg))
            }
            badge.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(getColor(R.color.ola_brand))
            }
            badge.text = "✓"
            label.setTextColor(getColor(R.color.status_success_fg))
        }
    }

    private fun returnToRideSync() {
        val mainIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
            putExtra(EXTRA_ACCESSIBILITY_ENABLED_RESULT, true)
        }
        startActivity(mainIntent)
        setResult(RESULT_OK)
        finish()
    }

    companion object {
        const val EXTRA_ACCESSIBILITY_ENABLED_RESULT = "extra_accessibility_enabled_result"
    }
}
