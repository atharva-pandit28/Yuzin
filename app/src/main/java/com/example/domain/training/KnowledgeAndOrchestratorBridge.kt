package com.example.domain.training

import com.example.domain.ai.AiTaskCategory
import com.example.domain.ai.AiTaskClassifier
import com.example.domain.ai.ModelConfigRegistry
import com.example.domain.ai.TaskClassification
import com.example.domain.knowledge.KnowledgeDomain
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import java.util.Locale

/**
 * Phase 25 Knowledge Ingestion, RAG & Knowledge Graph Bridge.
 * Integrates directly with existing [SemanticKnowledgeRetriever] and [KnowledgeDomain]
 * without duplicating Phase 23 knowledge retrieval pipelines.
 */
data class KnowledgeCorpusManifest(
    val datasetId: String,
    val datasetVersion: String,
    val targetKnowledgeDomain: KnowledgeDomain,
    val collectionNamespace: String,
    val chunkSizeTokens: Int = 512,
    val chunkOverlapTokens: Int = 64,
    val provenanceLabel: String,
    val license: String,
    val deduplicationOverlapRatio: Float,
    val readyForVectorIndexing: Boolean
)

object KnowledgeLabBridge : EvaluationRunner {

    fun mapToKnowledgeDomain(rawDomain: String): KnowledgeDomain {
        val clean = rawDomain.trim().lowercase(Locale.ROOT)
        return KnowledgeDomain.entries.firstOrNull { domain ->
            domain.name.lowercase(Locale.ROOT) == clean ||
                domain.title.lowercase(Locale.ROOT).contains(clean) ||
                clean.contains(domain.title.lowercase(Locale.ROOT).substringBefore(' '))
        } ?: KnowledgeDomain.SCIENCE_PHYSICS
    }

    fun getAvailableKnowledgeDomains(): List<KnowledgeDomain> = KnowledgeDomain.entries

    fun getBaselineIndexedCorpusCount(): Int = SemanticKnowledgeRetriever.getIndexedEntriesCount()

    /**
     * Checks semantic overlap against existing offline curated knowledge to prevent
     * duplicating Phase 20/23 topics during Phase 25 corpus ingestion.
     */
    fun estimateDeduplicationOverlap(sampleTerms: List<String>, preferredDomain: KnowledgeDomain? = null): Float {
        if (sampleTerms.isEmpty()) return 0f
        var hitCount = 0
        for (term in sampleTerms.take(12)) {
            if (term.isBlank()) continue
            val matches = SemanticKnowledgeRetriever.searchRanked(
                query = term,
                languageCode = "English",
                limit = 1,
                preferredDomain = preferredDomain
            )
            if (matches.isNotEmpty()) hitCount++
        }
        return hitCount.toFloat() / sampleTerms.take(12).size.coerceAtLeast(1).toFloat()
    }

    fun buildPhase25CorpusManifest(
        dataset: DatasetRecord,
        sampleTerms: List<String> = emptyList()
    ): KnowledgeCorpusManifest {
        val domain = mapToKnowledgeDomain(dataset.domain)
        val overlap = estimateDeduplicationOverlap(
            sampleTerms = sampleTerms.ifEmpty { listOf(dataset.subject, dataset.name) },
            preferredDomain = domain
        )
        return KnowledgeCorpusManifest(
            datasetId = dataset.id,
            datasetVersion = dataset.version,
            targetKnowledgeDomain = domain,
            collectionNamespace = "yuzin_rag_${domain.name.lowercase(Locale.ROOT)}",
            provenanceLabel = "${dataset.source} (${dataset.provenance})",
            license = dataset.license,
            deduplicationOverlapRatio = overlap,
            readyForVectorIndexing = dataset.lifecycleStatus == DatasetLifecycleStatus.APPROVED &&
                (dataset.ingestionPreparation?.piiScanPassed ?: true)
        )
    }

