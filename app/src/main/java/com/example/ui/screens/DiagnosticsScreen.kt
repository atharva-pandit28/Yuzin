package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AuthState
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiDiagnosticCode
import com.example.ui.theme.*
import com.example.ui.viewmodel.ButtonTestStatus
import com.example.ui.viewmodel.TestButtonPhase
import com.example.ui.viewmodel.YuzinViewModel
import com.example.util.DiagnosticCheckStatus
import com.example.util.SafeDiagnosticsSnapshot

/**
 * Dedicated AI Connectivity & Diagnostics screen accessible directly from Settings
 * and from the Chat status indicator. Operates fully in Guest mode without requiring sign-in.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiagnosticsScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onNavigateToSignIn: () -> Unit = {}
) {
    val context = LocalContext.current
    val colors = LocalYuzinColors.current
    val scrollState = rememberScrollState()

    val authState by viewModel.authState.collectAsState()
    val safeDiagnostics by viewModel.safeDiagnostics.collectAsState()
    val liveProbeStatus by viewModel.liveProbeStatus.collectAsState()
    val micRecognitionProbeStatus by viewModel.micRecognitionProbeStatus.collectAsState()
    val latestDiagnostic by viewModel.latestDiagnostic.collectAsState()
    val buttonTestStatuses by viewModel.buttonTestStatuses.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.refreshSafeDiagnostics()
    }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
                title = {
                    Text(
                        text = "AI Connectivity & Diagnostics",
                        color = colors.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        modifier = Modifier.testTag("diagnostics_screen_title")
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("diagnostics_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back to Settings",
                            tint = colors.textPrimary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(scrollState)
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .windowInsetsPadding(WindowInsets.navigationBars)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("diagnostics_guest_banner")
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (authState is AuthState.SignedIn) Icons.Default.VerifiedUser else Icons.Default.Shield,
                        contentDescription = null,
                        tint = colors.primary,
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
                            color = colors.textPrimary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Runs genuine Firebase AI Logic connectivity verification and on-device checks without exposing messages, emails, UIDs, or keys.",
                            color = colors.textSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                    if (authState !is AuthState.SignedIn) {
                        TextButton(
                            onClick = onNavigateToSignIn,
                            modifier = Modifier.testTag("diagnostics_signin_shortcut_btn")
                        ) {
                            Text("Sign In", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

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
        }
    }
}

/**
 * Single shared privacy-safe diagnostics panel used by both DiagnosticsScreen and Settings.
 */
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
    val colors = LocalYuzinColors.current
    val errorTimeFormatted = remember(diagnostics.lastErrorTimestampMillis) {
        diagnostics.lastErrorTimestampMillis?.let { ts ->
            java.text.SimpleDateFormat("MMM d, HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(ts))
        } ?: "None recorded"
    }

    Text(
        text = "AI Connectivity & Device Diagnostics",
        color = colors.primary,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold
    )
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = "Inspect all 8 readiness checks and run a live Firebase AI Logic connectivity probe with zero PII or secret exposure.",
        color = colors.textSecondary,
        fontSize = 12.sp
    )
    Spacer(modifier = Modifier.height(10.dp))

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("safe_diagnostics_card"),
        shape = RoundedCornerShape(14.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "System Health Snapshot",
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp
                )
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("refresh_safe_diagnostics_btn")
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Refresh Diagnostics",
                        tint = colors.primary,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            // Prominent Primary Action: Genuine Live Gemini Connectivity Probe
            Button(
                onClick = onTestLiveGemini,
                enabled = liveProbeStatus.phase != TestButtonPhase.REQUESTING,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("diagnostics_test_gemini_btn"),
                shape = RoundedCornerShape(12.dp),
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
                    Text("PROBING LIVE GEMINI…", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("TEST LIVE GEMINI", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onTestVoice,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("diagnostics_test_voice_btn"),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Default.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Test Voice Output", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }

            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = onTestMicRecognition,
                enabled = micRecognitionProbeStatus?.phase != TestButtonPhase.REQUESTING,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("diagnostics_test_mic_recognition_btn"),
                shape = RoundedCornerShape(10.dp)
            ) {
                Icon(Icons.Default.Mic, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (micRecognitionProbeStatus?.phase == TestButtonPhase.REQUESTING) {
                        "Listening for Diagnostic Words…"
                    } else {
                        "Test Mic & Speech Recognition"
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (micRecognitionProbeStatus != null && micRecognitionProbeStatus.message.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Mic Recognition Test: ${micRecognitionProbeStatus.message}",
                    color = when (micRecognitionProbeStatus.phase) {
                        TestButtonPhase.DONE -> YuzinTheme.colors.success
                        TestButtonPhase.ERROR -> YuzinTheme.colors.error
                        else -> MaterialTheme.colorScheme.primary
                    },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.testTag("diagnostics_mic_probe_result")
                )
            }

            // Live Probe Result & Failure Category Card
            val activeDiag = latestDiagnostic
            if (liveProbeStatus.message.isNotBlank() ||
                (activeDiag != null && activeDiag.code != AiDiagnosticCode.OFFLINE_LOCAL_MODE)
            ) {
                Spacer(modifier = Modifier.height(10.dp))
                val isSuccess = (liveProbeStatus.phase == TestButtonPhase.DONE) ||
                    (liveProbeStatus.phase == TestButtonPhase.IDLE && activeDiag?.isLiveVerified == true)
                val isRequesting = liveProbeStatus.phase == TestButtonPhase.REQUESTING
                val semantic = YuzinTheme.colors
                val accentColor = when {
                    isRequesting -> semantic.primary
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
                    shape = RoundedCornerShape(10.dp),
                    color = accentColor.copy(alpha = 0.12f),
                    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("diagnostics_live_probe_card")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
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
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.testTag("diagnostics_probe_category")
                            )
                            if (metaParts.isNotBlank()) {
                                Text(
                                    text = metaParts,
                                    color = colors.textMuted,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                        if (messageText.isNotBlank()) {
                            Text(
                                text = messageText,
                                color = colors.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.testTag("diagnostics_live_probe_result")
                            )
                        }
                        Text(
                            text = "Guidance: $guidanceText",
                            color = colors.textSecondary,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                            modifier = Modifier.testTag("diagnostics_probe_guidance")
                        )
                    }
                }
            }

            if (voiceProbeStatus != null && voiceProbeStatus.message.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Voice Test: ${voiceProbeStatus.message}",
                    color = if (voiceProbeStatus.phase == TestButtonPhase.ERROR) YuzinTheme.colors.error else colors.textSecondary,
                    fontSize = 11.sp
                )
            }

            HorizontalDivider(color = colors.outline, modifier = Modifier.padding(vertical = 10.dp))

            if (diagnostics.checks.isNotEmpty()) {
                Text(
                    text = "8-Check Readiness Matrix",
                    color = colors.textPrimary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    diagnostics.checks.forEach { check ->
                        val badgeColor = when (check.status) {
                            DiagnosticCheckStatus.HEALTHY -> YuzinTheme.colors.success
                            DiagnosticCheckStatus.WARNING -> YuzinTheme.colors.warning
                            DiagnosticCheckStatus.ACTION_REQUIRED -> YuzinTheme.colors.error
                            DiagnosticCheckStatus.INFO -> MaterialTheme.colorScheme.primary
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colors.surfaceVariant,
                            border = BorderStroke(0.5.dp, badgeColor.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("diagnostic_check_${check.id}")
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = check.title,
                                        color = colors.textPrimary,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = check.status.name.replace('_', ' '),
                                        color = badgeColor,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Text(text = check.summary, color = colors.textSecondary, fontSize = 11.sp)
                                if (check.guidance.isNotBlank()) {
                                    Text(
                                        text = check.guidance,
                                        color = colors.textMuted,
                                        fontSize = 10.sp,
                                        lineHeight = 14.sp
                                    )
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = colors.outline, modifier = Modifier.padding(vertical = 10.dp))
            }

            DiagnosticStatusLine(
                label = "App & OS",
                value = "v${diagnostics.appVersionName} (${diagnostics.appVersionCode}, ${diagnostics.buildType}) • Android ${diagnostics.androidRelease} (API ${diagnostics.androidSdkInt})"
            )
            DiagnosticStatusLine(
                label = "Permissions",
                value = "Mic=${if (diagnostics.recordAudioGranted) "OK" else "No"} • Notify=${if (diagnostics.postNotificationsGranted && diagnostics.osNotificationsEnabled) "OK" else "Blocked"} • Contacts=${if (diagnostics.readContactsGranted) "OK" else "No"} • ExactAlarm=${if (diagnostics.canScheduleExactAlarms) "OK" else "No"}"
            )
            DiagnosticStatusLine(
                label = "Voice & Wake",
                value = "State=${diagnostics.voicePipelineState} • Provider=${diagnostics.recognitionProvider} • OnDevice=${if (diagnostics.onDeviceRecognitionAvailable) "Yes" else "No"} • Ok=${diagnostics.recognitionSuccessCount}/${diagnostics.recognitionAttemptCount} • Lang=${diagnostics.selectedRecognitionLanguage} • Wake=${diagnostics.wakeServiceStatus} • TTS=${diagnostics.ttsEngineMode} (Speaking=${diagnostics.ttsSpeakingState}, Focus=${diagnostics.audioFocusState})"
            )
            DiagnosticStatusLine(
                label = "Reminders",
                value = "Pending=${diagnostics.pendingRemindersCount} • Timers=${diagnostics.activeTimersCount} • Spoken=${if (diagnostics.spokenRemindersEnabled) "On" else "Off"} • Notifications=${if (diagnostics.globalNotificationsPaused) "Paused" else if (diagnostics.reminderNotificationsEnabled) "Active" else "Off"}"
            )
            DiagnosticStatusLine(
                label = "Firebase & App Check",
                value = "Init=${if (diagnostics.firebaseInitialized) "Ready" else "Deferred"} • Provider=${diagnostics.appCheckProvider} (${diagnostics.appCheckTokenSource}) • Auth=${diagnostics.authMode}"
            )
            DiagnosticStatusLine(
                label = "AI Engine",
                value = "${diagnostics.aiConnectionStatus} • Online=${diagnostics.isNetworkOnline} • Model=${diagnostics.aiLastModelUsed} (${diagnostics.aiLastTaskCategory})"
            )
            DiagnosticStatusLine(
                label = "AI Budget & Tokens",
                value = "${diagnostics.aiBudgetMode} • Today=${diagnostics.aiTodayTokens} • Month=${diagnostics.aiMonthlyTokens} • CacheHits=${diagnostics.aiCacheHitsToday}"
            )
            DiagnosticStatusLine(
                label = "Research Grounding",
                value = "Calls=${diagnostics.aiResearchCallsToday} • Verified=${diagnostics.aiGroundedTurnsToday} • Fallbacks=${diagnostics.aiSearchFallbacksToday}"
            )
            DiagnosticStatusLine(
                label = "Cloud Sync Queue",
                value = "${diagnostics.syncState} • Pending=${diagnostics.pendingSyncChangesCount} • Conflicts=${diagnostics.syncConflictCount}"
            )
            DiagnosticStatusLine(
                label = "Last Error",
                value = "${diagnostics.lastErrorCategory} ($errorTimeFormatted)"
            )

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = onCopyReport,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("copy_safe_diagnostics_btn"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.primary),
                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f))
            ) {
                Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Copy Diagnostics Report (Redacted)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun DiagnosticStatusLine(label: String, value: String) {
    val colors = LocalYuzinColors.current
    Column(modifier = Modifier.padding(vertical = 3.dp)) {
        Text(text = label, color = colors.textMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Text(text = value, color = colors.textSecondary, fontSize = 12.sp, lineHeight = 16.sp)
    }
}
