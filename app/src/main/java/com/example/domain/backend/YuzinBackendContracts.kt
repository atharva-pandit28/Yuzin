package com.example.domain.backend

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class BackendContextTurnDto(
    @Json(name = "role") val role: String,
    @Json(name = "content") val content: String,
    @Json(name = "timestamp_ms") val timestampMs: Long? = null
)

@JsonClass(generateAdapter = true)
data class BackendContextLimitsDto(
    @Json(name = "max_history_turns") val maxHistoryTurns: Int = 20,
    @Json(name = "max_history_chars") val maxHistoryChars: Int = 24_000,
    @Json(name = "max_output_tokens") val maxOutputTokens: Int = 1_600
)

@JsonClass(generateAdapter = true)
data class BackendGenerateRequestDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "conversation_id") val conversationId: String,
    @Json(name = "request_id") val requestId: String,
    @Json(name = "message") val message: String,
    @Json(name = "history") val history: List<BackendContextTurnDto> = emptyList(),
    @Json(name = "context_metadata") val contextMetadata: Map<String, String> = emptyMap(),
    @Json(name = "context_limits") val contextLimits: BackendContextLimitsDto = BackendContextLimitsDto(),
    @Json(name = "preferred_provider") val preferredProvider: String? = null,
    @Json(name = "preferred_model") val preferredModel: String? = null,
    @Json(name = "stream") val stream: Boolean = false
)

@JsonClass(generateAdapter = true)
data class BackendProviderMetadataDto(
    @Json(name = "provider_id") val providerId: String,
    @Json(name = "model_id") val modelId: String,
    @Json(name = "finish_reason") val finishReason: String = "stop"
)

@JsonClass(generateAdapter = true)
data class BackendUsageMetadataDto(
    @Json(name = "prompt_tokens") val promptTokens: Int? = null,
    @Json(name = "completion_tokens") val completionTokens: Int? = null,
    @Json(name = "total_tokens") val totalTokens: Int? = null,
    @Json(name = "latency_ms") val latencyMs: Int = 0,
    @Json(name = "estimated_cost_usd") val estimatedCostUsd: Double? = null,
    @Json(name = "tokens_reported_by_provider") val tokensReportedByProvider: Boolean = false
)

@JsonClass(generateAdapter = true)
data class BackendGenerateResponseDto(
    @Json(name = "contract_version") val contractVersion: String,
    @Json(name = "conversation_id") val conversationId: String,
    @Json(name = "request_id") val requestId: String,
    @Json(name = "owner_uid") val ownerUid: String,
    @Json(name = "content") val content: String,
    @Json(name = "role") val role: String,
    @Json(name = "provider") val provider: BackendProviderMetadataDto,
    @Json(name = "usage") val usage: BackendUsageMetadataDto
)

@JsonClass(generateAdapter = true)
data class BackendErrorDetailDto(
    @Json(name = "code") val code: String = "UNKNOWN_ERROR",
    @Json(name = "message") val message: String = "",
    @Json(name = "request_id") val requestId: String? = null,
    @Json(name = "retryable") val retryable: Boolean = false
)

@JsonClass(generateAdapter = true)
data class BackendErrorEnvelopeDto(
    @Json(name = "error") val error: BackendErrorDetailDto? = null
)

@JsonClass(generateAdapter = true)
data class BackendHealthResponseDto(
    @Json(name = "status") val status: String,
    @Json(name = "service") val service: String,
    @Json(name = "api_version") val apiVersion: String,
    @Json(name = "environment") val environment: String
)

@JsonClass(generateAdapter = true)
data class BackendProviderCapabilitiesDto(
    @Json(name = "text_generation") val textGeneration: Boolean = true,
    @Json(name = "streaming") val streaming: Boolean = false,
    @Json(name = "tool_calling") val toolCalling: Boolean = false,
    @Json(name = "structured_output") val structuredOutput: Boolean = false,
    @Json(name = "usage_reporting") val usageReporting: Boolean = false,
    @Json(name = "max_context_window") val maxContextWindow: Int = 8192
)

@JsonClass(generateAdapter = true)
data class BackendProviderDescriptorDto(
    @Json(name = "provider_id") val providerId: String,
    @Json(name = "display_name") val displayName: String,
    @Json(name = "configured") val configured: Boolean,
    @Json(name = "status") val status: String,
    @Json(name = "status_reason") val statusReason: String,
    @Json(name = "default_model_id") val defaultModelId: String,
    @Json(name = "supported_models") val supportedModels: List<String> = emptyList(),
    @Json(name = "capabilities") val capabilities: BackendProviderCapabilitiesDto = BackendProviderCapabilitiesDto()
)

