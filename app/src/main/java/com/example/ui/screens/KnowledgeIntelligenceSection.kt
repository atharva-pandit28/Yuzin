package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.knowledge.rag.EmbeddingProviderStatus
import com.example.domain.knowledge.rag.EvidenceSufficiency
import com.example.domain.knowledge.rag.RagEvaluationReport
import com.example.domain.knowledge.rag.RagRetrievalConfig
import com.example.domain.knowledge.studio.KnowledgeStudioUiState
import com.example.domain.training.TrainingRole
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinMetricTile
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import java.util.Locale

@Composable
fun KnowledgeIntelligenceSection(
    state: KnowledgeStudioUiState,
    onUpdateRagConfig: (RagRetrievalConfig) -> Unit,
    onRunEvaluation: () -> Unit,
    onClearGaps: () -> Unit
) {
    val canWrite = state.role != TrainingRole.GUEST_READ_ONLY
    KnowledgeIntelligenceConfigCards(
        state = state,
        onUpdateRagConfig = onUpdateRagConfig
    )
    KnowledgeRagEvalAndReasoningCards(
        state = state,
        canWrite = canWrite,
        onRunEvaluation = onRunEvaluation,
        onClearGaps = onClearGaps
    )
}

@Composable
fun KnowledgeIntelligenceConfigCards(
    state: KnowledgeStudioUiState,
    onUpdateRagConfig: (RagRetrievalConfig) -> Unit
) {
    val intel = state.intelligence
    val canWrite = state.role != TrainingRole.GUEST_READ_ONLY
    val semantic = YuzinTheme.colors

    var selectedTopK by remember(intel.retrievalConfig.topK) { mutableStateOf(intel.retrievalConfig.topK) }
    var useRrf by remember(intel.retrievalConfig.useReciprocalRankFusion) {
        mutableStateOf(intel.retrievalConfig.useReciprocalRankFusion)
    }
    var useParentChild by remember(intel.retrievalConfig.includeParentChildContext) {
        mutableStateOf(intel.retrievalConfig.includeParentChildContext)
    }
    var useMultilingual by remember(intel.retrievalConfig.enableMultilingualExpansion) {
        mutableStateOf(intel.retrievalConfig.enableMultilingualExpansion)
    }

    val embeddingColor = when (intel.embeddingStatus) {
        EmbeddingProviderStatus.AVAILABLE_VERIFIED -> semantic.success
        EmbeddingProviderStatus.EMBEDDING_PROVIDER_NOT_CONFIGURED -> semantic.warning
        EmbeddingProviderStatus.UNAVAILABLE -> semantic.error
    }

    YuzinSurfaceCard(
        modifier = Modifier.testTag("rag_embedding_status_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Hub, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                Text(
                    text = "Hybrid RAG & Embedding Status",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium
                )
            }
            YuzinBadge(
                label = intel.embeddingStatus.label,
                containerColor = embeddingColor.copy(alpha = 0.14f),
                contentColor = embeddingColor
            )
        }
        Text(
            text = intel.embeddingStatusMessage,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            YuzinMetricTile("Approved Docs", "${intel.approvedDocsCount}", Modifier.weight(1f), "Indexed parents")
            YuzinMetricTile("Published Chunks", "${intel.approvedChunksCount}", Modifier.weight(1f), "Owner-isolated")
            YuzinMetricTile(
                "RRF Top-K",
                "${intel.retrievalConfig.topK}",
                Modifier.weight(1f),
                if (intel.retrievalConfig.useReciprocalRankFusion) "RRF k=${intel.retrievalConfig.rrfK}" else "Weighted"
            )
        }
        Text(
            text = "Cross-Language: ${intel.crossLanguageStatus}",
            color = semantic.textMuted,
            style = YuzinTheme.typography.technical
        )
    }

    YuzinSurfaceCard(
        modifier = Modifier.testTag("rag_config_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Retrieval & Context Controls",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium
            )
            if (!canWrite) {
                YuzinBadge(
                    label = "Read-Only Guest",
                    containerColor = semantic.warning.copy(alpha = 0.14f),
                    contentColor = semantic.warning
                )
            }
        }
        Text(
            text = "Top-K Passages Returned",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelMedium
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(3, 5, 8).forEach { k ->
                FilterChip(
                    selected = selectedTopK == k,
                    onClick = { if (canWrite) selectedTopK = k },
                    enabled = canWrite,
                    label = { Text("Top-$k", style = MaterialTheme.typography.labelMedium) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("rag_topk_chip_$k")
                )
            }
        }
        RagConfigToggleRow(
            label = "Reciprocal Rank Fusion (BM25 + Metadata + Synonyms + Trigram)",
            checked = useRrf,
            enabled = canWrite,
            tag = "rag_toggle_rrf",
            onCheckedChange = { useRrf = it }
        )
        RagConfigToggleRow(
            label = "Parent-Child Context Expansion (Sibling Chunks & Summary)",
            checked = useParentChild,
            enabled = canWrite,
            tag = "rag_toggle_parent_child",
            onCheckedChange = { useParentChild = it }
        )
        RagConfigToggleRow(
            label = "Multilingual EN / Hindi / Hinglish + Scientific Expansion",
            checked = useMultilingual,
            enabled = canWrite,
            tag = "rag_toggle_multilingual",
            onCheckedChange = { useMultilingual = it }
        )
        Button(
            onClick = {
                onUpdateRagConfig(
                    intel.retrievalConfig.copy(
                        topK = selectedTopK,
                        useReciprocalRankFusion = useRrf,
                        includeParentChildContext = useParentChild,
                        enableMultilingualExpansion = useMultilingual
                    )
                )
            },
            enabled = canWrite,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("rag_apply_config_btn")
        ) {
            Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Apply Retrieval Settings", style = MaterialTheme.typography.labelLarge)
        }
    }

    YuzinSurfaceCard(
        modifier = Modifier.testTag("rag_connectors_card")
    ) {
        Text(
            text = "Live Connector Scaffolds (${intel.connectorAdapters.size})",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = "Connectors remain NOT_CONNECTED until cloud endpoints and credentials are provisioned. Auto-storage without owner approval and provenance validation is disabled.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        intel.connectorAdapters.forEach { adapter ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = adapter.displayName,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.titleSmall
                    )
                    Text(
                        text = "${adapter.category.displayName} • Registered feeds: ${adapter.registeredCountForOwner} • Auto-save: ${if (adapter.supportsAutoStorage) "On" else "Disabled"}",
                        color = semantic.textMuted,
                        style = YuzinTheme.typography.technical
                    )
                }
                YuzinBadge(
                    label = adapter.status.label,
                    containerColor = semantic.warning.copy(alpha = 0.14f),
                    contentColor = semantic.warning
                )
            }
        }
    }
}

