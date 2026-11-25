package com.example.domain.knowledge.rag

import com.example.domain.knowledge.KnowledgeDomain
import com.example.domain.knowledge.studio.LiveFeedCategory
import com.example.domain.knowledge.studio.LiveFeedStatus
import com.example.domain.knowledge.studio.SourceReliabilityTier
import com.example.domain.research.ResearchPlan

/**
 * Status of the dense vector embedding provider used alongside lexical, synonym,
 * metadata, and trigram rankers in Phase 26 Hybrid RAG.
 */
enum class EmbeddingProviderStatus(val label: String) {
    AVAILABLE_VERIFIED("Configured & Active"),
    EMBEDDING_PROVIDER_NOT_CONFIGURED("EMBEDDING_PROVIDER_NOT_CONFIGURED"),
    UNAVAILABLE("Provider Unavailable")
}

/**
 * Provider-independent dense embedding contract.
 * Implementations must return real vectors from a configured endpoint/service or return null;
 * deterministic fake/hash vectors are strictly prohibited.
 */
interface EmbeddingProvider {
    val providerId: String
    val status: EmbeddingProviderStatus
    val modelName: String
    val dimensions: Int
    val statusReason: String

    suspend fun embedQuery(text: String): FloatArray?
    suspend fun embedPassage(text: String): FloatArray?
}

/**
 * Honest default when no real cloud or local embedding provider has been configured.
 * Hybrid retrieval falls back transparently to BM25/lexical, metadata, multilingual synonym,
 * and character n-gram Reciprocal Rank Fusion without fabricating dense vectors.
 */
object UnconfiguredEmbeddingProvider : EmbeddingProvider {
    override val providerId: String = "none"
    override val status: EmbeddingProviderStatus = EmbeddingProviderStatus.EMBEDDING_PROVIDER_NOT_CONFIGURED
    override val modelName: String = "none"
    override val dimensions: Int = 0
    override val statusReason: String =
        "EMBEDDING_PROVIDER_NOT_CONFIGURED: No live embedding endpoint configured; running deterministic Hybrid RRF (BM25 + Metadata + Multilingual Synonyms + Trigram) fallback."

    override suspend fun embedQuery(text: String): FloatArray? = null
    override suspend fun embedPassage(text: String): FloatArray? = null
}

/**
 * Configurable retrieval parameters exposed in Knowledge Intelligence & Knowledge Studio UI.
 */
data class RagRetrievalConfig(
    val topK: Int = 5,
    val minRelevanceScore: Float = 0.012f,
    val useReciprocalRankFusion: Boolean = true,
    val includeParentChildContext: Boolean = true,
    val enableMultilingualExpansion: Boolean = true,
    val enableQueryCache: Boolean = true,
    val rrfK: Int = 60,
    val denseWeight: Float = 0.35f,
    val lexicalWeight: Float = 0.35f,
    val metadataWeight: Float = 0.15f,
    val synonymWeight: Float = 0.20f,
    val trigramWeight: Float = 0.12f
) {
    fun normalized(): RagRetrievalConfig = copy(
        topK = topK.coerceIn(1, 20),
        minRelevanceScore = minRelevanceScore.coerceIn(0.001f, 0.95f),
        rrfK = rrfK.coerceIn(10, 120)
    )
}

/**
 * Parent document and sibling-chunk context attached during parent-child chunk retrieval.
 */
data class ParentContextExpansion(
    val documentTitle: String,
    val previousSiblingExcerpt: String? = null,
    val nextSiblingExcerpt: String? = null,
    val parentSummaryExcerpt: String? = null
) {
    fun buildCompactSnippet(): String {
        val parts = mutableListOf<String>()
        if (!previousSiblingExcerpt.isNullOrBlank()) {
            parts.add("Prev section context: ${previousSiblingExcerpt.take(180)}")
        }
        if (!nextSiblingExcerpt.isNullOrBlank()) {
            parts.add("Next section context: ${nextSiblingExcerpt.take(180)}")
        }
        if (parts.isEmpty() && !parentSummaryExcerpt.isNullOrBlank()) {
            parts.add("Document summary: ${parentSummaryExcerpt.take(200)}")
        }
        return parts.joinToString(" | ")
    }
}

/**
 * Validated, provenance-safe citation for an approved Knowledge Library passage.
 * Never fabricates missing authors, publishers, URLs, or publication dates.
 */
