package com.example.domain.research

enum class ResearchLifecycleStage(val displayLabel: String, val isTerminal: Boolean) {
    IDLE("Idle", true),
    RESEARCHING("Researching...", false),
    REVIEWING_SOURCES("Reviewing sources...", false),
    COMPARING_EVIDENCE("Comparing evidence...", false),
    PREPARING_FINDINGS("Preparing findings...", false),
    COMPLETED("Completed", true),
    PARTIALLY_COMPLETED("Partially completed", true),
    FAILED("Failed", true),
    CANCELLED("Cancelled", true)
}

enum class ClaimVerificationStatus(val displayLabel: String) {
    SUPPORTED("Supported"),
    PARTIALLY_SUPPORTED("Partially Supported"),
    CONFLICTING("Conflicting"),
    UNVERIFIED("Unverified"),
    OUTDATED("Outdated"),
    INSUFFICIENT_EVIDENCE("Insufficient Evidence")
}

enum class ClaimStatementType(val displayLabel: String) {
    FACT("Fact"),
    INTERPRETATION("Interpretation"),
    ESTIMATE("Estimate"),
    OPINION("Perspective")
}

enum class ResearchSourceType(val displayLabel: String) {
    KNOWLEDGE_LIBRARY("Knowledge Library"),
    CURATED_REFERENCE("Curated Reference"),
    GEMINI_SEARCH_GROUNDING("Gemini Search Grounding"),
    PUBLIC_WEB_SEARCH("Public Web Search Slot"),
    OFFICIAL_DOCS_CONNECTOR("Official Docs Connector"),
    USER_SUPPLIED_DOCUMENT("User-Supplied Excerpt")
}

enum class ProposalApprovalState {
    PENDING_REVIEW,
    APPROVED,
    REJECTED
}

object ResearchEngineBounds {
    const val MAX_SUB_QUESTIONS = 4
    const val MAX_SOURCES_PER_QUERY = 8
    const val MAX_TOTAL_SOURCES = 12
    const val MAX_RETRIES = 1
    const val DEFAULT_DEADLINE_MS = 15_000L
    const val CACHE_TTL_MS = 300_000L
}

data class RetrievalAdapterStatus(
    val adapterId: String,
    val sourceType: ResearchSourceType,
    val displayName: String,
    val configured: Boolean,
    val available: Boolean,
    val liveWebCapable: Boolean,
    val detail: String,
    val lastError: String = ""
)

data class RetrievedSourceEvidence(
    val sourceId: String,
    val citationIndex: Int,
    val sourceType: ResearchSourceType,
    val adapterId: String,
    val source: ResearchSource,
    val retrievedAtMs: Long,
    val updatedAt: String? = null,
    val authorOrPublisher: String? = null,
    val urlValidated: Boolean = true,
    val sanitizedFromInjection: Boolean = false,
    val qualityScore: Float = 0.5f,
    val relevanceScore: Float = 0.5f,
    val conflictOfInterestRisk: Boolean = false
)

data class ClaimEvidenceRecord(
    val claimId: String,
    val claimText: String,
    val statementType: ClaimStatementType,
    val status: ClaimVerificationStatus,
    val confidence: Float,
    val supportingSourceIds: List<String>,
    val contradictingSourceIds: List<String>,
    val supportingCitationIndices: List<Int>,
    val contradictingCitationIndices: List<Int>,
    val timeSensitive: Boolean,
    val caveat: String = ""
)

data class ResearchTaskSession(
    val taskId: String,
    val ownerUid: String,
    val query: String,
    val sanitizedExternalQuery: String,
    val stage: ResearchLifecycleStage,
    val stageHistory: List<ResearchLifecycleStage>,
    val subQuestions: List<String>,
    val evidenceItems: List<RetrievedSourceEvidence>,
    val claims: List<ClaimEvidenceRecord>,
    val overallStatus: ClaimVerificationStatus,
    val answerMarkdown: String,
    val adapterStatuses: List<RetrievalAdapterStatus>,
    val unavailableAdapters: List<String>,
    val partialWarnings: List<String>,
    val citationCoverageRatio: Float,
    val fromCache: Boolean,
    val latencyMs: Long,
    val createdAtMs: Long,
    val updatedAtMs: Long,
    val verificationReport: ResearchVerificationReport? = null,
    val costNote: String = "Zero paid external search APIs; configured adapters & Firebase AI Logic only."
)

data class KnowledgeIngestionProposal(
    val proposalId: String,
    val ownerUid: String,
    val taskId: String,
    val title: String,
    val summaryMarkdown: String,
    val sourceUrls: List<String>,
    val citationCount: Int,
    val retrievedAtMs: Long,
    val publishedAt: String? = null,
    val approvalState: ProposalApprovalState = ProposalApprovalState.PENDING_REVIEW,
    val ingestedDocId: String? = null,
    val statusMessage: String = ""
)

data class ActiveResearchUiState(
    val activeTaskId: String? = null,
    val activeQuery: String = "",
    val stage: ResearchLifecycleStage = ResearchLifecycleStage.IDLE,
    val isCancellable: Boolean = false,
    val lastSession: ResearchTaskSession? = null
)

data class ResearchEvaluationMetrics(
    val datasetVersion: String,
    val totalCases: Int,
    val passedCases: Int,
    val passRate: Float,
    val factualSupport: Float,
    val citationAccuracy: Float,
    val sourceRelevance: Float,
    val evidenceCoverage: Float,
    val contradictionHandling: Float,
    val freshnessHandling: Float,
    val uncertaintyCalibration: Float,
    val retrievalReliability: Float,
    val fabricatedLiveBenchmarks: Boolean = false,
    val summaryText: String
)

data class ResearchDiagnosticsSnapshot(
    val ownerUid: String = "local_user",
    val status: String = "active",
    val providerIndependent: Boolean = true,
    val adapters: List<RetrievalAdapterStatus> = emptyList(),
    val totalResearchTasks: Int = 0,
    val totalSourcesRetrieved: Int = 0,
    val failedTasksCount: Int = 0,
    val partialTasksCount: Int = 0,
    val averageLatencyMs: Long = 0L,
    val averageCitationCoverage: Float = 0f,
    val recentSessions: List<ResearchTaskSession> = emptyList(),
    val pendingProposals: List<KnowledgeIngestionProposal> = emptyList(),
    val lastEvaluation: ResearchEvaluationMetrics? = null
)