    /**
     * Genuine local retrieval benchmark using [SemanticKnowledgeRetriever] on real prompts.
     * Never invents metrics; measures actual hit ratio and latency on device.
     */
    override suspend fun runRetrievalEvaluation(
        querySamples: List<Pair<String, String>>,
        languageCode: String
    ): ModelEvaluationSummary {
        val samples = querySamples.ifEmpty {
            listOf(
                "Explain Rayleigh scattering why the sky is blue" to "rayleigh",
                "What is Bayesian inference?" to "bayes",
                "Explain zero trust cybersecurity architecture" to "trust",
                "How do mRNA vaccines generate immunity?" to "mrna",
                "Explain basic structure doctrine constitutional law" to "structure"
            )
        }
        val startedNs = System.nanoTime()
        var top3Hits = 0
        for ((query, expectedStem) in samples) {
            val ranked = SemanticKnowledgeRetriever.searchRanked(query, languageCode = languageCode, limit = 3)
            val hit = ranked.any { match ->
                match.entry.id.contains(expectedStem, ignoreCase = true) ||
                    match.answerText.contains(expectedStem, ignoreCase = true) ||
                    match.matchedTerms.any { it.contains(expectedStem, ignoreCase = true) }
            }
            if (hit) top3Hits++
        }
        val elapsedMs = ((System.nanoTime() - startedNs) / 1_000_000L).coerceAtLeast(1L)
        val precisionAt3 = top3Hits.toDouble() / samples.size.toDouble()
        return ModelEvaluationSummary(
            evalId = "eval_local_rag_${System.currentTimeMillis()}",
            modelId = "yuzin_semantic_retriever",
            modelVersion = "phase23_index_${getBaselineIndexedCorpusCount()}",
            benchmarkName = "Local Semantic Retrieval Probe (${samples.size} queries)",
            retrievalPrecisionAt3 = precisionAt3,
            latencyP50Ms = elapsedMs / samples.size.coerceAtLeast(1),
            evaluatedAt = System.currentTimeMillis(),
            notes = "Measured locally on ${getBaselineIndexedCorpusCount()} indexed knowledge entries (no cloud GPU used).",
            isRealRun = true
        )
    }

    suspend fun runPhase26HybridEvaluation(
        ownerId: String
    ): com.example.domain.knowledge.rag.RagEvaluationReport {
        return com.example.domain.knowledge.rag.RagEvaluationEngine.evaluateOwnerLibraryOrDiagnosticSuite(
            ownerId = ownerId
        )
    }
}

/**
 * Phase 26 Adaptive Model Orchestrator & Future LLM Infrastructure Interfaces.
 * Integrates [AiTaskClassifier] and [ModelConfigRegistry] cleanly without building a fake router
 * or bundling large weights into the APK.
 */
enum class ProviderAvailability {
    AVAILABLE_VERIFIED,
    CONFIGURED_UNVERIFIED,
    NOT_CONFIGURED,
    UNAVAILABLE
}

data class ModelCapabilityDescriptor(
    val modelId: String,
    val providerName: String,
    val isLocalOnDevice: Boolean,
    val contextWindow: Int,
    val estimatedCostPer1MTokensUsd: Double,
    val expectedLatencyMs: Long,
    val supportedCategories: Set<AiTaskCategory>,
    val availability: ProviderAvailability
)

data class ConversationContextEnvelope(
    val sessionId: String,
    val taskClassification: TaskClassification,
    val targetDomain: KnowledgeDomain,
    val language: String,
    val maxResponseTokens: Int
)

data class RoutingPlanDecision(
    val primaryModelId: String,
    val fallbackChain: List<String>,
    val reason: String,
    val usesRegisteredOpenWeightEndpoint: Boolean
)

interface FutureTokenizerExperimentContract {
    fun countTokensEstimate(text: String): Int
}

interface FutureQuantizationContract {
    val supportedSchemes: List<String>
}

interface CloudOrLocalInferenceAdapter {
    val descriptor: ModelCapabilityDescriptor
    fun isReady(): Boolean
}

object AdaptiveModelOrchestrator {

