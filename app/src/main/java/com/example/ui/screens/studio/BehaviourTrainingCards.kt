package com.example.ui.screens.studio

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
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.training.behaviour.BehaviourCategory
import com.example.domain.training.behaviour.BehaviourExampleRecord
import com.example.domain.training.behaviour.BehaviourReviewStatus
import com.example.domain.training.behaviour.BehaviourTrainingUiState
import com.example.domain.training.behaviour.FeedbackRating
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinMetricTile
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.screens.BehaviourSubSection
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme

@Composable
fun BehaviourOverviewCard(
    state: BehaviourTrainingUiState,
    onNavigateSub: (BehaviourSubSection) -> Unit
) {
    val health = state.healthReport
    YuzinSurfaceCard {
        Text(
            text = "Conversation & Behaviour Training Overview",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = "Readiness: ${health.readinessStatus.label} • Training Runner: ${health.fineTuningExecutionStatus.label} (Phase 29)",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.testTag("behaviour_readiness_status")
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            YuzinMetricTile("Feedback", health.totalFeedbackCount.toString(), Modifier.weight(1f))
            YuzinMetricTile("Approved", health.approvedCount.toString(), Modifier.weight(1f))
            YuzinMetricTile("Pending", health.pendingReviewCount.toString(), Modifier.weight(1f))
            YuzinMetricTile("Export Ready", health.exportEligibleCount.toString(), Modifier.weight(1f))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = { onNavigateSub(BehaviourSubSection.EXAMPLES) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Text("Curate Examples", style = MaterialTheme.typography.labelLarge)
            }
            OutlinedButton(
                onClick = { onNavigateSub(BehaviourSubSection.EXPORT) },
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
            ) {
                Text("Export JSONL", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
fun BehaviourFeedbackCard(
    state: BehaviourTrainingUiState,
    onPromoteFeedback: (String, Boolean, BehaviourCategory?) -> Unit,
    onDeleteFeedback: (String) -> Unit
) {
    val semantic = YuzinTheme.colors
    val canPromote = !state.isGuestMode && state.consentSettings.allowPrivateConversationTrainingOptIn

    YuzinSurfaceCard {
        Text(
            text = "Collected Conversation Feedback (${state.feedbackList.size})",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = "Feedback is collected independently and NEVER enters training datasets unless explicitly opted in and approved.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        if (state.feedbackList.isEmpty()) {
            Text(
                text = "No conversation feedback recorded yet. Use thumbs-up / thumbs-down on any assistant reply in Chat.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        } else {
            state.feedbackList.forEach { fb ->
                val badgeColor = if (fb.rating == FeedbackRating.POSITIVE) semantic.success else semantic.error
                Surface(
                    shape = YuzinComponentShapes.Chip,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("feedback_card_${fb.feedbackId}")
                ) {
                    Column(
                        modifier = Modifier.padding(YuzinTheme.spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            YuzinBadge(
                                label = fb.rating.label,
                                containerColor = badgeColor.copy(alpha = 0.14f),
                                contentColor = badgeColor
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "${fb.language} • ${fb.taskCategory}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onDeleteFeedback(fb.feedbackId) },
                                modifier = Modifier
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("delete_feedback_${fb.feedbackId}")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Delete feedback",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            text = "Prompt: ${fb.userPromptRedacted.take(120)}",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (fb.reasons.isNotEmpty()) {
                            Text(
                                text = "Tags: ${fb.reasons.joinToString { it.label }}",
                                color = semantic.warning,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (fb.userCorrectionRedacted.isNotBlank()) {
                            Text(
                                text = "Preferred Correction: ${fb.userCorrectionRedacted.take(140)}",
                                color = semantic.success,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (fb.promotedExampleId != null) {
                            Text(
                                text = "Promoted to Example (${fb.promotedExampleId})",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                        } else {
                            OutlinedButton(
                                onClick = { onPromoteFeedback(fb.feedbackId, true, null) },
                                enabled = canPromote,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("promote_feedback_${fb.feedbackId}")
                            ) {
                                Text(
                                    text = if (canPromote) "Promote (Explicit Opt-In)" else "Enable Private Opt-In to Promote",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun BehaviourExamplesCard(
    state: BehaviourTrainingUiState,
    onSearchChange: (String) -> Unit,
    onSelectCategory: (BehaviourCategory?) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onSelectReviewStatus: (BehaviourReviewStatus?) -> Unit,
    onOpenCreate: () -> Unit,
    onOpenEdit: (BehaviourExampleRecord) -> Unit,
    onApprove: (String) -> Unit,
    onReject: (String, String) -> Unit,
    onDelete: (String) -> Unit
) {
    val semantic = YuzinTheme.colors
    val filtered = remember(
        state.examples,
        state.searchQuery,
        state.selectedCategoryFilter,
        state.selectedLanguageFilter,
        state.selectedReviewFilter
    ) {
        state.examples.filter { ex ->
            val q = state.searchQuery.trim()
            val matchQuery = q.isBlank() ||
                ex.userInstruction.contains(q, ignoreCase = true) ||
                ex.preferredCorrectedResponse.contains(q, ignoreCase = true) ||
                ex.behaviourCategory.label.contains(q, ignoreCase = true)
            val matchCat = state.selectedCategoryFilter == null || ex.behaviourCategory == state.selectedCategoryFilter
            val matchLang = state.selectedLanguageFilter == "All" || ex.language.equals(state.selectedLanguageFilter, ignoreCase = true)
            val matchStatus = state.selectedReviewFilter == null || ex.reviewStatus == state.selectedReviewFilter
            matchQuery && matchCat && matchLang && matchStatus
        }
    }

    YuzinSurfaceCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Behaviour Examples (${filtered.size}/${state.examples.size})",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = onOpenCreate,
                enabled = !state.isGuestMode,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("create_behaviour_example_btn")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("New Example", style = MaterialTheme.typography.labelLarge)
            }
        }

        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onSearchChange,
            label = { Text("Search examples") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("behaviour_search_input")
        )

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            listOf("All", "English", "Hindi", "Hinglish").forEach { lang ->
                FilterChip(
                    selected = state.selectedLanguageFilter == lang,
                    onClick = { onSelectLanguage(lang) },
                    label = { Text(lang, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
            FilterChip(
                selected = state.selectedReviewFilter == null,
                onClick = { onSelectReviewStatus(null) },
                label = { Text("Any Status", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.heightIn(min = 48.dp)
            )
            BehaviourReviewStatus.entries.forEach { status ->
                FilterChip(
                    selected = state.selectedReviewFilter == status,
                    onClick = { onSelectReviewStatus(status) },
                    label = { Text(status.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            FilterChip(
                selected = state.selectedCategoryFilter == null,
                onClick = { onSelectCategory(null) },
                label = { Text("All Categories", style = MaterialTheme.typography.labelSmall) },
                modifier = Modifier.heightIn(min = 48.dp)
            )
            BehaviourCategory.entries.forEach { cat ->
                FilterChip(
                    selected = state.selectedCategoryFilter == cat,
                    onClick = { onSelectCategory(cat) },
                    label = { Text(cat.label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        if (filtered.isEmpty()) {
            Text(
                text = "No behaviour examples match the active filters.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        } else {
            filtered.forEach { ex ->
                val statusColor = when (ex.reviewStatus) {
                    BehaviourReviewStatus.APPROVED -> semantic.success
                    BehaviourReviewStatus.REJECTED -> semantic.error
                    BehaviourReviewStatus.PENDING_REVIEW -> semantic.warning
                }
                Surface(
                    shape = YuzinComponentShapes.Chip,
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("behaviour_example_card_${ex.exampleId}")
                ) {
                    Column(
                        modifier = Modifier.padding(YuzinTheme.spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = "${ex.behaviourCategory.label} • ${ex.language}",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            YuzinBadge(
                                label = ex.reviewStatus.label,
                                containerColor = statusColor.copy(alpha = 0.14f),
                                contentColor = statusColor
                            )
                        }
                        Text(
                            text = "User: ${ex.userInstruction}",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "Preferred: ${ex.preferredCorrectedResponse.ifBlank { ex.assistantResponse }}",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        if (ex.duplicateOfExampleId != null) {
                            Text(
                                text = "Near-duplicate warning (${(ex.duplicateSimilarity * 100).toInt()}% vs ${ex.duplicateOfExampleId})",
                                color = semantic.warning,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (ex.piiRedacted) {
                            Text(
                                text = "PII redacted before storage",
                                color = semantic.success,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { onApprove(ex.exampleId) },
                                enabled = !state.isGuestMode && ex.reviewStatus != BehaviourReviewStatus.APPROVED,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("approve_example_${ex.exampleId}")
                            ) {
                                Text("Approve", style = MaterialTheme.typography.labelMedium)
                            }
                            OutlinedButton(
                                onClick = { onReject(ex.exampleId, "Rejected in review") },
                                enabled = !state.isGuestMode && ex.reviewStatus != BehaviourReviewStatus.REJECTED,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("reject_example_${ex.exampleId}")
                            ) {
                                Text("Reject", style = MaterialTheme.typography.labelMedium)
                            }
                            IconButton(
                                onClick = { onOpenEdit(ex) },
                                enabled = !state.isGuestMode,
                                modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(Icons.Rounded.Edit, contentDescription = "Edit example")
                            }
                            IconButton(
                                onClick = { onDelete(ex.exampleId) },
                                enabled = !state.isGuestMode,
                                modifier = Modifier
                                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("delete_example_${ex.exampleId}")
                            ) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Delete example")
                            }
                        }
                    }
                }
            }
        }
    }
}