data class StructuredKnowledgeCitation(
    val citationId: String,
    val docId: String,
    val chunkId: String,
    val documentTitle: String,
    val sectionTitle: String,
    val sourceLabel: String,
    val authorOrPublisher: String? = null,
    val publicationDate: String? = null,
    val domainTitle: String,
    val language: String,
    val pageOrSectionRef: String? = null,
    val snippetExcerpt: String,
    val relevanceScore: Float,
    val attributionLine: String,
    val isValidatedAgainstRetrievedChunks: Boolean = true
) {
    fun toCompactJsonLine(): String {
        val cleanTitle = documentTitle.replace("|", "/")
        val cleanSection = sectionTitle.replace("|", "/")
        val cleanSource = sourceLabel.replace("|", "/")
        val cleanAuthor = authorOrPublisher?.replace("|", "/").orEmpty()
        val cleanDate = publicationDate?.replace("|", "/").orEmpty()
        val cleanDomain = domainTitle.replace("|", "/")
        return listOf(
            docId,
            chunkId,
            cleanTitle,
            cleanSection,
            cleanSource,
            cleanAuthor,
            cleanDate,
            cleanDomain,
            "%.3f".format(java.util.Locale.US, relevanceScore)
        ).joinToString("|")
    }

    companion object {
        fun fromCompactLine(line: String): StructuredKnowledgeCitation? {
            val parts = line.split("|")
            if (parts.size < 8) return null
            val docId = parts[0].trim()
            val chunkId = parts[1].trim()
            if (docId.isBlank() || chunkId.isBlank()) return null
            val title = parts[2].trim()
            val section = parts[3].trim()
            val source = parts[4].trim()
            val author = parts[5].trim().takeIf { it.isNotBlank() }
            val date = parts[6].trim().takeIf { it.isNotBlank() }
            val domain = parts[7].trim().ifBlank { "General Knowledge" }
            val score = parts.getOrNull(8)?.toFloatOrNull() ?: 0.5f
            val authorPart = author?.let { " | $it" }.orEmpty()
            val datePart = date?.let { " ($it)" }.orEmpty()
            return StructuredKnowledgeCitation(
                citationId = chunkId,
                docId = docId,
                chunkId = chunkId,
                documentTitle = title,
                sectionTitle = section,
                sourceLabel = source,
                authorOrPublisher = author,
                publicationDate = date,
                domainTitle = domain,
                language = "English",
                pageOrSectionRef = section.takeIf { it.isNotBlank() },
                snippetExcerpt = "",
                relevanceScore = score,
                attributionLine = "$section — $source$authorPart$datePart [$domain]",
                isValidatedAgainstRetrievedChunks = true
            )
        }
    }
}

/**
 * Diagnostics for a single retrieval invocation (safe for UI and redacted reports).
 */
data class RetrievalDiagnosticsSummary(
    val embeddingStatus: EmbeddingProviderStatus = EmbeddingProviderStatus.EMBEDDING_PROVIDER_NOT_CONFIGURED,
    val embeddingProviderId: String = "none",
    val effectiveQuery: String = "",
    val subQueriesUsed: List<String> = emptyList(),
    val candidateChunksScanned: Int = 0,
    val usedCache: Boolean = false,
    val rrfUsed: Boolean = true,
    val parentChildExpandedCount: Int = 0,
    val latencyMs: Long = 0L,
    val cancelled: Boolean = false
)

enum class EvidenceSufficiency(val label: String) {
    SUFFICIENT_MULTI_DOC("Multi-Document Corroborated"),
    SUFFICIENT_SINGLE_DOC("Single-Source Grounded"),
    PARTIAL_OR_CAVEATED("Partial / Caveated Evidence"),
    CONFLICTING_SOURCES("Conflicting Sources Detected"),
    INSUFFICIENT_OR_EMPTY("Insufficient Library Evidence")
}

data class SourceContradiction(
    val topicHint: String,
    val sourceA: String,
    val docIdA: String,
    val claimA: String,
    val sourceB: String,
    val docIdB: String,
    val claimB: String,
    val contradictionType: String
)

data class KnowledgeReasoningReport(
    val sufficiency: EvidenceSufficiency,
    val calibratedConfidence: Float,
    val uniqueDocumentCount: Int,
    val supportingFacts: List<String>,
    val contradictions: List<SourceContradiction>,
    val outdatedWarnings: List<String>,
    val unsupportedOrMissingAspects: List<String>,
    val structuredCitations: List<StructuredKnowledgeCitation>,
    val synthesisSummary: String
) {
    fun buildCompactDirective(): String {
        val sb = StringBuilder()
        sb.appendLine("KNOWLEDGE REASONING & EVIDENCE CALIBRATION:")
        sb.appendLine("- Evidence Sufficiency: ${sufficiency.label} (${uniqueDocumentCount} approved doc(s), confidence ${(calibratedConfidence * 100).toInt()}%)")
        if (contradictions.isNotEmpty()) {
            sb.appendLine("- SOURCE CONFLICTS DETECTED (${contradictions.size}): Highlight both positions transparently instead of hiding disagreement:")
            contradictions.take(3).forEach { c ->
                sb.appendLine("  * [${c.contradictionType}] ${c.sourceA}: \"${c.claimA}\" VS ${c.sourceB}: \"${c.claimB}\"")
            }
        }
        if (outdatedWarnings.isNotEmpty()) {
            sb.appendLine("- FRESHNESS CAVEAT: ${outdatedWarnings.joinToString("; ")}")
        }
        if (unsupportedOrMissingAspects.isNotEmpty()) {
            sb.appendLine("- MISSING / UNCOVERED ASPECTS: ${unsupportedOrMissingAspects.joinToString("; ")} — state plainly what is NOT supported by the retrieved library chunks.")
        }
        return sb.toString().trim()
    }
}

