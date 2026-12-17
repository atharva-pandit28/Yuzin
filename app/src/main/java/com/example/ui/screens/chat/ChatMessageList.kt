package com.example.ui.screens.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.ConversationMessage
import com.example.ui.components.YuzinBrandLogo
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinMotion
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.YuzinWindowSize
import com.example.ui.theme.resolveYuzinWindowSize
import kotlinx.coroutines.flow.StateFlow

@Composable
fun ChatMessageList(
    messageItems: List<ChatMessageItemUi>,
    listState: LazyListState,
    yuzinName: String,
    userName: String,
    currentGear: String,
    isThinking: Boolean,
    showJumpToLatest: Boolean,
    streamingTextFlow: StateFlow<String?>,
    onStartPrompt: (String) -> Unit,
    onJumpToLatest: () -> Unit,
    onStopGeneration: () -> Unit,
    onPositiveFeedback: (ChatMessageItemUi) -> Unit,
    onNegativeFeedback: (ChatMessageItemUi) -> Unit,
    onRetry: (ChatMessageItemUi) -> Unit,
    onReplay: (ConversationMessage) -> Unit,
    onCopy: (ConversationMessage) -> Unit,
    researchStage: com.example.domain.research.ResearchLifecycleStage = com.example.domain.research.ResearchLifecycleStage.IDLE,
    onProposeResearchKnowledge: ((ChatMessageItemUi) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val windowSize = resolveYuzinWindowSize(maxWidth)
        val horizontalPadding = YuzinTheme.spacing.screenHorizontalPadding(windowSize)
        val readingMaxWidth = YuzinTheme.spacing.readingMaxWidth(windowSize)
        val isWideLayout = windowSize != YuzinWindowSize.COMPACT

        val containerWidthModifier = if (readingMaxWidth != Dp.Unspecified) {
            Modifier.widthIn(max = readingMaxWidth).fillMaxWidth()
        } else {
            Modifier.fillMaxWidth()
        }

        if (messageItems.isEmpty() && !isThinking) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                EmptyConversationState(
                    yuzinName = yuzinName,
                    userName = userName,
                    currentGear = currentGear,
                    onStartPrompt = onStartPrompt,
                    modifier = containerWidthModifier
                )
            }
        } else {
            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("chat_transcript_list"),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(
                        start = horizontalPadding,
                        end = horizontalPadding,
                        top = 14.dp,
                        bottom = 24.dp
                    )
                ) {
                    items(
                        items = messageItems,
                        key = { it.message.id },
                        contentType = { if (it.isUser) "user_message" else "assistant_message" }
                    ) { item ->
                        ChatMessageBubble(
                            item = item,
                            yuzinName = yuzinName,
                            isWideLayout = isWideLayout,
                            onPositiveFeedback = { onPositiveFeedback(item) },
                            onNegativeFeedback = { onNegativeFeedback(item) },
                            onRetry = if (item.canRetry) {
                                { onRetry(item) }
                            } else null,
                            onReplay = { onReplay(item.message) },
                            onCopy = { onCopy(item.message) },
                            onProposeResearchKnowledge = onProposeResearchKnowledge,
                            modifier = containerWidthModifier
                        )
                    }

                    if (isThinking) {
                        item(key = "thinking_placeholder", contentType = "thinking_indicator") {
                            ChatStreamingIndicator(
                                yuzinName = yuzinName,
                                streamingTextFlow = streamingTextFlow,
                                onStop = onStopGeneration,
                                researchStage = researchStage,
                                modifier = containerWidthModifier
                            )
                        }
                    }

                    item(key = "transcript_bottom_anchor", contentType = "spacer") {
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                }

                AnimatedVisibility(
                    visible = showJumpToLatest && messageItems.isNotEmpty(),
                    enter = fadeIn(YuzinMotion.standardTween(YuzinTheme.motion.reducedMotion)),
                    exit = fadeOut(YuzinMotion.standardTween(YuzinTheme.motion.reducedMotion)),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = horizontalPadding, bottom = 12.dp)
                ) {
                    SmallFloatingActionButton(
                        onClick = onJumpToLatest,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("jump_to_latest_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ArrowDownward,
                            contentDescription = "Jump to latest message"
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmptyConversationState(
    yuzinName: String,
    userName: String,
    currentGear: String,
    onStartPrompt: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val starterPrompts = listOf(
        "What's on my agenda today?",
        "Explain quantum computing simply",
        "Remind me in 10 minutes to stretch",
        "Let's brainstorm a fresh idea"
    )
    val friendlyGear = currentGear.lowercase().replaceFirstChar { it.uppercase() }

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
            .testTag("empty_conversation_state"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = YuzinComponentShapes.Pill,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                YuzinBrandLogo(
                    height = 38.dp,
                    contentDescription = "$yuzinName waveform mark"
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "Welcome back, ${userName.ifBlank { "Friend" }}",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "I'm ${yuzinName.ifBlank { "Yuzin" }}, ready in $friendlyGear mode. Ask a question, set a reminder, or tap the mic to talk.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(20.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            starterPrompts.forEachIndexed { idx, prompt ->
                Surface(
                    shape = YuzinComponentShapes.Chip,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clip(YuzinComponentShapes.Chip)
                        .clickable { onStartPrompt(prompt) }
                        .testTag("empty_prompt_chip_$idx")
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        OutlinedButton(
            onClick = { onStartPrompt("What can we explore today?") },
            shape = YuzinComponentShapes.Pill,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .testTag("start_conversation_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "Start a conversation",
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}
