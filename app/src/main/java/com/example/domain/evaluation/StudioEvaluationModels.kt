package com.example.domain.evaluation

import com.example.domain.backend.BackendEvalApprovalRecordDto
import com.example.domain.backend.BackendEvalComparisonReportDto
import com.example.domain.backend.BackendEvalDatasetInfoDto
import com.example.domain.backend.BackendEvalPolicyConfigDto
import com.example.domain.backend.BackendEvalReliabilityReportDto
import com.example.domain.backend.BackendEvalRunDto

enum class StudioEvalState(val label: String) {
    NOT_CONFIGURED("Not configured"),
    NOT_AVAILABLE("Not available"),
    READY("Ready"),
    RUNNING("Running"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    BLOCKED("Blocked")
}

data class StudioEvaluationUiState(
    val ownerId: String = "local_user",
    val isGuest: Boolean = true,
    val backendBaseUrl: String = "",
    val overallState: StudioEvalState = StudioEvalState.BLOCKED,
    val statusDetail: String = "Sign in with Google and configure an evaluation backend endpoint to run Studio benchmarks.",
    val selectedDatasetVersion: String = "dev-v1",
    val allowLiveProviderOptIn: Boolean = false,
    val datasets: List<BackendEvalDatasetInfoDto> = emptyList(),
    val runs: List<BackendEvalRunDto> = emptyList(),
    val selectedRunId: String? = null,
    val reliabilityReport: BackendEvalReliabilityReportDto? = null,
    val comparisonReport: BackendEvalComparisonReportDto? = null,
    val policyConfig: BackendEvalPolicyConfigDto? = null,
    val approvals: List<BackendEvalApprovalRecordDto> = emptyList(),
    val bannerMessage: String? = null,
    val lastErrorDetail: String? = null
) {
    val selectedRun: BackendEvalRunDto?
        get() = runs.firstOrNull { it.runId == selectedRunId } ?: runs.firstOrNull()
}
