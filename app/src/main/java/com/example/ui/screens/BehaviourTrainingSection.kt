package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.training.behaviour.BehaviourCategory
import com.example.domain.training.behaviour.BehaviourConsentSettings
import com.example.domain.training.behaviour.BehaviourExampleCuratorAndExporter
import com.example.domain.training.behaviour.BehaviourExampleRecord
import com.example.domain.training.behaviour.BehaviourExportFormat
import com.example.domain.training.behaviour.BehaviourReviewStatus
import com.example.domain.training.behaviour.BehaviourTargetMethod
import com.example.domain.training.behaviour.BehaviourTrainingUiState
import com.example.domain.training.behaviour.FeedbackRating
import com.example.domain.training.behaviour.UnconfiguredBehaviourTrainingProvider
import com.example.ui.theme.LocalYuzinColors
import com.example.ui.theme.YuzinTheme

enum class BehaviourSubSection(val id: String, val label: String) {
    OVERVIEW("overview", "Overview"),
    FEEDBACK("feedback", "Feedback"),
    EXAMPLES("examples", "Examples"),
    PERSONALITY("personality", "Personality"),
    MULTILINGUAL("multilingual", "Multilingual"),
    CURATION("curation", "Curation"),
    PRIVACY("privacy", "Privacy"),
    EXPORT("export", "Export")
}

