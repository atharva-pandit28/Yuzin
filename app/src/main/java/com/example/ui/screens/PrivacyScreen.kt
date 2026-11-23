package com.example.ui.screens

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.AccountDeletionState
import com.example.data.model.AuthState
import com.example.ui.theme.*
import com.example.ui.viewmodel.YuzinViewModel
import kotlinx.coroutines.launch

private tailrec fun Context.findActivityForAuth(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityForAuth()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onNavigateToSignIn: () -> Unit = {}
) {
    val context = LocalContext.current
    val activityContext = remember(context) { context.findActivityForAuth() ?: context }
    val scope = rememberCoroutineScope()

    val userProfile by viewModel.userProfile.collectAsState()
    val memories by viewModel.memories.collectAsState()
    val followUps by viewModel.allFollowUps.collectAsState()
    val authState by viewModel.authState.collectAsState()
    val syncSummary by viewModel.syncSummary.collectAsState()
    val connectedDevices by viewModel.connectedDevices.collectAsState()
    val conflicts by viewModel.syncConflicts.collectAsState()
    val isNetworkOnline by viewModel.isNetworkOnline.collectAsState()
    val accountStatusMessage by viewModel.accountStatusMessage.collectAsState()
    val accountDeletionState by viewModel.accountDeletionState.collectAsState()
    val safeDiagnostics by viewModel.safeDiagnostics.collectAsState()
    val aiUsage by viewModel.aiUsageSnapshot.collectAsState()
    val liveProbeStatus by viewModel.liveProbeStatus.collectAsState()
    val buttonTestStatuses by viewModel.buttonTestStatuses.collectAsState()

    LaunchedEffect(Unit) {
        viewModel.refreshSafeDiagnostics()
    }

    val scrollState = rememberScrollState()
    val colors = LocalYuzinColors.current

    var showPurgeConfirm by remember { mutableStateOf(false) }
    var showConflictsDialog by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = colors.surface),
                title = {
                    Text("Settings & Privacy", color = colors.textPrimary, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = colors.textPrimary)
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
        ) {
            // Account & Multi-Device Cloud Sync Section (Phase 13)
            AccountAndSyncSection(
                authState = authState,
                syncSummary = syncSummary,
                connectedDevices = connectedDevices,
                conflicts = conflicts,
                accountStatusMessage = accountStatusMessage,
                isNetworkOnline = isNetworkOnline,
                onSignInWithGoogle = { viewModel.signInWithGoogle(activityContext) },
                onSyncNow = { viewModel.syncCloudNow() },
                onReviewGuestMigration = { viewModel.triggerManualGuestMigrationReview() },
                onReviewConflicts = { showConflictsDialog = true },
                onRemoveDevice = { deviceId -> viewModel.removeConnectedDevice(deviceId) },
                onExportAccountJson = {
                    scope.launch {
                        val json = viewModel.exportAccountDataJson()
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("Yuzin Account Archive", json))
                        Toast.makeText(context, "Exported account archive JSON to clipboard", Toast.LENGTH_SHORT).show()
                    }
                },
                onRequestSignOut = { showSignOutConfirm = true },
                onRequestDeleteAccount = {
                    viewModel.resetAccountDeletionState()
                    showDeleteAccountDialog = true
                },
                onDismissStatusMessage = { viewModel.clearAccountStatusMessage() },
                onOpenSignInScreen = onNavigateToSignIn
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Theme Mode Selection
            Text("Interface Appearance", color = colors.primary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(4.dp))
            Text("Select between clean bright surfaces or deep charcoal aesthetic.", color = colors.textSecondary, fontSize = 12.sp)
            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val themes = listOf(
                        "SYSTEM" to "System Auto",
                        "DARK" to "Deep Charcoal",
                        "LIGHT" to "Clean Light"
                    )
                    themes.forEach { (mode, label) ->
                        val isSelected = userProfile.themeMode.equals(mode, ignoreCase = true)
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (isSelected) colors.primary else colors.surfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { viewModel.setThemeMode(mode) }
                                .testTag("theme_btn_$mode"),
                            border = BorderStroke(
                                0.5.dp,
                                if (isSelected) colors.primary else colors.outline
                            )
                        ) {
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) (if (colors.isDark) Color(0xFF001F29) else Color.White) else colors.textSecondary,
                                modifier = Modifier.padding(vertical = 10.dp),
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            // Privacy & Sync Architecture Guarantee
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = colors.surface,
                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Default.Security, contentDescription = null, tint = colors.primary, modifier = Modifier.size(24.dp))
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (authState is AuthState.SignedIn) "Private Account Sync + Local Cache" else "100% Local-First Guest Mode",
                            color = colors.primary,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = if (authState is AuthState.SignedIn) {
                                "Your data is stored locally in Room for offline use and synced strictly under your authenticated Firebase user ID with owner-only security rules."
                            } else {
                                "In Guest mode, conversations, memories, notes, tasks, and reminders stay solely on your device in a local Room SQLite database."
                            },
                            color = colors.textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text("Data Management", color = colors.primary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Spacer(modifier = Modifier.height(10.dp))

            // Export Memories
            OutlinedButton(
                onClick = {
                    val formatted = memories.joinToString("\n\n") {
                        "[${it.category}] (${it.confidence})\n${it.content}\nSource: ${it.sourceContext}"
                    }
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Yuzin Memories Export", formatted))
                    Toast.makeText(context, "Exported ${memories.size} memories to clipboard", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("export_data_btn"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.primary),
                border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                    brush = androidx.compose.ui.graphics.SolidColor(colors.primary.copy(alpha = 0.5f))
                )
            ) {
                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Export All Learned Memories", fontSize = 13.sp)
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Clear Proactive Follow-ups
            OutlinedButton(
                onClick = {
                    viewModel.clearAllFollowUps()
                    Toast.makeText(context, "Cleared proactive follow-ups", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("clear_followups_btn"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.textPrimary)
            ) {
                Icon(Icons.Default.EventBusy, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Clear Proactive Follow-ups (${followUps.size})", fontSize = 13.sp)
            }

            Spacer(modifier = Modifier.height(20.dp))

            // AI Intelligence & Usage Budget Controls (Phase 18)
            AiBudgetAndTelemetrySection(
                usage = aiUsage,
                onSelectBudgetMode = { mode ->
                    viewModel.setAiBudgetPolicy(mode, aiUsage.allowDeepBlazeModel)
                },
                onToggleDeepBlazeModel = { enabled ->
                    viewModel.setAiBudgetPolicy(aiUsage.budgetMode, enabled)
                },
                onResetCounters = {
                    viewModel.resetAiUsageStats()
                    Toast.makeText(context, "AI usage counters reset", Toast.LENGTH_SHORT).show()
                }
            )

            Spacer(modifier = Modifier.height(20.dp))

            // Privacy-Safe Device Diagnostics (Phase 16 & 22)
            SafeDiagnosticsSection(
                diagnostics = safeDiagnostics,
                liveProbeStatus = liveProbeStatus,
                voiceProbeStatus = buttonTestStatuses["onboarding_preview"],
                onRefresh = {
                    viewModel.refreshSafeDiagnostics()
                    Toast.makeText(context, "Diagnostics refreshed", Toast.LENGTH_SHORT).show()
                },
                onTestLiveGemini = { viewModel.testLiveGeminiConnectivity() },
                onTestVoice = { viewModel.testVoice() },
                onCopyReport = {
                    val report = viewModel.buildSafeDiagnosticsReport()
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("Yuzin Safe Diagnostics", report))
                    Toast.makeText(context, "Copied privacy-safe diagnostics report", Toast.LENGTH_SHORT).show()
                }
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Clear All Local Data for Current Owner
            Button(
                onClick = { showPurgeConfirm = true },
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("purge_data_btn"),
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = StateError.copy(alpha = 0.85f), contentColor = Color.White)
            ) {
                Icon(Icons.Default.DeleteForever, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Clear Local Data & Memories", fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }

        // Purge confirmation dialog
        if (showPurgeConfirm) {
            AlertDialog(
                onDismissRequest = { showPurgeConfirm = false },
                title = { Text("Erase Local Data?", color = colors.textPrimary, fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        "This will permanently clear local chat history, learned memories, notes, tasks, and scheduled reminders for the active profile on this device.",
                        color = colors.textSecondary,
                        fontSize = 13.sp
                    )
                },
                confirmButton = {
                    Button(
                        onClick = {
                            viewModel.clearAllData()
                            showPurgeConfirm = false
                            Toast.makeText(context, "Local data cleared", Toast.LENGTH_SHORT).show()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = StateError)
                    ) {
                        Text("Erase Local Data", color = Color.White)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showPurgeConfirm = false }) {
                        Text("Cancel", color = colors.textMuted)
                    }
                },
                containerColor = colors.surface
            )
        }

        if (showConflictsDialog) {
            SyncConflictsDialog(
                conflicts = conflicts,
                onResolveConflict = { conflict, choice ->
                    viewModel.resolveSyncConflict(conflict, choice)
                },
                onDismiss = { showConflictsDialog = false }
            )
        }

        if (showSignOutConfirm) {
            SignOutConfirmDialog(
                onConfirmSignOut = { clearCache ->
                    showSignOutConfirm = false
                    viewModel.signOut(clearCachedAccountCopy = clearCache)
                },
                onDismiss = { showSignOutConfirm = false }
            )
        }

        if (showDeleteAccountDialog) {
            val signedInEmail = (authState as? AuthState.SignedIn)?.email.orEmpty()
            AccountDeletionDialog(
                deletionState = accountDeletionState,
                userEmail = signedInEmail,
                onConfirmDelete = { viewModel.deleteAccountAndData(activityContext) },
                onReauthenticateAndRetry = { viewModel.deleteAccountAndData(activityContext) },
                onDismiss = {
                    showDeleteAccountDialog = false
                    if (accountDeletionState is AccountDeletionState.Completed) {
                        viewModel.resetAccountDeletionState()
                    }
                }
            )
        }
    }
}

@Composable
private fun SafeDiagnosticsSection(
    diagnostics: com.example.util.SafeDiagnosticsSnapshot,
    liveProbeStatus: com.example.ui.viewmodel.ButtonTestStatus,
    voiceProbeStatus: com.example.ui.viewmodel.ButtonTestStatus?,
    onRefresh: () -> Unit,
    onTestLiveGemini: () -> Unit,
    onTestVoice: () -> Unit,
    onCopyReport: () -> Unit
) {
    val colors = LocalYuzinColors.current
    val errorTimeFormatted = remember(diagnostics.lastErrorTimestampMillis) {
        diagnostics.lastErrorTimestampMillis?.let { ts ->
            java.text.SimpleDateFormat("MMM d, HH:mm:ss", java.util.Locale.getDefault()).format(java.util.Date(ts))
        } ?: "None recorded"
    }

    Text("Device Diagnostics (Privacy-Safe)", color = colors.primary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        "Inspect runtime health on-device without exposing chat messages, contacts, phone numbers, UIDs, or API keys.",
        color = colors.textSecondary,
        fontSize = 12.sp
    )
    Spacer(modifier = Modifier.height(8.dp))

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("safe_diagnostics_card"),
        shape = RoundedCornerShape(12.dp),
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
                    "System Health Snapshot",
                    color = colors.textPrimary,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("refresh_safe_diagnostics_btn")
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "Refresh Diagnostics", tint = colors.primary, modifier = Modifier.size(18.dp))
                }
            }

            HorizontalDivider(color = colors.outline, modifier = Modifier.padding(vertical = 6.dp))

            if (diagnostics.checks.isNotEmpty()) {
                Text("8-Check Readiness Matrix", color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    diagnostics.checks.forEach { check ->
                        val badgeColor = when (check.status) {
                            com.example.util.DiagnosticCheckStatus.HEALTHY -> YuzinSuccess
                            com.example.util.DiagnosticCheckStatus.WARNING -> YuzinWarning
                            com.example.util.DiagnosticCheckStatus.ACTION_REQUIRED -> StateError
                            com.example.util.DiagnosticCheckStatus.INFO -> colors.primary
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = colors.surfaceVariant,
                            border = BorderStroke(0.5.dp, badgeColor.copy(alpha = 0.45f)),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("diagnostic_check_${check.id}")
                        ) {
                            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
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
                                    Text(text = check.guidance, color = colors.textMuted, fontSize = 10.sp, lineHeight = 14.sp)
                                }
                            }
                        }
                    }
                }
                HorizontalDivider(color = colors.outline, modifier = Modifier.padding(vertical = 8.dp))
            }

            // Interactive Live Gemini & Voice Probes
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onTestLiveGemini,
                    enabled = liveProbeStatus.phase != com.example.ui.viewmodel.TestButtonPhase.REQUESTING,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("diagnostics_test_gemini_btn"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = if (liveProbeStatus.phase == com.example.ui.viewmodel.TestButtonPhase.REQUESTING) {
                            "Probing…"
                        } else {
                            "Test Live Gemini"
                        },
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                OutlinedButton(
                    onClick = onTestVoice,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("diagnostics_test_voice_btn"),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Test Voice", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            if (liveProbeStatus.message.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Live Probe: ${liveProbeStatus.message}",
                    color = if (liveProbeStatus.phase == com.example.ui.viewmodel.TestButtonPhase.ERROR) StateError else colors.primary,
                    fontSize = 11.sp,
                    modifier = Modifier.testTag("diagnostics_live_probe_result")
                )
            }
            if (voiceProbeStatus != null && voiceProbeStatus.message.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Voice Test: ${voiceProbeStatus.message}",
                    color = if (voiceProbeStatus.phase == com.example.ui.viewmodel.TestButtonPhase.ERROR) StateError else colors.textSecondary,
                    fontSize = 11.sp
                )
            }

            HorizontalDivider(color = colors.outline, modifier = Modifier.padding(vertical = 8.dp))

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
                value = "Speech=${diagnostics.voiceSpeechState} • Wake=${diagnostics.wakeServiceStatus} • TTS=${diagnostics.ttsEngineMode} (${diagnostics.ttsQualityLabel})"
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
                Text("Copy Privacy-Safe Diagnostics Report", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun AiBudgetAndTelemetrySection(
    usage: com.example.domain.ai.AiUsageSnapshot,
    onSelectBudgetMode: (com.example.domain.ai.AiBudgetMode) -> Unit,
    onToggleDeepBlazeModel: (Boolean) -> Unit,
    onResetCounters: () -> Unit
) {
    val colors = LocalYuzinColors.current
    Text("AI Intelligence & Usage Budget", color = colors.primary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        "Controls model routing efficiency, token caps, and smart caching locally per account.",
        color = colors.textSecondary,
        fontSize = 12.sp
    )
    Spacer(modifier = Modifier.height(8.dp))

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ai_budget_card"),
        shape = RoundedCornerShape(12.dp),
        color = colors.surface,
        border = BorderStroke(1.dp, colors.outline)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                com.example.domain.ai.AiBudgetMode.entries.forEach { mode ->
                    val isSelected = usage.budgetMode == mode
                    val shortLabel = when (mode) {
                        com.example.domain.ai.AiBudgetMode.ECONOMY -> "Economy"
                        com.example.domain.ai.AiBudgetMode.BALANCED -> "Balanced"
                        com.example.domain.ai.AiBudgetMode.HIGH -> "High"
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (isSelected) colors.primary else colors.surfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectBudgetMode(mode) }
                            .testTag("ai_budget_btn_${mode.name}"),
                        border = BorderStroke(
                            0.5.dp,
                            if (isSelected) colors.primary else colors.outline
                        )
                    ) {
                        Text(
                            text = shortLabel,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) (if (colors.isDark) Color(0xFF001F29) else Color.White) else colors.textSecondary,
                            modifier = Modifier.padding(vertical = 10.dp),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            LinearProgressIndicator(
                progress = { usage.dailyUsageRatio.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(3.dp)),
                color = if (usage.isHardBudgetExceeded) StateError else colors.primary,
                trackColor = colors.surfaceVariant
            )

            Spacer(modifier = Modifier.height(8.dp))

            DiagnosticStatusLine(
                label = "Daily & Monthly Usage",
                value = "Today: ${usage.todayTokens}/${usage.budgetMode.dailyTokenLimit} tokens (${usage.todayRequests} calls, ${usage.cacheHitsToday} cache hits) • Month: ${usage.monthlyTokens} tokens"
            )
            DiagnosticStatusLine(
                label = "Last Model & Route",
                value = "${usage.lastModelUsed} • ${usage.lastTaskCategory} (${usage.lastLatencyMs} ms)"
            )
            DiagnosticStatusLine(
                label = "Live Research Metrics",
                value = "Searches=${usage.researchCallsToday} • Verified=${usage.groundedTurnsToday} • Ungrounded Fallbacks=${usage.searchFallbacksToday}"
            )

            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                    Text(
                        "Deep STEM Tier (gemini-4-argon)",
                        color = colors.textPrimary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Requires Firebase Blaze billing. Leave OFF for free Spark tier (uses gemini-3.8-flash).",
                        color = colors.textMuted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp
                    )
                }
                Switch(
                    checked = usage.allowDeepBlazeModel,
                    onCheckedChange = onToggleDeepBlazeModel,
                    modifier = Modifier.testTag("toggle_deep_blaze_model")
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            TextButton(
                onClick = onResetCounters,
                modifier = Modifier.align(Alignment.End).testTag("reset_ai_usage_btn")
            ) {
                Text("Reset Token Counters", fontSize = 12.sp, color = colors.primary)
            }
        }
    }
}

@Composable
private fun DiagnosticStatusLine(label: String, value: String) {
    val colors = LocalYuzinColors.current
    Column(modifier = Modifier.padding(vertical = 3.dp)) {
        Text(text = label, color = colors.textMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Text(text = value, color = colors.textSecondary, fontSize = 12.sp, lineHeight = 16.sp)
    }
}
