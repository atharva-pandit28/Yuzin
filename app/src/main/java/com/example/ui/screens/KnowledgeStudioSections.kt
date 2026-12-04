package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import com.example.domain.knowledge.studio.KnowledgeApprovalStatus
import com.example.domain.knowledge.studio.KnowledgeChunkRecord
import com.example.domain.knowledge.studio.KnowledgeDocumentRecord
import com.example.domain.knowledge.studio.KnowledgeProcessingPipeline
import com.example.domain.knowledge.studio.KnowledgeStudioUiState
import com.example.domain.knowledge.studio.LiveFeedStatus
import com.example.domain.knowledge.studio.PipelineJobStatus
import com.example.domain.knowledge.studio.QualitySeverity
import com.example.domain.training.TrainingRole
import com.example.ui.theme.*
import java.text.SimpleDateFormat
import java.util.Date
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
    onDeleteDoc: (String) -> Unit
) {
    val colors = LocalYuzinColors.current
    val canWrite = state.role != TrainingRole.GUEST_READ_ONLY
    val s = state.stats

    // Stats card
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("knowledge_stats_card")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Knowledge Library Metrics", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                Text(
                    "${formatBytes(s.storedSourceBytes)} / ${formatBytes(s.storageQuotaBytes)}",
                    color = colors.textSecondary,
                    fontSize = 11.sp
                )
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Documents", "${s.totalDocuments}", "${s.approvedDocuments} approved", Modifier.weight(1f))
                MetricTile("Published Chunks", "${s.publishedChunks}", "${s.totalChunks} total", Modifier.weight(1f))
                MetricTile("Duplicates", "${s.duplicateDocumentsCount}", "${s.pendingDocuments} pending", Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onOpenImport,
                    enabled = canWrite,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("knowledge_import_btn")
                ) {
                    Icon(Icons.Default.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import Docs", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = onOpenExport,
                    enabled = canWrite,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("knowledge_export_btn")
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export JSONL", fontSize = 12.sp)
                }
            }
        }
    }

    // Search & Filters
    OutlinedTextField(
        value = state.searchQuery,
        onValueChange = onSearchChange,
        label = { Text("Search approved knowledge (English / Hindi / Hinglish)") },
        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
        singleLine = true,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("knowledge_search_input")
    )

    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        val domains = listOf("All") + KnowledgeProcessingPipeline.STUDIO_DOMAINS
        items(domains) { dom ->
            FilterChip(
                selected = state.selectedDomainFilter == dom,
                onClick = { onSelectDomain(dom) },
                label = { Text(dom, fontSize = 11.sp) },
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
                label = { Text(lang, fontSize = 11.sp) }
            )
        }
    }

    // Live Search Results
    if (state.searchQuery.isNotBlank()) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.surfaceVariant,
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("knowledge_search_results")
        ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Search Matches (${state.searchResults.size})",
                    color = colors.primary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                if (state.searchResults.isEmpty()) {
                    Text(
                        "No approved indexed chunks matched '${state.searchQuery}'. Only approved documents are searchable.",
                        color = colors.textSecondary,
                        fontSize = 12.sp
                    )
                } else {
                    state.searchResults.take(8).forEach { hit ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colors.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(hit.sourceAttribution, color = colors.primary, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                                Text(hit.chunk.content, color = colors.textPrimary, fontSize = 12.sp)
                                Text(
                                    "Score ${"%.2f".format(Locale.US, hit.score)} • Lang=${hit.chunk.language} • Matched=${hit.matchedTerms.joinToString()}",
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

    // Document List filtered by domain & language
    val filteredDocs = state.documents.filter { doc ->
        (state.selectedDomainFilter == "All" || doc.domainTitle.equals(state.selectedDomainFilter, ignoreCase = true)) &&
            (state.selectedLanguageFilter == "All" || doc.language.equals(state.selectedLanguageFilter, ignoreCase = true))
    }

    if (filteredDocs.isEmpty()) {
        EmptyLabStateCard(
            title = "No Documents in View",
            subtitle = if (canWrite) "Tap 'Import Docs' to ingest PDF, DOCX, TXT, Markdown, CSV, JSON, or JSONL files."
            else "Sign in with Google to import documents. Only approved documents become searchable by Yuzin.",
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
                onDelete = { onDeleteDoc(doc.docId) }
            )
        }
    }
}

@Composable
private fun KnowledgeDocumentCard(
    doc: KnowledgeDocumentRecord,
    chunks: List<KnowledgeChunkRecord>,
    canWrite: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onReprocess: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = LocalYuzinColors.current
    var expanded by remember { mutableStateOf(false) }
    val hasBlocking = doc.validationIssues.any { it.severity == QualitySeverity.BLOCKING }
    val semantic = YuzinTheme.colors
    val statusColor = when (doc.approvalStatus) {
        KnowledgeApprovalStatus.APPROVED -> semantic.success
        KnowledgeApprovalStatus.PENDING_APPROVAL -> semantic.warning
        KnowledgeApprovalStatus.REJECTED -> semantic.error
        KnowledgeApprovalStatus.ARCHIVED -> semantic.textMuted
    }
    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("knowledge_doc_card_${doc.docId}")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(doc.title, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        "${doc.domainTitle} • ${doc.topic} • ${doc.language}",
                        color = colors.textSecondary,
                        fontSize = 11.sp
                    )
                }
                StatusChip(doc.approvalStatus.label, statusColor)
            }

            Text(
                "Source: ${doc.source} • Author: ${doc.authorOrPublisher ?: "Unspecified"} • Date: ${doc.publicationDate ?: "Unspecified"}",
                color = colors.textSecondary,
                fontSize = 11.sp
            )
            Text(
                "Format: ${doc.fileFormat.name} (${formatBytes(doc.fileSizeBytes)}) • Chunks: ${doc.chunkCount} • Quality: ${(doc.qualityScore * 100).toInt()}% (${doc.reliabilityTier.label}) • License: ${doc.license}",
                color = colors.textMuted,
                fontSize = 10.sp
            )
            Text(
                "Dataset ${doc.datasetId} v${doc.datasetVersion} • Imported ${dateFmt.format(Date(doc.importDateMillis))} • SHA-256: ${doc.contentHashSha256.take(12)}...",
                color = colors.textMuted,
                fontSize = 10.sp
            )

            if (doc.duplicateOfDocId != null) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = YuzinTheme.colors.warningContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("knowledge_duplicate_badge_${doc.docId}")
                ) {
                    Text(
                        "Duplicate/Overlap (${(doc.duplicateSimilarity * 100).toInt()}%) with doc ${doc.duplicateOfDocId}",
                        color = YuzinTheme.colors.warning,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (doc.validationIssues.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    doc.validationIssues.forEach { issue ->
                        val c = when (issue.severity) {
                            QualitySeverity.BLOCKING -> YuzinTheme.colors.error
                            QualitySeverity.WARNING -> YuzinTheme.colors.warning
                            QualitySeverity.INFO -> colors.textSecondary
                        }
                        Text("• [${issue.severity.name}] ${issue.message}", color = c, fontSize = 11.sp)
                    }
                }
            }

            TextButton(
                onClick = { expanded = !expanded },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text(if (expanded) "Hide Chunks & Provenance" else "Inspect Chunks (${chunks.size})", fontSize = 11.sp)
            }

            if (expanded) {
                chunks.take(3).forEach { chunk ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = colors.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "#${chunk.ordinal + 1} ${chunk.sectionTitle} (${if (chunk.isPublishedToIndex) "Indexed" else "Unpublished"})",
                                color = colors.primary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp
                            )
                            Text(chunk.content, color = colors.textPrimary, fontSize = 11.sp)
                        }
                    }
                }
            }

            if (canWrite) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (doc.approvalStatus != KnowledgeApprovalStatus.APPROVED) {
                        Button(
                            onClick = onApprove,
                            enabled = !hasBlocking,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("knowledge_approve_btn_${doc.docId}")
                        ) {
                            Text("Approve", fontSize = 11.sp)
                        }
                    }
                    if (doc.approvalStatus != KnowledgeApprovalStatus.REJECTED) {
                        OutlinedButton(
                            onClick = onReject,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("knowledge_reject_btn_${doc.docId}")
                        ) {
                            Text("Reject", fontSize = 11.sp)
                        }
                    }
                    OutlinedButton(
                        onClick = onReprocess,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("knowledge_reprocess_btn_${doc.docId}")
                    ) {
                        Text("Reprocess", fontSize = 11.sp)
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("knowledge_delete_btn_${doc.docId}")
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = "Securely Delete Document", tint = YuzinTheme.colors.error)
                    }
                }
            }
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
    val colors = LocalYuzinColors.current
    val canWrite = state.role != TrainingRole.GUEST_READ_ONLY

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            "Processing Queue & Import History (${state.jobs.size})",
            color = colors.textPrimary,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp
        )
        Button(
            onClick = onOpenImport,
            enabled = canWrite,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("knowledge_queue_import_btn")
        ) {
            Text("Import", fontSize = 12.sp)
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
            val semantic = YuzinTheme.colors
            val jobColor = when (job.status) {
                PipelineJobStatus.COMPLETED -> semantic.success
                PipelineJobStatus.RUNNING, PipelineJobStatus.QUEUED -> semantic.primary
                PipelineJobStatus.CANCELLED -> semantic.warning
                PipelineJobStatus.FAILED -> semantic.error
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("knowledge_job_card_${job.jobId}")
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(job.fileName, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(
                                "${job.fileFormat.name} • ${formatBytes(job.fileSizeBytes)} • Stage ${job.currentStage.order}/12: ${job.currentStage.label}",
                                color = colors.textSecondary,
                                fontSize = 11.sp
                            )
                        }
                        StatusChip(job.status.label, jobColor)
                    }
                    LinearProgressIndicator(
                        progress = { (job.progressPercent.coerceIn(0, 100) / 100f) },
                        modifier = Modifier.fillMaxWidth(),
                        color = jobColor
                    )
                    job.errorMessage?.let { err ->
                        Text(err, color = YuzinTheme.colors.error, fontSize = 11.sp)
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
                                    Text("Cancel", fontSize = 11.sp)
                                }
                            } else if (job.status == PipelineJobStatus.FAILED || job.status == PipelineJobStatus.CANCELLED) {
                                OutlinedButton(
                                    onClick = { onRetryJob(job.jobId) },
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("knowledge_retry_job_btn_${job.jobId}")
                                ) {
                                    Text("Retry (${job.retryCount})", fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    HorizontalDivider(color = colors.outline, modifier = Modifier.padding(vertical = 4.dp))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                "Live Information Sources (${state.liveSources.size})",
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Text(
                "Provider adapter scaffolds only; remains NOT_CONNECTED until cloud connectors are configured.",
                color = colors.textSecondary,
                fontSize = 11.sp
            )
        }
        Button(
            onClick = onOpenRegisterLiveSource,
            enabled = canWrite,
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("knowledge_register_live_btn")
        ) {
            Text("Add Source", fontSize = 12.sp)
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
                LiveFeedStatus.NOT_CONNECTED, LiveFeedStatus.PAUSED -> YuzinTheme.colors.warning
                LiveFeedStatus.RATE_LIMITED, LiveFeedStatus.ERROR -> YuzinTheme.colors.error
            }
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("knowledge_live_card_${src.sourceId}")
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(src.name, color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("${src.category.displayName} • ${src.endpointBaseUrl}", color = colors.textSecondary, fontSize = 11.sp)
                        }
                        StatusChip(src.status.label, srcColor)
                    }
                    Text(
                        "Refresh ${src.refreshIntervalMinutes}m • Limit ${src.rateLimitPerHour}/hr • Freshness SLA ${src.freshnessSlaMinutes}m • ${src.licenseAndTerms}",
                        color = colors.textMuted,
                        fontSize = 10.sp
                    )
                    Text(src.statusNote, color = colors.textSecondary, fontSize = 11.sp)
                    if (canWrite) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { onProbeLiveSource(src.sourceId) },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("knowledge_probe_live_btn_${src.sourceId}")
                            ) {
                                Text("Check Sync", fontSize = 11.sp)
                            }
                            OutlinedButton(
                                onClick = { onTogglePauseLiveSource(src.sourceId) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(if (src.status == LiveFeedStatus.PAUSED) "Resume" else "Pause", fontSize = 11.sp)
                            }
                            IconButton(
                                onClick = { onDeleteLiveSource(src.sourceId) },
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(Icons.Default.Delete, contentDescription = "Delete Live Source", tint = YuzinTheme.colors.error)
                            }
                        }
                    }
                }
            }
        }
    }
}
