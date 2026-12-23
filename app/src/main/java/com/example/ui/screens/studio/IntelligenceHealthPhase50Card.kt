package com.example.ui.screens.studio

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.knowledge.evolution.CapabilityLifecycleState
import com.example.domain.observability.IntelligenceObservabilitySnapshot
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinTheme

/**
 * Phase 50 Unified Intelligence Observability Card inside Advanced Studio.
 * Displays truthful lifecycle states for all 10 intelligence subsystems
 * with zero fake readiness percentages.
 */
@Composable
fun IntelligenceHealthPhase50Card(
    snapshot: IntelligenceObservabilitySnapshot,
    modifier: Modifier = Modifier
) {
    val semantic = YuzinTheme.colors
    YuzinSurfaceCard(
        modifier = modifier
            .fillMaxWidth()
            .testTag("phase50_intelligence_health_card")
    ) {
        YuzinSectionHeader(
            title = "Unified Intelligence Health",
            subtitle = "Truthful status across 10 subsystems — no fake readiness percentages"
        )

        snapshot.entries.forEachIndexed { index, entry ->
            if (index > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            }
            val (bgColor, fgColor) = when (entry.state) {
                CapabilityLifecycleState.VERIFIED,
                CapabilityLifecycleState.AVAILABLE ->
                    semantic.success.copy(alpha = 0.14f) to semantic.success
                CapabilityLifecycleState.CONFIGURED_NOT_VERIFIED,
                CapabilityLifecycleState.IMPLEMENTED ->
                    MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
                CapabilityLifecycleState.IMPLEMENTED_NOT_CONFIGURED ->
                    semantic.warning.copy(alpha = 0.14f) to semantic.warning
                CapabilityLifecycleState.UNAVAILABLE,
                CapabilityLifecycleState.BLOCKED ->
                    semantic.error.copy(alpha = 0.14f) to semantic.error
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .testTag("phase50_obs_${entry.id}"),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 8.dp)
                    )
                    YuzinBadge(
                        label = entry.state.label,
                        containerColor = bgColor,
                        contentColor = fgColor
                    )
                }
                Text(
                    text = entry.detail,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
