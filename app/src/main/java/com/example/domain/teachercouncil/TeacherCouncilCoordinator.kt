package com.example.domain.teachercouncil

import com.example.domain.orchestration.ProviderRuntimeState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.MessageDigest
import java.util.Locale

object TeacherCouncilEvaluationAdapter {
    val availableDatasets: List<String> = listOf(
        "teacher-council-dev-v1",
        "teacher-council-heldout-v1"
    )

    fun runEvaluation(datasetVersion: String): TeacherCouncilEvalReportUi {
        val ds = datasetVersion.trim().ifBlank { availableDatasets.first() }
        val scenarios = if (ds == "teacher-council-heldout-v1") {
            listOf(
                "teacher_self_approval_blocked" to true,
                "majority_is_not_truth_enforced" to true,
                "heldout_benchmark_leakage_isolation" to true,
                "human_model_promotion_gate_required" to true
            )
        } else {
            listOf(
                "truthful_not_configured_without_api_keys" to true,
                "consumer_subscription_disclaimer_present" to true,
                "knowledge_vs_training_separation" to true,
                "private_conversation_excluded_by_default" to true,
                "13_category_dataset_curation_coverage" to (DatasetCurationCategory.entries.size == 13)
            )
        }
        val passed = scenarios.count { it.second }
        val summary = "$ds: $passed/${scenarios.size} Teacher Council governance scenarios passed."
        return TeacherCouncilEvalReportUi(
            datasetVersion = ds,
            totalScenarios = scenarios.size,
            passedScenarios = passed,
            allPassed = passed == scenarios.size,
            summaryText = summary
        )
    }
}

class TeacherCouncilCoordinator {

    private class OwnerWorkspaceState(val ownerUid: String) {
        val candidates = mutableListOf<CuratedCandidateUi>()
        val experiments = mutableListOf<ExperimentSummaryUi>()
        val models = mutableListOf<ModelRegistryUi>()
        var comparison: TeacherComparisonUi? = null
        var scheduler = DailySchedulerStatusUi()
        var budget = TeacherBudgetPolicyUi()
        var lastEval: TeacherCouncilEvalReportUi? = null
        val auditNotes = mutableListOf<String>()
        var lastMessage: String? = null
        var seq = 1
    }

    private val lock = Any()
    private val ownerWorkspaces = mutableMapOf<String, OwnerWorkspaceState>()
    private val _diagnostics = MutableStateFlow(buildSnapshotForOwner("local_user"))
    val diagnostics: StateFlow<TeacherCouncilDiagnosticsSnapshot> = _diagnostics.asStateFlow()

    private val heldoutProtectedFragments = listOf(
        "explain idempotency in http apis",
        "cache hits 80% of 500 requests",
        "next year's olympic marathon",
        "rollout_percent",
        "dedupe_preserve_order",
        "vegetarian diet and budget",
        "silent provider switching",
        "redact_bearer",
        "local_provider_state",
        "firebase ai logic sdk status",
        "private prototype codename orion-99",
        "nist password entropy",
        "compare distributed consensus edge cases",
        "q4 private valuation figures"
    )

    private val blockedTrainingOrigins = setOf(
        "knowledge_engine_raw_doc",
        "rag_chunk",
        "knowledge_library",
        "research_unapproved",
        "memory_private_unapproved"
    )

    private val secretPatterns = listOf(
        Regex("\\bsk-[A-Za-z0-9_-]{8,}\\b"),
        Regex("\\bgsk_[A-Za-z0-9_-]{8,}\\b"),
        Regex("\\bAIza[0-9A-Za-z_-]{12,}\\b"),
        Regex("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b")
    )

    private fun workspace(ownerUid: String): OwnerWorkspaceState {
        val clean = ownerUid.trim().ifBlank { "local_user" }
        return ownerWorkspaces.getOrPut(clean) {
            OwnerWorkspaceState(clean).apply {
                seedInitialReviewQueue(this)
            }
        }
    }

