package com.example.domain.training

import com.example.data.model.AuthState
import com.example.domain.memory.MemoryPrivacyFilter
import java.security.MessageDigest
import java.util.Locale
import java.util.regex.Pattern

sealed interface PolicyCheckResult {
    data object Allowed : PolicyCheckResult
    data class Denied(val reason: String, val isUnauthorized: Boolean = false) : PolicyCheckResult
}

data class DatasetUploadValidationResult(
    val isValid: Boolean,
    val errors: List<String> = emptyList(),
    val warnings: List<String> = emptyList(),
    val piiDetected: Boolean = false
)

enum class TrainingOperation {
    VIEW_EDUCATIONAL_OVERVIEW,
    REGISTER_OWN_DATASET,
    UPDATE_OWN_DATASET,
    APPROVE_OR_REJECT_DATASET,
    ARCHIVE_DATASET,
    REGISTER_OR_MANAGE_MODEL,
    ROLLBACK_OR_DEPLOY_MODEL,
    CREATE_TRAINING_JOB,
    CANCEL_OWN_JOB,
    LAUNCH_BILLABLE_TRAINING,
    UPDATE_BUDGET_POLICY,
    CONFIGURE_CLOUD_ENDPOINTS,
    RUN_LOCAL_EVALUATION
}

/**
 * RBAC, ownership isolation, upload hygiene, private conversation consent enforcement,
 * and PII/secret redaction for Yuzin AI Training Lab.
 */
object TrainingSecurityPolicy {

    const val MAX_CLIENT_UPLOAD_BYTES: Long = 50L * 1024L * 1024L // 50 MB client safety limit
    const val MIN_DATASET_NAME_LEN: Int = 3
    const val MAX_DATASET_NAME_LEN: Int = 120

    private val DEFAULT_ADMIN_EMAILS: Set<String> = setOf(
        "atharvapandit555@gmail.com"
    )

    private val SIGNED_URL_SENSITIVE_PARAMS = Pattern.compile(
        """(?i)([?&](?:X-Goog-Signature|X-Goog-Credential|X-Amz-Signature|X-Amz-Credential|Signature|GoogleAccessId|token|key|auth|sig|access_token)=)[^&\s]+"""
    )
    private val HF_TOKEN_PATTERN = Pattern.compile("""\bhf_[A-Za-z0-9]{10,}\b""")
    private val PRIVATE_KEY_HEADER_PATTERN = Pattern.compile("""-----BEGIN [A-Z ]*PRIVATE KEY-----""")
    private val UID_PATTERN = Pattern.compile("""(?i)\b(uid|userId|ownerId|actorUid)\s*[:=]\s*[A-Za-z0-9_\-]{6,}""")

    fun resolveRole(
        authState: AuthState,
        adminEmailsAllowlist: Set<String> = DEFAULT_ADMIN_EMAILS,
        adminUidAllowlist: Set<String> = emptySet()
    ): TrainingRole {
        val signedIn = authState as? AuthState.SignedIn ?: return TrainingRole.GUEST_READ_ONLY
        val emailLower = signedIn.email.trim().lowercase(Locale.ROOT)
        return if ((emailLower.isNotBlank() && emailLower in adminEmailsAllowlist.map { it.lowercase(Locale.ROOT) }) ||
            signedIn.uid in adminUidAllowlist
        ) {
            TrainingRole.LAB_ADMIN
        } else {
            TrainingRole.USER_OWNER
        }
    }

