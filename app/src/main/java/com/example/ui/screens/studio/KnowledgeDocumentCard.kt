package com.example.ui.screens.studio

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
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
import com.example.domain.knowledge.studio.KnowledgeApprovalStatus
import com.example.domain.knowledge.studio.KnowledgeChunkRecord
import com.example.domain.knowledge.studio.KnowledgeDocumentRecord
import com.example.domain.knowledge.studio.QualitySeverity
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinBoundedDialog
import com.example.ui.components.YuzinDestructiveButton
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import com.example.domain.knowledge.studio.KnowledgeCollectionRecord

@Composable
fun KnowledgeDocumentCard(
    doc: KnowledgeDocumentRecord,
    chunks: List<KnowledgeChunkRecord>,
    canWrite: Boolean,
    onApprove: () -> Unit,
    onReject: () -> Unit,
    onReprocess: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    collections: List<KnowledgeCollectionRecord> = emptyList(),
    onMoveToCollection: ((String) -> Unit)? = null
) {
    val semantic = YuzinTheme.colors
    var expanded by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showMoveCollectionDialog by remember { mutableStateOf(false) }
    val collectionLabel = collections.firstOrNull { it.collectionId == doc.datasetId }?.name ?: doc.datasetId
    val hasBlocking = doc.validationIssues.any { it.severity == QualitySeverity.BLOCKING }
    val statusColor = when (doc.approvalStatus) {
        KnowledgeApprovalStatus.APPROVED -> semantic.success
        KnowledgeApprovalStatus.PENDING_APPROVAL -> semantic.warning
        KnowledgeApprovalStatus.REJECTED -> semantic.error
        KnowledgeApprovalStatus.ARCHIVED -> semantic.textMuted
    }
    val dateFmt = remember { SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US) }

    YuzinSurfaceCard(
        modifier = modifier.testTag("knowledge_doc_card_${doc.docId}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "${doc.domainTitle} • ${doc.topic} • ${doc.language}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            YuzinBadge(
                label = doc.approvalStatus.label,
                containerColor = statusColor.copy(alpha = 0.14f),
                contentColor = statusColor
            )
        }

        Text(
            text = "Source: ${doc.source} • Author: ${doc.authorOrPublisher ?: "Unspecified"} • Date: ${doc.publicationDate ?: "Unspecified"}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Format: ${doc.fileFormat.name} (${AdvancedStudioMapper.formatBytesCompact(doc.fileSizeBytes)}) • Chunks: ${doc.chunkCount} • Quality: ${(doc.qualityScore * 100).toInt()}% (${doc.reliabilityTier.label}) • License: ${doc.license}",
            style = YuzinTheme.typography.technical,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "Collection: $collectionLabel v${doc.datasetVersion} • Imported ${dateFmt.format(Date(doc.importDateMillis))} • SHA-256: ${doc.contentHashSha256.take(12)}...",
            style = YuzinTheme.typography.technical,
            color = semantic.textMuted
        )

        if (doc.duplicateOfDocId != null) {
            Surface(
                shape = YuzinComponentShapes.Chip,
                color = semantic.warningContainer,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("knowledge_duplicate_badge_${doc.docId}")
            ) {
                Text(
                    text = "Duplicate/Overlap (${(doc.duplicateSimilarity * 100).toInt()}%) with doc ${doc.duplicateOfDocId}",
                    color = semantic.onWarningContainer,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        if (doc.validationIssues.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                doc.validationIssues.forEach { issue ->
                    val issueColor = when (issue.severity) {
                        QualitySeverity.BLOCKING -> semantic.error
                        QualitySeverity.WARNING -> semantic.warning
                        QualitySeverity.INFO -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Text(
                        text = "• [${issue.severity.name}] ${issue.message}",
                        color = issueColor,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        TextButton(
            onClick = { expanded = !expanded },
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Text(
                text = if (expanded) "Hide Chunks & Provenance" else "Inspect Chunks (${chunks.size})",
                style = MaterialTheme.typography.labelLarge
            )
        }

        if (expanded) {
            chunks.take(3).forEach { chunk ->
                Surface(
                    shape = YuzinComponentShapes.Chip,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(YuzinTheme.spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "#${chunk.ordinal + 1} ${chunk.sectionTitle} (${if (chunk.isPublishedToIndex) "Indexed" else "Unpublished"})",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = chunk.content,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        }

        if (canWrite) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (doc.approvalStatus != KnowledgeApprovalStatus.APPROVED) {
                    Button(
                        onClick = onApprove,
                        enabled = !hasBlocking,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("knowledge_approve_btn_${doc.docId}")
                    ) {
                        Text("Approve", style = MaterialTheme.typography.labelMedium)
                    }
                }
                if (doc.approvalStatus != KnowledgeApprovalStatus.REJECTED) {
                    OutlinedButton(
                        onClick = onReject,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("knowledge_reject_btn_${doc.docId}")
                    ) {
                        Text("Reject", style = MaterialTheme.typography.labelMedium)
                    }
                }
                OutlinedButton(
                    onClick = onReprocess,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("knowledge_reprocess_btn_${doc.docId}")
                ) {
                    Text("Reprocess", style = MaterialTheme.typography.labelMedium)
                }
                if (onMoveToCollection != null && collections.size > 1) {
                    OutlinedButton(
                        onClick = { showMoveCollectionDialog = true },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("knowledge_move_col_btn_${doc.docId}")
                    ) {
                        Text("Move", style = MaterialTheme.typography.labelMedium)
                    }
                }
                IconButton(
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("knowledge_delete_btn_${doc.docId}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Securely Delete Document",
                        tint = semantic.error
                    )
                }
            }
        }
    }

    if (showMoveCollectionDialog && onMoveToCollection != null) {
        YuzinBoundedDialog(
            onDismissRequest = { showMoveCollectionDialog = false },
            title = "Move to Collection",
            subtitle = "Choose target collection for \"${doc.title}\".",
            confirmButton = {
                TextButton(
                    onClick = { showMoveCollectionDialog = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Close")
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                collections.forEach { col ->
                    OutlinedButton(
                        onClick = {
                            onMoveToCollection(col.collectionId)
                            showMoveCollectionDialog = false
                        },
                        enabled = col.collectionId != doc.datasetId,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = if (col.collectionId == doc.datasetId) "${col.name} (Current)" else col.name,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }

    if (showDeleteConfirm) {
        YuzinBoundedDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = "Delete Knowledge Document?",
            subtitle = "This removes \"${doc.title}\", its ${doc.chunkCount} chunks, and its ingestion record from your local Knowledge Library.",
            confirmButton = {
                YuzinDestructiveButton(
                    onClick = {
                        showDeleteConfirm = false
                        onDelete()
                    },
                    modifier = Modifier.testTag("knowledge_confirm_delete_btn_${doc.docId}")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirm = false },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Cancel")
                }
            }
        ) {
            Text(
                text = "Deletion is owner-scoped and immediately updates Hybrid RAG retrieval results.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