@Composable
fun BehaviourTrainingSection(
    state: BehaviourTrainingUiState,
    onSearchChange: (String) -> Unit,
    onSelectCategory: (BehaviourCategory?) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onSelectReviewStatus: (BehaviourReviewStatus?) -> Unit,
    onCreateExample: (String, String, String, String, BehaviourCategory, List<String>, String) -> Unit,
    onUpdateExample: (String, String, String, BehaviourCategory, String, List<String>, String) -> Unit,
    onApproveExample: (String) -> Unit,
    onRejectExample: (String, String) -> Unit,
    onDeleteExample: (String) -> Unit,
    onPromoteFeedback: (String, Boolean, BehaviourCategory?) -> Unit,
    onDeleteFeedback: (String) -> Unit,
    onCreateDatasetVersion: (String, String, String, BehaviourTargetMethod) -> Unit,
    onDeleteDataset: (String) -> Unit,
    onUpdateConsent: (BehaviourConsentSettings) -> Unit,
    onExportDataset: (BehaviourExportFormat, String?) -> Unit,
    onSignInClick: () -> Unit = {}
) {
    val colors = LocalYuzinColors.current
    var activeSubSection by remember { mutableStateOf(BehaviourSubSection.OVERVIEW) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingExample by remember { mutableStateOf<BehaviourExampleRecord?>(null) }
    var showCreateDatasetDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("behaviour_training_section"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (state.isGuestMode) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = YuzinTheme.colors.warningContainer,
                border = BorderStroke(1.dp, YuzinTheme.colors.warning.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("behaviour_guest_banner")
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = YuzinTheme.colors.warning)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Guest Mode Excluded from Training Datasets",
                            color = colors.textPrimary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Text(
                            "Sign in with Google to curate, approve, or export behaviour examples. Private chats never auto-enter training.",
                            color = colors.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                    TextButton(
                        onClick = onSignInClick,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("behaviour_guest_signin_btn")
                    ) {
                        Text("Sign In")
                    }
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            BehaviourSubSection.entries.forEach { sec ->
                FilterChip(
                    selected = activeSubSection == sec,
                    onClick = { activeSubSection = sec },
                    label = { Text(sec.label, fontSize = 12.sp) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("behaviour_subtab_${sec.id}")
                )
            }
        }

        when (activeSubSection) {
            BehaviourSubSection.OVERVIEW -> BehaviourOverviewCard(state = state, onNavigateSub = { activeSubSection = it })
            BehaviourSubSection.FEEDBACK -> BehaviourFeedbackCard(
                state = state,
                onPromoteFeedback = onPromoteFeedback,
                onDeleteFeedback = onDeleteFeedback
            )
            BehaviourSubSection.EXAMPLES -> BehaviourExamplesCard(
                state = state,
                onSearchChange = onSearchChange,
                onSelectCategory = onSelectCategory,
                onSelectLanguage = onSelectLanguage,
                onSelectReviewStatus = onSelectReviewStatus,
                onOpenCreate = { showCreateDialog = true },
                onOpenEdit = { editingExample = it },
                onApprove = onApproveExample,
                onReject = onRejectExample,
                onDelete = onDeleteExample
            )
            BehaviourSubSection.PERSONALITY -> BehaviourPersonalityCard(state = state)
            BehaviourSubSection.MULTILINGUAL -> BehaviourMultilingualCard(state = state)
            BehaviourSubSection.CURATION -> BehaviourCurationCard(
                state = state,
                onOpenCreateDataset = { showCreateDatasetDialog = true },
                onDeleteDataset = onDeleteDataset
            )
            BehaviourSubSection.PRIVACY -> BehaviourPrivacyConsentCard(
                state = state,
                onUpdateConsent = onUpdateConsent
            )
            BehaviourSubSection.EXPORT -> BehaviourExportCard(
                state = state,
                onExportDataset = onExportDataset
            )
        }
    }

    if (showCreateDialog) {
        BehaviourExampleEditorDialog(
            existing = null,
            onDismiss = { showCreateDialog = false },
            onSave = { instr, baseline, preferred, lang, cat, chars, notes ->
                onCreateExample(instr, baseline, preferred, lang, cat, chars, notes)
                showCreateDialog = false
            }
        )
    }

    editingExample?.let { ex ->
        BehaviourExampleEditorDialog(
            existing = ex,
            onDismiss = { editingExample = null },
            onSave = { instr, _, preferred, lang, cat, chars, notes ->
                onUpdateExample(ex.exampleId, instr, preferred, cat, lang, chars, notes)
                editingExample = null
            }
        )
    }

    if (showCreateDatasetDialog) {
        CreateBehaviourDatasetDialog(
            onDismiss = { showCreateDatasetDialog = false },
            onSubmit = { name, desc, version, method ->
                onCreateDatasetVersion(name, desc, version, method)
                showCreateDatasetDialog = false
            }
        )
    }
}

@Composable
private fun BehaviourOverviewCard(
    state: BehaviourTrainingUiState,
    onNavigateSub: (BehaviourSubSection) -> Unit
) {
    val colors = LocalYuzinColors.current
    val health = state.healthReport
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(
                "Conversation & Behaviour Training Overview",
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Text(
                "Readiness: ${health.readinessStatus.label} • Training Runner: ${health.fineTuningExecutionStatus.label} (Phase 29)",
                color = colors.textSecondary,
                fontSize = 12.sp,
                modifier = Modifier.testTag("behaviour_readiness_status")
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("Feedback", health.totalFeedbackCount.toString(), Modifier.weight(1f))
                MetricTile("Approved", health.approvedCount.toString(), Modifier.weight(1f))
                MetricTile("Pending", health.pendingReviewCount.toString(), Modifier.weight(1f))
                MetricTile("Export Ready", health.exportEligibleCount.toString(), Modifier.weight(1f))
            }
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onNavigateSub(BehaviourSubSection.EXAMPLES) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text("Curate Examples", fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { onNavigateSub(BehaviourSubSection.EXPORT) },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                ) {
                    Text("Export JSONL", fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun MetricTile(label: String, value: String, modifier: Modifier = Modifier) {
    val colors = LocalYuzinColors.current
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.surfaceVariant,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 8.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, color = colors.primary, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(label, color = colors.textSecondary, fontSize = 10.sp)
        }
    }
}

@Composable
private fun BehaviourFeedbackCard(
    state: BehaviourTrainingUiState,
    onPromoteFeedback: (String, Boolean, BehaviourCategory?) -> Unit,
    onDeleteFeedback: (String) -> Unit
) {
    val colors = LocalYuzinColors.current
    val canPromote = !state.isGuestMode && state.consentSettings.allowPrivateConversationTrainingOptIn

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Collected Conversation Feedback (${state.feedbackList.size})", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(
                "Feedback is collected independently and NEVER enters training datasets unless explicitly opted in and approved.",
                color = colors.textSecondary,
                fontSize = 11.sp
            )
            if (state.feedbackList.isEmpty()) {
                Text("No conversation feedback recorded yet. Use thumbs-up / thumbs-down on any assistant reply in Chat.", color = colors.textSecondary, fontSize = 12.sp)
            } else {
                state.feedbackList.forEach { fb ->
                    val badgeColor = if (fb.rating == FeedbackRating.POSITIVE) YuzinTheme.colors.success else YuzinTheme.colors.error
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.surfaceVariant,
                        border = BorderStroke(0.5.dp, colors.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("feedback_card_${fb.feedbackId}")
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(fb.rating.label, color = badgeColor, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("${fb.language} • ${fb.taskCategory}", color = colors.textSecondary, fontSize = 11.sp, modifier = Modifier.weight(1f))
                                IconButton(
                                    onClick = { onDeleteFeedback(fb.feedbackId) },
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag("delete_feedback_${fb.feedbackId}")
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete feedback", tint = colors.textSecondary)
                                }
                            }
                            Text("Prompt: ${fb.userPromptRedacted.take(120)}", color = colors.textPrimary, fontSize = 12.sp)
                            if (fb.reasons.isNotEmpty()) {
                                Text("Tags: ${fb.reasons.joinToString { it.label }}", color = YuzinTheme.colors.warning, fontSize = 11.sp)
                            }
                            if (fb.userCorrectionRedacted.isNotBlank()) {
                                Text("Preferred Correction: ${fb.userCorrectionRedacted.take(140)}", color = YuzinTheme.colors.success, fontSize = 11.sp)
                            }
                            if (fb.promotedExampleId != null) {
                                Text("Promoted to Example (${fb.promotedExampleId})", color = colors.primary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            } else {
                                OutlinedButton(
                                    onClick = { onPromoteFeedback(fb.feedbackId, true, null) },
                                    enabled = canPromote,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("promote_feedback_${fb.feedbackId}")
                                ) {
                                    Text(
                                        if (canPromote) "Promote (Explicit Opt-In)" else "Enable Private Opt-In to Promote",
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BehaviourExamplesCard(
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
    val colors = LocalYuzinColors.current
    val filtered = remember(state.examples, state.searchQuery, state.selectedCategoryFilter, state.selectedLanguageFilter, state.selectedReviewFilter) {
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

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Behaviour Examples (${filtered.size}/${state.examples.size})", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Button(
                    onClick = onOpenCreate,
                    enabled = !state.isGuestMode,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("create_behaviour_example_btn")
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("New Example", fontSize = 12.sp)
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

            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("All", "English", "Hindi", "Hinglish").forEach { lang ->
                    FilterChip(
                        selected = state.selectedLanguageFilter == lang,
                        onClick = { onSelectLanguage(lang) },
                        label = { Text(lang, fontSize = 11.sp) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
                FilterChip(
                    selected = state.selectedReviewFilter == null,
                    onClick = { onSelectReviewStatus(null) },
                    label = { Text("Any Status", fontSize = 11.sp) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
                BehaviourReviewStatus.entries.forEach { status ->
                    FilterChip(
                        selected = state.selectedReviewFilter == status,
                        onClick = { onSelectReviewStatus(status) },
                        label = { Text(status.label, fontSize = 11.sp) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }

            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(
                    selected = state.selectedCategoryFilter == null,
                    onClick = { onSelectCategory(null) },
                    label = { Text("All Categories", fontSize = 11.sp) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
                BehaviourCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = state.selectedCategoryFilter == cat,
                        onClick = { onSelectCategory(cat) },
                        label = { Text(cat.label, fontSize = 11.sp) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }

            if (filtered.isEmpty()) {
                Text("No behaviour examples match the active filters.", color = colors.textSecondary, fontSize = 12.sp)
            } else {
                filtered.forEach { ex ->
                    val statusColor = when (ex.reviewStatus) {
                        BehaviourReviewStatus.APPROVED -> YuzinTheme.colors.success
                        BehaviourReviewStatus.REJECTED -> YuzinTheme.colors.error
                        BehaviourReviewStatus.PENDING_REVIEW -> YuzinTheme.colors.warning
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.surfaceVariant,
                        border = BorderStroke(0.5.dp, colors.outline),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("behaviour_example_card_${ex.exampleId}")
                    ) {
                        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("${ex.behaviourCategory.label} • ${ex.language}", color = colors.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp, modifier = Modifier.weight(1f))
                                Text(ex.reviewStatus.label, color = statusColor, fontWeight = FontWeight.SemiBold, fontSize = 11.sp)
                            }
                            Text("User: ${ex.userInstruction}", color = colors.textPrimary, fontSize = 12.sp)
                            Text("Preferred: ${ex.preferredCorrectedResponse.ifBlank { ex.assistantResponse }}", color = colors.textSecondary, fontSize = 12.sp)
                            if (ex.duplicateOfExampleId != null) {
                                Text("Near-duplicate warning (${(ex.duplicateSimilarity * 100).toInt()}% vs ${ex.duplicateOfExampleId})", color = YuzinTheme.colors.warning, fontSize = 11.sp)
                            }
                            if (ex.piiRedacted) {
                                Text("PII redacted before storage", color = YuzinTheme.colors.success, fontSize = 11.sp)
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                OutlinedButton(
                                    onClick = { onApprove(ex.exampleId) },
                                    enabled = !state.isGuestMode && ex.reviewStatus != BehaviourReviewStatus.APPROVED,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("approve_example_${ex.exampleId}")
                                ) {
                                    Text("Approve", fontSize = 11.sp)
                                }
                                OutlinedButton(
                                    onClick = { onReject(ex.exampleId, "Rejected in review") },
                                    enabled = !state.isGuestMode && ex.reviewStatus != BehaviourReviewStatus.REJECTED,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("reject_example_${ex.exampleId}")
                                ) {
                                    Text("Reject", fontSize = 11.sp)
                                }
                                IconButton(
                                    onClick = { onOpenEdit(ex) },
                                    enabled = !state.isGuestMode,
                                    modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Edit example")
                                }
                                IconButton(
                                    onClick = { onDelete(ex.exampleId) },
                                    enabled = !state.isGuestMode,
                                    modifier = Modifier
                                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                        .testTag("delete_example_${ex.exampleId}")
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete example")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BehaviourPersonalityCard(state: BehaviourTrainingUiState) {
    val colors = LocalYuzinColors.current
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Personality & Behaviour Standards", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(
                "Up to 2 approved, relevant examples are injected dynamically into ConversationEngine prompts. RAG citations, distress empathy, and safety boundaries always take strict precedence.",
                color = colors.textSecondary,
                fontSize = 11.sp
            )
            state.policyRules.forEach { rule ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = colors.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(rule.title, color = colors.primary, fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        Text(rule.directive, color = colors.textPrimary, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun BehaviourMultilingualCard(state: BehaviourTrainingUiState) {
    val colors = LocalYuzinColors.current
    val dist = state.healthReport.languageDistribution
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Multilingual Behaviour Distribution", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MetricTile("English", (dist["English"] ?: 0).toString(), Modifier.weight(1f))
                MetricTile("Hindi", (dist["Hindi"] ?: 0).toString(), Modifier.weight(1f))
                MetricTile("Hinglish", (dist["Hinglish"] ?: 0).toString(), Modifier.weight(1f))
            }
            Text(
                "• Preserves scientific, mathematical, and programming terms without forced translation.\n" +
                    "• Supports seamless language switching mid-conversation.\n" +
                    "• Maintains friendly conversational naturalness in Hindi & Hinglish.",
                color = colors.textSecondary,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
private fun BehaviourCurationCard(
    state: BehaviourTrainingUiState,
    onOpenCreateDataset: () -> Unit,
    onDeleteDataset: (String) -> Unit
) {
    val colors = LocalYuzinColors.current
    val health = state.healthReport
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Dataset Versions & Health", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
                Button(
                    onClick = onOpenCreateDataset,
                    enabled = !state.isGuestMode,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("New Version", fontSize = 12.sp)
                }
            }
            Text(
                "Duplicates Flagged: ${health.duplicateFlaggedCount} • PII Blocked: ${health.piiFlaggedCount} • Missing Annotations: ${health.missingAnnotationCount} • Invalid: ${health.invalidExampleCount}",
                color = colors.textSecondary,
                fontSize = 12.sp
            )
            if (health.recommendations.isNotEmpty()) {
                health.recommendations.forEach { rec ->
                    Text("• $rec", color = YuzinTheme.colors.warning, fontSize = 11.sp)
                }
            }
            state.datasets.forEach { ds ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("${ds.name} v${ds.version}", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("${ds.targetMethod.label} • ${ds.approvedCount}/${ds.exampleCount} approved", color = colors.textSecondary, fontSize = 11.sp)
                        }
                        IconButton(
                            onClick = { onDeleteDataset(ds.datasetId) },
                            enabled = !state.isGuestMode,
                            modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete behaviour dataset")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BehaviourPrivacyConsentCard(
    state: BehaviourTrainingUiState,
    onUpdateConsent: (BehaviourConsentSettings) -> Unit
) {
    val colors = LocalYuzinColors.current
    val consent = state.consentSettings
    val enabled = !state.isGuestMode

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Privacy, Consent & PII Boundaries", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            ConsentToggleRow(
                label = "Allow feedback collection on AI replies (diagnostics only)",
                checked = consent.allowFeedbackCollection,
                enabled = enabled,
                testTag = "consent_feedback_switch",
                onCheckedChange = { onUpdateConsent(consent.copy(allowFeedbackCollection = it)) }
            )
            ConsentToggleRow(
                label = "Explicit opt-in: allow promoting feedback into draft training examples",
                checked = consent.allowPrivateConversationTrainingOptIn,
                enabled = enabled,
                testTag = "consent_private_optin_switch",
                onCheckedChange = { onUpdateConsent(consent.copy(allowPrivateConversationTrainingOptIn = it)) }
            )
            ConsentToggleRow(
                label = "Auto-redact PII, emails, phone numbers, keys & tokens on save",
                checked = consent.autoRedactPiiOnCreate,
                enabled = enabled,
                testTag = "consent_pii_redact_switch",
                onCheckedChange = { onUpdateConsent(consent.copy(autoRedactPiiOnCreate = it)) }
            )
            ConsentToggleRow(
                label = "Allow multi-turn context snippets (redacted)",
                checked = consent.allowMultiTurnContextExamples,
                enabled = enabled,
                testTag = "consent_multiturn_switch",
                onCheckedChange = { onUpdateConsent(consent.copy(allowMultiTurnContextExamples = it)) }
            )
            ConsentToggleRow(
                label = "Allow future Phase 29 cloud fine-tuning export upload (explicit confirmation still required)",
                checked = consent.allowCloudUploadOnFuturePhase29,
                enabled = enabled,
                testTag = "consent_cloud_upload_switch",
                onCheckedChange = { onUpdateConsent(consent.copy(allowCloudUploadOnFuturePhase29 = it)) }
            )
        }
    }
}

@Composable
private fun ConsentToggleRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    val colors = LocalYuzinColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = colors.textPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun BehaviourExportCard(
    state: BehaviourTrainingUiState,
    onExportDataset: (BehaviourExportFormat, String?) -> Unit
) {
    val colors = LocalYuzinColors.current
    val context = LocalContext.current
    var selectedFormat by remember { mutableStateOf(BehaviourExportFormat.SFT_JSONL) }
    val activeDataset = state.datasets.firstOrNull()
    val scaffold = remember(activeDataset) {
        activeDataset?.let { UnconfiguredBehaviourTrainingProvider.buildLoraScaffold(it, "Qwen/Qwen2.5-7B-Instruct") }
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Dataset Export & Phase 29 Readiness", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
            Text(
                "Only APPROVED, privacy-safe, export-eligible examples are included. Rejected, unconsented private chats, and PII-blocked items are excluded.",
                color = colors.textSecondary,
                fontSize = 11.sp
            )
            Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                BehaviourExportFormat.entries.forEach { fmt ->
                    FilterChip(
                        selected = selectedFormat == fmt,
                        onClick = { selectedFormat = fmt },
                        label = { Text(fmt.label, fontSize = 11.sp) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("export_format_${fmt.name}")
                    )
                }
            }
            Button(
                onClick = { onExportDataset(selectedFormat, activeDataset?.datasetId) },
                enabled = !state.isGuestMode,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("export_behaviour_jsonl_btn")
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Generate ${selectedFormat.label}")
            }

            if (scaffold != null) {
                Text(
                    "Phase 29 LoRA/QLoRA Target Scaffold: ${scaffold.baseModelId} • ${scaffold.targetMethod.name} (r=${scaffold.loraRank}, alpha=${scaffold.loraAlpha}) • Status: TRAINING_PROVIDER_NOT_CONFIGURED",
                    color = colors.textSecondary,
                    fontSize = 11.sp
                )
            }

            state.latestExportBundle?.let { bundle ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("behaviour_export_preview")
                ) {
                    Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "${bundle.format.label}: ${bundle.recordCount} exported, ${bundle.skippedCount} skipped",
                                color = colors.primary,
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Behaviour Export JSONL", bundle.payloadJsonl))
                                    Toast.makeText(context, "Copied JSONL export", Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Copy JSONL")
                            }
                        }
                        Text("SHA-256: ${bundle.checksumSha256.take(24)}...", color = colors.textSecondary, fontSize = 10.sp)
                        Text(bundle.payloadJsonl.take(360), color = colors.textPrimary, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun BehaviourExampleEditorDialog(
    existing: BehaviourExampleRecord?,
    onDismiss: () -> Unit,
    onSave: (String, String, String, String, BehaviourCategory, List<String>, String) -> Unit
) {
    var instruction by remember { mutableStateOf(existing?.userInstruction ?: "") }
    var baseline by remember { mutableStateOf(existing?.assistantResponse ?: "") }
    var preferred by remember { mutableStateOf(existing?.preferredCorrectedResponse ?: "") }
    var language by remember { mutableStateOf(existing?.language ?: "Auto") }
    var category by remember { mutableStateOf(existing?.behaviourCategory ?: BehaviourCategory.FRIENDLY_CONVERSATION) }
    var characteristics by remember { mutableStateOf(existing?.expectedCharacteristics?.joinToString(", ") ?: "Natural, Clear, Accurate") }
    var qualityNotes by remember { mutableStateOf(existing?.qualityNotes ?: "") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (existing == null) "New Behaviour Example" else "Edit Behaviour Example") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = instruction, onValueChange = { instruction = it }, label = { Text("User Instruction / Prompt") }, modifier = Modifier.fillMaxWidth())
                if (existing == null) {
                    OutlinedTextField(value = baseline, onValueChange = { baseline = it }, label = { Text("Observed / Baseline Reply (optional)") }, modifier = Modifier.fillMaxWidth())
                }
                OutlinedTextField(value = preferred, onValueChange = { preferred = it }, label = { Text("Preferred Ideal Response") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = characteristics, onValueChange = { characteristics = it }, label = { Text("Expected Traits (comma-separated)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = qualityNotes, onValueChange = { qualityNotes = it }, label = { Text("Quality Notes") }, modifier = Modifier.fillMaxWidth())
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Auto", "English", "Hindi", "Hinglish").forEach { langOpt ->
                        FilterChip(
                            selected = language == langOpt,
                            onClick = { language = langOpt },
                            label = { Text(langOpt, fontSize = 11.sp) }
                        )
                    }
                }
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BehaviourCategory.entries.forEach { cat ->
                        FilterChip(
                            selected = category == cat,
                            onClick = { category = cat },
                            label = { Text(cat.label, fontSize = 11.sp) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val charsList = characteristics.split(",").map { it.trim() }.filter { it.isNotBlank() }
                    onSave(instruction, baseline, preferred, language, category, charsList, qualityNotes)
                },
                enabled = instruction.trim().length >= 4 && (preferred.trim().length >= 8 || baseline.trim().length >= 8)
            ) {
                Text("Save Draft")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun CreateBehaviourDatasetDialog(
    onDismiss: () -> Unit,
    onSubmit: (String, String, String, BehaviourTargetMethod) -> Unit
) {
    var name by remember { mutableStateOf("Yuzin Behaviour Dataset") }
    var desc by remember { mutableStateOf("Curated EN/Hindi/Hinglish conversational behaviour pairs") }
    var version by remember { mutableStateOf("1.1.0") }
    var method by remember { mutableStateOf(BehaviourTargetMethod.LORA) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create Behaviour Dataset Version") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("Dataset Name") })
                OutlinedTextField(value = desc, onValueChange = { desc = it }, label = { Text("Description") })
                OutlinedTextField(value = version, onValueChange = { version = it }, label = { Text("Version (x.y.z)") })
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    BehaviourTargetMethod.entries.forEach { m ->
                        FilterChip(selected = method == m, onClick = { method = m }, label = { Text(m.name, fontSize = 11.sp) })
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onSubmit(name, desc, version, method) }) {
                Text("Create Version")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
