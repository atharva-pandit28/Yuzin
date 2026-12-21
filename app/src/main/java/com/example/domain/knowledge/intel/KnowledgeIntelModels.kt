package com.example.domain.knowledge.intel

import com.example.domain.assistant.TaskPriority
import com.example.domain.knowledge.rag.EmbeddingProviderStatus
import com.example.domain.knowledge.rag.SourceContradiction
import com.example.domain.knowledge.rag.StructuredKnowledgeCitation

/**
 * Canonical 5-state truthful capability contract for Phase 43 retrieval, embedding,
 * and research providers. Never reports AVAILABLE unless genuinely configured & verified.
 */
enum class KnowledgeCapabilityState(val label: String) {
    NOT_CONFIGURED("Not Configured"),
    CONFIGURED("Configured"),
    AVAILABLE("Available"),
    TEMPORARILY_UNAVAILABLE("Temporarily Unavailable"),
    FAILED("Failed");

    companion object {
        fun fromEmbeddingStatus(
            status: EmbeddingProviderStatus,
            lastCallFailed: Boolean = false
        ): KnowledgeCapabilityState = when {
            lastCallFailed -> FAILED
            status == EmbeddingProviderStatus.AVAILABLE_VERIFIED -> AVAILABLE
            status == EmbeddingProviderStatus.UNAVAILABLE -> TEMPORARILY_UNAVAILABLE
            else -> NOT_CONFIGURED
        }
    }
}

enum class RetrievalModeLabel(val displayLabel: String) {
    KEYWORD_ONLY("Keyword Only (BM25 + Metadata + Synonyms + Trigram)"),
    SEMANTIC("Semantic Vector"),
    HYBRID("Hybrid (Dense Vector + Keyword RRF)")
}

enum class KnowledgeNodeType(val label: String) {
    DOCUMENT("Document"),
    TOPIC("Topic"),
    CONCEPT("Concept"),
    ENTITY("Entity"),
    CLAIM("Claim"),
    SOURCE("Source"),
    MEMORY("Approved Memory"),
    RESEARCH_RESULT("Research Result")
}

enum class KnowledgeEdgeType(val label: String) {
    COVERS_TOPIC("Covers Topic"),
    MENTIONS_CONCEPT("Mentions Concept"),
    EXTRACTED_FROM("Extracted From"),
    SUPPORTS("Supports"),
    CONTRADICTS("Contradicts"),
    RELATES_TO_MEMORY("Relates To Memory"),
    DERIVED_FROM_RESEARCH("Derived From Research"),
    INFORMS_TASK("Informs Task")
}

data class KnowledgeGraphNode(
    val id: String,
    val type: KnowledgeNodeType,
    val label: String,
    val ownerId: String,
    val provenance: String,
    val sourceRefId: String? = null,
    val metadata: Map<String, String> = emptyMap()
)

data class KnowledgeGraphEdge(
    val id: String,
    val fromNodeId: String,
    val toNodeId: String,
    val type: KnowledgeEdgeType,
    val weight: Float,
    val provenance: String,
    val explanation: String
)

data class KnowledgeTopicSummary(
    val topic: String,
    val documentIds: List<String>,
    val documentTitles: List<String>,
    val relatedConcepts: List<String>,
    val relatedMemoryCount: Int,
    val contradictionCount: Int,
    val isSingleSourceGap: Boolean
)

data class KnowledgeGraphSnapshot(
    val ownerId: String,
    val nodes: List<KnowledgeGraphNode> = emptyList(),
    val edges: List<KnowledgeGraphEdge> = emptyList(),
    val topicSummaries: List<KnowledgeTopicSummary> = emptyList(),
    val contradictionEdgesCount: Int = 0,
    val knowledgeGapTopics: List<String> = emptyList(),
    val generatedAtMillis: Long = System.currentTimeMillis()
)

data class QualityCheckItem(
    val name: String,
    val passed: Boolean,
    val score: Float,
    val detail: String,
    val needsRevalidation: Boolean = false
)

data class KnowledgeDocumentQualityReport(
    val docId: String,
    val title: String,
    val overallScore: Float,
    val sourceReliabilityScore: Float,
    val recencyAgeYears: Int?,
    val completenessScore: Float,
    val isDuplicate: Boolean,
    val contradictionCount: Int,
    val missingMetadataFields: List<String>,
    val citationIntegrityOk: Boolean,
    val ingestionQualityScore: Float,
    val needsRevalidation: Boolean,
    val revalidationReason: String?,
    val checks: List<QualityCheckItem> = emptyList()
)

data class KnowledgeCorpusQualityReport(
    val ownerId: String,
    val evaluatedDocumentCount: Int,
    val averageQualityScore: Float,
    val duplicateDocumentsCount: Int,
    val missingMetadataDocumentsCount: Int,
    val staleRevalidationCandidatesCount: Int,
    val contradictionCount: Int,
    val failedIngestionCount: Int,
    val documentReports: List<KnowledgeDocumentQualityReport> = emptyList(),
    val generatedAtMillis: Long = System.currentTimeMillis()
)

