package com.example.domain.knowledge.intel

import com.example.data.model.MemoryItem
import com.example.domain.assistant.AssistantExecutionResult
import com.example.domain.assistant.PersonalAssistantCoordinator
import com.example.domain.knowledge.SemanticKnowledgeRetriever.LibraryIndexedChunk
import com.example.domain.knowledge.rag.EmbeddingProvider
import com.example.domain.knowledge.rag.EmbeddingProviderStatus
import com.example.domain.knowledge.rag.HybridRagEngine
import com.example.domain.knowledge.rag.MultiDocumentReasoningEngine
import com.example.domain.knowledge.studio.KnowledgeApprovalStatus
import com.example.domain.knowledge.studio.KnowledgeStudioManager
import com.example.domain.knowledge.studio.KnowledgeStudioUiState
import com.example.domain.research.ResearchIntelligenceCoordinator
import com.example.domain.research.ResearchTaskSession
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest

/**
 * Phase 43 Unified Knowledge & Research Intelligence Coordinator.
 *
 * Unifies Phase 32 Knowledge Studio, Phase 33 approved Memories, Phase 37 Research Intelligence,
 * Phase 42 Personal Assistant suggestions, and Phase 43 graph / quality / sanitization / benchmark
 * layers WITHOUT introducing any duplicate database or modifying Room v16.
 */