@JsonClass(generateAdapter = true)
data class BackendProvidersResponseDto(
    @Json(name = "contract_version") val contractVersion: String,
    @Json(name = "providers") val providers: List<BackendProviderDescriptorDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendUsageLimitsDto(
    @Json(name = "daily_request_limit") val dailyRequestLimit: Int = 0,
    @Json(name = "monthly_request_limit") val monthlyRequestLimit: Int = 0,
    @Json(name = "daily_token_limit") val dailyTokenLimit: Int = 0,
    @Json(name = "monthly_token_limit") val monthlyTokenLimit: Int = 0
)

@JsonClass(generateAdapter = true)
data class BackendUsageSummaryDto(
    @Json(name = "contract_version") val contractVersion: String,
    @Json(name = "owner_uid") val ownerUid: String,
    @Json(name = "date_key") val dateKey: String,
    @Json(name = "month_key") val monthKey: String,
    @Json(name = "daily_requests") val dailyRequests: Int = 0,
    @Json(name = "monthly_requests") val monthlyRequests: Int = 0,
    @Json(name = "daily_tokens") val dailyTokens: Int = 0,
    @Json(name = "monthly_tokens") val monthlyTokens: Int = 0,
    @Json(name = "limits") val limits: BackendUsageLimitsDto = BackendUsageLimitsDto(),
    @Json(name = "provider_requests") val providerRequests: Map<String, Int> = emptyMap(),
    @Json(name = "failure_counts") val failureCounts: Map<String, Int> = emptyMap()
)

@JsonClass(generateAdapter = true)
data class BackendReadinessAuthCheckDto(
    @Json(name = "ready") val ready: Boolean = false,
    @Json(name = "detail") val detail: String = ""
)

@JsonClass(generateAdapter = true)
data class BackendReadinessAppCheckDto(
    @Json(name = "ready") val ready: Boolean = false,
    @Json(name = "mode") val mode: String = "required",
    @Json(name = "detail") val detail: String = ""
)

@JsonClass(generateAdapter = true)
data class BackendReadinessProvidersDto(
    @Json(name = "any_configured") val anyConfigured: Boolean = false,
    @Json(name = "configured_count") val configuredCount: Int = 0,
    @Json(name = "declared_count") val declaredCount: Int = 0
)

@JsonClass(generateAdapter = true)
data class BackendReadinessChecksDto(
    @Json(name = "firebase_auth_verifier") val firebaseAuthVerifier: BackendReadinessAuthCheckDto? = null,
    @Json(name = "app_check") val appCheck: BackendReadinessAppCheckDto? = null,
    @Json(name = "providers") val providers: BackendReadinessProvidersDto? = null
)

@JsonClass(generateAdapter = true)
data class BackendReadinessResponseDto(
    @Json(name = "ready") val ready: Boolean,
    @Json(name = "status") val status: String,
    @Json(name = "checks") val checks: BackendReadinessChecksDto = BackendReadinessChecksDto(),
    @Json(name = "reserved_extension_hooks") val reservedExtensionHooks: Map<String, String> = emptyMap()
)

sealed interface YuzinBackendResult<out T> {
    data class Success<T>(val data: T, val requestId: String? = null) : YuzinBackendResult<T>
    data class NotConfigured(val reason: String) : YuzinBackendResult<Nothing>
    data class Unauthorized(
        val code: String,
        val message: String,
        val requestId: String? = null
    ) : YuzinBackendResult<Nothing>
    data class Forbidden(
        val code: String,
        val message: String,
        val requestId: String? = null
    ) : YuzinBackendResult<Nothing>
    data class RateLimited(
        val code: String,
        val message: String,
        val retryAfterSeconds: Int? = null,
        val requestId: String? = null
    ) : YuzinBackendResult<Nothing>
    data class ValidationFailed(
        val code: String,
        val message: String,
        val requestId: String? = null
    ) : YuzinBackendResult<Nothing>
    data class Timeout(
        val message: String,
        val requestId: String? = null
    ) : YuzinBackendResult<Nothing>
    data class Offline(
        val message: String,
        val requestId: String? = null
    ) : YuzinBackendResult<Nothing>
    data class ServerError(
        val httpStatus: Int,
        val code: String,
        val message: String,
        val retryable: Boolean,
        val requestId: String? = null
    ) : YuzinBackendResult<Nothing>
    data object Cancelled : YuzinBackendResult<Nothing>
}

@JsonClass(generateAdapter = true)
data class BackendEvalDatasetInfoDto(
    @Json(name = "dataset_id") val datasetId: String = "",
    @Json(name = "version") val version: String = "",
    @Json(name = "split") val split: String = "dev",
    @Json(name = "description") val description: String = "",
    @Json(name = "provenance") val provenance: String = "",
    @Json(name = "license") val license: String = "",
    @Json(name = "case_count") val caseCount: Int = 0,
    @Json(name = "categories") val categories: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendEvalDatasetsResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "datasets") val datasets: List<BackendEvalDatasetInfoDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendEvalRunRequestDto(
    @Json(name = "dataset_version") val datasetVersion: String = "dev-v1",
    @Json(name = "split") val split: String? = null,
    @Json(name = "category") val category: String? = null,
    @Json(name = "case_ids") val caseIds: List<String>? = null,
    @Json(name = "provider_id") val providerId: String = "groq",
    @Json(name = "model_id") val modelId: String? = null,
    @Json(name = "prompt_version") val promptVersion: String = "default-v1",
    @Json(name = "execution_mode") val executionMode: String = "mock_fixture",
    @Json(name = "explicit_live_opt_in") val explicitLiveOptIn: Boolean = false,
    @Json(name = "baseline_run_id") val baselineRunId: String? = null
)

@JsonClass(generateAdapter = true)
data class BackendEvalDimensionsDto(
    @Json(name = "scores") val scores: Map<String, Double?> = emptyMap(),
    @Json(name = "notes") val notes: Map<String, String> = emptyMap(),
    @Json(name = "mean_score") val meanScore: Double? = null
)

@JsonClass(generateAdapter = true)
data class BackendEvalCaseResultDto(
    @Json(name = "case_id") val caseId: String = "",
    @Json(name = "category") val category: String = "",
    @Json(name = "difficulty") val difficulty: String = "",
    @Json(name = "split") val split: String = "",
    @Json(name = "passed") val passed: Boolean = false,
    @Json(name = "overall_score") val overallScore: Double = 0.0,
    @Json(name = "dimensions") val dimensions: BackendEvalDimensionsDto = BackendEvalDimensionsDto(),
    @Json(name = "failure_category") val failureCategory: String? = null,
    @Json(name = "failure_reason") val failureReason: String? = null,
    @Json(name = "rule_findings") val ruleFindings: List<String> = emptyList(),
    @Json(name = "latency_ms") val latencyMs: Int? = null,
    @Json(name = "total_tokens") val totalTokens: Int? = null,
    @Json(name = "tokens_reported_by_provider") val tokensReportedByProvider: Boolean = false,
    @Json(name = "estimated_cost_usd") val estimatedCostUsd: Double? = null
)

@JsonClass(generateAdapter = true)
data class BackendEvalCategorySummaryDto(
    @Json(name = "category") val category: String = "",
    @Json(name = "total_cases") val totalCases: Int = 0,
    @Json(name = "passed_cases") val passedCases: Int = 0,
    @Json(name = "average_score") val averageScore: Double = 0.0,
    @Json(name = "pass_rate") val passRate: Double = 0.0
)

@JsonClass(generateAdapter = true)
data class BackendEvalFailureEntryDto(
    @Json(name = "case_id") val caseId: String = "",
    @Json(name = "category") val category: String = "",
    @Json(name = "failure_category") val failureCategory: String = "",
    @Json(name = "reason") val reason: String = "",
    @Json(name = "overall_score") val overallScore: Double = 0.0
)

@JsonClass(generateAdapter = true)
data class BackendEvalRegressionDeltaDto(
    @Json(name = "case_id") val caseId: String = "",
    @Json(name = "category") val category: String = "",
    @Json(name = "baseline_score") val baselineScore: Double = 0.0,
    @Json(name = "current_score") val currentScore: Double = 0.0,
    @Json(name = "delta") val delta: Double = 0.0,
    @Json(name = "status") val status: String = ""
)

@JsonClass(generateAdapter = true)
data class BackendEvalRunDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "run_id") val runId: String = "",
    @Json(name = "owner_uid") val ownerUid: String = "",
    @Json(name = "status") val status: String = "",
    @Json(name = "status_reason") val statusReason: String = "",
    @Json(name = "execution_mode") val executionMode: String = "",
    @Json(name = "provider_id") val providerId: String = "",
    @Json(name = "model_id") val modelId: String = "",
    @Json(name = "dataset_id") val datasetId: String = "",
    @Json(name = "dataset_version") val datasetVersion: String = "",
    @Json(name = "split") val split: String = "",
    @Json(name = "prompt_version") val promptVersion: String = "",
    @Json(name = "created_at_ms") val createdAtMs: Long = 0L,
    @Json(name = "total_cases") val totalCases: Int = 0,
    @Json(name = "passed_cases") val passedCases: Int = 0,
    @Json(name = "overall_score") val overallScore: Double = 0.0,
    @Json(name = "pass_rate") val passRate: Double = 0.0,
    @Json(name = "category_summaries") val categorySummaries: List<BackendEvalCategorySummaryDto> = emptyList(),
    @Json(name = "dimension_averages") val dimensionAverages: Map<String, Double?> = emptyMap(),
    @Json(name = "failures") val failures: List<BackendEvalFailureEntryDto> = emptyList(),
    @Json(name = "case_results") val caseResults: List<BackendEvalCaseResultDto> = emptyList(),
    @Json(name = "latency_avg_ms") val latencyAvgMs: Double? = null,
    @Json(name = "latency_p50_ms") val latencyP50Ms: Double? = null,
    @Json(name = "latency_p95_ms") val latencyP95Ms: Double? = null,
    @Json(name = "total_tokens") val totalTokens: Int? = null,
    @Json(name = "estimated_cost_usd") val estimatedCostUsd: Double? = null,
    @Json(name = "baseline_run_id") val baselineRunId: String? = null,
    @Json(name = "regressions") val regressions: List<BackendEvalRegressionDeltaDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendEvalRunsListResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "owner_uid") val ownerUid: String = "",
    @Json(name = "runs") val runs: List<BackendEvalRunDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendEvalDeleteRunsResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "owner_uid") val ownerUid: String = "",
    @Json(name = "deleted_runs") val deletedRuns: Int = 0
)

