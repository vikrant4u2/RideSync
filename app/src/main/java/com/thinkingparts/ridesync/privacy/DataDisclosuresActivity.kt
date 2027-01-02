package com.thinkingparts.ridesync.privacy

import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.updatePadding
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import com.thinkingparts.ridesync.R
import com.thinkingparts.ridesync.databinding.ActivityDataDisclosuresBinding
import com.thinkingparts.ridesync.telemetry.AppTelemetry
import com.thinkingparts.ridesync.telemetry.PrivacySettingsStorage
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Purpose-specific data disclosure, local consent audit, and retention management viewer.
 * Renders only implemented/active purposes as live collection items and marks unimplemented
 * purposes (such as Performance Monitoring) explicitly inactive.
 */
class DataDisclosuresActivity : AppCompatActivity() {

    private lateinit var binding: ActivityDataDisclosuresBinding
    private lateinit var privacyStorage: PrivacySettingsStorage
    private lateinit var consentStorage: ConsentRecordStorage

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityDataDisclosuresBinding.inflate(layoutInflater)
        setContentView(binding.root)

        privacyStorage = PrivacySettingsStorage(this)
        consentStorage = ConsentRecordStorage(this)
        consentStorage.syncFromPrivacyStateIfMissing(privacyStorage.loadState())