    fun checkAccess(
        authState: AuthState,
        operation: TrainingOperation,
        targetOwnerId: String? = null,
        adminEmailsAllowlist: Set<String> = DEFAULT_ADMIN_EMAILS,
        adminUidAllowlist: Set<String> = emptySet()
    ): PolicyCheckResult {
        if (operation == TrainingOperation.VIEW_EDUCATIONAL_OVERVIEW) {
            return PolicyCheckResult.Allowed
        }

        val signedIn = authState as? AuthState.SignedIn
            ?: return PolicyCheckResult.Denied(
                reason = "Sign in with Google is required for Training Lab write or administrative actions. Guest mode is read-only.",
                isUnauthorized = true
            )

        val role = resolveRole(signedIn, adminEmailsAllowlist, adminUidAllowlist)

        // Strict cross-user isolation check whenever a resource owner is specified
        if (!targetOwnerId.isNullOrBlank() && targetOwnerId != signedIn.uid) {
            return PolicyCheckResult.Denied(
                reason = "Cross-user access denied: resource belongs to another user account.",
                isUnauthorized = true
            )
        }

        return when (operation) {
            TrainingOperation.VIEW_EDUCATIONAL_OVERVIEW -> PolicyCheckResult.Allowed
            TrainingOperation.REGISTER_OWN_DATASET,
            TrainingOperation.UPDATE_OWN_DATASET,
            TrainingOperation.CANCEL_OWN_JOB,
            TrainingOperation.RUN_LOCAL_EVALUATION -> PolicyCheckResult.Allowed

            TrainingOperation.APPROVE_OR_REJECT_DATASET,
            TrainingOperation.ARCHIVE_DATASET,
            TrainingOperation.REGISTER_OR_MANAGE_MODEL,
            TrainingOperation.ROLLBACK_OR_DEPLOY_MODEL,
            TrainingOperation.CREATE_TRAINING_JOB,
            TrainingOperation.LAUNCH_BILLABLE_TRAINING,
            TrainingOperation.UPDATE_BUDGET_POLICY,
            TrainingOperation.CONFIGURE_CLOUD_ENDPOINTS -> {
                if (role == TrainingRole.LAB_ADMIN) {
                    PolicyCheckResult.Allowed
                } else {
                    PolicyCheckResult.Denied(
                        reason = "Lab Administrator authorization required for ${operation.name.lowercase(Locale.ROOT).replace('_', ' ')}.",
                        isUnauthorized = true
                    )
                }
            }
        }
    }

    fun validateDatasetRegistration(
        name: String,
        description: String,
        source: String,
        license: String,
        fileNameOrPath: String,
        fileFormat: DatasetFormat,
        fileSizeBytes: Long,
        checksumSha256: String,
        datasetType: DatasetType,
        privacyClassification: PrivacyClassification,
        privateConversationOptInConfirmed: Boolean,
        policy: TrainingBudgetPolicy,
        sampleContentForScan: String = ""
    ): DatasetUploadValidationResult {
        val errors = mutableListOf<String>()
        val warnings = mutableListOf<String>()
        val cleanName = name.trim()

        if (cleanName.length < MIN_DATASET_NAME_LEN || cleanName.length > MAX_DATASET_NAME_LEN) {
            errors.add("Dataset name must be between $MIN_DATASET_NAME_LEN and $MAX_DATASET_NAME_LEN characters.")
        }
        if (description.isBlank()) {
            errors.add("Dataset description is required for provenance tracking.")
        }
        if (source.isBlank()) {
            errors.add("Dataset source must be specified.")
        }
        if (license.isBlank()) {
            errors.add("Dataset license must be declared before registration.")
        }
        if (fileNameOrPath.contains("..") || fileNameOrPath.contains('\\')) {
            errors.add("Unsafe file path characters detected; relative traversal is blocked.")
        }
        if (fileSizeBytes < 0L) {
            errors.add("File size cannot be negative.")
        } else if (fileSizeBytes > MAX_CLIENT_UPLOAD_BYTES) {
            errors.add("File size (${fileSizeBytes / (1024 * 1024)} MB) exceeds the 50 MB client safety upload limit.")
        }
        if (checksumSha256.isNotBlank() && !checksumSha256.matches(Regex("^[a-fA-F0-9]{16,64}$"))) {
            errors.add("Checksum must be a valid hexadecimal SHA-256 digest.")
        }

        // Strict private-conversation consent & PII block
        if (privacyClassification == PrivacyClassification.RESTRICTED_PII_BLOCKED) {
            errors.add("Datasets classified as Restricted PII are strictly blocked from training ingestion.")
        }
        val isConversationData = datasetType == DatasetType.CONVERSATION_OPTIN ||
            privacyClassification == PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION
        if (isConversationData) {
            if (!privateConversationOptInConfirmed) {
                errors.add("Private conversation or personal memory data requires explicit user opt-in confirmation.")
            }
            if (!policy.allowPrivateConversationTrainingOptIn) {
                errors.add("Global Training Lab policy currently keeps private conversation training disabled.")
            }
        }

        val combinedScanText = "$cleanName\n$description\n$sampleContentForScan"
        val piiDetected = MemoryPrivacyFilter.containsSensitiveData(combinedScanText)
        if (piiDetected) {
            errors.add("Sensitive credentials, tokens, payment numbers, or ID patterns detected in dataset metadata/sample.")
        }

        if (!fileFormat.supportsLocalTextPreview) {
            warnings.add("${fileFormat.name} requires server-side document parser worker for full text extraction (metadata registered safely).")
        }

        return DatasetUploadValidationResult(
            isValid = errors.isEmpty(),
            errors = errors,
            warnings = warnings,
            piiDetected = piiDetected
        )
    }