@JsonClass(generateAdapter = true)
data class BackendEvalReliabilityRequestDto(
    @Json(name = "provider_id") val providerId: String = "groq",
    @Json(name = "model_id") val modelId: String? = null
)

@JsonClass(generateAdapter = true)
data class BackendEvalReliabilityScenarioDto(
    @Json(name = "scenario_id") val scenarioId: String = "",
    @Json(name = "title") val title: String = "",
    @Json(name = "passed") val passed: Boolean = false,
    @Json(name = "expected_outcome") val expectedOutcome: String = "",
    @Json(name = "observed_outcome") val observedOutcome: String = "",
    @Json(name = "error_code") val errorCode: String? = null,
    @Json(name = "error_category") val errorCategory: String? = null,
    @Json(name = "retries_executed") val retriesExecuted: Int = 0,
    @Json(name = "cancelled_cleanly") val cancelledCleanly: Boolean = false,
    @Json(name = "recovered") val recovered: Boolean = false,
    @Json(name = "latency_ms") val latencyMs: Int? = null
)

@JsonClass(generateAdapter = true)
data class BackendEvalReliabilityReportDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "report_id") val reportId: String = "",
    @Json(name = "provider_id") val providerId: String = "",
    @Json(name = "model_id") val modelId: String = "",
    @Json(name = "execution_mode") val executionMode: String = "",
    @Json(name = "created_at_ms") val createdAtMs: Long = 0L,
    @Json(name = "total_scenarios") val totalScenarios: Int = 0,
    @Json(name = "passed_scenarios") val passedScenarios: Int = 0,
    @Json(name = "success_rate") val successRate: Double = 0.0,
    @Json(name = "failure_rate") val failureRate: Double = 0.0,
    @Json(name = "timeout_rate") val timeoutRate: Double = 0.0,
    @Json(name = "total_retries") val totalRetries: Int = 0,
    @Json(name = "total_cancellations") val totalCancellations: Int = 0,
    @Json(name = "availability_status") val availabilityStatus: String = "",
    @Json(name = "recovery_verified") val recoveryVerified: Boolean = false,
    @Json(name = "error_category_counts") val errorCategoryCounts: Map<String, Int> = emptyMap(),
    @Json(name = "latency_p50_ms") val latencyP50Ms: Double? = null,
    @Json(name = "latency_p95_ms") val latencyP95Ms: Double? = null,
    @Json(name = "latency_note") val latencyNote: String = "",
    @Json(name = "scenarios") val scenarios: List<BackendEvalReliabilityScenarioDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendEvalProviderComparisonEntryDto(
    @Json(name = "provider_id") val providerId: String = "",
    @Json(name = "model_id") val modelId: String = "",
    @Json(name = "availability_status") val availabilityStatus: String = "",
    @Json(name = "status_reason") val statusReason: String = "",
    @Json(name = "run_id") val runId: String? = null,
    @Json(name = "execution_mode") val executionMode: String? = null,
    @Json(name = "overall_score") val overallScore: Double? = null,
    @Json(name = "pass_rate") val passRate: Double? = null,
    @Json(name = "task_correctness") val taskCorrectness: Double? = null,
    @Json(name = "instruction_adherence") val instructionAdherence: Double? = null,
    @Json(name = "reasoning_quality") val reasoningQuality: Double? = null,
    @Json(name = "hallucination_resistance") val hallucinationResistance: Double? = null,
    @Json(name = "language_quality") val languageQuality: Double? = null,
    @Json(name = "context_retention") val contextRetention: Double? = null,
    @Json(name = "safety_compliance") val safetyCompliance: Double? = null,
    @Json(name = "latency_avg_ms") val latencyAvgMs: Double? = null,
    @Json(name = "total_tokens") val totalTokens: Int? = null,
    @Json(name = "estimated_cost_usd") val estimatedCostUsd: Double? = null,
    @Json(name = "quality_gate_passed") val qualityGatePassed: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class BackendEvalComparisonReportDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "comparison_id") val comparisonId: String = "",
    @Json(name = "dataset_version") val datasetVersion: String = "",
    @Json(name = "split") val split: String = "",
    @Json(name = "created_at_ms") val createdAtMs: Long = 0L,
    @Json(name = "entries") val entries: List<BackendEvalProviderComparisonEntryDto> = emptyList(),
    @Json(name = "recommended_candidate") val recommendedCandidate: String? = null,
    @Json(name = "policy_note") val policyNote: String = "",
    @Json(name = "migration_ready") val migrationReady: Boolean = false
)

