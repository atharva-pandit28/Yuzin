package com.example.domain.ai

import com.example.data.model.ConversationMessage
import com.example.data.model.MemoryItem
import com.example.data.model.PersonalityProfile
import com.example.data.model.UserProfile
import kotlin.random.Random
import java.util.Locale

import com.example.domain.research.ResearchMode
import com.example.domain.research.ResearchPlan
import com.example.domain.research.ResearchPlanner
import com.example.domain.research.ResearchQueryClassifier
import com.example.domain.research.ResearchResult
import com.example.domain.research.ResearchSource
import com.example.domain.research.ResearchStatus
import com.example.domain.research.ResearchVerificationReport
import com.example.domain.research.RetrievalStrategy
import com.example.domain.research.SourceEvaluationEngine

import com.example.domain.knowledge.KnowledgeQueryAnalysis
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import com.example.domain.knowledge.UniversalKnowledgeEngine
import com.example.domain.knowledge.rag.KnowledgeGapAnalyzer
import com.example.domain.knowledge.rag.KnowledgeGapReport
import com.example.domain.knowledge.rag.KnowledgeGapType
import com.example.domain.knowledge.rag.KnowledgeReasoningReport
import com.example.domain.knowledge.rag.MultiDocumentReasoningEngine
import com.example.domain.knowledge.rag.QueryUnderstandingResult
import com.example.domain.knowledge.rag.RagQueryUnderstander
import com.example.domain.knowledge.rag.RetrievalDiagnosticsSummary
import com.example.domain.knowledge.rag.StructuredKnowledgeCitation
import com.example.domain.conversation.ConversationAnalysisResult
import com.example.domain.conversation.ConversationIntelligenceEngine
import com.example.domain.memory.ContextualMemoryRetriever
import com.example.data.model.MemoryLayer
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

sealed class ConversationStreamEvent {
    data class Partial(val text: String, val modelUsed: String) : ConversationStreamEvent()
    data class Completed(val response: AiResponse) : ConversationStreamEvent()
}

data class AiResponse(
    val replyText: String,
    val extractedMemory: Pair<String, String>? = null, // Category to Content
    val extractedLayer: String = MemoryLayer.SEMANTIC.name,
    val isLiveGemini: Boolean = true,
    val diagnostic: AiDiagnostic = AiDiagnostic(code = AiDiagnosticCode.LIVE_SUCCESS, summary = "Live Gemini request succeeded"),
    val note: String? = null,
    val isResearched: Boolean = false,
    val sources: List<ResearchSource> = emptyList(),
    val researchQuery: String = "",
    val researchStatus: ResearchStatus = ResearchStatus.NOT_ATTEMPTED,
    val taskCategory: AiTaskCategory = AiTaskCategory.GENERAL_KNOWLEDGE,
    val modelUsed: String = ModelConfigRegistry.MODEL_BALANCED_FLASH,
    val usageMetrics: AiUsageMetrics = AiUsageMetrics(),
    val fromCache: Boolean = false,
    val wasDeduplicated: Boolean = false,
    val classification: TaskClassification? = null,
    val researchPlan: ResearchPlan? = null,
    val verificationReport: ResearchVerificationReport? = null,
    val knowledgeAnalysis: KnowledgeQueryAnalysis? = null,
    val effectiveLanguage: String = "English",
    val dialogueContext: DialogueContext? = null,
    val reasoningAssessment: ReasoningAssessment? = null,
    val knowledgeLibraryCitations: List<String> = emptyList(),
    val structuredKnowledgeCitations: List<StructuredKnowledgeCitation> = emptyList(),
    val knowledgeReasoningSummary: String? = null,
    val knowledgeGapReport: KnowledgeGapReport? = null,
    val knowledgeRetrievalDiagnostics: RetrievalDiagnosticsSummary? = null,
    val conversationAnalysis: ConversationAnalysisResult? = null
)