class UnifiedKnowledgeCoordinator(
    private val knowledgeStudioManager: KnowledgeStudioManager,
    private val researchCoordinator: ResearchIntelligenceCoordinator,
    private val assistantCoordinator: PersonalAssistantCoordinator? = null,
    private val clockMillisProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val _graphSnapshot = MutableStateFlow<KnowledgeGraphSnapshot?>(null)
    val graphSnapshot: StateFlow<KnowledgeGraphSnapshot?> = _graphSnapshot.asStateFlow()

    private val _qualityReport = MutableStateFlow<KnowledgeCorpusQualityReport?>(null)
    val qualityReport: StateFlow<KnowledgeCorpusQualityReport?> = _qualityReport.asStateFlow()

    private val _pendingActionSuggestions = MutableStateFlow<List<KnowledgeActionSuggestion>>(emptyList())
    val pendingActionSuggestions: StateFlow<List<KnowledgeActionSuggestion>> = _pendingActionSuggestions.asStateFlow()

    private val _lastBenchmarkDev = MutableStateFlow<KnowledgeBenchmarkReport?>(null)
    val lastBenchmarkDev: StateFlow<KnowledgeBenchmarkReport?> = _lastBenchmarkDev.asStateFlow()

    private val _lastBenchmarkHeldOut = MutableStateFlow<KnowledgeBenchmarkReport?>(null)
    val lastBenchmarkHeldOut: StateFlow<KnowledgeBenchmarkReport?> = _lastBenchmarkHeldOut.asStateFlow()

    private val _diagnostics = MutableStateFlow(UnifiedKnowledgeDiagnosticsSnapshot())
    val diagnostics: StateFlow<UnifiedKnowledgeDiagnosticsSnapshot> = _diagnostics.asStateFlow()

    private var cumulativeInjectionsNeutralized: Int = 0
    private var lastFailureRedacted: String? = null

    private fun hashOwner(ownerId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(ownerId.toByteArray())
        return digest.take(4).joinToString("") { "%02x".format(it) }
    }

    fun refresh(
        ownerId: String = knowledgeStudioManager.uiState.value.activeOwnerId,
        approvedMemories: List<MemoryItem> = emptyList(),
        embeddingProvider: EmbeddingProvider = HybridRagEngine.getEmbeddingProvider()
    ) {
        val safeOwner = ownerId.ifBlank { "local_user" }
        try {
            val studioState: KnowledgeStudioUiState = knowledgeStudioManager.uiState.value
            val ownerDocs = studioState.documents.filter { it.ownerId == safeOwner }
            val ownerChunksMap = studioState.chunksByDocId.mapValues { (_, list) ->
                list.filter { it.ownerId == safeOwner }
            }
            val ownerJobs = studioState.jobs.filter { it.ownerId == safeOwner }
            val ownerResearch: List<ResearchTaskSession> = researchCoordinator.diagnostics.value
                .recentSessions
                .filter { it.ownerUid == safeOwner }

            // Build lightweight contradiction hints from approved chunks via existing Phase 32 detector
            val indexedChunks = toIndexedChunks(studioState, safeOwner)
            val pseudoMatches = indexedChunks.take(40).map { chunk ->
                com.example.domain.knowledge.SemanticKnowledgeRetriever.LibraryRetrievalMatch(
                    chunk = chunk,
                    score = 0.5f,
                    matchedTerms = emptyList(),
                    attributionLine = "${chunk.documentTitle} — ${chunk.sourceLabel}"
                )
            }
            val contradictions = if (pseudoMatches.size >= 2) {
                MultiDocumentReasoningEngine.detectContradictionsAcrossDocuments(pseudoMatches)
            } else emptyList()

            val graph = KnowledgeGraphBuilder.buildSnapshot(
                ownerId = safeOwner,
                documents = ownerDocs,
                chunksByDocId = ownerChunksMap,
                approvedMemories = approvedMemories.filter { it.ownerId == safeOwner },
                researchSessions = ownerResearch,
                contradictions = contradictions,
                nowMillis = clockMillisProvider()
            )
            val quality = KnowledgeQualityAuditor.auditCorpus(
                ownerId = safeOwner,
                documents = ownerDocs,
                chunksByDocId = ownerChunksMap,
                jobs = ownerJobs,
                contradictions = contradictions,
                nowMillis = clockMillisProvider()
            )
            val suggestions = KnowledgeAssistantBridge.generateSuggestions(
                ownerId = safeOwner,
                documents = ownerDocs,
                researchSessions = ownerResearch,
                graphSnapshot = graph
            )

            _graphSnapshot.value = graph
            _qualityReport.value = quality
            _pendingActionSuggestions.value = suggestions

            val capState = KnowledgeCapabilityState.fromEmbeddingStatus(embeddingProvider.status)
            val mode = if (embeddingProvider.status == EmbeddingProviderStatus.AVAILABLE_VERIFIED) {
                RetrievalModeLabel.HYBRID
            } else {
                RetrievalModeLabel.KEYWORD_ONLY
            }

            val devReport = _lastBenchmarkDev.value
            val heldReport = _lastBenchmarkHeldOut.value

            _diagnostics.value = UnifiedKnowledgeDiagnosticsSnapshot(
                ownerIdHash = hashOwner(safeOwner),
                roomSchemaPreservedV16 = true,
                totalDocuments = ownerDocs.size,
                approvedDocuments = ownerDocs.count { it.approvalStatus == KnowledgeApprovalStatus.APPROVED },
                pendingDocuments = ownerDocs.count { it.approvalStatus == KnowledgeApprovalStatus.PENDING_APPROVAL },
                failedIngestions = quality.failedIngestionCount,
                totalChunks = ownerChunksMap.values.sumOf { it.size },
                publishedChunks = ownerChunksMap.values.sumOf { list -> list.count { it.isPublishedToIndex } },
                collectionsCount = studioState.collections.count { it.ownerId == safeOwner },
                embeddingCapability = capState,
                retrievalMode = mode,
                researchSessionsCount = ownerResearch.size,
                graphNodeCount = graph.nodes.size,
                graphEdgeCount = graph.edges.size,
                graphGapCount = graph.knowledgeGapTopics.size,
                qualityAverageScore = quality.averageQualityScore,
                staleRevalidationCount = quality.staleRevalidationCandidatesCount,
                contradictionCount = contradictions.size,
                injectionNeutralizedCount = cumulativeInjectionsNeutralized,
                devBenchmarkPassed = devReport?.passedCases ?: 0,
                devBenchmarkTotal = devReport?.totalCases ?: 0,
                heldOutBenchmarkPassed = heldReport?.passedCases ?: 0,
                heldOutBenchmarkTotal = heldReport?.totalCases ?: 0,
                lastFailureRedacted = lastFailureRedacted,
                semanticSearchVerified = embeddingProvider.status == EmbeddingProviderStatus.AVAILABLE_VERIFIED
            )
        } catch (t: Throwable) {
            lastFailureRedacted = RetrievedContentSanitizer.sanitize(t.message ?: "Refresh failed", maxChars = 160).sanitizedText
            _diagnostics.value = _diagnostics.value.copy(lastFailureRedacted = lastFailureRedacted)
        }
    }

    suspend fun groundChatTurn(
        query: String,
        ownerId: String = knowledgeStudioManager.uiState.value.activeOwnerId,
        embeddingProvider: EmbeddingProvider = HybridRagEngine.getEmbeddingProvider()
    ): GroundedConversationPacket {
        val safeOwner = ownerId.ifBlank { "local_user" }
        val studioState = knowledgeStudioManager.uiState.value
        val ownerResearch = researchCoordinator.diagnostics.value.recentSessions.filter { it.ownerUid == safeOwner }
        val packet = KnowledgeChatGrounder.preparePacket(
            query = query,
            ownerId = safeOwner,
            documents = studioState.documents,
            indexedChunks = toIndexedChunks(studioState, safeOwner),
            researchSessions = ownerResearch,
            embeddingProvider = embeddingProvider
        )
        if (packet.injectionPatternsNeutralized > 0) {
            cumulativeInjectionsNeutralized += packet.injectionPatternsNeutralized
            _diagnostics.value = _diagnostics.value.copy(injectionNeutralizedCount = cumulativeInjectionsNeutralized)
        }
        return packet
    }

    suspend fun runBenchmarks(
        embeddingProvider: EmbeddingProvider = HybridRagEngine.getEmbeddingProvider()
    ): Pair<KnowledgeBenchmarkReport, KnowledgeBenchmarkReport> {
        val dev = KnowledgeBenchmarkRunner.runSuite(KnowledgeBenchmarkSplit.DEV, embeddingProvider)
        val heldOut = KnowledgeBenchmarkRunner.runSuite(KnowledgeBenchmarkSplit.HELD_OUT, embeddingProvider)
        _lastBenchmarkDev.value = dev
        _lastBenchmarkHeldOut.value = heldOut
        _diagnostics.value = _diagnostics.value.copy(
            devBenchmarkPassed = dev.passedCases,
            devBenchmarkTotal = dev.totalCases,
            heldOutBenchmarkPassed = heldOut.passedCases,
            heldOutBenchmarkTotal = heldOut.totalCases,
            embeddingCapability = dev.embeddingCapability,
            retrievalMode = dev.retrievalMode,
            semanticSearchVerified = dev.semanticMetricAvailable
        )
        return dev to heldOut
    }

    suspend fun acceptSuggestionAsTask(
        suggestionId: String,
        userConfirmed: Boolean,
        ownerId: String = knowledgeStudioManager.uiState.value.activeOwnerId,
        dueTimeEpochMillis: Long? = null
    ): AssistantExecutionResult {
        val coordinator = assistantCoordinator
            ?: return AssistantExecutionResult(
                isSuccess = false,
                message = "Personal Assistant coordinator is unavailable.",
                lifecycle = com.example.domain.assistant.AssistantActionLifecycle.FAILED
            )
        val suggestion = _pendingActionSuggestions.value.firstOrNull { it.id == suggestionId }
            ?: return AssistantExecutionResult(
                isSuccess = false,
                message = "Suggestion not found or expired.",
                lifecycle = com.example.domain.assistant.AssistantActionLifecycle.FAILED
            )
        val result = KnowledgeAssistantBridge.acceptSuggestionAsTask(
            suggestion = suggestion,
            userConfirmed = userConfirmed,
            assistantCoordinator = coordinator,
            ownerId = ownerId,
            dueTimeEpochMillis = dueTimeEpochMillis
        )
        if (result.isSuccess) {
            _pendingActionSuggestions.value = _pendingActionSuggestions.value.filterNot { it.id == suggestionId }
        }
        return result
    }

    fun dismissSuggestion(suggestionId: String) {
        _pendingActionSuggestions.value = _pendingActionSuggestions.value.filterNot { it.id == suggestionId }
    }

    private fun toIndexedChunks(
        studioState: KnowledgeStudioUiState,
        ownerId: String
    ): List<LibraryIndexedChunk> {
        val docsById = studioState.documents.filter { it.ownerId == ownerId }.associateBy { it.docId }
        val result = mutableListOf<LibraryIndexedChunk>()
        for ((docId, chunks) in studioState.chunksByDocId) {
            val doc = docsById[docId] ?: continue
            for (c in chunks) {
                if (c.ownerId != ownerId || !c.isPublishedToIndex) continue
                result.add(
                    LibraryIndexedChunk(
                        chunkId = c.chunkId,
                        docId = c.docId,
                        ownerId = c.ownerId,
                        sectionTitle = c.sectionTitle,
                        content = c.content,
                        contentHashSha256 = c.contentHashSha256,
                        domainTitle = c.domainTitle,
                        mappedDomain = c.mappedKnowledgeDomain,
                        language = c.language,
                        sourceLabel = c.sourceLabel,
                        authorOrPublisher = c.authorOrPublisher,
                        publicationDate = c.publicationDate,
                        importDateMillis = c.importDateMillis,
                        keywords = c.keywords,
                        confidenceScore = c.confidenceScore,
                        reliabilityScore = c.reliabilityScore,
                        isApprovedAndPublished = c.isPublishedToIndex && c.approvalStatus == KnowledgeApprovalStatus.APPROVED,
                        documentTitle = doc.title,
                        ordinal = c.ordinal,
                        parentSummaryExcerpt = doc.summaryExcerpt.takeIf { it.isNotBlank() },
                        collectionId = doc.datasetId.ifBlank { "general_library" }
                    )
                )
            }
        }
        return result
    }
}
