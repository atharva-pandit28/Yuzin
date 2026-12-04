package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.knowledge.rag.*
import com.example.domain.knowledge.studio.KnowledgeStudioUiState
import com.example.domain.training.TrainingRole
import com.example.ui.theme.*
import java.util.Locale

@Composable
fun KnowledgeIntelligenceSection(
    state: KnowledgeStudioUiState,
    onUpdateRagConfig: (RagRetrievalConfig) -> Unit,
    onRunEvaluation: () -> Unit,
    onClearGaps: () -> Unit
) {
    val colors = LocalYuzinColors.current
    val intel = state.intelligence
    val canWrite = state.role != TrainingRole.GUEST_READ_ONLY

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

    val semantic = YuzinTheme.colors
    val embeddingColor = when (intel.embeddingStatus) {
        EmbeddingProviderStatus.AVAILABLE_VERIFIED -> semantic.success
        EmbeddingProviderStatus.EMBEDDING_PROVIDER_NOT_CONFIGURED -> semantic.warning
        EmbeddingProviderStatus.UNAVAILABLE -> semantic.error
    }

    // 1. Embedding & Retrieval Readiness Card
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rag_embedding_status_card")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    Icon(Icons.Default.Hub, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                    Text(
                        "Hybrid RAG & Embedding Status",
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
                StatusChip(intel.embeddingStatus.label, embeddingColor)
            }
            Text(
                intel.embeddingStatusMessage,
                color = colors.textSecondary,
                fontSize = 11.sp,
                lineHeight = 16.sp
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Approved Docs", "${intel.approvedDocsCount}", "Indexed parents", Modifier.weight(1f))
                MetricTile("Published Chunks", "${intel.approvedChunksCount}", "Owner-isolated", Modifier.weight(1f))
                MetricTile("RRF Top-K", "${intel.retrievalConfig.topK}", if (intel.retrievalConfig.useReciprocalRankFusion) "RRF k=${intel.retrievalConfig.rrfK}" else "Weighted", Modifier.weight(1f))
            }
            Text(
                "Cross-Language: ${intel.crossLanguageStatus}",
                color = colors.textMuted,
                fontSize = 11.sp
            )
        }
    }

    // 2. Hybrid Retrieval Configuration Card
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rag_config_card")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Retrieval & Context Controls",
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                if (!canWrite) {
                    StatusChip("Read-Only Guest", semantic.warning)
                }
            }
            Text("Top-K Passages Returned", color = colors.textSecondary, fontSize = 11.sp)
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
                        label = { Text("Top-$k", fontSize = 12.sp) },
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
                Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Apply Retrieval Settings", fontSize = 12.sp)
            }
        }
    }

    // 3. IR Retrieval & Reasoning Evaluation Card
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rag_eval_card")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Retrieval & Grounding Evaluation",
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                    Text(
                        "Computes Precision@K, Recall@K, MRR, NDCG@K, citation validity, contradiction detection, and cross-language recall.",
                        color = colors.textSecondary,
                        fontSize = 11.sp
                    )
                }
            }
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
                    Text("Running IR Benchmark...", fontSize = 12.sp)
                } else {
                    Icon(Icons.Default.Assessment, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Run Real IR Evaluation", fontSize = 12.sp)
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
                    report.suiteName,
                    color = colors.primary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp
                )
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("Precision@${report.k}", formatPct(report.precisionAtK), "${report.totalCases} cases", Modifier.weight(1f))
                    MetricTile("Recall@${report.k}", formatPct(report.recallAtK), "Cross-lang ${formatPct(report.crossLanguageRecall)}", Modifier.weight(1f))
                    MetricTile("MRR / NDCG", "%.2f".format(Locale.US, report.mrr), "NDCG %.2f".format(Locale.US, report.ndcgAtK), Modifier.weight(1f))
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MetricTile("Citations", formatPct(report.citationCorrectnessRate), "Validated only", Modifier.weight(1f))
                    MetricTile("Conflicts", formatPct(report.contradictionDetectionRate), "Evidence ${formatPct(report.evidenceCoverageRate)}", Modifier.weight(1f))
                    MetricTile("Latency", "${report.medianLatencyMs} ms", "${report.approvedDocsLabel()}", Modifier.weight(1f))
                }
                Text(
                    report.notes,
                    color = colors.textSecondary,
                    fontSize = 11.sp,
                    lineHeight = 15.sp
                )
            }
        }
    }

    // 4. Multi-Document Reasoning & Last Turn Diagnostics Card
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rag_reasoning_card")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Multi-Document Reasoning & Citations",
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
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
                        MetricTile("Scanned", "${d.candidateChunksScanned}", if (d.usedCache) "Cache HIT" else "Fresh scan", Modifier.weight(1f))
                        MetricTile("Latency", "${d.latencyMs} ms", if (d.rrfUsed) "RRF active" else "Weighted", Modifier.weight(1f))
                        MetricTile("Context", "+${d.parentChildExpandedCount}", "${d.subQueriesUsed.size.coerceAtLeast(1)} sub-query", Modifier.weight(1f))
                    }
                    if (d.effectiveQuery.isNotBlank()) {
                        Text(
                            "Effective Query: ${d.effectiveQuery}",
                            color = colors.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
                reasoning?.let { r ->
                    val suffColor = when (r.sufficiency) {
                        EvidenceSufficiency.SUFFICIENT_MULTI_DOC -> semantic.success
                        EvidenceSufficiency.SUFFICIENT_SINGLE_DOC -> semantic.primary
                        EvidenceSufficiency.PARTIAL_OR_CAVEATED -> semantic.warning
                        EvidenceSufficiency.CONFLICTING_SOURCES,
                        EvidenceSufficiency.INSUFFICIENT_OR_EMPTY -> semantic.error
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusChip(r.sufficiency.label, suffColor)
                        Text(
                            "Confidence ${(r.calibratedConfidence * 100).toInt()}% • ${r.uniqueDocumentCount} doc(s)",
                            color = colors.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                    Text(r.synthesisSummary, color = colors.textPrimary, fontSize = 12.sp, lineHeight = 16.sp)
                    if (r.contradictions.isNotEmpty()) {
                        r.contradictions.take(3).forEach { c ->
                            Text(
                                "Conflict (${c.contradictionType}): ${c.sourceA} vs ${c.sourceB} — ${c.topicHint}",
                                color = semantic.error,
                                fontSize = 11.sp
                            )
                        }
                    }
                    if (r.outdatedWarnings.isNotEmpty()) {
                        Text(
                            "Freshness notice: ${r.outdatedWarnings.joinToString("; ")}",
                            color = semantic.warning,
                            fontSize = 11.sp
                        )
                    }
                    if (r.structuredCitations.isNotEmpty()) {
                        Text(
                            "Validated Citations (${r.structuredCitations.size}):",
                            color = colors.textSecondary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        r.structuredCitations.take(4).forEach { cit ->
                            Text(
                                "• ${cit.documentTitle} — ${cit.attributionLine} (${"%.2f".format(Locale.US, cit.relevanceScore)})",
                                color = colors.textPrimary,
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
    }

    // 5. Knowledge Gaps & Research Handoff Card
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rag_gaps_card")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Detected Knowledge Gaps (${intel.detectedKnowledgeGaps.size})",
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier.weight(1f)
                )
                if (intel.detectedKnowledgeGaps.isNotEmpty()) {
                    TextButton(
                        onClick = onClearGaps,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("rag_clear_gaps_btn")
                    ) {
                        Text("Clear", fontSize = 12.sp)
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
                        shape = RoundedCornerShape(10.dp),
                        color = colors.surfaceVariant,
                        border = BorderStroke(0.5.dp, colors.outline),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    gap.originalQuery.take(70),
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    modifier = Modifier.weight(1f)
                                )
                                StatusChip(gap.gapType.label, semantic.warning)
                            }
                            Text(gap.summary, color = colors.textSecondary, fontSize = 11.sp)
                            if (gap.affectedDomains.isNotEmpty()) {
                                Text(
                                    "Domains: ${gap.affectedDomains.joinToString { it.title }}",
                                    color = colors.textMuted,
                                    fontSize = 10.sp
                                )
                            }
                            if (gap.recommendedSourceTypes.isNotEmpty()) {
                                Text(
                                    "Recommended Tiers: ${gap.recommendedSourceTypes.joinToString { it.label }}",
                                    color = colors.textMuted,
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // 6. Live Feed & Research Connector Scaffolds Card
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("rag_connectors_card")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "Live Connector Scaffolds (${intel.connectorAdapters.size})",
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                "Connectors remain NOT_CONNECTED until cloud endpoints and credentials are provisioned. Auto-storage without owner approval and provenance validation is disabled.",
                color = colors.textSecondary,
                fontSize = 11.sp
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
                        Text(adapter.displayName, color = colors.textPrimary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        Text(
                            "${adapter.category.displayName} • Registered feeds: ${adapter.registeredCountForOwner} • Auto-save: ${if (adapter.supportsAutoStorage) "On" else "Disabled"}",
                            color = colors.textMuted,
                            fontSize = 10.sp
                        )
                    }
                    StatusChip(adapter.status.label, semantic.warning)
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
    val colors = LocalYuzinColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            color = colors.textPrimary,
            fontSize = 12.sp,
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
