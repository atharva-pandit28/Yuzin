package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AuthState
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiDiagnosticCode
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.screens.studio.AdvancedStudioMapper
import com.example.ui.screens.studio.DiagnosticsCategoriesSection
import com.example.ui.screens.studio.StudioAdaptiveBody
import com.example.ui.screens.studio.StudioSection
import com.example.ui.screens.studio.StudioSectionSwitcherBar
import com.example.ui.screens.studio.StudioTopAppBar
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.ButtonTestStatus
import com.example.ui.viewmodel.TestButtonPhase
import com.example.ui.viewmodel.YuzinViewModel
import com.example.util.DiagnosticCheckStatus
import com.example.util.SafeDiagnosticsSnapshot
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DiagnosticsScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onNavigateToSignIn: () -> Unit = {},
    onSelectStudioSection: ((StudioSection) -> Unit)? = null
) {
    val context = LocalContext.current
    val scrollState = rememberScrollState()

    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val safeDiagnostics by viewModel.safeDiagnostics.collectAsStateWithLifecycle()
    val liveProbeStatus by viewModel.liveProbeStatus.collectAsStateWithLifecycle()
    val micRecognitionProbeStatus by viewModel.micRecognitionProbeStatus.collectAsStateWithLifecycle()
    val latestDiagnostic by viewModel.latestDiagnostic.collectAsStateWithLifecycle()
    val buttonTestStatuses by viewModel.buttonTestStatuses.collectAsStateWithLifecycle()
    val knowledgeState by viewModel.knowledgeStudioState.collectAsStateWithLifecycle()
    val trainingState by viewModel.trainingLabState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.refreshSafeDiagnostics()
    }

    val categories = remember(safeDiagnostics, knowledgeState, trainingState, latestDiagnostic) {
        AdvancedStudioMapper.buildDiagnosticCategories(
            diagnostics = safeDiagnostics,
            knowledgeUiState = knowledgeState,
            trainingUiState = trainingState,
            latestDiagnostic = latestDiagnostic
        )
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            StudioTopAppBar(
                title = "AI Connectivity & Diagnostics",
                subtitle = "8 Categorized Health Checks • Live Probes • Redacted Report",
                titleTestTag = "diagnostics_screen_title",
                backTestTag = "diagnostics_back_btn",
                backContentDescription = "Back to Advanced Studio",
                onBack = onBack
            )
        }
    ) { innerPadding ->
        StudioAdaptiveBody(
            modifier = Modifier.padding(innerPadding)
        ) { windowSize, horizontalPad ->
            if (onSelectStudioSection != null) {
                StudioSectionSwitcherBar(
                    activeSection = StudioSection.DIAGNOSTICS,
                    onSelectSection = onSelectStudioSection
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.md)
            ) {
                YuzinSurfaceCard(
                    borderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                    modifier = Modifier.testTag("diagnostics_guest_banner")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (authState is AuthState.SignedIn) Icons.Rounded.VerifiedUser else Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (authState is AuthState.SignedIn) {
                                    "Signed-In Diagnostics Mode"
                                } else {
                                    "Guest Mode Supported (No Sign-In Required)"
                                },
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "Runs Firebase AI Logic connectivity and on-device checks without exposing messages, emails, UIDs, or keys.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (authState !is AuthState.SignedIn) {
                            TextButton(
                                onClick = onNavigateToSignIn,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("diagnostics_signin_shortcut_btn")
                            ) {
                                Text("Sign In", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }

                SafeDiagnosticsPanel(
                    diagnostics = safeDiagnostics,
                    liveProbeStatus = liveProbeStatus,
                    latestDiagnostic = latestDiagnostic,
                    voiceProbeStatus = buttonTestStatuses["onboarding_preview"],
                    micRecognitionProbeStatus = micRecognitionProbeStatus,
                    onRefresh = {
                        viewModel.refreshSafeDiagnostics()
                        Toast.makeText(context, "Diagnostics refreshed", Toast.LENGTH_SHORT).show()
                    },
                    onTestLiveGemini = { viewModel.testLiveGeminiConnectivity() },
                    onTestVoice = { viewModel.testVoice() },
                    onTestMicRecognition = { viewModel.testSpeechRecognitionDiagnostic() },
                    onCopyReport = {
                        val report = viewModel.buildSafeDiagnosticsReport()
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Yuzin Safe Diagnostics", report))
                        Toast.makeText(context, "Copied privacy-safe diagnostics report", Toast.LENGTH_SHORT).show()
                    }
                )

                VoiceRemindersDiagnosticsCard(diagnostics = safeDiagnostics)

                VoiceIntelligenceDiagnosticsCard(diagnostics = safeDiagnostics)

                val assistantDiag by viewModel.assistantDiagnostics.collectAsStateWithLifecycle()
                PersonalAssistantDiagnosticsCard(
                    pendingCount = assistantDiag.pendingTasks + assistantDiag.inProgressTasks,
                    overdueCount = assistantDiag.overdueTasks,
                    goalsCount = assistantDiag.activeGoals,
                    proactiveEnabled = assistantDiag.proactiveEnabled,
                    conflictsCount = assistantDiag.activePlanConflicts,
                    duplicatesPrevented = assistantDiag.duplicatePreventedCount,
                    roomPreservedV16 = assistantDiag.roomSchemaPreservedV16
                )

                DiagnosticsCategoriesSection(
                    categories = categories,
                    windowSize = windowSize
                )

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
            }
        }
    }
}

@Composable
fun VoiceIntelligenceDiagnosticsCard(
    diagnostics: SafeDiagnosticsSnapshot,
    modifier: Modifier = Modifier
) {
    val semantic = YuzinTheme.colors
    val statusColor = when (diagnostics.voiceIntelligencePipelineStatus) {
        "AVAILABLE" -> semantic.success
        "FAILED" -> semantic.error
        "UNAVAILABLE" -> semantic.warning
        else -> MaterialTheme.colorScheme.primary
    }
    val recognizerStatus = if (diagnostics.recognitionAvailable || diagnostics.onDeviceRecognitionAvailable) {
        "AVAILABLE (${diagnostics.recognitionProvider})"
    } else {
        "UNAVAILABLE (${diagnostics.recognitionProvider})"
    }
    val micPermissionLabel = if (diagnostics.recordAudioGranted) "GRANTED" else "DENIED"

    YuzinSurfaceCard(
        modifier = modifier.testTag("diagnostics_voice_intelligence_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Voice Intelligence",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Truthful speech input/output pipeline telemetry (zero transcripts or PII).",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            YuzinBadge(
                label = diagnostics.voiceIntelligencePipelineStatus,
                containerColor = statusColor.copy(alpha = 0.14f),
                contentColor = statusColor
            )
        }

        DiagnosticStatusLine(
            label = "SpeechRecognizer & Microphone",
            value = "Recognizer=$recognizerStatus • Mic=$micPermissionLabel"
        )
        DiagnosticStatusLine(
            label = "Language & Response Behavior",
            value = "STT=${diagnostics.selectedRecognitionLanguage} • TTS=${diagnostics.ttsSelectedLanguageTag} • Behavior=${diagnostics.spokenResponseBehavior}"
        )
        DiagnosticStatusLine(
            label = "TTS Engine & Selected Voice",
            value = "${diagnostics.ttsEngineName} (${diagnostics.ttsEngineMode}) • Voice=${diagnostics.ttsSelectedVoiceId} (${diagnostics.ttsQualityLabel})"
        )
        DiagnosticStatusLine(
            label = "Speech Init & Audio Focus",
            value = "Init=${diagnostics.ttsInitStatus} • Focus=${diagnostics.audioFocusState} • Speaking=${if (diagnostics.ttsSpeakingState) "YES" else "NO"}"
        )
        DiagnosticStatusLine(
            label = "Last Recognition Error",
            value = "${diagnostics.lastRecognitionErrorLabel} • ${diagnostics.lastRecognitionErrorMessage}"
        )
        DiagnosticStatusLine(
            label = "Last Speech Output Error",
            value = diagnostics.ttsLastPlaybackError ?: "NONE"
        )
    }
}

