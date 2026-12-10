package com.example.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.domain.training.behaviour.BehaviourCategory
import com.example.domain.training.behaviour.BehaviourConsentSettings
import com.example.domain.training.behaviour.BehaviourExampleRecord
import com.example.domain.training.behaviour.BehaviourExportFormat
import com.example.domain.training.behaviour.BehaviourReviewStatus
import com.example.domain.training.behaviour.BehaviourTargetMethod
import com.example.domain.training.behaviour.BehaviourTrainingUiState
import com.example.ui.components.YuzinBannerSeverity
import com.example.ui.components.YuzinStatusBanner
import com.example.ui.screens.studio.BehaviourCurationCard
import com.example.ui.screens.studio.BehaviourExampleEditorDialog
import com.example.ui.screens.studio.BehaviourExamplesCard
import com.example.ui.screens.studio.BehaviourExportCard
import com.example.ui.screens.studio.BehaviourFeedbackCard
import com.example.ui.screens.studio.BehaviourMultilingualCard
import com.example.ui.screens.studio.BehaviourOverviewCard
import com.example.ui.screens.studio.BehaviourPersonalityCard
import com.example.ui.screens.studio.BehaviourPrivacyConsentCard
import com.example.ui.screens.studio.CreateBehaviourDatasetDialog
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
    var activeSubSection by remember { mutableStateOf(BehaviourSubSection.OVERVIEW) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingExample by remember { mutableStateOf<BehaviourExampleRecord?>(null) }
    var showCreateDatasetDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("behaviour_training_section"),
        verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm)
    ) {
        if (state.isGuestMode) {
            YuzinStatusBanner(
                title = "Guest Mode Excluded from Training Datasets",
                message = "Sign in with Google to curate, approve, or export behaviour examples. Private chats never auto-enter training.",
                severity = YuzinBannerSeverity.WARNING,
                actionLabel = "Sign In",
                onActionClick = onSignInClick,
                modifier = Modifier.testTag("behaviour_guest_banner")
            )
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
                    label = { Text(sec.label, style = MaterialTheme.typography.labelMedium) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("behaviour_subtab_${sec.id}")
                )
            }
        }

        when (activeSubSection) {
            BehaviourSubSection.OVERVIEW -> BehaviourOverviewCard(
                state = state,
                onNavigateSub = { activeSubSection = it }
            )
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
