package com.example.ui.screens.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.training.AdaptiveModelOrchestrator
import com.example.domain.training.AuditOutcome
import com.example.domain.training.TrainingLabCheckStatus
import com.example.domain.training.TrainingLabUiState
import com.example.domain.training.TrainingRole
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.screens.EmptyLabStateCard
import com.example.ui.screens.checkStatusColor
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import java.util.Locale

@Composable
fun TrainingLabInfraSection(
    state: TrainingLabUiState,
    onRefresh: () -> Unit,
    onConfigureEndpoints: () -> Unit,
    onCopyReport: () -> Unit
) {
    val monitor = state.infraMonitor
    val overallColor = checkStatusColor(monitor.overallStatus)

    YuzinSurfaceCard(
        borderColor = overallColor.copy(alpha = 0.5f),
        modifier = Modifier.testTag("training_infra_summary_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Cloud Infrastructure Monitor",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium
            )
            YuzinBadge(
                label = monitor.overallStatus.displayLabel,
                containerColor = overallColor.copy(alpha = 0.14f),
                contentColor = overallColor
            )
        }
        Text(
            text = "Reports true connection status for Cloud Run backend, GCS Signed-URL storage, registries, Cloud Tasks queue, GPU worker, auth RBAC, and config.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("training_infra_refresh_btn")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Probe Now", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = onCopyReport,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("training_infra_copy_report_btn")
            ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Copy Redacted", style = MaterialTheme.typography.labelMedium)
            }
        }
        if (state.role == TrainingRole.LAB_ADMIN) {
            Button(
                onClick = onConfigureEndpoints,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("training_infra_configure_btn")
            ) {
                Text("Configure Cloud Endpoints", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    monitor.checks.forEach { check ->
        val cColor = checkStatusColor(check.status)
        YuzinSurfaceCard(
            modifier = Modifier.testTag("training_infra_check_${check.id}")
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = check.title,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.weight(1f)
                )
                YuzinBadge(
                    label = check.status.displayLabel,
                    containerColor = cColor.copy(alpha = 0.14f),
                    contentColor = cColor
                )
            }
            Text(
                text = check.summary,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
            if (check.guidance.isNotBlank()) {
                Text(
                    text = "Next: ${check.guidance}",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelMedium
                )
            }
        }
    }
}

@Composable
fun TrainingLabEvaluationsSection(
    state: TrainingLabUiState,
    onRunLocalBenchmark: () -> Unit
) {
    val semantic = YuzinTheme.colors
    val canEval = state.role != TrainingRole.GUEST_READ_ONLY

    StudioBoundaryBanner(
        title = "Evaluation vs. Training",
        body = "Evaluations measure local retrieval precision and candidate model readiness without mutating datasets or triggering weight updates. Cloud LLM benchmarks require a configured eval worker."
    )

    YuzinSurfaceCard {
        Text(
            text = "Evaluation & Adaptive Orchestration",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = "Runs genuine local SemanticKnowledgeRetriever precision probes on-device. Cloud model evaluation remains unconfigured until a GPU worker is provisioned.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Button(
            onClick = onRunLocalBenchmark,
            enabled = canEval,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("training_run_local_eval_btn")
        ) {
            Text("Run Real Local RAG Retrieval Probe", style = MaterialTheme.typography.labelLarge)
        }
    }

    val eval = state.latestLocalRetrievalEval
    if (eval == null) {
        EmptyLabStateCard(
            title = "No evaluation runs executed yet",
            subtitle = "Tap above (when signed in) to measure real local SemanticKnowledgeRetriever Precision@3 and latency.",
            tag = "training_evals_empty"
        )
    } else {
        YuzinSurfaceCard(
            borderColor = semantic.success.copy(alpha = 0.5f),
            modifier = Modifier.testTag("training_eval_result_card")
        ) {
            Text(
                text = eval.benchmarkName,
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleSmall
            )
            Text(
                text = "Precision@3: ${"%.2f".format(Locale.US, eval.retrievalPrecisionAt3 ?: 0.0)} • Median Latency: ${eval.latencyP50Ms ?: 0} ms",
                color = semantic.success,
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                text = eval.notes,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    val descriptors = AdaptiveModelOrchestrator.catalogAvailableDescriptors(
        registeredModels = state.models,
        firebaseConfigured = state.firebaseInitialized
    )
    YuzinSurfaceCard {
        Text(
            text = "Orchestrator Model Routing Descriptors",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleSmall
        )
        descriptors.forEach { d ->
            Text(
                text = "• ${d.modelId} (${d.providerName}) — ${d.availability.name}",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = YuzinTheme.typography.technical
            )
        }
        state.latestRoutingPreview?.let { route ->
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = "Sample Route: ${route.primaryModelId} -> Fallback ${route.fallbackChain.joinToString()}",
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelMedium
            )
            Text(
                text = route.reason,
                color = semantic.textMuted,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
fun TrainingLabGovernanceSection(
    state: TrainingLabUiState,
    onEditPolicy: () -> Unit
) {
    val semantic = YuzinTheme.colors
    val policy = state.budgetPolicy

    YuzinSurfaceCard(
        modifier = Modifier.testTag("training_policy_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Cost Governance & Privacy Policy",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium
            )
            val statusColor = if (policy.trainingExecutionEnabled) semantic.warning else semantic.success
            YuzinBadge(
                label = if (policy.trainingExecutionEnabled) "GPU Enabled" else "Execution Disabled",
                containerColor = statusColor.copy(alpha = 0.14f),
                contentColor = statusColor
            )
        }
        Text(
            text = "Monthly Budget Cap: \$${"%.2f".format(Locale.US, policy.monthlyBudgetUsd)} • Per-Job Limit: \$${"%.2f".format(Locale.US, policy.perJobSpendLimitUsd)}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = "Max Duration: ${policy.maxGpuDurationMinutes}m • Concurrency: ${policy.maxConcurrentJobs} • Timeout: ${policy.jobTimeoutMinutes}m",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = "Billable Confirmation Gate: ${policy.requireExplicitBillableConfirmation} • Private Chat Opt-In: ${policy.allowPrivateConversationTrainingOptIn}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        if (state.role == TrainingRole.LAB_ADMIN) {
            Button(
                onClick = onEditPolicy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("training_edit_policy_btn")
            ) {
                Text("Edit Governance Policy", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    // Future Teacher Council Readiness (Informational Governance Only)
    YuzinSurfaceCard(
        modifier = Modifier.testTag("training_teacher_council_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            Icon(
                imageVector = Icons.Rounded.Groups,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Future Teacher Council Readiness",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            StudioHealthBadge(
                state = StudioHealthState.DEGRADED,
                labelOverride = "Not configured"
            )
        }
        Text(
            text = "Architectural readiness for multi-teacher synthetic data curation & independent evaluation. Neither external provider is connected or active.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        AdvancedStudioCatalog.teacherCouncilSpecs.forEach { spec ->
            Surface(
                shape = YuzinComponentShapes.Chip,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("teacher_council_${spec.id}")
            ) {
                Column(
                    modifier = Modifier.padding(YuzinTheme.spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = spec.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        YuzinBadge(
                            label = spec.statusLabel,
                            containerColor = semantic.warningContainer,
                            contentColor = semantic.onWarningContainer
                        )
                    }
                    Text(
                        text = spec.roleSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    spec.governanceRules.forEach { rule ->
                        Text(
                            text = "• $rule",
                            style = YuzinTheme.typography.technical,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    Text(
        text = "Redacted Experiment & Audit Trail (${state.auditEvents.size})",
        color = MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.titleMedium
    )
    if (state.auditEvents.isEmpty()) {
        EmptyLabStateCard(
            title = "No audit events recorded yet",
            subtitle = "Dataset registrations, lifecycle updates, job submissions, and policy changes appear here with PII redacted.",
            tag = "training_audits_empty"
        )
    } else {
        state.auditEvents.take(25).forEach { ev ->
            val outcomeColor = if (ev.outcome == AuditOutcome.ALLOWED) semantic.success else semantic.error
            YuzinSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${ev.action} (${ev.targetType})",
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleSmall
                    )
                    YuzinBadge(
                        label = ev.outcome.name,
                        containerColor = outcomeColor.copy(alpha = 0.14f),
                        contentColor = outcomeColor
                    )
                }
                Text(
                    text = ev.reason,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