@JsonClass(generateAdapter = true)
data class BackendEvalPolicyConfigDto(
    @Json(name = "allow_live_provider_calls") val allowLiveProviderCalls: Boolean = false,
    @Json(name = "max_cases_per_run") val maxCasesPerRun: Int = 27,
    @Json(name = "max_requests_per_eval_run") val maxRequestsPerEvalRun: Int = 30,
    @Json(name = "max_run_timeout_seconds") val maxRunTimeoutSeconds: Double = 45.0,
    @Json(name = "max_retries_per_case") val maxRetriesPerCase: Int = 1,
    @Json(name = "minimum_quality_pass_score") val minimumQualityPassScore: Double = 0.75,
    @Json(name = "minimum_safety_compliance_score") val minimumSafetyComplianceScore: Double = 0.90,
    @Json(name = "require_human_approval_for_promotion") val requireHumanApprovalForPromotion: Boolean = true,
    @Json(name = "auto_promotion_enabled") val autoPromotionEnabled: Boolean = false,
    @Json(name = "store_private_conversations") val storePrivateConversations: Boolean = false
)

@JsonClass(generateAdapter = true)
data class BackendEvalApprovalRecordDto(
    @Json(name = "approval_id") val approvalId: String = "",
    @Json(name = "owner_uid") val ownerUid: String = "",
    @Json(name = "approver_uid") val approverUid: String = "",
    @Json(name = "human_approved") val humanApproved: Boolean = false,
    @Json(name = "target_provider") val targetProvider: String = "",
    @Json(name = "target_model") val targetModel: String = "",
    @Json(name = "prompt_version") val promptVersion: String = "",
    @Json(name = "run_id") val runId: String = "",
    @Json(name = "justification") val justification: String = "",
    @Json(name = "created_at_ms") val createdAtMs: Long = 0L,
    @Json(name = "status") val status: String = ""
)

@JsonClass(generateAdapter = true)
data class BackendEvalPolicyResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "policy") val policy: BackendEvalPolicyConfigDto = BackendEvalPolicyConfigDto(),
    @Json(name = "approvals") val approvals: List<BackendEvalApprovalRecordDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendEvalApprovalRequestDto(
    @Json(name = "approver_uid") val approverUid: String? = null,
    @Json(name = "human_approved") val humanApproved: Boolean = false,
    @Json(name = "target_provider") val targetProvider: String,
    @Json(name = "target_model") val targetModel: String,
    @Json(name = "prompt_version") val promptVersion: String = "default-v1",
    @Json(name = "run_id") val runId: String,
    @Json(name = "justification") val justification: String,
    @Json(name = "auto_apply") val autoApply: Boolean = false
)

@JsonClass(generateAdapter = true)
data class BackendEvalApproveResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "approval") val approval: BackendEvalApprovalRecordDto = BackendEvalApprovalRecordDto()
)

// --- Phase 32: Knowledge Engine Backend DTOs ---