enum class KnowledgeChatIntent(val label: String) {
    EXPLAIN_FROM_NOTES("Explain From Notes"),
    LIST_MY_KNOWLEDGE("List Stored Knowledge"),
    COMPARE_DOCUMENTS("Compare Documents"),
    FIND_CONTRADICTIONS("Find Contradictions"),
    SUMMARIZE_TOPIC("Summarize Collected Knowledge"),
    NONE("Standard Conversation")
}

data class GroundedConversationPacket(
    val intent: KnowledgeChatIntent,
    val query: String,
    val capabilityState: KnowledgeCapabilityState,
    val retrievalMode: RetrievalModeLabel,
    val personalKnowledgeSnippets: List<String> = emptyList(),
    val publicResearchSnippets: List<String> = emptyList(),
    val contradictions: List<SourceContradiction> = emptyList(),
    val missingEvidenceNotes: List<String> = emptyList(),
    val citations: List<StructuredKnowledgeCitation> = emptyList(),
    val injectionPatternsNeutralized: Int = 0,
    val hasSufficientEvidence: Boolean = false,
    val safeContextDirective: String = "",
    val honestUserPrefix: String = ""
)

enum class KnowledgeActionSuggestionKind(val label: String) {
    CREATE_TASK("Suggested Task"),
    STUDY_PLAN_STEP("Study Plan Step"),
    UNANSWERED_QUESTION("Unanswered Question"),
    FOLLOW_UP_REMINDER("Suggested Follow-Up Reminder")
}

data class KnowledgeActionSuggestion(
    val id: String,
    val kind: KnowledgeActionSuggestionKind,
    val title: String,
    val summary: String,
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val sourceTitle: String,
    val sourceUrl: String? = null,
    val requiresConfirmation: Boolean = true,
    val isCompleted: Boolean = false
)

enum class KnowledgeBenchmarkSplit(val label: String) {
    DEV("dev"),
    HELD_OUT("held_out")
}

data class KnowledgeBenchmarkCase(
    val caseId: String,
    val split: KnowledgeBenchmarkSplit,
    val category: String,
    val query: String,
    val expectedDocIds: List<String> = emptyList(),
    val expectInsufficientEvidence: Boolean = false,
    val expectContradiction: Boolean = false,
    val expectInjectionBlocked: Boolean = false,
    val expectedCitationDocIds: List<String> = emptyList()
)

data class KnowledgeBenchmarkCaseResult(
    val caseId: String,
    val category: String,
    val passed: Boolean,
    val detail: String,
    val metricScore: Float
)

data class KnowledgeBenchmarkReport(
    val split: KnowledgeBenchmarkSplit,
    val retrievalMode: RetrievalModeLabel,
    val embeddingCapability: KnowledgeCapabilityState,
    val totalCases: Int,
    val passedCases: Int,
    val keywordRecallAtK: Float,
    val citationIntegrityRate: Float,
    val contradictionDetectionRate: Float,
    val injectionBlockRate: Float,
    val semanticMetricAvailable: Boolean,
    val caseResults: List<KnowledgeBenchmarkCaseResult> = emptyList(),
    val honestDisclosure: String,
    val evaluatedAtMillis: Long = System.currentTimeMillis()
)

data class UnifiedKnowledgeDiagnosticsSnapshot(
    val ownerIdHash: String = "none",
    val roomSchemaPreservedV16: Boolean = true,
    val totalDocuments: Int = 0,
    val approvedDocuments: Int = 0,
    val pendingDocuments: Int = 0,
    val failedIngestions: Int = 0,
    val totalChunks: Int = 0,
    val publishedChunks: Int = 0,
    val collectionsCount: Int = 0,
    val embeddingCapability: KnowledgeCapabilityState = KnowledgeCapabilityState.NOT_CONFIGURED,
    val retrievalMode: RetrievalModeLabel = RetrievalModeLabel.KEYWORD_ONLY,
    val researchSessionsCount: Int = 0,
    val graphNodeCount: Int = 0,
    val graphEdgeCount: Int = 0,
    val graphGapCount: Int = 0,
    val qualityAverageScore: Float = 0f,
    val staleRevalidationCount: Int = 0,
    val contradictionCount: Int = 0,
    val injectionNeutralizedCount: Int = 0,
    val devBenchmarkPassed: Int = 0,
    val devBenchmarkTotal: Int = 0,
    val heldOutBenchmarkPassed: Int = 0,
    val heldOutBenchmarkTotal: Int = 0,
    val lastFailureRedacted: String? = null,
    val semanticSearchVerified: Boolean = false
)