    fun isValidSignedUrl(url: String): Boolean {
        val clean = url.trim()
        if (clean.isEmpty() || clean.length > 2048) return false
        val uri = try {
            java.net.URI(clean)
        } catch (_: Exception) {
            return false
        }
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "https") return false
        if (uri.userInfo != null) return false
        val host = uri.host?.lowercase(Locale.ROOT)?.trim('[', ']') ?: return false
        if (host.isBlank()) return false
        if (host == "localhost" || host == "localhost.localdomain" || host == "::1" || host == "0.0.0.0") {
            return false
        }
        if (host.startsWith("127.") || host.startsWith("169.254.") || host.startsWith("10.") || host.startsWith("192.168.")) {
            return false
        }
        if (host.startsWith("fe80:") || host.startsWith("fc") || host.startsWith("fd")) {
            return false
        }
        val ipv4Match = Regex("""^172\.(\d{1,3})\.\d{1,3}\.\d{1,3}$""").matchEntire(host)
        if (ipv4Match != null) {
            val secondOctet = ipv4Match.groupValues[1].toIntOrNull() ?: return false
            if (secondOctet in 16..31) return false
        }
        return true
    }

    fun isValidDatasetTransition(from: DatasetLifecycleStatus, to: DatasetLifecycleStatus): Boolean {
        if (from == to) return true
        return when (from) {
            DatasetLifecycleStatus.IMPORTED -> to in setOf(DatasetLifecycleStatus.VALIDATING, DatasetLifecycleStatus.REJECTED, DatasetLifecycleStatus.ARCHIVED)
            DatasetLifecycleStatus.VALIDATING -> to in setOf(DatasetLifecycleStatus.VALIDATED, DatasetLifecycleStatus.REJECTED, DatasetLifecycleStatus.ARCHIVED)
            DatasetLifecycleStatus.VALIDATED -> to in setOf(DatasetLifecycleStatus.APPROVED, DatasetLifecycleStatus.REJECTED, DatasetLifecycleStatus.ARCHIVED)
            DatasetLifecycleStatus.REJECTED -> to in setOf(DatasetLifecycleStatus.VALIDATING, DatasetLifecycleStatus.ARCHIVED)
            DatasetLifecycleStatus.APPROVED -> to in setOf(DatasetLifecycleStatus.ARCHIVED)
            DatasetLifecycleStatus.ARCHIVED -> false
        }
    }

    fun isValidModelTransition(from: ModelLifecycleStatus, to: ModelLifecycleStatus): Boolean {
        if (from == to) return true
        return when (from) {
            ModelLifecycleStatus.REGISTERED -> to in setOf(ModelLifecycleStatus.VALIDATING, ModelLifecycleStatus.READY, ModelLifecycleStatus.FAILED, ModelLifecycleStatus.ARCHIVED)
            ModelLifecycleStatus.VALIDATING -> to in setOf(ModelLifecycleStatus.READY, ModelLifecycleStatus.FAILED, ModelLifecycleStatus.ARCHIVED)
            ModelLifecycleStatus.READY -> to in setOf(ModelLifecycleStatus.TRAINING, ModelLifecycleStatus.EVALUATING, ModelLifecycleStatus.DEPLOYED, ModelLifecycleStatus.ARCHIVED)
            ModelLifecycleStatus.TRAINING -> to in setOf(ModelLifecycleStatus.EVALUATING, ModelLifecycleStatus.READY, ModelLifecycleStatus.FAILED, ModelLifecycleStatus.ARCHIVED)
            ModelLifecycleStatus.EVALUATING -> to in setOf(ModelLifecycleStatus.READY, ModelLifecycleStatus.DEPLOYED, ModelLifecycleStatus.FAILED, ModelLifecycleStatus.ARCHIVED)
            ModelLifecycleStatus.DEPLOYED -> to in setOf(ModelLifecycleStatus.READY, ModelLifecycleStatus.ARCHIVED)
            ModelLifecycleStatus.FAILED -> to in setOf(ModelLifecycleStatus.VALIDATING, ModelLifecycleStatus.ARCHIVED)
            ModelLifecycleStatus.ARCHIVED -> to == ModelLifecycleStatus.READY // Rollback/restore support
        }
    }

    fun sanitizeStorageFilename(rawName: String): String {
        val base = rawName.substringAfterLast('/').substringAfterLast('\\')
            .replace(Regex("[^a-zA-Z0-9._\\-]"), "_")
            .trim('_')
        return base.ifBlank { "dataset_artifact.jsonl" }.take(128)
    }

    fun computeSha256Hex(content: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(content.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun redactSensitiveText(raw: String, maxLength: Int = 400): String {
        if (raw.isBlank()) return ""
        var clean = MemoryPrivacyFilter.redactTechnicalError(raw, maxLength = maxLength * 2)
        clean = SIGNED_URL_SENSITIVE_PARAMS.matcher(clean).replaceAll("$1[REDACTED]")
        clean = HF_TOKEN_PATTERN.matcher(clean).replaceAll("[REDACTED_HF_TOKEN]")
        clean = PRIVATE_KEY_HEADER_PATTERN.matcher(clean).replaceAll("[REDACTED_PRIVATE_KEY]")
        clean = UID_PATTERN.matcher(clean).replaceAll("$1=[REDACTED_UID]")
        return clean.take(maxLength)
    }
}

/**
 * Budget, concurrency, duration, and explicit-confirmation guardrails for Training Lab jobs.
 * Never claims estimated costs are actual cloud billing.
 */
object TrainingCostGovernance {

    fun estimateJobCostAndDuration(
        method: FineTuningMethod,
        hardwareProfile: GpuHardwareProfile,
        totalDatasetRecords: Int,
        hyperparameters: TrainingHyperparameters
    ): Pair<Int, Double> {
        val records = totalDatasetRecords.coerceAtLeast(100)
        val baseMinutes = when (method) {
            FineTuningMethod.EVALUATION_ONLY -> ((records / 120.0) * 3.0).toInt().coerceIn(5, 45)
            FineTuningMethod.LORA, FineTuningMethod.QLORA -> {
                val factor = (records / 1000.0) * hyperparameters.epochs.coerceAtLeast(1) * 18.0
                factor.toInt().coerceIn(15, 240)
            }
            FineTuningMethod.SFT -> {
                val factor = (records / 1000.0) * hyperparameters.epochs.coerceAtLeast(1) * 28.0
                factor.toInt().coerceIn(25, 360)
            }
            FineTuningMethod.CONTINUED_PRETRAINING -> {
                val factor = (records / 1000.0) * hyperparameters.epochs.coerceAtLeast(1) * 55.0
                factor.toInt().coerceIn(45, 720)
            }
            FineTuningMethod.NONE_BASE -> 5
        }
        val estimatedHours = baseMinutes / 60.0
        val estimatedCost = ((estimatedHours * hardwareProfile.estimatedHourlyUsd) * 100.0).toInt() / 100.0
        return baseMinutes to estimatedCost
    }

    fun evaluateLaunchGuardrails(
        policy: TrainingBudgetPolicy,
        estimatedCostUsd: Double,
        estimatedDurationMinutes: Int,
        activeJobsCount: Int,
        userConfirmedBillableAction: Boolean,
        isEvaluationOnly: Boolean = false
    ): PolicyCheckResult {
        if (!policy.trainingExecutionEnabled && !isEvaluationOnly) {
            return PolicyCheckResult.Denied(
                reason = "Training execution is disabled by default for cost protection. Enable it in Cost Governance Policy before launching GPU jobs."
            )
        }
        if (policy.requireExplicitBillableConfirmation && !userConfirmedBillableAction && estimatedCostUsd > 0.0) {
            return PolicyCheckResult.Denied(
                reason = "Explicit user confirmation is required before running a billable cloud operation."
            )
        }
        if (activeJobsCount >= policy.maxConcurrentJobs) {
            return PolicyCheckResult.Denied(
                reason = "Concurrency limit reached ($activeJobsCount/${policy.maxConcurrentJobs} active jobs)."
            )
        }
        if (estimatedDurationMinutes > policy.maxGpuDurationMinutes && !isEvaluationOnly) {
            return PolicyCheckResult.Denied(
                reason = "Estimated GPU duration (${estimatedDurationMinutes}m) exceeds policy limit (${policy.maxGpuDurationMinutes}m)."
            )
        }
        if (estimatedCostUsd > policy.perJobSpendLimitUsd) {
            return PolicyCheckResult.Denied(
                reason = "Estimated job cost (\$${"%.2f".format(estimatedCostUsd)}) exceeds per-job limit (\$${"%.2f".format(policy.perJobSpendLimitUsd)})."
            )
        }
        if (policy.monthlySpentUsd + estimatedCostUsd > policy.monthlyBudgetUsd) {
            return PolicyCheckResult.Denied(
                reason = "Monthly budget cap (\$${"%.2f".format(policy.monthlyBudgetUsd)}) would be exceeded by this job."
            )
        }
        return PolicyCheckResult.Allowed
    }
}
