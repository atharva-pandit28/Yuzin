package com.example.domain.knowledge.evolution

enum class CapabilityLifecycleState(val label: String) {
    IMPLEMENTED("Implemented"),
    IMPLEMENTED_NOT_CONFIGURED("Implemented (Not Configured)"),
    CONFIGURED_NOT_VERIFIED("Configured (Not Verified)"),
    AVAILABLE("Available"),
    UNAVAILABLE("Unavailable"),
    VERIFIED("Verified"),
    BLOCKED("Blocked")
}

enum class KnowledgeCandidateStatus {
    PENDING_HUMAN_APPROVAL,
    APPROVED_VERIFIED,
    REJECTED,
    QUARANTINED_INJECTION,
    SUPERSEDED
}

enum class KnowledgeFreshnessState {
    FRESH,
    STALE,
    EXPIRED,
    VERIFY_CONTRADICTION
}

data class ExternalSourceDiscoveryResult(
    val status: CapabilityLifecycleState,
    val sources: List<DiscoveredSource> = emptyList(),
    val detail: String
)

data class DiscoveredSource(
    val sourceId: String,
    val title: String,
    val url: String,
    val snippet: String,
    val publishedAtMillis: Long? = null,
    val domainCategory: String = "general"
)

/**
 * Pluggable source discovery interface.
 * Default implementation never fabricates external sources or claims live web access.
 */
interface KnowledgeSourceDiscoveryProvider {
    val providerId: String
    val lifecycleState: CapabilityLifecycleState
    fun discover(query: String, maxResults: Int = 5): ExternalSourceDiscoveryResult
}

object UnconfiguredKnowledgeSourceDiscoveryProvider : KnowledgeSourceDiscoveryProvider {
    override val providerId: String = "unconfigured_external_discovery"
    override val lifecycleState: CapabilityLifecycleState = CapabilityLifecycleState.IMPLEMENTED_NOT_CONFIGURED

    override fun discover(query: String, maxResults: Int): ExternalSourceDiscoveryResult =
        ExternalSourceDiscoveryResult(
            status = CapabilityLifecycleState.IMPLEMENTED_NOT_CONFIGURED,
            sources = emptyList(),
            detail = "No live external retrieval provider configured; returning empty result without fabricating sources."
        )
}

data class KnowledgeUpdateSchedule(
    val scheduleId: String,
    val ownerId: String,
    val topic: String,
    val cadenceHours: Int,
    val maxCandidatesPerRun: Int,
    val consentGranted: Boolean,
    val enabled: Boolean,
    val lastRunAtMillis: Long? = null,
    val nextRunAtMillis: Long,
    val createdAtMillis: Long
)

data class KnowledgeCandidate(
    val candidateId: String,
    val ownerId: String,
    val topic: String,
    val claimKey: String,
    val content: String,
    val sourceId: String,
    val sourceUrl: String,
    val credibilityScore: Double,
    val freshnessState: KnowledgeFreshnessState,
    val status: KnowledgeCandidateStatus,
    val isDuplicate: Boolean = false,
    val duplicateOfId: String? = null,
    val contradictionIds: List<String> = emptyList(),
    val injectionDetected: Boolean = false,
    val createdAtMillis: Long,
    val approvedBy: String? = null,
    val approvedAtMillis: Long? = null
)

data class KnowledgeVersionRecord(
    val versionId: String,
    val ownerId: String,
    val claimKey: String,
    val topic: String,
    val content: String,
    val versionNumber: Int,
    val previousVersionId: String? = null,
    val sourceId: String,
    val sourceUrl: String,
    val credibilityScore: Double,
    val verifiedAtMillis: Long,
    val expiresAtMillis: Long,
    val verifiedBy: String,
    val isActive: Boolean = true
)

data class ContradictionReport(
    val existingVersionId: String,
    val claimKey: String,
    val reason: String,
    val existingSnippet: String,
    val candidateSnippet: String
)

data class KnowledgeFreshnessRecommendation(
    val versionId: String,
    val claimKey: String,
    val state: KnowledgeFreshnessState,
    val reason: String
)

data class KnowledgeEvolutionAuditEvent(
    val ownerId: String,
    val action: String,
    val targetId: String,
    val outcome: String,
    val detail: String,
    val timestampMillis: Long
)
