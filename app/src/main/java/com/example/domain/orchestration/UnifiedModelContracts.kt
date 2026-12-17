package com.example.domain.orchestration

import android.content.Context
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.ai.AiUsageMetrics
import com.example.domain.ai.GeminiApiService
import com.example.domain.ai.GeminiDiagnosticResult
import com.example.domain.ai.GeminiStreamUpdate
import com.example.domain.ai.ModelConfigRegistry
import com.example.domain.ai.ModelGenerationProfile
import com.example.domain.ai.ModelTier
import com.example.domain.backend.YuzinBackendConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map

enum class ProviderRuntimeState(val label: String) {
    NOT_CONFIGURED("Not Configured"),
    CONFIGURED("Configured"),
    AVAILABLE("Available"),
    TEMPORARILY_UNAVAILABLE("Temporarily Unavailable"),
    RATE_LIMITED("Rate Limited"),
    AUTHENTICATION_FAILED("Auth Failed"),
    UNSUPPORTED("Unsupported")
}

enum class ProviderDeploymentRole(val label: String) {
    PRODUCTION("Production"),
    STAGING("Staging"),
    TEST("Test"),
    FUTURE_SLOT("Future Slot")
}

enum class ModelCapability(val tag: String, val label: String) {
    GENERAL_CONVERSATION("general_conversation", "General Chat"),
    COMPLEX_REASONING("complex_reasoning", "Complex Reasoning"),
    CODING("coding", "Coding"),
    STRUCTURED_OUTPUT("structured_output", "Structured JSON"),
    TOOL_PLANNING("tool_planning", "Tool Planning"),
    STREAMING("streaming", "Streaming"),
    LONG_CONTEXT("long_context", "Long Context"),
    RESEARCH_ASSISTANCE("research_assistance", "Research Assist"),
    UNKNOWN("unknown", "Unknown")
}

enum class AiTaskRouteType(val label: String) {
    FAST_CONVERSATION("Fast Conversation"),
    COMPLEX_REASONING("Complex Reasoning"),
    CODING("Coding & Technical"),
    RESEARCH_SYNTHESIS("Research & Synthesis"),
    STRUCTURED_PLANNING("Structured Task Planning"),
    KNOWLEDGE_MEMORY("Knowledge & Memory"),
    FALLBACK("Fallback")
}

enum class UnifiedCompletionStatus {
    COMPLETED,
    FAILED,
    CANCELLED,
    UNAVAILABLE
}

data class UnifiedChatTurn(
    val role: String, // "user" | "assistant" | "model"
    val content: String,
    val timestampMs: Long? = null
)

data class UnifiedModelRequest(
    val requestId: String,
    val ownerUid: String,
    val taskType: AiTaskRouteType,
    val userMessage: String,
    val systemInstruction: String = "",
    val historyTurns: List<UnifiedChatTurn> = emptyList(),
    val earlierConversationSummary: String = "",
    val memoryContextLines: List<String> = emptyList(),
    val knowledgePassages: List<String> = emptyList(),
    val knowledgeCitations: List<String> = emptyList(),
    val structuredOutputSchemaJson: String? = null,
    val requiresToolPlanning: Boolean = false,
    val streamPreferred: Boolean = true,
    val deadlineMillis: Long? = null,
    val maxOutputTokens: Int = 1400,
    val targetProviderId: String = "gemini",
    val targetModelId: String = ModelConfigRegistry.MODEL_BALANCED_FLASH,
    val enableSearchGrounding: Boolean = false,
    val temperature: Float = 0.65f,
    val estimatedInputTokens: Int = 0,
    val redactedSensitiveFieldCount: Int = 0
)

data class UnifiedModelResponse(
    val requestId: String,
    val providerId: String,
    val modelId: String,
    val text: String,
    val structuredOutputJson: String? = null,
    val usageMetrics: AiUsageMetrics = AiUsageMetrics(),
    val estimatedCostUsd: Double? = null,
    val latencyMs: Long = 0L,
    val completionStatus: UnifiedCompletionStatus = UnifiedCompletionStatus.COMPLETED,
    val diagnostic: AiDiagnostic = AiDiagnostic.offlineLocalMode(),
    val errorCategory: String? = null
)

sealed interface UnifiedStreamEvent {
    data class Partial(
        val providerId: String,
        val modelId: String,
        val accumulatedText: String
    ) : UnifiedStreamEvent

