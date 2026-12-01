package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.core.app.ActivityCompat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ConversationMessage
import com.example.data.model.ScheduledReminder
import com.example.domain.ai.AiDiagnostic
import com.example.domain.ai.AiDiagnosticCode
import com.example.domain.contacts.ContactLookupService
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.UnifiedConversationTurnPhase
import com.example.domain.speech.VoiceConversationUiState
import com.example.domain.training.behaviour.FeedbackIssueType
import com.example.domain.training.behaviour.FeedbackRating
import com.example.domain.wake.WakePhraseManager
import com.example.domain.wake.WakeServiceStatus
import com.example.ui.components.OrbState
import com.example.ui.components.StateIndicatorBadge
import com.example.ui.components.YuzinOrb
import com.example.ui.theme.*
import com.example.ui.viewmodel.DueCallReminderPrompt
import com.example.ui.viewmodel.PendingContactResolution
import com.example.ui.viewmodel.YuzinViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    viewModel: YuzinViewModel,
    onNavigateToMemories: () -> Unit,
    onNavigateToPersonality: () -> Unit,
    onNavigateToVoice: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToPrivacy: () -> Unit,
    onNavigateToActions: () -> Unit = {},
    onNavigateToSignIn: () -> Unit = {},
    onNavigateToDiagnostics: () -> Unit = onNavigateToPrivacy
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val listState = rememberLazyListState()
    val colors = LocalYuzinColors.current

    val profile by viewModel.userProfile.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val orbState by viewModel.orbState.collectAsState()
    val speechState by viewModel.speechState.collectAsState()
    val voiceConversationState by viewModel.voiceConversationUiState.collectAsState()
    val liveTranscript by viewModel.liveTranscript.collectAsState()
    val recognizedTranscriptPreview by viewModel.recognizedTranscriptPreview.collectAsState()
    val audioLevel by viewModel.audioLevel.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val micPermissionDeniedPermanently by viewModel.micPermissionDeniedPermanently.collectAsState()
    val isSpeaking by viewModel.isSpeaking.collectAsState()
    val statusNotice by viewModel.ttsService.statusNotice.collectAsState()
    val audioOutputRoute by viewModel.ttsService.audioOutputRoute.collectAsState()
    val wakeStatus by WakePhraseManager.status.collectAsState()
    val pendingContactResolution by viewModel.pendingContactResolution.collectAsState()
    val dueCallReminderPrompt by viewModel.dueCallReminderPrompt.collectAsState()
    val pendingFollowUpSuggestion by viewModel.pendingFollowUpSuggestion.collectAsState()
    val authState by viewModel.authState.collectAsState()
    val syncSummary by viewModel.syncSummary.collectAsState()
    val syncConflicts by viewModel.syncConflicts.collectAsState()
    val isNetworkOnline by viewModel.isNetworkOnline.collectAsState()
    val isThinking by viewModel.isThinking.collectAsState()
    val streamingAssistantText by viewModel.streamingAssistantText.collectAsState()
    val accountStatusMessage by viewModel.accountStatusMessage.collectAsState()
    val latestDiagnostic by viewModel.latestDiagnostic.collectAsState()
    val behaviourTrainingState by viewModel.behaviourTrainingState.collectAsState()
    var feedbackDialogTarget by remember {
        mutableStateOf<Triple<ConversationMessage, String, FeedbackRating>?>(null)
    }

    val coroutineScope = rememberCoroutineScope()
    val inputText by viewModel.composerText.collectAsState()
    val isImeVisible = WindowInsets.isImeVisible
    var hasRequestedMicPermission by rememberSaveable { mutableStateOf(false) }
    var reminderToEditInChat by remember { mutableStateOf<ScheduledReminder?>(null) }
    var showChatConflictsDialog by remember { mutableStateOf(false) }

    val isAutoSpeakEnabled = profile.spokenResponseEnabled &&
        (profile.autoSpeakResponse || profile.voiceConversationEnabled)
    val hasAssistantMessages = remember(messages) {
        messages.any { it.sender == "yuzin" && it.text.isNotBlank() }
    }

    // Contacts permission launcher (requested only when setting or verifying call reminders)
    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.onContactsPermissionResult(isGranted)
    }

    // Audio permission launcher
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        val showRationale = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
        } ?: true
        viewModel.onMicrophonePermissionResult(
            granted = isGranted,
            shouldShowRationale = if (hasRequestedMicPermission) showRationale else true
        )
    }

    val handleMicAction: () -> Unit = {
        val isGranted = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

        if (isGranted) {
            viewModel.clearMicPermissionError()
            viewModel.toggleVoiceInput()
        } else {
            hasRequestedMicPermission = true
            viewModel.onMicrophonePermissionRequested()
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Smart auto-scroll: follow new messages/thinking if near bottom, user just sent a message, or IME opened
    val isNearBottom by remember {
        derivedStateOf {
            val info = listState.layoutInfo
            val total = info.totalItemsCount
            if (total == 0) true
            else {
                val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                lastVisible >= total - 2
            }
        }
    }

    LaunchedEffect(messages.size, isThinking, isImeVisible) {
        if (messages.isNotEmpty()) {
            val lastIsUser = messages.lastOrNull()?.sender == "user"
            if (isNearBottom || lastIsUser || isImeVisible) {
                val targetIndex = (messages.size + if (isThinking) 1 else 0).coerceAtLeast(0)
                listState.animateScrollToItem(targetIndex)
            }
        }
    }

    Scaffold(
        containerColor = colors.background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.surface)
                    .windowInsetsPadding(WindowInsets.statusBars)
            ) {
                // Main Header Row: Title + 48dp Action Buttons
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = profile.aiNickname.ifBlank { "Yuzin" },
                        color = colors.textPrimary,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("app_title_text")
                    )

                    // Action Icons (minimum 48dp accessible hit targets)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val nextTheme = when (profile.themeMode.uppercase()) {
                                    "DARK" -> "LIGHT"
                                    "LIGHT" -> "SYSTEM"
                                    else -> "DARK"
                                }
                                viewModel.setThemeMode(nextTheme)
                                Toast.makeText(context, "Theme: $nextTheme", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("theme_toggle_btn")
                        ) {
                            Icon(
                                imageVector = if (colors.isDark) Icons.Default.LightMode else Icons.Default.DarkMode,
                                contentDescription = "Toggle Theme",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                        IconButton(
                            onClick = { viewModel.startNewChat() },
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("new_chat_button")
                        ) {
                            Icon(Icons.Default.AddComment, contentDescription = "New Chat", tint = colors.textSecondary, modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = onNavigateToHistory,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("history_button")
                        ) {
                            Icon(Icons.Default.History, contentDescription = "History", tint = colors.textSecondary, modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = onNavigateToSignIn,
                            modifier = Modifier
                                .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("chat_account_signin_btn")
                        ) {
                            Icon(
                                imageVector = if (authState is com.example.data.model.AuthState.SignedIn) {
                                    Icons.Default.VerifiedUser
                                } else {
                                    Icons.Default.AccountCircle
                                },
                                contentDescription = if (authState is com.example.data.model.AuthState.SignedIn) {
                                    "Google Account & Sync"
                                } else {
                                    "Sign in with Google"
                                },
                                tint = if (authState is com.example.data.model.AuthState.SignedIn) {
                                    YuzinSuccess
                                } else {
                                    colors.primary
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = onNavigateToPrivacy,
                            modifier = Modifier.minimumInteractiveComponentSize().testTag("settings_button")
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings", tint = colors.textSecondary, modifier = Modifier.size(19.dp))
                        }
                    }
                }

                // Compact Status Strip Row: Wake, Voice Mode, Account/Sync, AI Status
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isWakeActive = wakeStatus == com.example.domain.wake.WakeServiceStatus.LISTENING ||
                        wakeStatus == com.example.domain.wake.WakeServiceStatus.ACTIVATED ||
                        (profile.wakeWordEnabled && profile.backgroundListeningEnabled)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isWakeActive) colors.primary.copy(alpha = 0.15f) else colors.surfaceVariant,
                        border = androidx.compose.foundation.BorderStroke(
                            0.5.dp,
                            if (isWakeActive) colors.primary.copy(alpha = 0.4f) else colors.outline
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onNavigateToVoice() }
                            .testTag("wake_status_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .clip(CircleShape)
                                    .background(if (isWakeActive) colors.primary else colors.textMuted)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(
                                text = if (isWakeActive) "Mic: Active" else "Wake: Off",
                                color = if (isWakeActive) colors.primary else colors.textMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }

                    val isVoiceMode = profile.voiceConversationEnabled
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isVoiceMode) colors.primary.copy(alpha = 0.16f) else colors.surfaceVariant,
                        border = androidx.compose.foundation.BorderStroke(
                            0.5.dp,
                            if (isVoiceMode) colors.primary.copy(alpha = 0.45f) else colors.outline
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                val next = !isVoiceMode
                                viewModel.setVoiceConversationEnabled(next)
                                Toast.makeText(
                                    context,
                                    if (next) "Voice Conversation ON" else "Text Chat Mode (Silent)",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                            .testTag("voice_mode_toggle_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isVoiceMode) Icons.Default.RecordVoiceOver else Icons.AutoMirrored.Filled.VolumeMute,
                                contentDescription = "Toggle Voice Conversation Mode",
                                tint = if (isVoiceMode) colors.primary else colors.textMuted,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isVoiceMode) "Voice: ON" else "Voice: OFF",
                                color = if (isVoiceMode) colors.primary else colors.textMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }

                    val (aiPillLabel, aiPillColor) = when {
                        isThinking -> "AI: Live…" to colors.primary
                        !isNetworkOnline -> "AI: Offline" to YuzinWarning
                        latestDiagnostic == null -> "AI: Ready" to colors.textMuted
                        latestDiagnostic!!.isLiveGemini -> "AI: Live" to YuzinSuccess
                        latestDiagnostic!!.code == AiDiagnosticCode.APP_CHECK_FAILURE -> "AI: App Check" to StateError
                        latestDiagnostic!!.code == AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE -> "AI: Config" to StateError
                        latestDiagnostic!!.code == AiDiagnosticCode.QUOTA_EXCEEDED -> "AI: Rate Limit" to YuzinWarning
                        latestDiagnostic!!.code == AiDiagnosticCode.NETWORK_FAILURE -> "AI: Network" to YuzinWarning
                        latestDiagnostic!!.code == AiDiagnosticCode.REQUEST_TIMEOUT -> "AI: Timeout" to YuzinWarning
                        latestDiagnostic!!.code == AiDiagnosticCode.MODEL_UNAVAILABLE -> "AI: Model Err" to StateError
                        else -> "AI: Local" to YuzinWarning
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = aiPillColor.copy(alpha = 0.14f),
                        border = androidx.compose.foundation.BorderStroke(
                            0.5.dp,
                            aiPillColor.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onNavigateToDiagnostics() }
                            .testTag("chat_ai_status_pill")
                    ) {
                        Text(
                            text = aiPillLabel,
                            color = aiPillColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        )
                    }

                    val syncPillLabel = when {
                        authState !is com.example.data.model.AuthState.SignedIn -> "Guest"
                        syncConflicts.isNotEmpty() -> "Conflict"
                        !isNetworkOnline || syncSummary.state == com.example.data.model.CloudSyncState.OFFLINE -> "Offline"
                        syncSummary.state == com.example.data.model.CloudSyncState.SYNCING -> "Syncing"
                        syncSummary.state == com.example.data.model.CloudSyncState.SYNC_ERROR -> "Sync Err"
                        else -> "Synced"
                    }
                    val syncPillColor = when {
                        syncConflicts.isNotEmpty() -> YuzinWarning
                        authState !is com.example.data.model.AuthState.SignedIn -> colors.textMuted
                        !isNetworkOnline || syncSummary.state == com.example.data.model.CloudSyncState.OFFLINE -> YuzinWarning
                        syncSummary.state == com.example.data.model.CloudSyncState.SYNC_ERROR -> StateError
                        else -> YuzinSuccess
                    }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = syncPillColor.copy(alpha = 0.14f),
                        border = androidx.compose.foundation.BorderStroke(
                            0.5.dp,
                            syncPillColor.copy(alpha = 0.45f)
                        ),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                if (syncConflicts.isNotEmpty()) {
                                    showChatConflictsDialog = true
                                } else {
                                    onNavigateToSignIn()
                                }
                            }
                            .testTag("chat_sync_status_pill")
                    ) {
                        Text(
                            text = syncPillLabel,
                            color = syncPillColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                        )
                    }
                }

                // Three Adaptive Conversation Gears Selector
                ConversationGearSelector(
                    activeGear = profile.conversationGear,
                    onGearSelected = { gear ->
                        viewModel.setConversationGear(gear)
                        Toast.makeText(context, "Switched to $gear Mode", Toast.LENGTH_SHORT).show()
                    }
                )
                HorizontalDivider(color = colors.outline.copy(alpha = 0.4f), thickness = 0.5.dp)
            }
        },
        bottomBar = {
            ChatBottomInputBar(
                inputText = inputText,
                onInputTextChange = { viewModel.updateComposerText(it) },
                onSendMessage = {
                    if (inputText.isNotBlank()) {
                        val toSend = inputText
                        viewModel.updateComposerText("")
                        viewModel.sendMessage(toSend)
                    }
                },
                orbState = orbState,
                speechState = speechState,
                voiceConversationState = voiceConversationState,
                liveTranscript = liveTranscript,
                recognizedTranscriptPreview = recognizedTranscriptPreview,
                isSpeaking = isSpeaking,
                isThinking = isThinking,
                audioOutputRoute = audioOutputRoute,
                onMicClick = handleMicAction,
                onCancelVoiceClick = { viewModel.cancelVoiceInput() },
                onEditRecognizedTranscript = { viewModel.editRecognizedTranscriptInComposer() },
                onDismissRecognizedPreview = { viewModel.clearRecognizedTranscriptPreview() },
                onInterruptClick = { viewModel.interruptSpeaking() },
                onStopGenerationClick = { viewModel.stopAiGeneration() },
                isAutoSpeakEnabled = isAutoSpeakEnabled,
                onToggleVoiceOutput = {
                    val next = !isAutoSpeakEnabled
                    viewModel.toggleAutoSpeakResponse(next)
                    Toast.makeText(
                        context,
                        if (next) "Spoken responses ON" else "Silent text mode",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                hasAssistantMessages = hasAssistantMessages,
                onReplayLastClick = { viewModel.replayLastResponse() }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Notice / Error Banners
            if (errorMessage != null) {
                Surface(
                    color = StateError.copy(alpha = 0.15f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = StateError, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = errorMessage ?: "", color = colors.textPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        if (micPermissionDeniedPermanently) {
                            TextButton(
                                onClick = {
                                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.fromParts("package", context.packageName, null)
                                    }
                                    context.startActivity(intent)
                                },
                                modifier = Modifier.testTag("open_mic_settings_btn")
                            ) {
                                Text("Settings", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                            }
                        } else if (speechState is SpeechRecognitionState.Error) {
                            TextButton(
                                onClick = {
                                    viewModel.clearError()
                                    handleMicAction()
                                },
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("voice_retry_button")
                            ) {
                                Text("Retry", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                            }
                        }
                        IconButton(
                            onClick = { viewModel.clearError() },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss error", tint = colors.textMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            if (syncConflicts.isNotEmpty()) {
                Surface(
                    color = YuzinWarning.copy(alpha = 0.14f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_sync_conflict_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.WarningAmber, contentDescription = null, tint = YuzinWarning, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${syncConflicts.size} cloud sync conflict(s) need your choice",
                            color = colors.textPrimary,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = { showChatConflictsDialog = true },
                            modifier = Modifier.testTag("chat_resolve_conflicts_btn")
                        ) {
                            Text("Review", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                        }
                    }
                }
            }

            if (!accountStatusMessage.isNullOrBlank()) {
                Surface(
                    color = colors.primary.copy(alpha = 0.12f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("chat_account_status_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.AccountCircle, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = accountStatusMessage.orEmpty(), color = colors.textPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = { viewModel.clearAccountStatusMessage() },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dismiss_account_status_btn")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss account notice", tint = colors.textMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            if (statusNotice != null) {
                Surface(
                    color = colors.primary.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(text = statusNotice ?: "", color = colors.textPrimary, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        IconButton(
                            onClick = { viewModel.ttsService.clearStatusNotice() },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss notice", tint = colors.textMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Minimal Orb Hero Bar & Status Indicator (Responsive when keyboard or transcript is active)
            val orbSize = when {
                isImeVisible -> 48.dp
                messages.isNotEmpty() || isThinking -> 56.dp
                else -> 105.dp
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = if (isImeVisible || messages.isNotEmpty() || isThinking) 4.dp else 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    YuzinOrb(
                        state = orbState,
                        size = orbSize,
                        audioLevel = audioLevel,
                        onClick = {
                            if (isSpeaking) {
                                viewModel.interruptSpeaking()
                            } else {
                                handleMicAction()
                            }
                        }
                    )

                    if (!isImeVisible) {
                        Spacer(modifier = Modifier.height(6.dp))
                        StateIndicatorBadge(
                            state = orbState,
                            errorMessage = errorMessage,
                            speechState = speechState
                        )
                    }
                }
            }

            // Section 11: Due Contact-Linked Call Confirmation Card
            dueCallReminderPrompt?.let { duePrompt ->
                DueCallReminderCard(
                    prompt = duePrompt,
                    onCallNow = { viewModel.confirmDueCallNow() },
                    onLater = { viewModel.snoozeDueCallPrompt() },
                    onDismiss = { viewModel.dismissDueCallPrompt() },
                    onEditReminder = { reminderToEditInChat = duePrompt.reminder },
                    onGrantContacts = { contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS) }
                )
            }

            // Section 11: Interactive Contact Permission / Disambiguation / Fallback Card
            pendingContactResolution?.let { pending ->
                PendingContactResolutionCard(
                    pending = pending,
                    onRequestPermission = {
                        if (ContactLookupService.hasContactsPermission(context)) {
                            viewModel.onContactsPermissionResult(true)
                        } else {
                            contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                        }
                    },
                    onSelectCandidate = { viewModel.selectContactCandidate(it) },
                    onSelectPhoneOption = { candidate, option -> viewModel.selectContactPhoneNumber(candidate, option) },
                    onSubmitManualNumber = { viewModel.submitManualContactNumber(it) },
                    onSaveNormalReminder = { viewModel.saveReminderWithoutContact() },
                    onCancel = { viewModel.cancelPendingContactResolution() }
                )
            }

            // Phase 12: User Confirmation Card for Inferred Contextual Follow-Up
            pendingFollowUpSuggestion?.let { suggestion ->
                PendingFollowUpSuggestionCard(
                    candidate = suggestion,
                    onConfirmFollowUp = { viewModel.confirmPendingFollowUpSuggestion() },
                    onMakeReminder = { viewModel.convertPendingFollowUpToReminder() },
                    onDismiss = { viewModel.dismissPendingFollowUpSuggestion() }
                )
            }

            // Quick Prompt Chips
            QuickPromptChips(
                onChipClicked = { prompt ->
                    viewModel.sendMessage(prompt)
                }
            )

            // Conversation transcript
            if (messages.isEmpty() && !isThinking) {
                EmptyConversationState(
                    yuzinName = profile.aiNickname.ifBlank { "Yuzin" },
                    userName = profile.userName.ifBlank { "Friend" },
                    currentGear = profile.conversationGear,
                    onStartPrompt = { viewModel.sendMessage(it) }
                )
            } else {
                val lastAssistantId = remember(messages) {
                    messages.lastOrNull { it.sender == "yuzin" }?.id
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp)
                            .testTag("chat_transcript_list"),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(top = 8.dp, bottom = 20.dp)
                    ) {
                        itemsIndexed(messages, key = { _, message -> message.id }) { index, message ->
                            val isLatestAssistant = message.id == lastAssistantId
                            val isDeviceAction = message.researchStatus == "DEVICE_ACTION"
                            val persistedDiag = remember(message.aiDiagnosticJson) {
                                AiDiagnostic.fromJson(message.aiDiagnosticJson)
                            }
                            val fallbackReason = if (!message.isLiveGemini && !isDeviceAction) {
                                persistedDiag?.takeIf { !it.isLiveGemini }?.summary
                                    ?: if (isLatestAssistant) latestDiagnostic?.takeIf { !it.isLiveGemini }?.summary else null
                            } else null
                            val precedingUserPrompt = remember(messages, index) {
                                (index - 1 downTo 0).firstOrNull { messages[it].sender == "user" }
                                    ?.let { messages[it].text.trim() }
                            }
                            val currentMsgFeedbackRating = remember(behaviourTrainingState.feedbackList, message.id) {
                                behaviourTrainingState.feedbackList.firstOrNull { it.messageId == message.id }?.rating
                            }
                            MessageBubble(
                                message = message,
                                isLatestAssistantMessage = isLatestAssistant,
                                diagnosticHint = fallbackReason,
                                feedbackRating = currentMsgFeedbackRating,
                                onPositiveFeedback = {
                                    viewModel.submitConversationFeedback(
                                        message = message,
                                        userPrompt = precedingUserPrompt.orEmpty(),
                                        rating = FeedbackRating.POSITIVE
                                    )
                                    Toast.makeText(context, "Thanks for the feedback", Toast.LENGTH_SHORT).show()
                                },
                                onNegativeFeedback = {
                                    feedbackDialogTarget = Triple(
                                        message,
                                        precedingUserPrompt.orEmpty(),
                                        FeedbackRating.NEGATIVE
                                    )
                                },
                                onRetry = if (isLatestAssistant && !message.isLiveGemini && !isDeviceAction && !isThinking) {
                                    { viewModel.retryLastPrompt(promptOverride = precedingUserPrompt) }
                                } else null,
                                onReplay = { viewModel.replaySpeech(message.text) },
                                onCopy = {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("Yuzin Message", message.text))
                                    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                        if (isThinking) {
                            item(key = "thinking_placeholder") {
                                ThinkingBubble(
                                    yuzinName = profile.aiNickname.ifBlank { "Yuzin" },
                                    streamingText = streamingAssistantText,
                                    onStop = { viewModel.stopAiGeneration() }
                                )
                            }
                        }
                        item(key = "transcript_bottom_anchor") {
                            Spacer(modifier = Modifier.height(2.dp))
                        }
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = !isNearBottom && messages.isNotEmpty(),
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 12.dp)
                    ) {
                        SmallFloatingActionButton(
                            onClick = {
                                coroutineScope.launch {
                                    val targetIndex = (messages.size + if (isThinking) 1 else 0).coerceAtLeast(0)
                                    listState.animateScrollToItem(targetIndex)
                                }
                            },
                            containerColor = colors.surfaceElevated,
                            contentColor = colors.primary,
                            modifier = Modifier.testTag("jump_to_latest_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ArrowDownward,
                                contentDescription = "Jump to latest message"
                            )
                        }
                    }
                }
            }
        }
    }

    if (showChatConflictsDialog) {
        SyncConflictsDialog(
            conflicts = syncConflicts,
            onResolveConflict = { conflict, choice ->
                viewModel.resolveSyncConflict(conflict, choice)
            },
            onDismiss = { showChatConflictsDialog = false }
        )
    }

    reminderToEditInChat?.let { existing ->
        ReminderEditorDialog(
            existing = existing,
            onDismiss = { reminderToEditInChat = null },
            onConfirm = { title, dueMillis, rule, contactUri, contactName, contactPhone ->
                viewModel.updateReminder(
                    existing.copy(
                        title = title,
                        dueTimeEpochMillis = dueMillis,
                        recurrenceRule = rule,
                        isSnoozed = false,
                        snoozeUntilEpochMillis = null,
                        status = "SCHEDULED",
                        contactLookupUri = contactUri,
                        contactDisplayName = contactName,
                        contactPhoneNumber = contactPhone
                    )
                )
                viewModel.clearDueCallPromptOnly()
                reminderToEditInChat = null
            }
        )
    }

    feedbackDialogTarget?.let { (targetMessage, targetPrompt, initialRating) ->
        ConversationFeedbackDialog(
            initialRating = initialRating,
            onDismiss = { feedbackDialogTarget = null },
            onSubmit = { rating, reasons, correction, note ->
                viewModel.submitConversationFeedback(
                    message = targetMessage,
                    userPrompt = targetPrompt,
                    rating = rating,
                    reasons = reasons,
                    userCorrection = correction,
                    writtenNote = note
                )
                feedbackDialogTarget = null
                Toast.makeText(context, "Feedback saved locally", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@Composable
private fun DueCallReminderCard(
    prompt: DueCallReminderPrompt,
    onCallNow: () -> Unit,
    onLater: () -> Unit,
    onDismiss: () -> Unit,
    onEditReminder: () -> Unit,
    onGrantContacts: () -> Unit
) {
    val colors = LocalYuzinColors.current
    Surface(
        color = colors.surface,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.primary),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("due_call_prompt_card")
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Call, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Time to call ${prompt.displayName}.",
                    color = colors.textPrimary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (prompt.isContactAvailable && !prompt.phoneNumber.isNullOrBlank()) {
                    "Would you like me to call ${prompt.displayName} on ${prompt.phoneNumber}?"
                } else {
                    prompt.unavailableReason ?: "Saved contact or number is no longer available."
                },
                color = colors.textSecondary,
                fontSize = 12.sp
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (prompt.isContactAvailable) {
                    Button(
                        onClick = onCallNow,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                        modifier = Modifier.weight(1f).testTag("due_call_now_btn")
                    ) {
                        Text("Call Now", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = onEditReminder,
                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                        modifier = Modifier.weight(1f).testTag("due_call_edit_btn")
                    ) {
                        Text("Edit Reminder", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    if (prompt.unavailableReason?.contains("permission", ignoreCase = true) == true) {
                        OutlinedButton(onClick = onGrantContacts) {
                            Text("Allow", fontSize = 11.sp)
                        }
                    }
                }
                OutlinedButton(
                    onClick = onLater,
                    modifier = Modifier.testTag("due_call_later_btn")
                ) {
                    Text("Later", fontSize = 12.sp, color = colors.textPrimary)
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("due_call_dismiss_btn")
                ) {
                    Text("Dismiss", fontSize = 12.sp, color = colors.textMuted)
                }
            }
        }
    }
}

@Composable
private fun PendingContactResolutionCard(
    pending: PendingContactResolution,
    onRequestPermission: () -> Unit,
    onSelectCandidate: (com.example.domain.contacts.ContactCandidate) -> Unit,
    onSelectPhoneOption: (com.example.domain.contacts.ContactCandidate, com.example.domain.contacts.ContactPhoneOption) -> Unit,
    onSubmitManualNumber: (String) -> Unit,
    onSaveNormalReminder: () -> Unit,
    onCancel: () -> Unit
) {
    val colors = LocalYuzinColors.current
    var manualPhone by remember(pending) { mutableStateOf("") }

    Surface(
        color = colors.surface,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.secondary),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("pending_contact_resolution_card")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (pending) {
                is PendingContactResolution.AwaitingPermission -> {
                    Text(
                        text = "Contacts Access Needed",
                        color = colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Allow READ_CONTACTS so Yuzin can match \"${pending.queryName}\" locally on your device.",
                        color = colors.textSecondary,
                        fontSize = 12.sp
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onRequestPermission,
                            colors = ButtonDefaults.buttonColors(containerColor = colors.primary),
                            modifier = Modifier.testTag("allow_contacts_permission_btn")
                        ) {
                            Text("Allow Contacts", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = onSaveNormalReminder,
                            modifier = Modifier.testTag("save_without_contact_btn")
                        ) {
                            Text("Normal Reminder", fontSize = 12.sp)
                        }
                        TextButton(onClick = onCancel) {
                            Text("Cancel", fontSize = 12.sp, color = colors.textMuted)
                        }
                    }
                }
                is PendingContactResolution.DisambiguateContact -> {
                    Text(
                        text = "Select contact for \"${pending.queryName}\":",
                        color = colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    pending.candidates.take(5).forEach { candidate ->
                        val preview = candidate.phoneNumbers.firstOrNull()?.phoneNumber ?: "No number"
                        Surface(
                            color = colors.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectCandidate(candidate) }
                                .testTag("contact_candidate_${candidate.contactId}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Person, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${candidate.displayName} • $preview",
                                    color = colors.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = onSaveNormalReminder, modifier = Modifier.testTag("save_without_contact_btn")) {
                            Text("Normal Reminder", fontSize = 11.sp)
                        }
                        TextButton(onClick = onCancel) {
                            Text("Cancel", fontSize = 11.sp, color = colors.textMuted)
                        }
                    }
                }
                is PendingContactResolution.DisambiguateNumber -> {
                    Text(
                        text = "Choose phone number for ${pending.candidate.displayName}:",
                        color = colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    pending.candidate.phoneNumbers.take(5).forEachIndexed { idx, opt ->
                        Surface(
                            color = colors.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectPhoneOption(pending.candidate, opt) }
                                .testTag("contact_phone_option_$idx")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Call, contentDescription = null, tint = colors.primary, modifier = Modifier.size(15.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${opt.label}: ${opt.phoneNumber}",
                                    color = colors.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                    TextButton(onClick = onCancel) {
                        Text("Cancel", fontSize = 11.sp, color = colors.textMuted)
                    }
                }
                is PendingContactResolution.NoMatchChoice -> {
                    Text(
                        text = if (pending.permissionDenied) {
                            "Contacts permission denied for \"${pending.queryName}\""
                        } else {
                            "No contact found for \"${pending.queryName}\""
                        },
                        color = colors.textPrimary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    OutlinedTextField(
                        value = manualPhone,
                        onValueChange = { manualPhone = it },
                        label = { Text("Enter phone number (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("manual_contact_phone_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onSubmitManualNumber(manualPhone) },
                            enabled = ContactLookupService.isValidManualPhoneNumber(manualPhone),
                            modifier = Modifier.testTag("submit_manual_number_btn")
                        ) {
                            Text("Save Number", fontSize = 11.sp)
                        }
                        OutlinedButton(
                            onClick = onSaveNormalReminder,
                            modifier = Modifier.testTag("save_without_contact_btn")
                        ) {
                            Text("Normal Reminder", fontSize = 11.sp)
                        }
                        TextButton(onClick = onCancel) {
                            Text("Cancel", fontSize = 11.sp, color = colors.textMuted)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PendingFollowUpSuggestionCard(
    candidate: com.example.domain.proactive.FollowUpCandidate,
    onConfirmFollowUp: () -> Unit,
    onMakeReminder: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalYuzinColors.current
    val timePreview = remember(candidate.suggestedTimeEpochMillis, candidate.isTimingUnclear) {
        candidate.suggestedTimeEpochMillis?.let { ts ->
            val fmt = SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(Date(ts))
            if (candidate.isTimingUnclear) "Suggested: $fmt (needs your timing)" else "Suggested: $fmt"
        } ?: "Timing needs your confirmation"
    }

    Surface(
        color = colors.surface,
        shape = RoundedCornerShape(12.dp),
        border = androidx.compose.foundation.BorderStroke(1.dp, colors.primary.copy(alpha = 0.65f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("pending_followup_suggestion_card")
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = "Follow-up suggestion",
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = candidate.title,
                    color = colors.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            Text(
                text = candidate.confirmationPrompt,
                color = colors.textSecondary,
                fontSize = 12.sp,
                lineHeight = 17.sp
            )

            Text(
                text = timePreview,
                color = if (candidate.isTimingUnclear) colors.tertiary else colors.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onConfirmFollowUp,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("confirm_followup_btn")
                ) {
                    Text("Save Follow-up", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onMakeReminder,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("convert_followup_reminder_btn")
                ) {
                    Text("Make Reminder", fontSize = 12.sp, color = colors.textPrimary)
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("dismiss_followup_suggestion_btn")
                ) {
                    Text("Dismiss", fontSize = 12.sp, color = colors.textMuted)
                }
            }
        }
    }
}

@Composable
private fun ConversationGearSelector(
    activeGear: String,
    onGearSelected: (String) -> Unit
) {
    val colors = LocalYuzinColors.current
    val gears = listOf(
        "ADAPTIVE" to "Adaptive",
        "FRIEND" to "Friend",
        "ASSISTANT" to "Assistant",
        "DEBATE" to "Debate"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        gears.forEach { (key, label) ->
            val isSelected = activeGear.equals(key, ignoreCase = true)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = if (isSelected) colors.primary else colors.surfaceVariant,
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .clickable { onGearSelected(key) }
                    .testTag("gear_pill_$key"),
                border = androidx.compose.foundation.BorderStroke(
                    0.5.dp,
                    if (isSelected) colors.primary else colors.outline
                )
            ) {
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = if (isSelected) (if (colors.isDark) Color(0xFF001F29) else Color.White) else colors.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun QuickPromptChips(onChipClicked: (String) -> Unit) {
    val colors = LocalYuzinColors.current
    val prompts = listOf(
        "Explain quantum computing simply",
        "How do mRNA vaccines work?",
        "What's on my agenda today?",
        "Tell me a clever joke",
        "Let's explore an interesting idea",
        "Remind me in 10 minutes to stretch"
    )

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(prompts) { prompt ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.surfaceVariant,
                border = androidx.compose.foundation.BorderStroke(0.5.dp, colors.outline),
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onChipClicked(prompt) }
            ) {
                Text(
                    text = prompt,
                    fontSize = 12.sp,
                    color = colors.textSecondary,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
private fun ThinkingBubble(
    yuzinName: String,
    streamingText: String? = null,
    onStop: () -> Unit
) {
    val colors = LocalYuzinColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("thinking_bubble"),
        horizontalAlignment = Alignment.Start
    ) {
        Surface(
            color = colors.surface,
            shape = RoundedCornerShape(
                topStart = 16.dp,
                topEnd = 16.dp,
                bottomStart = 4.dp,
                bottomEnd = 16.dp
            ),
            border = androidx.compose.foundation.BorderStroke(0.5.dp, colors.primary.copy(alpha = 0.4f)),
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            if (!streamingText.isNullOrBlank()) {
                Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 2.dp,
                            color = colors.primary
                        )
                        Text(
                            text = "LIVE GEMINI • STREAMING",
                            color = colors.primary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onStop,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("Stop", color = colors.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = streamingText,
                        color = colors.textPrimary,
                        fontSize = 15.sp,
                        lineHeight = 22.sp,
                        modifier = Modifier.testTag("streaming_assistant_text")
                    )
                }
            } else {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.primary
                    )
                    Text(
                        text = "$yuzinName is thinking…",
                        color = colors.textSecondary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    TextButton(
                        onClick = onStop,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Stop", color = colors.primary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: ConversationMessage,
    isLatestAssistantMessage: Boolean = false,
    diagnosticHint: String? = null,
    feedbackRating: FeedbackRating? = null,
    onPositiveFeedback: () -> Unit = {},
    onNegativeFeedback: () -> Unit = {},
    onRetry: (() -> Unit)? = null,
    onReplay: () -> Unit,
    onCopy: () -> Unit
) {
    val colors = LocalYuzinColors.current
    val isUser = message.sender == "user"
    val timeFormatter = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val formattedTime = remember(message.timestamp) { timeFormatter.format(Date(message.timestamp)) }
    val bubbleContext = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("message_bubble_${message.id}"),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 310.dp)
                .clip(
                    RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (isUser) 16.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 16.dp
                    )
                )
                .background(if (isUser) colors.primary.copy(alpha = if (colors.isDark) 0.25f else 0.15f) else colors.surface)
                .border(
                    0.5.dp,
                    if (isUser) colors.primary.copy(alpha = 0.5f) else colors.outline,
                    RoundedCornerShape(
                        topStart = 16.dp,
                        topEnd = 16.dp,
                        bottomStart = if (isUser) 16.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 16.dp
                    )
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            Column {
                // Knowledge / Engine Source Badges
                if (!isUser && message.isResearched && message.researchStatus == "VERIFIED") {
                    Row(
                        modifier = Modifier
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.primary.copy(alpha = 0.15f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Public, contentDescription = null, tint = colors.primary, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("LIVE GROUNDED", color = colors.primary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                } else if (!isUser && message.isLiveGemini) {
                    val isUnverifiedSearch = message.researchStatus == "NO_RESULTS" || message.researchStatus == "UNAVAILABLE"
                    Row(
                        modifier = Modifier
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.primary.copy(alpha = 0.12f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = colors.primary, modifier = Modifier.size(11.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isUnverifiedSearch) "LIVE GEMINI • UNVERIFIED" else "LIVE GEMINI",
                            color = colors.primary,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else if (!isUser && message.researchStatus == "DEVICE_ACTION") {
                    Row(
                        modifier = Modifier
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.primary.copy(alpha = 0.12f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Bolt, contentDescription = null, tint = colors.primary, modifier = Modifier.size(11.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("ACTION", color = colors.primary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                } else if (!isUser && !message.isLiveGemini) {
                    Row(
                        modifier = Modifier
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.surfaceVariant)
                            .border(0.5.dp, colors.outline, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.CloudOff, contentDescription = null, tint = colors.textMuted, modifier = Modifier.size(11.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("LOCAL KNOWLEDGE", color = colors.textMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }

                Text(
                    text = message.text,
                    color = colors.textPrimary,
                    fontSize = 15.sp,
                    lineHeight = 22.sp
                )

                // Inline memory learned pill
                if (!isUser && message.memoryExtracted.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(colors.secondary.copy(alpha = 0.15f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Memory, contentDescription = null, tint = colors.secondary, modifier = Modifier.size(11.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Learned: ${message.memoryExtracted}",
                            color = colors.secondary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Grounding Sources
                if (!isUser && message.researchSourcesJson.isNotBlank()) {
                    val sources = remember(message.researchSourcesJson) {
                        com.example.domain.research.ResearchSource.fromJsonArray(message.researchSourcesJson)
                            .filter { com.example.domain.research.SourceEvaluationEngine.isSafeOpenableUrl(it.url) }
                    }
                    if (sources.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            sources.take(4).forEach { src ->
                                val metaTag = buildString {
                                    if (src.domain.isNotBlank()) append(src.domain)
                                    if (!src.publicationDate.isNullOrBlank()) {
                                        if (isNotEmpty()) append(" • ")
                                        append(src.publicationDate)
                                    }
                                }
                                Surface(
                                    color = colors.surfaceVariant,
                                    shape = RoundedCornerShape(6.dp),
                                    border = androidx.compose.foundation.BorderStroke(0.5.dp, colors.outline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            if (com.example.domain.research.SourceEvaluationEngine.isSafeOpenableUrl(src.url)) {
                                                try {
                                                    val intent = Intent(Intent.ACTION_VIEW, Uri.parse(src.url))
                                                    bubbleContext.startActivity(intent)
                                                } catch (_: Exception) {}
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Link, contentDescription = null, tint = colors.primary, modifier = Modifier.size(12.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = src.title.ifBlank { src.domain },
                                                color = colors.textPrimary,
                                                fontSize = 10.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                fontWeight = FontWeight.Medium
                                            )
                                            if (metaTag.isNotBlank()) {
                                                Text(
                                                    text = "$metaTag • ${src.authorityTier.label}",
                                                    color = colors.textMuted,
                                                    fontSize = 9.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Approved Knowledge Library Citations & Evidence Caveat (Phase 26)
                if (!isUser && message.aiDiagnosticJson.isNotBlank()) {
                    val parsedDiag = remember(message.aiDiagnosticJson) {
                        com.example.domain.ai.AiDiagnostic.fromJson(message.aiDiagnosticJson)
                    }
                    val knowledgeCitations = parsedDiag?.knowledgeCitations.orEmpty()
                    val gapSummary = parsedDiag?.knowledgeGapSummary
                    if (knowledgeCitations.isNotEmpty() || !gapSummary.isNullOrBlank()) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Surface(
                            color = colors.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            border = androidx.compose.foundation.BorderStroke(0.5.dp, colors.outline),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_knowledge_citations_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (knowledgeCitations.isNotEmpty()) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            Icons.Default.LibraryBooks,
                                            contentDescription = "Approved Knowledge Library Sources",
                                            tint = colors.primary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Approved Knowledge Sources (${knowledgeCitations.size})",
                                            color = colors.primary,
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    knowledgeCitations.take(4).forEach { citationLine ->
                                        Text(
                                            text = "• $citationLine",
                                            color = colors.textPrimary,
                                            fontSize = 10.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                if (!gapSummary.isNullOrBlank()) {
                                    Text(
                                        text = "Evidence Note: $gapSummary",
                                        color = colors.textMuted,
                                        fontSize = 9.sp,
                                        lineHeight = 13.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // Fallback reason + Retry affordance on Local Knowledge reply
                if (!isUser && !message.isLiveGemini && onRetry != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    if (!diagnosticHint.isNullOrBlank()) {
                        Text(
                            text = diagnosticHint,
                            color = colors.textMuted,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
                        )
                    }
                    OutlinedButton(
                        onClick = onRetry,
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .minimumInteractiveComponentSize()
                            .testTag("retry_message_btn")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, tint = colors.primary, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Retry with Live Gemini", color = colors.primary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                // Bottom Metadata & Actions
                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formattedTime,
                        color = colors.textMuted,
                        fontSize = 10.sp
                    )

                    if (!isUser) {
                        IconButton(
                            onClick = onReplay,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("replay_speech_${message.id}")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "Replay audio response",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = onCopy,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy text",
                                tint = colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = onPositiveFeedback,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("feedback_pos_${message.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ThumbUp,
                                contentDescription = "Helpful response",
                                tint = if (feedbackRating == FeedbackRating.POSITIVE) YuzinSuccess else colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        IconButton(
                            onClick = onNegativeFeedback,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("feedback_neg_${message.id}")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ThumbDown,
                                contentDescription = "Report response issue",
                                tint = if (feedbackRating == FeedbackRating.NEGATIVE) StateError else colors.textSecondary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationFeedbackDialog(
    initialRating: FeedbackRating,
    onDismiss: () -> Unit,
    onSubmit: (FeedbackRating, Set<FeedbackIssueType>, String, String) -> Unit
) {
    val colors = LocalYuzinColors.current
    var rating by remember { mutableStateOf(initialRating) }
    var selectedReasons by remember { mutableStateOf(setOf<FeedbackIssueType>()) }
    var correction by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Response Feedback") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Feedback helps diagnose tone or clarity issues locally. Private chats do not enter training datasets unless you opt in later.",
                    color = colors.textSecondary,
                    fontSize = 11.sp
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FeedbackIssueType.entries.forEach { reason ->
                        val active = reason in selectedReasons
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedReasons = if (active) selectedReasons - reason else selectedReasons + reason
                            },
                            label = { Text(reason.label, fontSize = 11.sp) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("feedback_reason_${reason.name}")
                        )
                    }
                }
                OutlinedTextField(
                    value = correction,
                    onValueChange = { correction = it },
                    label = { Text("Preferred response / correction (optional)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("feedback_correction_input")
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Notes (optional)") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("feedback_note_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(rating, selectedReasons, correction, note) },
                modifier = Modifier.testTag("feedback_submit_btn")
            ) {
                Text("Submit Feedback")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun EmptyConversationState(
    yuzinName: String,
    userName: String,
    currentGear: String,
    onStartPrompt: (String) -> Unit
) {
    val colors = LocalYuzinColors.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Welcome, $userName",
            color = colors.textPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "I'm $yuzinName. Tap the mic to talk, set reminders, ask questions, or just chat in $currentGear mode.",
            color = colors.textSecondary,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            lineHeight = 19.sp
        )

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedButton(
            onClick = { onStartPrompt("What can we explore today?") },
            colors = ButtonDefaults.outlinedButtonColors(contentColor = colors.primary),
            border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                brush = androidx.compose.ui.graphics.SolidColor(colors.primary.copy(alpha = 0.5f))
            )
        ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Start a conversation")
        }
    }
}

@Composable
private fun ChatBottomInputBar(
    inputText: String,
    onInputTextChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    orbState: OrbState,
    speechState: SpeechRecognitionState,
    voiceConversationState: VoiceConversationUiState = VoiceConversationUiState(),
    liveTranscript: String,
    recognizedTranscriptPreview: String = "",
    isSpeaking: Boolean,
    isThinking: Boolean = false,
    audioOutputRoute: String,
    onMicClick: () -> Unit,
    onCancelVoiceClick: () -> Unit,
    onEditRecognizedTranscript: () -> Unit = {},
    onDismissRecognizedPreview: () -> Unit = {},
    onInterruptClick: () -> Unit,
    onStopGenerationClick: () -> Unit = {},
    isAutoSpeakEnabled: Boolean,
    onToggleVoiceOutput: () -> Unit,
    hasAssistantMessages: Boolean,
    onReplayLastClick: () -> Unit
) {
    val colors = LocalYuzinColors.current
    val showSpeakingBanner = isSpeaking || voiceConversationState.turnPhase == UnifiedConversationTurnPhase.SPEAKING
    val showThinkingBanner = isThinking || voiceConversationState.turnPhase == UnifiedConversationTurnPhase.GENERATING_REPLY
    val isVoiceCapturing = speechState is SpeechRecognitionState.RequestingPermission ||
        speechState is SpeechRecognitionState.Starting ||
        speechState is SpeechRecognitionState.Listening ||
        speechState is SpeechRecognitionState.Processing ||
        speechState is SpeechRecognitionState.Cancelled

    Surface(
        color = colors.surface,
        modifier = Modifier
            .fillMaxWidth()
            .imePadding(),
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            // Recognized transcript preview (allows quick inspection/correction without rewriting)
            AnimatedVisibility(
                visible = !isVoiceCapturing && recognizedTranscriptPreview.isNotBlank(),
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    color = colors.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(0.5.dp, colors.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .testTag("recognized_transcript_preview")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Recognized: \"$recognizedTranscriptPreview\"",
                            color = colors.textPrimary,
                            fontSize = 12.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onEditRecognizedTranscript,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("edit_recognized_transcript_btn")
                        ) {
                            Text("Edit", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                        }
                        IconButton(
                            onClick = onDismissRecognizedPreview,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("dismiss_recognized_preview_btn")
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss recognized preview", tint = colors.textMuted, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Truthful Voice Listening / Connecting / Processing Banner with Cancel
            AnimatedVisibility(
                visible = isVoiceCapturing,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                val statusLabel = when (speechState) {
                    is SpeechRecognitionState.RequestingPermission -> "Requesting microphone permission…"
                    is SpeechRecognitionState.Starting -> "Initializing microphone recognizer…"
                    is SpeechRecognitionState.Listening -> {
                        if (liveTranscript.isNotBlank()) "Listening: \"$liveTranscript\""
                        else "Listening… speak naturally"
                    }
                    is SpeechRecognitionState.Processing -> {
                        if (liveTranscript.isNotBlank()) "Processing: \"$liveTranscript\""
                        else "Processing speech…"
                    }
                    is SpeechRecognitionState.Cancelled -> "Voice input cancelled"
                    else -> ""
                }
                Surface(
                    color = colors.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(
                        0.5.dp,
                        if (speechState is SpeechRecognitionState.Listening) colors.secondary.copy(alpha = 0.6f)
                        else colors.primary.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .testTag("voice_capture_banner")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = null,
                                tint = if (speechState is SpeechRecognitionState.Listening) colors.secondary else colors.primary,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = statusLabel,
                                color = colors.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (speechState !is SpeechRecognitionState.Cancelled) {
                            TextButton(
                                onClick = onCancelVoiceClick,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                    .testTag("cancel_voice_button")
                            ) {
                                Text("Cancel", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.primary)
                            }
                        }
                    }
                }
            }

            // Stop AI Generation banner
            AnimatedVisibility(
                visible = showThinkingBanner,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    color = colors.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(0.5.dp, colors.primary.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onStopGenerationClick() }
                        .testTag("stop_generation_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(14.dp),
                                strokeWidth = 2.dp,
                                color = colors.primary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Generating reply… • Tap to stop",
                                color = colors.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Icon(Icons.Default.Stop, contentDescription = "Stop generating", tint = colors.primary, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Live Speaking Indicator / Stop Speaking banner
            AnimatedVisibility(
                visible = showSpeakingBanner,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    color = colors.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(0.5.dp, colors.primary.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onInterruptClick() }
                        .testTag("stop_speaking_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(colors.primary)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Speaking ($audioOutputRoute) • Tap to stop",
                                color = colors.textPrimary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Icon(Icons.Default.Stop, contentDescription = "Stop Speaking", tint = colors.primary, modifier = Modifier.size(18.dp))
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Mic Button
                val isListening = speechState is SpeechRecognitionState.Listening
                val isConnectingOrProcessing = speechState is SpeechRecognitionState.Starting ||
                    speechState is SpeechRecognitionState.Processing
                IconButton(
                    onClick = onMicClick,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isListening -> colors.primary
                                isConnectingOrProcessing -> colors.primary.copy(alpha = 0.25f)
                                else -> colors.surfaceVariant
                            }
                        )
                        .testTag("voice_mic_button")
                ) {
                    if (isConnectingOrProcessing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = colors.primary
                        )
                    } else {
                        Icon(
                            imageVector = if (isListening) Icons.Default.MicOff else Icons.Default.Mic,
                            contentDescription = if (isListening) "Cancel voice input" else "Voice input",
                            tint = if (isListening) (if (colors.isDark) Color(0xFF001F29) else Color.White) else colors.primary
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Text Input Field
                OutlinedTextField(
                    value = inputText,
                    onValueChange = onInputTextChange,
                    placeholder = { Text("Ask or say anything...", color = colors.textMuted, fontSize = 14.sp) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_text_input"),
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.primary,
                        unfocusedBorderColor = colors.outline,
                        focusedTextColor = colors.textPrimary,
                        unfocusedTextColor = colors.textPrimary,
                        focusedContainerColor = colors.background,
                        unfocusedContainerColor = colors.background
                    ),
                    maxLines = 4
                )

                Spacer(modifier = Modifier.width(6.dp))

                // Replay Last Response button (visible when input is empty and not currently speaking)
                if (inputText.isBlank() && hasAssistantMessages && !isSpeaking) {
                    IconButton(
                        onClick = onReplayLastClick,
                        modifier = Modifier.minimumInteractiveComponentSize().testTag("replay_last_response_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Replay,
                            contentDescription = "Replay last response",
                            tint = colors.textSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Voice Output Toggle (Automatic Spoken Responses)
                IconButton(
                    onClick = onToggleVoiceOutput,
                    modifier = Modifier.minimumInteractiveComponentSize().testTag("voice_output_toggle_btn")
                ) {
                    Icon(
                        imageVector = if (isAutoSpeakEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeMute,
                        contentDescription = if (isAutoSpeakEnabled) "Disable spoken responses" else "Enable spoken responses",
                        tint = if (isAutoSpeakEnabled) colors.primary else colors.textMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Send Button
                IconButton(
                    onClick = onSendMessage,
                    enabled = inputText.isNotBlank(),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(if (inputText.isNotBlank()) colors.primary else colors.surfaceVariant)
                        .testTag("chat_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send message",
                        tint = if (inputText.isNotBlank()) (if (colors.isDark) Color(0xFF001F29) else Color.White) else colors.textMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
