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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ConversationMessage
import com.example.ui.components.OrbState
import com.example.ui.components.StateIndicatorBadge
import com.example.ui.components.YuzinOrb
import com.example.ui.theme.*
import com.example.ui.viewmodel.YuzinViewModel
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    val coroutineScope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val profile by viewModel.userProfile.collectAsState()
    val messages by viewModel.messages.collectAsState()
    val orbState by viewModel.orbState.collectAsState()
    val audioLevel by viewModel.audioLevel.collectAsState()
    val errorMessage by viewModel.errorMessage.collectAsState()
    val isSpeaking by viewModel.ttsService.isSpeaking.collectAsState()
    val statusNotice by viewModel.ttsService.statusNotice.collectAsState()

    var inputText by remember { mutableStateOf("") }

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

    // Auto scroll to bottom when messages update
    LaunchedEffect(messages.size, orbState) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Scaffold(
        containerColor = YuzinVoid,
        topBar = {
            ChatTopBar(
                nickname = profile.aiNickname.ifBlank { "Yuzin" },
                presetName = profile.currentPresetName,
                researchMode = profile.researchMode,
                onToggleResearchMode = {
                    val next = when (profile.researchMode) {
                        "AUTO" -> "ALWAYS"
                        "ALWAYS" -> "OFF"
                        else -> "AUTO"
                    }
                    viewModel.setResearchMode(next)
                    Toast.makeText(context, "Research Mode: $next", Toast.LENGTH_SHORT).show()
                },
                onNewChat = { viewModel.startNewChat() },
                onNavigateToHistory = onNavigateToHistory,
                onNavigateToPersonality = onNavigateToPersonality,
                onNavigateToActions = onNavigateToActions
            )
        },
        bottomBar = {
            ChatBottomInputBar(
                inputText = inputText,
                onInputTextChange = { inputText = it },
                onSendMessage = {
                    if (inputText.isNotBlank()) {
                        viewModel.sendMessage(inputText)
                        inputText = ""
                    }
                },
                orbState = orbState,
                isSpeaking = isSpeaking,
                onMicClick = handleMicAction,
                onInterruptClick = { viewModel.interruptSpeaking() }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Error banner if any
            if (errorMessage != null) {
                Surface(
                    color = YuzinError.copy(alpha = 0.2f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Warning, contentDescription = null, tint = YuzinError, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = errorMessage ?: "",
                            color = YuzinTextPrimary,
                            fontSize = 12.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { viewModel.clearErrorMessage() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = YuzinTextSecondary, modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }

            // Speech Fallback Notice Banner
            if (statusNotice != null) {
                Surface(
                    color = YuzinSurfaceElevated,
                    shape = RoundedCornerShape(8.dp),
                    border = androidx.compose.foundation.BorderStroke(1.dp, YuzinWarning.copy(alpha = 0.5f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = YuzinWarning, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = statusNotice ?: "",
                            color = YuzinTextSecondary,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { viewModel.ttsService.clearStatusNotice() },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = YuzinTextMuted, modifier = Modifier.size(12.dp))
                        }
                    }
                }
            }

            // Pending Action Confirmation Card
            val pendingAction by viewModel.pendingAction.collectAsState()
            androidx.compose.animation.AnimatedVisibility(visible = pendingAction != null) {
                pendingAction?.let { pending ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        colors = CardDefaults.cardColors(containerColor = YuzinSurface),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFBBF24))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.WarningAmber, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Confirmation Required", color = Color(0xFFFBBF24), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(pending.confirmationMessage ?: pending.summary, color = YuzinTextPrimary, fontSize = 12.sp)
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                TextButton(onClick = { viewModel.cancelPendingAction() }) {
                                    Text("Cancel", color = YuzinTextMuted, fontSize = 12.sp)
                                }
                                Spacer(modifier = Modifier.width(6.dp))
                                Button(
                                    onClick = { viewModel.confirmPendingAction() },
                                    colors = ButtonDefaults.buttonColors(containerColor = YuzinCyanPrimary, contentColor = Color(0xFF001F29))
                                ) {
                                    Text("Confirm", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            // Compact Orb Hero Bar & State Pill
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    YuzinOrb(
                        state = orbState,
                        size = 110.dp,
                        audioLevel = audioLevel,
                        onClick = {
                            if (isSpeaking) {
                                viewModel.interruptSpeaking()
                            } else {
                                handleMicAction()
                            }
                        }
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    StateIndicatorBadge(state = orbState)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatTopBar(
    nickname: String,
    presetName: String,
    researchMode: String,
    onToggleResearchMode: () -> Unit,
    onNewChat: () -> Unit,
    onNavigateToHistory: () -> Unit,
    onNavigateToPersonality: () -> Unit,
    onNavigateToActions: () -> Unit = {}
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(containerColor = YuzinVoid),
        title = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = nickname,
                        color = YuzinTextPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .background(YuzinCyanPrimary.copy(alpha = 0.15f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text("AI FRIEND", color = YuzinCyanPrimary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Text(
                    text = presetName,
                    color = YuzinVioletGlow,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        actions = {
            // Phone Actions & Tools Button
            IconButton(
                onClick = onNavigateToActions,
                modifier = Modifier.testTag("actions_tools_button")
            ) {
                Icon(Icons.Default.Bolt, contentDescription = "Phone Actions & Tools", tint = Color(0xFFFBBF24))
            }

            // Research Mode Toggle Chip
            Surface(
                color = when (researchMode) {
                    "ALWAYS" -> YuzinCyanPrimary.copy(alpha = 0.2f)
                    "OFF" -> YuzinSurface
                    else -> YuzinSurfaceElevated
                },
                shape = RoundedCornerShape(8.dp),
                border = androidx.compose.foundation.BorderStroke(
                    1.dp,
                    if (researchMode == "ALWAYS") YuzinCyanPrimary else YuzinSurfaceBorder
                ),
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onToggleResearchMode() }
                    .testTag("toggle_research_mode_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.TravelExplore,
                        contentDescription = "Research Mode",
                        tint = if (researchMode == "OFF") YuzinTextMuted else YuzinCyanPrimary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = researchMode,
                        color = if (researchMode == "OFF") YuzinTextMuted else YuzinCyanPrimary,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            IconButton(
                onClick = onNewChat,
                modifier = Modifier.testTag("new_chat_button")
            ) {
                Icon(Icons.Default.AddComment, contentDescription = "New Conversation", tint = YuzinTextPrimary)
            }
            IconButton(
                onClick = onNavigateToHistory,
                modifier = Modifier.testTag("history_button")
            ) {
                Icon(Icons.Default.History, contentDescription = "Conversation History", tint = YuzinTextPrimary)
            }
            IconButton(
                onClick = onNavigateToPersonality,
                modifier = Modifier.testTag("personality_button")
            ) {
                Icon(Icons.Default.Tune, contentDescription = "Personality Settings", tint = YuzinCyanPrimary)
            }
        }
    )
}

@Composable
private fun QuickPromptChips(onChipClicked: (String) -> Unit) {
    val prompts = listOf(
        "Explain quantum computing simply",
        "How do mRNA vaccines work?",
        "Is correlation causation?",
        "What's the evidence for dark matter?",
        "Be honest with me",
        "Roast my idea",
        "Let's debate something deep",
        "Tell me a dark joke"
    )

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(prompts) { prompt ->
            SuggestionChip(
                onClick = { onChipClicked(prompt) },
                label = { Text(prompt, fontSize = 12.sp, color = YuzinTextSecondary) },
                colors = SuggestionChipDefaults.suggestionChipColors(
                    containerColor = YuzinSurfaceVariant.copy(alpha = 0.7f)
                ),
                border = SuggestionChipDefaults.suggestionChipBorder(
                    enabled = true,
                    borderColor = YuzinSurfaceBorder
                )
            )
        }
    }
}

@Composable
private fun MessageBubble(
    message: ConversationMessage,
    onReplay: () -> Unit,
    onCopy: () -> Unit
) {
    val isUser = message.sender == "user"
    val timeFormatter = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val formattedTime = remember(message.timestamp) { timeFormatter.format(Date(message.timestamp)) }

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
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (isUser) 18.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 18.dp
                    )
                )
                .background(
                    if (isUser) YuzinSurfaceElevated else YuzinSurface
                )
                .border(
                    1.dp,
                    if (isUser) YuzinVioletSecondary.copy(alpha = 0.4f) else YuzinSurfaceBorder,
                    RoundedCornerShape(
                        topStart = 18.dp,
                        topEnd = 18.dp,
                        bottomStart = if (isUser) 18.dp else 4.dp,
                        bottomEnd = if (isUser) 4.dp else 18.dp
                    )
                )
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            val bubbleContext = LocalContext.current
            Column {
                // Research / Grounding Status Badge
                if (!isUser && message.isResearched) {
                    Row(
                        modifier = Modifier
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(YuzinCyanPrimary.copy(alpha = 0.15f))
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Public, contentDescription = null, tint = YuzinCyanPrimary, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("LIVE SEARCH GROUNDED", color = YuzinCyanPrimary, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    }
                } else if (!isUser && message.researchStatus == "UNAVAILABLE") {
                    Row(
                        modifier = Modifier
                            .padding(bottom = 6.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(YuzinSurfaceElevated)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Info, contentDescription = null, tint = YuzinTextMuted, modifier = Modifier.size(11.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("INTERNAL KNOWLEDGE (SEARCH UNCONFIGURED)", color = YuzinTextMuted, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Text(
                    text = message.text,
                    color = YuzinTextPrimary,
                    fontSize = 15.sp,
                    lineHeight = 22.sp
                )

                // Inline memory extraction badge if Yuzin caught something
                if (!isUser && message.memoryExtracted.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(YuzinCyanPrimary.copy(alpha = 0.12f))
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Memory, contentDescription = null, tint = YuzinCyanPrimary, modifier = Modifier.size(12.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Learned: ${message.memoryExtracted}",
                            color = YuzinCyanPrimary,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }

                // Sources & Evidence Cards
                if (!isUser && message.researchSourcesJson.isNotBlank()) {
                    val sources = remember(message.researchSourcesJson) {
                        com.example.domain.research.ResearchSource.fromJsonArray(message.researchSourcesJson)
                    }
                    if (sources.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.TravelExplore, contentDescription = null, tint = YuzinCyanPrimary, modifier = Modifier.size(13.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                "Sources & Evidence (${sources.size})",
                                color = YuzinCyanPrimary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            sources.take(5).forEach { src ->
                                Surface(
                                    color = YuzinVoid.copy(alpha = 0.6f),
                                    shape = RoundedCornerShape(8.dp),
                                    border = androidx.compose.foundation.BorderStroke(0.5.dp, YuzinSurfaceBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            try {
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(src.url))
                                                bubbleContext.startActivity(intent)
                                            } catch (_: Exception) {
                                                Toast.makeText(bubbleContext, src.url, Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.Link, contentDescription = null, tint = YuzinCyanPrimary, modifier = Modifier.size(12.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = src.title,
                                                color = YuzinTextPrimary,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                fontWeight = FontWeight.Medium
                                            )
                                            if (src.domain.isNotBlank()) {
                                                Text(
                                                    text = src.domain,
                                                    color = YuzinTextMuted,
                                                    fontSize = 9.sp
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))

                Row(
                    modifier = Modifier.align(Alignment.End),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formattedTime,
                        color = YuzinTextMuted,
                        fontSize = 10.sp
                    )

                    if (!isUser) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = "Speak aloud",
                            tint = YuzinTextSecondary,
                            modifier = Modifier
                                .size(14.dp)
                                .clickable { onReplay() }
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy text",
                            tint = YuzinTextSecondary,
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
    onStartPrompt: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Welcome, $userName",
            color = YuzinTextPrimary,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "I'm $yuzinName. Tap the mic to talk, or ask me anything from deep philosophical questions to brutal reality checks.",
            color = YuzinTextSecondary,
            fontSize = 14.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            lineHeight = 20.sp
        )

        Spacer(modifier = Modifier.height(20.dp))

        OutlinedButton(
            onClick = { onStartPrompt("What should we argue about today?") },
            colors = ButtonDefaults.outlinedButtonColors(contentColor = YuzinCyanPrimary),
            border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                brush = androidx.compose.ui.graphics.SolidColor(YuzinCyanPrimary.copy(alpha = 0.5f))
            )
        ) {
            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Break the ice")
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
    onInterruptClick: () -> Unit
) {
    Surface(
        color = YuzinSurface,
        modifier = Modifier.fillMaxWidth(),
        tonalElevation = 8.dp
    ) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            // Interrupt bar if Yuzin is speaking
            AnimatedVisibility(
                visible = isSpeaking,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(YuzinSurfaceElevated)
                        .clickable { onInterruptClick() }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(YuzinCyanPrimary)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Speaking aloud… Tap to interrupt", color = YuzinTextPrimary, fontSize = 12.sp)
                    }
                    Icon(Icons.Default.Stop, contentDescription = "Interrupt", tint = YuzinCyanPrimary, modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Voice Mic Button
                val isListening = orbState == OrbState.LISTENING
                IconButton(
                    onClick = onMicClick,
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(if (isListening) Color(0xFF00FFCC) else YuzinSurfaceElevated)
                        .testTag("voice_mic_button")
                ) {
                    Icon(
                        imageVector = if (isListening) Icons.Default.MicOff else Icons.Default.Mic,
                        contentDescription = "Voice input",
                        tint = if (isListening) Color(0xFF001F29) else YuzinCyanPrimary
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Text Input
                OutlinedTextField(
                    value = inputText,
                    onValueChange = onInputTextChange,
                    placeholder = { Text("Say or ask anything…", color = YuzinTextMuted, fontSize = 14.sp) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_text_input"),
                    shape = RoundedCornerShape(24.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = YuzinCyanPrimary,
                        unfocusedBorderColor = YuzinSurfaceBorder,
                        focusedTextColor = YuzinTextPrimary,
                        unfocusedTextColor = YuzinTextPrimary,
                        focusedContainerColor = YuzinVoid,
                        unfocusedContainerColor = YuzinVoid
                    ),
                    maxLines = 4
                )

                Spacer(modifier = Modifier.width(8.dp))

                // Send Button
                IconButton(
                    onClick = onSendMessage,
                    enabled = inputText.isNotBlank(),
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(if (inputText.isNotBlank()) YuzinCyanPrimary else YuzinSurfaceElevated)
                        .testTag("chat_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send message",
                        tint = if (inputText.isNotBlank()) Color(0xFF001F29) else YuzinTextMuted
                    )
                }
            }
        }
    }
}