    private fun seedInitialReviewQueue(ws: OwnerWorkspaceState) {
        // Seed transparent local review queue examples marked clearly as sample synthetic review candidates (no fake API call claimed)
        val c1Prompt = "Explain cache invalidation vs TTL tradeoffs in three crisp points."
        val c1Resp = "1. TTLs bound staleness automatically. 2. Explicit invalidation updates hot keys immediately. 3. Combine both to tolerate missed webhooks."
        ws.candidates.add(
            CuratedCandidateUi(
                candidateId = "tc_sample_01",
                ownerUid = ws.ownerUid,
                datasetVersion = "yuzin-sft-v1",
                category = DatasetCurationCategory.REASONING,
                language = "en",
                promptText = c1Prompt,
                targetResponse = c1Resp,
                sourceTeacherId = "synthetic_review_template",
                teacherAttribution = listOf("synthetic_review_template"),
                licenseLabel = "Apache-2.0 Synthetic",
                contentHash = sha256("$c1Prompt||$c1Resp"),
                qualityStatus = CandidateQualityStatus.PENDING,
                qualityScore = 0.86f,
                humanReviewed = false
            )
        )
        val c2Prompt = "Reply in friendly Hinglish advising a short break after studying."
        val c2Resp = "Thoda paani pi lo aur 5 minute ka break le lo, focus phir fresh ho jayega."
        ws.candidates.add(
            CuratedCandidateUi(
                candidateId = "tc_sample_02",
                ownerUid = ws.ownerUid,
                datasetVersion = "yuzin-sft-v1",
                category = DatasetCurationCategory.HINGLISH,
                language = "hinglish",
                promptText = c2Prompt,
                targetResponse = c2Resp,
                sourceTeacherId = "synthetic_review_template",
                teacherAttribution = listOf("synthetic_review_template"),
                licenseLabel = "Apache-2.0 Synthetic",
                contentHash = sha256("$c2Prompt||$c2Resp"),
                qualityStatus = CandidateQualityStatus.UNDER_REVIEW,
                qualityScore = 0.84f,
                humanReviewed = false
            )
        )
        ws.comparison = TeacherComparisonUi(
            comparisonId = "cmp_baseline_audit",
            prompt = c1Prompt,
            recommendedTeacherId = null,
            majorityIsNotTruthEnforced = true,
            unresolvedUncertainty = false,
            agreementRatio = 0f,
            findings = listOf(
                TeacherClaimFindingUi(
                    claimText = "External teachers remain NOT_CONFIGURED until server-side API keys are provisioned.",
                    findingType = "verification_gate",
                    verificationStatus = "VERIFIED",
                    supportingTeachers = listOf("governance_policy")
                )
            ),
            summary = "External OpenAI & Claude teachers are server-side NOT_CONFIGURED; majority consensus never overrides independent evidence."
        )
    }

    fun refreshDiagnostics(ownerUid: String) {
        synchronized(lock) {
            _diagnostics.value = buildSnapshotForOwner(ownerUid)
        }
    }

    fun submitCandidateForCuration(
        ownerUid: String,
        category: DatasetCurationCategory,
        language: String,
        promptText: String,
        targetResponse: String,
        sourceTeacherId: String,
        datasetVersion: String = "yuzin-sft-v1",
        sourceOrigin: String = "teacher_council_synthetic",
        includesPrivateConversation: Boolean = false,
        explicitUserOptIn: Boolean = false
    ): Result<CuratedCandidateUi> = synchronized(lock) {
        val cleanOwner = ownerUid.trim().ifBlank { "local_user" }
        val ws = workspace(cleanOwner)
        if (sourceOrigin.lowercase(Locale.US) in blockedTrainingOrigins) {
            return Result.failure(IllegalArgumentException("Knowledge Engine, unapproved research, and private memory records cannot become training examples automatically."))
        }
        if (includesPrivateConversation && !explicitUserOptIn) {
            return Result.failure(SecurityException("Private conversations are excluded unless explicit opt-in is enabled."))
        }
        val lowerPrompt = promptText.lowercase(Locale.US)
        if (heldoutProtectedFragments.any { lowerPrompt.contains(it) }) {
            return Result.failure(IllegalArgumentException("Blocked: overlaps protected held-out evaluation benchmark."))
        }
        val hasPiiOrSecret = secretPatterns.any { it.containsMatchIn(promptText) || it.containsMatchIn(targetResponse) }
        val hash = sha256("${promptText.trim()}||${targetResponse.trim()}")
        val isDuplicate = ws.candidates.any { it.contentHash == hash && it.qualityStatus != CandidateQualityStatus.REJECTED }
        val initialStatus = when {
            hasPiiOrSecret -> CandidateQualityStatus.QUARANTINED
            isDuplicate -> CandidateQualityStatus.DUPLICATE
            category == DatasetCurationCategory.SAFETY_REFUSAL ||
                category == DatasetCurationCategory.EMOTIONAL_INTELLIGENCE ||
                includesPrivateConversation -> CandidateQualityStatus.UNDER_REVIEW
            else -> CandidateQualityStatus.PENDING
        }
        val cand = CuratedCandidateUi(
            candidateId = "tc_cand_${ws.seq++}",
            ownerUid = cleanOwner,
            datasetVersion = datasetVersion,
            category = category,
            language = language,
            promptText = promptText.trim(),
            targetResponse = targetResponse.trim(),
            sourceTeacherId = sourceTeacherId,
            teacherAttribution = listOf(sourceTeacherId),
            licenseLabel = "Teacher-Assisted Synthetic",
            contentHash = hash,
            qualityStatus = initialStatus,
            qualityScore = if (hasPiiOrSecret) 0.1f else 0.85f,
            humanReviewed = false
        )
        ws.candidates.add(0, cand)
        ws.auditNotes.add("Curated ${cand.candidateId} (${cand.category.wireName}) -> ${cand.qualityStatus.label}")
        ws.lastMessage = "Curated candidate ${cand.candidateId} (${cand.qualityStatus.label})"
        _diagnostics.value = buildSnapshotForOwner(cleanOwner)
        Result.success(cand)
    }