    data class Completed(
        val response: UnifiedModelResponse
    ) : UnifiedStreamEvent
}

data class ProviderUsageTelemetry(
    val totalRequests: Int = 0,
    val successfulRequests: Int = 0,
    val failedRequests: Int = 0,
    val totalTokens: Long = 0L,
    val averageLatencyMs: Long? = null,
    val lastLatencyMs: Long? = null,
    val lastErrorCode: String? = null,
    val lastErrorSummary: String? = null,
    val estimatedCostUsd: Double? = null
)

data class UnifiedProviderStatus(
    val providerId: String,
    val displayName: String,
    val deploymentRole: ProviderDeploymentRole,
    val runtimeState: ProviderRuntimeState,
    val isConfigured: Boolean,
    val isAvailable: Boolean,
    val authStatus: String,
    val rateLimitStatus: String,
    val statusReason: String,
    val defaultModelId: String,
    val supportedModels: List<String>,
    val capabilities: Set<ModelCapability>,
    val maxContextTokens: Int?,
    val supportsStreaming: Boolean,
    val supportsStructuredOutput: Boolean,
    val usageTelemetry: ProviderUsageTelemetry = ProviderUsageTelemetry()
)

interface UnifiedModelAdapter {
    val providerId: String
    val displayName: String
    val deploymentRole: ProviderDeploymentRole

    fun inspectStatus(
        context: Context? = null,
        telemetry: ProviderUsageTelemetry = ProviderUsageTelemetry(),
        backendConfig: YuzinBackendConfig = YuzinBackendConfig()
    ): UnifiedProviderStatus

    suspend fun generate(request: UnifiedModelRequest): UnifiedModelResponse

    fun stream(request: UnifiedModelRequest): Flow<UnifiedStreamEvent> = flow {
        emit(UnifiedStreamEvent.Completed(generate(request)))
    }
}

/**
 * Wraps the active Firebase AI Logic [GeminiApiService] in the unified provider interface.
 * Never embeds any raw Gemini API key and preserves Firebase Auth + App Check semantics.
 */
