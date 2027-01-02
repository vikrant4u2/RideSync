package com.thinkingparts.ridesync.privacy

enum class ConsentPurposeId {
    LOCATION_SERVICES,
    RIDE_PROVIDER_INTEGRATION,
    USAGE_ANALYTICS,
    CRASH_DIAGNOSTICS,
    PERFORMANCE_MONITORING,
    CONSENT_MANAGEMENT,
    APPLICATION_FEEDBACK,
    ADVERTISING
}

enum class ConsentStatus {
    NOT_SET,
    GRANTED,
    DECLINED,
    WITHDRAWN,
    ACTIVE_BY_USE
}

enum class ConsentSource {
    ONBOARDING,
    PRIVACY_SETTINGS,
    DATA_DISCLOSURES,
    SYSTEM_PERMISSION,
    SYSTEM_DEFAULT
}

enum class RetentionControlType {
    LOCAL_SESSION_ONLY,
    LOCAL_CONFIGURED_TTL,
    CONFIGURABLE_IN_FIREBASE_CONSOLE,
    PROVIDER_MANAGED
}

data class ConsentDataPoint(
    val dataPointName: String,
    val description: String,
    val collectionSource: String,
    val processingReason: String,
    val storageLocation: String,
    val retentionPeriod: String
)

data class ConsentRetentionPolicy(
    val localRetention: String,
    val thirdPartyRetention: String,
    val controlType: RetentionControlType,
    val notes: String
)

data class ProviderTransferDisclosure(
    val providerId: String,
    val providerName: String,
    val transferredFields: String,
    val transportMechanism: String
)

data class ConsentPurpose(
    val purposeId: ConsentPurposeId,
    val title: String,
    val description: String,
    val dataPoints: List<ConsentDataPoint>,
    val processingReason: String,
    val storageLocation: String,
    val dataRecipients: List<String>,
    val retentionPolicy: ConsentRetentionPolicy,
    val deletionMechanism: String,
    val consequencesOfDeclining: String,
    val isOptional: Boolean,
    val isActive: Boolean,
    val noticeVersion: String,
    val providerTransfers: List<ProviderTransferDisclosure> = emptyList()
)

data class ConsentAuditRecord(
    val purposeId: ConsentPurposeId,
    val status: ConsentStatus,
    val decisionTimestampMillis: Long,
    val noticeVersion: String,
    val consentSource: ConsentSource
)
