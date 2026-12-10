package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.data.model.MemoryCertainty
import com.example.data.model.MemoryItem
import com.example.data.model.MemoryLayer
import com.example.domain.memory.MemoryCandidateSuggestion
import com.example.domain.memory.MemoryConflictItem
import com.example.domain.memory.MemoryIntelligenceSettings
import com.example.domain.memory.MemoryLifecycleMetadata
import com.example.domain.memory.MemoryRetentionPolicy
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinBoundedDialog
import com.example.ui.components.YuzinDestructiveButton
import com.example.ui.components.YuzinOutlinedButton
import com.example.ui.components.YuzinPrimaryButton
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun PendingCandidateReviewCard(
    candidate: MemoryCandidateSuggestion,
    onApprove: (editedContent: String?) -> Unit,
    onReject: () -> Unit
) {
    var editing by remember(candidate.candidateId) { mutableStateOf(false) }
    var draftContent by remember(candidate.candidateId) { mutableStateOf(candidate.content) }

    YuzinSurfaceCard(
        borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
        modifier = Modifier.testTag("pending_candidate_card_${candidate.candidateId}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            YuzinBadge(
                label = "PENDING APPROVAL",
                icon = Icons.Rounded.AutoAwesome,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
            YuzinBadge(label = candidate.layer)
            YuzinBadge(label = candidate.certainty)
        }

        if (editing) {
            OutlinedTextField(
                value = draftContent,
                onValueChange = { draftContent = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("edit_candidate_input_${candidate.candidateId}"),
                shape = YuzinComponentShapes.Card,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                )
            )
        } else {
            Text(
                text = candidate.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        if (candidate.rationale.isNotBlank()) {
            Text(
                text = candidate.rationale,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            YuzinPrimaryButton(
                onClick = { onApprove(if (editing) draftContent else null) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("approve_candidate_btn_${candidate.candidateId}")
            ) {
                Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(if (editing) "Save & Approve" else "Approve")
            }
            YuzinOutlinedButton(
                onClick = { editing = !editing },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("edit_candidate_btn_${candidate.candidateId}")
            ) {
                Icon(Icons.Rounded.Edit, contentDescription = "Edit suggestion", modifier = Modifier.size(16.dp))
            }
            YuzinOutlinedButton(
                onClick = onReject,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("reject_candidate_btn_${candidate.candidateId}")
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Reject suggestion", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
fun MemoryConflictReviewCard(
    conflict: MemoryConflictItem,
    onKeepExisting: () -> Unit,
    onUseNew: () -> Unit
) {
    val semantic = YuzinTheme.colors
    YuzinSurfaceCard(
        borderColor = semantic.warning.copy(alpha = 0.6f),
        modifier = Modifier.testTag("memory_conflict_card_${conflict.conflictId}")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            YuzinBadge(
                label = "CONFLICT REVIEW",
                icon = Icons.Rounded.WarningAmber,
                containerColor = semantic.warning.copy(alpha = 0.16f),
                contentColor = semantic.warning
            )
            YuzinBadge(label = conflict.topicKey.ifBlank { "topic" })
        }

        Text(
            text = "Existing: ${conflict.existingContent}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = "New observation: ${conflict.newContent}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            YuzinOutlinedButton(
                onClick = onKeepExisting,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("conflict_keep_existing_${conflict.conflictId}")
            ) {
                Text("Keep Existing")
            }
            YuzinPrimaryButton(
                onClick = onUseNew,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("conflict_use_new_${conflict.conflictId}")
            ) {
                Text("Replace With New")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoryDetailInspectionDialog(
    memory: MemoryItem,
    metadata: MemoryLifecycleMetadata?,
    onDismiss: () -> Unit,
    onTogglePin: () -> Unit,
    onChangeRetention: (MemoryRetentionPolicy) -> Unit,
    onMarkOutdated: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val fmt = remember { SimpleDateFormat("MMM d, yyyy HH:mm", Locale.getDefault()) }
    val createdStr = remember(memory.timestamp) { fmt.format(Date(memory.timestamp)) }
    val updatedStr = remember(memory.updatedAt, metadata?.updatedAtMs) {
        val ts = metadata?.updatedAtMs ?: memory.updatedAt
        if (ts > 0L) fmt.format(Date(ts)) else createdStr
    }
    val expiresStr = remember(metadata?.expiresAtMs) {
        metadata?.expiresAtMs?.let { fmt.format(Date(it)) } ?: "Persistent (no auto-expiry)"
    }

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Memory Details",
        subtitle = "${memory.memoryLayer.displayName} • ${memory.category}",
        modifier = Modifier.testTag("memory_detail_dialog"),
        confirmButton = {
            YuzinPrimaryButton(
                onClick = {
                    onDismiss()
                    onEdit()
                },
                modifier = Modifier.testTag("memory_detail_edit_btn")
            ) {
                Text("Edit")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Close")
            }
        }
    ) {
        YuzinSurfaceCard(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            contentPadding = YuzinTheme.spacing.sm
        ) {
            Text(
                text = memory.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            DetailMetaRow("Lifecycle", metadata?.lifecycleState?.label ?: "Active")
            DetailMetaRow("Certainty", memory.confidence)
            DetailMetaRow("Sensitivity", metadata?.sensitivity?.label ?: "Standard")
            DetailMetaRow("Created", createdStr)
            DetailMetaRow("Updated", updatedStr)
            DetailMetaRow("Expires", expiresStr)
            DetailMetaRow("Source", memory.sourceContext.ifBlank { "Conversation context" })
            if (!metadata?.supersedesCloudId.isNullOrBlank()) {
                DetailMetaRow("Supersedes", "Prior version replaced cleanly")
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Text(
            text = "Retention Policy",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MemoryRetentionPolicy.entries.forEach { pol ->
                FilterChip(
                    selected = metadata?.retentionPolicy == pol,
                    onClick = { onChangeRetention(pol) },
                    label = { Text(pol.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            YuzinOutlinedButton(
                onClick = onTogglePin,
                modifier = Modifier
                    .weight(1f)
                    .testTag("memory_detail_pin_btn")
            ) {
                Icon(Icons.Rounded.PushPin, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(if (metadata?.pinned == true) "Unpin" else "Pin")
            }
            YuzinOutlinedButton(
                onClick = onMarkOutdated,
                modifier = Modifier
                    .weight(1f)
                    .testTag("memory_detail_outdated_btn")
            ) {
                Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Outdated")
            }
        }

        val history = metadata?.versionHistory.orEmpty()
        if (history.isNotEmpty()) {
            Text(
                text = "Version History (${history.size})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            history.takeLast(3).reversed().forEach { snap ->
                Text(
                    text = "v${snap.version} [${snap.lifecycleState.label}]: ${snap.reason}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        YuzinDestructiveButton(
            onClick = {
                onDismiss()
                onDelete()
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("memory_detail_delete_btn")
        ) {
            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Delete Memory")
        }
    }
}

@Composable
private fun DetailMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MemoryIntelligenceSettingsDialog(
    settings: MemoryIntelligenceSettings,
    onDismiss: () -> Unit,
    onToggleMemoryEnabled: (Boolean) -> Unit,
    onToggleAutoSuggest: (Boolean) -> Unit,
    onToggleProcedural: (Boolean) -> Unit,
    onSelectDefaultRetention: (MemoryRetentionPolicy) -> Unit
) {
    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Memory Controls & Retention",
        subtitle = "Memories are isolated to this account and never used to train models.",
        modifier = Modifier.testTag("memory_settings_dialog"),
        confirmButton = {
            YuzinPrimaryButton(onClick = onDismiss) {
                Text("Done")
            }
        }
    ) {
        SettingsSwitchRow(
            title = "Enable Memory Intelligence",
            subtitle = "Allow Yuzin to recall approved memories in future chats.",
            checked = settings.memoryEnabled,
            tag = "dialog_memory_enabled_switch",
            onCheckedChange = onToggleMemoryEnabled
        )
        SettingsSwitchRow(
            title = "Auto-Suggest From Conversations",
            subtitle = "Stage useful preferences as pending suggestions requiring your approval.",
            checked = settings.autoSuggestEnabled,
            tag = "dialog_auto_suggest_switch",
            onCheckedChange = onToggleAutoSuggest
        )
        SettingsSwitchRow(
            title = "Procedural Workflow Rules",
            subtitle = "Remember coding conventions and formatting rules safely without overriding safety.",
            checked = settings.allowProceduralMemories,
            tag = "dialog_procedural_switch",
            onCheckedChange = onToggleProcedural
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Text(
            text = "Default Retention Duration",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MemoryRetentionPolicy.entries.forEach { policy ->
                FilterChip(
                    selected = settings.defaultRetentionPolicy == policy,
                    onClick = { onSelectDefaultRetention(policy) },
                    label = { Text(policy.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("retention_chip_${policy.name}")
                )
            }
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    tag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(tag)
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddEditMemoryDialog(
    initialLayer: String,
    initialCategory: String,
    initialContent: String,
    initialConfidence: String,
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (layer: String, category: String, content: String, confidence: String) -> Unit
) {
    var layer by remember { mutableStateOf(initialLayer) }
    var category by remember { mutableStateOf(initialCategory) }
    var content by remember { mutableStateOf(initialContent) }
    var confidence by remember { mutableStateOf(initialConfidence) }

    val layers = listOf(
        MemoryLayer.PROJECT.name to "Project",
        MemoryLayer.SEMANTIC.name to "Semantic",
        MemoryLayer.PROCEDURAL.name to "Procedural",
        MemoryLayer.EPISODIC.name to "Episodic",
        MemoryLayer.INTERACTION.name to "Interaction"
    )

    val categories = when (layer) {
        MemoryLayer.PROJECT.name -> listOf("Project", "Goal", "Architecture", "Decision", "Milestone")
        MemoryLayer.PROCEDURAL.name -> listOf("Workflow", "Rule", "Formatting", "Code Convention")
        MemoryLayer.INTERACTION.name -> listOf("Communication Style", "Language Preference", "Tone", "Brevity")
        MemoryLayer.EPISODIC.name -> listOf("Milestone", "Past Conversation", "Life Event")
        else -> listOf("Fact", "Preference", "Interest", "Habit", "Belief")
    }

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = title,
        confirmButton = {
            YuzinPrimaryButton(
                onClick = {
                    if (content.isNotBlank()) {
                        onConfirm(layer, category, content.trim(), confidence)
                    }
                },
                enabled = content.isNotBlank(),
                modifier = Modifier.testTag("save_memory_dialog_btn")
            ) {
                Text("Save Memory")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel")
            }
        }
    ) {
        Text(
            text = "Memory Layer",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            layers.forEach { (layerKey, label) ->
                FilterChip(
                    selected = layer == layerKey,
                    onClick = {
                        layer = layerKey
                        val nextCats = when (layerKey) {
                            MemoryLayer.PROJECT.name -> listOf("Project", "Goal", "Architecture", "Decision", "Milestone")
                            MemoryLayer.PROCEDURAL.name -> listOf("Workflow", "Rule", "Formatting", "Code Convention")
                            MemoryLayer.INTERACTION.name -> listOf("Communication Style", "Language Preference", "Tone", "Brevity")
                            MemoryLayer.EPISODIC.name -> listOf("Milestone", "Past Conversation", "Life Event")
                            else -> listOf("Fact", "Preference", "Interest", "Habit", "Belief")
                        }
                        if (category !in nextCats) {
                            category = nextCats.first()
                        }
                    },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
        }

        Text(
            text = "Certainty Status",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = confidence.equals("Confirmed", true),
                onClick = { confidence = MemoryCertainty.CONFIRMED.displayName },
                label = { Text("Confirmed Fact", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.minimumInteractiveComponentSize()
            )
            FilterChip(
                selected = confidence.equals("Inferred", true),
                onClick = { confidence = MemoryCertainty.INFERRED.displayName },
                label = { Text("Inferred Preference", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.minimumInteractiveComponentSize()
            )
        }

        Text(
            text = "Category",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            categories.forEach { cat ->
                FilterChip(
                    selected = category == cat,
                    onClick = { category = cat },
                    label = { Text(cat, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
        }

        OutlinedTextField(
            value = content,
            onValueChange = { content = it },
            placeholder = {
                Text(
                    text = "What should Yuzin remember? (e.g. Always keep Kotlin diffs concise)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 110.dp)
                .testTag("memory_content_input"),
            shape = YuzinComponentShapes.Card,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
            )
        )
    }
}
