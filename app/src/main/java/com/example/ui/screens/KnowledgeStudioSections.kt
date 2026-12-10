package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import com.example.domain.knowledge.studio.KnowledgeProcessingPipeline
import com.example.domain.knowledge.studio.KnowledgeStudioUiState
import com.example.domain.knowledge.studio.LiveFeedStatus
import com.example.domain.knowledge.studio.PipelineJobStatus
import com.example.domain.training.TrainingRole
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinMetricTile
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.screens.studio.AdvancedStudioMapper
import com.example.ui.screens.studio.KnowledgeDocumentCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import java.util.Locale

@Composable
fun KnowledgeLibrarySection(
    state: KnowledgeStudioUiState,
    onOpenImport: () -> Unit,
    onOpenExport: () -> Unit,
    onSearchChange: (String) -> Unit,
    onSelectDomain: (String) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onApproveDoc: (String) -> Unit,
    onRejectDoc: (String) -> Unit,
    onReprocessDoc: (String) -> Unit,
    onDeleteDoc: (String) -> Unit,
    onSelectCollection: (String) -> Unit = {},
    onOpenManageCollections: () -> Unit = {},
    onMoveDocToCollection: ((String, String) -> Unit)? = null
) {
    val canWrite = state.role != TrainingRole.GUEST_READ_ONLY
    val s = state.stats

    YuzinSurfaceCard(
        modifier = Modifier.testTag("knowledge_stats_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Knowledge Library Metrics",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "${AdvancedStudioMapper.formatBytesCompact(s.storedSourceBytes)} / ${AdvancedStudioMapper.formatBytesCompact(s.storageQuotaBytes)}",
                style = YuzinTheme.typography.technical,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            YuzinMetricTile(
                label = "Documents",
                value = "${s.totalDocuments}",
                subtitle = "${s.approvedDocuments} approved",
                modifier = Modifier.weight(1f)
            )
            YuzinMetricTile(
                label = "Published Chunks",
                value = "${s.publishedChunks}",
                subtitle = "${s.totalChunks} total",
                modifier = Modifier.weight(1f)
            )
            YuzinMetricTile(
                label = "Duplicates",
                value = "${s.duplicateDocumentsCount}",
                subtitle = "${s.pendingDocuments} pending",
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)) {
            Button(
                onClick = onOpenImport,
                enabled = canWrite,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("knowledge_import_btn")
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
                    .testTag("knowledge_export_btn")
            ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Export JSONL", style = MaterialTheme.typography.labelLarge)
            }
        }
    }

    OutlinedTextField(
        value = state.searchQuery,
        onValueChange = onSearchChange,
        label = { Text("Search approved knowledge (English / Hindi / Hinglish)") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("knowledge_search_input")
    )

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.testTag("knowledge_collections_bar")
    ) {
        if (canWrite) {
            item {
                OutlinedButton(
                    onClick = onOpenManageCollections,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("knowledge_manage_collections_btn")
                ) {
                    Text("Collections (${state.collections.size})", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
        item {
            FilterChip(
                selected = state.selectedCollectionFilter == "All",
                onClick = { onSelectCollection("All") },
                label = { Text("All (${s.totalDocuments})", style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("knowledge_collection_chip_all")
            )
        }
        items(state.collections) { col ->
            FilterChip(
                selected = state.selectedCollectionFilter == col.collectionId,
                onClick = { onSelectCollection(col.collectionId) },
                label = { Text("${col.name} (${col.documentCount})", style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("knowledge_collection_chip_${col.collectionId}")
            )
        }
    }

    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val domains = listOf("All") + KnowledgeProcessingPipeline.STUDIO_DOMAINS
        items(domains) { dom ->
            FilterChip(
                selected = state.selectedDomainFilter == dom,
                onClick = { onSelectDomain(dom) },
                label = { Text(dom, style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("knowledge_domain_chip_${dom.lowercase(Locale.ROOT).replace(" ", "_").replace("&", "and")}")
            )
        }
    }

    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val langs = listOf("All", "English", "Hindi", "Hinglish")
        items(langs) { lang ->
            FilterChip(
                selected = state.selectedLanguageFilter == lang,
                onClick = { onSelectLanguage(lang) },
                label = { Text(lang, style = MaterialTheme.typography.labelMedium) },
                modifier = Modifier.heightIn(min = 48.dp)
            )
        }
    }

    if (state.searchQuery.isNotBlank()) {
        Surface(
            shape = YuzinComponentShapes.Card,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("knowledge_search_results")
        ) {
            Column(
                modifier = Modifier.padding(YuzinTheme.spacing.sm),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
            ) {
                Text(
                    text = "Search Matches (${state.searchResults.size})",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                if (state.searchResults.isEmpty()) {
                    Text(
                        text = "No approved indexed chunks matched '${state.searchQuery}'. Only approved documents are searchable.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    state.searchResults.take(8).forEach { hit ->
                        Surface(
                            shape = YuzinComponentShapes.Chip,
                            color = MaterialTheme.colorScheme.surface,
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
                                    text = "Score ${"%.2f".format(Locale.US, hit.score)} • Lang=${hit.chunk.language} • Matched=${hit.matchedTerms.joinToString()}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = YuzinTheme.typography.technical
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val filteredDocs = state.documents.filter { doc ->
        (state.selectedCollectionFilter == "All" || doc.datasetId.equals(state.selectedCollectionFilter, ignoreCase = true)) &&
            (state.selectedDomainFilter == "All" || doc.domainTitle.equals(state.selectedDomainFilter, ignoreCase = true)) &&
            (state.selectedLanguageFilter == "All" || doc.language.equals(state.selectedLanguageFilter, ignoreCase = true))
    }

    if (filteredDocs.isEmpty()) {
        EmptyLabStateCard(
            title = "No Documents in View",
            subtitle = if (canWrite) {
                "Tap 'Import Docs' to ingest PDF, DOCX, HTML, TXT, Markdown, CSV, JSON, or JSONL files."
            } else {
                "Sign in with Google to import documents. Only approved documents become searchable by Yuzin."
            },
            tag = "knowledge_empty_card"
        )
    } else {
        filteredDocs.forEach { doc ->
            KnowledgeDocumentCard(
                doc = doc,
                chunks = state.chunksByDocId[doc.docId].orEmpty(),
                canWrite = canWrite,
                onApprove = { onApproveDoc(doc.docId) },
                onReject = { onRejectDoc(doc.docId) },
                onReprocess = { onReprocessDoc(doc.docId) },
                onDelete = { onDeleteDoc(doc.docId) },
                collections = state.collections,
                onMoveToCollection = onMoveDocToCollection?.let { moveFn ->
                    { targetCol -> moveFn(doc.docId, targetCol) }
                }
            )
        }
    }
}

@Composable
fun KnowledgeIngestionAndFeedsSection(
    state: KnowledgeStudioUiState,
    onOpenImport: () -> Unit,
    onCancelJob: (String) -> Unit,
    onRetryJob: (String) -> Unit,
    onOpenRegisterLiveSource: () -> Unit,
    onProbeLiveSource: (String) -> Unit,
    onTogglePauseLiveSource: (String) -> Unit,
    onDeleteLiveSource: (String) -> Unit
) {
    val canWrite = state.role != TrainingRole.GUEST_READ_ONLY
    val semantic = YuzinTheme.colors

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "Processing Queue & Import History (${state.jobs.size})",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Button(
            onClick = onOpenImport,
            enabled = canWrite,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("knowledge_queue_import_btn")
        ) {
            Text("Import", style = MaterialTheme.typography.labelLarge)
        }
    }

    if (state.jobs.isEmpty()) {
        EmptyLabStateCard(
            title = "No Ingestion Jobs Yet",
            subtitle = "Imported PDF, DOCX, TXT, Markdown, CSV, JSON, and JSONL jobs appear here across all 12 processing stages.",
            tag = "knowledge_jobs_empty_card"
        )
    } else {
        state.jobs.forEach { job ->
            val jobColor = when (job.status) {
                PipelineJobStatus.COMPLETED -> semantic.success
                PipelineJobStatus.RUNNING, PipelineJobStatus.QUEUED -> MaterialTheme.colorScheme.primary
                PipelineJobStatus.CANCELLED -> semantic.warning
                PipelineJobStatus.FAILED -> semantic.error
            }
            YuzinSurfaceCard(
                modifier = Modifier.testTag("knowledge_job_card_${job.jobId}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = job.fileName,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "${job.fileFormat.name} • ${AdvancedStudioMapper.formatBytesCompact(job.fileSizeBytes)} • Stage ${job.currentStage.order}/12: ${job.currentStage.label}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    YuzinBadge(
                        label = job.status.label,
                        containerColor = jobColor.copy(alpha = 0.14f),
                        contentColor = jobColor
                    )
                }
                LinearProgressIndicator(
                    progress = { (job.progressPercent.coerceIn(0, 100) / 100f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = jobColor
                )
                job.errorMessage?.let { err ->
                    Text(err, color = semantic.error, style = MaterialTheme.typography.bodySmall)
                }
                if (canWrite) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!job.status.isTerminal) {
                            OutlinedButton(
                                onClick = { onCancelJob(job.jobId) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("knowledge_cancel_job_btn_${job.jobId}")
                            ) {
                                Text("Cancel", style = MaterialTheme.typography.labelMedium)
                            }
                        } else if (job.status == PipelineJobStatus.FAILED || job.status == PipelineJobStatus.CANCELLED) {
                            OutlinedButton(
                                onClick = { onRetryJob(job.jobId) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("knowledge_retry_job_btn_${job.jobId}")
                            ) {
                                Text("Retry (${job.retryCount})", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 4.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(
                text = "Live Information Sources (${state.liveSources.size})",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Provider adapter scaffolds only; remains NOT_CONNECTED until cloud connectors are configured.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }
        Button(
            onClick = onOpenRegisterLiveSource,
            enabled = canWrite,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("knowledge_register_live_btn")
        ) {
            Text("Add Source", style = MaterialTheme.typography.labelLarge)
        }
    }

    if (state.liveSources.isEmpty()) {
        EmptyLabStateCard(
            title = "No Live Feed Scaffolds Registered",
            subtitle = "Register News, Cricket/Sports, Research, or Open Data API metadata with rate limits and freshness SLAs.",
            tag = "knowledge_live_empty_card"
        )
    } else {
        state.liveSources.forEach { src ->
            val srcColor = when (src.status) {
                LiveFeedStatus.NOT_CONNECTED, LiveFeedStatus.PAUSED -> semantic.warning
                LiveFeedStatus.RATE_LIMITED, LiveFeedStatus.ERROR -> semantic.error
            }
            YuzinSurfaceCard(
                modifier = Modifier.testTag("knowledge_live_card_${src.sourceId}")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = src.name,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "${src.category.displayName} • ${src.endpointBaseUrl}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    YuzinBadge(
                        label = src.status.label,
                        containerColor = srcColor.copy(alpha = 0.14f),
                        contentColor = srcColor
                    )
                }
                Text(
                    text = "Refresh ${src.refreshIntervalMinutes}m • Limit ${src.rateLimitPerHour}/hr • Freshness SLA ${src.freshnessSlaMinutes}m • ${src.licenseAndTerms}",
                    color = semantic.textMuted,
                    style = YuzinTheme.typography.technical
                )
                Text(
                    text = src.statusNote,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
                if (canWrite) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { onProbeLiveSource(src.sourceId) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("knowledge_probe_live_btn_${src.sourceId}")
                        ) {
                            Text("Check Sync", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = { onTogglePauseLiveSource(src.sourceId) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(
                                text = if (src.status == LiveFeedStatus.PAUSED) "Resume" else "Pause",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                        IconButton(
                            onClick = { onDeleteLiveSource(src.sourceId) },
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Delete,
                                contentDescription = "Delete Live Source",
                                tint = semantic.error
                            )
                        }
                    }
                }
            }
        }
    }
}