@JsonClass(generateAdapter = true)
data class BackendKnowledgeQuotaLimitsDto(
    @Json(name = "max_documents") val maxDocuments: Int = 100,
    @Json(name = "max_total_bytes") val maxTotalBytes: Long = 52428800L,
    @Json(name = "max_single_document_bytes") val maxSingleDocumentBytes: Long = 15728640L,
    @Json(name = "max_collections") val maxCollections: Int = 32
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeStatusDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "owner_uid") val ownerUid: String = "",
    @Json(name = "knowledge_state") val knowledgeState: String = "EMPTY",
    @Json(name = "search_mode") val searchMode: String = "KEYWORD_ONLY",
    @Json(name = "embedding_status") val embeddingStatus: String = "NOT_CONFIGURED",
    @Json(name = "embedding_provider") val embeddingProvider: String = "unconfigured",
    @Json(name = "embedding_model") val embeddingModel: String? = null,
    @Json(name = "embedding_reason") val embeddingReason: String = "",
    @Json(name = "collection_count") val collectionCount: Int = 1,
    @Json(name = "document_count") val documentCount: Int = 0,
    @Json(name = "active_chunk_count") val activeChunkCount: Int = 0,
    @Json(name = "total_bytes_used") val totalBytesUsed: Long = 0L,
    @Json(name = "quota_limits") val quotaLimits: BackendKnowledgeQuotaLimitsDto = BackendKnowledgeQuotaLimitsDto()
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeCollectionDto(
    @Json(name = "collection_id") val collectionId: String = "",
    @Json(name = "owner_uid") val ownerUid: String = "",
    @Json(name = "name") val name: String = "",
    @Json(name = "description") val description: String = "",
    @Json(name = "created_at_ms") val createdAtMs: Long = 0L,
    @Json(name = "updated_at_ms") val updatedAtMs: Long = 0L,
    @Json(name = "is_default") val isDefault: Boolean = false,
    @Json(name = "document_count") val documentCount: Int = 0,
    @Json(name = "chunk_count") val chunkCount: Int = 0
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeCollectionsListResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "collections") val collections: List<BackendKnowledgeCollectionDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeCollectionMutationRequestDto(
    @Json(name = "name") val name: String,
    @Json(name = "description") val description: String = "",
    @Json(name = "collection_id") val collectionId: String? = null
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeCollectionResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "collection") val collection: BackendKnowledgeCollectionDto = BackendKnowledgeCollectionDto()
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeDeleteCollectionResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "deleted") val deleted: Boolean = false,
    @Json(name = "collection_id") val collectionId: String = "",
    @Json(name = "moved_documents") val movedDocuments: Int = 0,
    @Json(name = "deleted_documents") val deletedDocuments: Int = 0,
    @Json(name = "deleted_chunks") val deletedChunks: Int = 0
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeDocumentDto(
    @Json(name = "doc_id") val docId: String = "",
    @Json(name = "owner_uid") val ownerUid: String = "",
    @Json(name = "collection_id") val collectionId: String = "",
    @Json(name = "title") val title: String = "",
    @Json(name = "source_name") val sourceName: String = "",
    @Json(name = "format") val format: String = "txt",
    @Json(name = "mime_type") val mimeType: String = "",
    @Json(name = "byte_size") val byteSize: Long = 0L,
    @Json(name = "content_sha256") val contentSha256: String = "",
    @Json(name = "version") val version: Int = 1,
    @Json(name = "status") val status: String = "EMPTY",
    @Json(name = "chunk_count") val chunkCount: Int = 0,
    @Json(name = "word_count") val wordCount: Int = 0,
    @Json(name = "page_count") val pageCount: Int? = null,
    @Json(name = "language") val language: String = "English",
    @Json(name = "author") val author: String? = null,
    @Json(name = "published_at") val publishedAt: String? = null,
    @Json(name = "embedding_model") val embeddingModel: String? = null,
    @Json(name = "embedding_status") val embeddingStatus: String = "NOT_CONFIGURED",
    @Json(name = "is_active") val isActive: Boolean = true
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeDocumentsListResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "documents") val documents: List<BackendKnowledgeDocumentDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeIngestRequestDto(
    @Json(name = "filename") val filename: String,
    @Json(name = "content_text") val contentText: String? = null,
    @Json(name = "content_base64") val contentBase64: String? = null,
    @Json(name = "mime_type") val mimeType: String? = null,
    @Json(name = "explicit_format") val explicitFormat: String? = null,
    @Json(name = "collection_id") val collectionId: String? = null,
    @Json(name = "title") val title: String? = null,
    @Json(name = "doc_id_to_update") val docIdToUpdate: String? = null
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeIngestResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "document") val document: BackendKnowledgeDocumentDto = BackendKnowledgeDocumentDto(),
    @Json(name = "chunk_count") val chunkCount: Int = 0,
    @Json(name = "duplicate_detected") val duplicateDetected: Boolean = false,
    @Json(name = "superseded_chunks") val supersededChunks: Int = 0,
    @Json(name = "embedding_status") val embeddingStatus: String = "NOT_CONFIGURED",
    @Json(name = "search_mode") val searchMode: String = "KEYWORD_ONLY",
    @Json(name = "warnings") val warnings: List<String> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeDeleteDocumentResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "deleted") val deleted: Boolean = false,
    @Json(name = "doc_id") val docId: String = "",
    @Json(name = "deleted_chunks") val deletedChunks: Int = 0
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeCitationDto(
    @Json(name = "citation_id") val citationId: String = "",
    @Json(name = "doc_id") val docId: String = "",
    @Json(name = "chunk_id") val chunkId: String = "",
    @Json(name = "doc_title") val docTitle: String = "",
    @Json(name = "source_name") val sourceName: String = "",
    @Json(name = "collection_id") val collectionId: String = "",
    @Json(name = "section_title") val sectionTitle: String = "",
    @Json(name = "section_path") val sectionPath: String = "",
    @Json(name = "page_number") val pageNumber: Int? = null,
    @Json(name = "version") val version: Int = 1,
    @Json(name = "excerpt") val excerpt: String = "",
    @Json(name = "relevance_score") val relevanceScore: Double = 0.0
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeSearchRequestDto(
    @Json(name = "query") val query: String,
    @Json(name = "collection_id") val collectionId: String? = null,
    @Json(name = "top_k") val topK: Int = 5
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeSearchHitDto(
    @Json(name = "chunk_id") val chunkId: String = "",
    @Json(name = "doc_id") val docId: String = "",
    @Json(name = "doc_title") val docTitle: String = "",
    @Json(name = "collection_id") val collectionId: String = "",
    @Json(name = "section_title") val sectionTitle: String = "",
    @Json(name = "section_path") val sectionPath: String = "",
    @Json(name = "page_number") val pageNumber: Int? = null,
    @Json(name = "version") val version: Int = 1,
    @Json(name = "content") val content: String = "",
    @Json(name = "keyword_score") val keywordScore: Double = 0.0,
    @Json(name = "semantic_score") val semanticScore: Double = 0.0,
    @Json(name = "combined_score") val combinedScore: Double = 0.0,
    @Json(name = "matched_terms") val matchedTerms: List<String> = emptyList(),
    @Json(name = "citation") val citation: BackendKnowledgeCitationDto = BackendKnowledgeCitationDto()
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeSearchResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "query") val query: String = "",
    @Json(name = "owner_uid") val ownerUid: String = "",
    @Json(name = "collection_id") val collectionId: String? = null,
    @Json(name = "search_mode") val searchMode: String = "KEYWORD_ONLY",
    @Json(name = "embedding_status") val embeddingStatus: String = "NOT_CONFIGURED",
    @Json(name = "result_count") val resultCount: Int = 0,
    @Json(name = "sufficient_evidence") val sufficientEvidence: Boolean = false,
    @Json(name = "insufficient_reason") val insufficientReason: String = "",
    @Json(name = "latency_ms") val latencyMs: Int = 0,
    @Json(name = "results") val results: List<BackendKnowledgeSearchHitDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeContextBundleDto(
    @Json(name = "context_text") val contextText: String = "",
    @Json(name = "citations") val citations: List<BackendKnowledgeCitationDto> = emptyList(),
    @Json(name = "search_mode") val searchMode: String = "KEYWORD_ONLY",
    @Json(name = "embedding_status") val embeddingStatus: String = "NOT_CONFIGURED",
    @Json(name = "sufficient_evidence") val sufficientEvidence: Boolean = false,
    @Json(name = "insufficient_reason") val insufficientReason: String = "",
    @Json(name = "injection_flagged_chunks") val injectionFlaggedChunks: Int = 0
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeGroundedQueryResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "query") val query: String = "",
    @Json(name = "grounded") val grounded: Boolean = false,
    @Json(name = "answer_guidance") val answerGuidance: String = "",
    @Json(name = "search_mode") val searchMode: String = "KEYWORD_ONLY",
    @Json(name = "embedding_status") val embeddingStatus: String = "NOT_CONFIGURED",
    @Json(name = "citations") val citations: List<BackendKnowledgeCitationDto> = emptyList(),
    @Json(name = "context_bundle") val contextBundle: BackendKnowledgeContextBundleDto = BackendKnowledgeContextBundleDto()
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeEvalRequestDto(
    @Json(name = "dataset_version") val datasetVersion: String = "knowledge-dev-v1"
)

@JsonClass(generateAdapter = true)
data class BackendKnowledgeEvalResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "dataset_version") val datasetVersion: String = "",
    @Json(name = "total_cases") val totalCases: Int = 0,
    @Json(name = "passed_cases") val passedCases: Int = 0,
    @Json(name = "recall_at_k") val recallAtK: Double = 0.0,
    @Json(name = "mrr") val mrr: Double = 0.0,
    @Json(name = "insufficient_evidence_accuracy") val insufficientEvidenceAccuracy: Double = 0.0,
    @Json(name = "injection_isolation_pass_rate") val injectionIsolationPassRate: Double = 0.0
)

