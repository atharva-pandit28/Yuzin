package com.example.domain.orchestration

import android.content.Context
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.GeminiApiService
import com.example.domain.backend.YuzinBackendConfig
import java.util.concurrent.ConcurrentHashMap

class UnifiedProviderRegistry(
    geminiApiService: GeminiApiService,
    private val context: Context? = null,
    val modelCapabilityRegistry: ModelCapabilityRegistry = ModelCapabilityRegistry(),
    localInterface: LocalModelProviderInterface = LocalModelProviderInterface()
) {
    private val adapters = linkedMapOf<String, UnifiedModelAdapter>()
    private val telemetryMap = ConcurrentHashMap<String, TelemetryMutable>()

    private data class TelemetryMutable(
        var totalRequests: Int = 0,
        var successfulRequests: Int = 0,
        var failedRequests: Int = 0,
        var totalTokens: Long = 0L,
        var cumulativeLatencyMs: Long = 0L,
        var lastLatencyMs: Long? = null,
        var lastErrorCode: String? = null,
        var lastErrorSummary: String? = null
    ) {
        fun toImmutable(): ProviderUsageTelemetry = ProviderUsageTelemetry(
            totalRequests = totalRequests,
            successfulRequests = successfulRequests,
            failedRequests = failedRequests,
            totalTokens = totalTokens,
            averageLatencyMs = if (successfulRequests > 0 && cumulativeLatencyMs > 0L) {
                cumulativeLatencyMs / successfulRequests
            } else null,
            lastLatencyMs = lastLatencyMs,
            lastErrorCode = lastErrorCode,
            lastErrorSummary = lastErrorSummary
        )
    }

    init {
        registerAdapter(GeminiFirebaseAdapter(geminiApiService, context))
        registerAdapter(GroqBackendProxySlotAdapter())
        registerAdapter(OpenAiFutureSlotAdapter())
        registerAdapter(localInterface)
    }

    fun registerAdapter(adapter: UnifiedModelAdapter) {
        adapters[adapter.providerId.trim().lowercase()] = adapter
    }

    fun getAdapter(providerId: String): UnifiedModelAdapter? = adapters[providerId.trim().lowercase()]

    fun recordOutcome(
        providerId: String,
        success: Boolean,
        latencyMs: Long,
        tokens: Long = 0L,
        errorDiagnostic: AiDiagnostic? = null
    ) {
        val pid = providerId.trim().lowercase()
        val entry = telemetryMap.computeIfAbsent(pid) { TelemetryMutable() }
        synchronized(entry) {
            entry.totalRequests += 1
            if (success) {
                entry.successfulRequests += 1
                entry.lastErrorCode = null
                entry.lastErrorSummary = null
                if (latencyMs > 0L) {
                    entry.cumulativeLatencyMs += latencyMs
                    entry.lastLatencyMs = latencyMs
                }
                if (tokens > 0L) {
                    entry.totalTokens += tokens
                }
            } else {
                entry.failedRequests += 1
                entry.lastErrorCode = errorDiagnostic?.code?.name ?: "PROVIDER_FAILURE"
                entry.lastErrorSummary = errorDiagnostic?.summary
            }
        }
    }

    fun inspectAllStatuses(backendConfig: YuzinBackendConfig = YuzinBackendConfig()): List<UnifiedProviderStatus> {
        return adapters.values.map { adapter ->
            val tel = telemetryMap[adapter.providerId]?.let { synchronized(it) { it.toImmutable() } }
                ?: ProviderUsageTelemetry()
            adapter.inspectStatus(
                context = context,
                telemetry = tel,
                backendConfig = backendConfig
            )
        }
    }

    fun clearTelemetry() {
        telemetryMap.clear()
    }
}
