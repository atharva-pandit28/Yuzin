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
import androidx.compose.material.icons.outlined.AutoGraph
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TaskAlt
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.knowledge.intel.KnowledgeActionSuggestion
import com.example.domain.knowledge.intel.KnowledgeBenchmarkReport
import com.example.domain.knowledge.intel.KnowledgeCapabilityState
import com.example.domain.knowledge.intel.KnowledgeCorpusQualityReport
import com.example.domain.knowledge.intel.KnowledgeGraphSnapshot
import com.example.domain.knowledge.intel.UnifiedKnowledgeDiagnosticsSnapshot
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinSurfaceCard
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KnowledgeIntelligencePhase43Card(
    diagnostics: UnifiedKnowledgeDiagnosticsSnapshot,
    graphSnapshot: KnowledgeGraphSnapshot?,
    qualityReport: KnowledgeCorpusQualityReport?,
    devBenchmark: KnowledgeBenchmarkReport?,
    heldOutBenchmark: KnowledgeBenchmarkReport?,
    suggestions: List<KnowledgeActionSuggestion>,
    onRefresh: () -> Unit,
    onRunBenchmarks: () -> Unit,
    onAcceptSuggestion: (String) -> Unit,
    onDismissSuggestion: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    YuzinSurfaceCard(
        modifier = modifier.testTag("phase43_knowledge_intel_card")
    ) {
        YuzinSectionHeader(
            title = "Unified Knowledge Intelligence",
            subtitle = "Truthful retrieval status, relationship graph, quality & benchmarks",
            actionLabel = "Refresh",
            onActionClick = onRefresh
        )

        Spacer(modifier = Modifier.height(10.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            YuzinBadge(
                label = "Embeddings: ${diagnostics.embeddingCapability.label}",
                selected = diagnostics.embeddingCapability == KnowledgeCapabilityState.AVAILABLE,
                icon = Icons.Outlined.Shield
            )
            YuzinBadge(
                label = if (diagnostics.semanticSearchVerified) "Hybrid Active" else "Keyword Only",
                selected = diagnostics.semanticSearchVerified,
                icon = Icons.Outlined.AutoGraph
            )
            YuzinBadge(
                label = "Room v16 Preserved",
                selected = diagnostics.roomSchemaPreservedV16,
                icon = Icons.Outlined.CheckCircle
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Text(
            text = "Retrieval Mode: ${diagnostics.retrievalMode.displayLabel}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (diagnostics.embeddingCapability == KnowledgeCapabilityState.NOT_CONFIGURED) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Semantic vector embeddings are not configured. Yuzin honestly uses BM25 lexical, metadata, synonym, and trigram matching without fabricating vectors.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricTile("Graph Nodes", "${diagnostics.graphNodeCount}", Modifier.weight(1f))
            MetricTile("Relationships", "${diagnostics.graphEdgeCount}", Modifier.weight(1f))
            MetricTile("Topic Gaps", "${diagnostics.graphGapCount}", Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricTile(
                "Avg Quality",
                if (diagnostics.totalDocuments > 0) "${(diagnostics.qualityAverageScore * 100).toInt()}%" else "—",
                Modifier.weight(1f)
            )
            MetricTile("Revalidate", "${diagnostics.staleRevalidationCount}", Modifier.weight(1f))
            MetricTile("Contradictions", "${diagnostics.contradictionCount}", Modifier.weight(1f))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            MetricTile("Failed Jobs", "${diagnostics.failedIngestions}", Modifier.weight(1f))
            MetricTile("Research Runs", "${diagnostics.researchSessionsCount}", Modifier.weight(1f))
            MetricTile("Blocked Injections", "${diagnostics.injectionNeutralizedCount}", Modifier.weight(1f))
        }

        if (graphSnapshot != null && graphSnapshot.knowledgeGapTopics.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "Single-source topics (consider adding a second source): ${graphSnapshot.knowledgeGapTopics.take(4).joinToString(", ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (qualityReport != null && qualityReport.staleRevalidationCandidatesCount > 0) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "${qualityReport.staleRevalidationCandidatesCount} document(s) in fast-moving domains are flagged for optional revalidation (age alone never marks a document false).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Button(
                onClick = onRunBenchmarks,
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("phase43_run_benchmarks_btn")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Assessment,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.size(6.dp))
                Text("Run Knowledge Benchmarks")
            }
            OutlinedButton(
                onClick = onRefresh,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("phase43_refresh_btn")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Refresh,
                    contentDescription = "Refresh knowledge intelligence",
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        if (devBenchmark != null || heldOutBenchmark != null) {
            Spacer(modifier = Modifier.height(10.dp))
            devBenchmark?.let { r ->
                BenchmarkSummaryRow("DEV Split", r)
            }
            heldOutBenchmark?.let { r ->
                Spacer(modifier = Modifier.height(4.dp))
                BenchmarkSummaryRow("HELD-OUT Split", r)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = r.honestDisclosure,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (suggestions.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            Text(
                text = "Suggested Follow-Ups (Confirmation Required)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            suggestions.take(3).forEach { s ->
                YuzinSurfaceCard(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("phase43_suggestion_${s.id}")
                ) {
                    Text(
                        text = "${s.kind.label}: ${s.title}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = s.summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { onAcceptSuggestion(s.id) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("phase43_accept_${s.id}")
                        ) {
                            Icon(Icons.Outlined.TaskAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("Add Task")
                        }
                        OutlinedButton(
                            onClick = { onDismissSuggestion(s.id) },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("phase43_dismiss_${s.id}")
                        ) {
                            Text("Dismiss")
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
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

@Composable
private fun BenchmarkSummaryRow(label: String, report: KnowledgeBenchmarkReport) {
    val pct = { v: Float -> String.format(Locale.US, "%d%%", (v * 100).toInt()) }
    Text(
        text = "$label: ${report.passedCases}/${report.totalCases} passed · Recall ${pct(report.keywordRecallAtK)} · Citations ${pct(report.citationIntegrityRate)} · Semantic: ${if (report.semanticMetricAvailable) "Verified" else "Not Configured"}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface
    )
}