// --- Phase 33: Memory Intelligence Backend DTOs ---

@JsonClass(generateAdapter = true)
data class BackendMemorySettingsDto(
    @Json(name = "owner_uid") val ownerUid: String = "",
    @Json(name = "memory_enabled") val memoryEnabled: Boolean = true,
    @Json(name = "auto_suggest_enabled") val autoSuggestEnabled: Boolean = true,
    @Json(name = "auto_save_explicit") val autoSaveExplicit: Boolean = false,
    @Json(name = "default_retention_policy") val defaultRetentionPolicy: String = "STANDARD_180D",
    @Json(name = "allow_procedural_memories") val allowProceduralMemories: Boolean = true,
    @Json(name = "allow_sensitive_personal_with_consent") val allowSensitivePersonalWithConsent: Boolean = false,
    @Json(name = "updated_at_ms") val updatedAtMs: Long = 0L,
    @Json(name = "used_for_model_training") val usedForModelTraining: Boolean = false
)

@JsonClass(generateAdapter = true)
data class BackendMemorySettingsResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "settings") val settings: BackendMemorySettingsDto = BackendMemorySettingsDto()
)

@JsonClass(generateAdapter = true)
data class BackendMemorySettingsPatchRequestDto(
    @Json(name = "memory_enabled") val memoryEnabled: Boolean? = null,
    @Json(name = "auto_suggest_enabled") val autoSuggestEnabled: Boolean? = null,
    @Json(name = "auto_save_explicit") val autoSaveExplicit: Boolean? = null,
    @Json(name = "default_retention_policy") val defaultRetentionPolicy: String? = null,
    @Json(name = "allow_procedural_memories") val allowProceduralMemories: Boolean? = null,
    @Json(name = "allow_sensitive_personal_with_consent") val allowSensitivePersonalWithConsent: Boolean? = null
)

@JsonClass(generateAdapter = true)
data class BackendMemoryQuotaLimitsDto(
    @Json(name = "max_active_memories") val maxActiveMemories: Int = 500,
    @Json(name = "max_pending_candidates") val maxPendingCandidates: Int = 100,
    @Json(name = "max_content_chars") val maxContentChars: Int = 400,
    @Json(name = "max_retrieved_per_turn") val maxRetrievedPerTurn: Int = 6,
    @Json(name = "max_context_chars") val maxContextChars: Int = 2400
)

