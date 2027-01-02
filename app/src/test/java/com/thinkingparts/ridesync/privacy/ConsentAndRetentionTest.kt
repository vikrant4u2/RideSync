package com.thinkingparts.ridesync.privacy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConsentAndRetentionTest {

    @Test
    fun registryContainsAllExpectedPurposesWithRequiredDisclosures() {
        val ids = ConsentPurposeRegistry.allPurposes.map { it.purposeId }.toSet()
        assertTrue(ConsentPurposeId.LOCATION_SERVICES in ids)
        assertTrue(ConsentPurposeId.RIDE_PROVIDER_INTEGRATION in ids)
        assertTrue(ConsentPurposeId.USAGE_ANALYTICS in ids)
        assertTrue(ConsentPurposeId.CRASH_DIAGNOSTICS in ids)
        assertTrue(ConsentPurposeId.PERFORMANCE_MONITORING in ids)
        assertTrue(ConsentPurposeId.CONSENT_MANAGEMENT in ids)
        assertTrue(ConsentPurposeId.APPLICATION_FEEDBACK in ids)
        assertTrue(ConsentPurposeId.ADVERTISING in ids)

        ConsentPurposeRegistry.allPurposes.forEach { purpose ->
            assertTrue("${purpose.purposeId} title empty", purpose.title.isNotBlank())
            assertTrue("${purpose.purposeId} description empty", purpose.description.isNotBlank())
            assertTrue("${purpose.purposeId} dataPoints empty", purpose.dataPoints.isNotEmpty())
            assertTrue("${purpose.purposeId} processingReason empty", purpose.processingReason.isNotBlank())
            assertTrue("${purpose.purposeId} storageLocation empty", purpose.storageLocation.isNotBlank())
            assertTrue("${purpose.purposeId} retention empty", purpose.retentionPolicy.localRetention.isNotBlank())
            assertTrue("${purpose.purposeId} thirdPartyRetention empty", purpose.retentionPolicy.thirdPartyRetention.isNotBlank())
            assertTrue("${purpose.purposeId} deletionMechanism empty", purpose.deletionMechanism.isNotBlank())
            assertTrue("${purpose.purposeId} consequences empty", purpose.consequencesOfDeclining.isNotBlank())
            assertEquals(ConsentPurposeRegistry.NOTICE_VERSION, purpose.noticeVersion)

            purpose.dataPoints.forEach { dp ->
                assertTrue(dp.dataPointName.isNotBlank())
                assertTrue(dp.description.isNotBlank())
                assertTrue(dp.collectionSource.isNotBlank())
                assertTrue(dp.processingReason.isNotBlank())
                assertTrue(dp.storageLocation.isNotBlank())
                assertTrue(dp.retentionPeriod.isNotBlank())
            }
        }
    }

    @Test
    fun performanceMonitoringRemainsInactiveUntilSdkIsImplemented() {
        val perf = ConsentPurposeRegistry.findPurpose(ConsentPurposeId.PERFORMANCE_MONITORING)
        assertNotNull(perf)
        assertFalse(perf!!.isActive)
        assertTrue(ConsentPurposeRegistry.activePurposes().none {
            it.purposeId == ConsentPurposeId.PERFORMANCE_MONITORING
        })
    }

    @Test
    fun rideProviderIntegrationDisclosesAllFiveProviders() {
        val providerPurpose = ConsentPurposeRegistry.findPurpose(ConsentPurposeId.RIDE_PROVIDER_INTEGRATION)
        assertNotNull(providerPurpose)
        val transferredIds = providerPurpose!!.providerTransfers.map { it.providerId }.toSet()
        assertEquals(
            setOf("uber", "ola", "rapido", "bharat_taxi", "namma_yatri"),
            transferredIds
        )
    }

    @Test
    fun locationDisclosureDoesNotClaimRemovedAccuracyField() {
        val locationPurpose = ConsentPurposeRegistry.findPurpose(ConsentPurposeId.LOCATION_SERVICES)!!
        val allNames = locationPurpose.dataPoints.joinToString(" ") { it.dataPointName.lowercase() }
        assertFalse(allNames.contains("location accuracy"))
    }

    @Test
    fun consentLedgerCodecRoundTripsAndPrunesExpiredSupersededRecords() {
        val nowMs = 1_800_000_000_000L
        val oneDayMs = 24L * 60L * 60L * 1000L
        val freshRecord = ConsentAuditRecord(
            purposeId = ConsentPurposeId.USAGE_ANALYTICS,
            status = ConsentStatus.GRANTED,
            decisionTimestampMillis = nowMs - (30L * oneDayMs),
            noticeVersion = ConsentPurposeRegistry.NOTICE_VERSION,
            consentSource = ConsentSource.PRIVACY_SETTINGS
        )
        val boundaryRecord = ConsentAuditRecord(
            purposeId = ConsentPurposeId.CRASH_DIAGNOSTICS,
            status = ConsentStatus.WITHDRAWN,
            decisionTimestampMillis = nowMs - ConsentPurposeRegistry.SUPERSEDED_CONSENT_RETENTION_MILLIS,
            noticeVersion = ConsentPurposeRegistry.NOTICE_VERSION,
            consentSource = ConsentSource.DATA_DISCLOSURES
        )
        val expiredRecord = ConsentAuditRecord(
            purposeId = ConsentPurposeId.USAGE_ANALYTICS,
            status = ConsentStatus.DECLINED,
            decisionTimestampMillis = nowMs - ConsentPurposeRegistry.SUPERSEDED_CONSENT_RETENTION_MILLIS - oneDayMs,
            noticeVersion = "2026.01",
            consentSource = ConsentSource.SYSTEM_DEFAULT
        )

        val encoded = ConsentLedgerCodec.encodeList(listOf(expiredRecord, freshRecord, boundaryRecord))
        val decoded = ConsentLedgerCodec.decodeList(encoded)
        assertEquals(3, decoded.size)

        val pruned = ConsentLedgerCodec.pruneExpiredSuperseded(decoded, nowMs)
        assertEquals(2, pruned.size)
        assertTrue(pruned.none { it.noticeVersion == "2026.01" })
        assertEquals(ConsentPurposeId.USAGE_ANALYTICS, pruned[0].purposeId)
        assertEquals(ConsentPurposeId.CRASH_DIAGNOSTICS, pruned[1].purposeId)
    }
}
