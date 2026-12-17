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
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.agent.AgentDiagnosticsSnapshot
import com.example.domain.agent.AgentEvaluationAdapter
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.YuzinViewModel

@Composable
fun StudioAgentIntelScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onSelectStudioSection: (StudioSection) -> Unit
) {
    val diagnostics by viewModel.agentDiagnostics.collectAsStateWithLifecycle()

    StudioAgentIntelContent(
        diagnostics = diagnostics,
        onBack = onBack,
        onSelectStudioSection = onSelectStudioSection,
        onToggleMediumAutoApprove = { enabled ->
            viewModel.setAgentMediumAutoApprove(enabled)
        },
        onRunEvaluation = { dataset ->
            viewModel.runAgentEvaluation(dataset)
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioAgentIntelContent(
    diagnostics: AgentDiagnosticsSnapshot,
    onBack: () -> Unit,
    onSelectStudioSection: (StudioSection) -> Unit,
    onToggleMediumAutoApprove: (Boolean) -> Unit,
    onRunEvaluation: (String) -> Unit
) {
    val scrollState = rememberScrollState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudioTopAppBar(
                title = "Agent & Action Orchestration",
                subtitle = "Phase 35 Bounded Planning, Tool Registry & Safety",
                titleTestTag = "agent_intel_screen_title",
                backTestTag = "agent_intel_back_btn",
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
                    .testTag("agent_intel_scroll"),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.md)
            ) {
                StudioBoundaryBanner(
                    title = "Bounded & Human-Gated Action Foundation",
                    body = "Yuzin never executes arbitrary shell scripts, code, filesystem mutations, or self-approved model actions. High-risk steps always require fresh human confirmation. Chat remains on Gemini via Firebase AI Logic."
                )

                YuzinSectionHeader(
                    title = "Classifier, Planner & Execution Status",
                    subtitle = "Live orchestration state scoped to current owner"
                )

                YuzinSurfaceCard(
                    modifier = Modifier.testTag("agent_intel_engine_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoFixHigh,
                            contentDescription = "Orchestration status",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Orchestration Runtime",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        YuzinBadge(
                            label = diagnostics.classifierStatus,
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        text = "Planner: ${diagnostics.plannerStatus}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Active Tasks: ${diagnostics.activeTaskCount} • Pending Confirmations: ${diagnostics.pendingConfirmationCount} • Failed/Partial: ${diagnostics.failedOrPartialTaskCount}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                YuzinSectionHeader(
                    title = "Action Safety Policy",
                    subtitle = "LOW read-only • MEDIUM reversible state • HIGH deletion/external sharing"
                )

                YuzinSurfaceCard(
                    modifier = Modifier.testTag("agent_intel_safety_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = "Safety policy",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = diagnostics.safetyPolicyStatus,
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto-run MEDIUM-risk actions",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Off by default. HIGH-risk actions always require explicit confirmation.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = diagnostics.allowMediumWithoutPrompt,
                            onCheckedChange = onToggleMediumAutoApprove,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("agent_medium_auto_approve_switch")
                        )
                    }
                }

                YuzinSectionHeader(
                    title = "Registered Tool Inventory",
                    subtitle = "${diagnostics.availableToolsCount} of ${diagnostics.registeredToolsCount} tools available right now"
                )

                YuzinSurfaceCard(
                    modifier = Modifier.testTag("agent_intel_tools_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Build,
                            contentDescription = "Tool inventory",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Registered Tools (${diagnostics.registeredToolsCount})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    diagnostics.toolStatuses.take(8).forEach { st ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = st.toolId,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            YuzinBadge(
                                label = if (st.available) "Available" else "Unavailable",
                                containerColor = if (st.available) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                contentColor = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        if (!st.available && st.reason.isNotBlank()) {
                            Text(
                                text = st.reason,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                YuzinSectionHeader(
                    title = "Redacted Execution Audit Log",
                    subtitle = "No sensitive tokens, credentials, or raw PII persisted"
                )

                YuzinSurfaceCard(
                    modifier = Modifier.testTag("agent_intel_audit_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = "Audit trail",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Recent Events (${diagnostics.recentAuditEvents.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    if (diagnostics.recentAuditEvents.isEmpty()) {
                        Text(
                            text = "No orchestrated task events recorded yet in this session.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        diagnostics.recentAuditEvents.takeLast(5).reversed().forEach { ev ->
                            HorizontalDivider()
                            Text(
                                text = "${ev.eventType} • ${ev.toState ?: ""}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = ev.sanitizedDetail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                YuzinSurfaceCard(
                    modifier = Modifier.testTag("agent_intel_eval_card")
                ) {
                    Text(
                        text = "Phase 35 Benchmark Suite",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = diagnostics.lastEvaluationSummary ?: "Verify intent classification, cycle rejection, and HIGH-risk gating offline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onRunEvaluation(AgentEvaluationAdapter.availableDatasets[0]) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("agent_run_eval_dev_btn")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("Run Dev Eval")
                        }
                        OutlinedButton(
                            onClick = { onRunEvaluation(AgentEvaluationAdapter.availableDatasets[1]) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("agent_run_eval_heldout_btn")
                        ) {
                            Text("Run Heldout Eval")
                        }
                    }
                }
            }
        }
    }
}
