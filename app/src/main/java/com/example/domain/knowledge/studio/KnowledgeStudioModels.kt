package com.example.domain.knowledge.studio

import com.example.domain.knowledge.KnowledgeDomain
import com.example.domain.training.DatasetFormat
import com.example.domain.training.PrivacyClassification

enum class PipelineStage(val order: Int, val label: String) {
    DOCUMENT_ACQUISITION(1, "Document Acquisition"),
    FORMAT_DETECTION(2, "Format Detection"),
    TEXT_EXTRACTION(3, "Text Extraction"),
    CONTENT_CLEANING(4, "Content Cleaning"),
    LANGUAGE_DETECTION(5, "Language Detection"),
    METADATA_ENRICHMENT(6, "Metadata Enrichment"),
    DEDUPLICATION(7, "Deduplication"),
    SEMANTIC_CHUNKING(8, "Semantic Chunking"),
    KNOWLEDGE_CLASSIFICATION(9, "Knowledge Classification"),
    QUALITY_VALIDATION(10, "Quality Validation"),
    APPROVAL(11, "Human Approval"),
    INDEX_PUBLICATION(12, "Index Publication")
}

enum class PipelineJobStatus(val label: String, val isTerminal: Boolean) {
    QUEUED("Queued", false),
    RUNNING("Running", false),
    COMPLETED("Completed", true),
    CANCELLED("Cancelled", true),
    FAILED("Failed", true)
}

