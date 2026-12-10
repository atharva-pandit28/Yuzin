package com.example.ui.screens.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.backend.BackendEvalComparisonReportDto
import com.example.domain.backend.BackendEvalPolicyConfigDto
import com.example.domain.backend.BackendEvalReliabilityReportDto
import com.example.domain.backend.BackendEvalRunDto
import com.example.domain.evaluation.StudioEvalState
import com.example.domain.evaluation.StudioEvaluationUiState
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinBannerSeverity
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinStatusBanner
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.YuzinViewModel
import java.util.Locale

@Composable
fun StudioEvaluationScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onNavigateToSignIn: () -> Unit,
    onSelectStudioSection: (StudioSection) -> Unit
) {
    val state by viewModel.studioEvaluationState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()
    var urlDraft by rememberSaveable(state.backendBaseUrl) { mutableStateOf(state.backendBaseUrl) }
    var justificationDraft by rememberSaveable { mutableStateOf("") }
    var humanApprovedChecked by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudioTopAppBar(
                title = "Evaluation & Reliability",
                subtitle = "Phase 31 Benchmarks • Provider Readiness",
                titleTestTag = "eval_screen_title",
                backTestTag = "eval_back_btn",
                backContentDescription = "Back",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        StudioAdaptiveBody(
            modifier = Modifier.padding(innerPadding)
        ) { _, horizontalPad ->
            StudioSectionSwitcherBar(
                activeSection = StudioSection.EVALUATION,
                onSelectSection = onSelectStudioSection
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.md)
                    .testTag("eval_dashboard_scroll"),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.md)
            ) {
                StudioBoundaryBanner(
                    title = "Evaluation Isolation Boundary",
                    body = "Production Yuzin chat remains on Gemini via Firebase AI Logic. Evaluations measure backend adapters (Groq) strictly under opt-in cost/privacy gates with zero automatic production migration."
                )

                state.bannerMessage?.let { msg ->
                    YuzinStatusBanner(
                        title = "Evaluation Update",
                        message = msg,
                        severity = YuzinBannerSeverity.INFO,
                        actionLabel = "Dismiss",
                        onActionClick = { viewModel.clearEvalBanner() },
                        modifier = Modifier.testTag("eval_banner_message")
                    )
                }

                EvalStatusAndEndpointCard(
                    state = state,
                    urlDraft = urlDraft,
                    onUrlDraftChange = { urlDraft = it },
                    onApplyUrl = { viewModel.updateEvalBackendUrl(urlDraft) },
                    onRefresh = { viewModel.refreshEvaluationDashboard() },
                    onSignIn = onNavigateToSignIn
                )

                EvalDatasetAndExecutionCard(
                    state = state,
                    onSelectDataset = { viewModel.selectEvalDatasetVersion(it) },
                    onToggleLiveOptIn = { viewModel.setEvalLiveOptIn(it) },
                    onRunBenchmark = { viewModel.runEvaluationBenchmark() },
                    onRunReliability = { viewModel.runProviderReliabilitySuite() },
                    onClearHistory = { viewModel.clearEvaluationHistory() }
                )

                EvalRunResultsCard(
                    state = state,
                    onSelectRun = { viewModel.selectEvalRun(it) }
                )

                EvalFailuresAndRegressionCard(selectedRun = state.selectedRun)

                EvalProviderComparisonCard(report = state.comparisonReport)

                EvalReliabilityCard(report = state.reliabilityReport)

                EvalPolicyAndApprovalCard(
                    state = state,
                    justificationDraft = justificationDraft,
                    onJustificationChange = { justificationDraft = it },
                    humanApprovedChecked = humanApprovedChecked,
                    onHumanApprovedToggle = { humanApprovedChecked = it },
                    onSubmitApproval = {
                        val targetRun = state.selectedRun
                        viewModel.submitHumanEvalApproval(
                            runId = targetRun?.runId ?: "",
                            targetProvider = targetRun?.providerId ?: "groq",
                            targetModel = targetRun?.modelId ?: "llama-3.1-8b-instant",
                            justification = justificationDraft,
                            humanApproved = humanApprovedChecked
                        )
                    }
                )

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
            }
        }
    }
}

