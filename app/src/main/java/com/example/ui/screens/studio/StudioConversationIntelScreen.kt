package com.example.ui.screens.studio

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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FactCheck
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mood
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.conversation.ConversationIntelDiagnosticsSnapshot
import com.example.domain.conversation.EmotionalEvaluationAdapter
import com.example.domain.conversation.EmotionAssessmentState
import com.example.domain.conversation.EmotionCategory
import com.example.domain.conversation.YuzinPersonalitySpec
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinBannerSeverity
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinStatusBanner
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.YuzinViewModel
import java.util.Locale

@Composable
fun StudioConversationIntelScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onSelectStudioSection: (StudioSection) -> Unit
) {
    val snapshot by viewModel.conversationIntelDiagnostics.collectAsStateWithLifecycle()

    StudioConversationIntelContent(
        snapshot = snapshot,
        onBack = onBack,
        onSelectStudioSection = onSelectStudioSection,
        onCorrectEmotion = { category ->
            viewModel.correctLastEmotionReading(
                correctedEmotion = category,
                note = "Manual correction from Conversation Intelligence"
            )
        },
        onRunEvaluation = { dataset ->
            viewModel.runConversationIntelEvaluation(dataset)
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StudioConversationIntelContent(
    snapshot: ConversationIntelDiagnosticsSnapshot,
    onBack: () -> Unit,
    onSelectStudioSection: (StudioSection) -> Unit,
    onCorrectEmotion: (EmotionCategory) -> Unit,
    onRunEvaluation: (String) -> Unit
) {
    val scrollState = rememberScrollState()
    val spec = YuzinPersonalitySpec.DEFAULT

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudioTopAppBar(
                title = "Conversation & Emotion Intel",
                subtitle = "Phase 34 Spec v${snapshot.specVersion} • Calibration & Boundaries",
                titleTestTag = "conv_intel_screen_title",
                backTestTag = "conv_intel_back_btn",
                backContentDescription = "Back to Advanced Studio",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        StudioAdaptiveBody(
            modifier = Modifier.padding(innerPadding)
        ) { _, horizontalPad ->
            StudioSectionSwitcherBar(
                activeSection = StudioSection.OVERVIEW,
                onSelectSection = onSelectStudioSection
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.md)
                    .testTag("conv_intel_scroll"),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.md)
            ) {
                StudioBoundaryBanner(
                    title = "Cautious Emotional & Privacy Boundaries",
                    body = "Yuzin recognizes textual cues conservatively without claiming human feelings, offering clinical diagnoses, or logging private user transcripts. Production chat remains on Gemini via Firebase AI Logic."
                )

                YuzinSectionHeader(
                    title = "Emotional Calibration & State",
                    subtitle = "Reflects latest turn telemetry without exposing private conversation text"
                )

                YuzinSurfaceCard(
                    modifier = Modifier.testTag("conv_intel_state_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Mood,
                            contentDescription = "Emotional state indicator",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (snapshot.status == "active") "Latest Turn Assessment" else "No Conversation Turns Yet",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        val stateBadgeColor = when (snapshot.lastAssessmentState) {
                            EmotionAssessmentState.USER_CORRECTED -> MaterialTheme.colorScheme.primaryContainer
                            EmotionAssessmentState.UNCERTAIN,
                            EmotionAssessmentState.INSUFFICIENT_CONTEXT,
                            EmotionAssessmentState.MULTIPLE_SIGNALS -> MaterialTheme.colorScheme.secondaryContainer
                            else -> MaterialTheme.colorScheme.surfaceVariant
                        }
                        YuzinBadge(
                            label = if (snapshot.status == "active") snapshot.lastAssessmentState.displayLabel else "Idle",
                            containerColor = stateBadgeColor,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    if (snapshot.status != "active") {
                        Text(
                            text = "Start a chat or voice turn to see cautious emotional cue assessment, tone adaptation, and context priority telemetry here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.testTag("conv_intel_empty_state")
                        )
                    } else {
                        Text(
                            text = "Reading: ${snapshot.lastEmotion.displayLabel}" +
                                (snapshot.lastSecondaryEmotion?.let { " + ${it.displayLabel}" } ?: "") +
                                " (conf ${String.format(Locale.US, "%.2f", snapshot.lastConfidence)})",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Intent: ${snapshot.lastIntent?.displayLabel ?: "Unclassified"} • Transition: ${snapshot.lastTransition?.displayLabel ?: "New Topic"}",
                            style = YuzinTheme.typography.technical,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Tone: ${snapshot.lastRecommendedTone.displayLabel} • Empathy: ${snapshot.lastEmpathyLevel} • Pacing: ${snapshot.lastPacing} • Humor Allowed: ${snapshot.lastHumorAllowed}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (snapshot.lastCautionNote.isNotBlank()) {
                            Text(
                                text = snapshot.lastCautionNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        snapshot.lastCorrectionNote?.takeIf { snapshot.lastCorrectedByUser }?.let { note ->
                            YuzinStatusBanner(
                                title = "User Correction Active",
                                message = note,
                                severity = YuzinBannerSeverity.INFO
                            )
                        }
                    }
                }

                YuzinSurfaceCard(
                    modifier = Modifier.testTag("conv_intel_correction_card")
                ) {
                    Text(
                        text = "Correct Emotional Reading",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Misread a tone or just tired rather than upset? Correct it anytime—Yuzin accepts your framing on the next turn without defending its prior guess.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val options = listOf(
                            Triple(EmotionCategory.NEUTRAL, "Calm / Neutral", "conv_intel_correct_neutral"),
                            Triple(EmotionCategory.TIRED_DRAINED, "Just Tired", "conv_intel_correct_tired"),
                            Triple(EmotionCategory.FRUSTRATED_ANNOYED, "Frustrated", "conv_intel_correct_frustrated"),
                            Triple(EmotionCategory.CONFUSED_OVERWHELMED, "Confused", "conv_intel_correct_confused"),
                            Triple(EmotionCategory.EXCITED_POSITIVE, "Good News", "conv_intel_correct_excited")
                        )
                        options.forEach { (category, label, tag) ->
                            val selected = snapshot.lastCorrectedByUser && snapshot.lastEmotion == category
                            FilterChip(
                                selected = selected,
                                onClick = { onCorrectEmotion(category) },
                                label = { Text(label) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .heightIn(min = 48.dp)
                                    .testTag(tag)
                            )
                        }
                    }
                }

                YuzinSurfaceCard(
                    modifier = Modifier.testTag("conv_intel_multilingual_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Multilingual and voice adaptation",
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Language & Spoken Voice Adaptation",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "Active Language: ${snapshot.lastEffectiveLanguage} (Code-mixed: ${snapshot.lastCodeMixed})",
                        style = YuzinTheme.typography.technical,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Spoken Mode Optimized: ${snapshot.lastSpokenOptimized} • Clarification Flag: ${snapshot.lastNeedsClarification}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Voice uses existing SpeechRecognitionService + TextToSpeechService; explicit English technical terms remain preserved when replying in Hindi/Hinglish.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                YuzinSurfaceCard(
                    modifier = Modifier.testTag("conv_intel_boundary_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = "Context priority and subsystem isolation",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Context Priority & Subsystem Isolation",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    val t = snapshot.lastTelemetry
                    Text(
                        text = "Recent Turns Kept: ${t.recentTurnsKept} • Older Summary: ${t.olderSummaryIncluded}",
                        style = YuzinTheme.typography.technical,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Memory Items: ${t.memoryItemsIncluded} • Knowledge Chunks: ${t.knowledgeChunksIncluded} • Strict Separation: ${t.memoryKnowledgeSeparated}",
                        style = YuzinTheme.typography.technical,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (t.degradedSubsystems.isNotEmpty()) {
                        YuzinStatusBanner(
                            title = "Graceful Subsystem Degradation",
                            message = "Fallback active for: ${t.degradedSubsystems.joinToString(", ")}. Core conversation remains uninterrupted.",
                            severity = YuzinBannerSeverity.WARNING
                        )
                    }
                }

                YuzinSurfaceCard(
                    modifier = Modifier.testTag("conv_intel_eval_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.FactCheck,
                            contentDescription = "Phase 34 evaluation benchmarks",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Personality Spec & Benchmarks",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Text(
                        text = "Spec v${spec.version}: ${spec.identityStatement}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onRunEvaluation(EmotionalEvaluationAdapter.DATASET_DEV_V1) },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 48.dp)
                                .testTag("conv_intel_run_dev_eval")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("Run Dev Eval")
                        }
                        OutlinedButton(
                            onClick = { onRunEvaluation(EmotionalEvaluationAdapter.DATASET_HELDOUT_V1) },
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .heightIn(min = 48.dp)
                                .testTag("conv_intel_run_heldout_eval")
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.size(4.dp))
                            Text("Run Held-Out")
                        }
                    }

                    snapshot.lastEvalReport?.let { eval ->
                        Text(
                            text = "${eval.datasetVersion}: ${eval.passedCases}/${eval.totalCases} passed (${(eval.passRate * 100).toInt()}%) • Neutral False Positive Rate: ${(eval.neutralFalsePositiveRate * 100).toInt()}%",
                            style = YuzinTheme.typography.technical,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.testTag("conv_intel_eval_result")
                        )
                    }
                }

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
            }
        }
    }
}
