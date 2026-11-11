package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeMute
import androidx.compose.material.icons.automirrored.filled.VolumeUp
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ConversationMessage
import com.example.domain.wake.WakePhraseManager
import com.example.domain.wake.WakeServiceStatus
import com.example.ui.components.OrbState
import com.example.ui.components.StateIndicatorBadge
import com.example.ui.components.YuzinOrb
import com.example.ui.theme.*
import com.example.ui.viewmodel.YuzinViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatScreen(
    viewModel: YuzinViewModel,
    onNavigateToMemories: () -> Unit,
    onNavigateToPersonality: () -> Unit,
    onNavigateToVoice: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToPrivacy: () -> Unit,
    onNavigateToActions: () -> Unit = {}
) {
    val context = LocalContext.current
    val listState = rememberLazyListState()
    val colors = LocalYuzinColors.current

    val profile by viewModel.userProfile.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val orbState by viewModel.orbState.collectAsState()
    val audioLevel by viewModel.audioLevel.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val isSpeaking by viewModel.ttsService.isSpeaking.collectAsState()
    val statusNotice by viewModel.ttsService.statusNotice.collectAsState()
    val wakeStatus by WakePhraseManager.status.collectAsState()

    val inputText by viewModel.composerText.collectAsState()
    val isImeVisible = WindowInsets.isImeVisible

    // Audio permission launcher
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            viewModel.startVoiceInput()
        } else {
            Toast.makeText(context, "Microphone permission is required for voice chat", Toast.LENGTH_SHORT).show()
        }
    }

    val handleMicAction: () -> Unit = {
        val isGranted = androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED

        if (isGranted) {
            viewModel.toggleVoiceInput()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Auto scroll to bottom when messages update or keyboard opens
    LaunchedEffect(messages.size, orbState, isImeVisible) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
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
                // Main Header Row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = profile.aiNickname.ifBlank { "Yuzin" },
                                color = colors.textPrimary,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.testTag("app_title_text")
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val isWakeActive = profile.wakeWordEnabled || wakeStatus == com.example.domain.wake.WakeServiceStatus.LISTENING
                            // Status Pill
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isWakeActive) colors.primary.copy(alpha = 0.15f) else colors.surfaceVariant,
                                border = androidx.compose.foundation.BorderStroke(
                                    0.5.dp,
                                    if (isWakeActive) colors.primary.copy(alpha = 0.4f) else colors.outline
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        if (!isWakeActive) {
                                            val hasAudio = androidx.core.content.ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.RECORD_AUDIO
                                            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                            if (hasAudio) {
                                                viewModel.setWakeWordEnabled(true)
                                                Toast.makeText(context, "Wake phrase active: Say 'Hey ${profile.aiNickname.ifBlank { "Yuzin" }}'", Toast.LENGTH_SHORT).show()
                                            } else {
                                                onNavigateToVoice()
                                            }
                                        } else {
                                            onNavigateToVoice()
                                        }
                                    }
                                    .testTag("wake_status_pill")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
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
                                        text = if (isWakeActive) "Wake: Active" else "Wake: Off",
                                        color = if (isWakeActive) colors.primary else colors.textMuted,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }
                            }
                        }
                    }

                    // Action Icons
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
                            modifier = Modifier.size(36.dp).testTag("theme_toggle_btn")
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
                            modifier = Modifier.size(36.dp).testTag("new_chat_button")
                        ) {
                            Icon(Icons.Default.AddComment, contentDescription = "New Chat", tint = colors.textSecondary, modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = onNavigateToHistory,
                            modifier = Modifier.size(36.dp).testTag("history_button")
                        ) {
                            Icon(Icons.Default.History, contentDescription = "History", tint = colors.textSecondary, modifier = Modifier.size(19.dp))
                        }
                        IconButton(
                            onClick = onNavigateToPrivacy,
                            modifier = Modifier.size(36.dp).testTag("settings_button")
                        ) {
                            Icon(Icons.Default.Settings, contentDescription = "Settings", tint = colors.textSecondary, modifier = Modifier.size(19.dp))
                        }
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
                isSpeaking = isSpeaking,
                onMicClick = handleMicAction,
                onInterruptClick = { viewModel.interruptSpeaking() },
                spokenResponseEnabled = profile.spokenResponseEnabled,
                onToggleVoiceOutput = {
                    viewModel.toggleSpokenResponse(!profile.spokenResponseEnabled)
                    val state = if (!profile.spokenResponseEnabled) "Voice responses ON" else "Text-only mode"
                    Toast.makeText(context, state, Toast.LENGTH_SHORT).show()
                }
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
                        IconButton(
                            onClick = { viewModel.clearError() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = colors.textMuted, modifier = Modifier.size(12.dp))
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
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = colors.textMuted, modifier = Modifier.size(12.dp))
                        }
                    }
                }
            }

            // Minimal Orb Hero Bar & Status Indicator (Responsive when keyboard is active)
            val orbSize = if (isImeVisible) 52.dp else 105.dp
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = if (isImeVisible) 4.dp else 10.dp),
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
                        StateIndicatorBadge(state = orbState, errorMessage = errorMessage)
                    }
                }
            }

            // Quick Prompt Chips
            QuickPromptChips(
                onChipClicked = { prompt ->
                    viewModel.sendMessage(prompt)
                }
            )

            // Conversation transcript
            if (messages.isEmpty()) {
                EmptyConversationState(
                    yuzinName = profile.aiNickname.ifBlank { "Yuzin" },
                    userName = profile.userName.ifBlank { "Friend" },
                    currentGear = profile.conversationGear,
                    onStartPrompt = { viewModel.sendMessage(it) }
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp)
                ) {
                    items(messages, key = { it.id }) { message ->
                        MessageBubble(
                            message = message,
                            onReplay = { viewModel.replaySpeech(message.text) },
                            onCopy = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("Yuzin Message", message.text))
                                Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                            }
                        )
                    }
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
private fun MessageBubble(
    message: ConversationMessage,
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
                if (!isUser && message.isResearched) {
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
                        Text("LIVE GEMINI", color = colors.primary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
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
                    }
                    if (sources.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            sources.take(3).forEach { src ->
                                Surface(
                                    color = colors.surfaceVariant,
                                    shape = RoundedCornerShape(6.dp),
                                    border = androidx.compose.foundation.BorderStroke(0.5.dp, colors.outline),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .clickable {
                                            try {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(src.url))
                                                bubbleContext.startActivity(intent)
                                            } catch (_: Exception) {}
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Link, contentDescription = null, tint = colors.primary, modifier = Modifier.size(12.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = src.title.ifBlank { src.domain },
                                            color = colors.textPrimary,
                                            fontSize = 10.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }
                        }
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
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Replay audio response",
                            tint = colors.textSecondary,
                            modifier = Modifier
                                .size(14.dp)
                                .clickable { onReplay() }
                                .testTag("replay_speech_${message.id}")
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy text",
                            tint = colors.textSecondary,
                            modifier = Modifier
                                .size(14.dp)
                                .clickable { onCopy() }
                        )
                    }
                }
            }
        }
    }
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
    isSpeaking: Boolean,
    onMicClick: () -> Unit,
    onInterruptClick: () -> Unit,
    spokenResponseEnabled: Boolean,
    onToggleVoiceOutput: () -> Unit
) {
    val colors = LocalYuzinColors.current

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
            // Live Speaking Indicator / Interruption banner
            AnimatedVisibility(
                visible = isSpeaking,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    color = colors.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    border = androidx.compose.foundation.BorderStroke(0.5.dp, colors.primary.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onInterruptClick() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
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
                            Text("Speaking aloud • Tap to stop", color = colors.textPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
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
                val isListening = orbState == OrbState.LISTENING
                IconButton(
                    onClick = onMicClick,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(if (isListening) colors.primary else colors.surfaceVariant)
                        .testTag("voice_mic_button")
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = "Voice input",
                        tint = if (isListening) (if (colors.isDark) Color(0xFF001F29) else Color.White) else colors.primary
                    )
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

                // Voice Output Toggle (Audio Speaker Icon)
                IconButton(
                    onClick = onToggleVoiceOutput,
                    modifier = Modifier.size(36.dp).testTag("voice_output_toggle_btn")
                ) {
                    Icon(
                        imageVector = if (spokenResponseEnabled) Icons.AutoMirrored.Filled.VolumeUp else Icons.AutoMirrored.Filled.VolumeMute,
                        contentDescription = "Toggle spoken response",
                        tint = if (spokenResponseEnabled) colors.primary else colors.textMuted,
                        modifier = Modifier.size(20.dp)
                    )
                }

                // Send Button
                IconButton(
                    onClick = onSendMessage,
                    enabled = inputText.isNotBlank(),
                    modifier = Modifier
                        .size(42.dp)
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
