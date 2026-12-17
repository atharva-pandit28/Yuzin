package com.example.ui.screens.studio

import androidx.activity.compose.BackHandler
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
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.research.ClaimVerificationStatus
import com.example.domain.research.ResearchDiagnosticsSnapshot
import com.example.domain.research.ResearchEvaluationAdapter
import com.example.domain.research.ResearchLifecycleStage
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.YuzinViewModel

@Composable
fun StudioResearchIntelScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onSelectStudioSection: (StudioSection) -> Unit
) {
    val diagnostics by viewModel.researchDiagnostics.collectAsStateWithLifecycle()

    BackHandler(onBack = onBack)

    StudioResearchIntelContent(
        diagnostics = diagnostics,
        onBack = onBack,
        onSelectStudioSection = onSelectStudioSection,
        onApproveProposal = { id -> viewModel.approveResearchProposal(id, approved = true) },
        onRejectProposal = { id -> viewModel.approveResearchProposal(id, approved = false) },
        onRunEvaluation = { dataset -> viewModel.runResearchEvaluation(dataset) }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioResearchIntelContent(
    diagnostics: ResearchDiagnosticsSnapshot,
    onBack: () -> Unit,
    onSelectStudioSection: (StudioSection) -> Unit,
    onApproveProposal: (String) -> Unit,
    onRejectProposal: (String) -> Unit,
    onRunEvaluation: (String) -> Unit
) {
    val scrollState = rememberScrollState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudioTopAppBar(
                title = "Research Intelligence",
                subtitle = "Phase 37 Grounded Retrieval, Evidence & Knowledge Review",
                titleTestTag = "research_intel_screen_title",
                backTestTag = "research_intel_back_btn",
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
                    .testTag("research_intel_scroll"),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.md)
            ) {
                StudioBoundaryBanner(
                    title = "Source-Grounded & Honest Verification",
                    body = "Yuzin distinguishes verified citations, Knowledge Library hits, unverified gaps, and unconfigured web search slots. External notes require your explicit approval before saving into Knowledge Library."
                )

                // Summary telemetry card
                YuzinSurfaceCard(
                    modifier = Modifier.testTag("research_intel_summary_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = "Research engine summary",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Research Engine • Owner: ${diagnostics.ownerUid}",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        YuzinBadge(
                            label = if (diagnostics.providerIndependent) "Provider-Independent" else "Single",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        text = "Tasks: ${diagnostics.totalResearchTasks} • Sources Retrieved: ${diagnostics.totalSourcesRetrieved} • Partial: ${diagnostics.partialTasksCount} • Failed: ${diagnostics.failedTasksCount}",
                        style = YuzinTheme.typography.technical,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Avg Latency: ${if (diagnostics.averageLatencyMs > 0L) "${diagnostics.averageLatencyMs}ms" else "—"} • Citation Coverage: ${(diagnostics.averageCitationCoverage * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Retrieval Adapters Status
                YuzinSectionHeader(
                    title = "Retrieval Adapters",
                    subtitle = "${diagnostics.adapters.count { it.available }}/${diagnostics.adapters.size} currently configured & ready"
                )

                YuzinSurfaceCard(
                    modifier = Modifier.testTag("research_intel_adapters_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Hub,
                            contentDescription = "Retrieval adapters",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Registered Adapters (${diagnostics.adapters.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    diagnostics.adapters.forEachIndexed { idx, adapter ->
                        if (idx > 0) HorizontalDivider()
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("research_adapter_row_${adapter.adapterId}"),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = adapter.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f)
                                )
                                YuzinBadge(
                                    label = if (adapter.available) "Available" else if (adapter.configured) "Offline" else "Unconfigured",
                                    containerColor = if (adapter.available) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant
                                    },
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = adapter.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (adapter.lastError.isNotBlank()) {
                                Text(
                                    text = "Last note: ${adapter.lastError}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                }

                // Pending Knowledge Ingestion Proposals (Approval Gate)
                YuzinSectionHeader(
                    title = "Knowledge Ingestion Review",
                    subtitle = "${diagnostics.pendingProposals.size} research note(s) awaiting explicit approval"
                )

                YuzinSurfaceCard(
                    modifier = Modifier.testTag("research_intel_proposals_card")
                ) {
                    if (diagnostics.pendingProposals.isEmpty()) {
                        Text(
                            text = "No pending research proposals. Use \"Save to Knowledge Library\" on a researched reply in Chat to queue a verified note here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("research_proposals_empty")
                        )
                    } else {
                        diagnostics.pendingProposals.forEachIndexed { idx, proposal ->
                            if (idx > 0) HorizontalDivider()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("research_proposal_row_${proposal.proposalId}"),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = proposal.title,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    text = "Origin: EXTERNAL_RESEARCH • Citations: ${proposal.citationCount} • URLs: ${proposal.sourceUrls.size}",
                                    style = YuzinTheme.typography.technical,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Button(
                                        onClick = { onApproveProposal(proposal.proposalId) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("research_proposal_approve_${proposal.proposalId}")
                                    ) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.size(4.dp))
                                        Text("Approve & Store")
                                    }
                                    TextButton(
                                        onClick = { onRejectProposal(proposal.proposalId) },
                                        modifier = Modifier
                                            .heightIn(min = 48.dp)
                                            .testTag("research_proposal_reject_${proposal.proposalId}")
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.size(4.dp))
                                        Text("Reject")
                                    }
                                }
                            }
                        }
                    }
                }

                // Recent Research Sessions
                if (diagnostics.recentSessions.isNotEmpty()) {
                    YuzinSectionHeader(
                        title = "Recent Research Sessions",
                        subtitle = "Last ${diagnostics.recentSessions.size} recorded investigations"
                    )
                    YuzinSurfaceCard(
                        modifier = Modifier.testTag("research_intel_sessions_card")
                    ) {
                        diagnostics.recentSessions.forEachIndexed { idx, session ->
                            if (idx > 0) HorizontalDivider()
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = session.sanitizedExternalQuery.ifBlank { session.query },
                                        style = MaterialTheme.typography.labelLarge,
                                        modifier = Modifier.weight(1f)
                                    )
                                    val badgeColor = when (session.overallStatus) {
                                        ClaimVerificationStatus.SUPPORTED -> MaterialTheme.colorScheme.primaryContainer
                                        ClaimVerificationStatus.CONFLICTING,
                                        ClaimVerificationStatus.OUTDATED -> MaterialTheme.colorScheme.errorContainer
                                        else -> MaterialTheme.colorScheme.surfaceVariant
                                    }
                                    YuzinBadge(
                                        label = "${session.stage.displayLabel} • ${session.overallStatus.displayLabel}",
                                        containerColor = badgeColor,
                                        contentColor = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Text(
                                    text = "Sources: ${session.evidenceItems.size} • Claims: ${session.claims.size} • Latency: ${session.latencyMs}ms",
                                    style = YuzinTheme.typography.technical,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (session.stage == ResearchLifecycleStage.PARTIALLY_COMPLETED && session.partialWarnings.isNotEmpty()) {
                                    Text(
                                        text = session.partialWarnings.first(),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                // Offline Research Evaluation Runner
                YuzinSurfaceCard(
                    modifier = Modifier.testTag("research_intel_eval_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                            contentDescription = "Research evaluations",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Phase 37 Research Benchmark Suite",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Text(
                        text = diagnostics.lastEvaluation?.summaryText
                            ?: "Run deterministic 15-case dev or heldout checks (groundedness, citations, conflicts, freshness, injection sanitation, cancellation).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onRunEvaluation(ResearchEvaluationAdapter.availableDatasets[0]) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("research_run_eval_dev_btn")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("Run Dev Eval (15)")
                        }
                        OutlinedButton(
                            onClick = { onRunEvaluation(ResearchEvaluationAdapter.availableDatasets[1]) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("research_run_eval_heldout_btn")
                        ) {
                            Text("Run Heldout Eval (15)")
                        }
                    }
                    diagnostics.lastEvaluation?.let { eval ->
                        HorizontalDivider()
                        Text(
                            text = "Pass: ${eval.passedCases}/${eval.totalCases} • Factual=${(eval.factualSupport * 100).toInt()}% • Citation=${(eval.citationAccuracy * 100).toInt()}% • Conflict=${(eval.contradictionHandling * 100).toInt()}% • Freshness=${(eval.freshnessHandling * 100).toInt()}%",
                            style = YuzinTheme.typography.technical,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
