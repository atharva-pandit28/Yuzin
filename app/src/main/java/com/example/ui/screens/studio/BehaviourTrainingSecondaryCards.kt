package com.example.ui.screens.studio

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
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
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.domain.training.behaviour.BehaviourConsentSettings
import com.example.domain.training.behaviour.BehaviourExportFormat
import com.example.domain.training.behaviour.BehaviourTrainingUiState
import com.example.domain.training.behaviour.UnconfiguredBehaviourTrainingProvider
import com.example.ui.components.YuzinMetricTile
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme

@Composable
fun BehaviourPersonalityCard(state: BehaviourTrainingUiState) {
    YuzinSurfaceCard {
        Text(
            text = "Personality & Behaviour Standards",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = "Up to 2 approved, relevant examples are injected dynamically into ConversationEngine prompts. RAG citations, distress empathy, and safety boundaries always take strict precedence.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        state.policyRules.forEach { rule ->
            Surface(
                shape = YuzinComponentShapes.Chip,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(YuzinTheme.spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = rule.title,
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = rule.directive,
                        color = MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

@Composable
fun BehaviourMultilingualCard(state: BehaviourTrainingUiState) {
    val dist = state.healthReport.languageDistribution
    YuzinSurfaceCard {
        Text(
            text = "Multilingual Behaviour Distribution",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            YuzinMetricTile("English", (dist["English"] ?: 0).toString(), Modifier.weight(1f))
            YuzinMetricTile("Hindi", (dist["Hindi"] ?: 0).toString(), Modifier.weight(1f))
            YuzinMetricTile("Hinglish", (dist["Hinglish"] ?: 0).toString(), Modifier.weight(1f))
        }
        Text(
            text = "• Preserves scientific, mathematical, and programming terms without forced translation.\n" +
                "• Supports seamless language switching mid-conversation.\n" +
                "• Maintains friendly conversational naturalness in Hindi & Hinglish.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
    }
}

@Composable
fun BehaviourCurationCard(
    state: BehaviourTrainingUiState,
    onOpenCreateDataset: () -> Unit,
    onDeleteDataset: (String) -> Unit
) {
    val health = state.healthReport
    val semantic = YuzinTheme.colors
    YuzinSurfaceCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "Dataset Versions & Health",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = onOpenCreateDataset,
                enabled = !state.isGuestMode,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("New Version", style = MaterialTheme.typography.labelLarge)
            }
        }
        Text(
            text = "Duplicates Flagged: ${health.duplicateFlaggedCount} • PII Blocked: ${health.piiFlaggedCount} • Missing Annotations: ${health.missingAnnotationCount} • Invalid: ${health.invalidExampleCount}",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        if (health.recommendations.isNotEmpty()) {
            health.recommendations.forEach { rec ->
                Text("• $rec", color = semantic.warning, style = MaterialTheme.typography.bodySmall)
            }
        }
        state.datasets.forEach { ds ->
            Surface(
                shape = YuzinComponentShapes.Chip,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(YuzinTheme.spacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${ds.name} v${ds.version}",
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "${ds.targetMethod.label} • ${ds.approvedCount}/${ds.exampleCount} approved",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    IconButton(
                        onClick = { onDeleteDataset(ds.datasetId) },
                        enabled = !state.isGuestMode,
                        modifier = Modifier.sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete behaviour dataset")
                    }
                }
            }
        }
    }
}

@Composable
fun BehaviourPrivacyConsentCard(
    state: BehaviourTrainingUiState,
    onUpdateConsent: (BehaviourConsentSettings) -> Unit
) {
    val consent = state.consentSettings
    val enabled = !state.isGuestMode

    YuzinSurfaceCard {
        Text(
            text = "Privacy, Consent & PII Boundaries",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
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

@Composable
private fun ConsentToggleRow(
    label: String,
    checked: Boolean,
    enabled: Boolean,
    testTag: String,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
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
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
fun BehaviourExportCard(
    state: BehaviourTrainingUiState,
    onExportDataset: (BehaviourExportFormat, String?) -> Unit
) {
    val context = LocalContext.current
    var selectedFormat by remember { mutableStateOf(BehaviourExportFormat.SFT_JSONL) }
    val activeDataset = state.datasets.firstOrNull()
    val scaffold = remember(activeDataset) {
        activeDataset?.let { UnconfiguredBehaviourTrainingProvider.buildLoraScaffold(it, "Qwen/Qwen2.5-7B-Instruct") }
    }

    YuzinSurfaceCard {
        Text(
            text = "Dataset Export & Phase 29 Readiness",
            color = MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.titleMedium
        )
        Text(
            text = "Only APPROVED, privacy-safe, export-eligible examples are included. Rejected, unconsented private chats, and PII-blocked items are excluded.",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall
        )
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            BehaviourExportFormat.entries.forEach { fmt ->
                FilterChip(
                    selected = selectedFormat == fmt,
                    onClick = { selectedFormat = fmt },
                    label = { Text(fmt.label, style = MaterialTheme.typography.labelSmall) },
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
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Generate ${selectedFormat.label}", style = MaterialTheme.typography.labelLarge)
        }

        if (scaffold != null) {
            Text(
                text = "Phase 29 LoRA/QLoRA Target Scaffold: ${scaffold.baseModelId} • ${scaffold.targetMethod.name} (r=${scaffold.loraRank}, alpha=${scaffold.loraAlpha}) • Status: TRAINING_PROVIDER_NOT_CONFIGURED",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = YuzinTheme.typography.technical
            )
        }

        state.latestExportBundle?.let { bundle ->
            Surface(
                shape = YuzinComponentShapes.Chip,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("behaviour_export_preview")
            ) {
                Column(
                    modifier = Modifier.padding(YuzinTheme.spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${bundle.format.label}: ${bundle.recordCount} exported, ${bundle.skippedCount} skipped",
                            color = MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.labelLarge,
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
                    Text(
                        text = "SHA-256: ${bundle.checksumSha256.take(24)}...",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = YuzinTheme.typography.technical
                    )
                    Text(
                        text = bundle.payloadJsonl.take(360),
                        color = MaterialTheme.colorScheme.onSurface,
                        style = YuzinTheme.typography.technical
                    )
                }
            }
        }
    }
}
