package com.example.domain.training

/**
 * Supported dataset file formats for Training Lab registration and Phase 25 ingestion preparation.
 */
enum class DatasetFormat(
    val extension: String,
    val mimeType: String,
    val supportsLocalTextPreview: Boolean
) {
    PDF("pdf", "application/pdf", false),
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document", false),
    HTML("html", "text/html", true),
    TXT("txt", "text/plain", true),
    CSV("csv", "text/csv", true),
    JSON("json", "application/json", true),
    JSONL("jsonl", "application/x-ndjson", true),
    MARKDOWN("md", "text/markdown", true);

    companion object {
        fun fromExtensionOrMime(extensionOrName: String, mimeType: String? = null): DatasetFormat? {
            val cleanExt = extensionOrName.substringAfterLast('.', extensionOrName).trim().lowercase()
            if (cleanExt == "htm" || cleanExt == "xhtml") return HTML
            entries.firstOrNull { it.extension == cleanExt || it.name.lowercase() == cleanExt }?.let { return it }
            val cleanMime = mimeType?.trim()?.lowercase()?.substringBefore(';')?.trim().orEmpty()
            if (cleanMime == "application/xhtml+xml") return HTML
            return entries.firstOrNull { it.mimeType == cleanMime }
        }
    }
}

enum class DatasetType(val displayName: String) {
    CURATED_KNOWLEDGE("Curated Knowledge"),
    INSTRUCTION_SFT("Instruction / SFT"),
    CONVERSATION_OPTIN("Conversation (Opt-In)"),
    REASONING_TRACE("Reasoning Traces"),
    EVALUATION_BENCHMARK("Evaluation Benchmark"),
    RAG_CORPUS("RAG / Document Corpus")
}

enum class PrivacyClassification(val label: String, val requiresExplicitConsent: Boolean) {
    PUBLIC_OPEN("Public / Open License", false),
    INTERNAL_NON_PII("Internal (Scrubbed Non-PII)", false),
    PRIVATE_OPT_IN_CONVERSATION("Private Conversation (Explicit Opt-In)", true),
    RESTRICTED_PII_BLOCKED("Restricted PII (Blocked from Training)", true)
}

enum class DatasetLifecycleStatus(val label: String) {
    IMPORTED("Imported"),
    VALIDATING("Validating"),
    VALIDATED("Validated"),
    REJECTED("Rejected"),
    APPROVED("Approved"),
    ARCHIVED("Archived")
}

data class DatasetVersionRef(
    val datasetId: String,
    val version: String
)

data class IngestionPreparationMetadata(
    val parserStrategy: String,
    val estimatedChunkCount: Int = 0,
    val overlapRatioWithOfflineKnowledge: Float = 0f,
    val piiScanPassed: Boolean = false,
    val readyForPhase25Indexing: Boolean = false,
    val notes: String = ""
)

data class DatasetRecord(
    val id: String,
    val name: String,
    val description: String,
    val ownerId: String,
    val subject: String,
    val domain: String,
    val datasetType: DatasetType,
    val language: String,
    val source: String,
    val provenance: String,
    val license: String,
    val fileFormat: DatasetFormat,
    val storageReference: String,
    val fileSizeBytes: Long,
    val recordCount: Int,
    val version: String,
    val checksumSha256: String,
    val privacyClassification: PrivacyClassification,
    val validationStatus: String,
    val validationNotes: String = "",
    val lifecycleStatus: DatasetLifecycleStatus,
    val privateConversationOptInConfirmed: Boolean = false,
    val ingestionPreparation: IngestionPreparationMetadata? = null,
    val createdAt: Long,
    val updatedAt: Long
)

enum class ModelFormat(val label: String) {
    SAFETENSORS("Safetensors"),
    GGUF("GGUF (Quantized)"),
    ONNX("ONNX Runtime"),
    PYTORCH_BIN("PyTorch Weights"),
    API_MANAGED("Cloud API Managed")
}

