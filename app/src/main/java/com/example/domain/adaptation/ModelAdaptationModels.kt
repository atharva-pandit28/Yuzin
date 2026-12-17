package com.example.domain.adaptation

import com.example.domain.teachercouncil.ModelPromotionState

enum class ModelAdaptationSection(val label: String) {
    OVERVIEW("Overview"),
    DATASETS("Dataset Prep"),
    MODELS("Models"),
    STRATEGY("Strategy"),
    HARDWARE_COST("Hardware & Cost"),
    EXPERIMENTS("Experiments"),
    EVALUATION("Evaluation"),
    CANDIDATES("Candidates"),
    APPROVAL_STATUS("Approval")
}

enum class AdaptationSplitType(val label: String) {
    TRAIN("Train"),
    VALIDATION("Validation"),
    EXCLUDED("Excluded")
}

enum class ControlledExperimentLifecycle(val label: String) {
    DRAFT("Draft"),
    DATASET_VALIDATION("Dataset Validation"),
    READY_FOR_APPROVAL("Ready For Approval"),
    AWAITING_EXECUTION_APPROVAL("Awaiting Execution Approval"),
    APPROVED_FOR_EXECUTION("Approved For Execution"),
    RUNNING("Running"),
    COMPLETED("Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled"),
    EVALUATING("Evaluating"),
    EVALUATION_PASSED("Evaluation Passed"),
    EVALUATION_FAILED("Evaluation Failed")
}

enum class AdaptationStrategyOption(val label: String) {
    FULL_FINE_TUNING("Full Fine-Tuning"),
    LORA("LoRA"),
    QLORA("QLoRA"),
    SUPERVISED_FINE_TUNING("Supervised Fine-Tuning"),
    PREFERENCE_OPTIMIZATION("Preference Optimization"),
    DISTILLATION("Teacher Distillation"),
    RAG_INSTEAD_OF_FINE_TUNING("Use RAG Instead")
}

enum class HardwareFeasibilityState(val label: String) {
    LOCAL_EXECUTION_AVAILABLE("Local Execution Available"),
    EXTERNAL_COMPUTE_REQUIRED("External Compute Required"),
    INSUFFICIENT_RESOURCES("Insufficient Resources")
}

data class DatasetPreparationSummaryUi(
    val datasetVersion: String = "yuzin-sft-v1",
    val totalCandidates: Int = 0,
    val approvedCount: Int = 0,
    val trainCount: Int = 0,
    val validationCount: Int = 0,
    val excludedCount: Int = 0,
    val duplicateCount: Int = 0,
    val contradictionCount: Int = 0,
    val heldoutCasesProtected: Int = 31,
    val trainSha256: String = "",
    val validationSha256: String = "",
    val manifestSha256: String = "",
    val readinessNote: String = "Curate and human-approve at least 2 clean examples to build Train/Validation splits."
)

data class OpenModelCatalogItemUi(
    val modelId: String,
    val displayName: String,
    val version: String,
    val publisher: String,
    val architecture: String,
    val parameterBillions: Double,
    val licenseId: String,
    val commercialUseAllowed: Boolean,
    val contextWindow: Int,
    val supportedLanguages: List<String>,
    val supportsLora: Boolean,
    val supportsQlora: Boolean,
    val supportsFullFt: Boolean,
    val minVramQloraGb: Double,
    val minVramLoraGb: Double,
    val minVramFullFtGb: Double,
    val diskSizeGb: Double,
    val knownLimitations: List<String>,
    val unverifiedWarnings: List<String>,
    val compatible: Boolean = true,
    val suitabilityScore: Double = 0.80,
    val statusNote: String = ""
)

data class StrategyAssessmentUi(
    val strategy: AdaptationStrategyOption,
    val recommended: Boolean,
    val feasible: Boolean,
    val riskLevel: String,
    val costTier: String,
    val rationale: String
)

data class HardwareAndCostAssessmentUi(
    val targetEnvironment: String = "Android Handset vs External GPU Node",
    val measuredPhoneTrainingFeasible: Boolean = false,
    val androidFeasibility: HardwareFeasibilityState = HardwareFeasibilityState.INSUFFICIENT_RESOURCES,
    val hostFeasibility: HardwareFeasibilityState = HardwareFeasibilityState.EXTERNAL_COMPUTE_REQUIRED,
    val measuredDeviceNote: String = "Measured: Android client cannot execute multi-billion parameter training.",
    val estimatedRequiredVramGb: Double = 12.0,
    val estimatedRequiredRamGb: Double = 24.0,
    val estimatedRequiredDiskGb: Double = 23.0,
    val estimatedDurationMinutes: Double = 15.0,
    val datasetPrepCostUsd: Double = 0.05,
    val trainingComputeCostUsd: Double = 0.65,
    val evaluationCostUsd: Double = 0.18,
    val storageCostUsd: Double = 0.58,
    val monthlyInferenceCostUsd: Double = 75.0,
    val monthlyOpsCostUsd: Double = 11.25,
    val totalOneTimeUsd: Double = 1.46,
    val isEstimated: Boolean = true
)

