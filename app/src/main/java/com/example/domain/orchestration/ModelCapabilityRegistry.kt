package com.example.domain.orchestration

import com.example.domain.ai.ModelConfigRegistry

data class ModelCapabilityProfile(
    val providerId: String,
    val modelId: String,
    val displayName: String,
    val deploymentRole: ProviderDeploymentRole,
    val contextWindowTokens: Int?,
    val maxOutputTokens: Int?,
    val supportsStreaming: Boolean,
    val supportsStructuredOutput: Boolean,
    val supportsToolCalling: Boolean,
    val verifiedCapabilities: Set<ModelCapability>,
    val unknownCapabilities: Set<ModelCapability> = emptySet(),
    val taskSuitability: Map<AiTaskRouteType, Float> = emptyMap(),
    val requiresPaidTier: Boolean = false,
    val isLiveImplemented: Boolean = true,
    val pricingNote: String = "Unverified / Firebase tier-managed"
)

class ModelCapabilityRegistry {

    private val profiles: List<ModelCapabilityProfile> = listOf(
        ModelCapabilityProfile(
            providerId = "gemini",
            modelId = ModelConfigRegistry.MODEL_BALANCED_FLASH,
            displayName = "Gemini 3.8 Flash",
            deploymentRole = ProviderDeploymentRole.PRODUCTION,
            contextWindowTokens = 1_000_000,
            maxOutputTokens = 8_192,
            supportsStreaming = true,
            supportsStructuredOutput = true,
            supportsToolCalling = true,
            verifiedCapabilities = setOf(
                ModelCapability.GENERAL_CONVERSATION,
                ModelCapability.COMPLEX_REASONING,
                ModelCapability.CODING,
                ModelCapability.STRUCTURED_OUTPUT,
                ModelCapability.TOOL_PLANNING,
                ModelCapability.STREAMING,
                ModelCapability.LONG_CONTEXT,
                ModelCapability.RESEARCH_ASSISTANCE
            ),
            taskSuitability = mapOf(
                AiTaskRouteType.FAST_CONVERSATION to 0.94f,
                AiTaskRouteType.COMPLEX_REASONING to 0.88f,
                AiTaskRouteType.CODING to 0.88f,
                AiTaskRouteType.RESEARCH_SYNTHESIS to 0.92f,
                AiTaskRouteType.STRUCTURED_PLANNING to 0.90f,
                AiTaskRouteType.KNOWLEDGE_MEMORY to 0.92f
            ),
            requiresPaidTier = false,
            isLiveImplemented = true,
            pricingNote = "Firebase AI Logic Spark / Blaze tier"
        ),
        ModelCapabilityProfile(
            providerId = "gemini",
            modelId = ModelConfigRegistry.MODEL_FAST_LITE,
            displayName = "Gemini 3.5 Flash Lite",
            deploymentRole = ProviderDeploymentRole.PRODUCTION,
            contextWindowTokens = 1_000_000,
            maxOutputTokens = 4_096,
            supportsStreaming = true,
            supportsStructuredOutput = true,
            supportsToolCalling = false,
            verifiedCapabilities = setOf(
                ModelCapability.GENERAL_CONVERSATION,
                ModelCapability.STREAMING,
                ModelCapability.STRUCTURED_OUTPUT,
                ModelCapability.LONG_CONTEXT
            ),
            unknownCapabilities = setOf(ModelCapability.TOOL_PLANNING),
            taskSuitability = mapOf(
                AiTaskRouteType.FAST_CONVERSATION to 0.91f,
                AiTaskRouteType.COMPLEX_REASONING to 0.72f,
                AiTaskRouteType.CODING to 0.75f,
                AiTaskRouteType.RESEARCH_SYNTHESIS to 0.76f,
                AiTaskRouteType.STRUCTURED_PLANNING to 0.77f,
                AiTaskRouteType.KNOWLEDGE_MEMORY to 0.84f
            ),
            requiresPaidTier = false,
            isLiveImplemented = true,
            pricingNote = "Firebase AI Logic Spark / Economy tier"
        ),
        ModelCapabilityProfile(
            providerId = "gemini",
            modelId = ModelConfigRegistry.MODEL_DEEP_REASONING,
            displayName = "Gemini 4 Argon",
            deploymentRole = ProviderDeploymentRole.PRODUCTION,
            contextWindowTokens = 1_000_000,
            maxOutputTokens = 8_192,
            supportsStreaming = true,
            supportsStructuredOutput = true,
            supportsToolCalling = true,
            verifiedCapabilities = setOf(
                ModelCapability.GENERAL_CONVERSATION,
                ModelCapability.COMPLEX_REASONING,
                ModelCapability.CODING,
                ModelCapability.STRUCTURED_OUTPUT,
                ModelCapability.TOOL_PLANNING,
                ModelCapability.STREAMING,
                ModelCapability.LONG_CONTEXT,
                ModelCapability.RESEARCH_ASSISTANCE
            ),
            taskSuitability = mapOf(
                AiTaskRouteType.FAST_CONVERSATION to 0.88f,
                AiTaskRouteType.COMPLEX_REASONING to 0.96f,
                AiTaskRouteType.CODING to 0.95f,
                AiTaskRouteType.RESEARCH_SYNTHESIS to 0.94f,
                AiTaskRouteType.STRUCTURED_PLANNING to 0.94f,
                AiTaskRouteType.KNOWLEDGE_MEMORY to 0.91f
            ),
            requiresPaidTier = true,
            isLiveImplemented = true,
            pricingNote = "Requires explicit Firebase Blaze opt-in"
        ),
        ModelCapabilityProfile(
            providerId = "groq",
            modelId = "llama-3.3-70b-versatile",
            displayName = "Llama 3.3 70B Versatile",
            deploymentRole = ProviderDeploymentRole.STAGING,
            contextWindowTokens = 131_072,
            maxOutputTokens = 32_768,
            supportsStreaming = true,
            supportsStructuredOutput = true,
            supportsToolCalling = true,
            verifiedCapabilities = setOf(
                ModelCapability.GENERAL_CONVERSATION,
                ModelCapability.COMPLEX_REASONING,
                ModelCapability.CODING,
                ModelCapability.STRUCTURED_OUTPUT,
                ModelCapability.TOOL_PLANNING,
                ModelCapability.STREAMING,
                ModelCapability.LONG_CONTEXT
            ),
            unknownCapabilities = setOf(ModelCapability.RESEARCH_ASSISTANCE),
            taskSuitability = mapOf(
                AiTaskRouteType.FAST_CONVERSATION to 0.89f,
                AiTaskRouteType.COMPLEX_REASONING to 0.88f,
                AiTaskRouteType.CODING to 0.89f,
                AiTaskRouteType.STRUCTURED_PLANNING to 0.86f,
                AiTaskRouteType.KNOWLEDGE_MEMORY to 0.87f
            ),
            requiresPaidTier = false,
            isLiveImplemented = true,
            pricingNote = "Server-side staging only; live API key unverified"
        ),
        ModelCapabilityProfile(
            providerId = "groq",
            modelId = "llama-3.1-8b-instant",
            displayName = "Llama 3.1 8B Instant",
            deploymentRole = ProviderDeploymentRole.STAGING,
            contextWindowTokens = 131_072,
            maxOutputTokens = 8_192,
            supportsStreaming = true,
            supportsStructuredOutput = true,
            supportsToolCalling = false,
            verifiedCapabilities = setOf(
                ModelCapability.GENERAL_CONVERSATION,
                ModelCapability.STRUCTURED_OUTPUT,
                ModelCapability.STREAMING,
                ModelCapability.LONG_CONTEXT
            ),
            unknownCapabilities = setOf(ModelCapability.TOOL_PLANNING, ModelCapability.RESEARCH_ASSISTANCE),
            taskSuitability = mapOf(
                AiTaskRouteType.FAST_CONVERSATION to 0.82f,
                AiTaskRouteType.COMPLEX_REASONING to 0.68f,
                AiTaskRouteType.CODING to 0.72f
            ),
            requiresPaidTier = false,
            isLiveImplemented = true,
            pricingNote = "Server-side fast staging candidate"
        ),
        ModelCapabilityProfile(
            providerId = "openai",
            modelId = "unconfigured",
            displayName = "OpenAI Future Slot",
            deploymentRole = ProviderDeploymentRole.FUTURE_SLOT,
            contextWindowTokens = null,
            maxOutputTokens = null,
            supportsStreaming = false,
            supportsStructuredOutput = false,
            supportsToolCalling = false,
            verifiedCapabilities = emptySet(),
            unknownCapabilities = ModelCapability.entries.filter { it != ModelCapability.UNKNOWN }.toSet(),
            requiresPaidTier = true,
            isLiveImplemented = false,
            pricingNote = "Unconfigured future slot"
        ),
        ModelCapabilityProfile(
            providerId = "local",
            modelId = "unconfigured",
            displayName = "Local Model Future Slot",
            deploymentRole = ProviderDeploymentRole.FUTURE_SLOT,
            contextWindowTokens = null,
            maxOutputTokens = null,
            supportsStreaming = false,
            supportsStructuredOutput = false,
            supportsToolCalling = false,
            verifiedCapabilities = emptySet(),
            unknownCapabilities = ModelCapability.entries.filter { it != ModelCapability.UNKNOWN }.toSet(),
            requiresPaidTier = false,
            isLiveImplemented = false,
            pricingNote = "No local engine installed"
        )
    )

    fun listModels(providerId: String? = null): List<ModelCapabilityProfile> {
        if (providerId == null) return profiles
        val clean = providerId.trim().lowercase()
        return profiles.filter { it.providerId == clean }
    }

    fun getModel(providerId: String, modelId: String): ModelCapabilityProfile? {
        val pid = providerId.trim().lowercase()
        val mid = modelId.trim()
        return profiles.firstOrNull { it.providerId == pid && it.modelId == mid }
    }
}
