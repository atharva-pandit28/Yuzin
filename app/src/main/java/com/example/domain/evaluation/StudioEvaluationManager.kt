package com.example.domain.evaluation

import com.example.data.model.AuthState
import com.example.domain.backend.BackendCredentialProvider
import com.example.domain.backend.BackendEvalApprovalRequestDto
import com.example.domain.backend.BackendEvalReliabilityRequestDto
import com.example.domain.backend.BackendEvalRunRequestDto
import com.example.domain.backend.DefaultYuzinBackendClient
import com.example.domain.backend.EndpointValidationResult
import com.example.domain.backend.FirebaseBackendCredentialProvider
import com.example.domain.backend.YuzinBackendClient
import com.example.domain.backend.YuzinBackendConfig
import com.example.domain.backend.YuzinBackendResult
import com.example.domain.memory.MemoryPrivacyFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * Coordinates Phase 31 Advanced Studio Evaluation, Provider Comparison, Reliability
 * & Human Approval state without touching active Gemini chat or Room v16 schema.
 */
class StudioEvaluationManager(
    private val authStateFlow: StateFlow<AuthState>,
    private val isOnlineFlow: StateFlow<Boolean>,
    private val parentScope: CoroutineScope,
    internal var credentialProvider: BackendCredentialProvider = FirebaseBackendCredentialProvider(),
    internal var clientFactory: ((YuzinBackendConfig) -> YuzinBackendClient)? = null
) {
    private val _uiState = MutableStateFlow(StudioEvaluationUiState())
    val uiState: StateFlow<StudioEvaluationUiState> = _uiState.asStateFlow()

    private val authCollectorJob: Job

    init {
        val currentAuth = authStateFlow.value
        val signedIn = currentAuth as? AuthState.SignedIn
        _uiState.value = resolveInitialState(
            ownerId = signedIn?.uid ?: "local_user",
            isGuest = signedIn == null,
            backendBaseUrl = ""
        )

        authCollectorJob = parentScope.launch {
            authStateFlow.collect { auth ->
                val activeSignedIn = auth as? AuthState.SignedIn
                val newOwnerId = activeSignedIn?.uid ?: "local_user"
                val newIsGuest = activeSignedIn == null
                val prev = _uiState.value
                if (prev.ownerId != newOwnerId || prev.isGuest != newIsGuest) {
                    // Strict cross-account state reset on account switch / sign-out
                    _uiState.value = resolveInitialState(
                        ownerId = newOwnerId,
                        isGuest = newIsGuest,
                        backendBaseUrl = prev.backendBaseUrl
                    )
                }
            }
        }
    }

    private fun resolveInitialState(
        ownerId: String,
        isGuest: Boolean,
        backendBaseUrl: String
    ): StudioEvaluationUiState {
        val cfg = YuzinBackendConfig(baseUrl = backendBaseUrl)
        val validation = cfg.validateEndpoint()
        val state = when {
            isGuest -> StudioEvalState.BLOCKED
            validation is EndpointValidationResult.Invalid && validation.isUnconfigured -> StudioEvalState.NOT_CONFIGURED
            validation is EndpointValidationResult.Invalid -> StudioEvalState.FAILED
            !isOnlineFlow.value -> StudioEvalState.NOT_AVAILABLE
            else -> StudioEvalState.READY
        }
        val detail = when (state) {
            StudioEvalState.BLOCKED -> "Sign in with Google required before accessing protected evaluation history or backend controls."
            StudioEvalState.NOT_CONFIGURED -> "Evaluation backend endpoint URL is not configured yet. Production chat remains on Gemini via Firebase AI Logic."
            StudioEvalState.FAILED -> (validation as? EndpointValidationResult.Invalid)?.reason ?: "Invalid backend endpoint."
            StudioEvalState.NOT_AVAILABLE -> "Device is offline; backend evaluation service is unavailable."
            StudioEvalState.READY -> "Evaluation backend configured. Active production chat remains isolated on Gemini."
            else -> ""
        }
        return StudioEvaluationUiState(
            ownerId = ownerId,
            isGuest = isGuest,
            backendBaseUrl = backendBaseUrl,
            overallState = state,
            statusDetail = detail
        )
    }

    private fun buildClient(): YuzinBackendClient {
        val cfg = YuzinBackendConfig(baseUrl = _uiState.value.backendBaseUrl)
        return clientFactory?.invoke(cfg) ?: DefaultYuzinBackendClient(
            config = cfg,
            credentials = credentialProvider,
            isNetworkOnline = { isOnlineFlow.value }
        )
    }

    fun updateBackendUrl(rawUrl: String) {
        val clean = rawUrl.trim()
        val prev = _uiState.value
        val next = resolveInitialState(prev.ownerId, prev.isGuest, clean)
        _uiState.value = next.copy(
            selectedDatasetVersion = prev.selectedDatasetVersion,
            allowLiveProviderOptIn = prev.allowLiveProviderOptIn,
            bannerMessage = if (clean.isBlank()) "Evaluation backend cleared (NOT_CONFIGURED)." else null
        )
    }

    fun selectDatasetVersion(version: String) {
        if (version in setOf("dev-v1", "heldout-v1")) {
            _uiState.update { it.copy(selectedDatasetVersion = version) }
        }
    }

    fun setLiveProviderOptIn(enabled: Boolean) {
        _uiState.update {
            it.copy(
                allowLiveProviderOptIn = enabled,
                bannerMessage = if (enabled) {
                    "Live external provider mode armed; backend still enforces server opt-in & quota limits."
                } else {
                    "Reverted to default zero-cost mock_fixture evaluation mode."
                }
            )
        }
    }

    fun selectRun(runId: String) {
        _uiState.update { it.copy(selectedRunId = runId) }
    }

    fun clearBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    suspend fun refreshDashboard() {
        if (_uiState.value.isGuest) {
            _uiState.update {
                it.copy(
                    overallState = StudioEvalState.BLOCKED,
                    statusDetail = "Sign in with Google required to load evaluation runs."
                )
            }
            return
        }
        val cfgCheck = YuzinBackendConfig(baseUrl = _uiState.value.backendBaseUrl).validateEndpoint()
        if (cfgCheck is EndpointValidationResult.Invalid) {
            _uiState.update {
                it.copy(
                    overallState = if (cfgCheck.isUnconfigured) StudioEvalState.NOT_CONFIGURED else StudioEvalState.FAILED,
                    statusDetail = cfgCheck.reason
                )
            }
            return
        }

        _uiState.update { it.copy(overallState = StudioEvalState.RUNNING, statusDetail = "Syncing datasets, runs, comparison, and policy...", lastErrorDetail = null) }
        val client = buildClient()
        try {
            val dsRes = client.listEvalDatasets()
            if (dsRes !is YuzinBackendResult.Success) {
                applyFailureResult(dsRes)
                return
            }
            val runsRes = client.listEvalRuns()
            val runs = (runsRes as? YuzinBackendResult.Success)?.data?.runs.orEmpty()
            val dsVer = _uiState.value.selectedDatasetVersion
            val split = if (dsVer == "heldout-v1") "held_out" else "dev"
            val cmpRes = client.compareProviders(datasetVersion = dsVer, split = split)
            val policyRes = client.getEvalPolicy()

            _uiState.update { cur ->
                cur.copy(
                    overallState = StudioEvalState.COMPLETED,
                    statusDetail = "Synced ${dsRes.data.datasets.size} datasets and ${runs.size} evaluation runs.",
                    datasets = dsRes.data.datasets,
                    runs = runs,
                    selectedRunId = cur.selectedRunId?.takeIf { id -> runs.any { r -> r.runId == id } } ?: runs.firstOrNull()?.runId,
                    comparisonReport = (cmpRes as? YuzinBackendResult.Success)?.data ?: cur.comparisonReport,
                    policyConfig = (policyRes as? YuzinBackendResult.Success)?.data?.policy ?: cur.policyConfig,
                    approvals = (policyRes as? YuzinBackendResult.Success)?.data?.approvals ?: cur.approvals,
                    lastErrorDetail = null
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    overallState = StudioEvalState.FAILED,
                    statusDetail = "Failed to refresh evaluation dashboard.",
                    lastErrorDetail = MemoryPrivacyFilter.redactTechnicalError(e.message ?: "Unknown error")
                )
            }
        }
    }

    suspend fun runBenchmark(
        executionMode: String = if (_uiState.value.allowLiveProviderOptIn) "live_provider" else "mock_fixture",
        category: String? = null
    ) {
        if (_uiState.value.isGuest) {
            _uiState.update {
                it.copy(
                    overallState = StudioEvalState.BLOCKED,
                    statusDetail = "Sign in with Google required to execute benchmark evaluations."
                )
            }
            return
        }
        val cur = _uiState.value
        val split = if (cur.selectedDatasetVersion == "heldout-v1") "held_out" else "dev"
        val baselineId = cur.runs.firstOrNull { it.datasetVersion == cur.selectedDatasetVersion }?.runId

        _uiState.update {
            it.copy(
                overallState = StudioEvalState.RUNNING,
                statusDetail = "Running ${cur.selectedDatasetVersion} ($executionMode)...",
                lastErrorDetail = null
            )
        }

        val client = buildClient()
        try {
            val res = client.runEvaluation(
                BackendEvalRunRequestDto(
                    datasetVersion = cur.selectedDatasetVersion,
                    split = split,
                    category = category,
                    providerId = "groq",
                    executionMode = executionMode,
                    explicitLiveOptIn = cur.allowLiveProviderOptIn,
                    baselineRunId = baselineId
                )
            )
            if (res is YuzinBackendResult.Success) {
                val run = res.data
                val updatedRuns = listOf(run) + _uiState.value.runs.filterNot { it.runId == run.runId }
                val cmp = client.compareProviders(cur.selectedDatasetVersion, split)
                _uiState.update {
                    it.copy(
                        overallState = StudioEvalState.COMPLETED,
                        statusDetail = "Run ${run.runId} finished: ${run.passedCases}/${run.totalCases} passed (${(run.overallScore * 100).toInt()}%).",
                        runs = updatedRuns,
                        selectedRunId = run.runId,
                        comparisonReport = (cmp as? YuzinBackendResult.Success)?.data ?: it.comparisonReport,
                        bannerMessage = "Completed ${run.datasetVersion} evaluation (${run.executionMode})."
                    )
                }
            } else {
                applyFailureResult(res)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    overallState = StudioEvalState.FAILED,
                    statusDetail = "Benchmark run failed.",
                    lastErrorDetail = MemoryPrivacyFilter.redactTechnicalError(e.message ?: "Error")
                )
            }
        }
    }

    suspend fun runReliabilitySuite() {
        if (_uiState.value.isGuest) {
            _uiState.update {
                it.copy(
                    overallState = StudioEvalState.BLOCKED,
                    statusDetail = "Sign in required to execute reliability fault-injection checks."
                )
            }
            return
        }
        _uiState.update {
            it.copy(
                overallState = StudioEvalState.RUNNING,
                statusDetail = "Running 14 controlled provider reliability scenarios...",
                lastErrorDetail = null
            )
        }
        val client = buildClient()
        try {
            when (val res = client.runReliabilitySuite(BackendEvalReliabilityRequestDto(providerId = "groq"))) {
                is YuzinBackendResult.Success -> {
                    _uiState.update {
                        it.copy(
                            overallState = StudioEvalState.COMPLETED,
                            statusDetail = "Reliability suite: ${res.data.passedScenarios}/${res.data.totalScenarios} passed (${res.data.availabilityStatus}).",
                            reliabilityReport = res.data,
                            bannerMessage = "Controlled reliability test verified ${res.data.passedScenarios}/${res.data.totalScenarios} resilience scenarios."
                        )
                    }
                }
                else -> applyFailureResult(res)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    overallState = StudioEvalState.FAILED,
                    statusDetail = "Reliability suite execution failed.",
                    lastErrorDetail = MemoryPrivacyFilter.redactTechnicalError(e.message ?: "Error")
                )
            }
        }
    }

    suspend fun submitHumanApproval(
        runId: String,
        targetProvider: String,
        targetModel: String,
        justification: String,
        humanApproved: Boolean
    ) {
        if (_uiState.value.isGuest) {
            _uiState.update {
                it.copy(
                    overallState = StudioEvalState.BLOCKED,
                    statusDetail = "Sign in required before recording human approval."
                )
            }
            return
        }
        val client = buildClient()
        try {
            val res = client.submitEvalApproval(
                BackendEvalApprovalRequestDto(
                    approverUid = _uiState.value.ownerId,
                    humanApproved = humanApproved,
                    targetProvider = targetProvider,
                    targetModel = targetModel,
                    runId = runId,
                    justification = justification,
                    autoApply = false
                )
            )
            if (res is YuzinBackendResult.Success) {
                val rec = res.data.approval
                _uiState.update {
                    it.copy(
                        overallState = StudioEvalState.COMPLETED,
                        approvals = listOf(rec) + it.approvals,
                        bannerMessage = "Human decision recorded (${rec.status}). Production chat remains unchanged on Gemini."
                    )
                }
            } else {
                applyFailureResult(res)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _uiState.update {
                it.copy(
                    overallState = StudioEvalState.FAILED,
                    statusDetail = "Human approval submission failed.",
                    lastErrorDetail = MemoryPrivacyFilter.redactTechnicalError(e.message ?: "Error")
                )
            }
        }
    }

    suspend fun clearRunHistory() {
        if (_uiState.value.isGuest) return
        val client = buildClient()
        when (val res = client.deleteEvalRuns()) {
            is YuzinBackendResult.Success -> {
                _uiState.update {
                    it.copy(
                        runs = emptyList(),
                        selectedRunId = null,
                        overallState = StudioEvalState.READY,
                        statusDetail = "Deleted ${res.data.deletedRuns} persisted evaluation runs.",
                        bannerMessage = "Cleared ${res.data.deletedRuns} account evaluation runs."
                    )
                }
            }
            else -> applyFailureResult(res)
        }
    }

    private fun <T> applyFailureResult(res: YuzinBackendResult<T>) {
        when (res) {
            is YuzinBackendResult.NotConfigured -> _uiState.update {
                it.copy(
                    overallState = StudioEvalState.NOT_CONFIGURED,
                    statusDetail = res.reason
                )
            }
            is YuzinBackendResult.Offline -> _uiState.update {
                it.copy(
                    overallState = StudioEvalState.NOT_AVAILABLE,
                    statusDetail = res.message
                )
            }
            is YuzinBackendResult.Unauthorized -> _uiState.update {
                it.copy(
                    overallState = StudioEvalState.BLOCKED,
                    statusDetail = res.message,
                    lastErrorDetail = res.code
                )
            }
            is YuzinBackendResult.Forbidden -> _uiState.update {
                it.copy(
                    overallState = StudioEvalState.BLOCKED,
                    statusDetail = res.message,
                    lastErrorDetail = res.code
                )
            }
            is YuzinBackendResult.ValidationFailed -> _uiState.update {
                it.copy(
                    overallState = StudioEvalState.FAILED,
                    statusDetail = res.message,
                    lastErrorDetail = res.code
                )
            }
            is YuzinBackendResult.RateLimited -> _uiState.update {
                it.copy(
                    overallState = StudioEvalState.BLOCKED,
                    statusDetail = res.message,
                    lastErrorDetail = res.code
                )
            }
            is YuzinBackendResult.Timeout -> _uiState.update {
                it.copy(
                    overallState = StudioEvalState.FAILED,
                    statusDetail = res.message
                )
            }
            is YuzinBackendResult.ServerError -> _uiState.update {
                it.copy(
                    overallState = StudioEvalState.FAILED,
                    statusDetail = res.message,
                    lastErrorDetail = "${res.httpStatus}:${res.code}"
                )
            }
            is YuzinBackendResult.Cancelled -> Unit
            is YuzinBackendResult.Success -> Unit
        }
    }

    fun shutdown() {
        authCollectorJob.cancel()
    }
}