class GeminiFirebaseAdapter(
    private val geminiApiService: GeminiApiService,
    private val context: Context? = null
) : UnifiedModelAdapter {

    override val providerId: String = "gemini"
    override val displayName: String = "Gemini (Firebase AI Logic)"
    override val deploymentRole: ProviderDeploymentRole = ProviderDeploymentRole.PRODUCTION

    override fun inspectStatus(
        context: Context?,
        telemetry: ProviderUsageTelemetry,
        backendConfig: YuzinBackendConfig
    ): UnifiedProviderStatus {
        val targetCtx = context ?: this.context
        val diag = geminiApiService.getDetailedStatus(targetCtx)
        val state = mapDiagnosticToRuntimeState(diag, isConfigured = geminiApiService.isConfigured(targetCtx))
        val authStatus = when (diag.code) {
            AiDiagnosticCode.APP_CHECK_FAILURE,
            AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE -> "auth_or_appcheck_failed"
            AiDiagnosticCode.FIREBASE_NOT_INITIALIZED -> "firebase_uninitialized"
            else -> if (geminiApiService.isConfigured(targetCtx)) "firebase_app_check_managed" else "not_configured"
        }
        val rateStatus = if (diag.code == AiDiagnosticCode.QUOTA_EXCEEDED) "rate_limited" else "normal"
        return UnifiedProviderStatus(
            providerId = providerId,
            displayName = displayName,
            deploymentRole = deploymentRole,
            runtimeState = state,
            isConfigured = geminiApiService.isConfigured(targetCtx),
            isAvailable = state == ProviderRuntimeState.AVAILABLE || state == ProviderRuntimeState.CONFIGURED,
            authStatus = authStatus,
            rateLimitStatus = rateStatus,
            statusReason = diag.summary,
            defaultModelId = ModelConfigRegistry.MODEL_BALANCED_FLASH,
            supportedModels = ModelConfigRegistry.supportedModels,
            capabilities = setOf(
                ModelCapability.GENERAL_CONVERSATION,
                ModelCapability.COMPLEX_REASONING,
                ModelCapability.CODING,
                ModelCapability.STRUCTURED_OUTPUT,
                ModelCapability.TOOL_PLANNING,
                ModelCapability.STREAMING,
                ModelCapability.LONG_CONTEXT,
                ModelCapability.RESEARCH_ASSISTANCE
            ),
            maxContextTokens = 1_000_000,
            supportsStreaming = true,
            supportsStructuredOutput = true,
            usageTelemetry = telemetry
        )
    }

    override suspend fun generate(request: UnifiedModelRequest): UnifiedModelResponse {
        val startedMs = System.currentTimeMillis()
        val profile = toGenerationProfile(request)
        val systemText = buildFullSystemInstruction(request)
        val historyPairs = request.historyTurns.map {
            (if (it.role.equals("user", ignoreCase = true)) "user" else "model") to it.content
        }
        val result = geminiApiService.generateContentWithProfile(
            context = context,
            systemInstruction = systemText,
            conversationHistory = historyPairs,
            userMessage = request.userMessage,
            profile = profile
        )
        return toUnifiedResponse(request.requestId, result, startedMs)
    }

    override fun stream(request: UnifiedModelRequest): Flow<UnifiedStreamEvent> {
        val startedMs = System.currentTimeMillis()
        val profile = toGenerationProfile(request)
        val systemText = buildFullSystemInstruction(request)
        val historyPairs = request.historyTurns.map {
            (if (it.role.equals("user", ignoreCase = true)) "user" else "model") to it.content
        }
        return geminiApiService.generateContentStreamWithProfile(
            context = context,
            systemInstruction = systemText,
            conversationHistory = historyPairs,
            userMessage = request.userMessage,
            profile = profile
        ).map { update ->
            when (update) {
                is GeminiStreamUpdate.Partial -> UnifiedStreamEvent.Partial(
                    providerId = providerId,
                    modelId = update.modelUsed,
                    accumulatedText = update.accumulatedText
                )
                is GeminiStreamUpdate.Completed -> UnifiedStreamEvent.Completed(
                    toUnifiedResponse(request.requestId, update.result, startedMs)
                )
            }
        }
    }

    private fun toGenerationProfile(request: UnifiedModelRequest): ModelGenerationProfile {
        val selected = request.targetModelId.takeIf { it in ModelConfigRegistry.supportedModels }
            ?: ModelConfigRegistry.MODEL_BALANCED_FLASH
        val fallback = if (selected == ModelConfigRegistry.MODEL_FAST_LITE) {
            ModelConfigRegistry.MODEL_BALANCED_FLASH
        } else {
            ModelConfigRegistry.MODEL_FAST_LITE
        }
        val tier = when (selected) {
            ModelConfigRegistry.MODEL_FAST_LITE -> ModelTier.FAST_LITE
            ModelConfigRegistry.MODEL_DEEP_REASONING -> ModelTier.DEEP_REASONING
            else -> ModelTier.BALANCED_FLASH
        }
        val timeout = request.deadlineMillis?.let {
            (it - System.currentTimeMillis()).coerceIn(5_000L, 60_000L)
        } ?: 45_000L
        return ModelGenerationProfile(
            modelName = selected,
            fallbackModelName = fallback,
            tierUsed = tier,
            temperature = request.temperature.coerceIn(0f, 1f),
            topP = 0.95f,
            maxOutputTokens = request.maxOutputTokens.coerceIn(64, 4096),
            thinkingLevel = null,
            enableSearch = request.enableSearchGrounding,
            timeoutMs = timeout
        )
    }

    private fun buildFullSystemInstruction(request: UnifiedModelRequest): String {
        val sections = buildList {
            if (request.systemInstruction.isNotBlank()) add(request.systemInstruction.trim())
            if (request.earlierConversationSummary.isNotBlank()) {
                add("[Conversation Summary]\n${request.earlierConversationSummary.trim()}")
            }
            if (request.memoryContextLines.isNotEmpty()) {
                add("[Relevant Memories]\n" + request.memoryContextLines.joinToString("\n") { "- $it" })
            }
            if (request.knowledgePassages.isNotEmpty()) {
                add("[Grounded Knowledge]\n" + request.knowledgePassages.joinToString("\n"))
            }
        }
        return sections.joinToString("\n\n")
    }

    private fun toUnifiedResponse(
        requestId: String,
        result: GeminiDiagnosticResult,
        startedMs: Long
    ): UnifiedModelResponse {
        val elapsed = result.latencyMs.takeIf { it > 0L } ?: (System.currentTimeMillis() - startedMs).coerceAtLeast(1L)
        val status = if (result.isSuccess && !result.text.isNullOrBlank()) {
            UnifiedCompletionStatus.COMPLETED
        } else {
            UnifiedCompletionStatus.FAILED
        }
        return UnifiedModelResponse(
            requestId = requestId,
            providerId = providerId,
            modelId = result.modelUsed,
            text = result.text.orEmpty(),
            usageMetrics = result.usageMetrics,
            latencyMs = elapsed,
            completionStatus = status,
            diagnostic = result.diagnostic,
            errorCategory = if (status == UnifiedCompletionStatus.COMPLETED) null else result.diagnostic.code.name
        )
    }

    companion object {
        fun mapDiagnosticToRuntimeState(diag: AiDiagnostic?, isConfigured: Boolean): ProviderRuntimeState {
            if (!isConfigured) return ProviderRuntimeState.NOT_CONFIGURED
            if (diag == null) return ProviderRuntimeState.CONFIGURED
            return when (diag.code) {
                AiDiagnosticCode.LIVE_SUCCESS -> ProviderRuntimeState.AVAILABLE
                AiDiagnosticCode.FIREBASE_NOT_INITIALIZED -> ProviderRuntimeState.NOT_CONFIGURED
                AiDiagnosticCode.APP_CHECK_FAILURE,
                AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE -> ProviderRuntimeState.AUTHENTICATION_FAILED
                AiDiagnosticCode.QUOTA_EXCEEDED -> ProviderRuntimeState.RATE_LIMITED
                AiDiagnosticCode.NETWORK_FAILURE,
                AiDiagnosticCode.REQUEST_TIMEOUT,
                AiDiagnosticCode.SERVICE_UNAVAILABLE -> ProviderRuntimeState.TEMPORARILY_UNAVAILABLE
                AiDiagnosticCode.MODEL_UNAVAILABLE -> ProviderRuntimeState.UNSUPPORTED
                AiDiagnosticCode.OFFLINE_LOCAL_MODE -> ProviderRuntimeState.CONFIGURED
                else -> ProviderRuntimeState.TEMPORARILY_UNAVAILABLE
            }
        }
    }
}

