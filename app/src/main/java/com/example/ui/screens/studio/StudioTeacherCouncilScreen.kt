package com.example.ui.screens.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.orchestration.ProviderRuntimeState
import com.example.domain.teachercouncil.CandidateQualityStatus
import com.example.domain.teachercouncil.DatasetCurationCategory
import com.example.domain.teachercouncil.ModelPromotionState
import com.example.domain.teachercouncil.TeacherCouncilDiagnosticsSnapshot
import com.example.domain.teachercouncil.TeacherCouncilEvaluationAdapter
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.YuzinViewModel

@Composable
fun StudioTeacherCouncilScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onSelectStudioSection: (StudioSection) -> Unit
) {
    val snapshot by viewModel.teacherCouncilDiagnostics.collectAsStateWithLifecycle()

    StudioTeacherCouncilContent(
        snapshot = snapshot,
        onBack = onBack,
        onSelectStudioSection = onSelectStudioSection,
        onReviewCandidate = { candidateId, decision ->
            viewModel.reviewTeacherCandidate(candidateId, decision)
        },
        onCreateExperiment = { viewModel.createTeacherExperiment() },
        onRunDryRunExperiment = { expId -> viewModel.runTeacherExperimentDryRun(expId) },
        onApproveModel = { artifactId, version, reportId, target ->
            viewModel.approveTeacherModelPromotion(artifactId, version, reportId, target)
        },
        onRejectModel = { artifactId -> viewModel.rejectTeacherModel(artifactId) },
        onRollbackModel = { artifactId -> viewModel.rollbackTeacherModel(artifactId) },
        onToggleSchedulerEnabled = { enabled -> viewModel.setTeacherSchedulerEnabled(enabled) },
        onToggleSchedulerPaused = { paused -> viewModel.setTeacherSchedulerPaused(paused) },
        onRunSchedulerDryCheck = { viewModel.runTeacherSchedulerDryCheck() },
        onRunEvaluation = { ds -> viewModel.runTeacherCouncilEvaluation(ds) }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioTeacherCouncilContent(
    snapshot: TeacherCouncilDiagnosticsSnapshot,
    onBack: () -> Unit,
    onSelectStudioSection: (StudioSection) -> Unit,
    onReviewCandidate: (String, CandidateQualityStatus) -> Unit,
    onCreateExperiment: () -> Unit,
    onRunDryRunExperiment: (String) -> Unit,
    onApproveModel: (String, String, String, String) -> Unit,
    onRollbackModel: (String) -> Unit,
    onToggleSchedulerEnabled: (Boolean) -> Unit,
    onToggleSchedulerPaused: (Boolean) -> Unit,
    onRunSchedulerDryCheck: () -> Unit,
    onRunEvaluation: (String) -> Unit,
    onRejectModel: (String) -> Unit = {}
) {
    val scrollState = rememberScrollState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudioTopAppBar(
                title = "Teacher Council",
                subtitle = "Phase 38 Continuous Learning, Quality Control & Governance",
                titleTestTag = "tc_screen_title",
                backTestTag = "tc_back_btn",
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

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.md)
                    .testTag("tc_scroll"),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.md)
            ) {
                StudioBoundaryBanner(
                    title = "Production Chat Locked to Gemini • Human-Gated Learning",
                    body = "External AI teachers act strictly as backend teaching/critique resources. ChatGPT/Claude consumer subscriptions do NOT grant API access. Private conversations stay excluded by default, and no model deploys automatically."
                )

                // Card 1: Teacher Provider Registry
                YuzinSectionHeader(
                    title = "External Teacher Registry",
                    subtitle = "${snapshot.teachers.count { it.runtimeState == ProviderRuntimeState.CONFIGURED || it.runtimeState == ProviderRuntimeState.AVAILABLE }}/${snapshot.teachers.size} configured (server-side API keys only)"
                )

                YuzinSurfaceCard(modifier = Modifier.testTag("tc_providers_card")) {
                    snapshot.teachers.forEachIndexed { idx, teacher ->
                        if (idx > 0) HorizontalDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tc_teacher_row_${teacher.teacherId}"),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                            ) {
                                Text(
                                    text = teacher.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f)
                                )
                                YuzinBadge(
                                    label = teacher.runtimeState.label,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = teacher.statusReason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = teacher.subscriptionDisclaimer,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Card 2: Quality Review Queue & Comparison Integrity
                YuzinSectionHeader(
                    title = "Candidate Quality Review Queue",
                    subtitle = "${snapshot.candidates.count { it.qualityStatus == CandidateQualityStatus.APPROVED }} approved • ${DatasetCurationCategory.entries.size} dataset categories supported"
                )

                YuzinSurfaceCard(modifier = Modifier.testTag("tc_candidates_card")) {
                    snapshot.activeComparison?.let { cmp ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, modifier = Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
                            Text(
                                text = "Comparison Policy: Majority Consensus != Verified Truth",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = cmp.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HorizontalDivider()
                    }

                    snapshot.candidates.take(4).forEachIndexed { idx, cand ->
                        if (idx > 0) HorizontalDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tc_candidate_row_${cand.candidateId}"),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "${cand.category.displayLabel} (${cand.language})",
                                    style = MaterialTheme.typography.titleSmall
                                )
                                YuzinBadge(
                                    label = cand.qualityStatus.label,
                                    containerColor = if (cand.qualityStatus == CandidateQualityStatus.APPROVED) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = "Prompt: ${cand.promptText}",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Text(
                                text = "Answer: ${cand.targetResponse}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { onReviewCandidate(cand.candidateId, CandidateQualityStatus.APPROVED) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("tc_approve_cand_${cand.candidateId}")
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.size(4.dp))
                                    Text("Approve")
                                }
                                OutlinedButton(
                                    onClick = { onReviewCandidate(cand.candidateId, CandidateQualityStatus.NEEDS_CORRECTION) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("tc_correct_cand_${cand.candidateId}")
                                ) {
                                    Text("Needs Fix")
                                }
                                TextButton(
                                    onClick = { onReviewCandidate(cand.candidateId, CandidateQualityStatus.REJECTED) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("tc_reject_cand_${cand.candidateId}")
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Text("Reject")
                                }
                            }
                        }
                    }
                }

                // Card 3: Experiments & Human Model Promotion Gate
                YuzinSectionHeader(
                    title = "Experiments & Model Promotion Gate",
                    subtitle = "No automated GPU launch • Human approval required before promotion"
                )

                YuzinSurfaceCard(modifier = Modifier.testTag("tc_experiments_card")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Icon(Icons.Rounded.Science, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.secondary)
                            Text("Learning Experiments (${snapshot.experiments.size})", style = MaterialTheme.typography.titleMedium)
                        }
                        OutlinedButton(
                            onClick = onCreateExperiment,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("tc_create_experiment_btn")
                        ) {
                            Text("Prepare Exp")
                        }
                    }

                    snapshot.experiments.forEach { exp ->
                        HorizontalDivider()
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "${exp.name} (${exp.trainingMethod}) • ${exp.statusLabel}",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = exp.statusReason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (exp.baselineScore != null && exp.candidateScore != null) {
                                Text(
                                    text = "Baseline=${String.format(java.util.Locale.US, "%.3f", exp.baselineScore)} -> Candidate=${String.format(java.util.Locale.US, "%.3f", exp.candidateScore)}",
                                    style = YuzinTheme.typography.technical,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            } else {
                                Button(
                                    onClick = { onRunDryRunExperiment(exp.experimentId) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("tc_dry_run_exp_${exp.experimentId}")
                                ) {
                                    Text("Run Offline Dry-Run")
                                }
                            }
                        }
                    }

                    snapshot.models.forEach { mdl ->
                        HorizontalDivider()
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "Model: ${mdl.modelArtifactId}@${mdl.modelVersion} • ${mdl.promotionState.label}",
                                style = MaterialTheme.typography.labelLarge
                            )
                            Text(
                                text = "Target=${mdl.deploymentTarget} • Eval=${mdl.evalReportId ?: "None"} • SafetyPassed=${mdl.safetyPassed}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                if (mdl.promotionState == ModelPromotionState.AWAITING_HUMAN_APPROVAL && !mdl.humanApproved && mdl.evalReportId != null) {
                                    Button(
                                        onClick = {
                                            onApproveModel(
                                                mdl.modelArtifactId,
                                                mdl.modelVersion,
                                                mdl.evalReportId,
                                                mdl.deploymentTarget
                                            )
                                        },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("tc_approve_model_${mdl.modelArtifactId}")
                                    ) {
                                        Text("Human Approve")
                                    }
                                    OutlinedButton(
                                        onClick = { onRejectModel(mdl.modelArtifactId) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("tc_reject_model_${mdl.modelArtifactId}")
                                    ) {
                                        Text("Reject")
                                    }
                                }
                                if (mdl.promotionState == ModelPromotionState.APPROVED || mdl.promotionState == ModelPromotionState.DEPLOYED) {
                                    OutlinedButton(
                                        onClick = { onRollbackModel(mdl.modelArtifactId) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("tc_rollback_model_${mdl.modelArtifactId}")
                                    ) {
                                        Text("Rollback")
                                    }
                                }
                            }
                        }
                    }
                }

                // Card 4: Daily Scheduler & Cost/Privacy Caps
                YuzinSectionHeader(
                    title = "Daily Scheduler & Cost / Privacy Guardrails",
                    subtitle = "State: ${snapshot.schedulerStatus.lifecycleState.label} • Auto Top-Up: OFF"
                )

                YuzinSurfaceCard(modifier = Modifier.testTag("tc_scheduler_card")) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.size(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Enable Daily Learning Schedule (${snapshot.schedulerStatus.scheduleTimeUtc})", style = MaterialTheme.typography.titleSmall)
                            Text("Runs offline/server-side within request & spend caps.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = snapshot.schedulerStatus.enabled,
                            onCheckedChange = onToggleSchedulerEnabled,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("tc_scheduler_enable_switch")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Pause Scheduler", style = MaterialTheme.typography.bodyMedium)
                            Text("Halts scheduled cycles without losing dataset curation progress.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = snapshot.schedulerStatus.paused,
                            onCheckedChange = onToggleSchedulerPaused,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("tc_scheduler_pause_switch")
                        )
                    }

                    Text(
                        text = "Daily Budget: $${String.format(java.util.Locale.US, "%.2f", snapshot.budgetPolicy.dailyBudgetUsd)} • Max Daily Requests: ${snapshot.budgetPolicy.maxDailyRequests} • Private Chat Learning: ${if (snapshot.budgetPolicy.allowPrivateConversationLearning) "OPTED-IN" else "BLOCKED"}",
                        style = YuzinTheme.typography.technical,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Last Report (${snapshot.schedulerStatus.lastReportStatus}): Candidates=${snapshot.schedulerStatus.lastCandidatesGenerated}, Weight Updates=${snapshot.schedulerStatus.lastWeightUpdatesExecuted} — ${snapshot.schedulerStatus.lastSummaryNote}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedButton(
                        onClick = onRunSchedulerDryCheck,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("tc_scheduler_dry_check_btn")
                    ) {
                        Text("Run Scheduler Safety Check")
                    }
                }

                // Card 5: Phase 38 Benchmark Runner
                YuzinSurfaceCard(modifier = Modifier.testTag("tc_eval_card")) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(20.dp), tint = MaterialTheme.colorScheme.primary)
                        Text("Phase 38 Governance & Quality Benchmark", style = MaterialTheme.typography.titleMedium)
                    }
                    Text(
                        text = snapshot.lastEvaluationReport?.summaryText
                            ?: "Verify self-approval blocking, 13-category curation, held-out isolation, and human promotion gates.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onRunEvaluation(TeacherCouncilEvaluationAdapter.availableDatasets[0]) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("tc_run_eval_dev_btn")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("Run Dev Eval")
                        }
                        OutlinedButton(
                            onClick = { onRunEvaluation(TeacherCouncilEvaluationAdapter.availableDatasets[1]) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("tc_run_eval_heldout_btn")
                        ) {
                            Text("Run Heldout Eval")
                        }
                    }
                }

                snapshot.lastActionMessage?.let { msg ->
                    YuzinSurfaceCard(modifier = Modifier.testTag("tc_status_note_card")) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
