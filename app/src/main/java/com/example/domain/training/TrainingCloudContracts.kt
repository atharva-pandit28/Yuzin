package com.example.domain.training

/**
 * Provider-independent cloud backend contracts.
 * Implementations can target Cloud Run, Vertex AI, GKE, or self-hosted endpoints
 * without tying Android UI/domain code to a single vendor.
 */

sealed interface CloudBackendCallResult<out T> {
    data class Success<T>(val data: T) : CloudBackendCallResult<T>
    data class NotConfigured(val reason: String) : CloudBackendCallResult<Nothing>
    data class Unauthorized(val reason: String) : CloudBackendCallResult<Nothing>
    data class OfflineOrDisconnected(val reason: String) : CloudBackendCallResult<Nothing>
    data class Error(val message: String, val httpCode: Int? = null) : CloudBackendCallResult<Nothing>
}

data class SignedUploadTicket(
    val ticketId: String,
    val uploadUrl: String,
    val objectUri: String,
    val expiresAtMillis: Long,
    val maxBytes: Long
)

data class WorkerProbeResult(
    val status: TrainingLabCheckStatus,
    val workerConfigured: Boolean,
    val detail: String,
    val guidance: String = ""
)

data class WorkerSubmissionResult(
    val accepted: Boolean,
    val targetStatus: TrainingJobStatus,
    val message: String,
    val remoteJobRef: String? = null
)

interface TrainingCloudBackendClient {
    suspend fun checkHealth(config: CloudInfraEndpointConfig): TrainingLabDiagnosticCheck
    suspend fun registerDatasetRemote(uid: String, dataset: DatasetRecord): CloudBackendCallResult<DatasetRecord>
    suspend fun registerModelRemote(uid: String, model: RegisteredModelRecord): CloudBackendCallResult<RegisteredModelRecord>
}

interface ObjectStorageProvider {
    suspend fun probeStorage(config: CloudInfraEndpointConfig): TrainingLabDiagnosticCheck
    suspend fun requestSignedUploadUrl(
        uid: String,
        datasetId: String,
        fileName: String,
        mimeType: String,
        fileSizeBytes: Long,
        checksumSha256: String,
        config: CloudInfraEndpointConfig
    ): CloudBackendCallResult<SignedUploadTicket>
}

interface TrainingWorkerProvider {
    suspend fun probeWorker(config: CloudInfraEndpointConfig): WorkerProbeResult
    suspend fun submitJob(
        uid: String,
        job: TrainingJobRecord,
        config: CloudInfraEndpointConfig
    ): WorkerSubmissionResult
    suspend fun cancelJob(
        uid: String,
        jobId: String,
        config: CloudInfraEndpointConfig
    ): WorkerSubmissionResult
}

interface EvaluationRunner {
    suspend fun runRetrievalEvaluation(
        querySamples: List<Pair<String, String>>,
        languageCode: String = "English"
    ): ModelEvaluationSummary
}

/**
 * Default truthful backend client when no Cloud Run / orchestrator endpoint is deployed.
 * Never fakes live connectivity.
 */
class UnconfiguredTrainingCloudBackendClient : TrainingCloudBackendClient {
    override suspend fun checkHealth(config: CloudInfraEndpointConfig): TrainingLabDiagnosticCheck {
        return if (!config.hasBackendUrl) {
            TrainingLabDiagnosticCheck(
                id = "training_backend",
                title = "Backend Availability",
                status = TrainingLabCheckStatus.NOT_CONFIGURED,
                summary = "No Cloud Run orchestrator URL configured",
                guidance = "Deploy Cloud Run control API (see docs/TRAINING_LAB_CLOUD_ARCHITECTURE.md) and enter its HTTPS URL."
            )
        } else {
            TrainingLabDiagnosticCheck(
                id = "training_backend",
                title = "Backend Availability",
                status = TrainingLabCheckStatus.DISCONNECTED,
                summary = "Endpoint URL saved, but no live HTTP client attached in Phase 24 local build",
                guidance = "Attach authenticated Cloud Run client transport after deploying the orchestrator service."
            )
        }
    }

    override suspend fun registerDatasetRemote(uid: String, dataset: DatasetRecord): CloudBackendCallResult<DatasetRecord> =
        CloudBackendCallResult.NotConfigured("Cloud Training Backend URL is not configured yet.")

    override suspend fun registerModelRemote(uid: String, model: RegisteredModelRecord): CloudBackendCallResult<RegisteredModelRecord> =
        CloudBackendCallResult.NotConfigured("Cloud Training Backend URL is not configured yet.")
}

class UnconfiguredObjectStorageProvider : ObjectStorageProvider {
    override suspend fun probeStorage(config: CloudInfraEndpointConfig): TrainingLabDiagnosticCheck {
        return if (!config.hasStorageBucket) {
            TrainingLabDiagnosticCheck(
                id = "training_storage",
                title = "Storage Connectivity",
                status = TrainingLabCheckStatus.NOT_CONFIGURED,
                summary = "No GCS / object storage bucket configured",
                guidance = "Provision a private GCS bucket with V4 Signed URL support and uniform bucket-level access."
            )
        } else {
            TrainingLabDiagnosticCheck(
                id = "training_storage",
                title = "Storage Connectivity",
                status = TrainingLabCheckStatus.DISCONNECTED,
                summary = "Bucket configured locally; backend signer required for live object transfers",
                guidance = "Connect Cloud Run Signed-URL endpoint to verify bucket access."
            )
        }
    }