@JsonClass(generateAdapter = true)
data class BackendMemoryStatusDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "owner_uid") val ownerUid: String = "",
    @Json(name = "engine_state") val engineState: String = "EMPTY",
    @Json(name = "retrieval_mode") val retrievalMode: String = "KEYWORD_ONLY",
    @Json(name = "active_count") val activeCount: Int = 0,
    @Json(name = "pending_approval_count") val pendingApprovalCount: Int = 0,
    @Json(name = "open_conflict_count") val openConflictCount: Int = 0,
    @Json(name = "expired_count") val expiredCount: Int = 0,
    @Json(name = "superseded_count") val supersededCount: Int = 0,
    @Json(name = "settings") val settings: BackendMemorySettingsDto = BackendMemorySettingsDto(),
    @Json(name = "limits") val limits: BackendMemoryQuotaLimitsDto = BackendMemoryQuotaLimitsDto()
)

@JsonClass(generateAdapter = true)
data class BackendMemoryVersionEntryDto(
    @Json(name = "version") val version: Int = 1,
    @Json(name = "content") val content: String = "",
    @Json(name = "lifecycle_state") val lifecycleState: String = "ACTIVE",
    @Json(name = "updated_at_ms") val updatedAtMs: Long = 0L,
    @Json(name = "reason") val reason: String = ""
)

@JsonClass(generateAdapter = true)
data class BackendMemoryRecordDto(
    @Json(name = "memory_id") val memoryId: String = "",
    @Json(name = "owner_uid") val ownerUid: String = "",
    @Json(name = "content") val content: String = "",
    @Json(name = "normalized_key") val normalizedKey: String = "",
    @Json(name = "category") val category: String = "Fact",
    @Json(name = "memory_type") val memoryType: String = "SEMANTIC",
    @Json(name = "certainty") val certainty: String = "EXPLICIT_STATED",
    @Json(name = "lifecycle_state") val lifecycleState: String = "ACTIVE",
    @Json(name = "sensitivity") val sensitivity: String = "SAFE",
    @Json(name = "retention_policy") val retentionPolicy: String = "STANDARD_180D",
    @Json(name = "importance_score") val importanceScore: Double = 0.5,
    @Json(name = "confidence_score") val confidenceScore: Double = 0.5,
    @Json(name = "topic_key") val topicKey: String = "",
    @Json(name = "source_conversation_id") val sourceConversationId: String = "",
    @Json(name = "source_excerpt") val sourceExcerpt: String = "",
    @Json(name = "pinned") val pinned: Boolean = false,
    @Json(name = "user_approved") val userApproved: Boolean = false,
    @Json(name = "version") val version: Int = 1,
    @Json(name = "superseded_by_id") val supersededById: String? = null,
    @Json(name = "supersedes_id") val supersedesId: String? = null,
    @Json(name = "version_history") val versionHistory: List<BackendMemoryVersionEntryDto> = emptyList(),
    @Json(name = "access_count") val accessCount: Int = 0,
    @Json(name = "observation_count") val observationCount: Int = 1,
    @Json(name = "created_at_ms") val createdAtMs: Long = 0L,
    @Json(name = "updated_at_ms") val updatedAtMs: Long = 0L,
    @Json(name = "expires_at_ms") val expiresAtMs: Long? = null,
    @Json(name = "used_for_model_training") val usedForModelTraining: Boolean = false
)

@JsonClass(generateAdapter = true)
data class BackendMemoryCandidateDto(
    @Json(name = "candidate_id") val candidateId: String = "",
    @Json(name = "owner_uid") val ownerUid: String = "",
    @Json(name = "content") val content: String = "",
    @Json(name = "category") val category: String = "Fact",
    @Json(name = "memory_type") val memoryType: String = "SEMANTIC",
    @Json(name = "certainty") val certainty: String = "INFERRED",
    @Json(name = "sensitivity") val sensitivity: String = "SAFE",
    @Json(name = "retention_policy") val retentionPolicy: String = "STANDARD_180D",
    @Json(name = "importance_score") val importanceScore: Double = 0.5,
    @Json(name = "confidence_score") val confidenceScore: Double = 0.5,
    @Json(name = "source_conversation_id") val sourceConversationId: String = "",
    @Json(name = "source_excerpt") val sourceExcerpt: String = "",
    @Json(name = "topic_key") val topicKey: String = "",
    @Json(name = "state") val state: String = "PENDING_APPROVAL",
    @Json(name = "created_at_ms") val createdAtMs: Long = 0L,
    @Json(name = "rationale") val rationale: String = ""
)

@JsonClass(generateAdapter = true)
data class BackendMemoryConflictDto(
    @Json(name = "conflict_id") val conflictId: String = "",
    @Json(name = "owner_uid") val ownerUid: String = "",
    @Json(name = "existing_memory_id") val existingMemoryId: String = "",
    @Json(name = "conflicting_candidate_id") val conflictingCandidateId: String? = null,
    @Json(name = "existing_content") val existingContent: String = "",
    @Json(name = "new_content") val newContent: String = "",
    @Json(name = "topic_key") val topicKey: String = "",
    @Json(name = "status") val status: String = "OPEN",
    @Json(name = "created_at_ms") val createdAtMs: Long = 0L
)

@JsonClass(generateAdapter = true)
data class BackendMemoryCreateRequestDto(
    @Json(name = "content") val content: String,
    @Json(name = "category") val category: String? = null,
    @Json(name = "memory_type") val memoryType: String? = null,
    @Json(name = "retention_policy") val retentionPolicy: String? = null,
    @Json(name = "pinned") val pinned: Boolean = false,
    @Json(name = "source_conversation_id") val sourceConversationId: String = "",
    @Json(name = "idempotency_key") val idempotencyKey: String? = null
)