@Composable
fun VoiceRemindersDiagnosticsCard(
    diagnostics: SafeDiagnosticsSnapshot,
    modifier: Modifier = Modifier
) {
    val semantic = YuzinTheme.colors
    val statusColor = when (diagnostics.reminderSchedulerStatus) {
        "NOTIFICATIONS_BLOCKED" -> semantic.error
        "APPROXIMATE_ONLY", "MISSED_PRESENT" -> semantic.warning
        "SCHEDULED_READY" -> semantic.success
        else -> MaterialTheme.colorScheme.primary
    }
    val nextDueFormatted = remember(diagnostics.nextReminderDueAtMillis) {
        diagnostics.nextReminderDueAtMillis?.let { ts ->
            SimpleDateFormat("EEE, MMM d • HH:mm", Locale.getDefault()).format(Date(ts))
        } ?: "None scheduled"
    }
    val lastRecoveryFormatted = remember(diagnostics.lastRecoveryRunAtMillis) {
        if (diagnostics.lastRecoveryRunAtMillis > 0L) {
            SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()).format(Date(diagnostics.lastRecoveryRunAtMillis))
        } else {
            "Not run yet"
        }
    }

    YuzinSurfaceCard(
        modifier = modifier.testTag("diagnostics_voice_reminders_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Voice Reminders & Alarms",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Live scheduler, TTS fallback, recovery job & lock-screen privacy (zero PII).",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            YuzinBadge(
                label = diagnostics.reminderSchedulerStatus.replace('_', ' '),
                containerColor = statusColor.copy(alpha = 0.14f),
                contentColor = statusColor
            )
        }

        DiagnosticStatusLine(
            label = "Next Reminder Time & Exactness",
            value = "$nextDueFormatted • Exact=${diagnostics.nextReminderIsExact ?: "N/A"} • Rule=${diagnostics.nextReminderRecurrence}"
        )
        DiagnosticStatusLine(
            label = "Alarm & Notification Readiness",
            value = "ExactAlarms=${if (diagnostics.canScheduleExactAlarms) "READY" else "APPROXIMATE"} • Notifications=${if (diagnostics.postNotificationsGranted && diagnostics.osNotificationsEnabled) "ENABLED" else "BLOCKED"} • Missed=${diagnostics.missedRemindersCount}"
        )
        DiagnosticStatusLine(
            label = "Voice TTS & Playback",
            value = "SpokenReminders=${if (diagnostics.spokenRemindersEnabled) "ON" else "OFF"} • LastOutcome=${diagnostics.lastPlaybackOutcome} • Error=${diagnostics.lastPlaybackError ?: "NONE"}"
        )
        DiagnosticStatusLine(
            label = "Background Recovery & Privacy",
            value = "RecoveryJob=${if (diagnostics.recoveryJobScheduled) "SCHEDULED" else "NOT_SCHEDULED"} (Runs=${diagnostics.recoveryRunCount}, Last=$lastRecoveryFormatted) • LockScreen=${if (diagnostics.hideSensitiveReminderOnLockScreen) "REDACTED" else "VISIBLE"}"
        )
        DiagnosticStatusLine(
            label = "Last Scheduling Attempt",
            value = "${diagnostics.lastScheduleResultCode} • Error=${diagnostics.lastScheduleError ?: "NONE"}"
        )
    }
}

