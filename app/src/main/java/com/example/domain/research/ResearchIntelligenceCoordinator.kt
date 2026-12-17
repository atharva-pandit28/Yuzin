package com.example.domain.research

import com.example.data.model.ConversationMessage
import com.example.domain.ai.GeminiApiService
import com.example.domain.knowledge.rag.LiveConnectorRegistry
import com.example.domain.knowledge.studio.DocumentImportMetadataInput
import com.example.domain.knowledge.studio.KnowledgeStudioManager
import com.example.domain.training.DatasetFormat
import com.example.domain.training.PrivacyClassification
import com.example.domain.training.TrainingActionOutcome
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

class ResearchIntelligenceCoordinator(
    private val adapters: List<ResearchSourceAdapter> = emptyList(),
    private val knowledgeStudioManager: KnowledgeStudioManager? = null,
    private val clockMillisProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val _activeUiState = MutableStateFlow(ActiveResearchUiState())
    val activeUiState: StateFlow<ActiveResearchUiState> = _activeUiState.asStateFlow()

    private val _diagnostics = MutableStateFlow(ResearchDiagnosticsSnapshot(adapters = adapters.map { it.status() }))
    val diagnostics: StateFlow<ResearchDiagnosticsSnapshot> = _diagnostics.asStateFlow()

    private val sessionsById = ConcurrentHashMap<String, ResearchTaskSession>()
    private val proposalsById = ConcurrentHashMap<String, KnowledgeIngestionProposal>()
    private val cancelFlagsByTask = ConcurrentHashMap<String, AtomicBoolean>()
    private val cacheByOwnerQuery = ConcurrentHashMap<String, Pair<Long, List<RetrievedSourceEvidence>>>()
    private val lastEvalByOwner = ConcurrentHashMap<String, ResearchEvaluationMetrics>()

    fun sanitizeExternalQuery(
        rawQuery: String,
        recentMessages: List<ConversationMessage> = emptyList(),
        activeTopicHint: String? = null
    ): String {
        val piiRegex = Regex(
            """(?:my (?:name|email|phone|password|token|secret|address|salary|doctor) is [^.;\n]+|[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}|\b(?:AIza|sk-|gsk_)[A-Za-z0-9_-]{8,}\b)""",
            RegexOption.IGNORE_CASE
        )
        var cleaned = piiRegex.replace(rawQuery.trim(), "[redacted]")
        val hasPronounFollowUp = cleaned.split(Regex("""\s+""")).any {
            it.lowercase() in setOf("it", "its", "they", "their", "them", "those", "both")
        }
        if (hasPronounFollowUp && cleaned.split(Regex("""\s+""")).size <= 10) {
            val safeTopic = activeTopicHint?.let { piiRegex.replace(it, "").trim().take(90) }
                ?: recentMessages.lastOrNull { it.sender == "user" }?.text?.let { piiRegex.replace(it, "").trim().take(90) }
            if (!safeTopic.isNullOrBlank() && !cleaned.equals(safeTopic, ignoreCase = true)) {
                cleaned = "$safeTopic — $cleaned"
            }
        }
        return cleaned.replace(Regex("""\s+"""), " ").take(260)
    }

    fun markExternalStage(taskId: String, query: String, stage: ResearchLifecycleStage) {
        _activeUiState.value = ActiveResearchUiState(
            activeTaskId = taskId,
            activeQuery = query,
            stage = stage,
            isCancellable = !stage.isTerminal,
            lastSession = _activeUiState.value.lastSession
        )
    }

    fun isTaskCancelled(taskId: String): Boolean = cancelFlagsByTask[taskId]?.get() == true

    fun cancelActiveTask(ownerUid: String, taskId: String? = null): Boolean {
        val targetId = taskId ?: _activeUiState.value.activeTaskId ?: return false
        cancelFlagsByTask.computeIfAbsent(targetId) { AtomicBoolean(true) }.set(true)
        val existing = sessionsById[targetId]
        if (existing != null && existing.ownerUid == ownerUid) {
            val cancelled = existing.copy(
                stage = ResearchLifecycleStage.CANCELLED,
                stageHistory = existing.stageHistory + ResearchLifecycleStage.CANCELLED,
                updatedAtMs = clockMillisProvider()
            )
            sessionsById[targetId] = cancelled
            _activeUiState.value = ActiveResearchUiState(
                activeTaskId = null,
                activeQuery = "",
                stage = ResearchLifecycleStage.CANCELLED,
                isCancellable = false,
                lastSession = cancelled
            )
            refreshDiagnostics(ownerUid)
            return true
        }
        _activeUiState.value = _activeUiState.value.copy(
            stage = ResearchLifecycleStage.CANCELLED,
            isCancellable = false
        )
        return true
    }

    suspend fun investigate(
        ownerUid: String,
        query: String,
        mode: ResearchMode = ResearchMode.AUTO,
        recentMessages: List<ConversationMessage> = emptyList(),
        activeTopicHint: String? = null,
        userSuppliedEntries: List<CuratedDocEntry> = emptyList(),
        taskIdOverride: String? = null,
        preCancelled: Boolean = false
    ): ResearchTaskSession {
        val cleanOwner = ownerUid.ifBlank { "local_user" }
        val startedMs = clockMillisProvider()
        val taskId = taskIdOverride ?: "rsh_${UUID.randomUUID().toString().take(12)}"
        val cancelFlag = cancelFlagsByTask.computeIfAbsent(taskId) { AtomicBoolean(preCancelled) }
        if (preCancelled) cancelFlag.set(true)

        val stageHistory = mutableListOf(ResearchLifecycleStage.RESEARCHING)
        markExternalStage(taskId, query, ResearchLifecycleStage.RESEARCHING)

        val safeQuery = sanitizeExternalQuery(query, recentMessages, activeTopicHint)
        val plan = ResearchPlanner.plan(
            query = safeQuery,
            mode = mode,
            recentMessages = recentMessages,
            nowMillis = startedMs
        )
        val subQuestions = plan.subQuestions.ifEmpty { listOf(safeQuery) }.take(ResearchEngineBounds.MAX_SUB_QUESTIONS)

        val effectiveAdapters = if (userSuppliedEntries.isNotEmpty()) {
            adapters + UserSuppliedSourceAdapter(userSuppliedEntries)
        } else {
            adapters
        }
        val statuses = effectiveAdapters.map { it.status() }
        val unavailable = statuses.filter { !it.available }.map { it.adapterId }

        if (!plan.shouldTriggerSearch && mode == ResearchMode.AUTO && userSuppliedEntries.isEmpty()) {
            val doneMs = clockMillisProvider()
            stageHistory.add(ResearchLifecycleStage.COMPLETED)
            val skipped = ResearchTaskSession(
                taskId = taskId,
                ownerUid = cleanOwner,
                query = query,
                sanitizedExternalQuery = safeQuery,
                stage = ResearchLifecycleStage.COMPLETED,
                stageHistory = stageHistory,
                subQuestions = emptyList(),
                evidenceItems = emptyList(),
                claims = emptyList(),
                overallStatus = ClaimVerificationStatus.INSUFFICIENT_EVIDENCE,
                answerMarkdown = "Standard request handled without multi-source web retrieval.",
                adapterStatuses = statuses,
                unavailableAdapters = unavailable,
                partialWarnings = emptyList(),
                citationCoverageRatio = 0f,
                fromCache = false,
                latencyMs = (doneMs - startedMs).coerceAtLeast(1L),
                createdAtMs = startedMs,
                updatedAtMs = doneMs
            )
            sessionsById[taskId] = skipped
            finishActiveUi(skipped)
            refreshDiagnostics(cleanOwner)
            return skipped
        }

        val cacheKey = "$cleanOwner|${subQuestions.joinToString("||").lowercase()}"
        val cachedEntry = if (userSuppliedEntries.isEmpty()) cacheByOwnerQuery[cacheKey] else null
        val collected = mutableListOf<RetrievedSourceEvidence>()
        val warnings = mutableListOf<String>()
        var fromCache = false

        if (cachedEntry != null && (startedMs - cachedEntry.first) <= ResearchEngineBounds.CACHE_TTL_MS) {
            collected.addAll(cachedEntry.second)
            fromCache = true
        } else {
            for (adapter in effectiveAdapters) {
                if (cancelFlag.get()) {
                    return finalizeCancelled(taskId, cleanOwner, query, safeQuery, subQuestions, statuses, unavailable, stageHistory, startedMs)
                }
                val st = adapter.status()
                if (!st.available) continue

                for (sq in subQuestions) {
                    if (cancelFlag.get()) {
                        return finalizeCancelled(taskId, cleanOwner, query, safeQuery, subQuestions, statuses, unavailable, stageHistory, startedMs)
                    }
                    val elapsed = clockMillisProvider() - startedMs
                    if (elapsed > ResearchEngineBounds.DEFAULT_DEADLINE_MS) {
                        warnings.add("Stopped additional sub-queries after bounded deadline.")
                        break
                    }
                    val remaining = (ResearchEngineBounds.DEFAULT_DEADLINE_MS - elapsed).coerceAtLeast(250L)
                    var attempt = 0
                    var ok = false
                    var lastErr: String? = null
                    while (attempt <= ResearchEngineBounds.MAX_RETRIES && !ok) {
                        attempt++
                        val out = withTimeoutOrNull(remaining) {
                            adapter.retrieve(cleanOwner, sq, ResearchEngineBounds.MAX_SOURCES_PER_QUERY, clockMillisProvider())
                        }
                        if (out == null) {
                            lastErr = "${adapter.adapterId} timed out"
                        } else {
                            collected.addAll(out.items)
                            if (out.error != null) lastErr = out.error
                            if (out.items.isNotEmpty() || out.error == null) ok = true
                        }
                    }
                    if (!ok && lastErr != null) warnings.add(lastErr)
                    if (collected.size >= ResearchEngineBounds.MAX_TOTAL_SOURCES) break
                }
            }
            if (userSuppliedEntries.isEmpty() && collected.isNotEmpty()) {
                cacheByOwnerQuery[cacheKey] = clockMillisProvider() to collected.toList()
            }
        }

        if (cancelFlag.get()) {
            return finalizeCancelled(taskId, cleanOwner, query, safeQuery, subQuestions, statuses, unavailable, stageHistory, startedMs)
        }

        stageHistory.add(ResearchLifecycleStage.REVIEWING_SOURCES)
        markExternalStage(taskId, query, ResearchLifecycleStage.REVIEWING_SOURCES)
        val (rankedSources, verificationReport) = EvidenceAndSynthesisEngine.assessAndRank(
            rawEvidence = collected,
            query = safeQuery,
            isTimeSensitive = plan.isTimeSensitive,
            nowMillis = clockMillisProvider()
        )

        stageHistory.add(ResearchLifecycleStage.COMPARING_EVIDENCE)
        markExternalStage(taskId, query, ResearchLifecycleStage.COMPARING_EVIDENCE)
        val (claims, overallStatus) = EvidenceAndSynthesisEngine.extractClaims(
            query = safeQuery,
            subQuestions = subQuestions,
            sources = rankedSources,
            isTimeSensitive = plan.isTimeSensitive,
            nowMillis = clockMillisProvider()
        )

        stageHistory.add(ResearchLifecycleStage.PREPARING_FINDINGS)
        markExternalStage(taskId, query, ResearchLifecycleStage.PREPARING_FINDINGS)
        val (answerMd, coverage) = EvidenceAndSynthesisEngine.synthesize(
            query = safeQuery,
            sources = rankedSources,
            claims = claims,
            overallStatus = overallStatus,
            unavailableAdapters = unavailable,
            partialWarnings = warnings
        )

        val finalStage = when {
            warnings.isNotEmpty() && rankedSources.isNotEmpty() -> ResearchLifecycleStage.PARTIALLY_COMPLETED
            warnings.isNotEmpty() && rankedSources.isEmpty() -> ResearchLifecycleStage.FAILED
            unavailable.isNotEmpty() && rankedSources.isEmpty() -> ResearchLifecycleStage.PARTIALLY_COMPLETED
            else -> ResearchLifecycleStage.COMPLETED
        }
        stageHistory.add(finalStage)
        val doneMs = clockMillisProvider()
        val session = ResearchTaskSession(
            taskId = taskId,
            ownerUid = cleanOwner,
            query = query,
            sanitizedExternalQuery = safeQuery,
            stage = finalStage,
            stageHistory = stageHistory,
            subQuestions = subQuestions,
            evidenceItems = rankedSources,
            claims = claims,
            overallStatus = overallStatus,
            answerMarkdown = answerMd,
            adapterStatuses = statuses,
            unavailableAdapters = unavailable,
            partialWarnings = warnings,
            citationCoverageRatio = coverage,
            fromCache = fromCache,
            latencyMs = (doneMs - startedMs).coerceAtLeast(1L),
            createdAtMs = startedMs,
            updatedAtMs = doneMs,
            verificationReport = verificationReport
        )
        sessionsById[taskId] = session
        finishActiveUi(session)
        refreshDiagnostics(cleanOwner)
        return session
    }

    fun recordTurnFromConversation(
        ownerUid: String,
        query: String,
        vettedSources: List<ResearchSource>,
        verificationReport: ResearchVerificationReport?,
        status: ResearchStatus,
        answerSummary: String,
        latencyMs: Long
    ): ResearchTaskSession {
        val cleanOwner = ownerUid.ifBlank { "local_user" }
        val now = clockMillisProvider()
        val taskId = "chat_rsh_${UUID.randomUUID().toString().take(10)}"
        val evidence = vettedSources.mapIndexed { idx, s ->
            RetrievedSourceEvidence(
                sourceId = "chat_src_${idx + 1}",
                citationIndex = idx + 1,
                sourceType = ResearchSourceType.GEMINI_SEARCH_GROUNDING,
                adapterId = "gemini_search_grounding",
                source = s,
                retrievedAtMs = now
            )
        }
        val (ranked, _) = EvidenceAndSynthesisEngine.assessAndRank(
            rawEvidence = evidence,
            query = query,
            isTimeSensitive = true,
            nowMillis = now
        )
        val (claims, overall) = EvidenceAndSynthesisEngine.extractClaims(
            query = query,
            subQuestions = listOf(query),
            sources = ranked,
            isTimeSensitive = true,
            nowMillis = now
        )
        val stage = when (status) {
            ResearchStatus.VERIFIED -> ResearchLifecycleStage.COMPLETED
            ResearchStatus.ERROR -> ResearchLifecycleStage.FAILED
            ResearchStatus.NO_RESULTS, ResearchStatus.UNAVAILABLE -> ResearchLifecycleStage.PARTIALLY_COMPLETED
            ResearchStatus.NOT_ATTEMPTED -> ResearchLifecycleStage.COMPLETED
        }
        val session = ResearchTaskSession(
            taskId = taskId,
            ownerUid = cleanOwner,
            query = query,
            sanitizedExternalQuery = sanitizeExternalQuery(query),
            stage = stage,
            stageHistory = listOf(ResearchLifecycleStage.RESEARCHING, stage),
            subQuestions = listOf(query),
            evidenceItems = ranked,
            claims = claims,
            overallStatus = overall,
            answerMarkdown = answerSummary,
            adapterStatuses = adapters.map { it.status() },
            unavailableAdapters = emptyList(),
            partialWarnings = verificationReport?.caveats.orEmpty(),
            citationCoverageRatio = if (ranked.isNotEmpty()) 1f else 0f,
            fromCache = false,
            latencyMs = latencyMs,
            createdAtMs = now - latencyMs,
            updatedAtMs = now,
            verificationReport = verificationReport
        )
        sessionsById[taskId] = session
        finishActiveUi(session)
        refreshDiagnostics(cleanOwner)
        return session
    }

    fun proposeKnowledgeIngestion(
        ownerUid: String,
        title: String,
        summaryMarkdown: String,
        sources: List<ResearchSource>,
        taskId: String = "manual_${UUID.randomUUID().toString().take(8)}"
    ): Result<KnowledgeIngestionProposal> {
        val cleanOwner = ownerUid.ifBlank { "local_user" }
        val safeUrls = sources.mapNotNull { src ->
            src.url.takeIf { it.isNotBlank() && SourceEvaluationEngine.isSafeOpenableUrl(it) }
        }
        if (safeUrls.isEmpty() && sources.isEmpty()) {
            return Result.failure(IllegalArgumentException("Verified sources are required before proposing Knowledge storage."))
        }
        val pid = "prop_${UUID.randomUUID().toString().take(10)}"
        val pubDate = sources.firstOrNull { !it.publicationDate.isNullOrBlank() }?.publicationDate
        val prop = KnowledgeIngestionProposal(
            proposalId = pid,
            ownerUid = cleanOwner,
            taskId = taskId,
            title = "Research Note: ${title.take(96).ifBlank { "Verified Findings" }}",
            summaryMarkdown = summaryMarkdown,
            sourceUrls = safeUrls,
            citationCount = sources.size.coerceAtLeast(safeUrls.size),
            retrievedAtMs = clockMillisProvider(),
            publishedAt = pubDate
        )
        proposalsById[pid] = prop
        refreshDiagnostics(cleanOwner)
        return Result.success(prop)
    }

    suspend fun approveKnowledgeProposal(
        ownerUid: String,
        proposalId: String,
        approved: Boolean
    ): Result<KnowledgeIngestionProposal> {
        val cleanOwner = ownerUid.ifBlank { "local_user" }
        val existing = proposalsById[proposalId]
            ?: return Result.failure(IllegalArgumentException("Proposal '$proposalId' not found."))
        if (existing.ownerUid != cleanOwner) {
            return Result.failure(SecurityException("Proposal belongs to a different account."))
        }
        if (!approved) {
            val rejected = existing.copy(
                approvalState = ProposalApprovalState.REJECTED,
                statusMessage = "Rejected by user; nothing stored in Knowledge Library."
            )
            proposalsById[proposalId] = rejected
            refreshDiagnostics(cleanOwner)
            return Result.success(rejected)
        }

        val metadata = DocumentImportMetadataInput(
            title = existing.title,
            source = existing.sourceUrls.firstOrNull() ?: "External Research Note",
            authorOrPublisher = "Yuzin Research Intelligence",
            publicationDate = existing.publishedAt,
            license = "User-Approved Research",
            provenance = "EXTERNAL_RESEARCH | retrievedAtMs=${existing.retrievedAtMs} | citations=${existing.citationCount}",
            privacyClassification = PrivacyClassification.PUBLIC_OPEN
        )
        val body = buildString {
            appendLine("# ${existing.title}")
            appendLine("Origin: EXTERNAL_RESEARCH")
            appendLine("Retrieved At (epoch ms): ${existing.retrievedAtMs}")
            appendLine("Publication Date: ${existing.publishedAt ?: "Not reported"}")
            if (existing.sourceUrls.isNotEmpty()) {
                appendLine("Verified Source URLs:")
                existing.sourceUrls.forEach { appendLine("- $it") }
            }
            appendLine()
            append(existing.summaryMarkdown)
        }
        val (canIngest, issues) = LiveConnectorRegistry.validateCandidateBeforeStorage(
            rawContent = body,
            metadata = metadata,
            ownerApprovedExplicitly = true
        )
        if (!canIngest) {
            return Result.failure(IllegalStateException(issues.joinToString("; ") { it.message }))
        }
        val mgr = knowledgeStudioManager
        if (mgr == null) {
            val saved = existing.copy(
                approvalState = ProposalApprovalState.APPROVED,
                ingestedDocId = "local_prop_${existing.proposalId}",
                statusMessage = "Approved with EXTERNAL_RESEARCH provenance."
            )
            proposalsById[proposalId] = saved
            refreshDiagnostics(cleanOwner)
            return Result.success(saved)
        }

        return when (val outcome = mgr.ingestBytes(
            bytes = body.toByteArray(Charsets.UTF_8),
            fileName = "${existing.taskId}_research.md",
            mimeType = "text/markdown",
            metadata = metadata,
            explicitFormat = DatasetFormat.MARKDOWN
        )) {
            is TrainingActionOutcome.Success -> {
                val approvedProp = existing.copy(
                    approvalState = ProposalApprovalState.APPROVED,
                    ingestedDocId = outcome.affectedId?.takeIf { it.isNotBlank() } ?: existing.proposalId,
                    statusMessage = outcome.message
                )
                proposalsById[proposalId] = approvedProp
                refreshDiagnostics(cleanOwner)
                Result.success(approvedProp)
            }
            is TrainingActionOutcome.Denied -> Result.failure(SecurityException(outcome.reason))
            is TrainingActionOutcome.Failed -> Result.failure(IllegalStateException(outcome.reason))
        }
    }

    fun recordEvaluationMetrics(ownerUid: String, metrics: ResearchEvaluationMetrics) {
        val cleanOwner = ownerUid.ifBlank { "local_user" }
        lastEvalByOwner[cleanOwner] = metrics
        refreshDiagnostics(cleanOwner)
    }

    fun clearOwnerState(ownerUid: String) {
        val cleanOwner = ownerUid.ifBlank { "local_user" }
        sessionsById.entries.removeIf { it.value.ownerUid == cleanOwner }
        proposalsById.entries.removeIf { it.value.ownerUid == cleanOwner }
        cacheByOwnerQuery.keys.filter { it.startsWith("$cleanOwner|") }.forEach { cacheByOwnerQuery.remove(it) }
        lastEvalByOwner.remove(cleanOwner)
        if (_activeUiState.value.lastSession?.ownerUid == cleanOwner) {
            _activeUiState.value = ActiveResearchUiState()
        }
        refreshDiagnostics(cleanOwner)
    }

    fun refreshDiagnostics(ownerUid: String) {
        val cleanOwner = ownerUid.ifBlank { "local_user" }
        val owned = sessionsById.values.filter { it.ownerUid == cleanOwner }.sortedByDescending { it.updatedAtMs }
        val avgLat = if (owned.isNotEmpty()) owned.map { it.latencyMs }.average().toLong() else 0L
        val avgCov = if (owned.isNotEmpty()) owned.map { it.citationCoverageRatio }.average().toFloat() else 0f
        _diagnostics.value = ResearchDiagnosticsSnapshot(
            ownerUid = cleanOwner,
            status = "active",
            providerIndependent = true,
            adapters = adapters.map { it.status() },
            totalResearchTasks = owned.size,
            totalSourcesRetrieved = owned.sumOf { it.evidenceItems.size },
            failedTasksCount = owned.count { it.stage == ResearchLifecycleStage.FAILED },
            partialTasksCount = owned.count { it.stage == ResearchLifecycleStage.PARTIALLY_COMPLETED },
            averageLatencyMs = avgLat,
            averageCitationCoverage = avgCov,
            recentSessions = owned.take(6),
            pendingProposals = proposalsById.values.filter {
                it.ownerUid == cleanOwner && it.approvalState == ProposalApprovalState.PENDING_REVIEW
            },
            lastEvaluation = lastEvalByOwner[cleanOwner]
        )
    }

    private fun finishActiveUi(session: ResearchTaskSession) {
        _activeUiState.value = ActiveResearchUiState(
            activeTaskId = null,
            activeQuery = "",
            stage = session.stage,
            isCancellable = false,
            lastSession = session
        )
    }

    private fun finalizeCancelled(
        taskId: String,
        ownerUid: String,
        rawQuery: String,
        safeQuery: String,
        subQuestions: List<String>,
        statuses: List<RetrievalAdapterStatus>,
        unavailable: List<String>,
        history: MutableList<ResearchLifecycleStage>,
        startedMs: Long
    ): ResearchTaskSession {
        history.add(ResearchLifecycleStage.CANCELLED)
        val now = clockMillisProvider()
        val cancelled = ResearchTaskSession(
            taskId = taskId,
            ownerUid = ownerUid,
            query = rawQuery,
            sanitizedExternalQuery = safeQuery,
            stage = ResearchLifecycleStage.CANCELLED,
            stageHistory = history,
            subQuestions = subQuestions,
            evidenceItems = emptyList(),
            claims = emptyList(),
            overallStatus = ClaimVerificationStatus.INSUFFICIENT_EVIDENCE,
            answerMarkdown = "Research cancelled by user.",
            adapterStatuses = statuses,
            unavailableAdapters = unavailable,
            partialWarnings = listOf("Cancelled by user request."),
            citationCoverageRatio = 0f,
            fromCache = false,
            latencyMs = (now - startedMs).coerceAtLeast(1L),
            createdAtMs = startedMs,
            updatedAtMs = now
        )
        sessionsById[taskId] = cancelled
        finishActiveUi(cancelled)
        refreshDiagnostics(ownerUid)
        return cancelled
    }

    companion object {
        fun buildDefaultAdapters(
            geminiApiService: GeminiApiService? = null,
            curatedEntries: List<CuratedDocEntry> = emptyList(),
            webSearchTransport: WebSearchTransport? = null
        ): List<ResearchSourceAdapter> = listOf(
            KnowledgeLibrarySourceAdapter(),
            CuratedReferenceSourceAdapter(curatedEntries),
            GeminiGroundingSourceAdapter(geminiApiService),
            PublicWebSearchSlotAdapter(webSearchTransport),
            OfficialDocsConnectorAdapter()
        )
    }
}
