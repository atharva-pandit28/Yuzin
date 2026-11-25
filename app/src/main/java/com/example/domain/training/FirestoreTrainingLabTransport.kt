package com.example.domain.training

import android.content.Context
import com.example.R
import com.example.domain.account.FirestoreErrorHandler
import com.example.domain.account.OperationType
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

interface TrainingLabCloudTransport {
    suspend fun isFirestoreReachable(uid: String): Boolean
    suspend fun upsertDataset(uid: String, record: DatasetRecord): Result<Unit>
    suspend fun upsertModel(uid: String, record: RegisteredModelRecord): Result<Unit>
    suspend fun upsertJob(uid: String, record: TrainingJobRecord): Result<Unit>
    suspend fun upsertBudgetPolicy(uid: String, policy: TrainingBudgetPolicy): Result<Unit>
    suspend fun appendAuditEvent(uid: String, event: TrainingAuditEvent): Result<Unit>
}

/**
 * Owner-isolated Firestore metadata transport for Yuzin Training Lab.
 * Stores metadata, lifecycle state, cost policies, and redacted audit events under /users/{uid}/training_*.
 * Never stores large binary weights, raw private conversations, tokens, or signed URL secrets.
 */
class FirestoreTrainingLabTransport(
    private val context: Context
) : TrainingLabCloudTransport {

    private fun firestoreOrNull(): FirebaseFirestore? {
        return try {
            val dbId = context.getString(R.string.firestore_database_id)
            FirebaseFirestore.getInstance(dbId)
        } catch (_: Exception) {
            null
        }
    }

    override suspend fun isFirestoreReachable(uid: String): Boolean {
        if (uid.isBlank() || uid == "local_user") return false
        val db = firestoreOrNull() ?: return false
        return try {
            db.collection("users").document(uid).collection("training_policies")
                .limit(1)
                .get()
                .await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun upsertDataset(uid: String, record: DatasetRecord): Result<Unit> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val docId = sanitizeDocId("${record.id}_${record.version}")
        val ref = db.collection("users").document(uid).collection("training_datasets").document(docId)
        val path = "users/$uid/training_datasets/$docId"
        val fields = mapOf(
            "name" to record.name.take(120),
            "description" to TrainingSecurityPolicy.redactSensitiveText(record.description, 500),
            "subject" to record.subject.take(120),
            "domain" to record.domain.take(120),
            "datasetType" to record.datasetType.name,
            "language" to record.language.take(40),
            "source" to record.source.take(200),
            "provenance" to record.provenance.take(200),
            "license" to record.license.take(80),
            "fileFormat" to record.fileFormat.name,
            "storageReference" to TrainingSecurityPolicy.redactSensitiveText(record.storageReference, 500),
            "fileSizeBytes" to record.fileSizeBytes,
            "recordCount" to record.recordCount,
            "version" to record.version.take(40),
            "checksumSha256" to record.checksumSha256.take(64),
            "privacyClassification" to record.privacyClassification.name,
            "validationStatus" to record.validationStatus.take(60),
            "lifecycleStatus" to record.lifecycleStatus.name,
            "privateConversationOptInConfirmed" to record.privateConversationOptInConfirmed,
            "clientUpdatedAt" to record.updatedAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return writeWithServerTimestamps(ref, path, mapOf("userId" to uid, "datasetId" to record.id), fields)
    }

    override suspend fun upsertModel(uid: String, record: RegisteredModelRecord): Result<Unit> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val docId = sanitizeDocId("${record.modelId}_${record.version}")
        val ref = db.collection("users").document(uid).collection("training_models").document(docId)
        val path = "users/$uid/training_models/$docId"
        val fields = mutableMapOf<String, Any>(
            "modelId" to record.modelId.take(120),
            "name" to record.name.take(120),
            "provider" to record.provider.take(80),
            "architecture" to record.architecture.take(80),
            "parameterCount" to record.parameterCount.take(40),
            "modelFormat" to record.modelFormat.name,
            "quantization" to record.quantization.take(40),
            "contextWindow" to record.contextWindow,
            "license" to record.license.take(80),
            "sourceRepository" to record.sourceRepository.take(240),
            "version" to record.version.take(40),
            "fineTuningMethod" to record.fineTuningMethod.name,
            "deploymentEndpointRef" to TrainingSecurityPolicy.redactSensitiveText(record.deploymentEndpointRef, 240),
            "lifecycleStatus" to record.lifecycleStatus.name,
            "clientUpdatedAt" to record.updatedAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        record.parentModelId?.let { fields["parentModelId"] = it.take(120) }
        record.parentModelVersion?.let { fields["parentModelVersion"] = it.take(40) }
        return writeWithServerTimestamps(ref, path, mapOf("userId" to uid), fields)
    }

    override suspend fun upsertJob(uid: String, record: TrainingJobRecord): Result<Unit> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val docId = sanitizeDocId(record.jobId)
        val ref = db.collection("users").document(uid).collection("training_jobs").document(docId)
        val path = "users/$uid/training_jobs/$docId"
        val fields = mapOf(
            "jobName" to record.jobName.take(120),
            "baseModelId" to record.baseModelId.take(120),
            "baseModelVersion" to record.baseModelVersion.take(40),
            "trainingMethod" to record.trainingMethod.name,
            "hardwareProfile" to record.hardwareProfile.name,
            "estimatedDurationMinutes" to record.estimatedDurationMinutes,
            "estimatedCostUsd" to record.estimatedCostUsd,
            "actualBillingSource" to record.actualBillingSource.take(40),
            "status" to record.status.name,
            "statusReason" to TrainingSecurityPolicy.redactSensitiveText(record.statusReason, 300),
            "workerEndpointConfigured" to record.workerEndpointConfigured,
            "outputModelVersion" to record.outputModelVersion.take(40),
            "userConfirmedBillableAction" to record.userConfirmedBillableAction,
            "clientUpdatedAt" to record.updatedAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return writeWithServerTimestamps(ref, path, mapOf("userId" to uid, "jobId" to record.jobId), fields)
    }

    override suspend fun upsertBudgetPolicy(uid: String, policy: TrainingBudgetPolicy): Result<Unit> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val ref = db.collection("users").document(uid).collection("training_policies").document("default")
        val path = "users/$uid/training_policies/default"
        val fields = mapOf(
            "trainingExecutionEnabled" to policy.trainingExecutionEnabled,
            "monthlyBudgetUsd" to policy.monthlyBudgetUsd,
            "monthlySpentUsd" to policy.monthlySpentUsd,
            "perJobSpendLimitUsd" to policy.perJobSpendLimitUsd,
            "maxGpuDurationMinutes" to policy.maxGpuDurationMinutes,
            "maxConcurrentJobs" to policy.maxConcurrentJobs,
            "jobTimeoutMinutes" to policy.jobTimeoutMinutes,
            "requireExplicitBillableConfirmation" to policy.requireExplicitBillableConfirmation,
            "allowPrivateConversationTrainingOptIn" to policy.allowPrivateConversationTrainingOptIn,
            "clientUpdatedAt" to policy.updatedAt,
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return writeWithServerTimestamps(ref, path, mapOf("userId" to uid), fields)
    }

    override suspend fun appendAuditEvent(uid: String, event: TrainingAuditEvent): Result<Unit> {
        val db = firestoreOrNull() ?: return Result.failure(IllegalStateException("Firestore unavailable"))
        val docId = sanitizeDocId(event.eventId)
        val ref = db.collection("users").document(uid).collection("training_audit_logs").document(docId)
        val path = "users/$uid/training_audit_logs/$docId"
        val fields = mapOf(
            "userId" to uid,
            "eventId" to docId,
            "actorRole" to event.actorRole.name,
            "action" to event.action.take(80),
            "targetType" to event.targetType.take(60),
            "targetId" to event.targetId.take(128),
            "outcome" to event.outcome.name,
            "reason" to TrainingSecurityPolicy.redactSensitiveText(event.reason, 300),
            "timestampMillis" to event.timestampMillis,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp()
        )
        return try {
            ref.set(fields).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val report = FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(IllegalStateException(report.userMessage, e))
        }
    }

    private suspend fun writeWithServerTimestamps(
        ref: DocumentReference,
        path: String,
        createOnlyFields: Map<String, Any>,
        commonFields: Map<String, Any>
    ): Result<Unit> {
        return try {
            val snapshot = ref.get().await()
            if (snapshot.exists()) {
                ref.update(commonFields).await()
            } else {
                val payload = HashMap<String, Any>(commonFields.size + createOnlyFields.size + 1)
                payload.putAll(createOnlyFields)
                payload.putAll(commonFields)
                payload["createdAt"] = FieldValue.serverTimestamp()
                ref.set(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val report = FirestoreErrorHandler.handleFirestoreError(e, OperationType.WRITE, path)
            Result.failure(IllegalStateException(report.userMessage, e))
        }
    }

    private fun sanitizeDocId(raw: String): String {
        val clean = raw.replace(Regex("[^a-zA-Z0-9_\\-]"), "_").trim('_')
        return clean.ifBlank { "record" }.take(120)
    }
}
