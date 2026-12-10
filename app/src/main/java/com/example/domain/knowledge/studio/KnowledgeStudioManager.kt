package com.example.domain.knowledge.studio

import android.content.Context
import android.net.Uri
import com.example.data.local.KnowledgeStudioDao
import com.example.data.local.TrainingLabDao
import com.example.data.model.AuthState
import com.example.data.model.KnowledgeChunkEntity
import com.example.data.model.KnowledgeDocumentEntity
import com.example.data.model.KnowledgeIngestionJobEntity
import com.example.data.model.LiveInfoSourceEntity
import com.example.data.model.TrainingAuditEventEntity
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import com.example.domain.training.AuditOutcome
import com.example.domain.training.DatasetFormat
import com.example.domain.training.PrivacyClassification
import com.example.domain.training.TrainingActionOutcome
import com.example.domain.training.TrainingAuditEvent
import com.example.domain.training.TrainingRole
import com.example.domain.training.TrainingSecurityPolicy
import com.example.domain.knowledge.rag.HybridRagEngine
import com.example.domain.knowledge.rag.KnowledgeGapReport
import com.example.domain.knowledge.rag.KnowledgeGapType
import com.example.domain.knowledge.rag.KnowledgeIntelligenceUiState
import com.example.domain.knowledge.rag.KnowledgeReasoningReport
import com.example.domain.knowledge.rag.LiveConnectorRegistry
import com.example.domain.knowledge.rag.RagEvaluationEngine
import com.example.domain.knowledge.rag.RagEvaluationReport
import com.example.domain.knowledge.rag.RagRetrievalConfig
import com.example.domain.knowledge.rag.RetrievalDiagnosticsSummary
import com.example.domain.knowledge.rag.UnconfiguredEmbeddingProvider
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import com.example.domain.knowledge.rag.EmbeddingProviderStatus
import org.json.JSONArray
import org.json.JSONObject
import kotlin.coroutines.coroutineContext

data class KnowledgeStudioUiState(
    val isLoading: Boolean = false,
    val authState: AuthState = AuthState.Guest,
    val activeOwnerId: String = "local_user",
    val role: TrainingRole = TrainingRole.GUEST_READ_ONLY,
    val isNetworkOnline: Boolean = false,
    val documents: List<KnowledgeDocumentRecord> = emptyList(),
    val chunksByDocId: Map<String, List<KnowledgeChunkRecord>> = emptyMap(),
    val jobs: List<KnowledgeIngestionJobRecord> = emptyList(),
    val liveSources: List<LiveInfoSourceRecord> = emptyList(),
    val stats: KnowledgeStudioStats = KnowledgeStudioStats(),
    val searchQuery: String = "",
    val selectedDomainFilter: String = "All",
    val selectedLanguageFilter: String = "All",
    val searchResults: List<KnowledgeLibrarySearchResult> = emptyList(),
    val latestExportBundle: TrainingExportBundle? = null,
    val lastBanner: String? = null,
    val isLastBannerError: Boolean = false,
    val intelligence: KnowledgeIntelligenceUiState = KnowledgeIntelligenceUiState(),
    val collections: List<KnowledgeCollectionRecord> = emptyList(),
    val selectedCollectionFilter: String = "All",
    val libraryHealthState: KnowledgeLibraryHealthState = KnowledgeLibraryHealthState.EMPTY,
    val retrievalMode: KnowledgeRetrievalMode = KnowledgeRetrievalMode.KEYWORD_ONLY,
    val lastIndexAudit: KnowledgeIndexAuditSummary? = null
)

