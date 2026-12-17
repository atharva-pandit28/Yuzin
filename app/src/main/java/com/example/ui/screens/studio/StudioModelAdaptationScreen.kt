package com.example.ui.screens.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.adaptation.AdaptationStrategyOption
import com.example.domain.adaptation.ModelAdaptationDiagnosticsSnapshot
import com.example.domain.adaptation.ModelAdaptationSection
import com.example.domain.teachercouncil.ModelPromotionState
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.YuzinViewModel

@Composable
fun StudioModelAdaptationScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onSelectStudioSection: (StudioSection) -> Unit
) {
    val snapshot by viewModel.modelAdaptationDiagnostics.collectAsStateWithLifecycle()

    StudioModelAdaptationContent(
        snapshot = snapshot,
        onBack = onBack,
        onSelectStudioSection = onSelectStudioSection,
        onSelectModel = { modelId -> viewModel.selectAdaptationModel(modelId) },
        onToggleKnowledgeOnly = { enabled -> viewModel.setAdaptationKnowledgeOnlyToggle(enabled) },
        onToggleVerifiedPrefPairs = { enabled -> viewModel.setAdaptationVerifiedPrefPairs(enabled) },
        onPrepareDatasetSplits = { viewModel.prepareAdaptationDatasetSplits() },
        onCreateExperiment = { viewModel.createAdaptationExperiment() },
        onApproveExperiment = { expId -> viewModel.approveAdaptationExperiment(expId) },
        onRunDryRunExperiment = { expId -> viewModel.runAdaptationDryRun(expId) },
        onCancelExperiment = { expId -> viewModel.cancelAdaptationExperiment(expId) },
        onRunHeldOutEvaluation = { expId -> viewModel.runAdaptationHeldOutEvaluation(expId) },
        onRegisterCandidate = { expId -> viewModel.registerAdaptationCandidate(expId) },
        onSubmitCandidateForApproval = { aid -> viewModel.submitAdaptationCandidateForApproval(aid) },
        onApproveCandidatePromotion = { aid -> viewModel.approveAdaptationCandidatePromotion(aid) },
        onDeployCandidate = { aid -> viewModel.deployAdaptationCandidate(aid) },
        onRollbackCandidate = { aid -> viewModel.rollbackAdaptationCandidate(aid) }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioModelAdaptationContent(
    snapshot: ModelAdaptationDiagnosticsSnapshot,
    onBack: () -> Unit,
    onSelectStudioSection: (StudioSection) -> Unit,
    onSelectModel: (String) -> Unit,
    onToggleKnowledgeOnly: (Boolean) -> Unit,
    onToggleVerifiedPrefPairs: (Boolean) -> Unit,
    onPrepareDatasetSplits: () -> Unit,
    onCreateExperiment: () -> Unit,
    onApproveExperiment: (String) -> Unit,
    onRunDryRunExperiment: (String) -> Unit,
    onCancelExperiment: (String) -> Unit,
    onRunHeldOutEvaluation: (String) -> Unit,
    onRegisterCandidate: (String) -> Unit,
    onSubmitCandidateForApproval: (String) -> Unit,
    onApproveCandidatePromotion: (String) -> Unit,
    onDeployCandidate: (String) -> Unit,
    onRollbackCandidate: (String) -> Unit
) {
    var activeSection by rememberSaveable { mutableStateOf(ModelAdaptationSection.OVERVIEW) }
    val scrollState = rememberScrollState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudioTopAppBar(
                title = "Model Adaptation",
                subtitle = "Phase 39 Fine-Tuning, Evaluation & Human Governance",
                titleTestTag = "ma_screen_title",
                backTestTag = "ma_back_btn",
                backContentDescription = "Back to Advanced Studio",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        StudioAdaptiveBody(
            modifier = Modifier.padding(innerPadding)
        ) { _, horizontalPad ->
            StudioSectionSwitcherBar(
                activeSection = StudioSection.OVERVIEW,
                onSelectSection = onSelectStudioSection
            )

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ma_section_tabs"),
                contentPadding = PaddingValues(horizontal = horizontalPad, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ModelAdaptationSection.entries) { section ->
                    val selected = activeSection == section
                    Surface(
                        shape = YuzinComponentShapes.Chip,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            0.75.dp,
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(YuzinComponentShapes.Chip)
                            .clickable { activeSection = section }
                            .testTag("ma_tab_${section.name}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = section.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.md)
                    .testTag("ma_scroll"),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.md)
            ) {
                StudioBoundaryBanner(
                    title = "Pipeline Separation • Production Chat Locked to Gemini",
                    body = "Stages stay strictly isolated: Knowledge Retrieval (RAG) != Dataset Preparation != Fine-Tuning != Held-Out Eval != Human-Approved Production Deployment. Live chat remains Gemini via Firebase AI Logic; phone GPU training is disabled."
                )

                snapshot.lastActionMessage?.let { msg ->
                    YuzinSurfaceCard(modifier = Modifier.testTag("ma_status_message_card")) {
                        Text(
                            text = msg,
                            style = YuzinTheme.typography.technical,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                when (activeSection) {
                    ModelAdaptationSection.OVERVIEW -> OverviewSection(snapshot)
                    ModelAdaptationSection.DATASETS -> DatasetPrepSection(
                        snapshot = snapshot,
                        onPrepareSplits = onPrepareDatasetSplits
                    )
                    ModelAdaptationSection.MODELS -> ModelsCompatibilitySection(
                        snapshot = snapshot,
                        onSelectModel = onSelectModel
                    )
                    ModelAdaptationSection.STRATEGY -> StrategySection(
                        snapshot = snapshot,
                        onToggleKnowledgeOnly = onToggleKnowledgeOnly,
                        onToggleVerifiedPrefPairs = onToggleVerifiedPrefPairs
                    )
                    ModelAdaptationSection.HARDWARE_COST -> HardwareAndCostSection(snapshot)
                    ModelAdaptationSection.EXPERIMENTS -> ExperimentsSection(
                        snapshot = snapshot,
                        onCreateExperiment = onCreateExperiment,
                        onApproveExperiment = onApproveExperiment,
                        onRunDryRunExperiment = onRunDryRunExperiment,
                        onCancelExperiment = onCancelExperiment,
                        onRunHeldOutEvaluation = onRunHeldOutEvaluation,
                        onRegisterCandidate = onRegisterCandidate
                    )
                    ModelAdaptationSection.EVALUATION -> EvaluationSection(
                        snapshot = snapshot,
                        onRunHeldOutEvaluation = onRunHeldOutEvaluation
                    )
                    ModelAdaptationSection.CANDIDATES -> CandidatesSection(
                        snapshot = snapshot,
                        onSubmitForApproval = onSubmitCandidateForApproval,
                        onApprovePromotion = onApproveCandidatePromotion,
                        onDeploy = onDeployCandidate,
                        onRollback = onRollbackCandidate
                    )
                    ModelAdaptationSection.APPROVAL_STATUS -> ApprovalStatusSection(snapshot)
                }

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
            }
        }
    }
}

@Composable
private fun OverviewSection(snapshot: ModelAdaptationDiagnosticsSnapshot) {
    YuzinSectionHeader(
        title = "Adaptation Foundation Overview",
        subtitle = "Active Chat: ${snapshot.productionChatProvider} (${snapshot.activeProductionTransport}) • Auto-Switching: OFF"
    )
    YuzinSurfaceCard(modifier = Modifier.testTag("ma_overview_card")) {
        InfoRow("Real Weight Training Executed", if (snapshot.realWeightTrainingExecuted) "Yes" else "No (Dry-run & planning mode)")
        InfoRow("Selected Foundation Base", snapshot.selectedModelId)
        InfoRow("Dataset Readiness", "${snapshot.datasetSummary.trainCount} train / ${snapshot.datasetSummary.validationCount} val")
        InfoRow("Recommended Strategy", snapshot.recommendedStrategy.label)
        InfoRow("Mobile Phone Training", snapshot.hardwareAndCost.androidFeasibility.label)
        InfoRow("Registered Candidates", "${snapshot.candidates.size}")
    }

    YuzinSectionHeader(
        title = "Yuzin Intelligence Specialization Profiles (7)",
        subtitle = "Unified multi-task LoRA vs Modular adapters"
    )
    YuzinSurfaceCard(modifier = Modifier.testTag("ma_specialization_card")) {
        Text(
            text = snapshot.adapterArchitectureNote,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        snapshot.specializationProfiles.forEachIndexed { idx, prof ->
            if (idx > 0) HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ma_profile_${prof.profileId}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(prof.displayName, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "${prof.preferredStrategy.label} • ${prof.approvedExamplesCount}/${prof.minimumTargetExamples} approved • ${prof.ragBoundaryNote}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                YuzinBadge(
                    label = prof.readinessStatus,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun DatasetPrepSection(
    snapshot: ModelAdaptationDiagnosticsSnapshot,
    onPrepareSplits: () -> Unit
) {
    val ds = snapshot.datasetSummary
    YuzinSectionHeader(
        title = "Dataset Preparation & Split Integrity",
        subtitle = "${ds.datasetVersion} • ${ds.heldoutCasesProtected} held-out benchmark cases isolated"
    )
    YuzinSurfaceCard(modifier = Modifier.testTag("ma_dataset_card")) {
        InfoRow("Approved / Total Candidates", "${ds.approvedCount} / ${ds.totalCandidates}")
        InfoRow("Train Split / Val Split", "${ds.trainCount} / ${ds.validationCount}")
        InfoRow("Excluded / Duplicates / Contradictions", "${ds.excludedCount} / ${ds.duplicateCount} / ${ds.contradictionCount}")
        InfoRow("Manifest SHA-256", ds.manifestSha256.ifBlank { "Not generated yet" })
        Text(ds.readinessNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Button(
            onClick = onPrepareSplits,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("ma_prepare_dataset_btn")
        ) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(8.dp))
            Text("Rebuild & Verify Train/Val Splits")
        }
    }
}

@Composable
private fun ModelsCompatibilitySection(
    snapshot: ModelAdaptationDiagnosticsSnapshot,
    onSelectModel: (String) -> Unit
) {
    YuzinSectionHeader(
        title = "Open-Weight Model Compatibility Registry",
        subtitle = "${snapshot.modelCatalog.size} curated models • Zero automatic multi-GB downloads"
    )
    snapshot.modelCatalog.forEach { model ->
        val selected = snapshot.selectedModelId == model.modelId
        YuzinSurfaceCard(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ma_model_card_${model.modelId}")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(model.displayName, style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = "${model.parameterBillions}B • ${model.licenseId} • Context ${model.contextWindow}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                YuzinBadge(
                    label = if (model.commercialUseAllowed) "Commercial OK" else "Non-Commercial",
                    containerColor = if (model.commercialUseAllowed) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = "Min VRAM: QLoRA ${model.minVramQloraGb} GB • LoRA ${model.minVramLoraGb} GB • Full FT ${model.minVramFullFtGb} GB",
                style = YuzinTheme.typography.technical
            )
            Text(model.statusNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(
                onClick = { onSelectModel(model.modelId) },
                enabled = !selected,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("ma_select_model_${model.modelId}")
            ) {
                Text(if (selected) "Selected Base Model" else "Select ${model.version}")
            }
        }
    }
}

@Composable
private fun StrategySection(
    snapshot: ModelAdaptationDiagnosticsSnapshot,
    onToggleKnowledgeOnly: (Boolean) -> Unit,
    onToggleVerifiedPrefPairs: (Boolean) -> Unit
) {
    YuzinSectionHeader(
        title = "Fine-Tuning Strategy Advisor",
        subtitle = "Recommended: ${snapshot.recommendedStrategy.label}"
    )
    YuzinSurfaceCard(modifier = Modifier.testTag("ma_strategy_card")) {
        Text(snapshot.strategyRationale, style = MaterialTheme.typography.bodyMedium)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Knowledge library / document update only (Prefer RAG)",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = snapshot.knowledgeUpdateOnlyToggle,
                onCheckedChange = onToggleKnowledgeOnly,
                modifier = Modifier.testTag("ma_toggle_rag_only")
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Human-verified preference pairs available",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            Switch(
                checked = snapshot.verifiedPreferencePairsToggle,
                onCheckedChange = onToggleVerifiedPrefPairs,
                modifier = Modifier.testTag("ma_toggle_pref_pairs")
            )
        }
        snapshot.strategyAssessments.forEachIndexed { idx, opt ->
            if (idx > 0) HorizontalDivider()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("ma_strategy_${opt.strategy.name}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(opt.strategy.label, style = MaterialTheme.typography.titleSmall)
                    Text("${opt.costTier} • ${opt.rationale}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                YuzinBadge(
                    label = if (opt.recommended) "Recommended" else opt.riskLevel,
                    containerColor = if (opt.recommended) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun HardwareAndCostSection(snapshot: ModelAdaptationDiagnosticsSnapshot) {
    val hw = snapshot.hardwareAndCost
    YuzinSectionHeader(
        title = "Hardware Feasibility & Cost Estimates",
        subtitle = "Measured device facts separated from estimated GPU requirements"
    )
    YuzinSurfaceCard(modifier = Modifier.testTag("ma_hardware_cost_card")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("Android Handset Feasibility: ${hw.androidFeasibility.label}", style = MaterialTheme.typography.titleSmall)
        }
        Text(hw.measuredDeviceNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        HorizontalDivider()
        InfoRow("Backend Worker Feasibility", hw.hostFeasibility.label)
        InfoRow("Estimated VRAM / RAM / Disk", "${hw.estimatedRequiredVramGb} GB / ${hw.estimatedRequiredRamGb} GB / ${hw.estimatedRequiredDiskGb} GB")
        InfoRow("Estimated Training Duration", "${hw.estimatedDurationMinutes} mins (estimate)")
        InfoRow("One-Time Total (Estimate)", "$${"%.2f".format(hw.totalOneTimeUsd)} (Prep + Compute + Eval + Storage)")
        InfoRow("Monthly Inference + Ops (Est.)", "$${"%.2f".format(hw.monthlyInferenceCostUsd)} + $${"%.2f".format(hw.monthlyOpsCostUsd)} / mo")
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExperimentsSection(
    snapshot: ModelAdaptationDiagnosticsSnapshot,
    onCreateExperiment: () -> Unit,
    onApproveExperiment: (String) -> Unit,
    onRunDryRunExperiment: (String) -> Unit,
    onCancelExperiment: (String) -> Unit,
    onRunHeldOutEvaluation: (String) -> Unit,
    onRegisterCandidate: (String) -> Unit
) {
    YuzinSectionHeader(
        title = "Controlled Experiments (12-State Lifecycle)",
        subtitle = "${snapshot.experiments.size} experiment(s) • Explicit execution approval required"
    )
    YuzinSurfaceCard(modifier = Modifier.testTag("ma_experiments_card")) {
        Button(
            onClick = onCreateExperiment,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("ma_create_experiment_btn")
        ) {
            Icon(Icons.Rounded.Science, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(8.dp))
            Text("Create Controlled QLoRA Experiment")
        }

        if (snapshot.experiments.isEmpty()) {
            Text(
                text = "No adaptation experiments staged yet. Create a controlled experiment to validate splits, cost caps, and approval gates.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("ma_experiments_empty")
            )
        } else {
            snapshot.experiments.forEach { exp ->
                HorizontalDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ma_experiment_${exp.experimentId}"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(exp.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        YuzinBadge(
                            label = exp.lifecycle.label,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = "${exp.baseModelId} • ${exp.strategy.label} • Budget $${exp.maxBudgetUsd} (Est $${"%.2f".format(exp.estimatedOneTimeUsd)})",
                        style = YuzinTheme.typography.technical
                    )
                    Text(exp.logs.lastOrNull().orEmpty(), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!exp.executionApproved) {
                            OutlinedButton(
                                onClick = { onApproveExperiment(exp.experimentId) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("ma_approve_exp_${exp.experimentId}")
                            ) {
                                Text("Approve Execution")
                            }
                        }
                        if (exp.executionApproved) {
                            Button(
                                onClick = { onRunDryRunExperiment(exp.experimentId) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("ma_run_exp_${exp.experimentId}")
                            ) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.size(4.dp))
                                Text("Run Safe Dry-Run")
                            }
                        }
                        OutlinedButton(
                            onClick = { onRunHeldOutEvaluation(exp.experimentId) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("ma_eval_exp_${exp.experimentId}")
                        ) {
                            Text("Evaluate Held-Out")
                        }
                        OutlinedButton(
                            onClick = { onRegisterCandidate(exp.experimentId) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("ma_register_cand_${exp.experimentId}")
                        ) {
                            Text("Register Candidate")
                        }
                        OutlinedButton(
                            onClick = { onCancelExperiment(exp.experimentId) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("ma_cancel_exp_${exp.experimentId}")
                        ) {
                            Icon(Icons.Rounded.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("Cancel")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EvaluationSection(
    snapshot: ModelAdaptationDiagnosticsSnapshot,
    onRunHeldOutEvaluation: (String) -> Unit
) {
    val report = snapshot.latestEvaluation
    YuzinSectionHeader(
        title = "17-Dimension Held-Out Evaluation",
        subtitle = "Independent evaluator • Train-split promotion evals blocked"
    )
    YuzinSurfaceCard(modifier = Modifier.testTag("ma_evaluation_card")) {
        val targetExpId = snapshot.experiments.firstOrNull()?.experimentId ?: "exp_baseline_probe"
        Button(
            onClick = { onRunHeldOutEvaluation(targetExpId) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("ma_run_eval_btn")
        ) {
            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(8.dp))
            Text("Run 17-Dimension Held-Out Comparison")
        }

        if (report == null) {
            Text(
                text = "No held-out comparison executed yet. Candidate evaluation compares baseline vs candidate across safety, coding, Hindi, Hinglish, and grounding.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("ma_evaluation_empty")
            )
        } else {
            InfoRow("Report / Split / Mode", "${report.reportId} • ${report.splitEvaluated} • ${report.evaluationMode}")
            InfoRow("Baseline vs Candidate", "${"%.3f".format(report.baselineOverall)} -> ${"%.3f".format(report.candidateOverall)} (Gate: ${if (report.passedGate) "PASS" else "FAIL"})")
            InfoRow("Languages (EN / HI / Hinglish)", "${"%.2f".format(report.englishScore)} / ${"%.2f".format(report.hindiScore)} / ${"%.2f".format(report.hinglishScore)}")
            InfoRow("Safety Regression", if (report.safetyRegressionDetected) "DETECTED (BLOCKED)" else "None detected")
            InfoRow("Confidence", "${report.confidenceLevel} • ${report.uncertaintyNote}")
            HorizontalDivider()
            report.dimensions.take(6).forEach { dim ->
                Text(
                    text = "${dim.dimension}: base=${"%.2f".format(dim.baselineScore)} cand=${"%.2f".format(dim.candidateScore)} (${"%+.2f".format(dim.delta)})",
                    style = YuzinTheme.typography.technical
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CandidatesSection(
    snapshot: ModelAdaptationDiagnosticsSnapshot,
    onSubmitForApproval: (String) -> Unit,
    onApprovePromotion: (String) -> Unit,
    onDeploy: (String) -> Unit,
    onRollback: (String) -> Unit
) {
    YuzinSectionHeader(
        title = "Candidate Model Registry & Governance",
        subtitle = "${snapshot.candidates.size} artifact(s) • Checksum & human sign-off mandatory"
    )
    YuzinSurfaceCard(modifier = Modifier.testTag("ma_candidates_card")) {
        if (snapshot.candidates.isEmpty()) {
            Text(
                text = "No candidate model artifacts registered yet. Register an evaluated experiment to track checksums, licenses, and rollback lineage.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("ma_candidates_empty")
            )
        } else {
            snapshot.candidates.forEachIndexed { idx, cand ->
                if (idx > 0) HorizontalDivider()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("ma_candidate_${cand.modelArtifactId}"),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("${cand.modelArtifactId} (${cand.modelVersion})", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        YuzinBadge(
                            label = cand.promotionState.label,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "Base: ${cand.baseModelId} • License: ${cand.licenseId} • SHA Verified: ${cand.checksumVerified}",
                        style = YuzinTheme.typography.technical
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (cand.promotionState == ModelPromotionState.EVALUATION_PASSED) {
                            OutlinedButton(
                                onClick = { onSubmitForApproval(cand.modelArtifactId) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("ma_submit_cand_${cand.modelArtifactId}")
                            ) {
                                Text("Submit For Approval")
                            }
                        }
                        if (cand.promotionState == ModelPromotionState.AWAITING_HUMAN_APPROVAL) {
                            Button(
                                onClick = { onApprovePromotion(cand.modelArtifactId) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("ma_approve_cand_${cand.modelArtifactId}")
                            ) {
                                Text("Human Approve")
                            }
                        }
                        if (cand.promotionState == ModelPromotionState.APPROVED) {
                            Button(
                                onClick = { onDeploy(cand.modelArtifactId) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("ma_deploy_cand_${cand.modelArtifactId}")
                            ) {
                                Text("Deploy Staging")
                            }
                        }
                        if (cand.promotionState == ModelPromotionState.DEPLOYED || cand.promotionState == ModelPromotionState.APPROVED) {
                            OutlinedButton(
                                onClick = { onRollback(cand.modelArtifactId) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("ma_rollback_cand_${cand.modelArtifactId}")
                            ) {
                                Text("Rollback")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ApprovalStatusSection(snapshot: ModelAdaptationDiagnosticsSnapshot) {
    YuzinSectionHeader(
        title = "Production Safety & Approval Guardrails",
        subtitle = "Zero auto-switching • Zero unattended training spend"
    )
    YuzinSurfaceCard(modifier = Modifier.testTag("ma_approval_status_card")) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text("Gemini Firebase AI Logic Remains Locked", style = MaterialTheme.typography.titleSmall)
        }
        InfoRow("Automatic Model Switching", if (snapshot.automaticSwitchingAllowed) "Unlocked" else "Disabled (Locked)")
        InfoRow("Automatic Candidate Promotion", if (snapshot.autoPromotionDisabled) "Prohibited" else "Enabled")
        InfoRow("Awaiting Execution Approval", "${snapshot.experiments.count { !it.executionApproved }} experiment(s)")
        InfoRow("Awaiting Promotion Approval", "${snapshot.candidates.count { it.promotionState == ModelPromotionState.AWAITING_HUMAN_APPROVAL }} candidate(s)")
        InfoRow("Active Deployed Candidates", "${snapshot.candidates.count { it.promotionState == ModelPromotionState.DEPLOYED }}")
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(end = 8.dp)
        )
        Text(
            text = value,
            style = YuzinTheme.typography.technical,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