@Composable
fun KnowledgeRagEvalAndReasoningCards(
    state: KnowledgeStudioUiState,
    canWrite: Boolean,
    onRunEvaluation: () -> Unit,
    onClearGaps: () -> Unit
) {
    val intel = state.intelligence
    val semantic = YuzinTheme.colors

    YuzinSurfaceCard(
        modifier = Modifier.testTag("rag_eval_card")
    ) {
        Text(
            text = "Retrieval & Grounding Evaluation",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = "Computes Precision@K, Recall@K, MRR, NDCG@K, citation validity, contradiction detection, and cross-language recall.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Button(
            onClick = onRunEvaluation,
            enabled = canWrite && !intel.isEvaluating,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("rag_run_eval_btn")
        ) {
            if (intel.isEvaluating) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("Running IR Benchmark...", style = MaterialTheme.typography.labelLarge)
            } else {
                Icon(Icons.Rounded.Assessment, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Run Real IR Evaluation", style = MaterialTheme.typography.labelLarge)
            }
        }

        val report = intel.latestEvaluationReport
        if (report == null) {
            EmptyLabStateCard(
                title = "No IR Evaluation Run Yet",
                subtitle = "Tap Run Real IR Evaluation to measure real retrieval precision, ranking quality, citation accuracy, and latency.",
                tag = "rag_eval_empty_card"
            )
        } else {
            Text(
                text = report.suiteName,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleSmall
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                YuzinMetricTile("Precision@${report.k}", formatPct(report.precisionAtK), Modifier.weight(1f), "${report.totalCases} cases")
                YuzinMetricTile("Recall@${report.k}", formatPct(report.recallAtK), Modifier.weight(1f), "Cross-lang ${formatPct(report.crossLanguageRecall)}")
                YuzinMetricTile("MRR / NDCG", "%.2f".format(Locale.US, report.mrr), Modifier.weight(1f), "NDCG %.2f".format(Locale.US, report.ndcgAtK))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                YuzinMetricTile("Citations", formatPct(report.citationCorrectnessRate), Modifier.weight(1f), "Validated only")
                YuzinMetricTile("Conflicts", formatPct(report.contradictionDetectionRate), Modifier.weight(1f), "Evidence ${formatPct(report.evidenceCoverageRate)}")
                YuzinMetricTile("Latency", "${report.medianLatencyMs} ms", Modifier.weight(1f), report.approvedDocsLabel())
            }
            Text(
                text = report.notes,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }

    YuzinSurfaceCard(
        modifier = Modifier.testTag("rag_reasoning_card")
    ) {
        Text(
            text = "Multi-Document Reasoning & Citations",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        val diag = intel.lastRetrievalDiagnostics
        val reasoning = intel.lastReasoningReport
        if (diag == null && reasoning == null) {
            EmptyLabStateCard(
                title = "No Knowledge-Grounded Turn Recorded",
                subtitle = "Ask a question in Chat using approved documents to inspect retrieval latency, sub-queries, contradictions, and verified citations.",
                tag = "rag_reasoning_empty_card"
            )
        } else {
            diag?.let { d ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    YuzinMetricTile("Scanned", "${d.candidateChunksScanned}", Modifier.weight(1f), if (d.usedCache) "Cache HIT" else "Fresh scan")
                    YuzinMetricTile("Latency", "${d.latencyMs} ms", Modifier.weight(1f), if (d.rrfUsed) "RRF active" else "Weighted")
                    YuzinMetricTile("Context", "+${d.parentChildExpandedCount}", Modifier.weight(1f), "${d.subQueriesUsed.size.coerceAtLeast(1)} sub-query")
                }
                if (d.effectiveQuery.isNotBlank()) {
                    Text(
                        text = "Effective Query: ${d.effectiveQuery}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
            reasoning?.let { r ->
                val suffColor = when (r.sufficiency) {
                    EvidenceSufficiency.SUFFICIENT_MULTI_DOC -> semantic.success
                    EvidenceSufficiency.SUFFICIENT_SINGLE_DOC -> MaterialTheme.colorScheme.primary
                    EvidenceSufficiency.PARTIAL_OR_CAVEATED -> semantic.warning
                    EvidenceSufficiency.CONFLICTING_SOURCES,
                    EvidenceSufficiency.INSUFFICIENT_OR_EMPTY -> semantic.error
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    YuzinBadge(
                        label = r.sufficiency.label,
                        containerColor = suffColor.copy(alpha = 0.14f),
                        contentColor = suffColor
                    )
                    Text(
                        text = "Confidence ${(r.calibratedConfidence * 100).toInt()}% • ${r.uniqueDocumentCount} doc(s)",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(r.synthesisSummary, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
                if (r.contradictions.isNotEmpty()) {
                    r.contradictions.take(3).forEach { c ->
                        Text(
                            text = "Conflict (${c.contradictionType}): ${c.sourceA} vs ${c.sourceB} — ${c.topicHint}",
                            color = semantic.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                if (r.outdatedWarnings.isNotEmpty()) {
                    Text(
                        text = "Freshness notice: ${r.outdatedWarnings.joinToString("; ")}",
                        color = semantic.warning,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (r.structuredCitations.isNotEmpty()) {
                    Text(
                        text = "Validated Citations (${r.structuredCitations.size}):",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    r.structuredCitations.take(4).forEach { cit ->
                        Text(
                            text = "• ${cit.documentTitle} — ${cit.attributionLine} (${"%.2f".format(Locale.US, cit.relevanceScore)})",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }
    }

    YuzinSurfaceCard(
        modifier = Modifier.testTag("rag_gaps_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Detected Knowledge Gaps (${intel.detectedKnowledgeGaps.size})",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            if (intel.detectedKnowledgeGaps.isNotEmpty()) {
                TextButton(
                    onClick = onClearGaps,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("rag_clear_gaps_btn")
                ) {
                    Text("Clear", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        if (intel.detectedKnowledgeGaps.isEmpty()) {
            EmptyLabStateCard(
                title = "No Open Knowledge Gaps",
                subtitle = "When Yuzin encounters uncovered topics, conflicting sources, or time-sensitive questions, suggested domains and source tiers appear here without auto-downloading anything.",
                tag = "rag_gaps_empty_card"
            )
        } else {
            intel.detectedKnowledgeGaps.take(5).forEach { gap ->
                Surface(
                    shape = YuzinComponentShapes.Chip,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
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
                                text = gap.originalQuery.take(70),
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f)
                            )
                            YuzinBadge(
                                label = gap.gapType.label,
                                containerColor = semantic.warning.copy(alpha = 0.14f),
                                contentColor = semantic.warning
                            )
                        }
                        Text(gap.summary, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                        if (gap.affectedDomains.isNotEmpty()) {
                            Text(
                                text = "Domains: ${gap.affectedDomains.joinToString { it.title }}",
                                color = semantic.textMuted,
                                style = YuzinTheme.typography.technical
                            )
                        }
                        if (gap.recommendedSourceTypes.isNotEmpty()) {
                            Text(
                                text = "Recommended Tiers: ${gap.recommendedSourceTypes.joinToString { it.label }}",
                                color = semantic.textMuted,
                                style = YuzinTheme.typography.technical
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RagConfigToggleRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.testTag(tag)
        )
    }
}

private fun formatPct(value: Double): String = "${(value * 100.0).toInt()}%"

private fun RagEvaluationReport.approvedDocsLabel(): String =
    if (approvedDocumentsCount > 0) "$approvedDocumentsCount approved docs" else "Fixture suite (0 library docs)"