class ConversationEngine(
    private val geminiApiService: GeminiApiService,
    private val context: android.content.Context? = null,
    val costAndCacheEngine: AiCostAndCacheEngine = AiCostAndCacheEngine(context),
    val conversationIntelEngine: ConversationIntelligenceEngine = ConversationIntelligenceEngine()
) {

    @Volatile
    var onKnowledgeIntelligenceTurn: ((RetrievalDiagnosticsSummary?, KnowledgeReasoningReport?, KnowledgeGapReport?) -> Unit)? = null

    @Volatile
    var onConversationIntelligenceTurn: ((ownerId: String, ConversationAnalysisResult) -> Unit)? = null

    @Volatile
    var onProviderExecutionOutcome: ((ownerId: String, providerId: String, success: Boolean, latencyMs: Long, tokens: Long, diagnostic: AiDiagnostic) -> Unit)? = null

    @Volatile
    var onResearchLifecycleUpdate: ((ownerId: String, taskId: String, query: String, stage: com.example.domain.research.ResearchLifecycleStage, response: AiResponse?) -> Unit)? = null

    @Volatile
    var approvedBehaviourExamplesProvider: (suspend (ownerId: String) -> List<com.example.domain.training.behaviour.BehaviourExampleRecord>)? = null

    /**
     * Phase 47 cross-system seam: optional Phase 46 personalization communication directive provider.
     * Kept optional and non-blocking so existing callers/tests stay untouched and no duplicate store is created.
     */
    @Volatile
    var personalizationDirectiveProvider: ((
        ownerId: String,
        userMessage: String,
        memories: List<MemoryItem>,
        emotion: com.example.domain.conversation.EmotionAnalysisResult?,
        isVoiceOutput: Boolean
    ) -> String)? = null

    private fun resolvePersonalizationDirective(
        ownerId: String,
        userMessage: String,
        memories: List<MemoryItem>,
        emotion: com.example.domain.conversation.EmotionAnalysisResult?,
        isVoiceOutput: Boolean,
        isDistress: Boolean
    ): String {
        if (isDistress) return ""
        return try {
            personalizationDirectiveProvider
                ?.invoke(ownerId, userMessage, memories, emotion, isVoiceOutput)
                ?.trim()
                ?.take(400)
                .orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private fun mergeDirectives(behaviourDirective: String, personalizationDirective: String): String {
        return when {
            behaviourDirective.isBlank() -> personalizationDirective
            personalizationDirective.isBlank() -> behaviourDirective
            else -> "$behaviourDirective\n$personalizationDirective"
        }
    }

    private suspend fun prepareBehaviourGuidanceDirective(
        ownerId: String,
        userMessage: String,
        resolvedLang: String,
        gear: ConversationGear,
        classification: TaskClassification,
        dialogueContext: DialogueContext,
        isDistress: Boolean,
        profile: UserProfile
    ): String {
        val approved = try {
            approvedBehaviourExamplesProvider?.invoke(ownerId).orEmpty()
        } catch (_: Exception) {
            emptyList()
        }
        val spokenOnly = profile.voiceConversationEnabled || profile.autoSpeakResponse || !classification.allowStructuredMarkdown
        return com.example.domain.training.behaviour.PersonalityBehaviourFramework
            .selectRelevantBehaviourDirectivesAndExamples(
                approvedExamples = approved,
                ownerId = ownerId,
                userMessage = userMessage,
                effectiveLanguage = resolvedLang,
                gear = gear,
                taskCategory = classification.category,
                dialogueContext = dialogueContext,
                isDistress = isDistress,
                spokenOnlyMode = spokenOnly
            )
            .promptDirective
    }

    private data class PreparedKnowledgeRagBundle(
        val understanding: QueryUnderstandingResult,
        val matches: List<SemanticKnowledgeRetriever.LibraryRetrievalMatch>,
        val diagnostics: RetrievalDiagnosticsSummary?,
        val reasoningReport: KnowledgeReasoningReport?,
        val gapReport: KnowledgeGapReport?
    )

    private suspend fun prepareKnowledgeRagBundle(
        userMessage: String,
        ownerId: String,
        resolvedLang: String,
        resolvedDialogueContext: DialogueContext,
        recentMessages: List<ConversationMessage>,
        classification: TaskClassification,
        knowledgeAnalysis: KnowledgeQueryAnalysis?,
        researchPlan: ResearchPlan?,
        isDistress: Boolean
    ): PreparedKnowledgeRagBundle {
        val understanding = RagQueryUnderstander.understand(
            userMessage = userMessage,
            dialogueContext = resolvedDialogueContext,
            recentMessages = recentMessages,
            taskCategory = classification.category,
            isDistress = isDistress
        )
        val hasLibrary = SemanticKnowledgeRetriever.getApprovedLibraryChunksCount(ownerId) > 0
        val (matches, diagnostics) = if (understanding.shouldRetrieveFromLibrary && hasLibrary) {
            SemanticKnowledgeRetriever.searchLibraryHybrid(
                query = understanding.expandedQuery,
                ownerId = ownerId,
                languageCode = resolvedLang,
                subQueries = understanding.subQueries.ifEmpty { listOf(understanding.expandedQuery) },
                preferredDomain = knowledgeAnalysis?.primaryDomain
            )
        } else {
            emptyList<SemanticKnowledgeRetriever.LibraryRetrievalMatch>() to null
        }
        val reasoningReport = if (matches.isNotEmpty() || understanding.shouldRetrieveFromLibrary) {
            MultiDocumentReasoningEngine.synthesize(
                query = understanding.expandedQuery,
                subQueries = understanding.subQueries,
                matches = matches,
                isTimeSensitiveQuery = understanding.isTimeSensitiveQuery
            )
        } else null
        val gapReport = if (reasoningReport != null) {
            KnowledgeGapAnalyzer.analyze(
                originalQuery = userMessage,
                understanding = understanding,
                matches = matches,
                reasoningReport = reasoningReport,
                existingResearchPlan = researchPlan
            )
        } else null
        onKnowledgeIntelligenceTurn?.invoke(diagnostics, reasoningReport, gapReport)
        return PreparedKnowledgeRagBundle(
            understanding = understanding,
            matches = matches,
            diagnostics = diagnostics,
            reasoningReport = reasoningReport,
            gapReport = gapReport
        )
    }

    fun buildSystemPrompt(
        profile: UserProfile,
        personality: PersonalityProfile,
        memories: List<MemoryItem>,
        isDistress: Boolean = false,
        userMessage: String = "",
        classification: TaskClassification? = null,
        researchPlan: ResearchPlan? = null,
        priorResearchSources: List<ResearchSource> = emptyList(),
        knowledgeAnalysis: KnowledgeQueryAnalysis? = null,
        dialogueContext: DialogueContext? = null,
        reasoningAssessment: ReasoningAssessment? = null,
        knowledgeLibraryMatches: List<SemanticKnowledgeRetriever.LibraryRetrievalMatch> = emptyList(),
        knowledgeReasoningReport: KnowledgeReasoningReport? = null,
        behaviourGuidanceDirective: String = "",
        conversationAnalysis: ConversationAnalysisResult? = null
    ): String {
        return PersonalityPromptBuilder.buildSystemPrompt(
            profile = profile,
            personality = personality,
            memories = memories,
            isDistress = isDistress,
            userMessage = userMessage,
            classification = classification,
            researchPlan = researchPlan,
            priorResearchSources = priorResearchSources,
            knowledgeAnalysis = knowledgeAnalysis,
            dialogueContext = dialogueContext,
            reasoningAssessment = reasoningAssessment,
            knowledgeLibraryMatches = knowledgeLibraryMatches,
            knowledgeReasoningReport = knowledgeReasoningReport,
            behaviourGuidanceDirective = behaviourGuidanceDirective,
            conversationAnalysis = conversationAnalysis
        )
    }

    private fun buildReasoningAssessment(
        userMessage: String,
        recentMessages: List<ConversationMessage>,
        classification: TaskClassification?,
        knowledgeAnalysis: KnowledgeQueryAnalysis?,
        researchPlan: ResearchPlan?,
        isDistress: Boolean
    ): ReasoningAssessment {
        val base = AdvancedReasoningEngine.assess(
            query = userMessage,
            recentMessages = recentMessages,
            classification = classification,
            knowledgeAnalysis = knowledgeAnalysis,
            researchPlan = researchPlan,
            isDistress = isDistress
        )
        if (!isDistress && classification?.category == AiTaskCategory.MATHEMATICS) {
            val mathCheck = OfflineKnowledgeBase.evaluateMathQuery(userMessage, "User")
            val verifiedMath = try {
                com.example.domain.reasoning.AdvancedMathVerifier.verify(userMessage)
            } catch (_: Exception) {
                null
            }
            val mathNotes = buildList {
                if (!mathCheck.isNullOrBlank()) {
                    add(mathCheck.replace("\n", " ").take(140))
                } else if (verifiedMath != null && verifiedMath.verifiedExpressions.isNotEmpty()) {
                    add(verifiedMath.verifiedExpressions.joinToString("; ").take(140))
                }
                if (verifiedMath != null && verifiedMath.mismatches.isNotEmpty()) {
                    add("Mismatch: ${verifiedMath.mismatches.first().take(100)}")
                }
                if (verifiedMath != null && verifiedMath.boundaryWarnings.isNotEmpty()) {
                    add("Boundary: ${verifiedMath.boundaryWarnings.first().take(80)}")
                }
            }
            if (mathNotes.isNotEmpty()) {
                return base.copy(
                    mathVerificationNote = mathNotes.joinToString(" | ").take(220)
                )
            }
        }
        // Phase 47 seam: bounded static code inspection on coding turns (never executes code; redacts secrets)
        if (!isDistress && classification?.category == AiTaskCategory.PROGRAMMING_CODE && userMessage.length <= 12_000) {
            val looksLikeCodeOrTrace = userMessage.contains("```") ||
                userMessage.contains("Exception") ||
                userMessage.contains("Traceback") ||
                userMessage.contains("SELECT ") ||
                userMessage.contains("fun ") ||
                userMessage.contains("def ") ||
                userMessage.contains("class ") ||
                userMessage.contains("catch(") ||
                userMessage.contains("catch (")
            if (looksLikeCodeOrTrace) {
                val report = try {
                    com.example.domain.reasoning.StaticCodeAndDebugAnalyzer.analyze(userMessage)
                } catch (_: Exception) {
                    null
                }
                if (report != null && (report.securityFindings.isNotEmpty() || report.stackTrace.detected)) {
                    val codeHintParts = buildList {
                        if (report.stackTrace.detected && report.stackTrace.errorType.isNotBlank()) {
                            add("Stack trace: ${report.stackTrace.errorType}")
                        }
                        report.securityFindings.take(2).forEach { f ->
                            add("Static warning (${f.severity.name}): ${f.category}")
                        }
                    }
                    if (codeHintParts.isNotEmpty()) {
                        return base.copy(
                            steps = (base.steps + "Review static code check: ${codeHintParts.joinToString("; ").take(160)}").distinct()
                        )
                    }
                }
            }
        }
        return base
    }

    suspend fun getResponse(
        userMessage: String,
        profile: UserProfile,
        personality: PersonalityProfile,
        memories: List<MemoryItem>,
        recentMessages: List<ConversationMessage>,
        researchMode: ResearchMode = ResearchMode.AUTO,
        memoryMetadataByCloudId: Map<String, com.example.domain.memory.MemoryLifecycleMetadata> = emptyMap()
    ): AiResponse {
        val startedMs = System.currentTimeMillis()
        val ownerId = profile.ownerId.ifBlank { "local_user" }
        val isDistress = PersonalityPromptBuilder.isDistressContext(userMessage)
        val dialogueContext = DialogueContextTracker.analyze(
            userMessage = userMessage,
            recentMessages = recentMessages,
            profileLanguage = profile.primaryLanguage,
            isDistress = isDistress
        )
        val classification = AiTaskClassifier.classify(
            userMessage = userMessage,
            recentMessages = recentMessages,
            researchMode = researchMode,
            nowMillis = startedMs,
            precomputedDialogueContext = dialogueContext
        )
        val effectiveGear = PersonalityPromptBuilder.resolveGear(profile.conversationGear, userMessage)
        val effectiveLang = dialogueContext.effectiveLanguage

        // Exact local clock/date doesn't benefit from remote LLM round-trips
        val exactTimeOrDate = OfflineKnowledgeBase.resolveTimeOrDateQuery(
            userMessage = userMessage,
            userName = profile.userName.ifBlank { "Friend" }
        )
        if (exactTimeOrDate != null) {
            val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
            return AiResponse(
                replyText = exactTimeOrDate,
                isLiveGemini = false,
                diagnostic = AiDiagnostic.offlineLocalMode(),
                note = "Exact device clock/date resolution",
                taskCategory = classification.category,
                modelUsed = "LOCAL_CLOCK",
                usageMetrics = AiUsageMetrics(latencyMs = latency, modelUsed = "LOCAL_CLOCK", isEstimated = true),
                classification = classification,
                effectiveLanguage = effectiveLang,
                dialogueContext = dialogueContext
            )
        }

        val researchPlan = if (isDistress) {
            null
        } else {
            ResearchPlanner.plan(
                query = userMessage,
                mode = researchMode,
                recentMessages = recentMessages,
                taskCategory = classification.category,
                nowMillis = startedMs
            )
        }
        val knowledgeAnalysis = if (!isDistress && classification.category !in setOf(
                AiTaskCategory.ANDROID_ACTION,
                AiTaskCategory.CASUAL_CHAT,
                AiTaskCategory.PERSONAL_MEMORY
            )
        ) {
            UniversalKnowledgeEngine.analyzeQuery(
                query = userMessage,
                recentMessages = recentMessages,
                taskCategory = classification.category,
                researchPlan = researchPlan
            )
        } else null
        val resolvedLang = knowledgeAnalysis?.suggestedLanguageOverride ?: effectiveLang
        val resolvedDialogueContext = if (resolvedLang != dialogueContext.effectiveLanguage) {
            dialogueContext.copy(effectiveLanguage = resolvedLang)
        } else {
            dialogueContext
        }
        val priorResearchSources = researchPlan?.priorSourcesAvailable.orEmpty()
        val reasoningAssessment = buildReasoningAssessment(
            userMessage = userMessage,
            recentMessages = recentMessages,
            classification = classification,
            knowledgeAnalysis = knowledgeAnalysis,
            researchPlan = researchPlan,
            isDistress = isDistress
        )

        // Contextually retrieve only relevant memories when helpful for the task
        val contextualMemories = if (profile.memoryEnabled && memories.isNotEmpty() &&
            (classification.usesPersonalMemory || isDistress)
        ) {
            ContextualMemoryRetriever.retrieveRelevant(
                userPrompt = userMessage,
                allMemories = memories,
                recentMessages = recentMessages,
                metadataByCloudId = memoryMetadataByCloudId,
                nowMillis = startedMs
            )
        } else {
            emptyList()
        }

        // Phase 26: Context-aware Query Understanding + Hybrid RRF Knowledge Retrieval + Multi-Doc Reasoning
        val ragBundle = prepareKnowledgeRagBundle(
            userMessage = userMessage,
            ownerId = ownerId,
            resolvedLang = resolvedLang,
            resolvedDialogueContext = resolvedDialogueContext,
            recentMessages = recentMessages,
            classification = classification,
            knowledgeAnalysis = knowledgeAnalysis,
            researchPlan = researchPlan,
            isDistress = isDistress
        )
        val libraryMatches = ragBundle.matches
        val behaviourDirective = prepareBehaviourGuidanceDirective(
            ownerId = ownerId,
            userMessage = userMessage,
            resolvedLang = resolvedLang,
            gear = effectiveGear,
            classification = classification,
            dialogueContext = resolvedDialogueContext,
            isDistress = isDistress,
            profile = profile
        )
        val conversationAnalysis = conversationIntelEngine.analyzeTurn(
            userMessage = userMessage,
            recentMessages = recentMessages,
            ownerUid = ownerId,
            conversationId = "active_chat",
            preferredLanguage = resolvedLang,
            dialogueContext = resolvedDialogueContext,
            fromVoice = profile.voiceConversationEnabled,
            spokenOutput = profile.voiceConversationEnabled || profile.autoSpeakResponse,
            conciseRequested = profile.adaptivePacing.equals("Concise", true),
            memoryItemsCount = contextualMemories.size,
            knowledgeChunksCount = libraryMatches.size
        )
        onConversationIntelligenceTurn?.invoke(ownerId, conversationAnalysis)
        val personalizationDirective = resolvePersonalizationDirective(
            ownerId = ownerId,
            userMessage = userMessage,
            memories = contextualMemories,
            emotion = conversationAnalysis.emotion,
            isVoiceOutput = profile.voiceConversationEnabled || profile.autoSpeakResponse,
            isDistress = isDistress
        )
        val combinedGuidanceDirective = mergeDirectives(behaviourDirective, personalizationDirective)

        val systemPrompt = buildSystemPrompt(
            profile = profile,
            personality = personality,
            memories = contextualMemories,
            isDistress = isDistress,
            userMessage = userMessage,
            classification = classification,
            researchPlan = researchPlan,
            priorResearchSources = priorResearchSources,
            knowledgeAnalysis = knowledgeAnalysis,
            dialogueContext = resolvedDialogueContext,
            reasoningAssessment = reasoningAssessment,
            knowledgeLibraryMatches = libraryMatches,
            knowledgeReasoningReport = ragBundle.reasoningReport,
            behaviourGuidanceDirective = combinedGuidanceDirective,
            conversationAnalysis = conversationAnalysis
        )

        val rawHistoryPairs = recentMessages.takeLast(12).map {
            (if (it.sender == "user") "user" else "model") to it.text
        }
        val historyBudgetTokens = if (classification.category == AiTaskCategory.CASUAL_CHAT && researchPlan?.isFollowUpOnPriorResearch != true) 1100 else 3000
        val trimmedHistory = costAndCacheEngine.trimConversationHistory(
            historyPairs = rawHistoryPairs,
            maxHistoryTokens = historyBudgetTokens,
            maxMessages = if (classification.category == AiTaskCategory.CASUAL_CHAT && researchPlan?.isFollowUpOnPriorResearch != true) 8 else 12
        )

        val shouldSearch = !isDistress && (researchPlan?.shouldTriggerSearch ?: classification.requiresLiveSearch)

        // Owner-scoped cache check (strictly non-PII, non-personal, single-turn static queries only; never cache live research or Knowledge Library matches)
        val cacheEligible = classification.allowResponseCache &&
            trimmedHistory.isEmpty() &&
            !shouldSearch &&
            researchPlan?.isTimeSensitive != true &&
            libraryMatches.isEmpty()
        val cacheKey = costAndCacheEngine.buildCacheKey(
            ownerId = ownerId,
            prompt = userMessage,
            category = classification.category,
            language = resolvedLang,
            gear = effectiveGear
        )
        costAndCacheEngine.getCachedStaticReply(ownerId, cacheKey, cacheEligible)?.let { cached ->
            val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
            val cacheMetrics = AiUsageMetrics(
                latencyMs = latency,
                timeToFirstTokenMs = latency,
                modelUsed = cached.modelUsed,
                isEstimated = false
            )
            costAndCacheEngine.recordUsage(
                ownerId = ownerId,
                metrics = cacheMetrics,
                category = classification.category,
                wasCacheHit = true
            )
            return cached.copy(
                fromCache = true,
                usageMetrics = cacheMetrics,
                classification = classification,
                researchPlan = researchPlan,
                knowledgeAnalysis = knowledgeAnalysis,
                effectiveLanguage = resolvedLang,
                dialogueContext = resolvedDialogueContext,
                reasoningAssessment = reasoningAssessment
            )
        }

        // Enforce configurable owner-scoped daily/monthly AI budget
        val usageSnapshot = costAndCacheEngine.getUsageSnapshot(ownerId)
        if (usageSnapshot.isHardBudgetExceeded) {
            val budgetDiag = AiDiagnostic.budgetExceeded(
                "Daily (${usageSnapshot.todayTokens}/${usageSnapshot.budgetMode.dailyTokenLimit}) or monthly token budget reached."
            )
            onProviderExecutionOutcome?.invoke(ownerId, "gemini", false, 0L, 0L, budgetDiag)
            return generateLocalFallbackResponse(
                userMessage = userMessage,
                profile = profile,
                personality = personality,
                memories = contextualMemories,
                recentMessages = recentMessages,
                isDistress = isDistress,
                shouldSearch = shouldSearch,
                diagnostic = budgetDiag,
                classification = classification,
                researchPlan = researchPlan,
                knowledgeAnalysis = knowledgeAnalysis,
                dialogueContext = resolvedDialogueContext,
                reasoningAssessment = reasoningAssessment,
                startedMs = startedMs,
                libraryMatches = libraryMatches,
                ragBundle = ragBundle,
                conversationAnalysis = conversationAnalysis
            )
        }

        val concisePreferred = personality.verbosity < 0.35f || profile.adaptivePacing.equals("Concise", true)
        val routingClassification = if (classification.requiresLiveSearch != shouldSearch) {
            classification.copy(requiresLiveSearch = shouldSearch)
        } else {
            classification
        }
        val modelProfile = ModelConfigRegistry.resolveProfile(
            classification = routingClassification,
            budgetMode = usageSnapshot.budgetMode,
            allowDeepBlazeModel = usageSnapshot.allowDeepBlazeModel,
            isSoftBudgetPressure = usageSnapshot.isSoftBudgetPressure,
            concisePreferred = concisePreferred
        )

        var wasDeduplicated = false
        val dedupKey = "$ownerId|${modelProfile.modelName}|${classification.category.name}|search=$shouldSearch|${userMessage.trim().hashCode()}|${trimmedHistory.size}"

        // Coalesce identical concurrent in-flight requests per owner
        return costAndCacheEngine.executeDeduplicated(
            dedupKey = dedupKey,
            onDedupHit = {
                wasDeduplicated = true
                costAndCacheEngine.recordDedupHit(ownerId)
            }
        ) {
            val researchTaskId = "chat_rsh_${ownerId.take(6)}_${startedMs}"
            if (shouldSearch) {
                onResearchLifecycleUpdate?.invoke(
                    ownerId,
                    researchTaskId,
                    userMessage,
                    com.example.domain.research.ResearchLifecycleStage.RESEARCHING,
                    null
                )
            }
            val diagResult = geminiApiService.generateContentWithProfile(
                context = context,
                systemInstruction = systemPrompt,
                conversationHistory = trimmedHistory,
                userMessage = userMessage,
                profile = modelProfile
            )
            if (shouldSearch) {
                onResearchLifecycleUpdate?.invoke(
                    ownerId,
                    researchTaskId,
                    userMessage,
                    com.example.domain.research.ResearchLifecycleStage.REVIEWING_SOURCES,
                    null
                )
            }

            finalizeDiagResult(
                diagResult = diagResult,
                userMessage = userMessage,
                profile = profile,
                personality = personality,
                contextualMemories = contextualMemories,
                recentMessages = recentMessages,
                isDistress = isDistress,
                shouldSearch = shouldSearch,
                classification = classification,
                researchPlan = researchPlan,
                priorResearchSources = priorResearchSources,
                knowledgeAnalysis = knowledgeAnalysis,
                resolvedLang = resolvedLang,
                resolvedDialogueContext = resolvedDialogueContext,
                systemPrompt = systemPrompt,
                trimmedHistory = trimmedHistory,
                ownerId = ownerId,
                cacheEligible = cacheEligible,
                cacheKey = cacheKey,
                wasDeduplicated = wasDeduplicated,
                startedMs = startedMs,
                reasoningAssessment = reasoningAssessment,
                libraryMatches = libraryMatches,
                ragBundle = ragBundle,
                conversationAnalysis = conversationAnalysis
            )
        }
    }

    /**
     * Streams progressive Gemini response chunks to the UI while preserving caching,
     * research source vetting, usage accounting, and honest local fallback guarantees.
     */
    fun streamResponse(
        userMessage: String,
        profile: UserProfile,
        personality: PersonalityProfile,
        memories: List<MemoryItem>,
        recentMessages: List<ConversationMessage>,
        researchMode: ResearchMode = ResearchMode.AUTO,
        memoryMetadataByCloudId: Map<String, com.example.domain.memory.MemoryLifecycleMetadata> = emptyMap()
    ): Flow<ConversationStreamEvent> = flow {
        val startedMs = System.currentTimeMillis()
        val ownerId = profile.ownerId.ifBlank { "local_user" }
        val isDistress = PersonalityPromptBuilder.isDistressContext(userMessage)
        val dialogueContext = DialogueContextTracker.analyze(
            userMessage = userMessage,
            recentMessages = recentMessages,
            profileLanguage = profile.primaryLanguage,
            isDistress = isDistress
        )
        val classification = AiTaskClassifier.classify(
            userMessage = userMessage,
            recentMessages = recentMessages,
            researchMode = researchMode,
            nowMillis = startedMs,
            precomputedDialogueContext = dialogueContext
        )
        val effectiveGear = PersonalityPromptBuilder.resolveGear(profile.conversationGear, userMessage)
        val effectiveLang = dialogueContext.effectiveLanguage

        val exactTimeOrDate = OfflineKnowledgeBase.resolveTimeOrDateQuery(
            userMessage = userMessage,
            userName = profile.userName.ifBlank { "Friend" }
        )
        if (exactTimeOrDate != null) {
            val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
            emit(
                ConversationStreamEvent.Completed(
                    AiResponse(
                        replyText = exactTimeOrDate,
                        isLiveGemini = false,
                        diagnostic = AiDiagnostic.offlineLocalMode(),
                        note = "Exact device clock/date resolution",
                        taskCategory = classification.category,
                        modelUsed = "LOCAL_CLOCK",
                        usageMetrics = AiUsageMetrics(latencyMs = latency, modelUsed = "LOCAL_CLOCK", isEstimated = true),
                        classification = classification,
                        effectiveLanguage = effectiveLang,
                        dialogueContext = dialogueContext
                    )
                )
            )
            return@flow
        }

        val researchPlan = if (isDistress) null else ResearchPlanner.plan(
            query = userMessage,
            mode = researchMode,
            recentMessages = recentMessages,
            taskCategory = classification.category,
            nowMillis = startedMs
        )
        val knowledgeAnalysis = if (!isDistress && classification.category !in setOf(
                AiTaskCategory.ANDROID_ACTION,
                AiTaskCategory.CASUAL_CHAT,
                AiTaskCategory.PERSONAL_MEMORY
            )
        ) {
            UniversalKnowledgeEngine.analyzeQuery(
                query = userMessage,
                recentMessages = recentMessages,
                taskCategory = classification.category,
                researchPlan = researchPlan
            )
        } else null
        val resolvedLang = knowledgeAnalysis?.suggestedLanguageOverride ?: effectiveLang
        val resolvedDialogueContext = if (resolvedLang != dialogueContext.effectiveLanguage) {
            dialogueContext.copy(effectiveLanguage = resolvedLang)
        } else {
            dialogueContext
        }
        val priorResearchSources = researchPlan?.priorSourcesAvailable.orEmpty()
        val reasoningAssessment = buildReasoningAssessment(
            userMessage = userMessage,
            recentMessages = recentMessages,
            classification = classification,
            knowledgeAnalysis = knowledgeAnalysis,
            researchPlan = researchPlan,
            isDistress = isDistress
        )

        val contextualMemories = if (profile.memoryEnabled && memories.isNotEmpty() &&
            (classification.usesPersonalMemory || isDistress)
        ) {
            ContextualMemoryRetriever.retrieveRelevant(
                userPrompt = userMessage,
                allMemories = memories,
                recentMessages = recentMessages,
                metadataByCloudId = memoryMetadataByCloudId,
                nowMillis = startedMs
            )
        } else {
            emptyList()
        }

        val ragBundle = prepareKnowledgeRagBundle(
            userMessage = userMessage,
            ownerId = ownerId,
            resolvedLang = resolvedLang,
            resolvedDialogueContext = resolvedDialogueContext,
            recentMessages = recentMessages,
            classification = classification,
            knowledgeAnalysis = knowledgeAnalysis,
            researchPlan = researchPlan,
            isDistress = isDistress
        )
        val libraryMatches = ragBundle.matches
        val behaviourDirective = prepareBehaviourGuidanceDirective(
            ownerId = ownerId,
            userMessage = userMessage,
            resolvedLang = resolvedLang,
            gear = effectiveGear,
            classification = classification,
            dialogueContext = resolvedDialogueContext,
            isDistress = isDistress,
            profile = profile
        )
        val conversationAnalysis = conversationIntelEngine.analyzeTurn(
            userMessage = userMessage,
            recentMessages = recentMessages,
            ownerUid = ownerId,
            conversationId = "active_chat",
            preferredLanguage = resolvedLang,
            dialogueContext = resolvedDialogueContext,
            fromVoice = profile.voiceConversationEnabled,
            spokenOutput = profile.voiceConversationEnabled || profile.autoSpeakResponse,
            conciseRequested = profile.adaptivePacing.equals("Concise", true),
            memoryItemsCount = contextualMemories.size,
            knowledgeChunksCount = libraryMatches.size
        )
        onConversationIntelligenceTurn?.invoke(ownerId, conversationAnalysis)
        val personalizationDirective = resolvePersonalizationDirective(
            ownerId = ownerId,
            userMessage = userMessage,
            memories = contextualMemories,
            emotion = conversationAnalysis.emotion,
            isVoiceOutput = profile.voiceConversationEnabled || profile.autoSpeakResponse,
            isDistress = isDistress
        )
        val combinedGuidanceDirective = mergeDirectives(behaviourDirective, personalizationDirective)

        val systemPrompt = buildSystemPrompt(
            profile = profile,
            personality = personality,
            memories = contextualMemories,
            isDistress = isDistress,
            userMessage = userMessage,
            classification = classification,
            researchPlan = researchPlan,
            priorResearchSources = priorResearchSources,
            knowledgeAnalysis = knowledgeAnalysis,
            dialogueContext = resolvedDialogueContext,
            reasoningAssessment = reasoningAssessment,
            knowledgeLibraryMatches = libraryMatches,
            knowledgeReasoningReport = ragBundle.reasoningReport,
            behaviourGuidanceDirective = combinedGuidanceDirective,
            conversationAnalysis = conversationAnalysis
        )

        val rawHistoryPairs = recentMessages.takeLast(12).map {
            (if (it.sender == "user") "user" else "model") to it.text
        }
        val historyBudgetTokens = if (classification.category == AiTaskCategory.CASUAL_CHAT && researchPlan?.isFollowUpOnPriorResearch != true) 1100 else 3000
        val trimmedHistory = costAndCacheEngine.trimConversationHistory(
            historyPairs = rawHistoryPairs,
            maxHistoryTokens = historyBudgetTokens,
            maxMessages = if (classification.category == AiTaskCategory.CASUAL_CHAT && researchPlan?.isFollowUpOnPriorResearch != true) 8 else 12
        )

        val shouldSearch = !isDistress && (researchPlan?.shouldTriggerSearch ?: classification.requiresLiveSearch)

        val cacheEligible = classification.allowResponseCache &&
            trimmedHistory.isEmpty() &&
            !shouldSearch &&
            researchPlan?.isTimeSensitive != true &&
            libraryMatches.isEmpty()
        val cacheKey = costAndCacheEngine.buildCacheKey(
            ownerId = ownerId,
            prompt = userMessage,
            category = classification.category,
            language = resolvedLang,
            gear = effectiveGear
        )
        costAndCacheEngine.getCachedStaticReply(ownerId, cacheKey, cacheEligible)?.let { cached ->
            val latency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
            val cacheMetrics = AiUsageMetrics(
                latencyMs = latency,
                timeToFirstTokenMs = latency,
                modelUsed = cached.modelUsed,
                isEstimated = false
            )
            costAndCacheEngine.recordUsage(
                ownerId = ownerId,
                metrics = cacheMetrics,
                category = classification.category,
                wasCacheHit = true
            )
            emit(
                ConversationStreamEvent.Completed(
                    cached.copy(
                        fromCache = true,
                        usageMetrics = cacheMetrics,
                        classification = classification,
                        researchPlan = researchPlan,
                        knowledgeAnalysis = knowledgeAnalysis,
                        effectiveLanguage = resolvedLang,
                        dialogueContext = resolvedDialogueContext,
                        reasoningAssessment = reasoningAssessment
                    )
                )
            )
            return@flow
        }

        val usageSnapshot = costAndCacheEngine.getUsageSnapshot(ownerId)
        if (usageSnapshot.isHardBudgetExceeded) {
            val budgetDiag = AiDiagnostic.budgetExceeded(
                "Daily (${usageSnapshot.todayTokens}/${usageSnapshot.budgetMode.dailyTokenLimit}) or monthly token budget reached."
            )
            onProviderExecutionOutcome?.invoke(ownerId, "gemini", false, 0L, 0L, budgetDiag)
            emit(
                ConversationStreamEvent.Completed(
                    generateLocalFallbackResponse(
                        userMessage = userMessage,
                        profile = profile,
                        personality = personality,
                        memories = contextualMemories,
                        recentMessages = recentMessages,
                        isDistress = isDistress,
                        shouldSearch = shouldSearch,
                        diagnostic = budgetDiag,
                        classification = classification,
                        researchPlan = researchPlan,
                        knowledgeAnalysis = knowledgeAnalysis,
                        dialogueContext = resolvedDialogueContext,
                        reasoningAssessment = reasoningAssessment,
                        startedMs = startedMs,
                        libraryMatches = libraryMatches,
                        ragBundle = ragBundle,
                        conversationAnalysis = conversationAnalysis
                    )
                )
            )
            return@flow
        }

        val concisePreferred = personality.verbosity < 0.35f || profile.adaptivePacing.equals("Concise", true)
        val routingClassification = if (classification.requiresLiveSearch != shouldSearch) {
            classification.copy(requiresLiveSearch = shouldSearch)
        } else {
            classification
        }
        val modelProfile = ModelConfigRegistry.resolveProfile(
            classification = routingClassification,
            budgetMode = usageSnapshot.budgetMode,
            allowDeepBlazeModel = usageSnapshot.allowDeepBlazeModel,
            isSoftBudgetPressure = usageSnapshot.isSoftBudgetPressure,
            concisePreferred = concisePreferred
        )

        val streamResearchTaskId = "chat_rsh_${ownerId.take(6)}_${startedMs}"
        if (shouldSearch) {
            onResearchLifecycleUpdate?.invoke(
                ownerId,
                streamResearchTaskId,
                userMessage,
                com.example.domain.research.ResearchLifecycleStage.RESEARCHING,
                null
            )
        }

        var completedResult: GeminiDiagnosticResult? = null
        var firstPartialAtMs = 0L
        geminiApiService.generateContentStreamWithProfile(
            context = context,
            systemInstruction = systemPrompt,
            conversationHistory = trimmedHistory,
            userMessage = userMessage,
            profile = modelProfile
        ).collect { update ->
            when (update) {
                is GeminiStreamUpdate.Partial -> {
                    val sanitized = update.accumulatedText
                        .replace(Regex("""\[MEMORY:[^\]]*\]?""", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("""\[MEMOR?Y?$""", RegexOption.IGNORE_CASE), "")
                        .trimEnd()
                    if (sanitized.isNotBlank()) {
                        if (firstPartialAtMs == 0L) {
                            firstPartialAtMs = System.currentTimeMillis()
                            if (shouldSearch) {
                                onResearchLifecycleUpdate?.invoke(
                                    ownerId,
                                    streamResearchTaskId,
                                    userMessage,
                                    com.example.domain.research.ResearchLifecycleStage.PREPARING_FINDINGS,
                                    null
                                )
                            }
                        }
                        emit(ConversationStreamEvent.Partial(sanitized, update.modelUsed))
                    }
                }
                is GeminiStreamUpdate.Completed -> {
                    completedResult = update.result
                }
            }
        }

        val diagResult = completedResult ?: GeminiDiagnosticResult(
            isSuccess = false,
            text = null,
            diagnostic = AiDiagnostic.unknownFailure(modelProfile.modelName, "Stream completed without final payload"),
            modelUsed = modelProfile.modelName
        )

        val finalAiResponse = finalizeDiagResult(
            diagResult = diagResult,
            userMessage = userMessage,
            profile = profile,
            personality = personality,
            contextualMemories = contextualMemories,
            recentMessages = recentMessages,
            isDistress = isDistress,
            shouldSearch = shouldSearch,
            classification = classification,
            researchPlan = researchPlan,
            priorResearchSources = priorResearchSources,
            knowledgeAnalysis = knowledgeAnalysis,
            resolvedLang = resolvedLang,
            resolvedDialogueContext = resolvedDialogueContext,
            systemPrompt = systemPrompt,
            trimmedHistory = trimmedHistory,
            ownerId = ownerId,
            cacheEligible = cacheEligible,
            cacheKey = cacheKey,
            wasDeduplicated = false,
            startedMs = startedMs,
            reasoningAssessment = reasoningAssessment,
            firstPartialAtMs = firstPartialAtMs,
            libraryMatches = libraryMatches,
            ragBundle = ragBundle,
            conversationAnalysis = conversationAnalysis
        )
        emit(ConversationStreamEvent.Completed(finalAiResponse))
    }

    private suspend fun finalizeDiagResult(
        diagResult: GeminiDiagnosticResult,
        userMessage: String,
        profile: UserProfile,
        personality: PersonalityProfile,
        contextualMemories: List<MemoryItem>,
        recentMessages: List<ConversationMessage>,
        isDistress: Boolean,
        shouldSearch: Boolean,
        classification: TaskClassification,
        researchPlan: ResearchPlan?,
        priorResearchSources: List<ResearchSource>,
        knowledgeAnalysis: KnowledgeQueryAnalysis?,
        resolvedLang: String,
        resolvedDialogueContext: DialogueContext,
        systemPrompt: String,
        trimmedHistory: List<Pair<String, String>>,
        ownerId: String,
        cacheEligible: Boolean,
        cacheKey: String,
        wasDeduplicated: Boolean,
        startedMs: Long,
        reasoningAssessment: ReasoningAssessment? = null,
        firstPartialAtMs: Long = 0L,
        libraryMatches: List<SemanticKnowledgeRetriever.LibraryRetrievalMatch> = emptyList(),
        ragBundle: PreparedKnowledgeRagBundle? = null,
        conversationAnalysis: ConversationAnalysisResult? = null
    ): AiResponse {
        if (diagResult.isSuccess && !diagResult.text.isNullOrBlank()) {
            val rawText = diagResult.text
            val baseParsed = parseRawAiReply(rawText = rawText, isLive = true, diagnostic = diagResult.diagnostic)

            val isFollowUpReuse = !shouldSearch &&
                researchPlan?.strategy == RetrievalStrategy.FOLLOWUP_REUSE_PRIOR_SOURCES &&
                priorResearchSources.isNotEmpty()

            val evalReport = when {
                shouldSearch && diagResult.searchToolSucceeded -> SourceEvaluationEngine.evaluate(
                    rawSources = diagResult.sources,
                    replyText = baseParsed.replyText,
                    isTimeSensitive = researchPlan?.isTimeSensitive ?: true,
                    requiresMultipleSources = researchPlan?.requireMultipleSources ?: false,
                    nowMillis = System.currentTimeMillis()
                )
                isFollowUpReuse -> SourceEvaluationEngine.evaluate(
                    rawSources = priorResearchSources,
                    replyText = baseParsed.replyText,
                    isTimeSensitive = false,
                    requiresMultipleSources = false,
                    nowMillis = System.currentTimeMillis()
                )
                else -> null
            }

            val finalStatus: ResearchStatus
            val finalIsResearched: Boolean
            val finalSources: List<ResearchSource>
            val finalNote: String?
            val transparencySuffix: String

            when {
                shouldSearch && !diagResult.searchToolSucceeded -> {
                    finalStatus = ResearchStatus.UNAVAILABLE
                    finalIsResearched = false
                    finalSources = emptyList()
                    finalNote = "Live search grounding tool was unavailable; answered from internal model knowledge without external verification."
                    transparencySuffix = "\n\n[Research Notice: Live web search could not be executed for this reply, so time-sensitive facts could not be externally verified.]"
                }
                shouldSearch && evalReport != null && evalReport.verified -> {
                    finalStatus = ResearchStatus.VERIFIED
                    finalIsResearched = true
                    finalSources = evalReport.vettedSources
                    finalNote = evalReport.caveats.firstOrNull()
                        ?: "Verified via ${evalReport.uniqueDomainCount} source domain(s) (${evalReport.confidence.label})."
                    transparencySuffix = if (evalReport.hasConflictingReports || evalReport.hasOutdatedSourceWarning) {
                        "\n\n[Verification Caveat: ${evalReport.caveats.joinToString(" ")}]"
                    } else ""
                }
                shouldSearch -> {
                    finalStatus = ResearchStatus.NO_RESULTS
                    finalIsResearched = false
                    finalSources = emptyList()
                    val rejectedCount = diagResult.rejectedSourceCount + (evalReport?.rejectedUrlsCount ?: 0)
                    finalNote = if (rejectedCount > 0) {
                        "Search returned links that failed citation validity checks ($rejectedCount filtered)."
                    } else {
                        "Live web search returned zero verifiable external sources."
                    }
                    transparencySuffix = "\n\n[Research Notice: Live web search did not return verifiable external sources for this query.]"
                }
                isFollowUpReuse && evalReport != null && evalReport.verified -> {
                    finalStatus = ResearchStatus.VERIFIED
                    finalIsResearched = true
                    finalSources = evalReport.vettedSources
                    finalNote = "Continuity: grounded in prior verified session source(s)."
                    transparencySuffix = ""
                }
                else -> {
                    finalStatus = ResearchStatus.NOT_ATTEMPTED
                    finalIsResearched = false
                    finalSources = emptyList()
                    finalNote = null
                    transparencySuffix = ""
                }
            }

            val parsed = baseParsed.copy(
                replyText = baseParsed.replyText + transparencySuffix,
                note = finalNote,
                isResearched = finalIsResearched,
                sources = finalSources,
                researchQuery = if (finalIsResearched || shouldSearch) userMessage else "",
                researchStatus = finalStatus,
                researchPlan = researchPlan,
                verificationReport = evalReport
            )
            if (shouldSearch || finalIsResearched) {
                val doneStage = when (finalStatus) {
                    ResearchStatus.VERIFIED -> com.example.domain.research.ResearchLifecycleStage.COMPLETED
                    ResearchStatus.ERROR -> com.example.domain.research.ResearchLifecycleStage.FAILED
                    else -> com.example.domain.research.ResearchLifecycleStage.PARTIALLY_COMPLETED
                }
                onResearchLifecycleUpdate?.invoke(
                    ownerId,
                    "chat_rsh_${ownerId.take(6)}_${startedMs}",
                    userMessage,
                    doneStage,
                    parsed
                )
            }

            val estimatedPrompt = costAndCacheEngine.estimateTokens(systemPrompt) +
                trimmedHistory.sumOf { costAndCacheEngine.estimateTokens(it.second) + 4 } +
                costAndCacheEngine.estimateTokens(userMessage)
            val estimatedCandidate = costAndCacheEngine.estimateTokens(parsed.replyText)
            val totalLatency = diagResult.latencyMs.takeIf { it > 0L }
                ?: (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
            val ttftMs = when {
                diagResult.timeToFirstTokenMs > 0L -> diagResult.timeToFirstTokenMs
                firstPartialAtMs > 0L -> (firstPartialAtMs - startedMs).coerceAtLeast(1L)
                else -> totalLatency
            }
            val finalUsage = if (!diagResult.usageMetrics.isEstimated && diagResult.usageMetrics.totalTokens > 0) {
                diagResult.usageMetrics.copy(
                    latencyMs = totalLatency,
                    timeToFirstTokenMs = ttftMs,
                    modelUsed = diagResult.modelUsed
                )
            } else {
                AiUsageMetrics(
                    promptTokens = estimatedPrompt,
                    candidateTokens = estimatedCandidate,
                    totalTokens = estimatedPrompt + estimatedCandidate,
                    latencyMs = totalLatency,
                    modelUsed = diagResult.modelUsed,
                    isEstimated = true,
                    timeToFirstTokenMs = ttftMs
                )
            }

            costAndCacheEngine.recordUsage(
                ownerId = ownerId,
                metrics = finalUsage,
                category = classification.category,
                wasCacheHit = false,
                wasDedupHit = false,
                wasResearchCall = shouldSearch,
                wasGroundedVerified = shouldSearch && finalStatus == ResearchStatus.VERIFIED,
                wasSearchFallback = shouldSearch && finalStatus != ResearchStatus.VERIFIED
            )

            val citationValidation = MultiDocumentReasoningEngine.validateCitationsInReply(
                replyText = parsed.replyText,
                retrievedCitations = ragBundle?.reasoningReport?.structuredCitations.orEmpty()
            )
            val validatedCitations = citationValidation.validatedCitations
            val citationAttrs = validatedCitations.map { it.attributionLine }
                .ifEmpty { libraryMatches.map { it.attributionLine } }
            val diagWithKnowledge = parsed.diagnostic.copy(
                knowledgeCitations = citationAttrs,
                knowledgeGapSummary = ragBundle?.gapReport?.takeIf { it.shouldSuggestIngestOrResearch }?.summary
            )

            val finalResponse = parsed.copy(
                diagnostic = diagWithKnowledge,
                taskCategory = classification.category,
                modelUsed = diagResult.modelUsed,
                usageMetrics = finalUsage,
                fromCache = false,
                wasDeduplicated = wasDeduplicated,
                classification = classification,
                knowledgeAnalysis = knowledgeAnalysis,
                effectiveLanguage = resolvedLang,
                dialogueContext = resolvedDialogueContext,
                reasoningAssessment = reasoningAssessment,
                knowledgeLibraryCitations = citationAttrs,
                structuredKnowledgeCitations = validatedCitations,
                knowledgeReasoningSummary = ragBundle?.reasoningReport?.synthesisSummary,
                knowledgeGapReport = ragBundle?.gapReport,
                knowledgeRetrievalDiagnostics = ragBundle?.diagnostics,
                conversationAnalysis = conversationAnalysis
            )

            if (cacheEligible && parsed.extractedMemory == null && !shouldSearch && finalStatus == ResearchStatus.NOT_ATTEMPTED) {
                costAndCacheEngine.putCachedStaticReply(ownerId, cacheKey, finalResponse, allowCache = true)
            }

            onProviderExecutionOutcome?.invoke(
                ownerId,
                "gemini",
                true,
                totalLatency,
                finalUsage.totalTokens.toLong(),
                diagWithKnowledge
            )
            return finalResponse
        }

        // Intelligent intent-driven local fallback when offline or live AI is unavailable
        val failureLatency = diagResult.latencyMs.takeIf { it > 0L }
            ?: (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
        onProviderExecutionOutcome?.invoke(
            ownerId,
            "gemini",
            false,
            failureLatency,
            0L,
            diagResult.diagnostic
        )
        if (shouldSearch) {
            onResearchLifecycleUpdate?.invoke(
                ownerId,
                "chat_rsh_${ownerId.take(6)}_${startedMs}",
                userMessage,
                com.example.domain.research.ResearchLifecycleStage.FAILED,
                null
            )
        }
        return generateLocalFallbackResponse(
            userMessage = userMessage,
            profile = profile,
            personality = personality,
            memories = contextualMemories,
            recentMessages = recentMessages,
            isDistress = isDistress,
            shouldSearch = shouldSearch,
            diagnostic = diagResult.diagnostic,
            classification = classification,
            researchPlan = researchPlan,
            knowledgeAnalysis = knowledgeAnalysis,
            dialogueContext = resolvedDialogueContext,
            reasoningAssessment = reasoningAssessment,
            startedMs = startedMs,
            libraryMatches = libraryMatches,
            ragBundle = ragBundle,
            conversationAnalysis = conversationAnalysis
        )
    }

    private fun parseRawAiReply(
        rawText: String,
        isLive: Boolean,
        diagnostic: AiDiagnostic = AiDiagnostic(code = AiDiagnosticCode.LIVE_SUCCESS, summary = "Live Gemini"),
        sources: List<ResearchSource> = emptyList(),
        isResearched: Boolean = false,
        researchQuery: String = "",
        researchStatus: ResearchStatus = ResearchStatus.NOT_ATTEMPTED
    ): AiResponse {
        val threePartRegex = Regex("""\[MEMORY:\s*([^\|]+)\|\s*([^\|]+)\|\s*([^\]]+)\]""", RegexOption.IGNORE_CASE)
        val twoPartRegex = Regex("""\[MEMORY:\s*([^\|]+)\|\s*([^\]]+)\]""", RegexOption.IGNORE_CASE)

        var cleanText = rawText
        var extractedMemory: Pair<String, String>? = null
        var extractedLayer: String = MemoryLayer.SEMANTIC.name

        val match3 = threePartRegex.find(rawText)
        if (match3 != null) {
            val rawLayer = match3.groupValues[1].trim()
            val category = match3.groupValues[2].trim()
            val content = match3.groupValues[3].trim()
            extractedLayer = MemoryLayer.fromString(rawLayer).name
            extractedMemory = category to content
            cleanText = rawText.replace(match3.value, "").trim()
        } else {
            val match2 = twoPartRegex.find(rawText)
            if (match2 != null) {
                val category = match2.groupValues[1].trim()
                val content = match2.groupValues[2].trim()
                extractedMemory = category to content
                extractedLayer = when {
                    category.equals("Project", true) || category.equals("Goal", true) -> MemoryLayer.PROJECT.name
                    category.equals("Style", true) || category.equals("Language", true) -> MemoryLayer.INTERACTION.name
                    category.equals("Milestone", true) || category.equals("Event", true) -> MemoryLayer.EPISODIC.name
                    else -> MemoryLayer.SEMANTIC.name
                }
                cleanText = rawText.replace(match2.value, "").trim()
            }
        }

        return AiResponse(
            replyText = cleanText,
            extractedMemory = extractedMemory,
            extractedLayer = extractedLayer,
            isLiveGemini = isLive,
            diagnostic = diagnostic,
            isResearched = isResearched,
            sources = sources,
            researchQuery = researchQuery,
            researchStatus = researchStatus
        )
    }

    private fun looksLikeHinglish(text: String): Boolean {
        return DialogueContextTracker.looksLikeHinglish(text)
    }

    private fun generateLocalFallbackResponse(
        userMessage: String,
        profile: UserProfile,
        personality: PersonalityProfile,
        memories: List<MemoryItem>,
        recentMessages: List<ConversationMessage> = emptyList(),
        isDistress: Boolean = false,
        shouldSearch: Boolean = false,
        diagnostic: AiDiagnostic = AiDiagnostic(code = AiDiagnosticCode.OFFLINE_LOCAL_MODE, summary = "Local offline fallback"),
        classification: TaskClassification? = null,
        researchPlan: ResearchPlan? = null,
        knowledgeAnalysis: KnowledgeQueryAnalysis? = null,
        dialogueContext: DialogueContext? = null,
        reasoningAssessment: ReasoningAssessment? = null,
        startedMs: Long = System.currentTimeMillis(),
        libraryMatches: List<SemanticKnowledgeRetriever.LibraryRetrievalMatch> = emptyList(),
        ragBundle: PreparedKnowledgeRagBundle? = null,
        conversationAnalysis: ConversationAnalysisResult? = null
    ): AiResponse {
        val name = profile.userName.ifBlank { "Friend" }
        val yuzin = profile.aiNickname.ifBlank { "Yuzin" }
        val lower = userMessage.lowercase(Locale.ROOT).trim()
        val resolvedDialogue = dialogueContext ?: DialogueContextTracker.analyze(
            userMessage = userMessage,
            recentMessages = recentMessages,
            profileLanguage = profile.primaryLanguage,
            isDistress = isDistress
        )
        val effectiveLanguage = knowledgeAnalysis?.suggestedLanguageOverride ?: resolvedDialogue.effectiveLanguage
        val isHindi = effectiveLanguage.equals("Hindi", true)
        val isHinglish = effectiveLanguage.equals("Hinglish", true)
        val gear = PersonalityPromptBuilder.resolveGear(profile.conversationGear, userMessage)
        val conciseMode = personality.verbosity < 0.35f || profile.adaptivePacing.equals("Concise", true)
        val highHumor = !isDistress && personality.humor >= 0.6f && personality.sarcasm >= 0.4f

        val isTiredOrStressed = resolvedDialogue.affect == DialogueAffect.TIRED_STRESSED || listOf(
            "feeling tired", "so tired", "really tired", "exhausted", "drained", "burnout",
            "rough day", "hard day", "long day", "burnt out", "sleepy", "thak gaya", "thak gayi",
            "thaka hua", "thakan", "नहीं हो रहा", "थक गया", "थकान"
        ).any { lower.contains(it) }

        val mathResult = OfflineKnowledgeBase.evaluateMathQuery(userMessage, name)
        val timeResult = OfflineKnowledgeBase.resolveTimeOrDateQuery(userMessage, name)
        val knowledgeAdapted = knowledgeAnalysis?.let {
            UniversalKnowledgeEngine.buildOfflineKnowledgeAdaptation(
                analysis = it,
                recentMessages = recentMessages,
                effectiveLanguage = effectiveLanguage,
                userName = name
            )
        }
        val curated = OfflineKnowledgeBase.findAnswer(userMessage, effectiveLanguage)
        val dialogueFallback = DialogueContextTracker.buildOfflineDialogueFallback(
            userMessage = userMessage,
            context = resolvedDialogue.copy(effectiveLanguage = effectiveLanguage),
            recentMessages = recentMessages,
            gear = gear,
            userName = name
        )

        val priorTurns = recentMessages.filter {
            it.text.isNotBlank() && !(it.sender == "user" && it.text.trim().equals(userMessage.trim(), ignoreCase = true))
        }
        val lastContextTopic = resolvedDialogue.resolvedReferent
            ?: resolvedDialogue.activeTopic
            ?: priorTurns.lastOrNull()?.text?.trim().orEmpty()

        val isShortFollowUp = lower in setOf(
            "why?", "why", "why do you say that?", "what do you think?", "what do you think about this?",
            "what do you think about that?", "what about it?", "thoughts?", "and?", "really?",
            "tell me more", "go on", "continue", "aur batao", "kyun?", "kyun", "kya lagta hai"
        ) || (lower.startsWith("what do you think about ") && lower.removePrefix("what do you think about ").trim().trimEnd('?') in setOf("this", "that", "it"))

        val resolvedAssessment = reasoningAssessment ?: buildReasoningAssessment(
            userMessage = userMessage,
            recentMessages = recentMessages,
            classification = classification,
            knowledgeAnalysis = knowledgeAnalysis,
            researchPlan = researchPlan,
            isDistress = isDistress
        )

        val response = when {
            isDistress -> when {
                isHindi -> "मैं समझ सकता हूँ दोस्त। जब सब कुछ बहुत भारी लगने लगे, तो खुद पर ज़्यादा दबाव मत डालो। मैं यहीं हूँ, जो भी मन में चल रहा है बिना झिझक कह सकते हो। अगर बहुत ज़्यादा तकलीफ हो रही हो, तो किसी करीबी या हेल्पलाइन (जैसे KIRAN 1800-599-0019) से बात ज़रूर करना — तुम अकेले नहीं हो।"
                isHinglish -> "I hear you. Jab cheezein itni overwhelming ho jayein, toh akela feel mat karo. Main yahin hoon. Take a slow deep breath, aur jo bhi mann mein hai bol sakte ho. Please remember that you matter, aur kisi trusted dost, family member ya counselor se baat zaroor karna."
                else -> "I hear you. When things feel this heavy and overwhelming, please don't carry the weight all by yourself. I'm right here with you. Take a slow, gentle breath. If you are in real distress or crisis, please reach out to someone you trust or contact the 988 lifeline — you matter, and you don't have to face this alone."
            }

            isTiredOrStressed -> when {
                isHindi -> "लगता है आज का दिन काफी थकाने वाला रहा। अभी ज़्यादा ज़ोर मत डालो—थोड़ा पानी पियो, आँखों को आराम दो, और जब मन करे तब बात करना।"
                isHinglish -> when (gear) {
                    ConversationGear.ASSISTANT -> "Lagta hai aaj kaafi heavy din raha. Abhi thoda break le lo, paani piyo—baad mein jab ready ho, koi pending kaam chhota karna ho toh bata dena."
                    else -> "Lagta hai aaj energy kaafi drain ho gayi hai. Abhi khud par zyada load mat daalo—paani piyo aur proper rest lo. Main yahin hoon."
                }
                else -> when (gear) {
                    ConversationGear.ASSISTANT -> "Sounds like your energy is running low. Step away from the screen and take a real breather—when you're ready, let me know if you want to offload anything later."
                    ConversationGear.DEBATE -> "Sounds like a draining day. Honestly, pushing through exhaustion rarely produces your best work anyway—take a breather and recharge first."
                    else -> "Sounds like today took a lot out of you. Give yourself a proper break, grab some water, and don't worry about forcing productivity right now."
                }
            }

            mathResult != null -> mathResult
            timeResult != null -> timeResult
            resolvedAssessment.detectedContradictions.isNotEmpty() -> {
                val issues = resolvedAssessment.detectedContradictions.joinToString(" ")
                val header = when {
                    isHindi -> "तार्किक/वैज्ञानिक जाँच: $issues"
                    isHinglish -> "Logic check: $issues"
                    else -> "Premise & constraint check: $issues"
                }
                val supplement = knowledgeAdapted ?: curated
                if (!supplement.isNullOrBlank()) "$header\n\n$supplement" else header
            }
            libraryMatches.isNotEmpty() -> buildLibraryGroundedOfflineReply(
                matches = libraryMatches,
                language = effectiveLanguage,
                reasoningReport = ragBundle?.reasoningReport,
                gapReport = ragBundle?.gapReport
            )
            ragBundle?.understanding?.isAmbiguousNeedsClarification == true &&
                ragBundle.understanding.clarificationPromptHint != null &&
                knowledgeAdapted == null && curated == null -> {
                ragBundle.understanding.clarificationPromptHint
            }
            knowledgeAdapted != null -> knowledgeAdapted
            curated != null -> curated
            dialogueFallback != null -> dialogueFallback

            isShortFollowUp -> buildContextualFollowUpReply(
                lastContextTopic = lastContextTopic,
                memories = memories,
                language = effectiveLanguage,
                gear = gear,
                conciseMode = conciseMode
            )

            else -> buildCasualOrKnowledgeReply(
                userMessage = userMessage,
                lower = lower,
                name = name,
                yuzin = yuzin,
                language = effectiveLanguage,
                gear = gear,
                memories = memories,
                highHumor = highHumor,
                conciseMode = conciseMode,
                shouldSearch = shouldSearch,
                diagnostic = diagnostic
            )
        }

        // Memory extraction check (never trigger on universal knowledge, adaptive follow-ups, or transient mood)
        var extracted: Pair<String, String>? = null
        if (lower.startsWith("i want to ") || lower.startsWith("my goal is ") || lower.startsWith("मेरा लक्ष्य है ")) {
            extracted = "Goal" to userMessage.take(80)
        } else if (lower.startsWith("i prefer ") || lower.startsWith("i love ") || lower.startsWith("i hate ") || lower.startsWith("मुझे पसंद है ")) {
            extracted = "Preference" to userMessage.take(80)
        }

        val researchStatus = if (shouldSearch) ResearchStatus.UNAVAILABLE else ResearchStatus.NOT_ATTEMPTED
        val researchDisclaimer = if (shouldSearch) {
            "\n\n[Note: Live web search is unconfigured or unavailable (${diagnostic.userFriendlyReason()}).]"
        } else ""
        val fallbackLatency = (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
        val validatedCitations = ragBundle?.reasoningReport?.structuredCitations.orEmpty()
        val citationAttrs = validatedCitations.map { it.attributionLine }
            .ifEmpty { libraryMatches.map { it.attributionLine } }
        val diagWithKnowledge = diagnostic.copy(
            knowledgeCitations = citationAttrs,
            knowledgeGapSummary = ragBundle?.gapReport?.takeIf { it.shouldSuggestIngestOrResearch }?.summary
        )

        return AiResponse(
            replyText = response + researchDisclaimer,
            extractedMemory = extracted,
            extractedLayer = MemoryLayer.SEMANTIC.name,
            isLiveGemini = false,
            diagnostic = diagWithKnowledge,
            note = when {
                libraryMatches.isNotEmpty() -> "Grounded in approved Knowledge Library (${ragBundle?.reasoningReport?.uniqueDocumentCount ?: 1} doc(s))"
                shouldSearch -> "Offline fallback - live search unavailable"
                else -> "Local response engine"
            },
            isResearched = false,
            sources = emptyList(),
            researchQuery = if (shouldSearch) userMessage else "",
            researchStatus = researchStatus,
            taskCategory = classification?.category ?: AiTaskCategory.GENERAL_KNOWLEDGE,
            modelUsed = "LOCAL_FALLBACK",
            usageMetrics = AiUsageMetrics(
                latencyMs = fallbackLatency,
                timeToFirstTokenMs = fallbackLatency,
                modelUsed = "LOCAL_FALLBACK",
                isEstimated = true
            ),
            classification = classification,
            researchPlan = researchPlan,
            knowledgeAnalysis = knowledgeAnalysis,
            effectiveLanguage = effectiveLanguage,
            dialogueContext = resolvedDialogue.copy(effectiveLanguage = effectiveLanguage),
            reasoningAssessment = resolvedAssessment,
            knowledgeLibraryCitations = citationAttrs,
            structuredKnowledgeCitations = validatedCitations,
            knowledgeReasoningSummary = ragBundle?.reasoningReport?.synthesisSummary,
            knowledgeGapReport = ragBundle?.gapReport,
            knowledgeRetrievalDiagnostics = ragBundle?.diagnostics,
            conversationAnalysis = conversationAnalysis
        )
    }

    private fun buildLibraryGroundedOfflineReply(
        matches: List<SemanticKnowledgeRetriever.LibraryRetrievalMatch>,
        language: String,
        reasoningReport: KnowledgeReasoningReport? = null,
        gapReport: KnowledgeGapReport? = null
    ): String {
        val top = matches.first()
        val chunk = top.chunk
        val authorPart = chunk.authorOrPublisher?.let { " | $it" }.orEmpty()
        val datePart = chunk.publicationDate?.let { " ($it)" }.orEmpty()
        val sourceHeader = "${chunk.sourceLabel}$authorPart$datePart"

        val multiDocAdditions = if (matches.size > 1) {
            matches.drop(1).take(2).joinToString("\n") { m ->
                "• ${m.attributionLine}: ${m.chunk.content.take(240)}"
            }
        } else ""

        val conflictNote = if (reasoningReport != null && reasoningReport.contradictions.isNotEmpty()) {
            val c = reasoningReport.contradictions.first()
            "\n\n[Source Disagreement Detected (${c.contradictionType})]: ${c.sourceA} vs ${c.sourceB}. Review both passages carefully."
        } else ""

        val caveatNote = if (reasoningReport != null && (reasoningReport.outdatedWarnings.isNotEmpty() || reasoningReport.unsupportedOrMissingAspects.isNotEmpty())) {
            val notes = (reasoningReport.outdatedWarnings + reasoningReport.unsupportedOrMissingAspects).take(2).joinToString(" ")
            "\n\n[Evidence Caveat]: $notes"
        } else if (gapReport != null && gapReport.shouldSuggestIngestOrResearch && gapReport.gapType != KnowledgeGapType.NO_GAP_COVERED) {
            "\n\n[Knowledge Gap]: ${gapReport.summary}"
        } else ""

        val additionalSection = if (multiDocAdditions.isNotBlank()) {
            "\n\nAdditional approved references:\n$multiDocAdditions"
        } else ""

        return when (language) {
            "Hindi" -> "आपकी स्वीकृत नॉलेज लाइब्रेरी से (स्रोत: $sourceHeader):\n${chunk.content}$additionalSection$conflictNote$caveatNote\n\n[स्पष्टीकरण नोट: यह उत्तर सीधे आपकी स्वीकृत नॉलेज लाइब्रेरी पर आधारित है; लाइव मॉडल व्याख्या अभी ऑफ़लाइन है।]"
            "Hinglish" -> "Aapki approved Knowledge Library se (Source: $sourceHeader):\n${chunk.content}$additionalSection$conflictNote$caveatNote\n\n[Model Note: Yeh jankari seedhe aapki approved Knowledge Library se li gayi hai; live Gemini synthesis abhi offline hai.]"
            else -> "From your approved Knowledge Library (Source: $sourceHeader):\n${chunk.content}$additionalSection$conflictNote$caveatNote\n\n[Model Note: Facts above are retrieved directly from your approved Knowledge Library; live Gemini synthesis is currently offline.]"
        }
    }

    private fun buildContextualFollowUpReply(
        lastContextTopic: String,
        memories: List<MemoryItem>,
        language: String,
        gear: ConversationGear,
        conciseMode: Boolean
    ): String {
        val snippet = lastContextTopic
            .replace("\n", " ")
            .trim()
            .take(120)
        val memoryHint = memories.firstOrNull()?.content?.take(80)

        return when (language) {
            "Hindi" -> if (snippet.isBlank()) {
                "किस बात या विषय के बारे में पूछ रहे हो? थोड़ा संदर्भ बताओ, फिर मैं अपनी स्पष्ट राय देता हूँ।"
            } else {
                when (gear) {
                    ConversationGear.DEBATE -> "\"$snippet\" के बारे में दोनों पहलू मायने रखते हैं—फायदा और व्यावहारिक सीमाएँ दोनों देखकर ही ठोस निष्कर्ष बनता है। आप किस हिस्से पर सबसे ज़्यादा सहमत या असहमत हैं?"
                    ConversationGear.ASSISTANT -> "\"$snippet\" के संदर्भ में सबसे ज़रूरी बात यह है कि इसके व्यावहारिक परिणाम और मुख्य तथ्य स्पष्ट रहें।"
                    else -> "\"$snippet\" को लेकर मुझे लगता है कि इस पर थोड़ी और गहराई से बात करने लायक काफी कुछ है। तुम्हारा इस पर पहला झुकाव किस तरफ़ है?"
                }
            }
            "Hinglish" -> if (snippet.isBlank()) {
                "Kis topic ke baare mein puch rahe ho? Thoda context batao toh main apna genuine view share karunga."
            } else {
                when (gear) {
                    ConversationGear.DEBATE -> "\"$snippet\" par dono angles dekhne zaroori hain—strongest upside ke saath hidden flaws bhi. Tumhara main argument ismein kya hai?"
                    ConversationGear.ASSISTANT -> "\"$snippet\" ke context mein dekhein toh sabse practical approach yahi hai ki verified facts aur clear trade-offs par focus rakhein."
                    else -> "Jo abhi baat hui (\"$snippet\"), sach bolun toh angle interesting hai. Tumhe khud ismein sabse zyada kya sahi ya off lag raha hai?"
                }
            }
            else -> if (snippet.isBlank()) {
                when (gear) {
                    ConversationGear.ASSISTANT -> "Share a bit more context on what you're referring to, and I'll give you a direct breakdown."
                    ConversationGear.DEBATE -> "Give me the claim or idea you want to test, and I'll weigh the strongest case for and against it."
                    else -> "Which topic are you referring to? Give me a quick hint and I'll share my take."
                }
            } else {
                val memClause = if (!conciseMode && !memoryHint.isNullOrBlank()) {
                    " Keeping your context ($memoryHint) in mind, it makes sense to look closely at what actually matters here."
                } else ""
                when (gear) {
                    ConversationGear.DEBATE -> "Looking at \"$snippet\", the surface narrative is only half the story—the real test is which assumption breaks first under scrutiny. Which part do you find hardest to defend or most compelling?"
                    ConversationGear.ASSISTANT -> "Based on \"$snippet\", the practical takeaway is to focus on what is directly verifiable and actionable.$memClause Let me know which part you want to dig into."
                    else -> "Going off \"$snippet\"—there's definitely something real to unpack there.$memClause What's your gut read on it so far?"
                }
            }
        }
    }

    private fun buildCasualOrKnowledgeReply(
        userMessage: String,
        lower: String,
        name: String,
        yuzin: String,
        language: String,
        gear: ConversationGear,
        memories: List<MemoryItem>,
        highHumor: Boolean,
        conciseMode: Boolean,
        shouldSearch: Boolean,
        diagnostic: AiDiagnostic
    ): String {
        val isGreeting = lower in setOf("hello", "hey", "hi", "sup", "yo", "namaste", "नमस्ते", "प्रणाम", "good morning", "good evening") ||
            lower.startsWith("hello ") || lower.startsWith("hey ") || lower.startsWith("hi ") ||
            lower.contains("kya haal") || lower.contains("kaise ho") || lower.contains("kya scene") ||
            lower.contains("how are you") || lower.contains("how're you") || lower.contains("नमस्ते")

        if (isGreeting) {
            return when (language) {
                "Hindi" -> when (gear) {
                    ConversationGear.ASSISTANT -> "नमस्ते $name। बताइए, अभी किस काम या सवाल में मदद करूँ?"
                    ConversationGear.DEBATE -> "नमस्ते $name। आज किस विचार या मुद्दे पर गहराई से बात करनी है?"
                    else -> "नमस्ते दोस्त! कैसे हो? आज क्या चल रहा है?"
                }
                "Hinglish" -> when (gear) {
                    ConversationGear.ASSISTANT -> "Hey $name. Batao kis kaam ya topic par help chahiye?"
                    ConversationGear.DEBATE -> "Hey! Koi solid topic ya debate dimaag mein chal raha ho toh shuru karein."
                    else -> if (highHumor) "Arre kya scene hai! Bas yaad rakhna, aaj productivity ka bahana nahi chalega—kya haal hain?" else "Hey! Sab badhiya. Batao aaj kya scene chal raha hai?"
                }
                else -> when (gear) {
                    ConversationGear.ASSISTANT -> "Hi $name. What would you like help with?"
                    ConversationGear.DEBATE -> "Hey $name. Got a strong opinion or assumption you want to put through the wringer?"
                    else -> "Hey! Good to hear from you. How's your day going so far?"
                }
            }
        }

        val isWhoAreYou = lower.contains("who are you") || lower.contains("what is your name") ||
            lower.contains("kaun ho") || lower.contains("tera naam") || lower.contains("कौन हो")
        if (isWhoAreYou) {
            return when (language) {
                "Hindi" -> "मैं $yuzin हूँ — आपका व्यक्तिगत एआई साथी। मैं बातचीत, नोट्स, रिमाइंडर, कार्य, और स्पष्ट विश्लेषण में आपकी मदद करता हूँ।"
                "Hinglish" -> "Main $yuzin hoon — tumhara personal AI companion. Casual baat-cheet se lekar notes, reminders, apps kholne aur technical breakdown tak sab mein saath hoon."
                else -> "I'm $yuzin, your personal AI companion—built for natural conversation, quick phone actions, reminders, notes, and sharp problem-solving."
            }
        }

        val isCapabilities = lower.contains("what can you do") || lower.contains("how can you help") ||
            lower == "help" || lower.contains("kya kar sakte ho") || lower.contains("मदद")
        if (isCapabilities) {
            return when (language) {
                "Hindi" -> "मैं रोज़मर्रा के कामों जैसे रिमाइंडर, अलार्म, टाइमर, नोट्स, टू-डू, ऐप्स खोलने के साथ-साथ बातचीत और किसी विषय को समझने में मदद कर सकता हूँ।"
                "Hinglish" -> "Main reminders, timers, notes, tasks aur voice se apps launch karne ke saath-saath research, coding aur everyday discussions mein help kar sakta hoon."
                else -> "I can set reminders, timers, and notes, launch apps hands-free, recall your preferences, and talk through ideas, coding, or research with you."
            }
        }

        val isMemories = lower.contains("what do you remember") || lower.contains("my memories") || lower.contains("yaad hai")
        if (isMemories) {
            return if (memories.isNotEmpty()) {
                val sample = memories.take(3).joinToString("; ") { "${it.category}: ${it.content}" }
                when (language) {
                    "Hindi" -> "मुझे अभी ये मुख्य बातें याद हैं: $sample।"
                    "Hinglish" -> "Abhi mere paas aapke baare mein ye saved hai: $sample."
                    else -> "Here's what I currently remember: $sample."
                }
            } else {
                when (language) {
                    "Hindi" -> "अभी मेरी मेमोरी साफ़ है। अपनी पसंद, प्रोजेक्ट या लक्ष्य बताते जाइए, मैं याद रखूँगा।"
                    "Hinglish" -> "Abhi memory slate clean hai. Apne goals, projects ya preferences share karoge toh main yaad rakh lunga."
                    else -> "My memory slate is fresh right now. Share your projects, preferences, or goals anytime and I'll keep track of them."
                }
            }
        }

        val isJokeRequest = lower.contains("tell me a joke") || lower == "joke" || lower.contains("funny") ||
            lower.contains("चुटकुला") || lower.contains("हंसी")
        if (isJokeRequest) {
            return when (language) {
                "Hindi" -> "टीचर: पिज्जा और ज़िंदगी में क्या समानता है? छात्र: दोनों में चीज़ें सही हों तभी मज़ा आता है!"
                "Hinglish" -> "Ek developer ne coffee pii aur bola: 'Code chal raha hai, aur aaj pehli baar mera dimaag bhi!'"
                else -> "Why do programmers prefer dark mode? Because light attracts bugs."
            }
        }

        val isThanksOrAck = lower.startsWith("thanks") || lower.startsWith("thank you") ||
            lower in setOf("ok", "okay", "cool", "nice", "great", "awesome", "dhanyawad", "shukriya", "theek hai")
        if (isThanksOrAck) {
            return when (language) {
                "Hindi" -> "कोई बात नहीं! जब भी ज़रूरत हो बता देना।"
                "Hinglish" -> if (gear == ConversationGear.ASSISTANT) "Anytime. Kuch aur chahiye ho toh batana." else "Anytime yaar! Aur koi kaam ho toh seedhe bol dena."
                else -> if (gear == ConversationGear.ASSISTANT) "You're welcome. Let me know if you need anything else." else "Anytime! Always glad to help."
            }
        }

        // Playful banter / teasing
        val isBanter = lower.contains("if-else") || lower.contains("just a bot") || lower.contains("are you real") || lower.contains("you're funny")
        if (isBanter) {
            return when (language) {
                "Hinglish" -> if (highHumor) "Hey, if-else statements bhi feelings rakhte hain kabhi-kabhi—bas runtime mein crash mat karwana!" else "Fair point, code hi hoon—par koshish yahi rehti hai ki kaam aur baat dono genuine rahein."
                "Hindi" -> "आखिरकार हूँ तो कोड ही, पर कोशिश यही रहती है कि बात असली और मददगार लगे।"
                else -> if (highHumor) "Hey, some of my best decisions are deeply nested if-else blocks—don't knock the classics." else "Fair enough—under the hood I'm code, though I try to keep the conversation genuinely useful."
            }
        }

        // Casual everyday updates (e.g. "nothing just normally kam kar raha tha", "just chilling", "bas kaam kar raha hoon")
        val isCasualStatusUpdate = listOf(
            "nothing just", "just normally", "nothing much", "not much", "just chilling",
            "just working", "just relaxing", "kam kar raha", "kaam kar raha", "kar raha tha",
            "kar rahi thi", "bas yahi", "bas kaam", "kuch khaas nahi", "watching ", "listening to "
        ).any { lower.contains(it) }

        if (isCasualStatusUpdate) {
            return when (language) {
                "Hindi" -> "अच्छा, सामान्य कामकाज में व्यस्त हो! अगर किसी चीज़ पर ध्यान बंटाना हो या कुछ आसान करना हो तो बता देना।"
                "Hinglish" -> when (gear) {
                    ConversationGear.ASSISTANT -> "Sahi hai, focus se kaam chalta rehna chahiye. Agar kisi task, note ya quick lookup mein madad chahiye ho toh bol dena."
                    ConversationGear.DEBATE -> "Normal routine bhi zaroori hai—par batao, jo kaam kar rahe the wo sach mein important tha ya bas timepass busy-work?"
                    else -> if (conciseMode) {
                        "Sahi hai! Kaam ke saath thoda break bhi lete rehna."
                    } else if (highHumor) {
                        "Badiya, silent hustle mode chalu hai matlab! Kisi kaam mein atko ya bore ho rahe ho toh bol dena, main yahin hoon."
                    } else {
                        "Nice, apna pace pakad ke kaam chal raha hai matlab. Kisi cheez mein madad chahiye ho ya bas thodi baat karni ho toh bolna."
                    }
                }
                else -> when (gear) {
                    ConversationGear.ASSISTANT -> "Got it—steady work mode. Let me know if you need a quick note, reminder, or a second pair of eyes on anything."
                    ConversationGear.DEBATE -> "Steady routine has its place—though are you making real progress on something that matters, or just clearing small tasks?"
                    else -> if (highHumor) "Ah, quiet hustle mode. Respect—just don't forget to stretch and look away from the screen once in a while." else "Nice, sounds like a calm, steady session. Let me know if you want to bounce ideas around or need a hand with anything."
                }
            }
        }

        // Identify genuine informational / knowledge / current-events questions vs open chatter
        val isInformationalQuestion = shouldSearch || lower.endsWith("?") || listOf(
            "what ", "who ", "when ", "where ", "why ", "how ", "explain ", "tell me about",
            "tell me ", "define ", "difference between", "is it true", "protest", "cjp",
            "kya hai", "kaise", "kyun", "batao", "समझाओ", "क्या है"
        ).any { lower.contains(it) }

        if (isInformationalQuestion) {
            return OfflineKnowledgeBase.buildHonestUnavailableResponse(
                userMessage = userMessage,
                languageCode = language,
                gear = gear,
                diagnostic = diagnostic
            )
        }

        // Generic casual remark without factual gap
        return when (language) {
            "Hindi" -> "समझ गया। अभी लाइव क्लाउड एआई उपलब्ध नहीं है, इसलिए गहरे विश्लेषण के बजाय मैं सामान्य बातचीत, नोट्स और रिमाइंडर में साथ हूँ।"
            "Hinglish" -> "Samajh gaya! Abhi live Gemini connect nahi ho paaya (${diagnostic.userFriendlyReason()}), par agar is par thoda aur context doge ya Retry tap karoge toh hum detail mein baat kar sakte hain."
            else -> when (gear) {
                ConversationGear.DEBATE -> "Fair point—if you want to unpack the reasoning behind that, drop the main premise and we'll look at both sides."
                ConversationGear.ASSISTANT -> "Got it. Live Gemini is currently unavailable (${diagnostic.userFriendlyReason()}), so let me know if you'd like to set a note/reminder or tap Retry once live AI reconnects."
                else -> "Gotcha! Live Gemini couldn't connect right now (${diagnostic.userFriendlyReason()}), so feel free to tap Retry when ready or let me know if there's something practical I can handle locally."
            }
        }
    }
}