enum class FineTuningMethod(val label: String) {
    NONE_BASE("Base Pretrained Weights"),
    SFT("Supervised Fine-Tuning (SFT)"),
    LORA("LoRA Adapter"),
    QLORA("QLoRA (4-bit Quantized LoRA)"),
    CONTINUED_PRETRAINING("Continued Pretraining"),
    EVALUATION_ONLY("Evaluation Only")
}

enum class ModelLifecycleStatus(val label: String) {
    REGISTERED("Registered"),
    VALIDATING("Validating"),
    READY("Ready"),
    TRAINING("Training"),
    EVALUATING("Evaluating"),
    DEPLOYED("Deployed"),
    ARCHIVED("Archived"),
    FAILED("Failed")
}

data class ModelEvaluationSummary(
    val evalId: String,
    val modelId: String,
    val modelVersion: String,
    val benchmarkName: String,
    val accuracyScore: Double? = null,
    val reasoningScore: Double? = null,
    val retrievalPrecisionAt3: Double? = null,
    val hallucinationRate: Double? = null,
    val latencyP50Ms: Long? = null,
    val safetyPassRate: Double? = null,
    val evaluatedAt: Long = System.currentTimeMillis(),
    val notes: String = "",
    val isRealRun: Boolean = false
)

data class RegisteredModelRecord(
    val modelId: String,
    val name: String,
    val provider: String,
    val architecture: String,
    val parameterCount: String,
    val modelFormat: ModelFormat,
    val quantization: String,
    val contextWindow: Int,
    val supportedLanguages: List<String>,
    val license: String,
    val sourceRepository: String,
    val version: String,
    val parentModelId: String? = null,
    val parentModelVersion: String? = null,
    val trainingDatasetRefs: List<DatasetVersionRef> = emptyList(),
    val fineTuningMethod: FineTuningMethod = FineTuningMethod.NONE_BASE,
    val evaluationResults: List<ModelEvaluationSummary> = emptyList(),
    val deploymentEndpointRef: String = "",
    val lifecycleStatus: ModelLifecycleStatus = ModelLifecycleStatus.REGISTERED,
    val ownerId: String = "local_user",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

enum class TrainingJobStatus(val label: String, val isTerminal: Boolean) {
    DRAFT("Draft", false),
    AWAITING_CONFIRMATION("Awaiting Cost Confirmation", false),
    QUEUED("Queued", false),
    WORKER_NOT_CONFIGURED("Worker Not Configured", true),
    PROVISIONING_GPU("Provisioning GPU", false),
    RUNNING("Running", false),
    EVALUATING("Evaluating", false),
    COMPLETED("Completed", true),
    CANCELLED("Cancelled", true),
    FAILED("Failed", true)
}

enum class GpuHardwareProfile(
    val displayName: String,
    val vramGb: Int,
    val estimatedHourlyUsd: Double
) {
    CPU_EVAL_ONLY("CPU Evaluation Worker (No GPU)", 0, 0.06),
    T4_16GB("NVIDIA T4 (16 GB VRAM, Spot)", 16, 0.35),
    L4_24GB("NVIDIA L4 (24 GB VRAM, Spot)", 24, 0.65),
    A10G_24GB("NVIDIA A10G (24 GB VRAM)", 24, 1.10),
    A100_40GB("NVIDIA A100 (40 GB VRAM)", 40, 2.90),
    H100_80GB("NVIDIA H100 (80 GB VRAM)", 80, 5.50)
}

data class TrainingHyperparameters(
    val learningRate: Double = 2e-4,
    val epochs: Int = 2,
    val batchSize: Int = 4,
    val gradientAccumulationSteps: Int = 4,
    val loraRank: Int = 16,
    val loraAlpha: Int = 32,
    val loraDropout: Double = 0.05,
    val maxSequenceLength: Int = 2048,
    val warmupRatio: Double = 0.05,
    val quantizationBits: Int = 4
)

data class TrainingJobRecord(
    val jobId: String,
    val jobName: String,
    val ownerId: String,
    val baseModelId: String,
    val baseModelVersion: String,
    val datasetRefs: List<DatasetVersionRef>,
    val trainingMethod: FineTuningMethod,
    val hyperparameters: TrainingHyperparameters,
    val hardwareProfile: GpuHardwareProfile,
    val estimatedDurationMinutes: Int,
    val estimatedCostUsd: Double,
    val actualCostUsd: Double? = null,
    val actualBillingSource: String = "NONE",
    val status: TrainingJobStatus,
    val statusReason: String,
    val workerEndpointConfigured: Boolean = false,
    val logs: List<String> = emptyList(),
    val outputArtifactRef: String = "",
    val outputModelVersion: String = "",
    val evaluationResult: ModelEvaluationSummary? = null,
    val userConfirmedBillableAction: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val startedAt: Long? = null,
    val completedAt: Long? = null
)

data class TrainingBudgetPolicy(
    val ownerId: String = "local_user",
    val trainingExecutionEnabled: Boolean = false,
    val monthlyBudgetUsd: Double = 50.0,
    val monthlySpentUsd: Double = 0.0,
    val perJobSpendLimitUsd: Double = 15.0,
    val maxGpuDurationMinutes: Int = 120,
    val maxConcurrentJobs: Int = 1,
    val jobTimeoutMinutes: Int = 180,
    val requireExplicitBillableConfirmation: Boolean = true,
    val allowPrivateConversationTrainingOptIn: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

enum class TrainingRole(val displayName: String) {
    GUEST_READ_ONLY("Guest (Read-Only)"),
    USER_OWNER("Signed-In Owner"),
    LAB_ADMIN("Lab Administrator")
}

enum class AuditOutcome {
    ALLOWED,
    DENIED,
    FAILED
}

data class TrainingAuditEvent(
    val eventId: String,
    val actorUid: String,
    val actorRole: TrainingRole,
    val action: String,
    val targetType: String,
    val targetId: String,
    val outcome: AuditOutcome,
    val reason: String,
    val timestampMillis: Long
)

enum class TrainingLabCheckStatus(val displayLabel: String) {
    CONNECTED("CONNECTED"),
    DISCONNECTED("DISCONNECTED"),
    NOT_CONFIGURED("NOT_CONFIGURED"),
    UNAUTHORIZED("UNAUTHORIZED"),
    DEGRADED("DEGRADED"),
    ERROR("ERROR")
}

data class TrainingLabDiagnosticCheck(
    val id: String,
    val title: String,
    val status: TrainingLabCheckStatus,
    val summary: String,
    val guidance: String = ""
)

data class CloudInfraEndpointConfig(
    val backendApiBaseUrl: String = "",
    val objectStorageBucket: String = "",
    val gpuWorkerEndpointUrl: String = "",
    val jobQueueName: String = "",
    val lastProbeAtMillis: Long? = null
) {
    val hasBackendUrl: Boolean get() = backendApiBaseUrl.startsWith("https://")
    val hasStorageBucket: Boolean get() = objectStorageBucket.isNotBlank()
    val hasWorkerEndpoint: Boolean get() = gpuWorkerEndpointUrl.startsWith("https://")
    val hasJobQueue: Boolean get() = jobQueueName.isNotBlank()
}

data class CloudInfraMonitorSnapshot(
    val config: CloudInfraEndpointConfig = CloudInfraEndpointConfig(),
    val checks: List<TrainingLabDiagnosticCheck> = emptyList(),
    val lastCheckedAtMillis: Long = System.currentTimeMillis(),
    val overallStatus: TrainingLabCheckStatus = TrainingLabCheckStatus.NOT_CONFIGURED
)

data class TrainingLabOverviewMetrics(
    val datasetCount: Int = 0,
    val approvedDatasetCount: Int = 0,
    val modelCount: Int = 0,
    val deployedModelCount: Int = 0,
    val activeJobCount: Int = 0,
    val completedJobCount: Int = 0,
    val failedOrUnconfiguredJobCount: Int = 0,
    val localMetadataBytes: Long = 0L,
    val evaluatedModelsCount: Int = 0,
    val actualSpentUsd: Double = 0.0,
    val monthlyBudgetUsd: Double = 50.0,
    val infraHealth: TrainingLabCheckStatus = TrainingLabCheckStatus.NOT_CONFIGURED
)