/**
 * Truthful representation of Groq on Android:
 * Groq API keys NEVER reside in Android APK or client memory. Android sees Groq only as a
 * server-side staging capability when a validated backend URL is explicitly configured.
 */
class GroqBackendProxySlotAdapter : UnifiedModelAdapter {
    override val providerId: String = "groq"
    override val displayName: String = "Groq (Server-Side Staging)"
    override val deploymentRole: ProviderDeploymentRole = ProviderDeploymentRole.STAGING

    override fun inspectStatus(
        context: Context?,
        telemetry: ProviderUsageTelemetry,
        backendConfig: YuzinBackendConfig
    ): UnifiedProviderStatus {
        val backendConfigured = backendConfig.isConfigured()
        return UnifiedProviderStatus(
            providerId = providerId,
            displayName = displayName,
            deploymentRole = deploymentRole,
            runtimeState = if (backendConfigured) ProviderRuntimeState.CONFIGURED else ProviderRuntimeState.NOT_CONFIGURED,
            isConfigured = backendConfigured,
            isAvailable = false, // Never claim live Groq availability without verified backend probe
            authStatus = if (backendConfigured) "server_managed_firebase_proxy" else "not_configured",
            rateLimitStatus = "unknown",
            statusReason = if (backendConfigured) {
                "Staging backend URL configured; awaiting live backend verification (API key stays server-side)."
            } else {
                "Server-side only; no backend staging URL or live verification active on this client."
            },
            defaultModelId = "llama-3.3-70b-versatile",
            supportedModels = listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant"),
            capabilities = setOf(
                ModelCapability.GENERAL_CONVERSATION,
                ModelCapability.COMPLEX_REASONING,
                ModelCapability.CODING,
                ModelCapability.STRUCTURED_OUTPUT,
                ModelCapability.TOOL_PLANNING,
                ModelCapability.STREAMING,
                ModelCapability.LONG_CONTEXT
            ),
            maxContextTokens = 131_072,
            supportsStreaming = true,
            supportsStructuredOutput = true,
            usageTelemetry = telemetry
        )
    }