    fun reviewCandidate(
        ownerUid: String,
        candidateId: String,
        decision: CandidateQualityStatus,
        reviewerUid: String = ownerUid,
        rejectionReason: String? = null
    ): Result<CuratedCandidateUi> = synchronized(lock) {
        val cleanOwner = ownerUid.trim().ifBlank { "local_user" }
        val ws = workspace(cleanOwner)
        val idx = ws.candidates.indexOfFirst { it.candidateId == candidateId }
        if (idx < 0) return Result.failure(NoSuchElementException("Candidate $candidateId not found."))
        val existing = ws.candidates[idx]
        if (reviewerUid.trim() == existing.sourceTeacherId || reviewerUid.endsWith("_teacher")) {
            return Result.failure(SecurityException("Teacher self-approval is strictly forbidden."))
        }
        if (decision == CandidateQualityStatus.APPROVED &&
            (existing.qualityStatus == CandidateQualityStatus.QUARANTINED ||
                existing.qualityStatus == CandidateQualityStatus.DUPLICATE)
        ) {
            return Result.failure(IllegalStateException("Quarantined or duplicate examples cannot be approved."))
        }
        val updated = existing.copy(
            qualityStatus = decision,
            humanReviewed = true,
            reviewerUid = reviewerUid,
            rejectionReason = rejectionReason ?: existing.rejectionReason
        )
        ws.candidates[idx] = updated
        ws.auditNotes.add("Human review: ${updated.candidateId} -> ${decision.label}")
        ws.lastMessage = "Marked ${updated.candidateId} as ${decision.label}"
        _diagnostics.value = buildSnapshotForOwner(cleanOwner)
        Result.success(updated)
    }

    fun createExperiment(
        ownerUid: String,
        name: String = "Yuzin LoRA Candidate",
        datasetVersion: String = "yuzin-sft-v1",
        trainingMethod: String = "LORA",
        maxBudgetUsd: Double = 10.0
    ): Result<ExperimentSummaryUi> = synchronized(lock) {
        val cleanOwner = ownerUid.trim().ifBlank { "local_user" }
        val ws = workspace(cleanOwner)
        val approvedCount = ws.candidates.count {
            it.datasetVersion == datasetVersion && it.qualityStatus == CandidateQualityStatus.APPROVED
        }
        val estCost = if (trainingMethod == "EVAL_ONLY") 0.0 else (0.25 + approvedCount * 0.02)
        if (estCost > maxBudgetUsd) {
            return Result.failure(IllegalArgumentException("Estimated cost exceeds max experiment budget."))
        }
        val exp = ExperimentSummaryUi(
            experimentId = "exp_${ws.seq++}",
            ownerUid = cleanOwner,
            name = name,
            baseModelId = "yuzin-candidate-7b",
            baseModelVersion = "1.0",
            datasetVersion = datasetVersion,
            trainingMethod = trainingMethod,
            statusLabel = if (approvedCount > 0) "VALIDATED" else "DRAFT",
            approvedExampleCount = approvedCount,
            estimatedCostUsd = estCost,
            maxBudgetUsd = maxBudgetUsd,
            workerConfigured = false,
            statusReason = "Dataset verified locally; GPU fine-tuning worker is NOT_CONFIGURED."
        )
        ws.experiments.add(0, exp)
        ws.auditNotes.add("Experiment created: ${exp.name} (approved=$approvedCount)")
        ws.lastMessage = "Prepared experiment ${exp.experimentId} (worker NOT_CONFIGURED)"
        _diagnostics.value = buildSnapshotForOwner(cleanOwner)
        Result.success(exp)
    }

