package com.example.ui.screens.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.knowledge.rag.EmbeddingProviderStatus
import com.example.domain.knowledge.studio.KnowledgeStudioUiState
import com.example.domain.training.TrainingRole
import com.example.ui.components.YuzinMetricTile
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.screens.KnowledgeRagEvalAndReasoningCards
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import java.util.Locale

@Composable
fun KnowledgeStudioOverviewSection(
    state: KnowledgeStudioUiState,
    onOpenImport: () -> Unit,
    onOpenExport: () -> Unit,
    onSelectTab: (KnowledgeStudioTab) -> Unit,
    onAuditIndex: (() -> Unit)? = null
) {
    val canWrite = state.role != TrainingRole.GUEST_READ_ONLY
    val s = state.stats
    val intel = state.intelligence
    val embeddingHealth = when (intel.embeddingStatus) {
        EmbeddingProviderStatus.AVAILABLE_VERIFIED -> StudioHealthState.HEALTHY
        EmbeddingProviderStatus.EMBEDDING_PROVIDER_NOT_CONFIGURED -> StudioHealthState.DEGRADED
        EmbeddingProviderStatus.UNAVAILABLE -> StudioHealthState.UNAVAILABLE
    }

    StudioBoundaryBanner(
        title = "Knowledge & RAG Retrieval (No Weight Fine-Tuning)",
        body = "Approved documents are chunked and searched locally via Hybrid RRF for cited answers. Importing or indexing never alters model weights or triggers GPU training.",
        modifier = Modifier.testTag("knowledge_rag_boundary_banner")
    )

    YuzinSurfaceCard(
        modifier = Modifier.testTag("knowledge_overview_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Knowledge Base Status (${state.libraryHealthState.label})",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.testTag("knowledge_health_status_badge")
            )
            StudioHealthBadge(
                state = embeddingHealth,
                labelOverride = if (intel.embeddingStatus == EmbeddingProviderStatus.EMBEDDING_PROVIDER_NOT_CONFIGURED) {
                    "Keyword Only • Embeddings Not Configured"
                } else {
                    intel.embeddingStatus.label
                }
            )
        }

        Text(
            text = "${state.retrievalMode.label} — ${intel.embeddingStatusMessage}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            YuzinMetricTile(
                label = "Documents",
                value = "${s.totalDocuments}",
                subtitle = "${s.approvedDocuments} approved • ${s.collectionsCount} col.",
                modifier = Modifier.weight(1f)
            )
            YuzinMetricTile(
                label = "Published Chunks",
                value = "${s.publishedChunks}",
                subtitle = "${s.totalChunks} total",
                modifier = Modifier.weight(1f)
            )
            YuzinMetricTile(
                label = "Pending / Gaps",
                value = "${s.pendingDocuments} / ${intel.detectedKnowledgeGaps.size}",
                subtitle = AdvancedStudioMapper.formatBytesCompact(s.storedSourceBytes),
                modifier = Modifier.weight(1f)
            )
        }

        state.lastIndexAudit?.let { audit ->
            Text(
                text = audit.summary,
                style = YuzinTheme.typography.technical,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("knowledge_last_audit_text")
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            Button(
                onClick = onOpenImport,
                enabled = canWrite,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("knowledge_overview_import_btn")
            ) {
                Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Import Docs", style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(
                onClick = onOpenExport,
                enabled = canWrite,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("knowledge_overview_export_btn")
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Export JSONL", style = MaterialTheme.typography.labelLarge)
            }
        }
        if (onAuditIndex != null) {
            OutlinedButton(
                onClick = onAuditIndex,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("knowledge_audit_index_btn")
            ) {
                Text("Verify Index Consistency & Clean Orphans", style = MaterialTheme.typography.labelMedium)
            }
        }
    }

    YuzinSurfaceCard {
        YuzinSectionHeader(
            title = "Workspace Shortcuts",
            subtitle = "Jump directly to sources, pipeline queue, indexing rules, or retrieval verification"
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            OutlinedButton(
                onClick = { onSelectTab(KnowledgeStudioTab.SOURCES) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Text("Sources & Docs", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = { onSelectTab(KnowledgeStudioTab.TESTING) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Text("Retrieval Test", style = MaterialTheme.typography.labelMedium)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            OutlinedButton(
                onClick = { onSelectTab(KnowledgeStudioTab.INGESTION) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Text("Queue & Feeds", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = { onSelectTab(KnowledgeStudioTab.INDEXING) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Text("Indexing Config", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
fun KnowledgeRetrievalTestingSection(
    state: KnowledgeStudioUiState,
    onSearchChange: (String) -> Unit,
    onRunEvaluation: () -> Unit,
    onClearGaps: () -> Unit
) {
    val canWrite = state.role != TrainingRole.GUEST_READ_ONLY

    YuzinSurfaceCard(
        modifier = Modifier.testTag("knowledge_retrieval_tester_card")
    ) {
        Text(
            text = "Interactive Retrieval Tester",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Queries only approved, owner-isolated chunks in local SemanticKnowledgeRetriever.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onSearchChange,
            label = { Text("Test retrieval query (English / Hindi / Hinglish)") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("knowledge_search_input")
        )
        if (state.searchQuery.isNotBlank()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("knowledge_search_results")
            ) {
                Text(
                    text = "Matched Chunks (${state.searchResults.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
                if (state.searchResults.isEmpty()) {
                    Text(
                        text = "No approved chunks matched '${state.searchQuery}'. Import and approve a document first.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    state.searchResults.take(8).forEach { hit ->
                        Surface(
                            shape = YuzinComponentShapes.Chip,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(YuzinTheme.spacing.sm),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = hit.sourceAttribution,
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = hit.chunk.content,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.bodySmall
                                )
                                Text(
                                    text = "Score ${"%.2f".format(Locale.US, hit.score)} • Lang=${hit.chunk.language} • Terms=${hit.matchedTerms.joinToString()}",
                                    color = YuzinTheme.colors.textMuted,
                                    style = YuzinTheme.typography.technical
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    KnowledgeRagEvalAndReasoningCards(
        state = state,
        canWrite = canWrite,
        onRunEvaluation = onRunEvaluation,
        onClearGaps = onClearGaps
    )
}
