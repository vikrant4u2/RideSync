package com.thinkingparts.ridesync.privacy

import android.content.Context
import com.thinkingparts.ridesync.telemetry.TelemetryPrivacyState

/**
 * Pure-Kotlin codec & 12-month retention pruning policy for local Consent Management audit records.
 */
object ConsentLedgerCodec {

    private const val FIELD_SEP = "\t"
    private const val RECORD_SEP = "\n"

    fun encodeRecord(record: ConsentAuditRecord): String = listOf(
        record.purposeId.name,
        record.status.name,
        record.decisionTimestampMillis.toString(),
        record.noticeVersion.replace(FIELD_SEP, " ").replace(RECORD_SEP, " "),
        record.consentSource.name
    ).joinToString(FIELD_SEP)

    fun decodeRecord(raw: String?): ConsentAuditRecord? {
        if (raw.isNullOrBlank()) return null
        val parts = raw.split(FIELD_SEP)
        if (parts.size != 5) return null
        val purposeId = ConsentPurposeId.entries.firstOrNull { it.name == parts[0] } ?: return null
        val status = ConsentStatus.entries.firstOrNull { it.name == parts[1] } ?: return null
        val ts = parts[2].toLongOrNull() ?: return null
        val version = parts[3].trim().ifBlank { ConsentPurposeRegistry.NOTICE_VERSION }
        val source = ConsentSource.entries.firstOrNull { it.name == parts[4] } ?: return null
        return ConsentAuditRecord(
            purposeId = purposeId,
            status = status,
            decisionTimestampMillis = ts,
            noticeVersion = version,
            consentSource = source
        )
    }

    fun encodeList(records: List<ConsentAuditRecord>): String =
        records.joinToString(RECORD_SEP) { encodeRecord(it) }

    fun decodeList(raw: String?): List<ConsentAuditRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(RECORD_SEP).mapNotNull { decodeRecord(it) }
    }

    /**
     * Retains superseded consent records only within the 12-month (365-day) local audit window.
     */
    fun pruneExpiredSuperseded(
        supersededRecords: List<ConsentAuditRecord>,
        nowMillis: Long,
        retentionMillis: Long = ConsentPurposeRegistry.SUPERSEDED_CONSENT_RETENTION_MILLIS
    ): List<ConsentAuditRecord> {
        val cutoffMillis = nowMillis - retentionMillis
        return supersededRecords
            .filter { it.decisionTimestampMillis >= cutoffMillis }
            .sortedByDescending { it.decisionTimestampMillis }
            .take(MAX_SUPERSEDED_RECORDS)
    }

    const val MAX_SUPERSEDED_RECORDS = 100
}

/**
 * Local-only verifiable consent ledger storing current active choices while installed
 * and automatically expiring superseded records after 12 months.
 */
class ConsentRecordStorage(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    @Synchronized
    fun recordDecision(
        purposeId: ConsentPurposeId,
        status: ConsentStatus,
        source: ConsentSource,
        noticeVersion: String = ConsentPurposeRegistry.NOTICE_VERSION,
        nowMillis: Long = System.currentTimeMillis()
    ): ConsentAuditRecord {
        val existingCurrent = getCurrentDecision(purposeId)
        val updatedSuperseded = ConsentLedgerCodec.decodeList(prefs.getString(KEY_SUPERSEDED_HISTORY, null))
            .toMutableList()
        if (existingCurrent != null &&
            (existingCurrent.status != status || existingCurrent.noticeVersion != noticeVersion)
        ) {
            updatedSuperseded.add(0, existingCurrent)
        }
        val prunedSuperseded = ConsentLedgerCodec.pruneExpiredSuperseded(updatedSuperseded, nowMillis)

        val newRecord = ConsentAuditRecord(
            purposeId = purposeId,
            status = status,
            decisionTimestampMillis = nowMillis,
            noticeVersion = noticeVersion,
            consentSource = source
        )
        prefs.edit()
            .putString(currentKey(purposeId), ConsentLedgerCodec.encodeRecord(newRecord))
            .putString(KEY_SUPERSEDED_HISTORY, ConsentLedgerCodec.encodeList(prunedSuperseded))
            .apply()
        return newRecord
    }

    @Synchronized
    fun syncFromPrivacyStateIfMissing(
        privacy: TelemetryPrivacyState,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (getCurrentDecision(ConsentPurposeId.USAGE_ANALYTICS) == null) {
            recordDecision(
                purposeId = ConsentPurposeId.USAGE_ANALYTICS,
                status = if (privacy.usageAnalyticsEnabled) ConsentStatus.GRANTED else ConsentStatus.DECLINED,
                source = ConsentSource.SYSTEM_DEFAULT,
                nowMillis = nowMillis
            )
        }
        if (getCurrentDecision(ConsentPurposeId.CRASH_DIAGNOSTICS) == null) {
            recordDecision(
                purposeId = ConsentPurposeId.CRASH_DIAGNOSTICS,
                status = if (privacy.crashDiagnosticsEnabled) ConsentStatus.GRANTED else ConsentStatus.DECLINED,
                source = ConsentSource.SYSTEM_DEFAULT,
                nowMillis = nowMillis
            )
        }
    }

    fun getCurrentDecision(purposeId: ConsentPurposeId): ConsentAuditRecord? =
        ConsentLedgerCodec.decodeRecord(prefs.getString(currentKey(purposeId), null))

    fun loadAllCurrentDecisions(): Map<ConsentPurposeId, ConsentAuditRecord> = buildMap {
        ConsentPurposeId.entries.forEach { id ->
            getCurrentDecision(id)?.let { put(id, it) }
        }
    }

    @Synchronized
    fun loadSupersededRecords(nowMillis: Long = System.currentTimeMillis()): List<ConsentAuditRecord> {
        val rawList = ConsentLedgerCodec.decodeList(prefs.getString(KEY_SUPERSEDED_HISTORY, null))
        val pruned = ConsentLedgerCodec.pruneExpiredSuperseded(rawList, nowMillis)
        if (pruned.size != rawList.size) {
            prefs.edit().putString(KEY_SUPERSEDED_HISTORY, ConsentLedgerCodec.encodeList(pruned)).apply()
        }
        return pruned
    }

    @Synchronized
    fun purgeExpiredSupersededRecords(nowMillis: Long = System.currentTimeMillis()): Int {
        val rawList = ConsentLedgerCodec.decodeList(prefs.getString(KEY_SUPERSEDED_HISTORY, null))
        val pruned = ConsentLedgerCodec.pruneExpiredSuperseded(rawList, nowMillis)
        val removed = rawList.size - pruned.size
        if (removed > 0) {
            prefs.edit().putString(KEY_SUPERSEDED_HISTORY, ConsentLedgerCodec.encodeList(pruned)).apply()
        }
        return removed
    }

    @Synchronized
    fun clearSupersededHistory() {
        prefs.edit().remove(KEY_SUPERSEDED_HISTORY).apply()
    }

    private fun currentKey(purposeId: ConsentPurposeId): String = "current_${purposeId.name}"

    companion object {
        private const val PREFS_NAME = "ridesync_consent_ledger"
        private const val KEY_SUPERSEDED_HISTORY = "superseded_consent_history"
    }
}