    override suspend fun requestSignedUploadUrl(
        uid: String,
        datasetId: String,
        fileName: String,
        mimeType: String,
        fileSizeBytes: Long,
        checksumSha256: String,
        config: CloudInfraEndpointConfig
    ): CloudBackendCallResult<SignedUploadTicket> =
        CloudBackendCallResult.NotConfigured("Object storage signed-URL backend is not configured.")
}

/**
 * Default truthful GPU Worker provider.
 * Always transitions submitted training jobs to WORKER_NOT_CONFIGURED instead of simulating fake training.
 */
class UnconfiguredCloudTrainingWorkerProvider : TrainingWorkerProvider {
    override suspend fun probeWorker(config: CloudInfraEndpointConfig): WorkerProbeResult {
        return if (!config.hasWorkerEndpoint) {
            WorkerProbeResult(
                status = TrainingLabCheckStatus.NOT_CONFIGURED,
                workerConfigured = false,
                detail = "No GPU training worker configured (Cloud Run GPU / Vertex / Modal / RunPod)",
                guidance = "Attach a worker endpoint and enable training execution before launching GPU jobs."
            )
        } else {
            WorkerProbeResult(
                status = TrainingLabCheckStatus.DISCONNECTED,
                workerConfigured = false,
                detail = "Worker endpoint URL set locally, live dispatch adapter not yet connected",
                guidance = "Deploy the PEFT/QLoRA container and verify Cloud Tasks authentication."
            )
        }
    }

    override suspend fun submitJob(
        uid: String,
        job: TrainingJobRecord,
        config: CloudInfraEndpointConfig
    ): WorkerSubmissionResult {
        return WorkerSubmissionResult(
            accepted = false,
            targetStatus = TrainingJobStatus.WORKER_NOT_CONFIGURED,
            message = "WORKER_NOT_CONFIGURED: No live GPU training worker is deployed or connected. Job metadata was persisted without running compute or incurring cloud charges."
        )
    }

    override suspend fun cancelJob(
        uid: String,
        jobId: String,
        config: CloudInfraEndpointConfig
    ): WorkerSubmissionResult {
        return WorkerSubmissionResult(
            accepted = true,
            targetStatus = TrainingJobStatus.CANCELLED,
            message = "Job cancelled cleanly in Training Lab registry."
        )
    }
}

/**
 * Prepares metadata, structural validation, and dry-run chunk estimation for Phase 25 ingestion.
 * Never claims binary PDF/DOCX extraction is complete on-device without a worker.
 */
object DatasetIngestionPreparer {

    fun prepare(
        format: DatasetFormat,
        sampleText: String,
        fileSizeBytes: Long,
        overlapRatio: Float = 0f
    ): IngestionPreparationMetadata {
        val hasSensitive = TrainingSecurityPolicy.let {
            sampleText.isNotBlank() && com.example.domain.memory.MemoryPrivacyFilter.containsSensitiveData(sampleText)
        }
        val estimatedChunks = when {
            sampleText.isNotBlank() -> ((sampleText.length / 800) + 1).coerceAtLeast(1)
            fileSizeBytes > 0L -> ((fileSizeBytes / 2048L).toInt()).coerceAtLeast(1)
            else -> 0
        }
        val parserStrategy = when (format) {
            DatasetFormat.JSONL -> "Streaming JSONL record reader (instruction/input/output keys)"
            DatasetFormat.JSON -> "Structured JSON object/array validator"
            DatasetFormat.CSV -> "Header-validated RFC-4180 CSV parser"
            DatasetFormat.MARKDOWN -> "Heading-aware Markdown semantic splitter"
            DatasetFormat.HTML -> "Sanitized HTML text/heading/table/meta extractor"
            DatasetFormat.TXT -> "Paragraph/sentence sliding-window chunker"
            DatasetFormat.PDF -> "Server-side PDF layout + OCR extraction required (metadata validated)"
            DatasetFormat.DOCX -> "Server-side DOCX OOXML parser required (metadata validated)"
        }
        val readyForPhase25 = !hasSensitive && format.supportsLocalTextPreview
        val note = when {
            hasSensitive -> "Blocked: sensitive patterns detected during pre-ingestion scan."
            !format.supportsLocalTextPreview -> "Queued for Phase 25 cloud extraction pipeline (${format.name} binary format)."
            else -> "Ready for Phase 25 RAG indexing and semantic deduplication."
        }
        return IngestionPreparationMetadata(
            parserStrategy = parserStrategy,
            estimatedChunkCount = estimatedChunks,
            overlapRatioWithOfflineKnowledge = overlapRatio.coerceIn(0f, 1f),
            piiScanPassed = !hasSensitive,
            readyForPhase25Indexing = readyForPhase25,
            notes = note
        )
    }
}