        applyInsets()
        setupControls()
        renderDisclosures()
    }

    override fun onResume() {
        super.onResume()
        AppTelemetry.trackScreenView("data_disclosures", "DataDisclosuresActivity")
    }

    private fun applyInsets() {
        val density = resources.displayMetrics.density
        val headerBaseTop = (10 * density).toInt()
        val contentBaseBottom = (24 * density).toInt()
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.layoutDisclosuresHeader.updatePadding(top = headerBaseTop + bars.top)
            binding.scrollDisclosures.updatePadding(bottom = contentBaseBottom + bars.bottom)
            windowInsets
        }
    }

    private fun setupControls() {
        binding.btnBackDisclosures.setOnClickListener { finish() }

        binding.btnWithdrawOptionalConsents.setOnClickListener {
            privacyStorage.setUsageAnalyticsEnabled(false)
            val crashUpdated = privacyStorage.setCrashDiagnosticsEnabled(false)
            AppTelemetry.applyPrivacyPreferences(crashUpdated)
            consentStorage.recordDecision(
                purposeId = ConsentPurposeId.USAGE_ANALYTICS,
                status = ConsentStatus.WITHDRAWN,
                source = ConsentSource.DATA_DISCLOSURES
            )
            consentStorage.recordDecision(
                purposeId = ConsentPurposeId.CRASH_DIAGNOSTICS,
                status = ConsentStatus.WITHDRAWN,
                source = ConsentSource.DATA_DISCLOSURES
            )
            Toast.makeText(this, getString(R.string.optional_consents_withdrawn_toast), Toast.LENGTH_SHORT).show()
            renderDisclosures()
        }

        binding.btnClearTransientDataCenter.setOnClickListener {
            val summary = RetentionCleanupManager.clearAllTransientAndCacheData(this)
            Toast.makeText(
                this,
                getString(
                    R.string.transient_data_cleared_format,
                    summary.clearedTransientLocations,
                    summary.deletedTempCacheFiles
                ),
                Toast.LENGTH_LONG
            ).show()
            renderDisclosures()
        }
    }

    private fun renderDisclosures() {
        val privacyState = privacyStorage.loadState()
        val activeDecisions = consentStorage.loadAllCurrentDecisions()
        val supersededCount = consentStorage.loadSupersededRecords().size

        binding.tvNoticeVersionBadge.text = getString(
            R.string.data_disclosures_notice_version_format,
            ConsentPurposeRegistry.NOTICE_VERSION
        )
        binding.tvSupersededAuditSummary.text = getString(
            R.string.consent_audit_summary_format,
            supersededCount,
            ConsentPurposeRegistry.SUPERSEDED_CONSENT_RETENTION_DAYS
        )

        binding.containerConsentPurposes.removeAllViews()
        ConsentPurposeRegistry.allPurposes.forEach { purpose ->
            val card = buildPurposeCard(
                purpose = purpose,
                auditRecord = activeDecisions[purpose.purposeId],
                usageAnalyticsEnabled = privacyState.usageAnalyticsEnabled,
                crashDiagnosticsEnabled = privacyState.crashDiagnosticsEnabled
            )
            binding.containerConsentPurposes.addView(card)
        }
    }

    private fun buildPurposeCard(
        purpose: ConsentPurpose,
        auditRecord: ConsentAuditRecord?,
        usageAnalyticsEnabled: Boolean,
        crashDiagnosticsEnabled: Boolean
    ): MaterialCardView {
        val density = resources.displayMetrics.density
        val pad = (14 * density).toInt()
        val bottomMargin = (12 * density).toInt()

        val card = MaterialCardView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply {
                this.bottomMargin = bottomMargin
            }
            setCardBackgroundColor(getColor(R.color.brand_card))
            radius = 12 * density
            cardElevation = 1 * density
            strokeColor = getColor(R.color.brand_outline)
            strokeWidth = (1 * density).toInt()
        }

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
        }

        val statusBadge = when {
            !purpose.isActive -> getString(R.string.purpose_badge_inactive)
            purpose.isOptional -> getString(R.string.purpose_badge_optional)
            else -> getString(R.string.purpose_badge_core)
        }
        val titleTv = TextView(this).apply {
            text = "${purpose.title} · $statusBadge"
            setTextColor(getColor(R.color.text_primary))
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
        }
        container.addView(titleTv)

        val descTv = TextView(this).apply {
            text = purpose.description
            setTextColor(getColor(R.color.text_secondary))
            textSize = 12f
            setPadding(0, (4 * density).toInt(), 0, (6 * density).toInt())
        }
        container.addView(descTv)

        if (purpose.isActive &&
            (purpose.purposeId == ConsentPurposeId.USAGE_ANALYTICS ||
                purpose.purposeId == ConsentPurposeId.CRASH_DIAGNOSTICS)
        ) {
            val isAnalytics = purpose.purposeId == ConsentPurposeId.USAGE_ANALYTICS
            val toggle = MaterialSwitch(this).apply {
                text = if (isAnalytics) {
                    getString(R.string.privacy_usage_analytics_label)
                } else {
                    getString(R.string.privacy_crash_diagnostics_label)
                }
                isChecked = if (isAnalytics) usageAnalyticsEnabled else crashDiagnosticsEnabled
                setTextColor(getColor(R.color.text_primary))
                textSize = 13f
                setOnCheckedChangeListener { _, checked ->
                    val updated = if (isAnalytics) {
                        privacyStorage.setUsageAnalyticsEnabled(checked)
                    } else {
                        privacyStorage.setCrashDiagnosticsEnabled(checked)
                    }
                    AppTelemetry.applyPrivacyPreferences(updated)
                    consentStorage.recordDecision(
                        purposeId = purpose.purposeId,
                        status = if (checked) ConsentStatus.GRANTED else ConsentStatus.WITHDRAWN,
                        source = ConsentSource.DATA_DISCLOSURES
                    )
                    renderDisclosures()
                }
            }
            container.addView(toggle)
        }

        if (auditRecord != null) {
            val dateText = formatTimestamp(auditRecord.decisionTimestampMillis)
            addLabeledLine(
                container,
                getString(R.string.disclosure_recorded_consent),
                "${auditRecord.status.name} · v${auditRecord.noticeVersion} · ${auditRecord.consentSource.name} · $dateText"
            )
        }

        addLabeledLine(
            container,
            getString(R.string.disclosure_processing_reason),
            purpose.processingReason
        )
        addLabeledLine(
            container,
            getString(R.string.disclosure_storage_location),
            purpose.storageLocation
        )
        addLabeledLine(
            container,
            getString(R.string.disclosure_recipients),
            if (purpose.dataRecipients.isEmpty()) "None" else purpose.dataRecipients.joinToString("; ")
        )
        addLabeledLine(
            container,
            getString(R.string.disclosure_retention_local),
            purpose.retentionPolicy.localRetention
        )
        addLabeledLine(
            container,
            getString(R.string.disclosure_retention_third_party),
            "${purpose.retentionPolicy.thirdPartyRetention} [${purpose.retentionPolicy.controlType.name}]"
        )
        addLabeledLine(
            container,
            getString(R.string.disclosure_deletion_mechanism),
            purpose.deletionMechanism
        )
        addLabeledLine(
            container,
            getString(R.string.disclosure_consequences),
            purpose.consequencesOfDeclining
        )

        val dpHeader = TextView(this).apply {
            text = getString(R.string.disclosure_data_points_header, purpose.dataPoints.size)
            setTextColor(getColor(R.color.text_primary))
            textSize = 12f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, (6 * density).toInt(), 0, (2 * density).toInt())
        }
        container.addView(dpHeader)

        purpose.dataPoints.forEach { dp ->
            val pointTv = TextView(this).apply {
                text = "• ${dp.dataPointName}: ${dp.description}\n  Source: ${dp.collectionSource}\n  Reason: ${dp.processingReason}\n  Storage: ${dp.storageLocation}\n  Retention: ${dp.retentionPeriod}"
                setTextColor(getColor(R.color.text_secondary))
                textSize = 11f
                setPadding(0, (2 * density).toInt(), 0, (4 * density).toInt())
            }
            container.addView(pointTv)
        }

        if (purpose.providerTransfers.isNotEmpty()) {
            val transferHeader = TextView(this).apply {
                text = getString(R.string.disclosure_provider_transfers_header)
                setTextColor(getColor(R.color.text_primary))
                textSize = 12f
                setTypeface(null, Typeface.BOLD)
                setPadding(0, (6 * density).toInt(), 0, (2 * density).toInt())
            }
            container.addView(transferHeader)
            purpose.providerTransfers.forEach { transfer ->
                val trTv = TextView(this).apply {
                    text = "• ${transfer.providerName}: ${transfer.transferredFields} (${transfer.transportMechanism})"
                    setTextColor(getColor(R.color.text_secondary))
                    textSize = 11f
                    setPadding(0, (2 * density).toInt(), 0, (3 * density).toInt())
                }
                container.addView(trTv)
            }
        }

        card.addView(container)
        return card
    }

    private fun addLabeledLine(parent: LinearLayout, label: String, value: String) {
        val density = resources.displayMetrics.density
        val tv = TextView(this).apply {
            text = "$label: $value"
            setTextColor(getColor(R.color.text_secondary))
            textSize = 11.5f
            setPadding(0, (2 * density).toInt(), 0, (2 * density).toInt())
        }
        parent.addView(tv)
    }

    private fun formatTimestamp(millis: Long): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(millis))
}
