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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Psychology
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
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
import com.example.domain.specialized.CapabilityRuntimeState
import com.example.domain.specialized.SpecializedDiagnosticsSnapshot
import com.example.domain.specialized.SpecializedEvalReport
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinSurfaceCard

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SpecializedIntelligencePhase44Card(
    diagnostics: SpecializedDiagnosticsSnapshot,
    devEval: SpecializedEvalReport?,
    heldOutEval: SpecializedEvalReport?,
    onRefresh: () -> Unit,
    onRunEvaluations: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showRegistry by rememberSaveable { mutableStateOf(false) }

    YuzinSurfaceCard(
        modifier = modifier.testTag("phase44_specialized_intel_card")
    ) {
        YuzinSectionHeader(
            title = "Specialized Intelligence",
            subtitle = "Internal multi-domain capability registry, reasoning policy & quality diagnostics",
            actionLabel = "Refresh",
            onActionClick = onRefresh
        )

        Spacer(modifier = Modifier.height(10.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            YuzinBadge(
                label = "Shared Gemini Model",
                selected = true,
                icon = Icons.Outlined.Psychology
            )
            YuzinBadge(
                label = if (diagnostics.specialistModelsConfigured) "Specialists Active" else "No Specialist Models",
                selected = diagnostics.specialistModelsConfigured,
                icon = Icons.Outlined.Shield
            )
            YuzinBadge(
                label = "Room v16 Preserved",
                selected = diagnostics.roomSchemaPreservedV16,
                icon = Icons.Outlined.CheckCircle
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Text(
            text = "Yuzin remains one unified assistant. Domain selection happens internally without switching modes or personalities.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SpecializedMetricTile("Available", "${diagnostics.availableCapabilities}/${diagnostics.totalCapabilities}", Modifier.weight(1f))
            SpecializedMetricTile("Not Config", "${diagnostics.notConfiguredCapabilities}", Modifier.weight(1f))
            SpecializedMetricTile("Degraded/Fail", "${diagnostics.degradedOrFailedCapabilities}", Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SpecializedMetricTile("Composed Runs", "${diagnostics.totalComposedRequests}", Modifier.weight(1f))
            SpecializedMetricTile("Fallbacks", "${diagnostics.totalFallbackCount}", Modifier.weight(1f))
            SpecializedMetricTile("Blocked Inj", "${diagnostics.injectionsNeutralizedCount}", Modifier.weight(1f))
        }

        diagnostics.lastPrimaryDomain?.let { primary ->
            Spacer(modifier = Modifier.height(10.dp))
            val secLabel = if (diagnostics.lastSecondaryDomains.isNotEmpty()) {
                " + " + diagnostics.lastSecondaryDomains.joinToString(", ") { it.displayLabel }
            } else ""
            Text(
                text = "Last Turn: ${primary.displayLabel}$secLabel · Depth: ${diagnostics.lastReasoningDepth?.displayLabel ?: "—"} · Quality Warnings: ${diagnostics.lastQualityWarningsCount}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        diagnostics.lastFailureRedacted?.let { err ->
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Last fallback/failure: $err",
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
                    .testTag("phase44_run_evals_btn")
            ) {
                Icon(Icons.Outlined.Assessment, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.size(6.dp))
                Text("Run Phase 44 Eval")
            }
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("phase44_refresh_btn")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Refresh specialized intelligence",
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
                    text = "HELD-OUT Split: ${r.passedCases}/${r.totalCases} passed (isolated from training)",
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

        Spacer(modifier = Modifier.height(8.dp))

        TextButton(
            onClick = { showRegistry = !showRegistry },
            modifier = Modifier
                .fillMaxWidth()
                .minimumInteractiveComponentSize()
                .testTag("phase44_toggle_registry_btn")
        ) {
            Icon(
                imageVector = if (showRegistry) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (showRegistry) "Hide capability registry" else "Show capability registry",
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.size(6.dp))
            Text(if (showRegistry) "Hide Capability Registry (${diagnostics.capabilities.size})" else "Show Capability Registry (${diagnostics.capabilities.size})")
        }

        if (showRegistry) {
            Spacer(modifier = Modifier.height(6.dp))
            diagnostics.capabilities.forEach { cap ->
                YuzinSurfaceCard(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("phase44_cap_${cap.capabilityId}")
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
                    Text(
                        text = "Fallback: ${cap.fallbackBehavior} · Externally Verified: ${if (cap.externallyVerified) "Yes" else "No"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun SpecializedMetricTile(label: String, value: String, modifier: Modifier = Modifier) {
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
