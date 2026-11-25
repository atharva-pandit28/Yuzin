package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.domain.training.AuditOutcome
import com.example.domain.training.DatasetFormat
import com.example.domain.training.DatasetLifecycleStatus
import com.example.domain.training.DatasetRecord
import com.example.domain.training.DatasetType
import com.example.domain.training.DatasetVersionRef
import com.example.domain.training.FineTuningMethod
import com.example.domain.training.GpuHardwareProfile
import com.example.domain.training.IngestionPreparationMetadata
import com.example.domain.training.ModelEvaluationSummary
import com.example.domain.training.ModelFormat
import com.example.domain.training.ModelLifecycleStatus
import com.example.domain.training.PrivacyClassification
import com.example.domain.training.RegisteredModelRecord
import com.example.domain.training.TrainingAuditEvent
import com.example.domain.training.TrainingBudgetPolicy
import com.example.domain.training.TrainingHyperparameters
import com.example.domain.training.TrainingJobRecord
import com.example.domain.training.TrainingJobStatus
import com.example.domain.training.TrainingRole
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "training_datasets")
data class TrainingDatasetEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val ownerId: String,
    val subject: String,
    val domain: String,
    val datasetType: String,
    val language: String,
    val source: String,
    val provenance: String,
    val license: String,
    val fileFormat: String,
    val storageReference: String,
    val fileSizeBytes: Long,
    val recordCount: Int,
    val version: String,
    val checksumSha256: String,
    val privacyClassification: String,
    val validationStatus: String,
    val validationNotes: String,
    val lifecycleStatus: String,
    val privateConversationOptInConfirmed: Boolean,
    val ingestionPreparationJson: String,
    val createdAt: Long,
    val updatedAt: Long,
    val syncStatus: String = SyncRecordStatus.LOCAL_ONLY
) {
    fun toDomain(): DatasetRecord {
        val prep = ingestionPreparationJson.takeIf { it.isNotBlank() }?.let { raw ->
            try {
                val obj = JSONObject(raw)
                IngestionPreparationMetadata(
                    parserStrategy = obj.optString("parserStrategy", ""),
                    estimatedChunkCount = obj.optInt("estimatedChunkCount", 0),
                    overlapRatioWithOfflineKnowledge = obj.optDouble("overlapRatioWithOfflineKnowledge", 0.0).toFloat(),
                    piiScanPassed = obj.optBoolean("piiScanPassed", false),
                    readyForPhase25Indexing = obj.optBoolean("readyForPhase25Indexing", false),
                    notes = obj.optString("notes", "")
                )
            } catch (_: Exception) {
                null
            }
        }
        return DatasetRecord(
            id = id,
            name = name,
            description = description,
            ownerId = ownerId,
            subject = subject,
            domain = domain,
            datasetType = runCatching { DatasetType.valueOf(datasetType) }.getOrDefault(DatasetType.CURATED_KNOWLEDGE),
            language = language,
            source = source,
            provenance = provenance,
            license = license,
            fileFormat = runCatching { DatasetFormat.valueOf(fileFormat) }.getOrDefault(DatasetFormat.JSONL),
            storageReference = storageReference,
            fileSizeBytes = fileSizeBytes,
            recordCount = recordCount,
            version = version,
            checksumSha256 = checksumSha256,
            privacyClassification = runCatching { PrivacyClassification.valueOf(privacyClassification) }
                .getOrDefault(PrivacyClassification.INTERNAL_NON_PII),
            validationStatus = validationStatus,
            validationNotes = validationNotes,
            lifecycleStatus = runCatching { DatasetLifecycleStatus.valueOf(lifecycleStatus) }
                .getOrDefault(DatasetLifecycleStatus.IMPORTED),
            privateConversationOptInConfirmed = privateConversationOptInConfirmed,
            ingestionPreparation = prep,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    companion object {
        fun fromDomain(record: DatasetRecord, syncStatus: String = SyncRecordStatus.LOCAL_ONLY): TrainingDatasetEntity {
            val prepJson = record.ingestionPreparation?.let { prep ->
                JSONObject().apply {
                    put("parserStrategy", prep.parserStrategy)
                    put("estimatedChunkCount", prep.estimatedChunkCount)
                    put("overlapRatioWithOfflineKnowledge", prep.overlapRatioWithOfflineKnowledge.toDouble())
                    put("piiScanPassed", prep.piiScanPassed)
                    put("readyForPhase25Indexing", prep.readyForPhase25Indexing)
                    put("notes", prep.notes)
                }.toString()
            }.orEmpty()
            return TrainingDatasetEntity(
                id = record.id,
                name = record.name,
                description = record.description,
                ownerId = record.ownerId,
                subject = record.subject,
                domain = record.domain,
                datasetType = record.datasetType.name,
                language = record.language,
                source = record.source,
                provenance = record.provenance,
                license = record.license,
                fileFormat = record.fileFormat.name,
                storageReference = record.storageReference,
                fileSizeBytes = record.fileSizeBytes,
                recordCount = record.recordCount,
                version = record.version,
                checksumSha256 = record.checksumSha256,
                privacyClassification = record.privacyClassification.name,
                validationStatus = record.validationStatus,
                validationNotes = record.validationNotes,
                lifecycleStatus = record.lifecycleStatus.name,
                privateConversationOptInConfirmed = record.privateConversationOptInConfirmed,
                ingestionPreparationJson = prepJson,
                createdAt = record.createdAt,
                updatedAt = record.updatedAt,
                syncStatus = syncStatus
            )
        }
    }
}

@Entity(tableName = "training_models")
data class RegisteredModelEntity(
    @PrimaryKey val modelKey: String, // "$modelId@$version"
    val modelId: String,
    val name: String,
    val provider: String,
    val architecture: String,
    val parameterCount: String,
    val modelFormat: String,
    val quantization: String,
    val contextWindow: Int,
    val supportedLanguagesJson: String,
    val license: String,
    val sourceRepository: String,
    val version: String,
    val parentModelId: String?,
    val parentModelVersion: String?,
    val trainingDatasetRefsJson: String,
    val fineTuningMethod: String,
    val evaluationResultsJson: String,
    val deploymentEndpointRef: String,
    val lifecycleStatus: String,
    val ownerId: String,
    val createdAt: Long,
    val updatedAt: Long,
    val syncStatus: String = SyncRecordStatus.LOCAL_ONLY
) {
    fun toDomain(): RegisteredModelRecord = RegisteredModelRecord(
        modelId = modelId,
        name = name,
        provider = provider,
        architecture = architecture,
        parameterCount = parameterCount,
        modelFormat = runCatching { ModelFormat.valueOf(modelFormat) }.getOrDefault(ModelFormat.SAFETENSORS),
        quantization = quantization,
        contextWindow = contextWindow,
        supportedLanguages = TrainingEntityJson.decodeStringList(supportedLanguagesJson),
        license = license,
        sourceRepository = sourceRepository,
        version = version,
        parentModelId = parentModelId,
        parentModelVersion = parentModelVersion,
        trainingDatasetRefs = TrainingEntityJson.decodeDatasetRefs(trainingDatasetRefsJson),
        fineTuningMethod = runCatching { FineTuningMethod.valueOf(fineTuningMethod) }.getOrDefault(FineTuningMethod.NONE_BASE),
        evaluationResults = TrainingEntityJson.decodeEvaluations(evaluationResultsJson),
        deploymentEndpointRef = deploymentEndpointRef,
        lifecycleStatus = runCatching { ModelLifecycleStatus.valueOf(lifecycleStatus) }.getOrDefault(ModelLifecycleStatus.REGISTERED),
        ownerId = ownerId,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    companion object {
        fun keyFor(modelId: String, version: String): String = "${modelId.trim()}@${version.trim()}"

        fun fromDomain(record: RegisteredModelRecord, syncStatus: String = SyncRecordStatus.LOCAL_ONLY): RegisteredModelEntity {
            return RegisteredModelEntity(
                modelKey = keyFor(record.modelId, record.version),
                modelId = record.modelId,
                name = record.name,
                provider = record.provider,
                architecture = record.architecture,
                parameterCount = record.parameterCount,
                modelFormat = record.modelFormat.name,
                quantization = record.quantization,
                contextWindow = record.contextWindow,
                supportedLanguagesJson = TrainingEntityJson.encodeStringList(record.supportedLanguages),
                license = record.license,
                sourceRepository = record.sourceRepository,
                version = record.version,
                parentModelId = record.parentModelId,
                parentModelVersion = record.parentModelVersion,
                trainingDatasetRefsJson = TrainingEntityJson.encodeDatasetRefs(record.trainingDatasetRefs),
                fineTuningMethod = record.fineTuningMethod.name,
                evaluationResultsJson = TrainingEntityJson.encodeEvaluations(record.evaluationResults),
                deploymentEndpointRef = record.deploymentEndpointRef,
                lifecycleStatus = record.lifecycleStatus.name,
                ownerId = record.ownerId,
                createdAt = record.createdAt,
                updatedAt = record.updatedAt,
                syncStatus = syncStatus
            )
        }
    }
}

@Entity(tableName = "training_jobs")
data class TrainingJobEntity(
    @PrimaryKey val jobId: String,
    val jobName: String,
    val ownerId: String,
    val baseModelId: String,
    val baseModelVersion: String,
    val datasetRefsJson: String,
    val trainingMethod: String,
    val hyperparametersJson: String,
    val hardwareProfile: String,
    val estimatedDurationMinutes: Int,
    val estimatedCostUsd: Double,
    val actualCostUsd: Double?,
    val actualBillingSource: String,
    val status: String,
    val statusReason: String,
    val workerEndpointConfigured: Boolean,
    val logsJson: String,
    val outputArtifactRef: String,
    val outputModelVersion: String,
    val evaluationResultJson: String,
    val userConfirmedBillableAction: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val startedAt: Long?,
    val completedAt: Long?,
    val syncStatus: String = SyncRecordStatus.LOCAL_ONLY
) {
    fun toDomain(): TrainingJobRecord = TrainingJobRecord(
        jobId = jobId,
        jobName = jobName,
        ownerId = ownerId,
        baseModelId = baseModelId,
        baseModelVersion = baseModelVersion,
        datasetRefs = TrainingEntityJson.decodeDatasetRefs(datasetRefsJson),
        trainingMethod = runCatching { FineTuningMethod.valueOf(trainingMethod) }.getOrDefault(FineTuningMethod.QLORA),
        hyperparameters = TrainingEntityJson.decodeHyperparameters(hyperparametersJson),
        hardwareProfile = runCatching { GpuHardwareProfile.valueOf(hardwareProfile) }.getOrDefault(GpuHardwareProfile.L4_24GB),
        estimatedDurationMinutes = estimatedDurationMinutes,
        estimatedCostUsd = estimatedCostUsd,
        actualCostUsd = actualCostUsd,
        actualBillingSource = actualBillingSource,
        status = runCatching { TrainingJobStatus.valueOf(status) }.getOrDefault(TrainingJobStatus.WORKER_NOT_CONFIGURED),
        statusReason = statusReason,
        workerEndpointConfigured = workerEndpointConfigured,
        logs = TrainingEntityJson.decodeStringList(logsJson),
        outputArtifactRef = outputArtifactRef,
        outputModelVersion = outputModelVersion,
        evaluationResult = TrainingEntityJson.decodeEvaluations(evaluationResultJson).firstOrNull(),
        userConfirmedBillableAction = userConfirmedBillableAction,
        createdAt = createdAt,
        updatedAt = updatedAt,
        startedAt = startedAt,
        completedAt = completedAt
    )

    companion object {
        fun fromDomain(record: TrainingJobRecord, syncStatus: String = SyncRecordStatus.LOCAL_ONLY): TrainingJobEntity {
            return TrainingJobEntity(
                jobId = record.jobId,
                jobName = record.jobName,
                ownerId = record.ownerId,
                baseModelId = record.baseModelId,
                baseModelVersion = record.baseModelVersion,
                datasetRefsJson = TrainingEntityJson.encodeDatasetRefs(record.datasetRefs),
                trainingMethod = record.trainingMethod.name,
                hyperparametersJson = TrainingEntityJson.encodeHyperparameters(record.hyperparameters),
                hardwareProfile = record.hardwareProfile.name,
                estimatedDurationMinutes = record.estimatedDurationMinutes,
                estimatedCostUsd = record.estimatedCostUsd,
                actualCostUsd = record.actualCostUsd,
                actualBillingSource = record.actualBillingSource,
                status = record.status.name,
                statusReason = record.statusReason,
                workerEndpointConfigured = record.workerEndpointConfigured,
                logsJson = TrainingEntityJson.encodeStringList(record.logs),
                outputArtifactRef = record.outputArtifactRef,
                outputModelVersion = record.outputModelVersion,
                evaluationResultJson = TrainingEntityJson.encodeEvaluations(listOfNotNull(record.evaluationResult)),
                userConfirmedBillableAction = record.userConfirmedBillableAction,
                createdAt = record.createdAt,
                updatedAt = record.updatedAt,
                startedAt = record.startedAt,
                completedAt = record.completedAt,
                syncStatus = syncStatus
            )
        }
    }
}

@Entity(tableName = "training_budget_policies")
data class TrainingBudgetPolicyEntity(
    @PrimaryKey val ownerId: String,
    val trainingExecutionEnabled: Boolean,
    val monthlyBudgetUsd: Double,
    val monthlySpentUsd: Double,
    val perJobSpendLimitUsd: Double,
    val maxGpuDurationMinutes: Int,
    val maxConcurrentJobs: Int,
    val jobTimeoutMinutes: Int,
    val requireExplicitBillableConfirmation: Boolean,
    val allowPrivateConversationTrainingOptIn: Boolean,
    val updatedAt: Long
) {
    fun toDomain(): TrainingBudgetPolicy = TrainingBudgetPolicy(
        ownerId = ownerId,
        trainingExecutionEnabled = trainingExecutionEnabled,
        monthlyBudgetUsd = monthlyBudgetUsd,
        monthlySpentUsd = monthlySpentUsd,
        perJobSpendLimitUsd = perJobSpendLimitUsd,
        maxGpuDurationMinutes = maxGpuDurationMinutes,
        maxConcurrentJobs = maxConcurrentJobs,
        jobTimeoutMinutes = jobTimeoutMinutes,
        requireExplicitBillableConfirmation = requireExplicitBillableConfirmation,
        allowPrivateConversationTrainingOptIn = allowPrivateConversationTrainingOptIn,
        updatedAt = updatedAt
    )

    companion object {
        fun fromDomain(policy: TrainingBudgetPolicy): TrainingBudgetPolicyEntity = TrainingBudgetPolicyEntity(
            ownerId = policy.ownerId,
            trainingExecutionEnabled = policy.trainingExecutionEnabled,
            monthlyBudgetUsd = policy.monthlyBudgetUsd,
            monthlySpentUsd = policy.monthlySpentUsd,
            perJobSpendLimitUsd = policy.perJobSpendLimitUsd,
            maxGpuDurationMinutes = policy.maxGpuDurationMinutes,
            maxConcurrentJobs = policy.maxConcurrentJobs,
            jobTimeoutMinutes = policy.jobTimeoutMinutes,
            requireExplicitBillableConfirmation = policy.requireExplicitBillableConfirmation,
            allowPrivateConversationTrainingOptIn = policy.allowPrivateConversationTrainingOptIn,
            updatedAt = policy.updatedAt
        )
    }
}

@Entity(tableName = "training_audit_events")
data class TrainingAuditEventEntity(
    @PrimaryKey val eventId: String,
    val actorUid: String,
    val actorRole: String,
    val action: String,
    val targetType: String,
    val targetId: String,
    val outcome: String,
    val reason: String,
    val timestampMillis: Long
) {
    fun toDomain(): TrainingAuditEvent = TrainingAuditEvent(
        eventId = eventId,
        actorUid = actorUid,
        actorRole = runCatching { TrainingRole.valueOf(actorRole) }.getOrDefault(TrainingRole.GUEST_READ_ONLY),
        action = action,
        targetType = targetType,
        targetId = targetId,
        outcome = runCatching { AuditOutcome.valueOf(outcome) }.getOrDefault(AuditOutcome.DENIED),
        reason = reason,
        timestampMillis = timestampMillis
    )

    companion object {
        fun fromDomain(event: TrainingAuditEvent): TrainingAuditEventEntity = TrainingAuditEventEntity(
            eventId = event.eventId,
            actorUid = event.actorUid,
            actorRole = event.actorRole.name,
            action = event.action,
            targetType = event.targetType,
            targetId = event.targetId,
            outcome = event.outcome.name,
            reason = event.reason,
            timestampMillis = event.timestampMillis
        )
    }
}

internal object TrainingEntityJson {
    fun encodeStringList(list: List<String>): String = JSONArray(list).toString()

    fun decodeStringList(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeDatasetRefs(refs: List<DatasetVersionRef>): String {
        val arr = JSONArray()
        refs.forEach { ref ->
            arr.put(JSONObject().apply {
                put("datasetId", ref.datasetId)
                put("version", ref.version)
            })
        }
        return arr.toString()
    }

    fun decodeDatasetRefs(raw: String): List<DatasetVersionRef> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                val id = obj.optString("datasetId")
                val ver = obj.optString("version")
                if (id.isNotBlank()) DatasetVersionRef(id, ver.ifBlank { "1.0.0" }) else null
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun encodeHyperparameters(hp: TrainingHyperparameters): String = JSONObject().apply {
        put("learningRate", hp.learningRate)
        put("epochs", hp.epochs)
        put("batchSize", hp.batchSize)
        put("gradientAccumulationSteps", hp.gradientAccumulationSteps)
        put("loraRank", hp.loraRank)
        put("loraAlpha", hp.loraAlpha)
        put("loraDropout", hp.loraDropout)
        put("maxSequenceLength", hp.maxSequenceLength)
        put("warmupRatio", hp.warmupRatio)
        put("quantizationBits", hp.quantizationBits)
    }.toString()

    fun decodeHyperparameters(raw: String): TrainingHyperparameters {
        if (raw.isBlank()) return TrainingHyperparameters()
        return try {
            val obj = JSONObject(raw)
            TrainingHyperparameters(
                learningRate = obj.optDouble("learningRate", 2e-4),
                epochs = obj.optInt("epochs", 2),
                batchSize = obj.optInt("batchSize", 4),
                gradientAccumulationSteps = obj.optInt("gradientAccumulationSteps", 4),
                loraRank = obj.optInt("loraRank", 16),
                loraAlpha = obj.optInt("loraAlpha", 32),
                loraDropout = obj.optDouble("loraDropout", 0.05),
                maxSequenceLength = obj.optInt("maxSequenceLength", 2048),
                warmupRatio = obj.optDouble("warmupRatio", 0.05),
                quantizationBits = obj.optInt("quantizationBits", 4)
            )
        } catch (_: Exception) {
            TrainingHyperparameters()
        }
    }

    fun encodeEvaluations(evals: List<ModelEvaluationSummary>): String {
        val arr = JSONArray()
        evals.forEach { ev ->
            arr.put(JSONObject().apply {
                put("evalId", ev.evalId)
                put("modelId", ev.modelId)
                put("modelVersion", ev.modelVersion)
                put("benchmarkName", ev.benchmarkName)
                ev.accuracyScore?.let { put("accuracyScore", it) }
                ev.reasoningScore?.let { put("reasoningScore", it) }
                ev.retrievalPrecisionAt3?.let { put("retrievalPrecisionAt3", it) }
                ev.hallucinationRate?.let { put("hallucinationRate", it) }
                ev.latencyP50Ms?.let { put("latencyP50Ms", it) }
                ev.safetyPassRate?.let { put("safetyPassRate", it) }
                put("evaluatedAt", ev.evaluatedAt)
                put("notes", ev.notes)
                put("isRealRun", ev.isRealRun)
            })
        }
        return arr.toString()
    }

    fun decodeEvaluations(raw: String): List<ModelEvaluationSummary> {
        if (raw.isBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                val obj = arr.optJSONObject(i) ?: return@mapNotNull null
                ModelEvaluationSummary(
                    evalId = obj.optString("evalId", "eval_$i"),
                    modelId = obj.optString("modelId", ""),
                    modelVersion = obj.optString("modelVersion", ""),
                    benchmarkName = obj.optString("benchmarkName", ""),
                    accuracyScore = if (obj.has("accuracyScore")) obj.optDouble("accuracyScore") else null,
                    reasoningScore = if (obj.has("reasoningScore")) obj.optDouble("reasoningScore") else null,
                    retrievalPrecisionAt3 = if (obj.has("retrievalPrecisionAt3")) obj.optDouble("retrievalPrecisionAt3") else null,
                    hallucinationRate = if (obj.has("hallucinationRate")) obj.optDouble("hallucinationRate") else null,
                    latencyP50Ms = if (obj.has("latencyP50Ms")) obj.optLong("latencyP50Ms") else null,
                    safetyPassRate = if (obj.has("safetyPassRate")) obj.optDouble("safetyPassRate") else null,
                    evaluatedAt = obj.optLong("evaluatedAt", 0L),
                    notes = obj.optString("notes", ""),
                    isRealRun = obj.optBoolean("isRealRun", false)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
