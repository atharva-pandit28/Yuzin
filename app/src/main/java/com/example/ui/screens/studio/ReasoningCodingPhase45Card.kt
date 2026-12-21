package com.example.ui.screens.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Assessment
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.reasoning.ReasoningCodingDiagnosticsSnapshot
import com.example.domain.reasoning.ReasoningEvalReport
import com.example.domain.specialized.CapabilityRuntimeState
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinSurfaceCard

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReasoningCodingPhase45Card(
    diagnostics: ReasoningCodingDiagnosticsSnapshot,
    devEval: ReasoningEvalReport?,
    heldOutEval: ReasoningEvalReport?,
    onRefresh: () -> Unit,
    onRunEvaluations: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showPhase45Caps by rememberSaveable { mutableStateOf(false) }
    val phase45Caps = diagnostics.capabilities.filter {
        it.capabilityId in PHASE45_CAP_IDS
    }

    YuzinSurfaceCard(
        modifier = modifier.testTag("phase45_reasoning_coding_card")
    ) {
        YuzinSectionHeader(
            title = "Reasoning & Coding",
            subtitle = "Bounded reasoning, static security checks, debugging, math verification & sandbox honesty",
            actionLabel = "Refresh",
            onActionClick = onRefresh
        )

        Spacer(modifier = Modifier.height(10.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            YuzinBadge(
                label = "Reasoning: ${diagnostics.reasoningState.label}",
                selected = diagnostics.reasoningState == CapabilityRuntimeState.AVAILABLE,
                icon = Icons.Outlined.Verified
            )
            YuzinBadge(
                label = "Coding: ${diagnostics.codingState.label}",
                selected = diagnostics.codingState == CapabilityRuntimeState.AVAILABLE,
                icon = Icons.Outlined.Code
            )
            YuzinBadge(
                label = "Static Scan: ${diagnostics.staticAnalysisState.label}",
                selected = diagnostics.staticAnalysisState == CapabilityRuntimeState.AVAILABLE,
                icon = Icons.Outlined.Security
            )
            YuzinBadge(
                label = "Math Verify: ${diagnostics.mathVerificationState.label}",
                selected = diagnostics.mathVerificationState == CapabilityRuntimeState.AVAILABLE,
                icon = Icons.Outlined.Calculate
            )
            YuzinBadge(
                label = "Sandbox: ${diagnostics.executionSandboxState.label}",
                selected = false,
                icon = Icons.Outlined.Block
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "Untrusted code is never executed or simulated. Static checks and proposed tests are honest heuristics, not security certifications.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ReasoningMetricTile("Extended Caps", "${diagnostics.extendedCapabilitiesCount}", Modifier.weight(1f))
            ReasoningMetricTile("Runs", "${diagnostics.totalReasoningRuns}", Modifier.weight(1f))
            ReasoningMetricTile("Sec Findings", "${diagnostics.totalSecurityFindings}", Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ReasoningMetricTile("Aborted/Inc", "${diagnostics.totalIncompleteOrAborted}", Modifier.weight(1f))
            ReasoningMetricTile("Blocked Inj", "${diagnostics.totalInjectionsNeutralized}", Modifier.weight(1f))
            ReasoningMetricTile("Validation", diagnostics.validationState.label, Modifier.weight(1f))
        }

        diagnostics.lastWorkflow?.let { wf ->
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Last Workflow: ${wf.displayLabel} · Status: ${diagnostics.lastStatus?.label ?: "—"}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        diagnostics.lastFailureRedacted?.let { err ->
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Last aborted/failure: $err",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onRunEvaluations,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("phase45_run_evals_btn")
            ) {
                Icon(Icons.Outlined.Assessment, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text("Run Phase 45 Eval")
            }
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("phase45_refresh_btn")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Refresh reasoning and coding diagnostics",
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (devEval != null || heldOutEval != null) {
            Spacer(modifier = Modifier.height(10.dp))
            devEval?.let { r ->
                Text(
                    text = "DEV Split: ${r.passedCases}/${r.totalCases} passed (local deterministic)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            heldOutEval?.let { r ->
                Text(
                    text = "HELD-OUT Split: ${r.passedCases}/${r.totalCases} passed (isolated fixtures)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = r.honestDisclosure,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (phase45Caps.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            TextButton(
                onClick = { showPhase45Caps = !showPhase45Caps },
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("phase45_toggle_caps_btn")
            ) {
                Icon(
                    imageVector = if (showPhase45Caps) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                    contentDescription = if (showPhase45Caps) "Hide Phase 45 capabilities" else "Show Phase 45 capabilities",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text(if (showPhase45Caps) "Hide Phase 45 Capabilities (${phase45Caps.size})" else "Show Phase 45 Capabilities (${phase45Caps.size})")
            }

            if (showPhase45Caps) {
                Spacer(modifier = Modifier.height(6.dp))
                phase45Caps.forEach { cap ->
                    YuzinSurfaceCard(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("phase45_cap_${cap.capabilityId}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = cap.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            YuzinBadge(
                                label = cap.runtimeState.label,
                                selected = cap.runtimeState == CapabilityRuntimeState.AVAILABLE
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = cap.limitations,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        }
    }
}

private val PHASE45_CAP_IDS = setOf(
    "cap_advanced_reasoning",
    "cap_code_understanding",
    "cap_debugging_assistant",
    "cap_static_security_analysis",
    "cap_architecture_analysis",
    "cap_test_generation",
    "cap_math_verification",
    "cap_safe_code_execution_sandbox",
    "cap_solution_validation"
)

@Composable
private fun ReasoningMetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
