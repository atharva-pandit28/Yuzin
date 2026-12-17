package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ConversationMessage
import com.example.domain.contacts.ContactLookupService
import com.example.domain.training.behaviour.FeedbackRating
import com.example.domain.wake.WakeServiceStatus
import com.example.ui.screens.chat.AgentActionConfirmationDialog
import com.example.ui.screens.chat.AgentTaskProgressCard
import com.example.ui.screens.chat.ChatBannerSlot
import com.example.ui.screens.chat.ChatComposerBar
import com.example.ui.screens.chat.ChatMessageList
import com.example.ui.screens.chat.ChatQuickToolsSheet
import com.example.ui.screens.chat.ChatTopBar
import com.example.ui.screens.chat.ConversationFeedbackDialog
import com.example.ui.screens.chat.DueCallReminderCard
import com.example.ui.screens.chat.PendingContactResolutionCard
import com.example.ui.screens.chat.PendingFollowUpSuggestionCard
import com.example.ui.screens.chat.buildChatMessageUiItems
import com.example.ui.screens.chat.resolveActiveChatBanner
import com.example.ui.screens.chat.resolveChatAiStatusUi
import com.example.ui.screens.chat.resolveChatSyncStatusUi
import com.example.ui.screens.voice.VoiceModeOverlay
import com.example.ui.theme.YuzinMotion
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.YuzinViewModel
import kotlinx.coroutines.launch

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
    onNavigateToDiagnostics: () -> Unit = onNavigateToPrivacy,
    onNavigateToSettings: () -> Unit = onNavigateToPrivacy,
    isVoiceOverlayHostedExternally: Boolean = false
) {
    // Low-frequency / structural screen state; high-frequency audioLevel, liveTranscript, and
    // streamingAssistantText flows are collected inside isolated leaf composables.
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val speechState by viewModel.speechState.collectAsStateWithLifecycle()
    val voiceConversationState by viewModel.voiceConversationUiState.collectAsStateWithLifecycle()
    val recognizedTranscriptPreview by viewModel.recognizedTranscriptPreview.collectAsStateWithLifecycle()
    val errorMessage by viewModel.errorMessage.collectAsStateWithLifecycle()
    val micPermissionDeniedPermanently by viewModel.micPermissionDeniedPermanently.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val statusNotice by viewModel.ttsService.statusNotice.collectAsStateWithLifecycle()
    val audioOutputRoute by viewModel.ttsService.audioOutputRoute.collectAsStateWithLifecycle()
    val wakeStatus by com.example.domain.wake.WakePhraseManager.status.collectAsStateWithLifecycle()
    val pendingContactResolution by viewModel.pendingContactResolution.collectAsStateWithLifecycle()
    val dueCallReminderPrompt by viewModel.dueCallReminderPrompt.collectAsStateWithLifecycle()
    val pendingFollowUpSuggestion by viewModel.pendingFollowUpSuggestion.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val syncSummary by viewModel.syncSummary.collectAsStateWithLifecycle()
    val syncConflicts by viewModel.syncConflicts.collectAsStateWithLifecycle()
    val isNetworkOnline by viewModel.isNetworkOnline.collectAsStateWithLifecycle()
    val isThinking by viewModel.isThinking.collectAsStateWithLifecycle()
    val accountStatusMessage by viewModel.accountStatusMessage.collectAsStateWithLifecycle()
    val latestDiagnostic by viewModel.latestDiagnostic.collectAsStateWithLifecycle()
    val behaviourTrainingState by viewModel.behaviourTrainingState.collectAsStateWithLifecycle()
    val inputText by viewModel.composerText.collectAsStateWithLifecycle()
    val isVoiceOverlayVisible by viewModel.isVoiceOverlayVisible.collectAsStateWithLifecycle()
    val agentUiState by viewModel.agentUiState.collectAsStateWithLifecycle()
    val researchUiState by viewModel.researchUiState.collectAsStateWithLifecycle()

    var showChatConflictsDialog by remember { mutableStateOf(false) }
    var showQuickToolsSheet by remember { mutableStateOf(false) }
    var reminderToEditInChat by remember { mutableStateOf<com.example.data.model.ScheduledReminder?>(null) }
    var feedbackDialogTarget by remember { mutableStateOf<Triple<ConversationMessage, String, FeedbackRating>?>(null) }

    val semantic = YuzinTheme.colors
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val isAutoSpeakEnabled = profile.spokenResponseEnabled && profile.autoSpeakResponse
    val hasAssistantMessages = remember(messages) { messages.any { it.sender == "yuzin" } }
    var hasRequestedMicPermission by remember { mutableStateOf(false) }

    val messageUiItems = remember(
        messages,
        behaviourTrainingState.feedbackList,
        latestDiagnostic,
        isThinking
    ) {
        buildChatMessageUiItems(
            messages = messages,
            feedbackList = behaviourTrainingState.feedbackList,
            latestDiagnostic = latestDiagnostic,
            isThinking = isThinking
        )
    }

    val aiStatusUi = remember(isThinking, isNetworkOnline, latestDiagnostic) {
        resolveChatAiStatusUi(
            isThinking = isThinking,
            isNetworkOnline = isNetworkOnline,
            latestDiagnostic = latestDiagnostic
        )
    }

    val syncStatusUi = remember(authState, syncConflicts, isNetworkOnline, syncSummary) {
        resolveChatSyncStatusUi(
            authState = authState,
            syncConflicts = syncConflicts,
            isNetworkOnline = isNetworkOnline,
            syncSummary = syncSummary
        )
    }

    val activeBanner = remember(errorMessage, syncConflicts, accountStatusMessage, statusNotice) {
        resolveActiveChatBanner(
            errorMessage = errorMessage,
            syncConflicts = syncConflicts,
            accountStatusMessage = accountStatusMessage,
            statusNotice = statusNotice
        )
    }

    val isWakeActive = wakeStatus == WakeServiceStatus.LISTENING ||
        wakeStatus == WakeServiceStatus.ACTIVATED ||
        (profile.wakeWordEnabled && profile.backgroundListeningEnabled)

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.onContactsPermissionResult(isGranted)
    }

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
        val isGranted = ContextCompat.checkSelfPermission(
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
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            ChatTopBar(
                aiNickname = profile.aiNickname,
                isDark = semantic.isDark,
                authState = authState,
                aiStatus = aiStatusUi,
                syncStatus = syncStatusUi,
                isVoiceModeEnabled = profile.voiceConversationEnabled,
                isWakeActive = isWakeActive,
                onOpenHistory = onNavigateToHistory,
                onNewChat = { viewModel.startNewChat() },
                onToggleTheme = {
                    val nextTheme = when (profile.themeMode.uppercase()) {
                        "DARK" -> "LIGHT"
                        "LIGHT" -> "SYSTEM"
                        else -> "DARK"
                    }
                    viewModel.setThemeMode(nextTheme)
                    Toast.makeText(context, "Theme: $nextTheme", Toast.LENGTH_SHORT).show()
                },
                onOpenSignIn = onNavigateToSignIn,
                onOpenSettings = onNavigateToSettings,
                onOpenDiagnostics = onNavigateToDiagnostics,
                onToggleVoiceMode = {
                    val next = !profile.voiceConversationEnabled
                    viewModel.setVoiceConversationEnabled(next)
                    Toast.makeText(
                        context,
                        if (next) "Voice Conversation ON" else "Text Chat Mode (Silent)",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onOpenVoiceSettings = onNavigateToVoice,
                onOpenVoiceOverlay = { viewModel.openVoiceOverlay() },
                onSyncPillClick = {
                    if (syncStatusUi.opensConflictResolver) {
                        showChatConflictsDialog = true
                    } else {
                        onNavigateToSignIn()
                    }
                }
            )
        },
        bottomBar = {
            ChatComposerBar(
                inputText = inputText,
                onInputTextChange = { viewModel.updateComposerText(it) },
                onSendMessage = {
                    if (inputText.isNotBlank()) {
                        val toSend = inputText
                        viewModel.updateComposerText("")
                        viewModel.sendMessage(toSend)
                    }
                },
                speechState = speechState,
                voiceConversationState = voiceConversationState,
                liveTranscriptFlow = viewModel.liveTranscript,
                audioLevelFlow = viewModel.audioLevel,
                recognizedTranscriptPreview = recognizedTranscriptPreview,
                isSpeaking = isSpeaking,
                isThinking = isThinking,
                audioOutputRoute = audioOutputRoute,
                isAutoSpeakEnabled = isAutoSpeakEnabled,
                hasAssistantMessages = hasAssistantMessages,
                onOpenQuickTools = { showQuickToolsSheet = true },
                onMicClick = handleMicAction,
                onCancelVoiceClick = { viewModel.cancelVoiceInput() },
                onEditRecognizedTranscript = { viewModel.editRecognizedTranscriptInComposer() },
                onDismissRecognizedPreview = { viewModel.clearRecognizedTranscriptPreview() },
                onInterruptSpeaking = { viewModel.interruptSpeaking() },
                onStopGenerationClick = { viewModel.stopAiGeneration() },
                onToggleVoiceOutput = {
                    val next = !isAutoSpeakEnabled
                    viewModel.toggleAutoSpeakResponse(next)
                    Toast.makeText(
                        context,
                        if (next) "Spoken responses ON" else "Silent text mode",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onReplayLastClick = { viewModel.replayLastResponse() }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            ChatBannerSlot(
                banner = activeBanner,
                micPermissionDeniedPermanently = micPermissionDeniedPermanently,
                speechState = speechState,
                onOpenMicSettings = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                        data = Uri.fromParts("package", context.packageName, null)
                    }
                    context.startActivity(intent)
                },
                onRetryVoice = {
                    viewModel.clearError()
                    handleMicAction()
                },
                onDismissError = { viewModel.clearError() },
                onReviewConflicts = { showChatConflictsDialog = true },
                onDismissAccountStatus = { viewModel.clearAccountStatusMessage() },
                onDismissVoiceNotice = { viewModel.ttsService.clearStatusNotice() }
            )

            dueCallReminderPrompt?.let { duePrompt ->
                DueCallReminderCard(
                    prompt = duePrompt,
                    onCallNow = { viewModel.confirmDueCallNow() },
                    onLater = { viewModel.snoozeDueCallPrompt() },
                    onDismiss = { viewModel.dismissDueCallPrompt() },
                    onEditReminder = { reminderToEditInChat = duePrompt.reminder },
                    onGrantContacts = {
                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                    }
                )
            }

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
                    onSelectPhoneOption = { candidate, option ->
                        viewModel.selectContactPhoneNumber(candidate, option)
                    },
                    onSubmitManualNumber = { viewModel.submitManualContactNumber(it) },
                    onSaveNormalReminder = { viewModel.saveReminderWithoutContact() },
                    onCancel = { viewModel.cancelPendingContactResolution() }
                )
            }

            pendingFollowUpSuggestion?.let { suggestion ->
                PendingFollowUpSuggestionCard(
                    candidate = suggestion,
                    onConfirmFollowUp = { viewModel.confirmPendingFollowUpSuggestion() },
                    onMakeReminder = { viewModel.convertPendingFollowUpToReminder() },
                    onDismiss = { viewModel.dismissPendingFollowUpSuggestion() }
                )
            }

            agentUiState.activeTask?.let { task ->
                AgentTaskProgressCard(
                    task = task,
                    onReviewConfirmation = { viewModel.openAgentConfirmationModal() },
                    onCancelTask = { viewModel.cancelActiveAgentTask() },
                    onRetryTask = { viewModel.retryActiveAgentTask() },
                    onDismiss = { viewModel.dismissAgentTaskCard() }
                )
            }

            if (!researchUiState.stage.isTerminal) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = com.example.ui.theme.YuzinComponentShapes.Chip,
                    border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                        .testTag("chat_research_progress_pill")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Public,
                            contentDescription = "Active research stage",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = researchUiState.stage.displayLabel,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (researchUiState.isCancellable) {
                            TextButton(
                                onClick = { viewModel.cancelActiveResearch() },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("chat_research_cancel_button")
                            ) {
                                Text("Cancel")
                            }
                        }
                    }
                }
            }

            ChatMessageList(
                messageItems = messageUiItems,
                listState = listState,
                yuzinName = profile.aiNickname.ifBlank { "Yuzin" },
                userName = profile.userName.ifBlank { "Friend" },
                currentGear = profile.conversationGear,
                isThinking = isThinking,
                showJumpToLatest = !isNearBottom,
                streamingTextFlow = viewModel.streamingAssistantText,
                onStartPrompt = { viewModel.sendMessage(it) },
                onJumpToLatest = {
                    coroutineScope.launch {
                        val targetIndex = (messages.size + if (isThinking) 1 else 0).coerceAtLeast(0)
                        listState.animateScrollToItem(targetIndex)
                    }
                },
                onStopGeneration = { viewModel.stopAiGeneration() },
                onPositiveFeedback = { item ->
                    viewModel.submitConversationFeedback(
                        message = item.message,
                        userPrompt = item.precedingUserPrompt.orEmpty(),
                        rating = FeedbackRating.POSITIVE
                    )
                    Toast.makeText(context, "Thanks for the feedback", Toast.LENGTH_SHORT).show()
                },
                onNegativeFeedback = { item ->
                    feedbackDialogTarget = Triple(
                        item.message,
                        item.precedingUserPrompt.orEmpty(),
                        FeedbackRating.NEGATIVE
                    )
                },
                onRetry = { item ->
                    viewModel.retryLastPrompt(promptOverride = item.precedingUserPrompt)
                },
                onReplay = { msg -> viewModel.replaySpeech(msg.text) },
                onCopy = { msg ->
                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    clipboard?.setPrimaryClip(ClipData.newPlainText("Yuzin Message", msg.text))
                    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                },
                researchStage = researchUiState.stage,
                onProposeResearchKnowledge = { item ->
                    viewModel.proposeResearchToKnowledgeLibrary(
                        title = item.precedingUserPrompt ?: "Verified Research Note",
                        summaryMarkdown = item.message.text,
                        sources = item.safeSources,
                        taskId = "chat_msg_${item.message.id}"
                    )
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxSize()
            )
        }
    }

    if (showQuickToolsSheet) {
        ChatQuickToolsSheet(
            activeGear = profile.conversationGear,
            activePresetName = profile.currentPresetName,
            onGearSelected = { gear ->
                viewModel.setConversationGear(gear)
                Toast.makeText(context, "Switched to $gear Mode", Toast.LENGTH_SHORT).show()
            },
            onPresetSelected = { preset ->
                viewModel.applyPreset(preset)
                Toast.makeText(context, "Preset: ${preset.name}", Toast.LENGTH_SHORT).show()
            },
            onPromptSelected = { prompt -> viewModel.sendMessage(prompt) },
            onNavigateToPersonality = onNavigateToPersonality,
            onNavigateToMemories = onNavigateToMemories,
            onNavigateToActions = onNavigateToActions,
            onNavigateToVoice = onNavigateToVoice,
            onOpenVoiceOverlay = { viewModel.openVoiceOverlay() },
            onNavigateToSettings = onNavigateToSettings,
            onDismiss = { showQuickToolsSheet = false }
        )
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

    if (agentUiState.showConfirmationModal) {
        agentUiState.activeTask?.pendingConfirmation?.let { confirmation ->
            AgentActionConfirmationDialog(
                confirmation = confirmation,
                onConfirm = { viewModel.confirmAgentTaskStep() },
                onDecline = { viewModel.declineAgentTaskStep() },
                onDismiss = { viewModel.closeAgentConfirmationModal() }
            )
        }
    }

    if (!isVoiceOverlayHostedExternally) {
        val reducedMotion = YuzinTheme.motion.reducedMotion
        AnimatedVisibility(
            visible = isVoiceOverlayVisible,
            enter = fadeIn(YuzinMotion.standardTween(reducedMotion)),
            exit = fadeOut(YuzinMotion.standardTween(reducedMotion))
        ) {
            VoiceModeOverlay(
                viewModel = viewModel,
                onClose = { viewModel.closeVoiceOverlay() }
            )
        }
    }
}