    fun catalogAvailableDescriptors(
        registeredModels: List<RegisteredModelRecord>,
        firebaseConfigured: Boolean
    ): List<ModelCapabilityDescriptor> {
        val firebaseGemini = listOf(
            ModelCapabilityDescriptor(
                modelId = ModelConfigRegistry.MODEL_BALANCED_FLASH,
                providerName = "Firebase AI Logic",
                isLocalOnDevice = false,
                contextWindow = 1_000_000,
                estimatedCostPer1MTokensUsd = 0.0,
                expectedLatencyMs = 950L,
                supportedCategories = AiTaskCategory.entries.toSet(),
                availability = if (firebaseConfigured) ProviderAvailability.CONFIGURED_UNVERIFIED else ProviderAvailability.NOT_CONFIGURED
            ),
            ModelCapabilityDescriptor(
                modelId = ModelConfigRegistry.MODEL_FAST_LITE,
                providerName = "Firebase AI Logic",
                isLocalOnDevice = false,
                contextWindow = 1_000_000,
                estimatedCostPer1MTokensUsd = 0.0,
                expectedLatencyMs = 550L,
                supportedCategories = setOf(AiTaskCategory.CASUAL_CHAT, AiTaskCategory.GENERAL_KNOWLEDGE, AiTaskCategory.CURRENT_INFO),
                availability = if (firebaseConfigured) ProviderAvailability.CONFIGURED_UNVERIFIED else ProviderAvailability.NOT_CONFIGURED
            )
        )

        val openWeightDescriptors = registeredModels.map { model ->
            val avail = when {
                model.lifecycleStatus == ModelLifecycleStatus.DEPLOYED && model.deploymentEndpointRef.startsWith("https://") ->
                    ProviderAvailability.CONFIGURED_UNVERIFIED
                model.lifecycleStatus == ModelLifecycleStatus.READY -> ProviderAvailability.NOT_CONFIGURED
                else -> ProviderAvailability.UNAVAILABLE
            }
            ModelCapabilityDescriptor(
                modelId = "${model.modelId}@${model.version}",
                providerName = model.provider,
                isLocalOnDevice = false, // Never bundle large weights in APK
                contextWindow = model.contextWindow,
                estimatedCostPer1MTokensUsd = 0.25,
                expectedLatencyMs = 1400L,
                supportedCategories = setOf(AiTaskCategory.GENERAL_KNOWLEDGE, AiTaskCategory.COMPLEX_REASONING, AiTaskCategory.PROGRAMMING_CODE),
                availability = avail
            )
        }
        return firebaseGemini + openWeightDescriptors
    }

    fun planRouteForPrompt(
        prompt: String,
        registeredModels: List<RegisteredModelRecord>,
        firebaseConfigured: Boolean
    ): RoutingPlanDecision {
        val classification = AiTaskClassifier.classify(prompt)
        val deployedOpenWeight = registeredModels.firstOrNull {
            it.lifecycleStatus == ModelLifecycleStatus.DEPLOYED && it.deploymentEndpointRef.startsWith("https://")
        }
        val geminiPrimary = ModelConfigRegistry.resolveProfile(classification).modelName
        return if (deployedOpenWeight != null && !classification.requiresLiveSearch) {
            RoutingPlanDecision(
                primaryModelId = "${deployedOpenWeight.modelId}@${deployedOpenWeight.version}",
                fallbackChain = listOf(geminiPrimary, ModelConfigRegistry.MODEL_FAST_LITE),
                reason = "Deployed open-weight endpoint available for ${classification.category.displayName} with Firebase Gemini fallback.",
                usesRegisteredOpenWeightEndpoint = true
            )
        } else {
            RoutingPlanDecision(
                primaryModelId = geminiPrimary,
                fallbackChain = listOf(ModelConfigRegistry.MODEL_FAST_LITE),
                reason = if (firebaseConfigured) {
                    "Routed via ModelConfigRegistry (${classification.category.displayName}); no deployed open-weight worker endpoint active."
                } else {
                    "Routed to offline/local fallback plan (Firebase unconfigured and no open-weight endpoint deployed)."
                },
                usesRegisteredOpenWeightEndpoint = false
            )
        }
    }
}