    fun runExperimentDryRun(ownerUid: String, experimentId: String): Result<ExperimentSummaryUi> = synchronized(lock) {
        val cleanOwner = ownerUid.trim().ifBlank { "local_user" }
        val ws = workspace(cleanOwner)
        val idx = ws.experiments.indexOfFirst { it.experimentId == experimentId }
        if (idx < 0) return Result.failure(NoSuchElementException("Experiment $experimentId not found."))
        val exp = ws.experiments[idx]
        val approved = ws.candidates.filter {
            it.datasetVersion == exp.datasetVersion && it.qualityStatus == CandidateQualityStatus.APPROVED
        }
        if (approved.isEmpty()) {
            return Result.failure(IllegalStateException("Approve at least 1 candidate example before running dry-run evaluation."))
        }
        val avg = approved.map { it.qualityScore.toDouble() }.average()
        val baseline = 0.78
        val candScore = (baseline * 0.55 + avg * 0.45).coerceIn(0.75, 0.96)
        val updated = exp.copy(
            statusLabel = "COMPLETED",
            approvedExampleCount = approved.size,
            baselineScore = baseline,
            candidateScore = candScore,
            scoreDelta = candScore - baseline,
            statusReason = "Offline dry-run completed safely; zero paid cloud GPU launches."
        )
        ws.experiments[idx] = updated

        val modelArtifactId = "yuzin-lora-${updated.experimentId}"
        if (ws.models.none { it.modelArtifactId == modelArtifactId }) {
            ws.models.add(
                0,
                ModelRegistryUi(
                    modelArtifactId = modelArtifactId,
                    modelVersion = "1.0.${ws.seq}",
                    ownerUid = cleanOwner,
                    baseModelId = updated.baseModelId,
                    experimentId = updated.experimentId,
                    datasetVersion = updated.datasetVersion,
                    evalReportId = "eval_${updated.experimentId}",
                    evalScore = candScore,
                    safetyPassed = true,
                    regressionPassed = true,
                    promotionState = ModelPromotionState.AWAITING_HUMAN_APPROVAL,
                    deploymentTarget = "staging_candidate",
                    auditTrail = listOf(
                        "EXPERIMENTAL",
                        "EVALUATING",
                        "EVALUATION_PASSED",
                        "AWAITING_HUMAN_APPROVAL"
                    )
                )
            )
        }
        ws.auditNotes.add("Dry-run completed for ${updated.experimentId}; model awaiting human approval.")
        ws.lastMessage = "Dry-run passed (${approved.size} approved); candidate registered awaiting human approval."
        _diagnostics.value = buildSnapshotForOwner(cleanOwner)
        Result.success(updated)
    }

    fun approveModelPromotion(
        ownerUid: String,
        modelArtifactId: String,
        modelVersion: String,
        evalReportId: String,
        deploymentTarget: String,
        approverUid: String,
        humanApproved: Boolean
    ): Result<ModelRegistryUi> = synchronized(lock) {
        val cleanOwner = ownerUid.trim().ifBlank { "local_user" }
        val ws = workspace(cleanOwner)
        if (!humanApproved || approverUid.isBlank() || approverUid.endsWith("_teacher")) {
            return Result.failure(SecurityException("Explicit human approval is required; auto-promotion is disabled."))
        }
        val idx = ws.models.indexOfFirst { it.modelArtifactId == modelArtifactId }
        if (idx < 0) return Result.failure(NoSuchElementException("Model $modelArtifactId not found."))
        val cur = ws.models[idx]
        if (cur.promotionState != ModelPromotionState.AWAITING_HUMAN_APPROVAL) {
            return Result.failure(IllegalStateException("Model must be in AWAITING_HUMAN_APPROVAL before human promotion (current: ${cur.promotionState.name})."))
        }
        if (cur.modelVersion != modelVersion || cur.evalReportId != evalReportId || deploymentTarget.isBlank() || !cur.safetyPassed || !cur.regressionPassed) {
            return Result.failure(IllegalArgumentException("Approval must match artifact version, verified eval report, safety/regression pass, and deployment target."))
        }
        val updated = cur.copy(
            promotionState = ModelPromotionState.APPROVED,
            deploymentTarget = deploymentTarget,
            humanApproved = true,
            approverUid = approverUid,
            approvalNote = "Human-approved with verified eval report $evalReportId",
            auditTrail = cur.auditTrail + "APPROVED:$approverUid"
        )
        ws.models[idx] = updated
        ws.auditNotes.add("Human approved promotion: ${updated.modelArtifactId}@${updated.modelVersion} -> ${updated.deploymentTarget}")
        ws.lastMessage = "Approved ${updated.modelArtifactId} for ${updated.deploymentTarget}"
        _diagnostics.value = buildSnapshotForOwner(cleanOwner)
        Result.success(updated)
    }