enum class KnowledgeGapType(val label: String) {
    NO_GAP_COVERED("Covered by Library"),
    MISSING_LIBRARY_TOPIC("Missing Library Topic"),
    PARTIAL_COVERAGE("Partial Sub-Topic Coverage"),
    AMBIGUOUS_USER_QUERY("Ambiguous Query Needs Clarification"),
    TIME_SENSITIVE_LIVE_NEEDED("Time-Sensitive / Live Data Needed"),
    CONFLICTING_EVIDENCE("Conflicting Evidence Needs Tie-Breaker")
}

data class KnowledgeGapReport(
    val gapType: KnowledgeGapType,
    val originalQuery: String,
    val expandedQuery: String,
    val summary: String,
    val missingSubTopics: List<String> = emptyList(),
    val affectedDomains: List<KnowledgeDomain> = emptyList(),
    val recommendedSourceTypes: List<SourceReliabilityTier> = emptyList(),
    val researchHandoffPlan: ResearchPlan? = null,
    val shouldSuggestIngestOrResearch: Boolean = false,
    val detectedAtMillis: Long = System.currentTimeMillis()
)

data class LiveConnectorAdapterDescriptor(
    val adapterId: String,
    val displayName: String,
    val category: LiveFeedCategory,
    val status: LiveFeedStatus = LiveFeedStatus.NOT_CONNECTED,
    val statusDetail: String = "NOT_CONNECTED: Cloud connector endpoint & credentials are not configured.",
    val supportsAutoStorage: Boolean = false,
    val provenanceRequirement: String = "Requires explicit URL/source provenance, license check, PII scrub, and owner approval before indexing.",
    val linkedResearchDomains: List<String> = emptyList(),
    val registeredCountForOwner: Int = 0
)

data class RagEvaluationCaseResult(
    val caseId: String,
    val query: String,
    val language: String,
    val precisionAtK: Double,
    val recallAtK: Double,
    val reciprocalRank: Double,
    val ndcgAtK: Double,
    val citationCorrectness: Double,
    val evidenceCoverage: Double,
    val contradictionDetected: Boolean? = null,
    val latencyMs: Long
)

data class RagEvaluationReport(
    val evalId: String,
    val evaluatedAtMillis: Long,
    val suiteName: String,
    val k: Int,
    val totalCases: Int,
    val approvedDocumentsCount: Int,
    val approvedChunksCount: Int,
    val embeddingProviderStatus: EmbeddingProviderStatus,
    val precisionAtK: Double,
    val recallAtK: Double,
    val mrr: Double,
    val ndcgAtK: Double,
    val citationCorrectnessRate: Double,
    val evidenceCoverageRate: Double,
    val contradictionDetectionRate: Double,
    val crossLanguageRecall: Double,
    val medianLatencyMs: Long,
    val totalLatencyMs: Long,
    val notes: String,
    val caseResults: List<RagEvaluationCaseResult> = emptyList()
)

data class KnowledgeIntelligenceUiState(
    val embeddingStatus: EmbeddingProviderStatus = EmbeddingProviderStatus.EMBEDDING_PROVIDER_NOT_CONFIGURED,
    val embeddingStatusMessage: String = UnconfiguredEmbeddingProvider.statusReason,
    val retrievalConfig: RagRetrievalConfig = RagRetrievalConfig(),
    val approvedDocsCount: Int = 0,
    val approvedChunksCount: Int = 0,
    val crossLanguageStatus: String = "Active (English, Hindi, Hinglish + Scientific Terms)",
    val lastRetrievalDiagnostics: RetrievalDiagnosticsSummary? = null,
    val lastReasoningReport: KnowledgeReasoningReport? = null,
    val detectedKnowledgeGaps: List<KnowledgeGapReport> = emptyList(),
    val connectorAdapters: List<LiveConnectorAdapterDescriptor> = emptyList(),
    val latestEvaluationReport: RagEvaluationReport? = null,
    val isEvaluating: Boolean = false
)