@Composable
private fun EvalStatusAndEndpointCard(
    state: StudioEvaluationUiState,
    urlDraft: String,
    onUrlDraftChange: (String) -> Unit,
    onApplyUrl: () -> Unit,
    onRefresh: () -> Unit,
    onSignIn: () -> Unit
) {
    val (fg, bg) = evalStateColors(state.overallState)
    YuzinSurfaceCard(modifier = Modifier.testTag("eval_status_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Backend Evaluation Status",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            YuzinBadge(
                label = state.overallState.label,
                containerColor = bg,
                contentColor = fg,
                modifier = Modifier.testTag("eval_state_badge")
            )
        }

        Text(
            text = state.statusDetail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("eval_status_detail")
        )

        state.lastErrorDetail?.takeIf { it.isNotBlank() }?.let { err ->
            Text(
                text = "Last Code: $err",
                style = YuzinTheme.typography.technical,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.testTag("eval_last_error_detail")
            )
        }

        if (state.isGuest) {
            YuzinStatusBanner(
                title = "Google Sign-In Required",
                message = "Signed-out guests cannot run protected backend benchmarks or access per-account evaluation history.",
                severity = YuzinBannerSeverity.WARNING,
                actionLabel = "Sign In",
                onActionClick = onSignIn,
                modifier = Modifier.testTag("eval_guest_guard_banner")
            )
        }

        OutlinedTextField(
            value = urlDraft,
            onValueChange = onUrlDraftChange,
            label = { Text("Backend Base URL (https:// or loopback http://)") },
            placeholder = { Text("Leave blank when unconfigured (NOT_CONFIGURED)") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("eval_backend_url_input")
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            OutlinedButton(
                onClick = onApplyUrl,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("eval_apply_url_btn")
            ) {
                Text("Save URL")
            }
            Button(
                onClick = onRefresh,
                enabled = !state.isGuest && state.overallState != StudioEvalState.RUNNING && state.backendBaseUrl.isNotBlank(),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("eval_refresh_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text("Sync Backend")
            }
        }
    }
}

@Composable
private fun EvalDatasetAndExecutionCard(
    state: StudioEvaluationUiState,
    onSelectDataset: (String) -> Unit,
    onToggleLiveOptIn: (Boolean) -> Unit,
    onRunBenchmark: () -> Unit,
    onRunReliability: () -> Unit,
    onClearHistory: () -> Unit
) {
    val activeDataset = state.datasets.firstOrNull { it.version == state.selectedDatasetVersion }
    val canExecute = !state.isGuest &&
        state.backendBaseUrl.isNotBlank() &&
        state.overallState != StudioEvalState.RUNNING

    YuzinSurfaceCard(modifier = Modifier.testTag("eval_controls_card")) {
        YuzinSectionHeader(
            title = "Curated Benchmark Suites & Controls",
            subtitle = "Strict synthetic dev/held-out split separation (9 categories A–I)"
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            listOf(
                "dev-v1" to "Dev Suite (dev-v1)",
                "heldout-v1" to "Held-Out (heldout-v1)"
            ).forEach { (version, label) ->
                val selected = state.selectedDatasetVersion == version
                FilterChip(
                    selected = selected,
                    onClick = { onSelectDataset(version) },
                    label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("eval_dataset_${version.replace('-', '_')}")
                )
            }
        }

        if (activeDataset != null) {
            Text(
                text = "Split=${activeDataset.split} • Cases=${activeDataset.caseCount} • Provenance=${activeDataset.provenance} • License=${activeDataset.license}",
                style = YuzinTheme.typography.technical,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("eval_dataset_metadata")
            )
        } else {
            Text(
                text = "Sync backend to load verified dataset provenance, case counts, and license metadata.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = YuzinTheme.spacing.xs)
            ) {
                Text(
                    text = "Opt-In Live Provider Mode",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = if (state.allowLiveProviderOptIn) {
                        "Armed: requests live_provider (requires server opt-in env flag)."
                    } else {
                        "Default OFF: runs deterministic zero-cost mock_fixture suite."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = state.allowLiveProviderOptIn,
                onCheckedChange = onToggleLiveOptIn,
                enabled = !state.isGuest,
                modifier = Modifier.testTag("eval_live_opt_in_switch")
            )
        }

        if (state.overallState == StudioEvalState.RUNNING) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(YuzinComponentShapes.Pill)
                    .testTag("eval_running_progress")
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            Button(
                onClick = onRunBenchmark,
                enabled = canExecute,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("eval_run_benchmark_btn")
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(4.dp))
                Text("Run Benchmark")
            }
            OutlinedButton(
                onClick = onRunReliability,
                enabled = canExecute,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("eval_run_reliability_btn")
            ) {
                Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(4.dp))
                Text("Reliability (14)")
            }
        }

        if (state.runs.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onClearHistory,
                    enabled = canExecute,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("eval_clear_history_btn")
                ) {
                    Text("Clear Account Run History")
                }
            }
        }
    }
}

