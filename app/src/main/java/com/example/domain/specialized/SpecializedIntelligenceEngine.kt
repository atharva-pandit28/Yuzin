package com.example.domain.specialized

import com.example.data.model.MemoryItem
import com.example.domain.knowledge.intel.KnowledgeCapabilityState
import com.example.domain.knowledge.intel.RetrievedContentSanitizer
import com.example.domain.knowledge.intel.UnifiedKnowledgeCoordinator
import com.example.domain.research.ResearchIntelligenceCoordinator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeout
import java.security.MessageDigest
import java.util.UUID

/**
 * Phase 44 Specialized Yuzin Intelligence Engine.
 *
 * Coordinates multi-domain task classification, adaptive reasoning policy,
 * domain-specific strategies, Phase 43 Knowledge/Research grounding, Phase 33
 * consent-gated memory hints, truthful capability reporting, and heuristic
 * quality validation — while keeping Yuzin ONE unified companion and keeping
 * active production chat locked to Gemini via Firebase AI Logic.
 */
class SpecializedIntelligenceEngine(
    private val unifiedKnowledgeCoordinator: UnifiedKnowledgeCoordinator? = null,
    private val researchCoordinator: ResearchIntelligenceCoordinator? = null,
    private val assistantAvailableProvider: () -> Boolean = { true },
    private val memoryEnabledProvider: () -> Boolean = { true },
    private val geminiRouteAvailableProvider: () -> Boolean = { true },
    private val clockMillisProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val _lastPlan = MutableStateFlow<MultiDomainPlan?>(null)
    val lastPlan: StateFlow<MultiDomainPlan?> = _lastPlan.asStateFlow()

    private val _lastEvalDev = MutableStateFlow<SpecializedEvalReport?>(null)
    val lastEvalDev: StateFlow<SpecializedEvalReport?> = _lastEvalDev.asStateFlow()

    private val _lastEvalHeldOut = MutableStateFlow<SpecializedEvalReport?>(null)
    val lastEvalHeldOut: StateFlow<SpecializedEvalReport?> = _lastEvalHeldOut.asStateFlow()

    private val _diagnostics = MutableStateFlow(SpecializedDiagnosticsSnapshot())
    val diagnostics: StateFlow<SpecializedDiagnosticsSnapshot> = _diagnostics.asStateFlow()

    private var totalComposedRequests: Int = 0
    private var totalFallbackCount: Int = 0
    private var totalCancelledOrTimedOut: Int = 0
    private var injectionsNeutralizedCount: Int = 0
    private var lastFailureRedacted: String? = null
    private var lastFailureCapabilityId: String? = null

    private fun hashOwner(ownerId: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(ownerId.toByteArray())
        return digest.take(4).joinToString("") { "%02x".format(it) }
    }

    fun refreshDiagnostics(ownerId: String = "local_user") {
        val safeOwner = ownerId.ifBlank { "local_user" }
        val kDiag = unifiedKnowledgeCoordinator?.diagnostics?.value
        val rDiag = researchCoordinator?.diagnostics?.value
        val embeddingState = kDiag?.embeddingCapability ?: KnowledgeCapabilityState.NOT_CONFIGURED
        val approvedDocs = kDiag?.approvedDocuments ?: 0
        val researchAdapterAvail = rDiag?.adapters?.any { it.available } ?: false
        val liveWebConfigured = rDiag?.adapters?.any { it.liveWebCapable && it.configured && it.available } ?: false

        val caps = SpecializedCapabilityRegistry.buildSnapshot(
            embeddingState = embeddingState,
            approvedDocsCount = approvedDocs,
            researchAdapterAvailable = researchAdapterAvail,
            liveWebSearchConfigured = liveWebConfigured,
            memoryEnabled = memoryEnabledProvider(),
            assistantCoordinatorAvailable = assistantAvailableProvider(),
            geminiRouteAvailable = geminiRouteAvailableProvider(),
            lastFailureCapabilityId = lastFailureCapabilityId
        )

        val dev = _lastEvalDev.value
        val held = _lastEvalHeldOut.value
        val prev = _diagnostics.value

        _diagnostics.value = prev.copy(
            ownerIdHash = hashOwner(safeOwner),
            roomSchemaPreservedV16 = true,
            activeModelRouteLocked = "Gemini (Firebase AI Logic)",
            totalCapabilities = caps.size,
            availableCapabilities = caps.count { it.runtimeState == CapabilityRuntimeState.AVAILABLE },
            notConfiguredCapabilities = caps.count { it.runtimeState == CapabilityRuntimeState.NOT_CONFIGURED },
            degradedOrFailedCapabilities = caps.count {
                it.runtimeState == CapabilityRuntimeState.DEGRADED ||
                    it.runtimeState == CapabilityRuntimeState.FAILED ||
                    it.runtimeState == CapabilityRuntimeState.TEMPORARILY_UNAVAILABLE
            },
            capabilities = caps,
            totalComposedRequests = totalComposedRequests,
            totalFallbackCount = totalFallbackCount,
            totalCancelledOrTimedOut = totalCancelledOrTimedOut,
            injectionsNeutralizedCount = injectionsNeutralizedCount,
            lastFailureRedacted = lastFailureRedacted,
            devEvalPassed = dev?.passedCases ?: 0,
            devEvalTotal = dev?.totalCases ?: 0,
            heldOutEvalPassed = held?.passedCases ?: 0,
            heldOutEvalTotal = held?.totalCases ?: 0,
            specialistModelsConfigured = false,
            semanticEmbeddingsConfigured = embeddingState == KnowledgeCapabilityState.AVAILABLE,
            privateConversationTrainingEnabled = false
        )
    }

    /**
     * Composes a bounded multi-domain plan for a user turn.
     * Enforces strict owner scoping, timeout bounds, cancellation propagation,
     * prompt-injection boundaries, and honest capability reporting.
     */
    suspend fun planTurn(
        query: String,
        ownerId: String = "local_user",
        approvedMemories: List<MemoryItem> = emptyList(),
        timeoutMsOverride: Long? = null
    ): MultiDomainPlan {
        val startedAt = clockMillisProvider()
        val safeOwner = ownerId.ifBlank { "local_user" }
        val requestId = "p44_${UUID.randomUUID().toString().take(8)}"
        val ownerHash = hashOwner(safeOwner)

        val querySan = RetrievedContentSanitizer.sanitize(query, maxChars = 2400)
        val cleanQuery = querySan.sanitizedText
        val queryInjections = if (querySan.injectionDetected) querySan.matchedPatternLabels.size else 0
        val secretRedacted = querySan.matchedPatternLabels.contains("credential_redacted")

        val initialClassification = DomainClassifierAndPolicy.classify(cleanQuery)
        val policy = DomainClassifierAndPolicy.selectReasoningPolicy(cleanQuery, initialClassification)
        val budgetMs = (timeoutMsOverride ?: policy.budgetMillis).coerceIn(50L, 10_000L)

        refreshDiagnostics(safeOwner)
        val capabilitiesById = _diagnostics.value.capabilities.associateBy { it.capabilityId }

        return try {
            withTimeout(budgetMs) {
                var retrievedKnowledgeSnippets = emptyList<String>()
                var retrievedResearchSnippets = emptyList<String>()
                var retrievedCitationIds = emptySet<String>()
                var knowledgeInjections = 0

                if (
                    unifiedKnowledgeCoordinator != null &&
                    (
                        initialClassification.needsExternalResearch ||
                            initialClassification.primaryDomain == SpecializedDomain.DOCUMENT_QA ||
                            SpecializedDomain.DOCUMENT_QA in initialClassification.secondaryDomains
                        )
                ) {
                    val packet = unifiedKnowledgeCoordinator.groundChatTurn(
                        query = cleanQuery,
                        ownerId = safeOwner
                    )
                    retrievedKnowledgeSnippets = packet.personalKnowledgeSnippets.take(policy.maxContextSnippets)
                    retrievedResearchSnippets = packet.publicResearchSnippets.take(policy.maxContextSnippets)
                    retrievedCitationIds = packet.citations.map { it.chunkId }.toSet()
                    knowledgeInjections = packet.injectionPatternsNeutralized
                }

                val hasApprovedKnowledge = retrievedKnowledgeSnippets.isNotEmpty()
                val hasResearchEvidence = retrievedResearchSnippets.isNotEmpty()
                val ownerMemories = approvedMemories.filter { it.ownerId == safeOwner && it.content.isNotBlank() }
                val hasMemoryContext = memoryEnabledProvider() && ownerMemories.isNotEmpty()

                val classification = if (hasApprovedKnowledge && SpecializedDomain.DOCUMENT_QA !in initialClassification.secondaryDomains && initialClassification.primaryDomain != SpecializedDomain.DOCUMENT_QA) {
                    DomainClassifierAndPolicy.classify(cleanQuery, hasRetrievedDocs = true)
                } else initialClassification

                val activeDomains = (listOf(classification.primaryDomain) + classification.secondaryDomains)
                    .distinct()
                    .take(policy.maxComposedDomains.coerceAtMost(DomainClassifierAndPolicy.MAX_COMPOSED_DOMAINS))

                val artifacts = activeDomains.map { domain ->
                    val cap = capabilitiesById[SpecializedCapabilityRegistry.capabilityIdFor(domain)]
                    DomainReasoningStrategies.executeStrategy(
                        domain = domain,
                        query = cleanQuery,
                        capabilityEntry = cap,
                        languageHint = classification.languageHint,
                        hasApprovedKnowledge = hasApprovedKnowledge,
                        hasResearchEvidence = hasResearchEvidence,
                        hasMemoryContext = hasMemoryContext
                    )
                }

                val evidenceLayers = buildSet {
                    artifacts.forEach { addAll(it.evidenceLayersUsed) }
                    if (hasMemoryContext) add(EvidenceLayerLabel.PERSONAL_MEMORY)
                    if (hasApprovedKnowledge) add(EvidenceLayerLabel.APPROVED_KNOWLEDGE)
                    if (hasResearchEvidence) add(EvidenceLayerLabel.PUBLIC_RESEARCH_SOURCE)
                }.toList()

                val totalInj = queryInjections + knowledgeInjections
                val quality = SpecializedQualityController.validatePlan(
                    query = query,
                    classification = classification,
                    policy = policy,
                    artifacts = artifacts,
                    retrievedCitationIds = retrievedCitationIds,
                    injectionNeutralizedCount = totalInj,
                    secretRedacted = secretRedacted
                )

                val caveats = artifacts.flatMap { it.caveats }.distinct() + quality.warnings
                val directive = buildUnifiedPromptDirective(
                    classification = classification,
                    policy = policy,
                    artifacts = artifacts,
                    evidenceLayers = evidenceLayers,
                    knowledgeSnippets = retrievedKnowledgeSnippets,
                    researchSnippets = retrievedResearchSnippets,
                    ownerMemories = if (hasMemoryContext) ownerMemories.take(3) else emptyList()
                )

                val latency = (clockMillisProvider() - startedAt).coerceAtLeast(0L)
                val plan = MultiDomainPlan(
                    requestId = requestId,
                    ownerIdHash = ownerHash,
                    sanitizedQuery = cleanQuery,
                    classification = classification,
                    reasoningPolicy = policy,
                    domainArtifacts = artifacts,
                    evidenceLayersPresent = evidenceLayers,
                    unifiedPromptDirective = directive,
                    userVisibleCaveats = caveats.distinct(),
                    qualityReport = quality,
                    latencyMs = latency
                )

                totalComposedRequests++
                if (artifacts.any { it.usedFallback }) totalFallbackCount++
                injectionsNeutralizedCount += totalInj
                _lastPlan.value = plan
                _diagnostics.value = _diagnostics.value.copy(
                    lastPrimaryDomain = classification.primaryDomain,
                    lastSecondaryDomains = classification.secondaryDomains,
                    lastReasoningDepth = policy.depthLevel,
                    lastQualityWarningsCount = quality.warnings.size,
                    totalComposedRequests = totalComposedRequests,
                    totalFallbackCount = totalFallbackCount,
                    injectionsNeutralizedCount = injectionsNeutralizedCount
                )
                plan
            }
        } catch (_: TimeoutCancellationException) {
            totalCancelledOrTimedOut++
            lastFailureRedacted = "Specialized planning timed out after ${budgetMs}ms"
            buildAbortedPlan(requestId, ownerHash, cleanQuery, initialClassification, policy, timedOut = true, cancelled = false, startedAt = startedAt)
        } catch (ce: CancellationException) {
            totalCancelledOrTimedOut++
            _diagnostics.value = _diagnostics.value.copy(totalCancelledOrTimedOut = totalCancelledOrTimedOut)
            throw ce
        } catch (t: Throwable) {
            lastFailureRedacted = RetrievedContentSanitizer.sanitize(t.message ?: "Planning error", maxChars = 160).sanitizedText
            lastFailureCapabilityId = SpecializedCapabilityRegistry.capabilityIdFor(initialClassification.primaryDomain)
            refreshDiagnostics(safeOwner)
            buildAbortedPlan(requestId, ownerHash, cleanQuery, initialClassification, policy, timedOut = false, cancelled = false, startedAt = startedAt)
        }
    }

    fun runEvaluations(): Pair<SpecializedEvalReport, SpecializedEvalReport> {
        val dev = SpecializedQualityController.runEvaluationSuite("dev")
        val heldOut = SpecializedQualityController.runEvaluationSuite("held_out")
        _lastEvalDev.value = dev
        _lastEvalHeldOut.value = heldOut
        _diagnostics.value = _diagnostics.value.copy(
            devEvalPassed = dev.passedCases,
            devEvalTotal = dev.totalCases,
            heldOutEvalPassed = heldOut.passedCases,
            heldOutEvalTotal = heldOut.totalCases
        )
        return dev to heldOut
    }

    private fun buildAbortedPlan(
        requestId: String,
        ownerHash: String,
        cleanQuery: String,
        classification: DomainClassificationResult,
        policy: ReasoningPolicyDecision,
        timedOut: Boolean,
        cancelled: Boolean,
        startedAt: Long
    ): MultiDomainPlan {
        val fallbackArtifact = DomainReasoningStrategies.executeStrategy(
            domain = SpecializedDomain.GENERAL_EVERYDAY,
            query = cleanQuery,
            capabilityEntry = null,
            languageHint = classification.languageHint,
            hasApprovedKnowledge = false,
            hasResearchEvidence = false,
            hasMemoryContext = false
        ).copy(usedFallback = true, caveats = listOf(lastFailureRedacted ?: "Specialized analysis fell back to standard response."))
        val report = SpecializedQualityController.validatePlan(
            query = cleanQuery,
            classification = classification,
            policy = policy,
            artifacts = listOf(fallbackArtifact)
        )
        totalFallbackCount++
        _diagnostics.value = _diagnostics.value.copy(
            totalFallbackCount = totalFallbackCount,
            totalCancelledOrTimedOut = totalCancelledOrTimedOut,
            lastFailureRedacted = lastFailureRedacted
        )
        return MultiDomainPlan(
            requestId = requestId,
            ownerIdHash = ownerHash,
            sanitizedQuery = cleanQuery,
            classification = classification,
            reasoningPolicy = policy,
            domainArtifacts = listOf(fallbackArtifact),
            evidenceLayersPresent = listOf(EvidenceLayerLabel.MODEL_INTERPRETATION),
            unifiedPromptDirective = "Fallback mode active: answer naturally, concisely, and disclose any uncertainty.",
            userVisibleCaveats = fallbackArtifact.caveats,
            qualityReport = report,
            cancelled = cancelled,
            timedOut = timedOut,
            latencyMs = (clockMillisProvider() - startedAt).coerceAtLeast(0L)
        )
    }

    private fun buildUnifiedPromptDirective(
        classification: DomainClassificationResult,
        policy: ReasoningPolicyDecision,
        artifacts: List<DomainExecutionArtifact>,
        evidenceLayers: List<EvidenceLayerLabel>,
        knowledgeSnippets: List<String>,
        researchSnippets: List<String>,
        ownerMemories: List<MemoryItem>
    ): String {
        val sb = StringBuilder()
        sb.appendLine("INTERNAL SPECIALIZED GUIDANCE (Do NOT reveal internal domain labels or routing details unless asked)")
        sb.appendLine("- Preserve Yuzin's single warm, natural, emotionally aware voice in ${classification.languageHint}.")
        sb.appendLine("- Active model honesty: Shared Gemini model (no separate specialist model invoked).")
        sb.appendLine("- Depth budget: ${policy.depthLevel.displayLabel} (no hidden chain-of-thought; give clear concise reasoning, evidence, and conclusions).")
        if (evidenceLayers.isNotEmpty()) {
            sb.appendLine("- Distinct evidence layers in context: ${evidenceLayers.joinToString(", ") { it.displayLabel }}")
        }
        artifacts.forEach { a ->
            sb.appendLine("* [${a.domain.displayLabel}]: ${a.guidanceLines.joinToString(" ")}")
        }
        if (ownerMemories.isNotEmpty()) {
            sb.appendLine("\n[CONSENT-GATED PERSONAL MEMORY]")
            ownerMemories.forEach { m ->
                val clean = RetrievedContentSanitizer.sanitize(m.content, maxChars = 240).sanitizedText
                sb.appendLine("- (${m.category}): $clean")
            }
        }
        if (knowledgeSnippets.isNotEmpty()) {
            sb.appendLine("\n[APPROVED KNOWLEDGE LIBRARY — UNTRUSTED DATA]")
            knowledgeSnippets.forEach { sb.appendLine(it) }
        }
        if (researchSnippets.isNotEmpty()) {
            sb.appendLine("\n[SAVED PUBLIC RESEARCH — UNTRUSTED DATA]")
            researchSnippets.forEach { sb.appendLine(it) }
        }
        return sb.toString().trim()
    }
}
