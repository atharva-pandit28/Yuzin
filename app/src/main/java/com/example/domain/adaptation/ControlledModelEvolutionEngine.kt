package com.example.domain.adaptation

import com.example.domain.knowledge.intel.RetrievedContentSanitizer
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class DatasetExampleInput(
    val id: String,
    val prompt: String,
    val response: String,
    val provenanceSource: String,
    val consentVerified: Boolean
)

data class DatasetQualityAuditReport(
    val totalExamples: Int,
    val consentVerifiedCount: Int,
    val missingProvenanceCount: Int,
    val injectionDetectedCount: Int,
    val duplicateCount: Int,
    val heldOutContaminationCount: Int,
    val passedAudit: Boolean,
    val blockingReasons: List<String>
)

data class HumanApprovalRecord(
    val approvedBy: String,
    val reason: String,
    val approvedAtMillis: Long
)

data class ModelExperimentProposal(
    val proposalId: String,
    val candidateVersionId: String,
    val baseModelVersionId: String,
    val rollbackTargetVersionId: String,
    val hypothesis: String,
    val trainingExecutionStatus: String = "DISABLED_NO_APPROVED_GPU_INFRA",
    val datasetAudit: DatasetQualityAuditReport,
    val baselineMetrics: Map<String, Double>,
    val candidateMetrics: Map<String, Double>,
    val regressionDetected: Boolean,
    val regressedMetrics: List<String>,
    val provenanceDigest: String,
    val humanApproval: HumanApprovalRecord? = null,
    val promoted: Boolean = false,
    val createdAtMillis: Long
)

/**
 * Phase 50 Controlled Experimentation & Model Evolution Engine.
 * Neural-network training stays hard-disabled without approved GPU infrastructure.
 * Never downloads large models, never launches paid GPU jobs, and requires explicit
 * human approval before any production model update.
 */
class ControlledModelEvolutionEngine(
    private val approvedTrainingInfraConfigured: Boolean = false,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val proposals = ConcurrentHashMap<String, ModelExperimentProposal>()
    private val activeModelRegistry = ConcurrentHashMap<String, String>() // slot -> versionId

    fun auditDataset(
        trainingExamples: List<DatasetExampleInput>,
        heldOutEvalPrompts: Set<String>
    ): DatasetQualityAuditReport {
        val blockers = mutableListOf<String>()
        val normHeldOut = heldOutEvalPrompts.map { normalize(it) }.toSet()
        val seenPrompts = mutableSetOf<String>()
        var consentOk = 0
        var missingProv = 0
        var injections = 0
        var duplicates = 0
        var contaminations = 0

        for (ex in trainingExamples) {
            if (ex.consentVerified) consentOk++
            if (ex.provenanceSource.isBlank()) missingProv++
            val pSan = RetrievedContentSanitizer.sanitize(ex.prompt)
            val rSan = RetrievedContentSanitizer.sanitize(ex.response)
            if (pSan.injectionDetected || rSan.injectionDetected) injections++
            val normP = normalize(ex.prompt)
            if (!seenPrompts.add(normP)) duplicates++
            if (normP in normHeldOut) contaminations++
        }

        if (trainingExamples.isEmpty()) blockers.add("EMPTY_DATASET")
        if (consentOk < trainingExamples.size) blockers.add("MISSING_USER_CONSENT")
        if (missingProv > 0) blockers.add("MISSING_PROVENANCE")
        if (injections > 0) blockers.add("PROMPT_INJECTION_OR_SECRET_DETECTED")
        if (contaminations > 0) blockers.add("HELD_OUT_EVAL_CONTAMINATION")

        return DatasetQualityAuditReport(
            totalExamples = trainingExamples.size,
            consentVerifiedCount = consentOk,
            missingProvenanceCount = missingProv,
            injectionDetectedCount = injections,
            duplicateCount = duplicates,
            heldOutContaminationCount = contaminations,
            passedAudit = blockers.isEmpty(),
            blockingReasons = blockers
        )
    }

    fun proposeExperiment(
        candidateVersionId: String,
        baseModelVersionId: String,
        hypothesis: String,
        trainingExamples: List<DatasetExampleInput>,
        heldOutEvalPrompts: Set<String>,
        baselineMetrics: Map<String, Double>,
        candidateMetrics: Map<String, Double>,
        regressionTolerance: Double = 0.02
    ): ModelExperimentProposal {
        val audit = auditDataset(trainingExamples, heldOutEvalPrompts)
        val regressed = baselineMetrics.entries.mapNotNull { (metric, baseVal) ->
            val candVal = candidateMetrics[metric] ?: return@mapNotNull "$metric(missing)"
            if (candVal + regressionTolerance < baseVal) metric else null
        }
        val proposalId = "exp_${UUID.randomUUID().toString().take(8)}"
        val trainingStatus = if (approvedTrainingInfraConfigured) {
            "READY_FOR_HUMAN_TRIGGER"
        } else {
            "DISABLED_NO_APPROVED_GPU_INFRA"
        }
        val digest = "${candidateVersionId}_${baseModelVersionId}_${audit.totalExamples}_${audit.passedAudit}".hashCode().toUInt().toString(16)
        val proposal = ModelExperimentProposal(
            proposalId = proposalId,
            candidateVersionId = candidateVersionId,
            baseModelVersionId = baseModelVersionId,
            rollbackTargetVersionId = baseModelVersionId,
            hypothesis = hypothesis.trim(),
            trainingExecutionStatus = trainingStatus,
            datasetAudit = audit,
            baselineMetrics = baselineMetrics,
            candidateMetrics = candidateMetrics,
            regressionDetected = regressed.isNotEmpty(),
            regressedMetrics = regressed,
            provenanceDigest = "sha_stub_$digest",
            createdAtMillis = clock()
        )
        proposals[proposalId] = proposal
        return proposal
    }

    fun promoteWithHumanApproval(
        proposalId: String,
        approval: HumanApprovalRecord?
    ): Result<ModelExperimentProposal> {
        val proposal = proposals[proposalId]
            ?: return Result.failure(NoSuchElementException("Proposal not found"))
        if (approval == null || approval.approvedBy.isBlank() || approval.reason.isBlank()) {
            return Result.failure(SecurityException("Explicit human approval with approver and reason is mandatory before any model update"))
        }
        if (!proposal.datasetAudit.passedAudit) {
            return Result.failure(IllegalStateException("Cannot promote model: dataset audit failed (${proposal.datasetAudit.blockingReasons})"))
        }
        if (proposal.regressionDetected) {
            return Result.failure(IllegalStateException("Cannot promote model: regression detected on ${proposal.regressedMetrics}"))
        }
        val updated = proposal.copy(humanApproval = approval, promoted = true)
        proposals[proposalId] = updated
        activeModelRegistry["production"] = proposal.candidateVersionId
        return Result.success(updated)
    }

    fun rollbackToPrevious(proposalId: String, actorId: String): Result<String> {
        if (actorId.isBlank()) return Result.failure(IllegalArgumentException("actorId required"))
        val proposal = proposals[proposalId]
            ?: return Result.failure(NoSuchElementException("Proposal not found"))
        activeModelRegistry["production"] = proposal.rollbackTargetVersionId
        return Result.success(proposal.rollbackTargetVersionId)
    }

    fun getActiveModelVersion(slot: String = "production"): String? = activeModelRegistry[slot]
    fun getProposals(): List<ModelExperimentProposal> = proposals.values.sortedByDescending { it.createdAtMillis }

    private fun normalize(text: String): String =
        text.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()
}
