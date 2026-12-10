package com.example.domain.training

import android.content.Context
import com.example.data.local.TrainingLabDao
import com.example.data.model.AuthState
import com.example.data.model.RegisteredModelEntity
import com.example.data.model.SyncRecordStatus
import com.example.data.model.TrainingAuditEventEntity
import com.example.data.model.TrainingBudgetPolicyEntity
import com.example.data.model.TrainingDatasetEntity
import com.example.data.model.TrainingJobEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale
import java.util.UUID

sealed interface TrainingLabLoadState {
    data object Loading : TrainingLabLoadState
    data object Ready : TrainingLabLoadState
    data class Error(val message: String, val isPermissionDenied: Boolean = false) : TrainingLabLoadState
}

sealed interface TrainingActionOutcome {
    data class Success(val message: String, val affectedId: String? = null) : TrainingActionOutcome
    data class Denied(val reason: String) : TrainingActionOutcome
    data class Failed(val reason: String) : TrainingActionOutcome
}

data class TrainingLabUiState(
    val loadState: TrainingLabLoadState = TrainingLabLoadState.Loading,
    val authState: AuthState = AuthState.Guest,
    val activeOwnerId: String = "local_user",
    val role: TrainingRole = TrainingRole.GUEST_READ_ONLY,
    val isNetworkOnline: Boolean = false,
    val firebaseInitialized: Boolean = false,
    val datasets: List<DatasetRecord> = emptyList(),
    val models: List<RegisteredModelRecord> = emptyList(),
    val jobs: List<TrainingJobRecord> = emptyList(),
    val budgetPolicy: TrainingBudgetPolicy = TrainingBudgetPolicy(),
    val auditEvents: List<TrainingAuditEvent> = emptyList(),
    val infraMonitor: CloudInfraMonitorSnapshot = CloudInfraMonitorSnapshot(),
    val overview: TrainingLabOverviewMetrics = TrainingLabOverviewMetrics(),
    val latestLocalRetrievalEval: ModelEvaluationSummary? = null,
    val latestRoutingPreview: RoutingPlanDecision? = null,
    val lastOperationBanner: String? = null,
    val isLastOperationError: Boolean = false
)