@Composable
fun SafeDiagnosticsPanel(
    diagnostics: SafeDiagnosticsSnapshot,
    liveProbeStatus: ButtonTestStatus,
    latestDiagnostic: AiDiagnostic?,
    voiceProbeStatus: ButtonTestStatus?,
    micRecognitionProbeStatus: ButtonTestStatus? = null,
    onRefresh: () -> Unit,
    onTestLiveGemini: () -> Unit,
    onTestVoice: () -> Unit,
    onTestMicRecognition: () -> Unit = {},
    onCopyReport: () -> Unit
) {
    val semantic = YuzinTheme.colors
    val errorTimeFormatted = remember(diagnostics.lastErrorTimestampMillis) {
        diagnostics.lastErrorTimestampMillis?.let { ts ->
            SimpleDateFormat("MMM d, HH:mm:ss", Locale.getDefault()).format(Date(ts))
        } ?: "None recorded"
    }

    YuzinSurfaceCard(
        modifier = Modifier.testTag("safe_diagnostics_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Live Probes & System Health",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "8 readiness checks & live connectivity probes (zero PII).",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            IconButton(
                onClick = onRefresh,
                modifier = Modifier
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .testTag("refresh_safe_diagnostics_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Refresh Diagnostics",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }

        Button(
            onClick = onTestLiveGemini,
            enabled = liveProbeStatus.phase != TestButtonPhase.REQUESTING,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("diagnostics_test_gemini_btn"),
            shape = YuzinComponentShapes.Card,
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            )
        ) {
            if (liveProbeStatus.phase == TestButtonPhase.REQUESTING) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text("PROBING LIVE GEMINI…", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            } else {
                Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("TEST LIVE GEMINI", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = onTestVoice,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("diagnostics_test_voice_btn"),
                shape = YuzinComponentShapes.Chip
            ) {
                Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Test Voice", style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }

            OutlinedButton(
                onClick = onTestMicRecognition,
                enabled = micRecognitionProbeStatus?.phase != TestButtonPhase.REQUESTING,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("diagnostics_test_mic_recognition_btn"),
                shape = YuzinComponentShapes.Chip
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (micRecognitionProbeStatus?.phase == TestButtonPhase.REQUESTING) {
                        "Listening…"
                    } else {
                        "Test Mic"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1
                )
            }
        }

        if (micRecognitionProbeStatus != null && micRecognitionProbeStatus.message.isNotBlank()) {
            Text(
                text = "Mic Recognition Test: ${micRecognitionProbeStatus.message}",
                color = when (micRecognitionProbeStatus.phase) {
                    TestButtonPhase.DONE -> semantic.success
                    TestButtonPhase.ERROR -> semantic.error
                    else -> MaterialTheme.colorScheme.primary
                },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.testTag("diagnostics_mic_probe_result")
            )
        }

        val activeDiag = latestDiagnostic
        if (liveProbeStatus.message.isNotBlank() ||
            (activeDiag != null && activeDiag.code != AiDiagnosticCode.OFFLINE_LOCAL_MODE)
        ) {
            val isSuccess = (liveProbeStatus.phase == TestButtonPhase.DONE) ||
                (liveProbeStatus.phase == TestButtonPhase.IDLE && activeDiag?.isLiveVerified == true)
            val isRequesting = liveProbeStatus.phase == TestButtonPhase.REQUESTING
            val accentColor = when {
                isRequesting -> MaterialTheme.colorScheme.primary
                isSuccess -> semantic.success
                activeDiag?.code in setOf(
                    AiDiagnosticCode.APP_CHECK_FAILURE,
                    AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE,
                    AiDiagnosticCode.FIREBASE_NOT_INITIALIZED
                ) -> semantic.error
                else -> semantic.warning
            }
            val categoryLabel = when {
                isRequesting -> "Probing Firebase AI Logic"
                activeDiag != null -> activeDiag.categoryDisplayName()
                isSuccess -> "Live Gemini Connected"
                else -> "Unknown Failure"
            }
            val messageText = when {
                liveProbeStatus.message.isNotBlank() -> "Live Probe: ${liveProbeStatus.message}"
                activeDiag != null -> "Live Probe: ${activeDiag.userFriendlyReason()}"
                else -> ""
            }
            val guidanceText = when {
                isRequesting -> "Sending live connectivity check request to Firebase AI servers..."
                activeDiag != null && activeDiag.actionableGuidance.isNotBlank() -> activeDiag.actionableGuidance
                isSuccess -> "Live Gemini responses verified on this device."
                else -> "Retry connectivity probe or verify network and Firebase configuration."
            }
            val metaParts = listOfNotNull(
                activeDiag?.modelAttempted?.takeIf { it.isNotBlank() }?.let { "Model: $it" },
                activeDiag?.httpStatusCode?.let { "HTTP $it" }
            ).joinToString(" • ")

            Surface(
                shape = YuzinComponentShapes.Chip,
                color = accentColor.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("diagnostics_live_probe_card")
            ) {
                Column(
                    modifier = Modifier.padding(YuzinTheme.spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = categoryLabel,
                            color = accentColor,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.testTag("diagnostics_probe_category")
                        )
                        if (metaParts.isNotBlank()) {
                            Text(
                                text = metaParts,
                                color = semantic.textMuted,
                                style = YuzinTheme.typography.technical
                            )
                        }
                    }
                    if (messageText.isNotBlank()) {
                        Text(
                            text = messageText,
                            color = MaterialTheme.colorScheme.onSurface,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.testTag("diagnostics_live_probe_result")
                        )
                    }
                    Text(
                        text = "Guidance: $guidanceText",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.testTag("diagnostics_probe_guidance")
                    )
                }
            }
        }

        if (voiceProbeStatus != null && voiceProbeStatus.message.isNotBlank()) {
            Text(
                text = "Voice Test: ${voiceProbeStatus.message}",
                color = if (voiceProbeStatus.phase == TestButtonPhase.ERROR) semantic.error else MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 4.dp))

        if (diagnostics.checks.isNotEmpty()) {
            Text(
                text = "8-Check Readiness Matrix",
                color = MaterialTheme.colorScheme.onSurface,
                style = MaterialTheme.typography.titleSmall
            )
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                diagnostics.checks.forEach { check ->
                    val badgeColor = when (check.status) {
                        DiagnosticCheckStatus.HEALTHY -> semantic.success
                        DiagnosticCheckStatus.WARNING -> semantic.warning
                        DiagnosticCheckStatus.ACTION_REQUIRED -> semantic.error
                        DiagnosticCheckStatus.INFO -> MaterialTheme.colorScheme.primary
                    }
                    Surface(
                        shape = YuzinComponentShapes.Chip,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(0.5.dp, badgeColor.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("diagnostic_check_${check.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(YuzinTheme.spacing.sm),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = check.title,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    style = MaterialTheme.typography.labelLarge
                                )
                                YuzinBadge(
                                    label = check.status.name.replace('_', ' '),
                                    containerColor = badgeColor.copy(alpha = 0.14f),
                                    contentColor = badgeColor
                                )
                            }
                            Text(
                                text = check.summary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall
                            )
                            if (check.guidance.isNotBlank()) {
                                Text(
                                    text = check.guidance,
                                    color = semantic.textMuted,
                                    style = YuzinTheme.typography.technical
                                )
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, modifier = Modifier.padding(vertical = 4.dp))
        }

        DiagnosticStatusLine(
            label = "Last Error Snapshot",
            value = "${diagnostics.lastErrorCategory} ($errorTimeFormatted)"
        )

        OutlinedButton(
            onClick = onCopyReport,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("copy_safe_diagnostics_btn"),
            shape = YuzinComponentShapes.Chip,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Copy Diagnostics Report (Redacted)", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
fun PersonalAssistantDiagnosticsCard(
    pendingCount: Int,
    overdueCount: Int,
    goalsCount: Int,
    proactiveEnabled: Boolean,
    conflictsCount: Int,
    duplicatesPrevented: Int,
    roomPreservedV16: Boolean,
    modifier: Modifier = Modifier
) {
    YuzinSurfaceCard(
        modifier = modifier.testTag("diagnostics_personal_assistant_card")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Personal Assistant Intelligence",
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Tasks, daily planning, goals, and opt-in proactive guardrails.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            YuzinBadge(
                label = if (roomPreservedV16) "ROOM v16" else "CHECK SCHEMA",
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        DiagnosticStatusLine("Active / Overdue Tasks", "$pendingCount active • $overdueCount overdue")
        DiagnosticStatusLine("Active Personal Goals", "$goalsCount goals")
        DiagnosticStatusLine("Plan Conflicts Detected", "$conflictsCount overlapping item(s)")
        DiagnosticStatusLine("Duplicates Prevented", "$duplicatesPrevented prevented")
        DiagnosticStatusLine("Proactive Nudges", if (proactiveEnabled) "OPT-IN ENABLED" else "DISABLED (CONSERVATIVE)")
        DiagnosticStatusLine("Background AI Jobs", "DISABLED (on-demand only)")
        DiagnosticStatusLine("External Calendar Sync", "NOT CONNECTED (local reminders only)")
    }
}

@Composable
fun DiagnosticStatusLine(label: String, value: String) {
    Column(modifier = Modifier.padding(vertical = 2.dp)) {
        Text(
            text = label,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold
        )
        Text(
            text = value,
            color = MaterialTheme.colorScheme.onSurface,
            style = YuzinTheme.typography.technical
        )
    }
}
