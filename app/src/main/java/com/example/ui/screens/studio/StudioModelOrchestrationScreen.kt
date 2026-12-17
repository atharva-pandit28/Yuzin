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
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Route
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.orchestration.AiTaskRouteType
import com.example.domain.orchestration.ModelOrchestrationDiagnosticsSnapshot
import com.example.domain.orchestration.ModelOrchestrationEvaluationAdapter
import com.example.domain.orchestration.ProviderRuntimeState
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.YuzinViewModel

@Composable
fun StudioModelOrchestrationScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onSelectStudioSection: (StudioSection) -> Unit
) {
    val diagnostics by viewModel.modelOrchestrationDiagnostics.collectAsStateWithLifecycle()

    StudioModelOrchestrationContent(
        diagnostics = diagnostics,
        onBack = onBack,
        onSelectStudioSection = onSelectStudioSection,
        onSelectTaskRoutePreview = { taskType, preferLowLatency ->
            viewModel.previewOrchestrationRouting(taskType, preferLowLatency)
        },
        onRunEvaluation = { dataset ->
            viewModel.runOrchestrationEvaluation(dataset)
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioModelOrchestrationContent(
    diagnostics: ModelOrchestrationDiagnosticsSnapshot,
    onBack: () -> Unit,
    onSelectStudioSection: (StudioSection) -> Unit,
    onSelectTaskRoutePreview: (AiTaskRouteType, Boolean) -> Unit,
    onRunEvaluation: (String) -> Unit
) {
    val scrollState = rememberScrollState()
    var showModelRegistry by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudioTopAppBar(
                title = "Model Orchestration",
                subtitle = "Phase 36 Provider Registry, Capabilities & Routing Policy",
                titleTestTag = "orch_screen_title",
                backTestTag = "orch_back_btn",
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
                    .testTag("orch_scroll"),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.md)
            ) {
                StudioBoundaryBanner(
                    title = "Unified Architecture — Production Chat Locked to Gemini",
                    body = "Active Yuzin conversation remains strictly on Gemini via Firebase AI Logic. Automatic provider switching and silent Groq fallback are disabled. Unconfigured slots never fabricate availability or API keys."
                )

                // Card 1: Active Production Route Banner
                YuzinSurfaceCard(
                    modifier = Modifier.testTag("orch_production_lock_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Production route lock",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Gemini • ${diagnostics.activeProductionTransport}",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        YuzinBadge(
                            label = "Production Locked",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        text = "Auto-Switch Lock: ${if (diagnostics.automaticSwitchingAllowed) "OFF" else "ON (Manual Governance Only)"} • Owner: ${diagnostics.ownerUid}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Metrics reflect actual recorded turns on this account. Zero fabricated telemetry.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Card 2: Registered & Future Provider Slots
                YuzinSectionHeader(
                    title = "Registered & Future Provider Slots",
                    subtitle = "${diagnostics.providerStatuses.count { it.isAvailable }}/${diagnostics.providerStatuses.size} currently available on client"
                )

                YuzinSurfaceCard(
                    modifier = Modifier.testTag("orch_providers_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Hub,
                            contentDescription = "Provider registry",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Provider Inventory (${diagnostics.providerStatuses.size})",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }

                    diagnostics.providerStatuses.forEachIndexed { idx, provider ->
                        if (idx > 0) {
                            HorizontalDivider()
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("orch_provider_row_${provider.providerId}"),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                            ) {
                                Text(
                                    text = provider.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f)
                                )
                                YuzinBadge(
                                    label = provider.deploymentRole.label,
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                val stateBg = when (provider.runtimeState) {
                                    ProviderRuntimeState.AVAILABLE -> MaterialTheme.colorScheme.primaryContainer
                                    ProviderRuntimeState.CONFIGURED -> MaterialTheme.colorScheme.secondaryContainer
                                    ProviderRuntimeState.RATE_LIMITED,
                                    ProviderRuntimeState.AUTHENTICATION_FAILED -> MaterialTheme.colorScheme.errorContainer
                                    else -> MaterialTheme.colorScheme.surfaceVariant
                                }
                                YuzinBadge(
                                    label = provider.runtimeState.label,
                                    containerColor = stateBg,
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Text(
                                text = "Auth: ${provider.authStatus} • Rate Limit: ${provider.rateLimitStatus} • Stream=${provider.supportsStreaming} • JSON=${provider.supportsStructuredOutput}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = provider.statusReason,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            val tel = provider.usageTelemetry
                            Text(
                                text = "Requests: ${tel.totalRequests} (fail=${tel.failedRequests}) • Tokens: ${tel.totalTokens} • Avg Latency: ${tel.averageLatencyMs?.let { "${it}ms" } ?: "—"}",
                                style = YuzinTheme.typography.technical,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (provider.capabilities.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    provider.capabilities.take(5).forEach { cap ->
                                        YuzinBadge(
                                            label = cap.label,
                                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Card 3: Verified Model Capability Registry
                YuzinSectionHeader(
                    title = "Model Capability Registry",
                    subtitle = "${diagnostics.modelProfiles.size} declared model profile(s) with explicit unknown markers"
                )

                YuzinSurfaceCard(
                    modifier = Modifier.testTag("orch_models_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Memory,
                            contentDescription = "Model capability profiles",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Declared Models (${diagnostics.modelProfiles.size})",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { showModelRegistry = !showModelRegistry },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("orch_models_toggle_btn")
                        ) {
                            Text(if (showModelRegistry) "Hide Details" else "Inspect Models")
                            Icon(
                                imageVector = if (showModelRegistry) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    val displayedModels = if (showModelRegistry) {
                        diagnostics.modelProfiles
                    } else {
                        diagnostics.modelProfiles.take(3)
                    }
                    displayedModels.forEachIndexed { idx, profile ->
                        if (idx > 0) HorizontalDivider()
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${profile.providerId}:${profile.modelId} (${profile.deploymentRole.label})",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Context: ${profile.contextWindowTokens?.toString() ?: "unknown"} • Stream=${profile.supportsStreaming} • JSON=${profile.supportsStructuredOutput} • Tools=${profile.supportsToolCalling}",
                                style = YuzinTheme.typography.technical,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (profile.unknownCapabilities.isNotEmpty()) {
                                Text(
                                    text = "Unknown/Unverified: ${profile.unknownCapabilities.joinToString { it.label }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                // Card 4: Deterministic Routing Policy Previewer
                YuzinSectionHeader(
                    title = "Deterministic Routing Policy Preview",
                    subtitle = "Advisory task suitability preview without switching live production chat"
                )

                YuzinSurfaceCard(
                    modifier = Modifier.testTag("orch_routing_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Route,
                            contentDescription = "Routing policy preview",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Select Task Type",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AiTaskRouteType.entries.forEach { taskType ->
                            val selected = taskType == diagnostics.selectedTaskType
                            FilterChip(
                                selected = selected,
                                onClick = {
                                    onSelectTaskRoutePreview(taskType, diagnostics.preferLowLatencyPreview)
                                },
                                label = {
                                    Text(
                                        text = taskType.label,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("orch_task_chip_${taskType.name}")
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Prefer Low-Latency Tier",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = "Evaluates fast-lite suitability without unlocking auto-switching.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = diagnostics.preferLowLatencyPreview,
                            onCheckedChange = { checked ->
                                onSelectTaskRoutePreview(diagnostics.selectedTaskType, checked)
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("orch_low_latency_switch")
                        )
                    }

                    diagnostics.lastRoutingDecision?.let { decision ->
                        HorizontalDivider()
                        Text(
                            text = "Selected Route: ${decision.selectedProviderId}:${decision.selectedModelId} (Locked=${decision.isRecommendationOnly})",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (decision.recommendedProviderId != null) {
                            Text(
                                text = "Advisory Best: ${decision.recommendedProviderId}:${decision.recommendedModelId} • AutoSwitchBlocked=${decision.autoSwitchBlockedByPolicy}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = decision.explanation,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (decision.rejectionReasons.isNotEmpty()) {
                            Text(
                                text = "Filtered Candidates: ${decision.rejectionReasons.entries.take(3).joinToString(" | ") { "${it.key} -> ${it.value}" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Card 5: Offline Evaluation Runner
                YuzinSurfaceCard(
                    modifier = Modifier.testTag("orch_eval_card")
                ) {
                    Text(
                        text = "Phase 36 Orchestration Benchmark Suite",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = diagnostics.lastEvaluationReport?.summaryText
                            ?: "Run deterministic 10-scenario dev or heldout checks (capability, routing lock, continuity, redaction, error handling).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onRunEvaluation(ModelOrchestrationEvaluationAdapter.availableDatasets[0]) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("orch_run_eval_dev_btn")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("Run Dev Eval (10)")
                        }
                        OutlinedButton(
                            onClick = { onRunEvaluation(ModelOrchestrationEvaluationAdapter.availableDatasets[1]) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("orch_run_eval_heldout_btn")
                        ) {
                            Text("Run Heldout Eval (10)")
                        }
                    }
                    diagnostics.lastEvaluationReport?.let { report ->
                        HorizontalDivider()
                        Text(
                            text = "Result: ${report.passedScenarios}/${report.totalScenarios} passed (${report.datasetVersion})",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (report.allPassed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }
                }

                // Redacted Audit Trail
                if (diagnostics.recentRedactedAuditNotes.isNotEmpty()) {
                    YuzinSurfaceCard(
                        modifier = Modifier.testTag("orch_audit_card")
                    ) {
                        Text(
                            text = "Recent Redacted Orchestration Events",
                            style = MaterialTheme.typography.titleSmall
                        )
                        diagnostics.recentRedactedAuditNotes.takeLast(4).reversed().forEach { note ->
                            Text(
                                text = "• $note",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