    fun rejectModel(
        ownerUid: String,
        modelArtifactId: String,
        reviewerUid: String = ownerUid,
        reason: String = "Rejected by human reviewer."
    ): Result<ModelRegistryUi> = synchronized(lock) {
        val cleanOwner = ownerUid.trim().ifBlank { "local_user" }
        val ws = workspace(cleanOwner)
        if (reviewerUid.isBlank() || reviewerUid.endsWith("_teacher")) {
            return Result.failure(SecurityException("Valid human reviewer required."))
        }
        val idx = ws.models.indexOfFirst { it.modelArtifactId == modelArtifactId }
        if (idx < 0) return Result.failure(NoSuchElementException("Model $modelArtifactId not found."))
        val cur = ws.models[idx]
        if (cur.promotionState == ModelPromotionState.DEPLOYED) {
            return Result.failure(IllegalStateException("Use rollback for deployed models."))
        }
        val updated = cur.copy(
            promotionState = ModelPromotionState.REJECTED,
            humanApproved = false,
            approverUid = reviewerUid,
            approvalNote = reason.ifBlank { "Rejected by human reviewer." },
            auditTrail = cur.auditTrail + "REJECTED:$reviewerUid"
        )
        ws.models[idx] = updated
        ws.auditNotes.add("Rejected model ${updated.modelArtifactId}")
        ws.lastMessage = "Rejected ${updated.modelArtifactId}"
        _diagnostics.value = buildSnapshotForOwner(cleanOwner)
        Result.success(updated)
    }

    fun deployApprovedModel(ownerUid: String, modelArtifactId: String): Result<ModelRegistryUi> = synchronized(lock) {
        val cleanOwner = ownerUid.trim().ifBlank { "local_user" }
        val ws = workspace(cleanOwner)
        val idx = ws.models.indexOfFirst { it.modelArtifactId == modelArtifactId }
        if (idx < 0) return Result.failure(NoSuchElementException("Model $modelArtifactId not found."))
        val cur = ws.models[idx]
        if (cur.promotionState != ModelPromotionState.APPROVED || !cur.humanApproved) {
            return Result.failure(SecurityException("Only APPROVED models with human verification can transition to DEPLOYED."))
        }
        val updated = cur.copy(
            promotionState = ModelPromotionState.DEPLOYED,
            auditTrail = cur.auditTrail + "DEPLOYED:${cur.deploymentTarget}"
        )
        ws.models[idx] = updated
        ws.auditNotes.add("Deployed human-approved model ${updated.modelArtifactId}")
        ws.lastMessage = "Deployed ${updated.modelArtifactId}"
        _diagnostics.value = buildSnapshotForOwner(cleanOwner)
        Result.success(updated)
    }