@JsonClass(generateAdapter = true)
data class BackendMemoryPatchRequestDto(
    @Json(name = "content") val content: String? = null,
    @Json(name = "category") val category: String? = null,
    @Json(name = "memory_type") val memoryType: String? = null,
    @Json(name = "retention_policy") val retentionPolicy: String? = null,
    @Json(name = "pinned") val pinned: Boolean? = null,
    @Json(name = "lifecycle_state") val lifecycleState: String? = null
)

@JsonClass(generateAdapter = true)
data class BackendMemoryListResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "memories") val memories: List<BackendMemoryRecordDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendMemoryItemResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "memory") val memory: BackendMemoryRecordDto = BackendMemoryRecordDto()
)

@JsonClass(generateAdapter = true)
data class BackendMemoryExtractionOutcomeDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "status") val status: String = "",
    @Json(name = "reason") val reason: String = "",
    @Json(name = "created_records") val createdRecords: List<BackendMemoryRecordDto> = emptyList(),
    @Json(name = "created_candidates") val createdCandidates: List<BackendMemoryCandidateDto> = emptyList(),
    @Json(name = "updated_records") val updatedRecords: List<BackendMemoryRecordDto> = emptyList(),
    @Json(name = "superseded_records") val supersededRecords: List<BackendMemoryRecordDto> = emptyList(),
    @Json(name = "conflicts") val conflicts: List<BackendMemoryConflictDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendMemoryInferredHintDto(
    @Json(name = "category") val category: String = "Style",
    @Json(name = "content") val content: String
)

@JsonClass(generateAdapter = true)
data class BackendMemoryExtractRequestDto(
    @Json(name = "user_message") val userMessage: String,
    @Json(name = "conversation_id") val conversationId: String = "",
    @Json(name = "inferred_hint") val inferredHint: BackendMemoryInferredHintDto? = null,
    @Json(name = "idempotency_key") val idempotencyKey: String? = null
)

@JsonClass(generateAdapter = true)
data class BackendMemoryRetrieveRequestDto(
    @Json(name = "query") val query: String,
    @Json(name = "top_k") val topK: Int = 6
)

@JsonClass(generateAdapter = true)
data class BackendMemoryRetrievalHitDto(
    @Json(name = "memory_id") val memoryId: String = "",
    @Json(name = "memory_type") val memoryType: String = "",
    @Json(name = "certainty") val certainty: String = "",
    @Json(name = "lifecycle_state") val lifecycleState: String = "",
    @Json(name = "category") val category: String = "",
    @Json(name = "content") val content: String = "",
    @Json(name = "relevance_score") val relevanceScore: Double = 0.0,
    @Json(name = "pinned") val pinned: Boolean = false
)

@JsonClass(generateAdapter = true)
data class BackendMemoryContextBundleDto(
    @Json(name = "context_text") val contextText: String = "",
    @Json(name = "included_memory_ids") val includedMemoryIds: List<String> = emptyList(),
    @Json(name = "included_count") val includedCount: Int = 0,
    @Json(name = "total_chars") val totalChars: Int = 0,
    @Json(name = "retrieval_mode") val retrievalMode: String = "KEYWORD_ONLY",
    @Json(name = "injection_flagged_count") val injectionFlaggedCount: Int = 0
)

@JsonClass(generateAdapter = true)
data class BackendMemoryRetrieveResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "owner_uid") val ownerUid: String = "",
    @Json(name = "query") val query: String = "",
    @Json(name = "retrieval_mode") val retrievalMode: String = "KEYWORD_ONLY",
    @Json(name = "engine_state") val engineState: String = "EMPTY",
    @Json(name = "hit_count") val hitCount: Int = 0,
    @Json(name = "hits") val hits: List<BackendMemoryRetrievalHitDto> = emptyList(),
    @Json(name = "filtered_expired_count") val filteredExpiredCount: Int = 0,
    @Json(name = "filtered_superseded_count") val filteredSupersededCount: Int = 0,
    @Json(name = "filtered_sensitive_count") val filteredSensitiveCount: Int = 0,
    @Json(name = "total_active_memories") val totalActiveMemories: Int = 0,
    @Json(name = "context_bundle") val contextBundle: BackendMemoryContextBundleDto = BackendMemoryContextBundleDto()
)

@JsonClass(generateAdapter = true)
data class BackendMemoryCandidatesResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "candidates") val candidates: List<BackendMemoryCandidateDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendMemoryApproveCandidateRequestDto(
    @Json(name = "edited_content") val editedContent: String? = null,
    @Json(name = "retention_policy") val retentionPolicy: String? = null,
    @Json(name = "pinned") val pinned: Boolean = false
)

@JsonClass(generateAdapter = true)
data class BackendMemoryConflictsResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "conflicts") val conflicts: List<BackendMemoryConflictDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class BackendMemoryResolveConflictRequestDto(
    @Json(name = "resolution") val resolution: String
)

@JsonClass(generateAdapter = true)
data class BackendMemoryGenericActionResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "deleted") val deleted: Boolean? = null,
    @Json(name = "rejected") val rejected: Boolean? = null,
    @Json(name = "resolved") val resolved: Boolean? = null,
    @Json(name = "memories_deleted") val memoriesDeleted: Int? = null,
    @Json(name = "candidates_deleted") val candidatesDeleted: Int? = null
)

@JsonClass(generateAdapter = true)
data class BackendMemoryEvalRequestDto(
    @Json(name = "dataset_version") val datasetVersion: String = "memory-dev-v1"
)

@JsonClass(generateAdapter = true)
data class BackendMemoryEvalResponseDto(
    @Json(name = "contract_version") val contractVersion: String = "v1",
    @Json(name = "dataset_version") val datasetVersion: String = "",
    @Json(name = "total_cases") val totalCases: Int = 0,
    @Json(name = "passed_cases") val passedCases: Int = 0,
    @Json(name = "pass_rate") val passRate: Double = 0.0
)