@Composable
private fun EvalRunResultsCard(
    state: StudioEvaluationUiState,
    onSelectRun: (String) -> Unit
) {
    val run = state.selectedRun
    YuzinSurfaceCard(modifier = Modifier.testTag("eval_results_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            Icon(
                imageVector = Icons.Rounded.Assessment,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Evaluation Scores & Dimension Breakdown",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (state.runs.size > 1) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
            ) {
                state.runs.take(5).forEach { candidate ->
                    FilterChip(
                        selected = candidate.runId == run?.runId,
                        onClick = { onSelectRun(candidate.runId) },
                        label = { Text("${candidate.datasetVersion} (${candidate.runId.takeLast(6)})") },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("eval_run_chip_${candidate.runId}")
                    )
                }
            }
        }

        if (run == null) {
            Text(
                text = "No benchmark runs recorded for this account yet. Run a benchmark suite after connecting to inspect real scores without synthetic placeholders.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("eval_runs_empty")
            )
            return@YuzinSurfaceCard
        }

        Text(
            text = "Run ${run.runId} • ${run.providerId}/${run.modelId} • ${run.executionMode}",
            style = YuzinTheme.typography.technical,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Passed ${run.passedCases}/${run.totalCases} (${formatPct(run.passRate)}) • Overall Score=${formatScore(run.overallScore)} • Latency avg=${formatMs(run.latencyAvgMs)}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("eval_run_headline_metrics")
        )
        Text(
            text = "p50=${formatMs(run.latencyP50Ms)} • p95=${formatMs(run.latencyP95Ms)} • Tokens=${run.totalTokens?.toString() ?: "Not reported"} • Est. Cost=${formatUsd(run.estimatedCostUsd)}",
            style = YuzinTheme.typography.technical,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (run.categorySummaries.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = "Category Breakdown (A–I)",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            run.categorySummaries.forEach { cat ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("eval_cat_${cat.category}"),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = cat.category.replace('_', ' '),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "${cat.passedCases}/${cat.totalCases} (${formatScore(cat.averageScore)})",
                        style = YuzinTheme.typography.technical,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (run.dimensionAverages.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = "10-Dimension Averages",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            run.dimensionAverages.entries.forEach { (key, value) ->
                val formatted = when {
                    value == null -> "N/A"
                    key == "latency_ms" -> "${value.toInt()} ms"
                    else -> formatScore(value)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = key.replace('_', ' '),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatted,
                        style = YuzinTheme.typography.technical,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun EvalFailuresAndRegressionCard(
    selectedRun: BackendEvalRunDto?
) {
    YuzinSurfaceCard(modifier = Modifier.testTag("eval_failures_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            Icon(
                imageVector = Icons.Rounded.BugReport,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Failure Analysis & Regression Tracking",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (selectedRun == null) {
            Text(
                text = "Select or execute a benchmark run to inspect per-case failures and baseline regression deltas.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@YuzinSurfaceCard
        }

        if (selectedRun.failures.isEmpty()) {
            Text(
                text = "Zero benchmark failures recorded in ${selectedRun.runId}.",
                style = MaterialTheme.typography.bodySmall,
                color = YuzinTheme.colors.success,
                modifier = Modifier.testTag("eval_failures_empty")
            )
        } else {
            selectedRun.failures.forEach { f ->
                Surface(
                    shape = YuzinComponentShapes.Card,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("eval_failure_${f.caseId}")
                ) {
                    Column(
                        modifier = Modifier.padding(YuzinTheme.spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "${f.caseId} [${f.failureCategory}] • Score=${formatScore(f.overallScore)}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = f.reason,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (selectedRun.regressions.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = "Baseline Regression Deltas (${selectedRun.baselineRunId ?: "latest"})",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            selectedRun.regressions.take(8).forEach { r ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("eval_regression_${r.caseId}"),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "${r.caseId}: ${r.status}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${formatScore(r.baselineScore)} -> ${formatScore(r.currentScore)} (${"%+.2f".format(Locale.US, r.delta)})",
                        style = YuzinTheme.typography.technical,
                        color = if (r.status == "REGRESSED") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun EvalProviderComparisonCard(
    report: BackendEvalComparisonReportDto?
) {
    YuzinSurfaceCard(modifier = Modifier.testTag("eval_comparison_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.CompareArrows,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Provider Comparison Matrix",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (report == null) {
            Text(
                text = "No provider comparison fetched yet. Sync or run a benchmark to inspect Groq candidate metrics vs backend Gemini availability.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@YuzinSurfaceCard
        }

        report.entries.forEach { entry ->
            Surface(
                shape = YuzinComponentShapes.Card,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("eval_comparison_${entry.providerId}")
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
                            text = "${entry.providerId.uppercase(Locale.US)} • ${entry.modelId}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        YuzinBadge(
                            label = entry.availabilityStatus,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = entry.statusReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (entry.overallScore != null) {
                        Text(
                            text = "Overall=${formatScore(entry.overallScore)} • Pass=${formatPct(entry.passRate)} • Safety=${formatScore(entry.safetyCompliance)} • GatePassed=${entry.qualityGatePassed}",
                            style = YuzinTheme.typography.technical,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        Text(
            text = "${report.policyNote} (Migration Ready=${report.migrationReady})",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EvalReliabilityCard(
    report: BackendEvalReliabilityReportDto?
) {
    YuzinSurfaceCard(modifier = Modifier.testTag("eval_reliability_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            Icon(
                imageVector = Icons.Rounded.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Provider Reliability & Fault-Injection",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (report == null) {
            Text(
                text = "Run Reliability (14) to verify timeout, 429 rate-limit retry, SSE mid-stream failure, cancellation, and recovery behavior.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            return@YuzinSurfaceCard
        }

        Text(
            text = "Passed ${report.passedScenarios}/${report.totalScenarios} • Availability=${report.availabilityStatus} • RecoveryVerified=${report.recoveryVerified}",
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("eval_reliability_headline")
        )
        Text(
            text = "Retries=${report.totalRetries} • Clean Cancellations=${report.totalCancellations} • p50=${formatMs(report.latencyP50Ms)} • p95=${formatMs(report.latencyP95Ms)}",
            style = YuzinTheme.typography.technical,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (report.latencyNote.isNotBlank()) {
            Text(
                text = report.latencyNote,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        report.scenarios.take(14).forEach { s ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("eval_rel_scenario_${s.scenarioId}"),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = s.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (s.passed) "PASS (${s.observedOutcome})" else "FAIL (${s.observedOutcome})",
                    style = YuzinTheme.typography.technical,
                    color = if (s.passed) YuzinTheme.colors.success else MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun EvalPolicyAndApprovalCard(
    state: StudioEvaluationUiState,
    justificationDraft: String,
    onJustificationChange: (String) -> Unit,
    humanApprovedChecked: Boolean,
    onHumanApprovedToggle: (Boolean) -> Unit,
    onSubmitApproval: () -> Unit
) {
    val policy: BackendEvalPolicyConfigDto? = state.policyConfig
    YuzinSurfaceCard(modifier = Modifier.testTag("eval_policy_card")) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            Icon(
                imageVector = Icons.Rounded.Security,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = "Human Approval & Migration Governance",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (policy != null) {
            Text(
                text = "LiveCalls=${policy.allowLiveProviderCalls} • MaxCases=${policy.maxCasesPerRun} • AutoPromote=${policy.autoPromotionEnabled} • PrivateChatEval=${policy.storePrivateConversations}",
                style = YuzinTheme.typography.technical,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("eval_policy_summary")
            )
        } else {
            Text(
                text = "Auto-promotion is disabled server-side. Human approval records readiness only and never migrates production Gemini chat automatically.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        OutlinedTextField(
            value = justificationDraft,
            onValueChange = onJustificationChange,
            label = { Text("Approval Rationale (min 12 chars)") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("eval_approval_justification_input")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = humanApprovedChecked,
                onCheckedChange = onHumanApprovedToggle,
                modifier = Modifier.testTag("eval_human_approval_checkbox")
            )
            Text(
                text = "I confirm explicit human review of the evaluation report (auto_apply stays false).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Button(
            onClick = onSubmitApproval,
            enabled = !state.isGuest && state.backendBaseUrl.isNotBlank() && state.selectedRun != null,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("eval_submit_approval_btn")
        ) {
            Icon(Icons.Rounded.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.size(6.dp))
            Text("Record Human Readiness Decision")
        }

        if (state.approvals.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
                text = "Recorded Approvals (${state.approvals.size})",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("eval_approval_history")
            )
            state.approvals.take(3).forEach { rec ->
                Text(
                    text = "${rec.approvalId} • ${rec.status} • ${rec.targetProvider}/${rec.targetModel} • run=${rec.runId}",
                    style = YuzinTheme.typography.technical,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun evalStateColors(state: StudioEvalState): Pair<Color, Color> {
    val semantic = YuzinTheme.colors
    return when (state) {
        StudioEvalState.COMPLETED -> semantic.success to semantic.successContainer
        StudioEvalState.READY -> MaterialTheme.colorScheme.primary to MaterialTheme.colorScheme.primaryContainer
        StudioEvalState.RUNNING -> MaterialTheme.colorScheme.tertiary to MaterialTheme.colorScheme.tertiaryContainer
        StudioEvalState.NOT_CONFIGURED,
        StudioEvalState.NOT_AVAILABLE -> semantic.warning to semantic.warningContainer
        StudioEvalState.FAILED,
        StudioEvalState.BLOCKED -> semantic.error to semantic.errorContainer
    }
}

private fun formatScore(score: Double?): String =
    if (score == null) "N/A" else "%.2f".format(Locale.US, score)

private fun formatPct(rate: Double?): String =
    if (rate == null) "N/A" else "${(rate * 100).toInt()}%"

private fun formatMs(ms: Double?): String =
    if (ms == null) "N/A" else "%.1f ms".format(Locale.US, ms)

private fun formatUsd(usd: Double?): String =
    if (usd == null) "N/A" else "$%.6f".format(Locale.US, usd)