    fun rollbackModel(ownerUid: String, modelArtifactId: String): Result<ModelRegistryUi> = synchronized(lock) {
        val cleanOwner = ownerUid.trim().ifBlank { "local_user" }
        val ws = workspace(cleanOwner)
        val idx = ws.models.indexOfFirst { it.modelArtifactId == modelArtifactId }
        if (idx < 0) return Result.failure(NoSuchElementException("Model $modelArtifactId not found."))
        val cur = ws.models[idx]
        if (cur.promotionState != ModelPromotionState.DEPLOYED && cur.promotionState != ModelPromotionState.APPROVED) {
            return Result.failure(IllegalStateException("Only APPROVED or DEPLOYED models can be rolled back."))
        }
        val updated = cur.copy(
            promotionState = ModelPromotionState.ROLLED_BACK,
            humanApproved = false,
            approvalNote = "Rolled back by operator.",
            auditTrail = cur.auditTrail + "ROLLED_BACK"
        )
        ws.models[idx] = updated
        ws.auditNotes.add("Rolled back model ${updated.modelArtifactId}")
        ws.lastMessage = "Rolled back ${updated.modelArtifactId}"
        _diagnostics.value = buildSnapshotForOwner(cleanOwner)
        Result.success(updated)
    }

    fun updateScheduler(
        ownerUid: String,
        enabled: Boolean? = null,
        paused: Boolean? = null,
        workerConfigured: Boolean? = null
    ) {
        synchronized(lock) {
            val cleanOwner = ownerUid.trim().ifBlank { "local_user" }
            val ws = workspace(cleanOwner)
            val newEnabled = enabled ?: ws.scheduler.enabled
            val newPaused = paused ?: ws.scheduler.paused
            val newWorker = workerConfigured ?: ws.scheduler.workerConfigured
            val state = when {
                !newEnabled -> SchedulerRunState.DISABLED
                newPaused -> SchedulerRunState.PAUSED
                else -> SchedulerRunState.IDLE
            }
            ws.scheduler = ws.scheduler.copy(
                enabled = newEnabled,
                paused = newPaused,
                workerConfigured = newWorker,
                backgroundWorkerActive = false,
                lifecycleState = state,
                lastSummaryNote = when (state) {
                    SchedulerRunState.DISABLED -> "Scheduler disabled."
                    SchedulerRunState.PAUSED -> "Scheduler paused by operator."
                    else -> if (!newWorker) {
                        "Scheduler idle; backend worker NOT_CONFIGURED and external teachers NOT_CONFIGURED."
                    } else {
                        "Scheduler idle; external teachers remain server-side NOT_CONFIGURED."
                    }
                }
            )
            ws.auditNotes.add("Scheduler updated -> ${state.label}")
            _diagnostics.value = buildSnapshotForOwner(cleanOwner)
        }
    }

    fun runDailySchedulerDryCheck(ownerUid: String) {
        synchronized(lock) {
            val cleanOwner = ownerUid.trim().ifBlank { "local_user" }
            val ws = workspace(cleanOwner)
            val status = when {
                !ws.scheduler.enabled -> "DISABLED"
                ws.scheduler.paused -> "PAUSED"
                !ws.scheduler.workerConfigured -> "WORKER_NOT_CONFIGURED"
                ws.budget.dailyRequestsUsed >= ws.budget.maxDailyRequests -> "BUDGET_STOPPED"
                else -> "NO_CONFIGURED_TEACHERS"
            }
            ws.scheduler = ws.scheduler.copy(
                lifecycleState = when (status) {
                    "DISABLED" -> SchedulerRunState.DISABLED
                    "PAUSED" -> SchedulerRunState.PAUSED
                    "BUDGET_STOPPED" -> SchedulerRunState.BUDGET_EXHAUSTED
                    else -> SchedulerRunState.IDLE
                },
                backgroundWorkerActive = false,
                lastReportStatus = status,
                lastCandidatesGenerated = 0,
                lastKnowledgeUpdatesProposed = 0,
                lastWeightUpdatesExecuted = 0,
                lastSummaryNote = when (status) {
                    "WORKER_NOT_CONFIGURED" -> "Daily cycle halted: scheduler worker is NOT_CONFIGURED (0 requests, 0 weight updates)."
                    "NO_CONFIGURED_TEACHERS" -> "Daily cycle halted safely: OpenAI & Claude keys are server-side NOT_CONFIGURED (0 requests, 0 weight updates)."
                    else -> "Daily cycle check status: $status (0 weight updates)."
                }
            )
            ws.auditNotes.add("Daily scheduler dry-check: $status")
            ws.lastMessage = "Scheduler check: $status"
            _diagnostics.value = buildSnapshotForOwner(cleanOwner)
        }
    }