enum class KnowledgeApprovalStatus(val label: String) {
    PENDING_APPROVAL("Pending Approval"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    ARCHIVED("Archived")
}

enum class SourceReliabilityTier(val label: String, val weight: Float) {
    PRIMARY_OFFICIAL("Official / Primary", 1.0f),
    PEER_REVIEWED("Peer-Reviewed / Academic", 0.94f),
    CURATED_REFERENCE("Curated Technical Docs", 0.86f),
    INSTITUTIONAL("Institutional / Reputable Press", 0.78f),
    USER_VERIFIED("User-Verified Knowledge", 0.70f),
    UNVERIFIED("Unverified Source", 0.45f)
}

enum class QualitySeverity {
    INFO,
    WARNING,
    BLOCKING
}

data class QualityValidationIssue(
    val code: String,
    val severity: QualitySeverity,
    val message: String
)

data class KnowledgeDocumentRecord(
    val docId: String,
    val ownerId: String,
    val datasetId: String,
    val datasetVersion: String,
    val title: String,
    val source: String,
    val authorOrPublisher: String? = null,
    val publicationDate: String? = null,
    val importDateMillis: Long,
    val language: String,
    val domainTitle: String,
    val mappedKnowledgeDomain: KnowledgeDomain,
    val topic: String,
    val license: String,
    val provenance: String,
    val fileFormat: DatasetFormat,
    val fileName: String,
    val fileSizeBytes: Long,
    val contentHashSha256: String,
    val extractedCharCount: Int,
    val chunkCount: Int,
    val qualityScore: Float,
    val reliabilityTier: SourceReliabilityTier,
    val validationIssues: List<QualityValidationIssue> = emptyList(),
    val approvalStatus: KnowledgeApprovalStatus = KnowledgeApprovalStatus.PENDING_APPROVAL,
    val latestStage: PipelineStage = PipelineStage.APPROVAL,
    val pipelineStatus: PipelineJobStatus = PipelineJobStatus.COMPLETED,
    val errorMessage: String? = null,
    val privacyClassification: PrivacyClassification = PrivacyClassification.PUBLIC_OPEN,
    val privateConversationOptInConfirmed: Boolean = false,
    val duplicateOfDocId: String? = null,
    val duplicateSimilarity: Float = 0f,
    val trainingExportEligible: Boolean = false,
    val summaryExcerpt: String = "",
    val createdAt: Long,
    val updatedAt: Long
)

data class KnowledgeChunkRecord(
    val chunkId: String,
    val docId: String,
    val ownerId: String,
    val datasetId: String,
    val datasetVersion: String,
    val ordinal: Int,
    val sectionTitle: String,
    val content: String,
    val contentHashSha256: String,
    val domainTitle: String,
    val mappedKnowledgeDomain: KnowledgeDomain,
    val language: String,
    val sourceLabel: String,
    val authorOrPublisher: String? = null,
    val publicationDate: String? = null,
    val importDateMillis: Long,
    val keywords: List<String> = emptyList(),
    val confidenceScore: Float = 0.7f,
    val reliabilityScore: Float = 0.7f,
    val approvalStatus: KnowledgeApprovalStatus = KnowledgeApprovalStatus.PENDING_APPROVAL,
    val isPublishedToIndex: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long
)

data class KnowledgeIngestionJobRecord(
    val jobId: String,
    val ownerId: String,
    val docId: String,
    val datasetId: String,
    val fileName: String,
    val fileFormat: DatasetFormat,
    val fileSizeBytes: Long,
    val currentStage: PipelineStage,
    val stageStatuses: Map<PipelineStage, String> = emptyMap(),
    val progressPercent: Int = 0,
    val status: PipelineJobStatus = PipelineJobStatus.QUEUED,
    val errorMessage: String? = null,
    val retryCount: Int = 0,
    val startedAt: Long,
    val completedAt: Long? = null,
    val updatedAt: Long
)

enum class LiveFeedCategory(val displayName: String) {
    NEWS_PROVIDER("News Provider"),
    SPORTS_CRICKET("Cricket & Sports Scores"),
    PUBLIC_RESEARCH_API("Public Research API"),
    GOVERNMENT_OPEN_DATA("Government Open Data"),
    SCIENTIFIC_PUBLICATIONS("Scientific Publications"),
    WEB_SEARCH_PROVIDER("Web Search Provider")
}

enum class LiveFeedStatus(val label: String) {
    NOT_CONNECTED("Not Connected (Scaffold Ready)"),
    PAUSED("Paused"),
    RATE_LIMITED("Rate Limited"),
    ERROR("Provider Error")
}

data class LiveInfoSourceRecord(
    val sourceId: String,
    val ownerId: String,
    val name: String,
    val category: LiveFeedCategory,
    val endpointBaseUrl: String,
    val licenseAndTerms: String,
    val refreshIntervalMinutes: Int = 60,
    val rateLimitPerHour: Int = 30,
    val freshnessSlaMinutes: Int = 120,
    val requiresApiKey: Boolean = true,
    val status: LiveFeedStatus = LiveFeedStatus.NOT_CONNECTED,
    val statusNote: String = "Provider adapter scaffold registered. No live feed connected or scraped automatically.",
    val lastSyncAttemptAt: Long? = null,
    val updateHistory: List<String> = emptyList(),
    val createdAt: Long,
    val updatedAt: Long
)

enum class TrainingExportFormat(val label: String) {
    INSTRUCTION("Instruction (SFT JSONL)"),
    KNOWLEDGE("Knowledge Corpus (JSONL)"),
    QA("Question-Answer Pairs (JSONL)"),
    MULTILINGUAL("Multilingual Knowledge (JSONL)"),
    EVALUATION("Evaluation Benchmark (JSONL)")
}

data class TrainingExportBundle(
    val exportId: String,
    val format: TrainingExportFormat,
    val documentCount: Int,
    val recordCount: Int,
    val payloadJsonl: String,
    val checksumSha256: String,
    val excludesPrivateConversations: Boolean = true,
    val generatedAt: Long
)

data class DocumentImportMetadataInput(
    val title: String? = null,
    val source: String = "",
    val authorOrPublisher: String? = null,
    val publicationDate: String? = null,
    val license: String = "Unspecified",
    val provenance: String = "",
    val domainOverride: String? = null,
    val topicOverride: String? = null,
    val privacyClassification: PrivacyClassification = PrivacyClassification.PUBLIC_OPEN,
    val privateConversationOptInConfirmed: Boolean = false,
    val datasetId: String? = null,
    val datasetVersion: String = "1.0.0"
)

data class ExtractedStructuredSection(
    val heading: String,
    val body: String
)

data class DocumentExtractionResult(
    val success: Boolean,
    val detectedFormat: DatasetFormat?,
    val fileName: String,
    val fileSizeBytes: Long,
    val contentHashSha256: String,
    val rawExtractedText: String = "",
    val sections: List<ExtractedStructuredSection> = emptyList(),
    val recordCount: Int = 0,
    val extractedTitle: String? = null,
    val extractedAuthor: String? = null,
    val extractedDate: String? = null,
    val encodingUsed: String = "UTF-8",
    val warnings: List<String> = emptyList(),
    val errorCode: String? = null,
    val errorMessage: String? = null
)

data class KnowledgeLibrarySearchResult(
    val chunk: KnowledgeChunkRecord,
    val document: KnowledgeDocumentRecord?,
    val score: Float,
    val matchedTerms: List<String>,
    val sourceAttribution: String
)

data class KnowledgeStudioStats(
    val totalDocuments: Int = 0,
    val approvedDocuments: Int = 0,
    val pendingDocuments: Int = 0,
    val rejectedDocuments: Int = 0,
    val totalChunks: Int = 0,
    val publishedChunks: Int = 0,
    val duplicateDocumentsCount: Int = 0,
    val activeQueueJobs: Int = 0,
    val failedQueueJobs: Int = 0,
    val liveSourcesCount: Int = 0,
    val storedSourceBytes: Long = 0L,
    val storedLibraryTextBytes: Long = 0L,
    val storageQuotaBytes: Long = 100L * 1024L * 1024L,
    val collectionsCount: Int = 1
)

enum class KnowledgeLibraryHealthState(val label: String) {
    EMPTY("Empty"),
    PROCESSING("Processing"),
    INDEXED("Indexed"),
    PARTIALLY_INDEXED("Partially Indexed"),
    FAILED("Failed")
}

enum class KnowledgeRetrievalMode(val label: String) {
    KEYWORD_ONLY("Keyword Only (Embeddings Not Configured)"),
    HYBRID_READY("Hybrid (Keyword + Semantic)")
}

data class KnowledgeCollectionRecord(
    val collectionId: String,
    val ownerId: String,
    val name: String,
    val description: String = "",
    val documentCount: Int = 0,
    val approvedDocumentCount: Int = 0,
    val createdAt: Long = 0L,
    val updatedAt: Long = 0L
)

data class KnowledgeIndexAuditSummary(
    val totalDocuments: Int = 0,
    val approvedDocuments: Int = 0,
    val totalChunks: Int = 0,
    val indexedChunks: Int = 0,
    val staleOrOrphanChunksCleaned: Int = 0,
    val versionMismatchesFixed: Int = 0,
    val checkedAtMillis: Long = 0L,
    val summary: String = ""
)
