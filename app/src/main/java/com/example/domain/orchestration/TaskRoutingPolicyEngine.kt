package com.example.domain.orchestration

import com.example.domain.ai.ModelConfigRegistry

data class TaskRoutingPolicyRequest(
    val taskType: AiTaskRouteType = AiTaskRouteType.FAST_CONVERSATION,
    val requiredCapabilities: Set<ModelCapability> = emptySet(),
    val estimatedInputTokens: Int = 512,
    val preferLowLatency: Boolean = false,
    val allowPaidTiers: Boolean = false,
    val budgetRemainingRatio: Float = 1.0f,
    val preferredProviderId: String? = null,
    val activeProductionProviderId: String = "gemini",
    val allowAutomaticSwitching: Boolean = false,
    val modelSuggestedProviderId: String? = null
)

data class RoutingCandidateEvaluation(
    val providerId: String,
    val modelId: String,
    val deploymentRole: ProviderDeploymentRole,
    val runtimeState: ProviderRuntimeState,
    val eligible: Boolean,
    val score: Float,
    val reason: String
)

data class TaskRoutingDecision(
    val selectedProviderId: String,
    val selectedModelId: String,
    val recommendedProviderId: String?,
    val recommendedModelId: String?,
    val activeProductionProviderId: String,
    val isRecommendationOnly: Boolean,
    val autoSwitchBlockedByPolicy: Boolean,
    val modelOverrideBlocked: Boolean,
    val explanation: String,
    val candidates: List<RoutingCandidateEvaluation>,
    val rejectionReasons: Map<String, String>
)

/**
 * Deterministic Phase 36 task-based routing foundation on Android.
 * Evaluates task suitability, model capabilities, provider availability, context window fit,
 * budget pressure, and Phase 36 policy locks.
 * Active production chat remains strictly locked to Gemini via Firebase AI Logic.
 */