/**
 * Stateful coordinator for Yuzin Phase 24 AI Training Lab Foundation.
 * Enforces RBAC, cross-user owner isolation, PII/consent safeguards, budget limits,
 * and truthful WORKER_NOT_CONFIGURED / NOT_CONFIGURED reporting.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class TrainingLabManager(
    private val context: Context,
    private val dao: TrainingLabDao,
    private val authStateFlow: StateFlow<AuthState>,
    private val isOnlineFlow: StateFlow<Boolean>,
    private val firebaseInitProvider: () -> Boolean = { false },
    private val backendClient: TrainingCloudBackendClient = UnconfiguredTrainingCloudBackendClient(),
    private val storageProvider: ObjectStorageProvider = UnconfiguredObjectStorageProvider(),
    private val workerProvider: TrainingWorkerProvider = UnconfiguredCloudTrainingWorkerProvider(),
    private val cloudTransport: TrainingLabCloudTransport? = null,
    private val evaluationRunner: EvaluationRunner = KnowledgeLabBridge,
    private val clockMillis: () -> Long = { System.currentTimeMillis() },
    parentScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
) {
    private val managerJob = SupervisorJob(parentScope.coroutineContext[Job])
    private val scope = CoroutineScope(parentScope.coroutineContext + managerJob)
    private val prefs = context.getSharedPreferences("yuzin_training_lab_infra", Context.MODE_PRIVATE)

    private val _endpointConfig = MutableStateFlow(loadEndpointConfig())
    val endpointConfig: StateFlow<CloudInfraEndpointConfig> = _endpointConfig.asStateFlow()

    private val _infraMonitor = MutableStateFlow(CloudInfraMonitorSnapshot(config = _endpointConfig.value))
    val infraMonitor: StateFlow<CloudInfraMonitorSnapshot> = _infraMonitor.asStateFlow()

    private val _latestLocalEval = MutableStateFlow<ModelEvaluationSummary?>(null)
    private val _latestRoutingPreview = MutableStateFlow<RoutingPlanDecision?>(null)
    private val _statusBanner = MutableStateFlow<Pair<String?, Boolean>>(null to false)
    private val _loadError = MutableStateFlow<TrainingLabLoadState>(TrainingLabLoadState.Ready)

    private val activeOwnerFlow: StateFlow<String> = authStateFlow
        .map { state -> (state as? AuthState.SignedIn)?.uid ?: "local_user" }
        .stateIn(scope, SharingStarted.Eagerly, (authStateFlow.value as? AuthState.SignedIn)?.uid ?: "local_user")

    private val datasetsFlow = activeOwnerFlow.flatMapLatest { owner ->
        dao.observeDatasetsForOwner(owner).map { rows -> rows.map { it.toDomain() } }
    }

    private val modelsFlow = activeOwnerFlow.flatMapLatest { owner ->
        dao.observeModelsForOwner(owner).map { rows -> rows.map { it.toDomain() } }
    }

    private val jobsFlow = activeOwnerFlow.flatMapLatest { owner ->
        dao.observeJobsForOwner(owner).map { rows -> rows.map { it.toDomain() } }
    }

    private val policyFlow = activeOwnerFlow.flatMapLatest { owner ->
        dao.observeBudgetPolicy(owner).map { entity -> entity?.toDomain() ?: TrainingBudgetPolicy(ownerId = owner) }
    }

    private val auditFlow = activeOwnerFlow.flatMapLatest { owner ->
        dao.observeAuditEventsForActor(owner).map { rows -> rows.map { it.toDomain() } }
    }

    private val coreDataFlow = combine(
        datasetsFlow,
        modelsFlow,
        jobsFlow,
        policyFlow,
        auditFlow
    ) { datasets, models, jobs, policy, audits ->
        CoreLabEntities(datasets, models, jobs, policy, audits)
    }

    val uiState: StateFlow<TrainingLabUiState> = combine(
        authStateFlow,
        isOnlineFlow,
        coreDataFlow,
        _infraMonitor,
        combine(_latestLocalEval, _latestRoutingPreview, _statusBanner, _loadError) { eval, route, banner, err ->
            MetaExtras(eval, route, banner, err)
        }
    ) { auth, online, core, monitor, meta ->
        val ownerId = (auth as? AuthState.SignedIn)?.uid ?: "local_user"
        val role = TrainingSecurityPolicy.resolveRole(auth)
        val metadataBytes = computeMeasuredLocalStorageBytes(core)
        val actualSpend = core.jobs.mapNotNull { it.actualCostUsd }.sum()
        val evaluatedCount = core.models.count { it.evaluationResults.isNotEmpty() } +
            if (meta.latestEval != null) 1 else 0
        val overview = TrainingLabOverviewMetrics(
            datasetCount = core.datasets.size,
            approvedDatasetCount = core.datasets.count { it.lifecycleStatus == DatasetLifecycleStatus.APPROVED },
            modelCount = core.models.size,
            deployedModelCount = core.models.count { it.lifecycleStatus == ModelLifecycleStatus.DEPLOYED },
            activeJobCount = core.jobs.count {
                it.status in setOf(
                    TrainingJobStatus.QUEUED,
                    TrainingJobStatus.PROVISIONING_GPU,
                    TrainingJobStatus.RUNNING,
                    TrainingJobStatus.EVALUATING
                )
            },
            completedJobCount = core.jobs.count { it.status == TrainingJobStatus.COMPLETED },
            failedOrUnconfiguredJobCount = core.jobs.count {
                it.status == TrainingJobStatus.FAILED || it.status == TrainingJobStatus.WORKER_NOT_CONFIGURED
            },
            localMetadataBytes = metadataBytes,
            evaluatedModelsCount = evaluatedCount,
            actualSpentUsd = actualSpend,
            monthlyBudgetUsd = core.policy.monthlyBudgetUsd,
            infraHealth = monitor.overallStatus
        )
        TrainingLabUiState(
            loadState = meta.loadState,
            authState = auth,
            activeOwnerId = ownerId,
            role = role,
            isNetworkOnline = online,
            firebaseInitialized = firebaseInitProvider(),
            datasets = core.datasets,
            models = core.models,
            jobs = core.jobs,
            budgetPolicy = core.policy,
            auditEvents = core.audits,
            infraMonitor = monitor,
            overview = overview,
            latestLocalRetrievalEval = meta.latestEval,
            latestRoutingPreview = meta.latestRouting,
            lastOperationBanner = meta.banner.first,
            isLastOperationError = meta.banner.second
        )
    }.stateIn(scope, SharingStarted.Eagerly, TrainingLabUiState())

    init {
        scope.launch {
            refreshDiagnostics()
        }
    }

    fun shutdown() {
        managerJob.cancel()
    }

    fun clearBanner() {
        _statusBanner.value = null to false
    }

    suspend fun registerDataset(
        name: String,
        description: String,
        subject: String,
        domain: String,
        datasetType: DatasetType,
        language: String,
        source: String,
        provenance: String,
        license: String,
        fileNameOrPath: String,
        fileFormat: DatasetFormat,
        fileSizeBytes: Long,
        recordCount: Int,
        version: String = "1.0.0",
        checksumSha256: String = "",
        privacyClassification: PrivacyClassification,
        privateConversationOptInConfirmed: Boolean = false,
        sampleContentForScan: String = "",
        existingDatasetId: String? = null
    ): TrainingActionOutcome {
        val auth = authStateFlow.value
        val ownerId = (auth as? AuthState.SignedIn)?.uid ?: "local_user"

        val existing = existingDatasetId?.let { dao.getDatasetById(it)?.toDomain() }
        val access = TrainingSecurityPolicy.checkAccess(
            authState = auth,
            operation = if (existing == null) TrainingOperation.REGISTER_OWN_DATASET else TrainingOperation.UPDATE_OWN_DATASET,
            targetOwnerId = existing?.ownerId
        )
        if (access is PolicyCheckResult.Denied) {
            recordAudit(ownerId, TrainingSecurityPolicy.resolveRole(auth), "REGISTER_DATASET", "dataset", name.take(40), AuditOutcome.DENIED, access.reason)
            postBanner(access.reason, isError = true)
            return TrainingActionOutcome.Denied(access.reason)
        }

        val policy = dao.getBudgetPolicySync(ownerId)?.toDomain() ?: TrainingBudgetPolicy(ownerId = ownerId)
        val validation = TrainingSecurityPolicy.validateDatasetRegistration(
            name = name,
            description = description,
            source = source,
            license = license,
            fileNameOrPath = fileNameOrPath,
            fileFormat = fileFormat,
            fileSizeBytes = fileSizeBytes,
            checksumSha256 = checksumSha256,
            datasetType = datasetType,
            privacyClassification = privacyClassification,
            privateConversationOptInConfirmed = privateConversationOptInConfirmed,
            policy = policy,
            sampleContentForScan = sampleContentForScan
        )

        if (!validation.isValid) {
            val reason = validation.errors.joinToString(" ")
            recordAudit(ownerId, TrainingSecurityPolicy.resolveRole(auth), "REGISTER_DATASET", "dataset", name.take(40), AuditOutcome.FAILED, reason)
            postBanner(reason, isError = true)
            return TrainingActionOutcome.Failed(reason)
        }

        val now = clockMillis()
        val id = existing?.id ?: "ds_${UUID.randomUUID().toString().take(12)}"
        val safeStorageName = TrainingSecurityPolicy.sanitizeStorageFilename(fileNameOrPath)
        val digest = checksumSha256.ifBlank {
            TrainingSecurityPolicy.computeSha256Hex("$id|$name|$version|$safeStorageName|$fileSizeBytes")
        }
        val overlap = KnowledgeLabBridge.estimateDeduplicationOverlap(
            listOf(subject, domain, name),
            preferredDomain = KnowledgeLabBridge.mapToKnowledgeDomain(domain)
        )
        val prep = DatasetIngestionPreparer.prepare(
            format = fileFormat,
            sampleText = sampleContentForScan,
            fileSizeBytes = fileSizeBytes,
            overlapRatio = overlap
        )
        val cleanVersion = if (existing != null && version == existing.version) {
            bumpPatchVersion(existing.version)
        } else {
            version.trim().ifBlank { "1.0.0" }
        }
        val initialStatus = if (prep.piiScanPassed) DatasetLifecycleStatus.VALIDATED else DatasetLifecycleStatus.REJECTED

        val record = DatasetRecord(
            id = id,
            name = name.trim(),
            description = description.trim(),
            ownerId = ownerId,
            subject = subject.trim().ifBlank { "General" },
            domain = domain.trim().ifBlank { KnowledgeLabBridge.mapToKnowledgeDomain(subject).title },
            datasetType = datasetType,
            language = language.trim().ifBlank { "English" },
            source = source.trim(),
            provenance = provenance.trim().ifBlank { source.trim() },
            license = license.trim(),
            fileFormat = fileFormat,
            storageReference = "gcs://pending-bucket/users/[owner]/datasets/$id/v$cleanVersion/$safeStorageName",
            fileSizeBytes = fileSizeBytes,
            recordCount = recordCount.coerceAtLeast(0),
            version = cleanVersion,
            checksumSha256 = digest,
            privacyClassification = privacyClassification,
            validationStatus = initialStatus.name,
            validationNotes = validation.warnings.plus(prep.notes).joinToString(" • "),
            lifecycleStatus = initialStatus,
            privateConversationOptInConfirmed = privateConversationOptInConfirmed,
            ingestionPreparation = prep,
            createdAt = existing?.createdAt ?: now,
            updatedAt = now
        )

        dao.upsertDataset(TrainingDatasetEntity.fromDomain(record, SyncRecordStatus.PENDING_UPLOAD))
        cloudTransport?.upsertDataset(ownerId, record)
        recordAudit(ownerId, TrainingSecurityPolicy.resolveRole(auth), "REGISTER_DATASET", "dataset", id, AuditOutcome.ALLOWED, "Registered dataset v$cleanVersion (${record.lifecycleStatus.name})")
        postBanner("Dataset '${record.name}' v$cleanVersion registered (${record.lifecycleStatus.label}).", isError = false)
        return TrainingActionOutcome.Success("Dataset registered")
    }

    suspend fun transitionDatasetLifecycle(datasetId: String, targetStatus: DatasetLifecycleStatus): TrainingActionOutcome {
        val auth = authStateFlow.value
        val existing = dao.getDatasetById(datasetId)?.toDomain()
            ?: return TrainingActionOutcome.Failed("Dataset not found.")
        val ownerId = (auth as? AuthState.SignedIn)?.uid ?: "local_user"
        val role = TrainingSecurityPolicy.resolveRole(auth)

        val op = when (targetStatus) {
            DatasetLifecycleStatus.APPROVED, DatasetLifecycleStatus.REJECTED -> TrainingOperation.APPROVE_OR_REJECT_DATASET
            DatasetLifecycleStatus.ARCHIVED -> TrainingOperation.ARCHIVE_DATASET
            else -> TrainingOperation.UPDATE_OWN_DATASET
        }
        val access = TrainingSecurityPolicy.checkAccess(auth, op, targetOwnerId = existing.ownerId)
        if (access is PolicyCheckResult.Denied) {
            recordAudit(ownerId, role, "DATASET_TRANSITION_${targetStatus.name}", "dataset", datasetId, AuditOutcome.DENIED, access.reason)
            postBanner(access.reason, isError = true)
            return TrainingActionOutcome.Denied(access.reason)
        }
        if (!TrainingSecurityPolicy.isValidDatasetTransition(existing.lifecycleStatus, targetStatus)) {
            val msg = "Invalid dataset lifecycle transition: ${existing.lifecycleStatus.name} -> ${targetStatus.name}."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }
        if (targetStatus == DatasetLifecycleStatus.APPROVED &&
            (existing.privacyClassification == PrivacyClassification.RESTRICTED_PII_BLOCKED ||
                (existing.privacyClassification == PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION && !existing.privateConversationOptInConfirmed))
        ) {
            val msg = "Dataset failed privacy/opt-in consent check and cannot be approved for training."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Denied(msg)
        }

        val updated = existing.copy(
            lifecycleStatus = targetStatus,
            validationStatus = targetStatus.name,
            updatedAt = clockMillis()
        )
        dao.upsertDataset(TrainingDatasetEntity.fromDomain(updated, SyncRecordStatus.PENDING_UPLOAD))
        cloudTransport?.upsertDataset(ownerId, updated)
        recordAudit(ownerId, role, "DATASET_TRANSITION_${targetStatus.name}", "dataset", datasetId, AuditOutcome.ALLOWED, "Moved to ${targetStatus.name}")
        postBanner("Dataset '${existing.name}' -> ${targetStatus.label}.", isError = false)
        return TrainingActionOutcome.Success("Updated dataset lifecycle")
    }

    suspend fun registerModel(
        modelId: String,
        name: String,
        provider: String,
        architecture: String,
        parameterCount: String,
        modelFormat: ModelFormat,
        quantization: String,
        contextWindow: Int,
        supportedLanguages: List<String>,
        license: String,
        sourceRepository: String,
        version: String = "1.0.0",
        parentModelId: String? = null,
        parentModelVersion: String? = null,
        fineTuningMethod: FineTuningMethod = FineTuningMethod.NONE_BASE,
        trainingDatasetRefs: List<DatasetVersionRef> = emptyList(),
        initialStatus: ModelLifecycleStatus = ModelLifecycleStatus.REGISTERED,
        deploymentEndpointRef: String = ""
    ): TrainingActionOutcome {
        val auth = authStateFlow.value
        val ownerId = (auth as? AuthState.SignedIn)?.uid ?: "local_user"
        val role = TrainingSecurityPolicy.resolveRole(auth)

        val access = TrainingSecurityPolicy.checkAccess(auth, TrainingOperation.REGISTER_OR_MANAGE_MODEL)
        if (access is PolicyCheckResult.Denied) {
            recordAudit(ownerId, role, "REGISTER_MODEL", "model", modelId, AuditOutcome.DENIED, access.reason)
            postBanner(access.reason, isError = true)
            return TrainingActionOutcome.Denied(access.reason)
        }
        if (modelId.isBlank() || name.isBlank() || license.isBlank()) {
            val msg = "Model ID, display name, and open-weight license are required."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }

        val safeCleanId = modelId.trim().replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
        val cleanVersion = version.trim().ifBlank { "1.0.0" }
        val existingKey = RegisteredModelEntity.keyFor(safeCleanId, cleanVersion)
        val existingRow = dao.getModelByKey(existingKey)?.toDomain()
        if (existingRow != null && existingRow.ownerId != ownerId) {
            val msg = "Cross-user model modification blocked."
            recordAudit(ownerId, role, "REGISTER_MODEL", "model", safeCleanId, AuditOutcome.DENIED, msg)
            return TrainingActionOutcome.Denied(msg)
        }

        val safeEndpoint = if (deploymentEndpointRef.isNotBlank() && TrainingSecurityPolicy.isValidSignedUrl(deploymentEndpointRef)) {
            deploymentEndpointRef.trim()
        } else {
            ""
        }

        val now = clockMillis()
        val record = RegisteredModelRecord(
            modelId = safeCleanId,
            name = name.trim(),
            provider = provider.trim().ifBlank { "Open-Weight Community" },
            architecture = architecture.trim().ifBlank { "Decoder-Only Transformer" },
            parameterCount = parameterCount.trim().ifBlank { "Unknown" },
            modelFormat = modelFormat,
            quantization = quantization.trim().ifBlank { "BF16 / Q4_K_M" },
            contextWindow = contextWindow.coerceIn(512, 2_000_000),
            supportedLanguages = supportedLanguages.ifEmpty { listOf("English") },
            license = license.trim(),
            sourceRepository = sourceRepository.trim(),
            version = cleanVersion,
            parentModelId = parentModelId?.takeIf { it.isNotBlank() },
            parentModelVersion = parentModelVersion?.takeIf { it.isNotBlank() },
            trainingDatasetRefs = trainingDatasetRefs,
            fineTuningMethod = fineTuningMethod,
            evaluationResults = existingRow?.evaluationResults ?: emptyList(), // Never invent fake eval metrics
            deploymentEndpointRef = safeEndpoint,
            lifecycleStatus = initialStatus,
            ownerId = ownerId,
            createdAt = existingRow?.createdAt ?: now,
            updatedAt = now
        )
        dao.upsertModel(RegisteredModelEntity.fromDomain(record, SyncRecordStatus.PENDING_UPLOAD))
        cloudTransport?.upsertModel(ownerId, record)
        recordAudit(ownerId, role, "REGISTER_MODEL", "model", "${record.modelId}@${record.version}", AuditOutcome.ALLOWED, "Registered open-weight model metadata")
        postBanner("Model '${record.name}' v${record.version} registered (${record.lifecycleStatus.label}).", isError = false)
        return TrainingActionOutcome.Success("Model registered")
    }

    suspend fun loadStarterOpenWeightCatalog(): TrainingActionOutcome {
        val auth = authStateFlow.value
        val access = TrainingSecurityPolicy.checkAccess(auth, TrainingOperation.REGISTER_OR_MANAGE_MODEL)
        if (access is PolicyCheckResult.Denied) {
            postBanner(access.reason, isError = true)
            return TrainingActionOutcome.Denied(access.reason)
        }
        val entries = listOf(
            Triple("gemma-3-4b-it", "Gemma 3 4B Instruct", "4B"),
            Triple("qwen2.5-7b-instruct", "Qwen 2.5 7B Instruct", "7B"),
            Triple("mistral-7b-instruct-v0.3", "Mistral 7B Instruct v0.3", "7B"),
            Triple("phi-4-mini-instruct", "Phi-4 Mini Instruct", "3.8B"),
            Triple("llama-3.1-8b-instruct", "Llama 3.1 8B Instruct", "8B")
        )
        for ((id, name, params) in entries) {
            registerModel(
                modelId = id,
                name = name,
                provider = when {
                    id.startsWith("gemma") -> "Google Gemma"
                    id.startsWith("qwen") -> "Alibaba Qwen"
                    id.startsWith("mistral") -> "Mistral AI"
                    id.startsWith("phi") -> "Microsoft Phi"
                    else -> "Meta Llama"
                },
                architecture = "Transformer",
                parameterCount = params,
                modelFormat = ModelFormat.SAFETENSORS,
                quantization = "4-bit NF4 (QLoRA target)",
                contextWindow = 32768,
                supportedLanguages = listOf("English", "Hindi", "Multilingual"),
                license = if (id.startsWith("llama")) "Llama 3.1 Community" else if (id.startsWith("gemma")) "Gemma Terms" else "Apache 2.0",
                sourceRepository = "https://huggingface.co/$id",
                version = "1.0.0",
                initialStatus = ModelLifecycleStatus.REGISTERED
            )
        }
        postBanner("Added 5 open-weight catalog metadata entries (Not Evaluated, No Weights Downloaded).", isError = false)
        return TrainingActionOutcome.Success("Catalog metadata added")
    }

    suspend fun transitionModelLifecycle(
        modelId: String,
        version: String,
        targetStatus: ModelLifecycleStatus
    ): TrainingActionOutcome {
        val auth = authStateFlow.value
        val ownerId = (auth as? AuthState.SignedIn)?.uid ?: "local_user"
        val role = TrainingSecurityPolicy.resolveRole(auth)
        val key = RegisteredModelEntity.keyFor(modelId, version)
        val existing = dao.getModelByKey(key)?.toDomain()
            ?: return TrainingActionOutcome.Failed("Model version $modelId@$version not found.")

        val op = if (targetStatus == ModelLifecycleStatus.DEPLOYED) {
            TrainingOperation.ROLLBACK_OR_DEPLOY_MODEL
        } else {
            TrainingOperation.REGISTER_OR_MANAGE_MODEL
        }
        val access = TrainingSecurityPolicy.checkAccess(auth, op, targetOwnerId = existing.ownerId)
        if (access is PolicyCheckResult.Denied) {
            recordAudit(ownerId, role, "MODEL_TRANSITION_${targetStatus.name}", "model", key, AuditOutcome.DENIED, access.reason)
            postBanner(access.reason, isError = true)
            return TrainingActionOutcome.Denied(access.reason)
        }
        if (!TrainingSecurityPolicy.isValidModelTransition(existing.lifecycleStatus, targetStatus)) {
            val msg = "Invalid model transition: ${existing.lifecycleStatus.name} -> ${targetStatus.name}."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }
        if (targetStatus == ModelLifecycleStatus.DEPLOYED && existing.deploymentEndpointRef.isBlank()) {
            val msg = "Cannot mark model DEPLOYED without a verified HTTPS serving endpoint."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }

        val updated = existing.copy(lifecycleStatus = targetStatus, updatedAt = clockMillis())
        dao.upsertModel(RegisteredModelEntity.fromDomain(updated, SyncRecordStatus.PENDING_UPLOAD))
        cloudTransport?.upsertModel(ownerId, updated)
        recordAudit(ownerId, role, "MODEL_TRANSITION_${targetStatus.name}", "model", key, AuditOutcome.ALLOWED, "Transitioned to ${targetStatus.name}")
        postBanner("Model '$key' -> ${targetStatus.label}.", isError = false)
        return TrainingActionOutcome.Success("Model lifecycle updated")
    }

    suspend fun rollbackToModelVersion(modelId: String, targetVersion: String): TrainingActionOutcome {
        val auth = authStateFlow.value
        val ownerId = (auth as? AuthState.SignedIn)?.uid ?: "local_user"
        val role = TrainingSecurityPolicy.resolveRole(auth)
        val access = TrainingSecurityPolicy.checkAccess(auth, TrainingOperation.ROLLBACK_OR_DEPLOY_MODEL)
        if (access is PolicyCheckResult.Denied) {
            recordAudit(ownerId, role, "ROLLBACK_MODEL", "model", "$modelId@$targetVersion", AuditOutcome.DENIED, access.reason)
            postBanner(access.reason, isError = true)
            return TrainingActionOutcome.Denied(access.reason)
        }
        val versions = dao.getModelsForOwnerSync(ownerId).map { it.toDomain() }.filter { it.modelId == modelId }
        val target = versions.firstOrNull { it.version == targetVersion }
            ?: return TrainingActionOutcome.Failed("Target rollback version $targetVersion not found.")
        val now = clockMillis()
        versions.forEach { ver ->
            if (ver.version != targetVersion && ver.lifecycleStatus == ModelLifecycleStatus.DEPLOYED) {
                val demoted = ver.copy(lifecycleStatus = ModelLifecycleStatus.ARCHIVED, updatedAt = now)
                dao.upsertModel(RegisteredModelEntity.fromDomain(demoted, SyncRecordStatus.PENDING_UPLOAD))
                cloudTransport?.upsertModel(ownerId, demoted)
            }
        }
        val restoredStatus = if (target.deploymentEndpointRef.startsWith("https://")) {
            ModelLifecycleStatus.DEPLOYED
        } else {
            ModelLifecycleStatus.READY
        }
        val restored = target.copy(lifecycleStatus = restoredStatus, updatedAt = now)
        dao.upsertModel(RegisteredModelEntity.fromDomain(restored, SyncRecordStatus.PENDING_UPLOAD))
        cloudTransport?.upsertModel(ownerId, restored)
        recordAudit(ownerId, role, "ROLLBACK_MODEL", "model", "$modelId@$targetVersion", AuditOutcome.ALLOWED, "Rolled back active version to $targetVersion ($restoredStatus)")
        postBanner("Rolled back '$modelId' to v$targetVersion ($restoredStatus).", isError = false)
        return TrainingActionOutcome.Success("Rollback completed")
    }

    suspend fun submitTrainingJob(
        jobName: String,
        baseModelId: String,
        baseModelVersion: String,
        datasetRefs: List<DatasetVersionRef>,
        method: FineTuningMethod,
        hardwareProfile: GpuHardwareProfile,
        hyperparameters: TrainingHyperparameters = TrainingHyperparameters(),
        userConfirmedBillableAction: Boolean = false
    ): TrainingActionOutcome {
        val auth = authStateFlow.value
        val ownerId = (auth as? AuthState.SignedIn)?.uid ?: "local_user"
        val role = TrainingSecurityPolicy.resolveRole(auth)

        val op = if (method == FineTuningMethod.EVALUATION_ONLY) {
            TrainingOperation.CREATE_TRAINING_JOB
        } else {
            TrainingOperation.LAUNCH_BILLABLE_TRAINING
        }
        val access = TrainingSecurityPolicy.checkAccess(auth, op)
        if (access is PolicyCheckResult.Denied) {
            recordAudit(ownerId, role, "LAUNCH_TRAINING_JOB", "job", jobName.take(40), AuditOutcome.DENIED, access.reason)
            postBanner(access.reason, isError = true)
            return TrainingActionOutcome.Denied(access.reason)
        }

        if (jobName.isBlank() || datasetRefs.isEmpty()) {
            val msg = "Job name and at least one approved dataset version are required."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }

        val allDatasets = dao.getDatasetsForOwnerSync(ownerId).map { it.toDomain() }
        val resolvedDatasets = datasetRefs.mapNotNull { ref ->
            allDatasets.firstOrNull { it.id == ref.datasetId && it.version == ref.version }
        }
        if (resolvedDatasets.size != datasetRefs.size) {
            val msg = "One or more selected datasets were not found in your owned Training Lab registry."
            recordAudit(ownerId, role, "LAUNCH_TRAINING_JOB", "job", jobName.take(40), AuditOutcome.DENIED, msg)
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Denied(msg)
        }
        val unapproved = resolvedDatasets.filter { it.lifecycleStatus != DatasetLifecycleStatus.APPROVED }
        if (unapproved.isNotEmpty()) {
            val msg = "All training datasets must be APPROVED before launching a job (${unapproved.first().name} is ${unapproved.first().lifecycleStatus.label})."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }

        val policy = dao.getBudgetPolicySync(ownerId)?.toDomain() ?: TrainingBudgetPolicy(ownerId = ownerId)
        val totalRecords = resolvedDatasets.sumOf { it.recordCount }
        val (estMinutes, estCostUsd) = TrainingCostGovernance.estimateJobCostAndDuration(
            method = method,
            hardwareProfile = hardwareProfile,
            totalDatasetRecords = totalRecords,
            hyperparameters = hyperparameters
        )
        val activeJobs = dao.getJobsForOwnerSync(ownerId).count { !it.toDomain().status.isTerminal }
        val guardrail = TrainingCostGovernance.evaluateLaunchGuardrails(
            policy = policy,
            estimatedCostUsd = estCostUsd,
            estimatedDurationMinutes = estMinutes,
            activeJobsCount = activeJobs,
            userConfirmedBillableAction = userConfirmedBillableAction,
            isEvaluationOnly = method == FineTuningMethod.EVALUATION_ONLY
        )
        if (guardrail is PolicyCheckResult.Denied) {
            recordAudit(ownerId, role, "LAUNCH_TRAINING_JOB", "job", jobName.take(40), AuditOutcome.DENIED, guardrail.reason)
            postBanner(guardrail.reason, isError = true)
            return TrainingActionOutcome.Denied(guardrail.reason)
        }

        val now = clockMillis()
        val jobId = "job_${UUID.randomUUID().toString().take(12)}"
        val draftJob = TrainingJobRecord(
            jobId = jobId,
            jobName = jobName.trim(),
            ownerId = ownerId,
            baseModelId = baseModelId,
            baseModelVersion = baseModelVersion,
            datasetRefs = datasetRefs,
            trainingMethod = method,
            hyperparameters = hyperparameters,
            hardwareProfile = hardwareProfile,
            estimatedDurationMinutes = estMinutes,
            estimatedCostUsd = estCostUsd,
            actualCostUsd = null,
            actualBillingSource = "NONE",
            status = TrainingJobStatus.QUEUED,
            statusReason = "Dispatching to configured training worker...",
            workerEndpointConfigured = _endpointConfig.value.hasWorkerEndpoint,
            logs = listOf("[Lab] Validated ${resolvedDatasets.size} dataset(s) and budget policy (est. \$${"%.2f".format(Locale.US, estCostUsd)})."),
            outputModelVersion = bumpPatchVersion(baseModelVersion),
            userConfirmedBillableAction = userConfirmedBillableAction,
            createdAt = now,
            updatedAt = now
        )

        val submission = workerProvider.submitJob(ownerId, draftJob, _endpointConfig.value)
        val redactedMsg = TrainingSecurityPolicy.redactSensitiveText(submission.message, 300)
        val persistedJob = draftJob.copy(
            status = submission.targetStatus,
            statusReason = redactedMsg,
            workerEndpointConfigured = submission.accepted,
            logs = draftJob.logs + "[Worker] $redactedMsg",
            updatedAt = clockMillis(),
            startedAt = if (submission.accepted) clockMillis() else null
        )
        dao.upsertJob(TrainingJobEntity.fromDomain(persistedJob, SyncRecordStatus.PENDING_UPLOAD))
        cloudTransport?.upsertJob(ownerId, persistedJob)
        recordAudit(
            actorUid = ownerId,
            actorRole = role,
            action = "SUBMIT_TRAINING_JOB",
            targetType = "job",
            targetId = jobId,
            outcome = if (submission.accepted) AuditOutcome.ALLOWED else AuditOutcome.FAILED,
            reason = persistedJob.status.name + ": " + redactedMsg
        )
        postBanner(
            message = "${persistedJob.jobName}: ${persistedJob.status.label}",
            isError = !submission.accepted
        )
        return if (submission.accepted) {
            TrainingActionOutcome.Success(redactedMsg)
        } else {
            TrainingActionOutcome.Failed(redactedMsg)
        }
    }

    suspend fun cancelTrainingJob(jobId: String): TrainingActionOutcome {
        val auth = authStateFlow.value
        val ownerId = (auth as? AuthState.SignedIn)?.uid ?: "local_user"
        val role = TrainingSecurityPolicy.resolveRole(auth)
        val existing = dao.getJobById(jobId)?.toDomain()
            ?: return TrainingActionOutcome.Failed("Training job not found.")

        val access = TrainingSecurityPolicy.checkAccess(auth, TrainingOperation.CANCEL_OWN_JOB, targetOwnerId = existing.ownerId)
        if (access is PolicyCheckResult.Denied) {
            recordAudit(ownerId, role, "CANCEL_TRAINING_JOB", "job", jobId, AuditOutcome.DENIED, access.reason)
            postBanner(access.reason, isError = true)
            return TrainingActionOutcome.Denied(access.reason)
        }

        val workerCancel = workerProvider.cancelJob(ownerId, jobId, _endpointConfig.value)
        val now = clockMillis()
        val updated = existing.copy(
            status = TrainingJobStatus.CANCELLED,
            statusReason = TrainingSecurityPolicy.redactSensitiveText(workerCancel.message, 250),
            logs = existing.logs + "[Lab] Cancelled by owner ($now).",
            updatedAt = now,
            completedAt = now
        )
        dao.upsertJob(TrainingJobEntity.fromDomain(updated, SyncRecordStatus.PENDING_UPLOAD))
        cloudTransport?.upsertJob(ownerId, updated)
        recordAudit(ownerId, role, "CANCEL_TRAINING_JOB", "job", jobId, AuditOutcome.ALLOWED, "Job cancelled cleanly.")
        postBanner("Job '${existing.jobName}' cancelled.", isError = false)
        return TrainingActionOutcome.Success("Job cancelled")
    }

    suspend fun updateBudgetPolicy(updatedPolicy: TrainingBudgetPolicy): TrainingActionOutcome {
        val auth = authStateFlow.value
        val ownerId = (auth as? AuthState.SignedIn)?.uid ?: "local_user"
        val role = TrainingSecurityPolicy.resolveRole(auth)
        val access = TrainingSecurityPolicy.checkAccess(auth, TrainingOperation.UPDATE_BUDGET_POLICY)
        if (access is PolicyCheckResult.Denied) {
            recordAudit(ownerId, role, "UPDATE_BUDGET_POLICY", "policy", ownerId, AuditOutcome.DENIED, access.reason)
            postBanner(access.reason, isError = true)
            return TrainingActionOutcome.Denied(access.reason)
        }
        val normalized = updatedPolicy.copy(
            ownerId = ownerId,
            monthlyBudgetUsd = updatedPolicy.monthlyBudgetUsd.coerceIn(0.0, 10_000.0),
            perJobSpendLimitUsd = updatedPolicy.perJobSpendLimitUsd.coerceIn(0.0, updatedPolicy.monthlyBudgetUsd.coerceAtLeast(1.0)),
            maxGpuDurationMinutes = updatedPolicy.maxGpuDurationMinutes.coerceIn(5, 1440),
            maxConcurrentJobs = updatedPolicy.maxConcurrentJobs.coerceIn(1, 5),
            jobTimeoutMinutes = updatedPolicy.jobTimeoutMinutes.coerceIn(10, 2880),
            updatedAt = clockMillis()
        )
        dao.upsertBudgetPolicy(TrainingBudgetPolicyEntity.fromDomain(normalized))
        cloudTransport?.upsertBudgetPolicy(ownerId, normalized)
        recordAudit(ownerId, role, "UPDATE_BUDGET_POLICY", "policy", ownerId, AuditOutcome.ALLOWED, "TrainingEnabled=${normalized.trainingExecutionEnabled}, Cap=\$${normalized.monthlyBudgetUsd}")
        postBanner("Cost governance policy saved.", isError = false)
        return TrainingActionOutcome.Success("Budget policy updated")
    }

    suspend fun updateCloudEndpointConfig(newConfig: CloudInfraEndpointConfig): TrainingActionOutcome {
        val auth = authStateFlow.value
        val ownerId = (auth as? AuthState.SignedIn)?.uid ?: "local_user"
        val role = TrainingSecurityPolicy.resolveRole(auth)
        val access = TrainingSecurityPolicy.checkAccess(auth, TrainingOperation.CONFIGURE_CLOUD_ENDPOINTS)
        if (access is PolicyCheckResult.Denied) {
            recordAudit(ownerId, role, "CONFIGURE_CLOUD_ENDPOINTS", "infra", "endpoints", AuditOutcome.DENIED, access.reason)
            postBanner(access.reason, isError = true)
            return TrainingActionOutcome.Denied(access.reason)
        }
        val clean = newConfig.copy(
            backendApiBaseUrl = newConfig.backendApiBaseUrl.trim(),
            objectStorageBucket = newConfig.objectStorageBucket.trim(),
            gpuWorkerEndpointUrl = newConfig.gpuWorkerEndpointUrl.trim(),
            jobQueueName = newConfig.jobQueueName.trim(),
            lastProbeAtMillis = clockMillis()
        )
        if (clean.backendApiBaseUrl.isNotBlank() && !TrainingSecurityPolicy.isValidSignedUrl(clean.backendApiBaseUrl)) {
            val msg = "Backend API URL must be a non-localhost HTTPS URL."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }
        if (clean.gpuWorkerEndpointUrl.isNotBlank() && !TrainingSecurityPolicy.isValidSignedUrl(clean.gpuWorkerEndpointUrl)) {
            val msg = "GPU Worker URL must be a non-localhost HTTPS URL."
            postBanner(msg, isError = true)
            return TrainingActionOutcome.Failed(msg)
        }
        saveEndpointConfig(clean)
        _endpointConfig.value = clean
        refreshDiagnostics()
        recordAudit(ownerId, role, "CONFIGURE_CLOUD_ENDPOINTS", "infra", "endpoints", AuditOutcome.ALLOWED, "Updated cloud endpoint metadata")
        postBanner("Cloud infrastructure endpoints updated.", isError = false)
        return TrainingActionOutcome.Success("Cloud endpoints saved")
    }

    suspend fun runLocalRetrievalBenchmark(): TrainingActionOutcome {
        val auth = authStateFlow.value
        val ownerId = (auth as? AuthState.SignedIn)?.uid ?: "local_user"
        val role = TrainingSecurityPolicy.resolveRole(auth)
        val access = TrainingSecurityPolicy.checkAccess(auth, TrainingOperation.RUN_LOCAL_EVALUATION)
        if (access is PolicyCheckResult.Denied) {
            postBanner(access.reason, isError = true)
            return TrainingActionOutcome.Denied(access.reason)
        }
        val summary = evaluationRunner.runRetrievalEvaluation(emptyList(), "English")
        _latestLocalEval.value = summary
        val models = dao.getModelsForOwnerSync(ownerId).map { it.toDomain() }
        _latestRoutingPreview.value = AdaptiveModelOrchestrator.planRouteForPrompt(
            prompt = "Compare transformer LoRA vs QLoRA memory usage",
            registeredModels = models,
            firebaseConfigured = firebaseInitProvider()
        )
        recordAudit(ownerId, role, "RUN_LOCAL_EVALUATION", "retrieval", summary.evalId, AuditOutcome.ALLOWED, "Precision@3=${summary.retrievalPrecisionAt3}")
        postBanner("Local RAG benchmark complete (Precision@3=${"%.2f".format(Locale.US, summary.retrievalPrecisionAt3 ?: 0.0)}).", isError = false)
        return TrainingActionOutcome.Success("Local evaluation completed")
    }

    suspend fun refreshDiagnostics(): CloudInfraMonitorSnapshot {
        val checks = collectTrainingLabDiagnostics()
        val overall = when {
            checks.any { it.status == TrainingLabCheckStatus.ERROR } -> TrainingLabCheckStatus.ERROR
            checks.any { it.status == TrainingLabCheckStatus.UNAUTHORIZED } -> TrainingLabCheckStatus.UNAUTHORIZED
            checks.any { it.status == TrainingLabCheckStatus.DISCONNECTED } -> TrainingLabCheckStatus.DISCONNECTED
            checks.all { it.status == TrainingLabCheckStatus.CONNECTED } -> TrainingLabCheckStatus.CONNECTED
            checks.any { it.status == TrainingLabCheckStatus.DEGRADED } -> TrainingLabCheckStatus.DEGRADED
            else -> TrainingLabCheckStatus.NOT_CONFIGURED
        }
        val snapshot = CloudInfraMonitorSnapshot(
            config = _endpointConfig.value,
            checks = checks,
            lastCheckedAtMillis = clockMillis(),
            overallStatus = overall
        )
        _infraMonitor.value = snapshot
        return snapshot
    }

    suspend fun collectTrainingLabDiagnostics(): List<TrainingLabDiagnosticCheck> {
        val auth = authStateFlow.value
        val online = isOnlineFlow.value
        val cfg = _endpointConfig.value
        val ownerId = (auth as? AuthState.SignedIn)?.uid ?: "local_user"
        val role = TrainingSecurityPolicy.resolveRole(auth)

        val backendCheck = if (!online && cfg.hasBackendUrl) {
            TrainingLabDiagnosticCheck(
                id = "training_backend",
                title = "Backend Availability",
                status = TrainingLabCheckStatus.DISCONNECTED,
                summary = "Device offline — cannot probe Cloud Run backend",
                guidance = "Reconnect to Wi-Fi or mobile data."
            )
        } else {
            backendClient.checkHealth(cfg)
        }

        val storageCheck = storageProvider.probeStorage(cfg)

        val datasetCount = dao.getDatasetsForOwnerSync(ownerId).size
        val datasetCheck = TrainingLabDiagnosticCheck(
            id = "training_dataset_registry",
            title = "Dataset Registry",
            status = TrainingLabCheckStatus.CONNECTED,
            summary = "Room local metadata store active ($datasetCount dataset(s)) • Remote Firestore ${if (auth is AuthState.SignedIn) "ready on sync" else "guest-isolated"}"
        )

        val modelCount = dao.getModelsForOwnerSync(ownerId).size
        val modelCheck = TrainingLabDiagnosticCheck(
            id = "training_model_registry",
            title = "Model Registry",
            status = TrainingLabCheckStatus.CONNECTED,
            summary = "Room local model registry active ($modelCount versioned model(s))"
        )

        val jobCount = dao.getJobsForOwnerSync(ownerId).size
        val queueCheck = TrainingLabDiagnosticCheck(
            id = "training_job_queue",
            title = "Training Job Queue",
            status = if (cfg.hasJobQueue && cfg.hasBackendUrl) {
                if (online) TrainingLabCheckStatus.DISCONNECTED else TrainingLabCheckStatus.DISCONNECTED
            } else {
                TrainingLabCheckStatus.NOT_CONFIGURED
            },
            summary = if (cfg.hasJobQueue) {
                "Queue '${cfg.jobQueueName}' saved locally ($jobCount job record(s)); backend dispatcher unattached"
            } else {
                "Cloud Tasks / PubSub queue not configured ($jobCount local job draft(s))"
            },
            guidance = "Create a Cloud Tasks queue and attach Cloud Run dispatcher for live queueing."
        )

        val workerProbe = workerProvider.probeWorker(cfg)
        val workerCheck = TrainingLabDiagnosticCheck(
            id = "training_gpu_worker",
            title = "GPU Worker Availability",
            status = workerProbe.status,
            summary = workerProbe.detail,
            guidance = workerProbe.guidance
        )

        val authCheck = when (auth) {
            is AuthState.SignedIn -> TrainingLabDiagnosticCheck(
                id = "training_auth",
                title = "Training Authentication & RBAC",
                status = TrainingLabCheckStatus.CONNECTED,
                summary = "Signed in • Role=${role.displayName}"
            )
            AuthState.Guest -> TrainingLabDiagnosticCheck(
                id = "training_auth",
                title = "Training Authentication & RBAC",
                status = TrainingLabCheckStatus.UNAUTHORIZED,
                summary = "Guest mode (read-only) — Google Sign-In required for write/admin operations",
                guidance = "Sign in with Google to register datasets or manage training policies."
            )
            AuthState.SigningIn -> TrainingLabDiagnosticCheck(
                id = "training_auth",
                title = "Training Authentication & RBAC",
                status = TrainingLabCheckStatus.DEGRADED,
                summary = "Google Sign-In in progress"
            )
            is AuthState.Error -> TrainingLabDiagnosticCheck(
                id = "training_auth",
                title = "Training Authentication & RBAC",
                status = TrainingLabCheckStatus.ERROR,
                summary = "Authentication error — sign-in required",
                guidance = "Retry Google Sign-In from Account settings."
            )
        }

        val firebaseReady = firebaseInitProvider()
        val configCheck = TrainingLabDiagnosticCheck(
            id = "training_config",
            title = "Configuration Completeness",
            status = when {
                cfg.hasBackendUrl && cfg.hasStorageBucket && cfg.hasWorkerEndpoint && firebaseReady -> TrainingLabCheckStatus.CONNECTED
                firebaseReady -> TrainingLabCheckStatus.DEGRADED
                else -> TrainingLabCheckStatus.NOT_CONFIGURED
            },
            summary = "Firebase=${if (firebaseReady) "OK" else "MISSING"} • Backend=${if (cfg.hasBackendUrl) "SET" else "UNSET"} • Bucket=${if (cfg.hasStorageBucket) "SET" else "UNSET"} • Worker=${if (cfg.hasWorkerEndpoint) "SET" else "UNSET"}",
            guidance = "Configure missing cloud endpoints in Cloud Infrastructure Monitor when ready to deploy."
        )

        return listOf(
            backendCheck,
            storageCheck,
            datasetCheck,
            modelCheck,
            queueCheck,
            workerCheck,
            authCheck,
            configCheck
        )
    }

    suspend fun formatRedactedDiagnosticsReport(): String {
        val snap = refreshDiagnostics()
        val state = uiState.value
        return buildString {
            appendLine("=== YUZIN AI TRAINING LAB INFRASTRUCTURE REPORT ===")
            appendLine("Overall Status: ${snap.overallStatus.name}")
            appendLine("Role Mode: ${state.role.name} • Online=${state.isNetworkOnline} • Firebase=${state.firebaseInitialized}")
            appendLine("Counts: Datasets=${state.overview.datasetCount} (Approved=${state.overview.approvedDatasetCount}) • Models=${state.overview.modelCount} • Jobs=${state.jobs.size}")
            appendLine("Policy: TrainingEnabled=${state.budgetPolicy.trainingExecutionEnabled} • MonthlyCap=\$${"%.2f".format(Locale.US, state.budgetPolicy.monthlyBudgetUsd)} • ActualSpend=\$${"%.2f".format(Locale.US, state.overview.actualSpentUsd)}")
            appendLine()
            appendLine("[8-Check Training Lab Matrix]")
            snap.checks.forEach { check ->
                appendLine("- ${check.title} [${check.status.name}]: ${TrainingSecurityPolicy.redactSensitiveText(check.summary, 240)}")
                if (check.guidance.isNotBlank()) {
                    appendLine("  Guidance: ${TrainingSecurityPolicy.redactSensitiveText(check.guidance, 200)}")
                }
            }
            appendLine()
            appendLine("Privacy Notice: Zero emails, UIDs, signed URL parameters, API keys, or private conversations are included.")
        }.trim()
    }

    private fun computeMeasuredLocalStorageBytes(core: CoreLabEntities): Long {
        val approxJsonBytes = core.datasets.sumOf { it.name.length + it.description.length + it.checksumSha256.length + 128L } +
            core.models.sumOf { it.name.length + it.sourceRepository.length + 192L } +
            core.jobs.sumOf { it.jobName.length + it.logs.sumOf { l -> l.length } + 192L }
        val dbFile = try {
            File(context.getDatabasePath("yuzin_database").absolutePath)
        } catch (_: Exception) {
            null
        }
        return if (dbFile != null && dbFile.exists() && approxJsonBytes == 0L) 0L else approxJsonBytes
    }

    private suspend fun recordAudit(
        actorUid: String,
        actorRole: TrainingRole,
        action: String,
        targetType: String,
        targetId: String,
        outcome: AuditOutcome,
        reason: String
    ) {
        val redactedReason = TrainingSecurityPolicy.redactSensitiveText(reason, 300)
        val event = TrainingAuditEvent(
            eventId = "audit_${UUID.randomUUID().toString().take(12)}",
            actorUid = actorUid,
            actorRole = actorRole,
            action = action,
            targetType = targetType,
            targetId = TrainingSecurityPolicy.redactSensitiveText(targetId, 120),
            outcome = outcome,
            reason = redactedReason,
            timestampMillis = clockMillis()
        )
        dao.insertAuditEvent(TrainingAuditEventEntity.fromDomain(event))
        if (actorUid != "local_user") {
            cloudTransport?.appendAuditEvent(actorUid, event)
        }
    }

    private fun postBanner(message: String, isError: Boolean) {
        _statusBanner.value = TrainingSecurityPolicy.redactSensitiveText(message, 260) to isError
    }

    private fun bumpPatchVersion(version: String): String {
        val parts = version.trim().split('.')
        return if (parts.size == 3 && parts.all { it.toIntOrNull() != null }) {
            "${parts[0]}.${parts[1]}.${parts[2].toInt() + 1}"
        } else {
            "${version.trim().ifBlank { "1.0" }}.1"
        }
    }

    private fun loadEndpointConfig(): CloudInfraEndpointConfig {
        return CloudInfraEndpointConfig(
            backendApiBaseUrl = prefs.getString("backend_url", "").orEmpty(),
            objectStorageBucket = prefs.getString("storage_bucket", "").orEmpty(),
            gpuWorkerEndpointUrl = prefs.getString("worker_url", "").orEmpty(),
            jobQueueName = prefs.getString("queue_name", "").orEmpty(),
            lastProbeAtMillis = prefs.getLong("last_probe", 0L).takeIf { it > 0L }
        )
    }

    private fun saveEndpointConfig(cfg: CloudInfraEndpointConfig) {
        prefs.edit()
            .putString("backend_url", cfg.backendApiBaseUrl)
            .putString("storage_bucket", cfg.objectStorageBucket)
            .putString("worker_url", cfg.gpuWorkerEndpointUrl)
            .putString("queue_name", cfg.jobQueueName)
            .putLong("last_probe", cfg.lastProbeAtMillis ?: 0L)
            .apply()
    }

    private data class CoreLabEntities(
        val datasets: List<DatasetRecord>,
        val models: List<RegisteredModelRecord>,
        val jobs: List<TrainingJobRecord>,
        val policy: TrainingBudgetPolicy,
        val audits: List<TrainingAuditEvent>
    )

    private data class MetaExtras(
        val latestEval: ModelEvaluationSummary?,
        val latestRouting: RoutingPlanDecision?,
        val banner: Pair<String?, Boolean>,
        val loadState: TrainingLabLoadState
    )
}