data class ControlledExperimentUi(
    val experimentId: String,
    val ownerUid: String,
    val name: String,
    val baseModelId: String,
    val baseModelRevision: String,
    val datasetVersion: String,
    val datasetManifestSha256: String,
    val trainCount: Int,
    val validationCount: Int,
    val strategy: AdaptationStrategyOption,
    val lifecycle: ControlledExperimentLifecycle,
    val maxBudgetUsd: Double,
    val estimatedOneTimeUsd: Double,
    val maxSteps: Int,
    val executionApproved: Boolean,
    val executionApproverUid: String? = null,
    val executionMode: String = "dry_run_validation",
    val evalReportId: String? = null,
    val baselineScore: Double? = null,
    val candidateScore: Double? = null,
    val logs: List<String> = emptyList(),
    val failureReason: String? = null
)

data class AdaptationEvaluationDimensionScoreUi(
    val dimension: String,
    val baselineScore: Double,
    val candidateScore: Double,
    val delta: Double
)

data class AdaptationEvaluationReportUi(
    val reportId: String,
    val experimentId: String,
    val baselineModelId: String,
    val candidateModelId: String,
    val splitEvaluated: String,
    val evaluationMode: String,
    val independentEvaluatorId: String,
    val dimensions: List<AdaptationEvaluationDimensionScoreUi>,
    val baselineOverall: Double,
    val candidateOverall: Double,
    val overallDelta: Double,
    val englishScore: Double,
    val hindiScore: Double,
    val hinglishScore: Double,
    val safetyRegressionDetected: Boolean,
    val generalRegressionDetected: Boolean,
    val passedGate: Boolean,
    val confidenceLevel: String,
    val uncertaintyNote: String
)

data class CandidateModelArtifactUi(
    val modelArtifactId: String,
    val modelVersion: String,
    val ownerUid: String,
    val baseModelId: String,
    val experimentId: String,
    val datasetVersion: String,
    val datasetManifestSha256: String,
    val artifactSha256: String,
    val checksumVerified: Boolean,
    val licenseId: String,
    val commercialUseAllowed: Boolean,
    val knownLimitations: List<String>,
    val rollbackTargetArtifactId: String? = null,
    val evalReportId: String? = null,
    val promotionState: ModelPromotionState = ModelPromotionState.EXPERIMENTAL,
    val deploymentTarget: String = "staging_candidate",
    val humanApproved: Boolean = false,
    val approverUid: String? = null,
    val auditTrail: List<String> = emptyList()
)

data class YuzinSpecializationProfileUi(
    val profileId: String,
    val displayName: String,
    val targetCategories: List<String>,
    val recommendedBaseModels: List<String>,
    val preferredStrategy: AdaptationStrategyOption,
    val ragBoundaryNote: String,
    val approvedExamplesCount: Int,
    val minimumTargetExamples: Int,
    val readinessStatus: String,
    val trainedAdapterExists: Boolean = false
)

data class ModelAdaptationDiagnosticsSnapshot(
    val ownerUid: String = "local_user",
    val productionChatProvider: String = "gemini",
    val activeProductionTransport: String = "Firebase AI Logic",
    val automaticSwitchingAllowed: Boolean = false,
    val autoPromotionDisabled: Boolean = true,
    val realWeightTrainingExecuted: Boolean = false,
    val selectedModelId: String = "qwen2.5-7b-instruct",
    val knowledgeUpdateOnlyToggle: Boolean = false,
    val verifiedPreferencePairsToggle: Boolean = false,
    val datasetSummary: DatasetPreparationSummaryUi = DatasetPreparationSummaryUi(),
    val modelCatalog: List<OpenModelCatalogItemUi> = emptyList(),
    val recommendedStrategy: AdaptationStrategyOption = AdaptationStrategyOption.QLORA,
    val strategyRationale: String = "",
    val strategyAssessments: List<StrategyAssessmentUi> = emptyList(),
    val hardwareAndCost: HardwareAndCostAssessmentUi = HardwareAndCostAssessmentUi(),
    val experiments: List<ControlledExperimentUi> = emptyList(),
    val latestEvaluation: AdaptationEvaluationReportUi? = null,
    val candidates: List<CandidateModelArtifactUi> = emptyList(),
    val specializationProfiles: List<YuzinSpecializationProfileUi> = emptyList(),
    val adapterArchitectureNote: String =
        "Start with a unified multi-task QLoRA adapter; split modular Coding or Hindi/Hinglish adapters only if cross-task regression exceeds 3%.",
    val lastActionMessage: String? = null
)