/**
 * Stateful coordinator for Phase 25 Knowledge & Dataset Studio.
 * Handles document acquisition, observable 12-stage processing, owner-scoped storage quotas,
 * approval/publication gating into [SemanticKnowledgeRetriever], secure deletion,
 * live-source adapter scaffolds (honestly NOT_CONNECTED), and JSONL training exports.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class KnowledgeStudioManager(
    private val context: Context,
    private val knowledgeDao: KnowledgeStudioDao,
    private val trainingDao: TrainingLabDao,
    private val authStateFlow: StateFlow<AuthState>,
    private val isOnlineFlow: StateFlow<Boolean>,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    parentScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
    private val stageDelayMs: Long = 0L
) {
    companion object {
        const val DEFAULT_OWNER_STORAGE_QUOTA_BYTES: Long = 100L * 1024L * 1024L
        const val DEFAULT_COLLECTION_ID: String = "general_library"
        const val DEFAULT_COLLECTION_NAME: String = "General Library"
        private const val COLLECTIONS_PREFS_NAME = "yuzin_knowledge_collections_v1"
    }

    private val managerJob = SupervisorJob(parentScope.coroutineContext[Job])
    private val scope = CoroutineScope(parentScope.coroutineContext + managerJob)

    private val activePipelineJobs = ConcurrentHashMap<String, Job>()
    private val retryBytePayloads = ConcurrentHashMap<String, RetryPayload>()
    private val retryUriPayloads = ConcurrentHashMap<String, RetryUriPayload>()
    private val collectionPrefs by lazy {
        context.getSharedPreferences(COLLECTIONS_PREFS_NAME, Context.MODE_PRIVATE)
    }

    private val _searchQuery = MutableStateFlow("")
    private val _selectedDomain = MutableStateFlow("All")
    private val _selectedLanguage = MutableStateFlow("All")
    private val _selectedCollection = MutableStateFlow("All")
    private val _collectionsVersion = MutableStateFlow(0L)
    private val _lastIndexAuditByOwner = MutableStateFlow<Map<String, KnowledgeIndexAuditSummary>>(emptyMap())
    private val _latestExport = MutableStateFlow<TrainingExportBundle?>(null)
    private val _banner = MutableStateFlow<Pair<String?, Boolean>>(null to false)

    private val _ragConfig = MutableStateFlow(HybridRagEngine.getConfig())
    private val _latestEvalReport = MutableStateFlow<RagEvaluationReport?>(null)
    private val _knowledgeGapsByOwner = MutableStateFlow<Map<String, List<KnowledgeGapReport>>>(emptyMap())
    private val _lastTurnIntelByOwner = MutableStateFlow<Map<String, Pair<RetrievalDiagnosticsSummary?, KnowledgeReasoningReport?>>>(emptyMap())
    private val _isEvaluating = MutableStateFlow(false)

    private val activeOwnerFlow: StateFlow<String> = authStateFlow
        .map { state -> (state as? AuthState.SignedIn)?.uid ?: "local_user" }
        .stateIn(scope, SharingStarted.Eagerly, (authStateFlow.value as? AuthState.SignedIn)?.uid ?: "local_user")

    private val documentsFlow = activeOwnerFlow.flatMapLatest { owner ->
        knowledgeDao.observeDocumentsForOwner(owner).map { rows -> rows.map { it.toDomain() } }
    }

    private val chunksFlow = activeOwnerFlow.flatMapLatest { owner ->
        knowledgeDao.observeChunksForOwner(owner).map { rows -> rows.map { it.toDomain() } }
    }

    private val jobsFlow = activeOwnerFlow.flatMapLatest { owner ->
        knowledgeDao.observeJobsForOwner(owner).map { rows -> rows.map { it.toDomain() } }
    }

    private val liveSourcesFlow = activeOwnerFlow.flatMapLatest { owner ->
        knowledgeDao.observeLiveSourcesForOwner(owner).map { rows -> rows.map { it.toDomain() } }
    }

    private val dataFlow = combine(
        documentsFlow,
        chunksFlow,
        jobsFlow,
        liveSourcesFlow
    ) { docs, chunks, jobs, sources ->
        StudioEntities(docs, chunks, jobs, sources)
    }

    private val collectionFilterFlow = combine(
        _searchQuery,
        _selectedDomain,
        _selectedLanguage,
        _selectedCollection
    ) { q, dom, lang, col ->
        QuadFilters(q, dom, lang, col)
    }

    private val filterFlow = combine(
        collectionFilterFlow,
        _latestExport,
        _banner,
        _collectionsVersion,
        _lastIndexAuditByOwner
    ) { qf, export, banner, colVer, auditMap ->
        StudioFilters(qf.query, qf.domain, qf.language, qf.collection, export, banner, colVer, auditMap)
    }

    private val intelligenceBundleFlow = combine(
        _ragConfig,
        _latestEvalReport,
        _knowledgeGapsByOwner,
        _lastTurnIntelByOwner,
        _isEvaluating
    ) { cfg, eval, gaps, turnIntel, evaluating ->
        IntelligenceInputs(cfg, eval, gaps, turnIntel, evaluating)
    }

    private val mergedMetaFlow = combine(filterFlow, intelligenceBundleFlow) { f, i -> f to i }

    val uiState: StateFlow<KnowledgeStudioUiState> = combine(
        authStateFlow,
        isOnlineFlow,
        dataFlow,
        mergedMetaFlow
    ) { auth, online, data, metaPair ->
        val (filters, intel) = metaPair
        val ownerId = (auth as? AuthState.SignedIn)?.uid ?: "local_user"
        val role = TrainingSecurityPolicy.resolveRole(auth)
        val docMap = data.documents.associateBy { it.docId }
        val chunksByDoc = data.chunks.groupBy { it.docId }
        val publishedChunks = data.chunks.filter {
            it.isPublishedToIndex && it.approvalStatus == KnowledgeApprovalStatus.APPROVED && it.ownerId == ownerId
        }
        syncRetrieverForOwner(ownerId, docMap, publishedChunks)

        val collections = buildOwnerCollections(ownerId, data.documents)
        val searchResults = performSearch(
            query = filters.query,
            domainFilter = filters.domain,
            languageFilter = filters.language,
            collectionFilter = filters.collection,
            ownerId = ownerId,
            docMap = docMap,
            publishedChunks = publishedChunks
        )

        val approvedDocsCount = data.documents.count { it.approvalStatus == KnowledgeApprovalStatus.APPROVED }
        val activeQueueCount = data.jobs.count { !it.status.isTerminal }
        val failedQueueCount = data.jobs.count { it.status == PipelineJobStatus.FAILED }
        val stats = KnowledgeStudioStats(
            totalDocuments = data.documents.size,
            approvedDocuments = approvedDocsCount,
            pendingDocuments = data.documents.count { it.approvalStatus == KnowledgeApprovalStatus.PENDING_APPROVAL },
            rejectedDocuments = data.documents.count { it.approvalStatus == KnowledgeApprovalStatus.REJECTED },
            totalChunks = data.chunks.size,
            publishedChunks = publishedChunks.size,
            duplicateDocumentsCount = data.documents.count { it.duplicateOfDocId != null },
            activeQueueJobs = activeQueueCount,
            failedQueueJobs = failedQueueCount,
            liveSourcesCount = data.liveSources.size,
            storedSourceBytes = data.documents.sumOf { it.fileSizeBytes },
            storedLibraryTextBytes = data.chunks.sumOf { it.content.length.toLong() },
            storageQuotaBytes = DEFAULT_OWNER_STORAGE_QUOTA_BYTES,
            collectionsCount = collections.size
        )

        val libraryHealthState = when {
            activeQueueCount > 0 -> KnowledgeLibraryHealthState.PROCESSING
            data.documents.isEmpty() && failedQueueCount > 0 -> KnowledgeLibraryHealthState.FAILED
            data.documents.isEmpty() -> KnowledgeLibraryHealthState.EMPTY
            approvedDocsCount > 0 && approvedDocsCount == data.documents.size && publishedChunks.isNotEmpty() ->
                KnowledgeLibraryHealthState.INDEXED
            approvedDocsCount == 0 && data.documents.all { it.approvalStatus == KnowledgeApprovalStatus.REJECTED } ->
                KnowledgeLibraryHealthState.FAILED
            else -> KnowledgeLibraryHealthState.PARTIALLY_INDEXED
        }

        val provider = HybridRagEngine.getEmbeddingProvider()
        val retrievalMode = if (provider.status == EmbeddingProviderStatus.AVAILABLE_VERIFIED) {
            KnowledgeRetrievalMode.HYBRID_READY
        } else {
            KnowledgeRetrievalMode.KEYWORD_ONLY
        }
        val lastPair = intel.turnIntelByOwner[ownerId]
        val intelligenceState = KnowledgeIntelligenceUiState(
            embeddingStatus = provider.status,
            embeddingStatusMessage = provider.statusReason,
            retrievalConfig = intel.config,
            approvedDocsCount = approvedDocsCount,
            approvedChunksCount = publishedChunks.size,
            crossLanguageStatus = if (intel.config.enableMultilingualExpansion) {
                "Active (English, Hindi, Hinglish + Scientific Terms)"
            } else {
                "Multilingual Expansion Paused (Exact Lexical Only)"
            },
            lastRetrievalDiagnostics = lastPair?.first,
            lastReasoningReport = lastPair?.second,
            detectedKnowledgeGaps = intel.gapsByOwner[ownerId].orEmpty(),
            connectorAdapters = LiveConnectorRegistry.buildAdapterDescriptors(data.liveSources),
            latestEvaluationReport = intel.evalReport,
            isEvaluating = intel.isEvaluating
        )

        KnowledgeStudioUiState(
            isLoading = false,
            authState = auth,
            activeOwnerId = ownerId,
            role = role,
            isNetworkOnline = online,
            documents = data.documents,
            chunksByDocId = chunksByDoc,
            jobs = data.jobs,
            liveSources = data.liveSources,
            stats = stats,
            searchQuery = filters.query,
            selectedDomainFilter = filters.domain,
            selectedLanguageFilter = filters.language,
            searchResults = searchResults,
            latestExportBundle = filters.latestExport,
            lastBanner = filters.banner.first,
            isLastBannerError = filters.banner.second,
            intelligence = intelligenceState,
            collections = collections,
            selectedCollectionFilter = filters.collection,
            libraryHealthState = libraryHealthState,
            retrievalMode = retrievalMode,
            lastIndexAudit = filters.auditByOwner[ownerId]
        )
    }.stateIn(scope, SharingStarted.Eagerly, KnowledgeStudioUiState())

    fun shutdown() {
        activePipelineJobs.values.forEach { it.cancel() }
        activePipelineJobs.clear()
        retryBytePayloads.clear()
        retryUriPayloads.clear()
        SemanticKnowledgeRetriever.clearApprovedLibraryChunks()
        managerJob.cancel()
    }

    fun clearBanner() {
        _banner.value = null to false
    }

    suspend fun updateRagConfig(config: RagRetrievalConfig): TrainingActionOutcome {
        val signedIn = requireSignedInOrOutcome("update RAG retrieval settings") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required. Guest mode is read-only."
        )
        val normalized = config.normalized()
        HybridRagEngine.updateConfig(normalized)
        _ragConfig.value = normalized
        recordAudit(
            actorUid = signedIn.uid,
            role = TrainingSecurityPolicy.resolveRole(signedIn),
            action = "RAG_CONFIG_UPDATE",
            targetId = "rag_config",
            outcome = AuditOutcome.ALLOWED,
            reason = "Updated RAG config: topK=${normalized.topK}, rrf=${normalized.useReciprocalRankFusion}, parentChild=${normalized.includeParentChildContext}"
        )
        postBanner("Updated retrieval settings (Top-${normalized.topK}, RRF=${normalized.useReciprocalRankFusion}).", isError = false)
        return TrainingActionOutcome.Success("Updated RAG settings")
    }

    suspend fun runKnowledgeIntelligenceEvaluation(): RagEvaluationReport? {
        val signedIn = requireSignedInOrOutcome("run RAG intelligence evaluation") ?: return null
        if (_isEvaluating.value) return _latestEvalReport.value
        _isEvaluating.value = true
        return try {
            val report = RagEvaluationEngine.evaluateOwnerLibraryOrDiagnosticSuite(
                ownerId = signedIn.uid,
                config = _ragConfig.value
            )
            _latestEvalReport.value = report
            recordAudit(
                actorUid = signedIn.uid,
                role = TrainingSecurityPolicy.resolveRole(signedIn),
                action = "RAG_EVALUATION_RUN",
                targetId = report.evalId,
                outcome = AuditOutcome.ALLOWED,
                reason = "Ran ${report.suiteName}: P@K=${"%.2f".format(Locale.US, report.precisionAtK)}, MRR=${"%.2f".format(Locale.US, report.mrr)}, NDCG=${"%.2f".format(Locale.US, report.ndcgAtK)}"
            )
            postBanner(
                "RAG Evaluation complete: P@${report.k}=${"%.2f".format(Locale.US, report.precisionAtK)}, MRR=${"%.2f".format(Locale.US, report.mrr)} (${report.medianLatencyMs}ms)",
                isError = false
            )
            report
        } finally {
            _isEvaluating.value = false
        }
    }

    fun recordTurnIntelligence(
        ownerId: String,
        diagnostics: RetrievalDiagnosticsSummary?,
        reasoningReport: KnowledgeReasoningReport?,
        gapReport: KnowledgeGapReport?
    ) {
        val safeOwner = ownerId.ifBlank { "local_user" }
        if (diagnostics != null || reasoningReport != null) {
            _lastTurnIntelByOwner.value = _lastTurnIntelByOwner.value + (safeOwner to (diagnostics to reasoningReport))
        }
        if (gapReport != null && gapReport.shouldSuggestIngestOrResearch && gapReport.gapType != KnowledgeGapType.NO_GAP_COVERED) {
            val existing = _knowledgeGapsByOwner.value[safeOwner].orEmpty()
            val updated = (listOf(gapReport) + existing.filterNot { it.expandedQuery.equals(gapReport.expandedQuery, ignoreCase = true) })
                .take(15)
            _knowledgeGapsByOwner.value = _knowledgeGapsByOwner.value + (safeOwner to updated)
        }
    }

    fun clearKnowledgeGaps(ownerId: String? = null) {
        val key = ownerId ?: activeOwnerFlow.value
        _knowledgeGapsByOwner.value = _knowledgeGapsByOwner.value - key
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun selectDomainFilter(domain: String) {
        _selectedDomain.value = domain
    }

    fun selectLanguageFilter(language: String) {
        _selectedLanguage.value = language
    }

    fun selectCollectionFilter(collectionId: String) {
        _selectedCollection.value = collectionId.ifBlank { "All" }
    }

    fun createCollection(name: String, description: String = ""): TrainingActionOutcome {
        val signedIn = requireSignedInOrPostError("create knowledge collections") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required to create collections."
        )
        val cleanName = name.trim()
        if (cleanName.length < 2) {
            val msg = "Collection name must be at least 2 characters."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }
        val existing = loadCollectionSpecsForOwner(signedIn.uid)
        if (cleanName.equals(DEFAULT_COLLECTION_NAME, ignoreCase = true) ||
            existing.any { it.name.equals(cleanName, ignoreCase = true) }
        ) {
            val msg = "Collection '$cleanName' already exists."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }
        val now = clockMillis()
        val id = "col_${UUID.randomUUID().toString().take(8)}"
        val updated = existing + StoredCollectionSpec(
            collectionId = id,
            name = cleanName.take(64),
            description = description.trim().take(200),
            createdAt = now,
            updatedAt = now
        )
        saveCollectionSpecsForOwner(signedIn.uid, updated)
        _collectionsVersion.value = now
        postBanner("Created collection '$cleanName'.", isError = false)
        return TrainingActionOutcome.Success("Collection created", affectedId = id)
    }

    fun renameCollection(
        collectionId: String,
        newName: String,
        newDescription: String? = null
    ): TrainingActionOutcome {
        val signedIn = requireSignedInOrPostError("rename knowledge collections") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required to rename collections."
        )
        if (collectionId == DEFAULT_COLLECTION_ID) {
            val msg = "Default collection '$DEFAULT_COLLECTION_NAME' cannot be renamed."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }
        val cleanName = newName.trim()
        if (cleanName.length < 2) {
            val msg = "Collection name must be at least 2 characters."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }
        val existing = loadCollectionSpecsForOwner(signedIn.uid)
        val target = existing.firstOrNull { it.collectionId == collectionId }
            ?: return TrainingActionOutcome.Failed("Collection not found.")
        val duplicate = existing.any { it.collectionId != collectionId && it.name.equals(cleanName, ignoreCase = true) }
        if (duplicate || cleanName.equals(DEFAULT_COLLECTION_NAME, ignoreCase = true)) {
            val msg = "Another collection named '$cleanName' already exists."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }
        val now = clockMillis()
        val updated = existing.map {
            if (it.collectionId == collectionId) {
                it.copy(
                    name = cleanName.take(64),
                    description = newDescription?.trim()?.take(200) ?: it.description,
                    updatedAt = now
                )
            } else it
        }
        saveCollectionSpecsForOwner(signedIn.uid, updated)
        _collectionsVersion.value = now
        postBanner("Renamed '${target.name}' to '$cleanName'.", isError = false)
        return TrainingActionOutcome.Success("Collection renamed", affectedId = collectionId)
    }

    suspend fun deleteCollection(
        collectionId: String,
        cascadeDeleteDocuments: Boolean = false
    ): TrainingActionOutcome {
        val signedIn = requireSignedInOrOutcome("delete knowledge collections") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required to delete collections."
        )
        if (collectionId == DEFAULT_COLLECTION_ID) {
            val msg = "Default collection '$DEFAULT_COLLECTION_NAME' cannot be deleted."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }
        val docsInCol = knowledgeDao.getDocumentsForOwnerSync(signedIn.uid)
            .map { it.toDomain() }
            .filter { it.datasetId == collectionId }
        val now = clockMillis()
        if (cascadeDeleteDocuments) {
            docsInCol.forEach { doc ->
                knowledgeDao.deleteChunksForDocument(doc.docId, signedIn.uid)
                knowledgeDao.deleteJobsForDocument(doc.docId, signedIn.uid)
                knowledgeDao.deleteDocumentById(doc.docId, signedIn.uid)
            }
        } else {
            docsInCol.forEach { doc ->
                knowledgeDao.upsertDocument(
                    KnowledgeDocumentEntity.fromDomain(
                        doc.copy(datasetId = DEFAULT_COLLECTION_ID, updatedAt = now)
                    )
                )
                val updatedChunks = knowledgeDao.getChunksForDocumentSync(doc.docId, signedIn.uid)
                    .map { ch ->
                        KnowledgeChunkEntity.fromDomain(
                            ch.toDomain().copy(datasetId = DEFAULT_COLLECTION_ID, updatedAt = now)
                        )
                    }
                if (updatedChunks.isNotEmpty()) {
                    knowledgeDao.upsertChunks(updatedChunks)
                }
            }
        }
        val remainingSpecs = loadCollectionSpecsForOwner(signedIn.uid).filterNot { it.collectionId == collectionId }
        saveCollectionSpecsForOwner(signedIn.uid, remainingSpecs)
        if (_selectedCollection.value == collectionId) {
            _selectedCollection.value = "All"
        }
        _collectionsVersion.value = now
        refreshPublishedIndexForOwner(signedIn.uid)
        val msg = if (cascadeDeleteDocuments) {
            "Deleted collection and securely wiped ${docsInCol.size} document(s)."
        } else {
            "Deleted collection; moved ${docsInCol.size} document(s) to $DEFAULT_COLLECTION_NAME."
        }
        recordAudit(signedIn.uid, TrainingSecurityPolicy.resolveRole(signedIn), "COLLECTION_DELETE", collectionId, AuditOutcome.ALLOWED, msg)
        postBanner(msg, isError = false)
        return TrainingActionOutcome.Success(msg)
    }

    suspend fun moveDocumentToCollection(docId: String, targetCollectionId: String): TrainingActionOutcome {
        val signedIn = requireSignedInOrOutcome("move documents between collections") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required."
        )
        val doc = knowledgeDao.getDocumentById(docId)?.toDomain()
            ?: return TrainingActionOutcome.Failed("Document not found.")
        if (doc.ownerId != signedIn.uid) {
            return TrainingActionOutcome.Denied("Cross-user access denied.")
        }
        val safeTarget = targetCollectionId.trim().ifBlank { DEFAULT_COLLECTION_ID }
        val now = clockMillis()
        knowledgeDao.upsertDocument(
            KnowledgeDocumentEntity.fromDomain(doc.copy(datasetId = safeTarget, updatedAt = now))
        )
        val chunks = knowledgeDao.getChunksForDocumentSync(docId, signedIn.uid)
            .map { KnowledgeChunkEntity.fromDomain(it.toDomain().copy(datasetId = safeTarget, updatedAt = now)) }
        if (chunks.isNotEmpty()) {
            knowledgeDao.upsertChunks(chunks)
        }
        _collectionsVersion.value = now
        refreshPublishedIndexForOwner(signedIn.uid)
        postBanner("Moved '${doc.title}' to collection '$safeTarget'.", isError = false)
        return TrainingActionOutcome.Success("Document moved")
    }

    /**
     * Launches asynchronous SAF URI ingestion with progress tracking, cancellation, and retry support.
     */
    fun launchIngestFromUri(
        uri: Uri,
        metadata: DocumentImportMetadataInput = DocumentImportMetadataInput(),
        explicitFileName: String? = null,
        explicitFormat: DatasetFormat? = null
    ): String? {
        val signedIn = requireSignedInOrPostError("ingest documents") ?: return null
        val jobId = "kjob_${UUID.randomUUID().toString().take(12)}"
        val docId = "kdoc_${UUID.randomUUID().toString().take(12)}"
        retryUriPayloads[jobId] = RetryUriPayload(uri, metadata, explicitFileName, explicitFormat, docId)

        val job = scope.launch {
            executeIngestion(
                ownerId = signedIn.uid,
                role = TrainingSecurityPolicy.resolveRole(signedIn),
                jobId = jobId,
                docId = docId,
                fileNameHint = explicitFileName ?: DocumentIngestionExtractor.resolveFileMetadata(context, uri).first,
                formatHint = explicitFormat ?: DatasetFormat.TXT,
                metadata = metadata,
                retryCount = 0
            ) {
                DocumentIngestionExtractor.extractFromUri(context, uri, explicitFileName, explicitFormat)
            }
        }
        activePipelineJobs[jobId] = job
        job.invokeOnCompletion { activePipelineJobs.remove(jobId) }
        return jobId
    }

    /**
     * Launches asynchronous byte-array ingestion. Returns jobId or null if denied.
     */
    fun launchIngestFromBytes(
        bytes: ByteArray,
        fileName: String,
        mimeType: String? = null,
        metadata: DocumentImportMetadataInput = DocumentImportMetadataInput(),
        explicitFormat: DatasetFormat? = null
    ): String? {
        val signedIn = requireSignedInOrPostError("ingest documents") ?: return null
        val jobId = "kjob_${UUID.randomUUID().toString().take(12)}"
        val docId = "kdoc_${UUID.randomUUID().toString().take(12)}"
        val detectedFmt = explicitFormat ?: DocumentIngestionExtractor.detectFormat(fileName, mimeType, bytes) ?: DatasetFormat.TXT
        retryBytePayloads[jobId] = RetryPayload(bytes, fileName, mimeType, metadata, explicitFormat, docId)

        val job = scope.launch {
            executeIngestion(
                ownerId = signedIn.uid,
                role = TrainingSecurityPolicy.resolveRole(signedIn),
                jobId = jobId,
                docId = docId,
                fileNameHint = fileName,
                formatHint = detectedFmt,
                metadata = metadata,
                retryCount = 0
            ) {
                DocumentIngestionExtractor.extractFromBytes(bytes, fileName, mimeType, explicitFormat)
            }
        }
        activePipelineJobs[jobId] = job
        job.invokeOnCompletion { activePipelineJobs.remove(jobId) }
        return jobId
    }

    /**
     * Deterministic suspend ingestion for tests and synchronous callers.
     */
    suspend fun ingestBytes(
        bytes: ByteArray,
        fileName: String,
        mimeType: String? = null,
        metadata: DocumentImportMetadataInput = DocumentImportMetadataInput(),
        explicitFormat: DatasetFormat? = null
    ): TrainingActionOutcome {
        val auth = authStateFlow.value
        val signedIn = auth as? AuthState.SignedIn ?: run {
            val msg = "Sign in with Google is required to ingest documents. Guest mode is read-only."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Denied(msg)
        }
        val jobId = "kjob_${UUID.randomUUID().toString().take(12)}"
        val docId = "kdoc_${UUID.randomUUID().toString().take(12)}"
        val detectedFmt = explicitFormat ?: DocumentIngestionExtractor.detectFormat(fileName, mimeType, bytes) ?: DatasetFormat.TXT
        retryBytePayloads[jobId] = RetryPayload(bytes, fileName, mimeType, metadata, explicitFormat, docId)

        return executeIngestion(
            ownerId = signedIn.uid,
            role = TrainingSecurityPolicy.resolveRole(signedIn),
            jobId = jobId,
            docId = docId,
            fileNameHint = fileName,
            formatHint = detectedFmt,
            metadata = metadata,
            retryCount = 0
        ) {
            DocumentIngestionExtractor.extractFromBytes(bytes, fileName, mimeType, explicitFormat)
        }
    }

    suspend fun ingestUri(
        uri: Uri,
        metadata: DocumentImportMetadataInput = DocumentImportMetadataInput(),
        explicitFileName: String? = null,
        explicitFormat: DatasetFormat? = null
    ): TrainingActionOutcome {
        val auth = authStateFlow.value
        val signedIn = auth as? AuthState.SignedIn ?: run {
            val msg = "Sign in with Google is required to ingest documents. Guest mode is read-only."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Denied(msg)
        }
        val jobId = "kjob_${UUID.randomUUID().toString().take(12)}"
        val docId = "kdoc_${UUID.randomUUID().toString().take(12)}"
        val resolvedName = explicitFileName ?: DocumentIngestionExtractor.resolveFileMetadata(context, uri).first
        val detectedFmt = explicitFormat ?: DatasetFormat.fromExtensionOrMime(resolvedName, null) ?: DatasetFormat.TXT
        retryUriPayloads[jobId] = RetryUriPayload(uri, metadata, explicitFileName, explicitFormat, docId)

        return executeIngestion(
            ownerId = signedIn.uid,
            role = TrainingSecurityPolicy.resolveRole(signedIn),
            jobId = jobId,
            docId = docId,
            fileNameHint = resolvedName,
            formatHint = detectedFmt,
            metadata = metadata,
            retryCount = 0
        ) {
            DocumentIngestionExtractor.extractFromUri(context, uri, explicitFileName, explicitFormat)
        }
    }

    suspend fun cancelIngestion(jobId: String): TrainingActionOutcome {
        val signedIn = requireSignedInOrOutcome("cancel ingestion jobs") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required to cancel ingestion jobs."
        )
        val existing = knowledgeDao.getJobById(jobId)?.toDomain()
            ?: return TrainingActionOutcome.Failed("Ingestion job not found.")
        if (existing.ownerId != signedIn.uid) {
            return TrainingActionOutcome.Denied("Cross-user access denied: job belongs to another account.")
        }
        if (existing.status.isTerminal) {
            return TrainingActionOutcome.Failed("Job '${existing.fileName}' is already ${existing.status.label}.")
        }
        activePipelineJobs[jobId]?.cancel()
        val now = clockMillis()
        val updatedStages = existing.stageStatuses.toMutableMap().apply {
            this[existing.currentStage] = "CANCELLED"
        }
        knowledgeDao.upsertJob(
            KnowledgeIngestionJobEntity.fromDomain(
                existing.copy(
                    status = PipelineJobStatus.CANCELLED,
                    stageStatuses = updatedStages,
                    errorMessage = "Cancelled by user.",
                    completedAt = now,
                    updatedAt = now
                )
            )
        )
        postBanner("Cancelled ingestion for '${existing.fileName}'.", isError = false)
        return TrainingActionOutcome.Success("Ingestion cancelled")
    }

    suspend fun retryIngestion(jobId: String): TrainingActionOutcome {
        val signedIn = requireSignedInOrOutcome("retry ingestion jobs") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required to retry ingestion jobs."
        )
        val existing = knowledgeDao.getJobById(jobId)?.toDomain()
            ?: return TrainingActionOutcome.Failed("Ingestion job not found.")
        if (existing.ownerId != signedIn.uid) {
            return TrainingActionOutcome.Denied("Cross-user access denied: job belongs to another account.")
        }
        val bytePayload = retryBytePayloads[jobId]
        val uriPayload = retryUriPayloads[jobId]
        if (bytePayload == null && uriPayload == null) {
            val msg = "Original source stream is no longer available in memory; re-select the document to retry."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }
        val role = TrainingSecurityPolicy.resolveRole(signedIn)
        return if (bytePayload != null) {
            executeIngestion(
                ownerId = signedIn.uid,
                role = role,
                jobId = jobId,
                docId = bytePayload.docId,
                fileNameHint = bytePayload.fileName,
                formatHint = bytePayload.explicitFormat
                    ?: DocumentIngestionExtractor.detectFormat(bytePayload.fileName, bytePayload.mimeType, bytePayload.bytes)
                    ?: DatasetFormat.TXT,
                metadata = bytePayload.metadata,
                retryCount = existing.retryCount + 1
            ) {
                DocumentIngestionExtractor.extractFromBytes(
                    bytes = bytePayload.bytes,
                    fileName = bytePayload.fileName,
                    mimeType = bytePayload.mimeType,
                    explicitFormat = bytePayload.explicitFormat
                )
            }
        } else {
            val up = uriPayload!!
            executeIngestion(
                ownerId = signedIn.uid,
                role = role,
                jobId = jobId,
                docId = up.docId,
                fileNameHint = existing.fileName,
                formatHint = existing.fileFormat,
                metadata = up.metadata,
                retryCount = existing.retryCount + 1
            ) {
                DocumentIngestionExtractor.extractFromUri(context, up.uri, up.explicitFileName, up.explicitFormat)
            }
        }
    }

    suspend fun reprocessDocument(docId: String): TrainingActionOutcome {
        val signedIn = requireSignedInOrOutcome("reprocess documents") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required to reprocess documents."
        )
        val doc = knowledgeDao.getDocumentById(docId)?.toDomain()
            ?: return TrainingActionOutcome.Failed("Document not found.")
        if (doc.ownerId != signedIn.uid) {
            return TrainingActionOutcome.Denied("Cross-user access denied: document belongs to another user.")
        }
        val existingChunks = knowledgeDao.getChunksForDocumentSync(docId, signedIn.uid).map { it.toDomain() }
        if (existingChunks.isEmpty() && doc.summaryExcerpt.isBlank()) {
            return TrainingActionOutcome.Failed("No extracted content available to reprocess; re-import document.")
        }
        val reconstructedText = existingChunks.sortedBy { it.ordinal }.joinToString("\n\n") {
            "${it.sectionTitle}\n${it.content}"
        }.ifBlank { doc.summaryExcerpt }

        val fakeExtraction = DocumentExtractionResult(
            success = true,
            detectedFormat = doc.fileFormat,
            fileName = doc.fileName,
            fileSizeBytes = doc.fileSizeBytes,
            contentHashSha256 = doc.contentHashSha256,
            rawExtractedText = reconstructedText,
            sections = existingChunks.map { ExtractedStructuredSection(it.sectionTitle, it.content) },
            recordCount = existingChunks.size.coerceAtLeast(1),
            extractedTitle = doc.title,
            extractedAuthor = doc.authorOrPublisher,
            extractedDate = doc.publicationDate
        )
        val now = clockMillis()
        val existingDocs = knowledgeDao.getDocumentsForOwnerSync(signedIn.uid).map { it.toDomain() }
        val approvedChunks = knowledgeDao.getPublishedChunksForOwnerSync(signedIn.uid)
            .map { it.toDomain() }
            .filter { it.docId != docId }

        val nextVersion = bumpSemanticVersion(doc.datasetVersion)
        val draft = KnowledgeProcessingPipeline.processExtractedDocument(
            docId = docId,
            ownerId = signedIn.uid,
            datasetId = doc.datasetId,
            datasetVersion = nextVersion,
            extraction = fakeExtraction,
            metadata = DocumentImportMetadataInput(
                title = doc.title,
                source = doc.source,
                authorOrPublisher = doc.authorOrPublisher,
                publicationDate = doc.publicationDate,
                license = doc.license,
                provenance = doc.provenance,
                domainOverride = doc.domainTitle,
                topicOverride = doc.topic,
                privacyClassification = doc.privacyClassification,
                privateConversationOptInConfirmed = doc.privateConversationOptInConfirmed,
                datasetId = doc.datasetId,
                datasetVersion = nextVersion
            ),
            existingDocsForOwner = existingDocs,
            existingApprovedChunks = approvedChunks,
            nowMillis = now
        )
        val hasBlocking = draft.validationIssues.any { it.severity == QualitySeverity.BLOCKING }
        val updatedDoc = doc.copy(
            datasetVersion = nextVersion,
            language = draft.detectedLanguage,
            domainTitle = draft.domainTitle,
            mappedKnowledgeDomain = draft.mappedKnowledgeDomain,
            topic = draft.topic,
            chunkCount = draft.chunks.size,
            qualityScore = draft.qualityScore,
            reliabilityTier = draft.reliabilityTier,
            validationIssues = draft.validationIssues,
            approvalStatus = if (hasBlocking) KnowledgeApprovalStatus.REJECTED else KnowledgeApprovalStatus.PENDING_APPROVAL,
            latestStage = PipelineStage.APPROVAL,
            pipelineStatus = PipelineJobStatus.COMPLETED,
            duplicateOfDocId = draft.duplicateOfDocId,
            duplicateSimilarity = draft.duplicateSimilarity,
            trainingExportEligible = draft.trainingExportEligible,
            updatedAt = now
        )
        knowledgeDao.deleteChunksForDocument(docId, signedIn.uid)
        knowledgeDao.upsertDocument(KnowledgeDocumentEntity.fromDomain(updatedDoc))
        knowledgeDao.upsertChunks(draft.chunks.map { KnowledgeChunkEntity.fromDomain(it) })
        refreshPublishedIndexForOwner(signedIn.uid)
        recordAudit(
            actorUid = signedIn.uid,
            role = TrainingSecurityPolicy.resolveRole(signedIn),
            action = "KNOWLEDGE_REPROCESS",
            targetId = docId,
            outcome = AuditOutcome.ALLOWED,
            reason = "Reprocessed '${doc.title}' to v$nextVersion (${draft.chunks.size} chunks; stale v${doc.datasetVersion} chunks removed)"
        )
        postBanner("Reprocessed '${doc.title}' (v$nextVersion). Review validation checks and re-approve when ready.", isError = false)
        return TrainingActionOutcome.Success("Document reprocessed")
    }

    suspend fun updateDocumentVersionBytes(
        docId: String,
        bytes: ByteArray,
        fileName: String,
        mimeType: String? = null,
        metadataOverride: DocumentImportMetadataInput? = null
    ): TrainingActionOutcome {
        val signedIn = requireSignedInOrOutcome("update document versions") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required to update documents."
        )
        val doc = knowledgeDao.getDocumentById(docId)?.toDomain()
            ?: return TrainingActionOutcome.Failed("Document not found.")
        if (doc.ownerId != signedIn.uid) {
            return TrainingActionOutcome.Denied("Cross-user access denied: document belongs to another account.")
        }
        val extraction = DocumentIngestionExtractor.extractFromBytes(bytes, fileName, mimeType)
        if (!extraction.success) {
            val err = extraction.errorMessage ?: "Version extraction failed."
            postBanner(err, isError = true)
            return TrainingActionOutcome.Failed(err)
        }
        val nextVersion = bumpSemanticVersion(doc.datasetVersion)
        val now = clockMillis()
        val existingDocs = knowledgeDao.getDocumentsForOwnerSync(signedIn.uid)
            .map { it.toDomain() }
            .filter { it.docId != docId }
        val existingApproved = knowledgeDao.getPublishedChunksForOwnerSync(signedIn.uid)
            .map { it.toDomain() }
            .filter { it.docId != docId }
        val meta = metadataOverride ?: DocumentImportMetadataInput(
            title = doc.title,
            source = doc.source,
            authorOrPublisher = doc.authorOrPublisher,
            publicationDate = doc.publicationDate,
            license = doc.license,
            provenance = doc.provenance,
            domainOverride = doc.domainTitle,
            topicOverride = doc.topic,
            privacyClassification = doc.privacyClassification,
            privateConversationOptInConfirmed = doc.privateConversationOptInConfirmed,
            datasetId = doc.datasetId,
            datasetVersion = nextVersion
        )
        val draft = KnowledgeProcessingPipeline.processExtractedDocument(
            docId = docId,
            ownerId = signedIn.uid,
            datasetId = doc.datasetId,
            datasetVersion = nextVersion,
            extraction = extraction,
            metadata = meta,
            existingDocsForOwner = existingDocs,
            existingApprovedChunks = existingApproved,
            nowMillis = now
        )
        val hasBlocking = draft.validationIssues.any { it.severity == QualitySeverity.BLOCKING }
        val updatedDoc = doc.copy(
            datasetVersion = nextVersion,
            fileFormat = extraction.detectedFormat ?: doc.fileFormat,
            fileName = extraction.fileName,
            fileSizeBytes = extraction.fileSizeBytes,
            contentHashSha256 = extraction.contentHashSha256,
            extractedCharCount = draft.cleanedText.length,
            chunkCount = draft.chunks.size,
            qualityScore = draft.qualityScore,
            reliabilityTier = draft.reliabilityTier,
            validationIssues = draft.validationIssues,
            approvalStatus = if (hasBlocking) KnowledgeApprovalStatus.REJECTED else KnowledgeApprovalStatus.PENDING_APPROVAL,
            latestStage = PipelineStage.APPROVAL,
            pipelineStatus = PipelineJobStatus.COMPLETED,
            duplicateOfDocId = draft.duplicateOfDocId,
            duplicateSimilarity = draft.duplicateSimilarity,
            trainingExportEligible = draft.trainingExportEligible,
            summaryExcerpt = draft.cleanedText.take(400),
            updatedAt = now
        )
        // Wipe old chunks cleanly before inserting new version chunks and refresh retriever
        knowledgeDao.deleteChunksForDocument(docId, signedIn.uid)
        knowledgeDao.upsertDocument(KnowledgeDocumentEntity.fromDomain(updatedDoc))
        knowledgeDao.upsertChunks(draft.chunks.map { KnowledgeChunkEntity.fromDomain(it) })
        refreshPublishedIndexForOwner(signedIn.uid)
        recordAudit(
            actorUid = signedIn.uid,
            role = TrainingSecurityPolicy.resolveRole(signedIn),
            action = "KNOWLEDGE_VERSION_UPDATE",
            targetId = docId,
            outcome = AuditOutcome.ALLOWED,
            reason = "Updated '${doc.title}' to v$nextVersion (${draft.chunks.size} new chunks; stale chunks wiped)"
        )
        postBanner("Updated '${doc.title}' to v$nextVersion (${draft.chunks.size} chunks). Approve to publish.", isError = false)
        return TrainingActionOutcome.Success("Document updated to v$nextVersion")
    }

    suspend fun verifyAndRepairIndexConsistency(): KnowledgeIndexAuditSummary {
        val ownerId = (authStateFlow.value as? AuthState.SignedIn)?.uid ?: "local_user"
        val now = clockMillis()
        val docs = knowledgeDao.getDocumentsForOwnerSync(ownerId).map { it.toDomain() }
        val docMap = docs.associateBy { it.docId }
        val allChunks = knowledgeDao.getChunksForOwnerSync(ownerId).map { it.toDomain() }

        var orphansCleaned = 0
        var versionFixed = 0
        val orphanDocIds = allChunks.map { it.docId }.distinct().filter { it !in docMap }
        orphanDocIds.forEach { orphanId ->
            orphansCleaned += allChunks.count { it.docId == orphanId }
            knowledgeDao.deleteChunksForDocument(orphanId, ownerId)
        }

        val chunksToReupsert = mutableListOf<KnowledgeChunkEntity>()
        allChunks.filter { it.docId in docMap }.forEach { ch ->
            val parent = docMap[ch.docId]!!
            val shouldPublish = parent.approvalStatus == KnowledgeApprovalStatus.APPROVED
            val mismatchedVersion = ch.datasetVersion != parent.datasetVersion
            val mismatchedCol = ch.datasetId != parent.datasetId
            val mismatchedPublish = ch.isPublishedToIndex != shouldPublish || ch.approvalStatus != parent.approvalStatus
            if (mismatchedVersion || mismatchedCol || mismatchedPublish) {
                if (mismatchedVersion) versionFixed++
                chunksToReupsert.add(
                    KnowledgeChunkEntity.fromDomain(
                        ch.copy(
                            datasetId = parent.datasetId,
                            datasetVersion = parent.datasetVersion,
                            approvalStatus = parent.approvalStatus,
                            isPublishedToIndex = shouldPublish,
                            updatedAt = now
                        )
                    )
                )
            }
        }
        if (chunksToReupsert.isNotEmpty()) {
            knowledgeDao.upsertChunks(chunksToReupsert)
        }
        refreshPublishedIndexForOwner(ownerId)

        val remainingChunks = knowledgeDao.getChunksForOwnerSync(ownerId).map { it.toDomain() }
        val indexedChunks = remainingChunks.count { it.isPublishedToIndex && it.approvalStatus == KnowledgeApprovalStatus.APPROVED }
        val approvedDocs = docs.count { it.approvalStatus == KnowledgeApprovalStatus.APPROVED }
        val summaryText = "Verified ${docs.size} docs & ${remainingChunks.size} chunks ($indexedChunks indexed). Cleaned $orphansCleaned orphan(s), fixed $versionFixed version mismatch(es)."
        val report = KnowledgeIndexAuditSummary(
            totalDocuments = docs.size,
            approvedDocuments = approvedDocs,
            totalChunks = remainingChunks.size,
            indexedChunks = indexedChunks,
            staleOrOrphanChunksCleaned = orphansCleaned,
            versionMismatchesFixed = versionFixed,
            checkedAtMillis = now,
            summary = summaryText
        )
        _lastIndexAuditByOwner.value = _lastIndexAuditByOwner.value + (ownerId to report)
        postBanner(summaryText, isError = false)
        return report
    }

    suspend fun clearAllOwnerData(ownerId: String) {
        val cleanOwner = ownerId.ifBlank { return }
        val jobsForOwner = knowledgeDao.getJobsForOwnerSync(cleanOwner)
        jobsForOwner.forEach { job ->
            activePipelineJobs.remove(job.jobId)?.cancel()
            retryBytePayloads.remove(job.jobId)
            retryUriPayloads.remove(job.jobId)
        }
        val docsForOwner = knowledgeDao.getDocumentsForOwnerSync(cleanOwner)
        docsForOwner.forEach { doc ->
            knowledgeDao.deleteChunksForDocument(doc.docId, cleanOwner)
            knowledgeDao.deleteJobsForDocument(doc.docId, cleanOwner)
            knowledgeDao.deleteDocumentById(doc.docId, cleanOwner)
        }
        // Also clean any stray chunks if present
        knowledgeDao.getChunksForOwnerSync(cleanOwner).map { it.docId }.distinct().forEach { dId ->
            knowledgeDao.deleteChunksForDocument(dId, cleanOwner)
        }
        knowledgeDao.getLiveSourcesForOwnerSync(cleanOwner).forEach { src ->
            knowledgeDao.deleteLiveSource(src.sourceId, cleanOwner)
        }
        collectionPrefs.edit().remove("cols_$cleanOwner").apply()
        _knowledgeGapsByOwner.value = _knowledgeGapsByOwner.value - cleanOwner
        _lastTurnIntelByOwner.value = _lastTurnIntelByOwner.value - cleanOwner
        _lastIndexAuditByOwner.value = _lastIndexAuditByOwner.value - cleanOwner
        _collectionsVersion.value = clockMillis()
        SemanticKnowledgeRetriever.clearApprovedLibraryChunks(cleanOwner)
    }

    suspend fun approveDocument(docId: String): TrainingActionOutcome {
        val signedIn = requireSignedInOrOutcome("approve knowledge documents") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required to approve knowledge documents."
        )
        val role = TrainingSecurityPolicy.resolveRole(signedIn)
        val doc = knowledgeDao.getDocumentById(docId)?.toDomain()
            ?: return TrainingActionOutcome.Failed("Document not found.")
        if (doc.ownerId != signedIn.uid) {
            recordAudit(signedIn.uid, role, "KNOWLEDGE_APPROVE", docId, AuditOutcome.DENIED, "Cross-user approve denied")
            return TrainingActionOutcome.Denied("Cross-user access denied: document belongs to another account.")
        }
        val blocking = doc.validationIssues.filter { it.severity == QualitySeverity.BLOCKING }
        if (blocking.isNotEmpty()) {
            val msg = "Cannot approve '${doc.title}': ${blocking.first().message}"
            recordAudit(signedIn.uid, role, "KNOWLEDGE_APPROVE", docId, AuditOutcome.DENIED, msg)
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Denied(msg)
        }
        if (doc.privacyClassification == PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION &&
            !doc.privateConversationOptInConfirmed
        ) {
            val msg = "Private conversation document requires explicit opt-in before publishing."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Denied(msg)
        }
        val now = clockMillis()
        val updated = doc.copy(
            approvalStatus = KnowledgeApprovalStatus.APPROVED,
            latestStage = PipelineStage.INDEX_PUBLICATION,
            pipelineStatus = PipelineJobStatus.COMPLETED,
            updatedAt = now
        )
        knowledgeDao.upsertDocument(KnowledgeDocumentEntity.fromDomain(updated))
        knowledgeDao.updateChunksApprovalForDocument(
            docId = docId,
            ownerId = signedIn.uid,
            approvalStatus = KnowledgeApprovalStatus.APPROVED.name,
            published = true,
            updatedAt = now
        )
        refreshPublishedIndexForOwner(signedIn.uid)
        recordAudit(
            actorUid = signedIn.uid,
            role = role,
            action = "KNOWLEDGE_APPROVE",
            targetId = docId,
            outcome = AuditOutcome.ALLOWED,
            reason = "Approved & published '${doc.title}' (${doc.chunkCount} chunks)"
        )
        postBanner("Approved & indexed '${doc.title}' into Knowledge Library.", isError = false)
        return TrainingActionOutcome.Success("Document approved and published")
    }

    suspend fun rejectDocument(docId: String, reason: String = "Rejected during human quality review"): TrainingActionOutcome {
        val signedIn = requireSignedInOrOutcome("reject knowledge documents") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required to reject knowledge documents."
        )
        val role = TrainingSecurityPolicy.resolveRole(signedIn)
        val doc = knowledgeDao.getDocumentById(docId)?.toDomain()
            ?: return TrainingActionOutcome.Failed("Document not found.")
        if (doc.ownerId != signedIn.uid) {
            recordAudit(signedIn.uid, role, "KNOWLEDGE_REJECT", docId, AuditOutcome.DENIED, "Cross-user reject denied")
            return TrainingActionOutcome.Denied("Cross-user access denied: document belongs to another account.")
        }
        val now = clockMillis()
        val cleanReason = TrainingSecurityPolicy.redactSensitiveText(reason.ifBlank { "Rejected by reviewer" }, 220)
        knowledgeDao.upsertDocument(
            KnowledgeDocumentEntity.fromDomain(
                doc.copy(
                    approvalStatus = KnowledgeApprovalStatus.REJECTED,
                    latestStage = PipelineStage.APPROVAL,
                    errorMessage = cleanReason,
                    trainingExportEligible = false,
                    updatedAt = now
                )
            )
        )
        knowledgeDao.updateChunksApprovalForDocument(
            docId = docId,
            ownerId = signedIn.uid,
            approvalStatus = KnowledgeApprovalStatus.REJECTED.name,
            published = false,
            updatedAt = now
        )
        refreshPublishedIndexForOwner(signedIn.uid)
        recordAudit(signedIn.uid, role, "KNOWLEDGE_REJECT", docId, AuditOutcome.ALLOWED, cleanReason)
        postBanner("Rejected '${doc.title}' and excluded it from retrieval & training export.", isError = false)
        return TrainingActionOutcome.Success("Document rejected")
    }

    suspend fun deleteDocumentSecurely(docId: String): TrainingActionOutcome {
        val signedIn = requireSignedInOrOutcome("delete knowledge documents") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required to delete knowledge documents."
        )
        val role = TrainingSecurityPolicy.resolveRole(signedIn)
        val doc = knowledgeDao.getDocumentById(docId)?.toDomain()
            ?: return TrainingActionOutcome.Failed("Document not found.")
        if (doc.ownerId != signedIn.uid) {
            recordAudit(signedIn.uid, role, "KNOWLEDGE_DELETE", docId, AuditOutcome.DENIED, "Cross-user delete denied")
            return TrainingActionOutcome.Denied("Cross-user access denied: document belongs to another user.")
        }
        // Cancel any running pipeline jobs for this document
        val jobsForDoc = knowledgeDao.getJobsForOwnerSync(signedIn.uid).filter { it.docId == docId }
        jobsForDoc.forEach { j ->
            activePipelineJobs[j.jobId]?.cancel()
            retryBytePayloads.remove(j.jobId)
            retryUriPayloads.remove(j.jobId)
        }
        knowledgeDao.deleteChunksForDocument(docId, signedIn.uid)
        knowledgeDao.deleteJobsForDocument(docId, signedIn.uid)
        knowledgeDao.deleteDocumentById(docId, signedIn.uid)
        refreshPublishedIndexForOwner(signedIn.uid)
        recordAudit(
            actorUid = signedIn.uid,
            role = role,
            action = "KNOWLEDGE_DELETE",
            targetId = docId,
            outcome = AuditOutcome.ALLOWED,
            reason = "Securely deleted document '${doc.title}' (${doc.chunkCount} chunks wiped)"
        )
        postBanner("Securely deleted '${doc.title}' and wiped indexed chunks.", isError = false)
        return TrainingActionOutcome.Success("Document securely deleted")
    }

    suspend fun exportApprovedKnowledge(
        format: TrainingExportFormat,
        selectedDocIds: Set<String>? = null
    ): Result<TrainingExportBundle> {
        val signedIn = requireSignedInOrOutcome("export training corpora") ?: return Result.failure(
            SecurityException("Sign in with Google is required to export training datasets.")
        )
        val role = TrainingSecurityPolicy.resolveRole(signedIn)
        val docs = knowledgeDao.getDocumentsForOwnerSync(signedIn.uid).map { it.toDomain() }
        val chunks = knowledgeDao.getPublishedChunksForOwnerSync(signedIn.uid).map { it.toDomain() }
        val result = KnowledgeTrainingExporter.exportApprovedKnowledge(
            documents = docs,
            chunksByDocId = chunks.groupBy { it.docId },
            format = format,
            selectedDocIds = selectedDocIds,
            nowMillis = clockMillis()
        )
        return result.onSuccess { bundle ->
            _latestExport.value = bundle
            recordAudit(
                actorUid = signedIn.uid,
                role = role,
                action = "KNOWLEDGE_EXPORT",
                targetId = bundle.exportId,
                outcome = AuditOutcome.ALLOWED,
                reason = "Exported ${bundle.recordCount} records (${bundle.format.name}) from ${bundle.documentCount} approved docs"
            )
            postBanner("Exported ${bundle.recordCount} ${format.label} records (RAG/corpus export only; no GPU job started).", isError = false)
        }.onFailure { err ->
            postBanner(err.message ?: "Export failed.", isError = true)
        }
    }

    suspend fun registerLiveInfoSource(
        name: String,
        category: LiveFeedCategory,
        endpointBaseUrl: String,
        licenseAndTerms: String,
        refreshIntervalMinutes: Int = 60,
        rateLimitPerHour: Int = 30,
        freshnessSlaMinutes: Int = 120,
        requiresApiKey: Boolean = true
    ): TrainingActionOutcome {
        val signedIn = requireSignedInOrOutcome("register live information sources") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required to register live information providers."
        )
        val role = TrainingSecurityPolicy.resolveRole(signedIn)
        val cleanName = name.trim()
        val cleanUrl = endpointBaseUrl.trim()
        val cleanLicense = licenseAndTerms.trim()
        if (cleanName.length < 3 || cleanLicense.isBlank()) {
            val msg = "Provider name (3+ chars) and license/terms metadata are required."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }
        if (!TrainingSecurityPolicy.isValidSignedUrl(cleanUrl)) {
            val msg = "Provider endpoint must be a valid non-localhost HTTPS URL."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }
        val now = clockMillis()
        val source = LiveInfoSourceRecord(
            sourceId = "live_${UUID.randomUUID().toString().take(12)}",
            ownerId = signedIn.uid,
            name = cleanName,
            category = category,
            endpointBaseUrl = cleanUrl,
            licenseAndTerms = cleanLicense,
            refreshIntervalMinutes = refreshIntervalMinutes.coerceIn(5, 1440),
            rateLimitPerHour = rateLimitPerHour.coerceIn(1, 3600),
            freshnessSlaMinutes = freshnessSlaMinutes.coerceIn(5, 10_080),
            requiresApiKey = requiresApiKey,
            status = LiveFeedStatus.NOT_CONNECTED,
            statusNote = "Provider adapter scaffold registered. Live ingestion is NOT_CONNECTED (no automated scraping).",
            updateHistory = listOf("[$now] Registered scaffold (${category.displayName}, rateLimit=$rateLimitPerHour/hr, freshness=${freshnessSlaMinutes}m)"),
            createdAt = now,
            updatedAt = now
        )
        knowledgeDao.upsertLiveSource(LiveInfoSourceEntity.fromDomain(source))
        recordAudit(signedIn.uid, role, "LIVE_SOURCE_REGISTER", source.sourceId, AuditOutcome.ALLOWED, "Registered live feed scaffold '${source.name}' (NOT_CONNECTED)")
        postBanner("Registered '${source.name}' scaffold (status: NOT_CONNECTED).", isError = false)
        return TrainingActionOutcome.Success("Live source scaffold registered")
    }

    suspend fun toggleLiveSourcePause(sourceId: String): TrainingActionOutcome {
        val signedIn = requireSignedInOrOutcome("update live information sources") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required."
        )
        val existing = knowledgeDao.getLiveSourcesForOwnerSync(signedIn.uid)
            .firstOrNull { it.sourceId == sourceId }?.toDomain()
            ?: return TrainingActionOutcome.Failed("Live source not found for your account.")
        val now = clockMillis()
        val nextStatus = if (existing.status == LiveFeedStatus.PAUSED) LiveFeedStatus.NOT_CONNECTED else LiveFeedStatus.PAUSED
        val note = if (nextStatus == LiveFeedStatus.PAUSED) {
            "Paused by owner."
        } else {
            "Resumed scaffold; remains NOT_CONNECTED until provider credentials & backend connector are enabled."
        }
        knowledgeDao.upsertLiveSource(
            LiveInfoSourceEntity.fromDomain(
                existing.copy(
                    status = nextStatus,
                    statusNote = note,
                    updateHistory = (existing.updateHistory + "[$now] State -> ${nextStatus.name}").takeLast(20),
                    updatedAt = now
                )
            )
        )
        postBanner("${existing.name} is now ${nextStatus.label}.", isError = false)
        return TrainingActionOutcome.Success("Updated live source status")
    }

    suspend fun probeOrAttemptRefreshLiveSource(sourceId: String): TrainingActionOutcome {
        val signedIn = requireSignedInOrOutcome("sync live information sources") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required."
        )
        val existing = knowledgeDao.getLiveSourcesForOwnerSync(signedIn.uid)
            .firstOrNull { it.sourceId == sourceId }?.toDomain()
            ?: return TrainingActionOutcome.Failed("Live source not found.")
        val now = clockMillis()
        val honestMessage = if (existing.status == LiveFeedStatus.PAUSED) {
            "Sync skipped: provider '${existing.name}' is paused."
        } else {
            "Live provider '${existing.name}' is NOT_CONNECTED: authenticated provider adapter & cloud connector are not attached yet (no automated web scraping performed)."
        }
        val nextStatus = if (existing.status == LiveFeedStatus.PAUSED) LiveFeedStatus.PAUSED else LiveFeedStatus.NOT_CONNECTED
        knowledgeDao.upsertLiveSource(
            LiveInfoSourceEntity.fromDomain(
                existing.copy(
                    status = nextStatus,
                    statusNote = honestMessage,
                    lastSyncAttemptAt = now,
                    updateHistory = (existing.updateHistory + "[$now] Refresh check: ${nextStatus.name}").takeLast(20),
                    updatedAt = now
                )
            )
        )
        postBanner(honestMessage, isError = nextStatus != LiveFeedStatus.PAUSED)
        return TrainingActionOutcome.Failed(honestMessage)
    }

    suspend fun deleteLiveSource(sourceId: String): TrainingActionOutcome {
        val signedIn = requireSignedInOrOutcome("delete live information sources") ?: return TrainingActionOutcome.Denied(
            "Sign in with Google is required."
        )
        knowledgeDao.deleteLiveSource(sourceId, signedIn.uid)
        postBanner("Removed live source scaffold.", isError = false)
        return TrainingActionOutcome.Success("Live source deleted")
    }

    private suspend fun executeIngestion(
        ownerId: String,
        role: TrainingRole,
        jobId: String,
        docId: String,
        fileNameHint: String,
        formatHint: DatasetFormat,
        metadata: DocumentImportMetadataInput,
        retryCount: Int,
        extractor: () -> DocumentExtractionResult
    ): TrainingActionOutcome {
        val startMs = clockMillis()
        val datasetId = metadata.datasetId?.takeIf { it.isNotBlank() && it != "All" } ?: DEFAULT_COLLECTION_ID
        val stageStatuses = linkedMapOf<PipelineStage, String>()
        var jobRecord = KnowledgeIngestionJobRecord(
            jobId = jobId,
            ownerId = ownerId,
            docId = docId,
            datasetId = datasetId,
            fileName = TrainingSecurityPolicy.sanitizeStorageFilename(fileNameHint),
            fileFormat = formatHint,
            fileSizeBytes = 0L,
            currentStage = PipelineStage.DOCUMENT_ACQUISITION,
            stageStatuses = stageStatuses,
            progressPercent = 8,
            status = PipelineJobStatus.RUNNING,
            retryCount = retryCount,
            startedAt = startMs,
            updatedAt = startMs
        )
        knowledgeDao.upsertJob(KnowledgeIngestionJobEntity.fromDomain(jobRecord))

        suspend fun advanceStage(stage: PipelineStage, statusMsg: String, percent: Int) {
            coroutineContext.ensureActive()
            if (stageDelayMs > 0L) delay(stageDelayMs)
            stageStatuses[stage] = statusMsg
            jobRecord = jobRecord.copy(
                currentStage = stage,
                stageStatuses = stageStatuses.toMap(),
                progressPercent = percent,
                updatedAt = clockMillis()
            )
            knowledgeDao.upsertJob(KnowledgeIngestionJobEntity.fromDomain(jobRecord))
        }

        return try {
            // Check owner storage quota before heavy work
            val existingDocs = knowledgeDao.getDocumentsForOwnerSync(ownerId).map { it.toDomain() }
            val currentUsedBytes = existingDocs.sumOf { it.fileSizeBytes }

            advanceStage(PipelineStage.DOCUMENT_ACQUISITION, "READING_SOURCE", 14)
            val extraction = extractor()
            if (!extraction.success) {
                val now = clockMillis()
                val errMsg = TrainingSecurityPolicy.redactSensitiveText(
                    extraction.errorMessage ?: "Extraction failed (${extraction.errorCode})",
                    260
                )
                stageStatuses[PipelineStage.TEXT_EXTRACTION] = "FAILED (${extraction.errorCode})"
                knowledgeDao.upsertJob(
                    KnowledgeIngestionJobEntity.fromDomain(
                        jobRecord.copy(
                            currentStage = PipelineStage.TEXT_EXTRACTION,
                            fileFormat = extraction.detectedFormat ?: formatHint,
                            fileSizeBytes = extraction.fileSizeBytes,
                            stageStatuses = stageStatuses.toMap(),
                            status = PipelineJobStatus.FAILED,
                            errorMessage = errMsg,
                            completedAt = now,
                            updatedAt = now
                        )
                    )
                )
                recordAudit(ownerId, role, "KNOWLEDGE_INGEST", docId, AuditOutcome.FAILED, errMsg)
                postBanner(errMsg, isError = true)
                return TrainingActionOutcome.Failed(errMsg)
            }

            if (currentUsedBytes + extraction.fileSizeBytes > DEFAULT_OWNER_STORAGE_QUOTA_BYTES) {
                val now = clockMillis()
                val quotaMsg = "Storage quota exceeded (${(currentUsedBytes / (1024 * 1024))} / 100 MB used). Delete unused documents first."
                stageStatuses[PipelineStage.DOCUMENT_ACQUISITION] = "QUOTA_EXCEEDED"
                knowledgeDao.upsertJob(
                    KnowledgeIngestionJobEntity.fromDomain(
                        jobRecord.copy(
                            status = PipelineJobStatus.FAILED,
                            fileSizeBytes = extraction.fileSizeBytes,
                            stageStatuses = stageStatuses.toMap(),
                            errorMessage = quotaMsg,
                            completedAt = now,
                            updatedAt = now
                        )
                    )
                )
                postBanner(quotaMsg, isError = true)
                return TrainingActionOutcome.Failed(quotaMsg)
            }

            jobRecord = jobRecord.copy(
                fileFormat = extraction.detectedFormat ?: formatHint,
                fileSizeBytes = extraction.fileSizeBytes
            )
            advanceStage(PipelineStage.FORMAT_DETECTION, "COMPLETED (${jobRecord.fileFormat.name})", 24)
            advanceStage(PipelineStage.TEXT_EXTRACTION, "COMPLETED (${extraction.rawExtractedText.length} chars)", 36)
            advanceStage(PipelineStage.CONTENT_CLEANING, "CLEANING", 46)
            advanceStage(PipelineStage.LANGUAGE_DETECTION, "ANALYZING", 54)
            advanceStage(PipelineStage.METADATA_ENRICHMENT, "ENRICHING", 62)

            val existingApprovedChunks = knowledgeDao.getPublishedChunksForOwnerSync(ownerId).map { it.toDomain() }
            val now = clockMillis()
            val draft = KnowledgeProcessingPipeline.processExtractedDocument(
                docId = docId,
                ownerId = ownerId,
                datasetId = datasetId,
                datasetVersion = metadata.datasetVersion.ifBlank { "1.0.0" },
                extraction = extraction,
                metadata = metadata,
                existingDocsForOwner = existingDocs,
                existingApprovedChunks = existingApprovedChunks,
                nowMillis = now
            )

            stageStatuses.putAll(draft.stageLog)
            advanceStage(PipelineStage.QUALITY_VALIDATION, draft.stageLog[PipelineStage.QUALITY_VALIDATION].orEmpty(), 88)

            val hasBlocking = draft.validationIssues.any { it.severity == QualitySeverity.BLOCKING }
            val resolvedTitle = metadata.title?.trim()?.takeIf { it.isNotBlank() }
                ?: extraction.extractedTitle
                ?: extraction.fileName.substringBeforeLast('.').ifBlank { extraction.fileName }
            val resolvedAuthor = metadata.authorOrPublisher?.trim()?.takeIf { it.isNotBlank() }
                ?: extraction.extractedAuthor
            val resolvedDate = metadata.publicationDate?.trim()?.takeIf { it.isNotBlank() }
                ?: extraction.extractedDate
            val resolvedSource = metadata.source.trim().ifBlank { "User Imported (${extraction.fileName})" }
            val resolvedProvenance = metadata.provenance.trim().ifBlank { resolvedSource }
            val resolvedLicense = metadata.license.trim().ifBlank { "Unspecified" }

            val initialApproval = if (hasBlocking) KnowledgeApprovalStatus.REJECTED else KnowledgeApprovalStatus.PENDING_APPROVAL
            val documentRecord = KnowledgeDocumentRecord(
                docId = docId,
                ownerId = ownerId,
                datasetId = datasetId,
                datasetVersion = metadata.datasetVersion.ifBlank { "1.0.0" },
                title = resolvedTitle,
                source = resolvedSource,
                authorOrPublisher = resolvedAuthor,
                publicationDate = resolvedDate,
                importDateMillis = now,
                language = draft.detectedLanguage,
                domainTitle = draft.domainTitle,
                mappedKnowledgeDomain = draft.mappedKnowledgeDomain,
                topic = draft.topic,
                license = resolvedLicense,
                provenance = resolvedProvenance,
                fileFormat = extraction.detectedFormat ?: formatHint,
                fileName = extraction.fileName,
                fileSizeBytes = extraction.fileSizeBytes,
                contentHashSha256 = extraction.contentHashSha256,
                extractedCharCount = draft.cleanedText.length,
                chunkCount = draft.chunks.size,
                qualityScore = draft.qualityScore,
                reliabilityTier = draft.reliabilityTier,
                validationIssues = draft.validationIssues,
                approvalStatus = initialApproval,
                latestStage = PipelineStage.APPROVAL,
                pipelineStatus = PipelineJobStatus.COMPLETED,
                errorMessage = if (hasBlocking) draft.validationIssues.first { it.severity == QualitySeverity.BLOCKING }.message else null,
                privacyClassification = metadata.privacyClassification,
                privateConversationOptInConfirmed = metadata.privateConversationOptInConfirmed,
                duplicateOfDocId = draft.duplicateOfDocId,
                duplicateSimilarity = draft.duplicateSimilarity,
                trainingExportEligible = draft.trainingExportEligible,
                summaryExcerpt = draft.cleanedText.take(400),
                createdAt = now,
                updatedAt = now
            )

            knowledgeDao.upsertDocument(KnowledgeDocumentEntity.fromDomain(documentRecord))
            knowledgeDao.upsertChunks(draft.chunks.map { KnowledgeChunkEntity.fromDomain(it) })

            val finalNow = clockMillis()
            knowledgeDao.upsertJob(
                KnowledgeIngestionJobEntity.fromDomain(
                    jobRecord.copy(
                        currentStage = PipelineStage.APPROVAL,
                        stageStatuses = stageStatuses.toMap(),
                        progressPercent = 100,
                        status = PipelineJobStatus.COMPLETED,
                        completedAt = finalNow,
                        updatedAt = finalNow
                    )
                )
            )
            recordAudit(
                actorUid = ownerId,
                role = role,
                action = "KNOWLEDGE_INGEST",
                targetId = docId,
                outcome = if (hasBlocking) AuditOutcome.FAILED else AuditOutcome.ALLOWED,
                reason = "Ingested '${documentRecord.title}' (${draft.chunks.size} chunks, ${draft.domainTitle}, ${initialApproval.label})"
            )
            val bannerMsg = if (hasBlocking) {
                "Imported '${documentRecord.title}' with blocking quality/trust warnings (approval blocked)."
            } else {
                "Processed '${documentRecord.title}' (${draft.chunks.size} chunks, ${draft.domainTitle}). Review & approve to publish."
            }
            postBanner(bannerMsg, isError = hasBlocking)
            TrainingActionOutcome.Success(bannerMsg)
        } catch (ce: CancellationException) {
            val now = clockMillis()
            stageStatuses[jobRecord.currentStage] = "CANCELLED"
            knowledgeDao.upsertJob(
                KnowledgeIngestionJobEntity.fromDomain(
                    jobRecord.copy(
                        status = PipelineJobStatus.CANCELLED,
                        stageStatuses = stageStatuses.toMap(),
                        errorMessage = "Ingestion cancelled.",
                        completedAt = now,
                        updatedAt = now
                    )
                )
            )
            throw ce
        } catch (e: Exception) {
            val now = clockMillis()
            val err = TrainingSecurityPolicy.redactSensitiveText(e.message ?: "Unexpected pipeline error", 240)
            stageStatuses[jobRecord.currentStage] = "FAILED"
            knowledgeDao.upsertJob(
                KnowledgeIngestionJobEntity.fromDomain(
                    jobRecord.copy(
                        status = PipelineJobStatus.FAILED,
                        stageStatuses = stageStatuses.toMap(),
                        errorMessage = err,
                        completedAt = now,
                        updatedAt = now
                    )
                )
            )
            postBanner("Ingestion failed: $err", isError = true)
            TrainingActionOutcome.Failed(err)
        }
    }

    private suspend fun refreshPublishedIndexForOwner(ownerId: String) {
        val docs = knowledgeDao.getDocumentsForOwnerSync(ownerId).map { it.toDomain() }.associateBy { it.docId }
        val publishedChunks = knowledgeDao.getPublishedChunksForOwnerSync(ownerId).map { it.toDomain() }
        syncRetrieverForOwner(ownerId, docs, publishedChunks)
    }

    private fun syncRetrieverForOwner(
        ownerId: String,
        docMap: Map<String, KnowledgeDocumentRecord>,
        publishedChunks: List<KnowledgeChunkRecord>
    ) {
        val indexed = publishedChunks.mapNotNull { chunk ->
            val doc = docMap[chunk.docId]
            if (doc != null && doc.approvalStatus == KnowledgeApprovalStatus.APPROVED) {
                SemanticKnowledgeRetriever.LibraryIndexedChunk(
                    chunkId = chunk.chunkId,
                    docId = chunk.docId,
                    ownerId = ownerId,
                    sectionTitle = chunk.sectionTitle,
                    content = chunk.content,
                    contentHashSha256 = chunk.contentHashSha256,
                    domainTitle = chunk.domainTitle,
                    mappedDomain = chunk.mappedKnowledgeDomain,
                    language = chunk.language,
                    sourceLabel = chunk.sourceLabel,
                    authorOrPublisher = chunk.authorOrPublisher,
                    publicationDate = chunk.publicationDate,
                    importDateMillis = chunk.importDateMillis,
                    keywords = chunk.keywords,
                    confidenceScore = chunk.confidenceScore,
                    reliabilityScore = chunk.reliabilityScore,
                    isApprovedAndPublished = true,
                    documentTitle = doc.title,
                    ordinal = chunk.ordinal,
                    parentSummaryExcerpt = doc.summaryExcerpt,
                    collectionId = doc.datasetId
                )
            } else null
        }
        SemanticKnowledgeRetriever.updateApprovedLibraryChunks(ownerId, indexed)
    }

    private fun performSearch(
        query: String,
        domainFilter: String,
        languageFilter: String,
        collectionFilter: String,
        ownerId: String,
        docMap: Map<String, KnowledgeDocumentRecord>,
        publishedChunks: List<KnowledgeChunkRecord>
    ): List<KnowledgeLibrarySearchResult> {
        val scopedChunks = if (collectionFilter != "All" && collectionFilter.isNotBlank()) {
            publishedChunks.filter { it.datasetId.equals(collectionFilter, ignoreCase = true) }
        } else {
            publishedChunks
        }
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return scopedChunks
                .filter { domainFilter == "All" || it.domainTitle.equals(domainFilter, ignoreCase = true) }
                .filter { languageFilter == "All" || it.language.equals(languageFilter, ignoreCase = true) }
                .take(25)
                .map { chunk ->
                    val doc = docMap[chunk.docId]
                    KnowledgeLibrarySearchResult(
                        chunk = chunk,
                        document = doc,
                        score = chunk.confidenceScore,
                        matchedTerms = chunk.keywords.take(3),
                        sourceAttribution = buildAttribution(chunk)
                    )
                }
        }
        val matches = SemanticKnowledgeRetriever.searchLibraryChunks(
            query = cleanQuery,
            ownerId = ownerId,
            languageCode = if (languageFilter == "All") "English" else languageFilter,
            limit = 20,
            preferredDomain = if (domainFilter == "All") null else KnowledgeProcessingPipeline.mapTitleToKnowledgeDomain(domainFilter),
            collectionId = if (collectionFilter == "All") null else collectionFilter
        )
        val chunkById = scopedChunks.associateBy { it.chunkId }
        return matches.mapNotNull { m ->
            val chunk = chunkById[m.chunk.chunkId] ?: return@mapNotNull null
            if (domainFilter != "All" && !chunk.domainTitle.equals(domainFilter, ignoreCase = true)) return@mapNotNull null
            if (languageFilter != "All" && !chunk.language.equals(languageFilter, ignoreCase = true)) return@mapNotNull null
            KnowledgeLibrarySearchResult(
                chunk = chunk,
                document = docMap[chunk.docId],
                score = m.score,
                matchedTerms = m.matchedTerms,
                sourceAttribution = m.attributionLine
            )
        }
    }

    private fun bumpSemanticVersion(current: String): String {
        val parts = current.trim().removePrefix("v").split('.')
        val major = parts.firstOrNull()?.toIntOrNull()
        return if (major != null) "${major + 1}.0.0" else "2.0.0"
    }

    private data class StoredCollectionSpec(
        val collectionId: String,
        val name: String,
        val description: String,
        val createdAt: Long,
        val updatedAt: Long
    )

    private fun loadCollectionSpecsForOwner(ownerId: String): List<StoredCollectionSpec> {
        val raw = collectionPrefs.getString("cols_$ownerId", null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").trim()
                    val name = obj.optString("name", "").trim()
                    if (id.isNotBlank() && name.isNotBlank()) {
                        add(
                            StoredCollectionSpec(
                                collectionId = id,
                                name = name,
                                description = obj.optString("description", ""),
                                createdAt = obj.optLong("createdAt", 0L),
                                updatedAt = obj.optLong("updatedAt", 0L)
                            )
                        )
                    }
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveCollectionSpecsForOwner(ownerId: String, specs: List<StoredCollectionSpec>) {
        val arr = JSONArray()
        specs.forEach { s ->
            arr.put(
                JSONObject().apply {
                    put("id", s.collectionId)
                    put("name", s.name)
                    put("description", s.description)
                    put("createdAt", s.createdAt)
                    put("updatedAt", s.updatedAt)
                }
            )
        }
        collectionPrefs.edit().putString("cols_$ownerId", arr.toString()).apply()
    }

    private fun buildOwnerCollections(
        ownerId: String,
        docs: List<KnowledgeDocumentRecord>
    ): List<KnowledgeCollectionRecord> {
        val specs = loadCollectionSpecsForOwner(ownerId).associateBy { it.collectionId }
        val groupedDocs = docs.groupBy { it.datasetId.ifBlank { DEFAULT_COLLECTION_ID } }
        val result = linkedMapOf<String, KnowledgeCollectionRecord>()

        val defaultDocs = groupedDocs[DEFAULT_COLLECTION_ID].orEmpty()
        result[DEFAULT_COLLECTION_ID] = KnowledgeCollectionRecord(
            collectionId = DEFAULT_COLLECTION_ID,
            ownerId = ownerId,
            name = DEFAULT_COLLECTION_NAME,
            description = "Default workspace collection for general reference documents.",
            documentCount = defaultDocs.size,
            approvedDocumentCount = defaultDocs.count { it.approvalStatus == KnowledgeApprovalStatus.APPROVED }
        )

        specs.values.sortedBy { it.createdAt }.forEach { spec ->
            val colDocs = groupedDocs[spec.collectionId].orEmpty()
            result[spec.collectionId] = KnowledgeCollectionRecord(
                collectionId = spec.collectionId,
                ownerId = ownerId,
                name = spec.name,
                description = spec.description,
                documentCount = colDocs.size,
                approvedDocumentCount = colDocs.count { it.approvalStatus == KnowledgeApprovalStatus.APPROVED },
                createdAt = spec.createdAt,
                updatedAt = spec.updatedAt
            )
        }

        groupedDocs.keys.forEach { colId ->
            if (colId !in result) {
                val colDocs = groupedDocs[colId].orEmpty()
                result[colId] = KnowledgeCollectionRecord(
                    collectionId = colId,
                    ownerId = ownerId,
                    name = colId,
                    description = "Imported collection",
                    documentCount = colDocs.size,
                    approvedDocumentCount = colDocs.count { it.approvalStatus == KnowledgeApprovalStatus.APPROVED }
                )
            }
        }
        return result.values.toList()
    }

    private fun buildAttribution(chunk: KnowledgeChunkRecord): String {
        val authorPart = chunk.authorOrPublisher?.let { " | $it" }.orEmpty()
        val datePart = chunk.publicationDate?.let { " ($it)" }.orEmpty()
        return "${chunk.sectionTitle} — ${chunk.sourceLabel}$authorPart$datePart [${chunk.domainTitle}]"
    }

    private fun requireSignedInOrPostError(actionLabel: String): AuthState.SignedIn? {
        val signedIn = authStateFlow.value as? AuthState.SignedIn
        if (signedIn == null) {
            postBanner("Sign in with Google is required to $actionLabel. Guest mode is read-only.", isError = true)
        }
        return signedIn
    }

    private suspend fun requireSignedInOrOutcome(actionLabel: String): AuthState.SignedIn? {
        val signedIn = authStateFlow.value as? AuthState.SignedIn
        if (signedIn == null) {
            val msg = "Sign in with Google is required to $actionLabel. Guest mode is read-only."
            postBanner(msg, isError = true)
            recordAudit("local_user", TrainingRole.GUEST_READ_ONLY, actionLabel.uppercase(Locale.ROOT), "none", AuditOutcome.DENIED, msg)
        }
        return signedIn
    }

    private suspend fun recordAudit(
        actorUid: String,
        role: TrainingRole,
        action: String,
        targetId: String,
        outcome: AuditOutcome,
        reason: String
    ) {
        val event = TrainingAuditEvent(
            eventId = "kaud_${UUID.randomUUID().toString().take(12)}",
            actorUid = actorUid,
            actorRole = role,
            action = action,
            targetType = "knowledge_studio",
            targetId = TrainingSecurityPolicy.redactSensitiveText(targetId, 120),
            outcome = outcome,
            reason = TrainingSecurityPolicy.redactSensitiveText(reason, 300),
            timestampMillis = clockMillis()
        )
        trainingDao.insertAuditEvent(TrainingAuditEventEntity.fromDomain(event))
    }

    private fun postBanner(message: String, isError: Boolean) {
        _banner.value = TrainingSecurityPolicy.redactSensitiveText(message, 260) to isError
    }

    private data class RetryPayload(
        val bytes: ByteArray,
        val fileName: String,
        val mimeType: String?,
        val metadata: DocumentImportMetadataInput,
        val explicitFormat: DatasetFormat?,
        val docId: String
    )

    private data class RetryUriPayload(
        val uri: Uri,
        val metadata: DocumentImportMetadataInput,
        val explicitFileName: String?,
        val explicitFormat: DatasetFormat?,
        val docId: String
    )

    private data class StudioEntities(
        val documents: List<KnowledgeDocumentRecord>,
        val chunks: List<KnowledgeChunkRecord>,
        val jobs: List<KnowledgeIngestionJobRecord>,
        val liveSources: List<LiveInfoSourceRecord>
    )

    private data class QuadFilters(
        val query: String,
        val domain: String,
        val language: String,
        val collection: String
    )

    private data class StudioFilters(
        val query: String,
        val domain: String,
        val language: String,
        val collection: String,
        val latestExport: TrainingExportBundle?,
        val banner: Pair<String?, Boolean>,
        val collectionsVersion: Long,
        val auditByOwner: Map<String, KnowledgeIndexAuditSummary>
    )

    private data class IntelligenceInputs(
        val config: RagRetrievalConfig,
        val evalReport: RagEvaluationReport?,
        val gapsByOwner: Map<String, List<KnowledgeGapReport>>,
        val turnIntelByOwner: Map<String, Pair<RetrievalDiagnosticsSummary?, KnowledgeReasoningReport?>>,
        val isEvaluating: Boolean
    )
}
