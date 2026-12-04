package com.example.ui.screens.chat

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.UnifiedConversationTurnPhase
import com.example.domain.speech.VoiceConversationUiState
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinMotion
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.resolveYuzinWindowSize
import kotlinx.coroutines.flow.StateFlow

@Composable
fun ChatComposerBar(
    inputText: String,
    onInputTextChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    speechState: SpeechRecognitionState,
    voiceConversationState: VoiceConversationUiState,
    liveTranscriptFlow: StateFlow<String>,
    audioLevelFlow: StateFlow<Float>,
    recognizedTranscriptPreview: String,
    isSpeaking: Boolean,
    isThinking: Boolean,
    audioOutputRoute: String,
    isAutoSpeakEnabled: Boolean,
    hasAssistantMessages: Boolean,
    onOpenQuickTools: () -> Unit,
    onMicClick: () -> Unit,
    onCancelVoiceClick: () -> Unit,
    onEditRecognizedTranscript: () -> Unit,
    onDismissRecognizedPreview: () -> Unit,
    onInterruptSpeaking: () -> Unit,
    onStopGenerationClick: () -> Unit,
    onToggleVoiceOutput: () -> Unit,
    onReplayLastClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = YuzinTheme.colors
    val reducedMotion = YuzinTheme.motion.reducedMotion

    val showSpeakingBanner = isSpeaking ||
        voiceConversationState.turnPhase == UnifiedConversationTurnPhase.SPEAKING
    val showThinkingBanner = isThinking ||
        voiceConversationState.turnPhase == UnifiedConversationTurnPhase.GENERATING_REPLY
    val isVoiceCapturing = speechState is SpeechRecognitionState.RequestingPermission ||
        speechState is SpeechRecognitionState.Starting ||
        speechState is SpeechRecognitionState.Listening ||
        speechState is SpeechRecognitionState.Processing ||
        speechState is SpeechRecognitionState.Cancelled

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .imePadding()
            .windowInsetsPadding(WindowInsets.navigationBars)
    ) {
        val windowSize = resolveYuzinWindowSize(maxWidth)
        val horizontalPadding = YuzinTheme.spacing.screenHorizontalPadding(windowSize)
        val maxComposerWidth = YuzinTheme.spacing.readingMaxWidth(windowSize)

        val widthModifier = if (maxComposerWidth != Dp.Unspecified) {
            Modifier.widthIn(max = maxComposerWidth).fillMaxWidth()
        } else {
            Modifier.fillMaxWidth()
        }

        Column(
            modifier = widthModifier
                .align(Alignment.Center)
                .padding(horizontal = horizontalPadding, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Recognized voice transcript preview (edit/dismiss)
            AnimatedVisibility(
                visible = !isVoiceCapturing && recognizedTranscriptPreview.isNotBlank(),
                enter = YuzinMotion.bannerEnter(reducedMotion),
                exit = YuzinMotion.bannerExit(reducedMotion)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = YuzinComponentShapes.Card,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("recognized_transcript_preview")
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Recognized: \"$recognizedTranscriptPreview\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = onEditRecognizedTranscript,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("edit_recognized_transcript_btn")
                        ) {
                            Text(
                                text = "Edit",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        IconButton(
                            onClick = onDismissRecognizedPreview,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("dismiss_recognized_preview_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss recognized preview",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // Isolated live voice capture banner (collects liveTranscriptFlow locally)
            AnimatedVisibility(
                visible = isVoiceCapturing,
                enter = com.example.ui.theme.YuzinMotion.bannerEnter(reducedMotion),
                exit = com.example.ui.theme.YuzinMotion.bannerExit(reducedMotion)
            ) {
                ChatVoiceCaptureBanner(
                    speechState = speechState,
                    liveTranscriptFlow = liveTranscriptFlow,
                    onCancelVoiceClick = onCancelVoiceClick
                )
            }

            // Stop AI generation action pill
            AnimatedVisibility(
                visible = showThinkingBanner,
                enter = com.example.ui.theme.YuzinMotion.bannerEnter(reducedMotion),
                exit = com.example.ui.theme.YuzinMotion.bannerExit(reducedMotion)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = YuzinComponentShapes.Card,
                    border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(YuzinComponentShapes.Card)
                        .clickable(onClick = onStopGenerationClick)
                        .testTag("stop_generation_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Generating reply… Tap to stop",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "Stop generating",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Stop spoken response banner
            AnimatedVisibility(
                visible = showSpeakingBanner,
                enter = com.example.ui.theme.YuzinMotion.bannerEnter(reducedMotion),
                exit = com.example.ui.theme.YuzinMotion.bannerExit(reducedMotion)
            ) {
                Surface(
                    color = semantic.voiceSpeakingContainer,
                    shape = YuzinComponentShapes.Card,
                    border = BorderStroke(0.75.dp, semantic.voiceSpeaking.copy(alpha = 0.38f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(YuzinComponentShapes.Card)
                        .clickable(onClick = onInterruptSpeaking)
                        .testTag("stop_speaking_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(semantic.voiceSpeaking)
                            )
                            Text(
                                text = "Speaking ($audioOutputRoute) • Tap to stop",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = "Stop Speaking",
                            tint = semantic.voiceSpeaking,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Floating Pill-Shaped Composer
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = YuzinComponentShapes.Composer,
                tonalElevation = 3.dp,
                shadowElevation = 2.dp,
                border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("floating_chat_composer")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    IconButton(
                        onClick = onOpenQuickTools,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .testTag("quick_tools_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Open conversation tools and modes",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    VoiceMicButtonWithLevel(
                        speechState = speechState,
                        audioLevelFlow = audioLevelFlow,
                        reducedMotion = reducedMotion,
                        onClick = onMicClick
                    )

                    OutlinedTextField(
                        value = inputText,
                        onValueChange = onInputTextChange,
                        placeholder = {
                            Text(
                                text = "Message Yuzin…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences
                        ),
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        maxLines = 5,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            disabledBorderColor = Color.Transparent,
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            cursorColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("chat_text_input")
                    )

                    if (inputText.isBlank() && hasAssistantMessages && !isSpeaking) {
                        IconButton(
                            onClick = onReplayLastClick,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(48.dp)
                                .testTag("replay_last_response_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay,
                                contentDescription = "Replay last response",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    IconButton(
                        onClick = onToggleVoiceOutput,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .testTag("voice_output_toggle_btn")
                    ) {
                        Icon(
                            imageVector = if (isAutoSpeakEnabled) {
                                Icons.AutoMirrored.Rounded.VolumeUp
                            } else {
                                Icons.AutoMirrored.Rounded.VolumeOff
                            },
                            contentDescription = if (isAutoSpeakEnabled) {
                                "Disable spoken responses"
                            } else {
                                "Enable spoken responses"
                            },
                            tint = if (isAutoSpeakEnabled) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    val canSend = inputText.isNotBlank()
                    IconButton(
                        onClick = {
                            if (inputText.isNotBlank()) {
                                onSendMessage()
                            }
                        },
                        enabled = canSend,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                if (canSend) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    semantic.disabledContainer
                                }
                            )
                            .testTag("chat_send_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = "Send message",
                            tint = if (canSend) {
                                MaterialTheme.colorScheme.onPrimary
                            } else {
                                semantic.disabledContent
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Isolates live partial voice transcript collection so frequent speech callbacks do not recompose ChatScreen root.
 */
@Composable
private fun ChatVoiceCaptureBanner(
    speechState: SpeechRecognitionState,
    liveTranscriptFlow: StateFlow<String>,
    onCancelVoiceClick: () -> Unit
) {
    val liveTranscript by liveTranscriptFlow.collectAsStateWithLifecycle()
    val semantic = YuzinTheme.colors

    val statusLabel = when (speechState) {
        is SpeechRecognitionState.RequestingPermission -> "Requesting microphone access…"
        is SpeechRecognitionState.Starting -> "Preparing voice input…"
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

    val isListening = speechState is SpeechRecognitionState.Listening
    Surface(
        color = if (isListening) semantic.voiceListeningContainer else semantic.voiceProcessingContainer,
        shape = YuzinComponentShapes.Card,
        border = BorderStroke(
            0.75.dp,
            if (isListening) semantic.voiceListening.copy(alpha = 0.5f)
            else MaterialTheme.colorScheme.primary.copy(alpha = 0.38f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = statusLabel
            }
            .testTag("voice_capture_banner")
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = if (isListening) semantic.voiceListening else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (speechState !is SpeechRecognitionState.Cancelled) {
                TextButton(
                    onClick = onCancelVoiceClick,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("cancel_voice_button")
                ) {
                    Text(
                        text = "Cancel",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

/**
 * Isolates high-frequency [audioLevelFlow] RMS updates inside the mic button pulse ring.
 */
@Composable
private fun VoiceMicButtonWithLevel(
    speechState: SpeechRecognitionState,
    audioLevelFlow: StateFlow<Float>,
    reducedMotion: Boolean,
    onClick: () -> Unit
) {
    val isListening = speechState is SpeechRecognitionState.Listening
    val isConnectingOrProcessing = speechState is SpeechRecognitionState.Starting ||
        speechState is SpeechRecognitionState.Processing
    val audioLevel by audioLevelFlow.collectAsStateWithLifecycle()
    val pulseScale = if (isListening && !reducedMotion) {
        1.0f + (audioLevel / 32f).coerceIn(0f, 0.14f)
    } else {
        1.0f
    }
    val semantic = YuzinTheme.colors

    IconButton(
        onClick = onClick,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(48.dp)
            .scale(pulseScale)
            .clip(CircleShape)
            .background(
                when {
                    isListening -> semantic.voiceListening
                    isConnectingOrProcessing -> semantic.voiceProcessingContainer
                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                }
            )
            .testTag("voice_mic_button")
    ) {
        if (isConnectingOrProcessing) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.primary
            )
        } else {
            Icon(
                imageVector = if (isListening) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                contentDescription = if (isListening) "Cancel voice input" else "Start voice input",
                tint = if (isListening) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