class TaskRoutingPolicyEngine(
    private val providerRegistry: UnifiedProviderRegistry
) {

    fun evaluate(
        request: TaskRoutingPolicyRequest,
        providerStatuses: List<UnifiedProviderStatus> = providerRegistry.inspectAllStatuses()
    ): TaskRoutingDecision {
        val statusByProvider = providerStatuses.associateBy { it.providerId }
        val required = request.requiredCapabilities.ifEmpty { defaultCapabilitiesFor(request.taskType) }
        val candidates = mutableListOf<RoutingCandidateEvaluation>()
        val rejections = linkedMapOf<String, String>()

        for (profile in providerRegistry.modelCapabilityRegistry.listModels()) {
            val status = statusByProvider[profile.providerId]
            val state = status?.runtimeState ?: ProviderRuntimeState.NOT_CONFIGURED

            val rejection = checkEligibility(
                profile = profile,
                state = state,
                requiredCaps = required,
                request = request
            )
            val eligible = rejection == null
            val score = if (eligible) computeSuitability(profile, request) else 0f
            if (rejection != null) {
                rejections["${profile.providerId}:${profile.modelId}"] = rejection
            }
            candidates.add(
                RoutingCandidateEvaluation(
                    providerId = profile.providerId,
                    modelId = profile.modelId,
                    deploymentRole = profile.deploymentRole,
                    runtimeState = state,
                    eligible = eligible,
                    score = score,
                    reason = rejection ?: "Meets task requirements and policy checks."
                )
            )
        }

        val eligible = candidates.filter { it.eligible }
        val bestOverall = eligible.maxByOrNull { it.score }
        val bestProduction = eligible
            .filter { it.providerId == request.activeProductionProviderId }
            .maxByOrNull { it.score }

        val modelOverrideBlocked = !request.modelSuggestedProviderId.isNullOrBlank() &&
            !request.modelSuggestedProviderId.equals(request.activeProductionProviderId, ignoreCase = true)

        val autoSwitchBlocked = !request.allowAutomaticSwitching &&
            bestOverall != null &&
            bestOverall.providerId != request.activeProductionProviderId

        // Production lock: never auto-switch away from activeProductionProviderId ("gemini")
        val selectedProvider = request.activeProductionProviderId
        val selectedModel = bestProduction?.modelId ?: ModelConfigRegistry.MODEL_BALANCED_FLASH

        val explanation = buildString {
            append("Task '${request.taskType.label}' evaluated deterministically. ")
            append("Active production route locked to '$selectedProvider:$selectedModel' (Firebase AI Logic). ")
            if (bestOverall != null && bestOverall.providerId != selectedProvider) {
                append("Advisory note: '${bestOverall.providerId}:${bestOverall.modelId}' scored ${"%.2f".format(bestOverall.score)}, ")
                append("but automatic switching is disabled.")
            }
            if (modelOverrideBlocked) {
                append(" Model-suggested provider '${request.modelSuggestedProviderId}' was rejected by security policy.")
            }
        }.trim()

        return TaskRoutingDecision(
            selectedProviderId = selectedProvider,
            selectedModelId = selectedModel,
            recommendedProviderId = bestOverall?.providerId ?: selectedProvider,
            recommendedModelId = bestOverall?.modelId ?: selectedModel,
            activeProductionProviderId = request.activeProductionProviderId,
            isRecommendationOnly = !request.allowAutomaticSwitching,
            autoSwitchBlockedByPolicy = autoSwitchBlocked,
            modelOverrideBlocked = modelOverrideBlocked,
            explanation = explanation,
            candidates = candidates,
            rejectionReasons = rejections
        )
    }

    private fun checkEligibility(
        profile: ModelCapabilityProfile,
        state: ProviderRuntimeState,
        requiredCaps: Set<ModelCapability>,
        request: TaskRoutingPolicyRequest
    ): String? {
        if (!profile.isLiveImplemented) {
            return "Provider '${profile.providerId}' is a future unimplemented slot."
        }
        if (state in setOf(
                ProviderRuntimeState.NOT_CONFIGURED,
                ProviderRuntimeState.UNSUPPORTED,
                ProviderRuntimeState.AUTHENTICATION_FAILED,
                ProviderRuntimeState.RATE_LIMITED,
                ProviderRuntimeState.TEMPORARILY_UNAVAILABLE
            )
        ) {
            return "Provider '${profile.providerId}' runtime state is ${state.label}."
        }
        if (profile.requiresPaidTier && !request.allowPaidTiers) {
            return "Model '${profile.modelId}' requires paid Firebase Blaze opt-in."
        }
        if (!request.preferredProviderId.isNullOrBlank() &&
            !profile.providerId.equals(request.preferredProviderId.trim(), ignoreCase = true)
        ) {
            return "Filtered by requested provider '${request.preferredProviderId}'."
        }
        val missingCaps = requiredCaps - profile.verifiedCapabilities
        if (missingCaps.isNotEmpty()) {
            return "Missing verified capability: ${missingCaps.joinToString { it.label }}."
        }
        if (profile.contextWindowTokens != null &&
            request.estimatedInputTokens > (profile.contextWindowTokens * 0.9).toInt()
        ) {
            return "Estimated tokens (${request.estimatedInputTokens}) exceed 90% context threshold."
        }
        if (request.budgetRemainingRatio <= 0f) {
            return "Configured daily/monthly usage budget is exhausted."
        }
        return null
    }

    private fun computeSuitability(profile: ModelCapabilityProfile, request: TaskRoutingPolicyRequest): Float {
        var score = profile.taskSuitability[request.taskType] ?: 0.75f
        if (request.preferLowLatency && profile.modelId in setOf(
                ModelConfigRegistry.MODEL_FAST_LITE,
                "llama-3.1-8b-instant"
            )
        ) {
            score += 0.10f
        }
        if (request.budgetRemainingRatio < 0.2f && profile.modelId in setOf(
                ModelConfigRegistry.MODEL_FAST_LITE,
                "llama-3.1-8b-instant"
            )
        ) {
            score += 0.12f
        }
        if (profile.deploymentRole == ProviderDeploymentRole.PRODUCTION) {
            score += 0.02f
        }
        return score.coerceIn(0f, 1f)
    }

    companion object {
        fun defaultCapabilitiesFor(taskType: AiTaskRouteType): Set<ModelCapability> = when (taskType) {
            AiTaskRouteType.FAST_CONVERSATION -> setOf(ModelCapability.GENERAL_CONVERSATION)
            AiTaskRouteType.COMPLEX_REASONING -> setOf(ModelCapability.COMPLEX_REASONING)
            AiTaskRouteType.CODING -> setOf(ModelCapability.CODING)
            AiTaskRouteType.RESEARCH_SYNTHESIS -> setOf(ModelCapability.RESEARCH_ASSISTANCE)
            AiTaskRouteType.STRUCTURED_PLANNING -> setOf(ModelCapability.STRUCTURED_OUTPUT, ModelCapability.TOOL_PLANNING)
            AiTaskRouteType.KNOWLEDGE_MEMORY -> setOf(ModelCapability.GENERAL_CONVERSATION, ModelCapability.LONG_CONTEXT)
            AiTaskRouteType.FALLBACK -> setOf(ModelCapability.GENERAL_CONVERSATION)
        }
    }
}