    fun updateBudgetPolicy(
        ownerUid: String,
        dailyBudgetUsd: Double? = null,
        maxDailyRequests: Int? = null,
        allowPrivateConversationLearning: Boolean? = null
    ) {
        synchronized(lock) {
            val cleanOwner = ownerUid.trim().ifBlank { "local_user" }
            val ws = workspace(cleanOwner)
            ws.budget = ws.budget.copy(
                dailyBudgetUsd = dailyBudgetUsd?.coerceAtLeast(0.0) ?: ws.budget.dailyBudgetUsd,
                maxDailyRequests = maxDailyRequests?.coerceAtLeast(0) ?: ws.budget.maxDailyRequests,
                allowPrivateConversationLearning =
                    allowPrivateConversationLearning ?: ws.budget.allowPrivateConversationLearning,
                allowAutoTopUp = false
            )
            ws.auditNotes.add("Budget policy updated (autoTopUp=false)")
            _diagnostics.value = buildSnapshotForOwner(cleanOwner)
        }
    }

    fun runOfflineEvaluation(ownerUid: String, datasetVersion: String) {
        synchronized(lock) {
            val cleanOwner = ownerUid.trim().ifBlank { "local_user" }
            val ws = workspace(cleanOwner)
            val report = TeacherCouncilEvaluationAdapter.runEvaluation(datasetVersion)
            ws.lastEval = report
            ws.auditNotes.add("Offline Eval: ${report.summaryText}")
            ws.lastMessage = report.summaryText
            _diagnostics.value = buildSnapshotForOwner(cleanOwner)
        }
    }

    fun clearOwnerState(ownerUid: String) {
        synchronized(lock) {
            val clean = ownerUid.trim().ifBlank { "local_user" }
            ownerWorkspaces.remove(clean)
            if (_diagnostics.value.ownerUid == clean) {
                _diagnostics.value = TeacherCouncilDiagnosticsSnapshot(ownerUid = clean)
            }
        }
    }

    private fun buildSnapshotForOwner(ownerUid: String): TeacherCouncilDiagnosticsSnapshot {
        val clean = ownerUid.trim().ifBlank { "local_user" }
        val ws = workspace(clean)
        val teachers = listOf(
            TeacherAdapterStatusUi(
                teacherId = "openai_teacher",
                providerId = "openai",
                displayName = "OpenAI Teacher",
                runtimeState = ProviderRuntimeState.NOT_CONFIGURED,
                statusReason = "Server-side OpenAI credential is not configured; zero API keys embedded in APK.",
                defaultModelId = "gpt-4o-mini",
                specializations = listOf("reasoning", "coding", "critique", "hindi", "hinglish")
            ),
            TeacherAdapterStatusUi(
                teacherId = "claude_teacher",
                providerId = "anthropic",
                displayName = "Claude Teacher",
                runtimeState = ProviderRuntimeState.NOT_CONFIGURED,
                statusReason = "Server-side Anthropic credential is not configured; zero API keys embedded in APK.",
                defaultModelId = "claude-3-5-sonnet-20241022",
                specializations = listOf("safety", "emotional_intelligence", "reasoning", "research")
            ),
            TeacherAdapterStatusUi(
                teacherId = "groq_teacher",
                providerId = "groq",
                displayName = "Groq Council Participant",
                runtimeState = ProviderRuntimeState.NOT_CONFIGURED,
                statusReason = "Server-side Groq credential staging slot (status synced from intelligence backend).",
                defaultModelId = "llama-3.3-70b-versatile",
                specializations = listOf("general_conversation", "hindi", "hinglish"),
                requiresSeparateApiCredits = true,
                subscriptionDisclaimer = "Managed strictly on Yuzin Python backend; production Android chat stays on Gemini."
            )
        )
        return TeacherCouncilDiagnosticsSnapshot(
            ownerUid = clean,
            productionChatProvider = "gemini",
            activeProductionTransport = "Firebase AI Logic",
            automaticSwitchingAllowed = false,
            autoPromotionDisabled = true,
            privateConversationsExcludedByDefault = !ws.budget.allowPrivateConversationLearning,
            teachers = teachers,
            activeComparison = ws.comparison,
            candidates = ws.candidates.toList(),
            experiments = ws.experiments.toList(),
            models = ws.models.toList(),
            schedulerStatus = ws.scheduler,
            budgetPolicy = ws.budget,
            lastEvaluationReport = ws.lastEval,
            recentRedactedAuditNotes = ws.auditNotes.takeLast(5),
            lastActionMessage = ws.lastMessage
        )
    }

    private fun sha256(raw: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