    override suspend fun generate(request: UnifiedModelRequest): UnifiedModelResponse {
        return UnifiedModelResponse(
            requestId = request.requestId,
            providerId = providerId,
            modelId = request.targetModelId,
            text = "",
            completionStatus = UnifiedCompletionStatus.UNAVAILABLE,
            diagnostic = AiDiagnostic.configOrAuthFailure(
                "Direct client-side Groq calls are blocked by security policy; active chat stays on Gemini Firebase AI Logic."
            ),
            errorCategory = "POLICY_LOCKED_TO_GEMINI"
        )
    }
}

/**
 * Reserved future provider slot for OpenAI. Never fabricates API keys or availability.
 */
class OpenAiFutureSlotAdapter : UnifiedModelAdapter {
    override val providerId: String = "openai"
    override val displayName: String = "OpenAI (Future Slot)"
    override val deploymentRole: ProviderDeploymentRole = ProviderDeploymentRole.FUTURE_SLOT

    override fun inspectStatus(
        context: Context?,
        telemetry: ProviderUsageTelemetry,
        backendConfig: YuzinBackendConfig
    ): UnifiedProviderStatus {
        return UnifiedProviderStatus(
            providerId = providerId,
            displayName = displayName,
            deploymentRole = deploymentRole,
            runtimeState = ProviderRuntimeState.NOT_CONFIGURED,
            isConfigured = false,
            isAvailable = false,
            authStatus = "not_configured",
            rateLimitStatus = "unavailable",
            statusReason = "Future provider integration slot only; unimplemented and unconfigured.",
            defaultModelId = "unconfigured",
            supportedModels = emptyList(),
            capabilities = setOf(ModelCapability.UNKNOWN),
            maxContextTokens = null,
            supportsStreaming = false,
            supportsStructuredOutput = false,
            usageTelemetry = telemetry
        )
    }

    override suspend fun generate(request: UnifiedModelRequest): UnifiedModelResponse {
        return UnifiedModelResponse(
            requestId = request.requestId,
            providerId = providerId,
            modelId = "unconfigured",
            text = "",
            completionStatus = UnifiedCompletionStatus.UNAVAILABLE,
            diagnostic = AiDiagnostic.configOrAuthFailure("OpenAI provider slot is not implemented or configured."),
            errorCategory = "PROVIDER_NOT_CONFIGURED"
        )
    }
}

/**
 * Future-compatible local model interface. Never reports a local runtime as installed or active.
 */
open class LocalModelProviderInterface : UnifiedModelAdapter {
    override val providerId: String = "local"
    override val displayName: String = "Local Model Provider (Future Interface)"
    override val deploymentRole: ProviderDeploymentRole = ProviderDeploymentRole.FUTURE_SLOT

    open fun isLocalEngineInstalled(): Boolean = false

    override fun inspectStatus(
        context: Context?,
        telemetry: ProviderUsageTelemetry,
        backendConfig: YuzinBackendConfig
    ): UnifiedProviderStatus {
        val installed = isLocalEngineInstalled()
        return UnifiedProviderStatus(
            providerId = providerId,
            displayName = displayName,
            deploymentRole = deploymentRole,
            runtimeState = if (installed) ProviderRuntimeState.CONFIGURED else ProviderRuntimeState.NOT_CONFIGURED,
            isConfigured = installed,
            isAvailable = false,
            authStatus = "on_device",
            rateLimitStatus = "unavailable",
            statusReason = if (installed) "Local runtime attached." else "No local inference runtime is installed or active.",
            defaultModelId = "unconfigured",
            supportedModels = emptyList(),
            capabilities = setOf(ModelCapability.UNKNOWN),
            maxContextTokens = null,
            supportsStreaming = false,
            supportsStructuredOutput = false,
            usageTelemetry = telemetry
        )
    }

    override suspend fun generate(request: UnifiedModelRequest): UnifiedModelResponse {
        return UnifiedModelResponse(
            requestId = request.requestId,
            providerId = providerId,
            modelId = "unconfigured",
            text = "",
            completionStatus = UnifiedCompletionStatus.UNAVAILABLE,
            diagnostic = AiDiagnostic.modelUnavailable("local", "No local model engine is installed or running."),
            errorCategory = "PROVIDER_NOT_CONFIGURED"
        )
    }
}
