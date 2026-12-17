package com.example.domain.teachercouncil

import com.example.domain.orchestration.ProviderRuntimeState

enum class DatasetCurationCategory(val wireName: String, val displayLabel: String) {
    GENERAL_CONVERSATION("general_conversation", "General Conversation"),
    REASONING("reasoning", "Reasoning"),
    CODING("coding", "Coding"),
    RESEARCH("research", "Research"),
    KNOWLEDGE_RETRIEVAL("knowledge_retrieval", "Knowledge Retrieval"),
    MEMORY_AWARE_ASSISTANCE("memory_aware_assistance", "Memory-Aware Assistance"),
    EMOTIONAL_INTELLIGENCE("emotional_intelligence", "Emotional Intelligence"),
    HINDI("hindi", "Hindi"),
    ENGLISH("english", "English"),
    HINGLISH("hinglish", "Hinglish"),
    TOOL_PLANNING("tool_planning", "Tool Planning"),
    INSTRUCTION_FOLLOWING("instruction_following", "Instruction Following"),
    SAFETY_REFUSAL("safety_refusal", "Safety & Refusal")
}

enum class CandidateQualityStatus(val label: String) {
    PENDING("Pending"),
    UNDER_REVIEW("Under Review"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    NEEDS_CORRECTION("Needs Correction"),
    DUPLICATE("Duplicate"),
    QUARANTINED("Quarantined")
}

enum class ModelPromotionState(val label: String) {
    EXPERIMENTAL("Experimental"),
    EVALUATING("Evaluating"),
    EVALUATION_PASSED("Evaluation Passed"),
    AWAITING_HUMAN_APPROVAL("Awaiting Human Approval"),
    APPROVED("Approved"),
    REJECTED("Rejected"),
    DEPLOYED("Deployed"),
    ROLLED_BACK("Rolled Back")
}

enum class SchedulerRunState(val label: String) {
    DISABLED("Disabled"),
    IDLE("Idle"),
    RUNNING("Running"),
    PAUSED("Paused"),
    BUDGET_EXHAUSTED("Budget Exhausted"),
    FAILED("Failed")
}

data class TeacherAdapterStatusUi(
    val teacherId: String,
    val providerId: String,
    val displayName: String,
    val runtimeState: ProviderRuntimeState,
    val statusReason: String,
    val defaultModelId: String,
    val specializations: List<String>,
    val requiresSeparateApiCredits: Boolean = true,
    val subscriptionDisclaimer: String =
        "Consumer ChatGPT/Claude subscriptions do NOT grant API access or credits; keys live server-side only."
)

data class TeacherClaimFindingUi(
    val claimText: String,
    val findingType: String,
    val verificationStatus: String,
    val supportingTeachers: List<String>
)

data class TeacherComparisonUi(
    val comparisonId: String,
    val prompt: String,
    val recommendedTeacherId: String?,
    val majorityIsNotTruthEnforced: Boolean = true,
    val unresolvedUncertainty: Boolean,
    val agreementRatio: Float,
    val findings: List<TeacherClaimFindingUi>,
    val summary: String
)

data class CuratedCandidateUi(
    val candidateId: String,
    val ownerUid: String,
    val datasetVersion: String,
    val category: DatasetCurationCategory,
    val language: String,
    val promptText: String,
    val targetResponse: String,
    val sourceTeacherId: String,
    val teacherAttribution: List<String>,
    val licenseLabel: String,
    val contentHash: String,
    val qualityStatus: CandidateQualityStatus,
    val qualityScore: Float,
    val humanReviewed: Boolean,
    val reviewerUid: String? = null,
    val rejectionReason: String? = null
)

data class ExperimentSummaryUi(
    val experimentId: String,
    val ownerUid: String,
    val name: String,
    val baseModelId: String,
    val baseModelVersion: String,
    val datasetVersion: String,
    val trainingMethod: String,
    val statusLabel: String,
    val approvedExampleCount: Int,
    val estimatedCostUsd: Double,
    val maxBudgetUsd: Double,
    val baselineScore: Double? = null,
    val candidateScore: Double? = null,
    val scoreDelta: Double? = null,
    val workerConfigured: Boolean = false,
    val statusReason: String
)

data class ModelRegistryUi(
    val modelArtifactId: String,
    val modelVersion: String,
    val ownerUid: String,
    val baseModelId: String,
    val experimentId: String,
    val datasetVersion: String,
    val evalReportId: String?,
    val evalScore: Double?,
    val safetyPassed: Boolean,
    val promotionState: ModelPromotionState,
    val deploymentTarget: String,
    val regressionPassed: Boolean = false,
    val humanApproved: Boolean = false,
    val approverUid: String? = null,
    val approvalNote: String? = null,
    val auditTrail: List<String> = emptyList()
)

data class DailySchedulerStatusUi(
    val enabled: Boolean = false,
    val paused: Boolean = false,
    val workerConfigured: Boolean = false,
    val backgroundWorkerActive: Boolean = false,
    val lifecycleState: SchedulerRunState = SchedulerRunState.DISABLED,
    val scheduleTimeUtc: String = "02:00 UTC",
    val maxTeacherRequestsPerRun: Int = 6,
    val dailySpendCeilingUsd: Double = 1.00,
    val lastReportStatus: String = "NOT_RUN",
    val lastCandidatesGenerated: Int = 0,
    val lastKnowledgeUpdatesProposed: Int = 0,
    val lastWeightUpdatesExecuted: Int = 0,
    val lastSummaryNote: String = "Scheduler disabled by default. Enable on backend to run daily learning cycles."
)

data class TeacherBudgetPolicyUi(
    val dailyBudgetUsd: Double = 1.50,
    val monthlyBudgetUsd: Double = 25.00,
    val maxDailyRequests: Int = 20,
    val dailyRequestsUsed: Int = 0,
    val dailySpendUsd: Double = 0.0,
    val allowPrivateConversationLearning: Boolean = false,
    val allowAutoTopUp: Boolean = false
)

data class TeacherCouncilEvalReportUi(
    val datasetVersion: String,
    val totalScenarios: Int,
    val passedScenarios: Int,
    val allPassed: Boolean,
    val summaryText: String
)

data class TeacherCouncilDiagnosticsSnapshot(
    val ownerUid: String = "local_user",
    val productionChatProvider: String = "gemini",
    val activeProductionTransport: String = "Firebase AI Logic",
    val automaticSwitchingAllowed: Boolean = false,
    val autoPromotionDisabled: Boolean = true,
    val privateConversationsExcludedByDefault: Boolean = true,
    val teachers: List<TeacherAdapterStatusUi> = emptyList(),
    val activeComparison: TeacherComparisonUi? = null,
    val candidates: List<CuratedCandidateUi> = emptyList(),
    val experiments: List<ExperimentSummaryUi> = emptyList(),
    val models: List<ModelRegistryUi> = emptyList(),
    val schedulerStatus: DailySchedulerStatusUi = DailySchedulerStatusUi(),
    val budgetPolicy: TeacherBudgetPolicyUi = TeacherBudgetPolicyUi(),
    val lastEvaluationReport: TeacherCouncilEvalReportUi? = null,
    val recentRedactedAuditNotes: List<String> = emptyList(),
    val lastActionMessage: String? = null
)
