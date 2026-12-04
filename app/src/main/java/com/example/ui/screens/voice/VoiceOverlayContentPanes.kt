package com.example.ui.screens.voice

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.speech.SpeechRecognitionState
import com.example.ui.components.OrbState
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinMotion
import com.example.ui.theme.YuzinTheme
import kotlinx.coroutines.flow.StateFlow

/**
 * Leaf card isolating high-frequency [liveTranscriptFlow] collection so overlay root never recomposes
 * on every partial SpeechRecognizer callback.
 */
@Composable
fun VoiceLiveTranscriptCard(
    orbState: OrbState,
    speechState: SpeechRecognitionState,
    liveTranscriptFlow: StateFlow<String>,
    recognizedTranscriptPreview: String,
    lastUserMessageText: String?,
    modifier: Modifier = Modifier
) {
    val liveTranscript by liveTranscriptFlow.collectAsStateWithLifecycle()
    val semantic = YuzinTheme.colors

    val displayLabel: String
    val displayBody: String
    val isActiveCapture = speechState is SpeechRecognitionState.Listening ||
        speechState is SpeechRecognitionState.Processing ||
        speechState is SpeechRecognitionState.Starting ||
        speechState is SpeechRecognitionState.RequestingPermission

    when {
        liveTranscript.isNotBlank() -> {
            displayLabel = if (speechState is SpeechRecognitionState.Processing) "Processing transcript" else "Live transcript"
            displayBody = liveTranscript
        }
        speechState is SpeechRecognitionState.Listening -> {
            displayLabel = "Listening"
            displayBody = "Speak naturally — your words will appear here."
        }
        speechState is SpeechRecognitionState.Processing -> {
            displayLabel = "Processing speech"
            displayBody = "Finalizing what you just said…"
        }
        speechState is SpeechRecognitionState.Starting -> {
            displayLabel = "Connecting"
            displayBody = "Opening microphone…"
        }
        speechState is SpeechRecognitionState.RequestingPermission -> {
            displayLabel = "Microphone permission"
            displayBody = "Allow microphone access to start talking with Yuzin."
        }
        recognizedTranscriptPreview.isNotBlank() -> {
            displayLabel = "Heard"
            displayBody = recognizedTranscriptPreview
        }
        !lastUserMessageText.isNullOrBlank() -> {
            displayLabel = "Your last prompt"
            displayBody = lastUserMessageText
        }
        else -> {
            displayLabel = if (orbState == OrbState.CANCELLED) "Cancelled" else "Voice input"
            displayBody = "Tap Speak or the orb to start a voice turn."
        }
    }

    val isSubdued = liveTranscript.isBlank() && recognizedTranscriptPreview.isBlank() && lastUserMessageText.isNullOrBlank()

    Surface(
        color = if (isActiveCapture) {
            semantic.voiceListeningContainer.copy(alpha = 0.55f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = YuzinComponentShapes.Card,
        border = BorderStroke(
            0.75.dp,
            if (isActiveCapture) semantic.voiceListening.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("voice_overlay_transcript_card")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = if (isActiveCapture) semantic.voiceListening else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = displayLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = displayBody,
                style = MaterialTheme.typography.bodyLarge,
                color = if (isSubdued) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.testTag("voice_overlay_transcript_text")
            )
        }
    }
}

/**
 * Leaf card isolating [streamingTextFlow] token updates for assistant reply previews inside the overlay.
 */
@Composable
fun VoiceAssistantPreviewCard(
    yuzinName: String,
    isThinking: Boolean,
    isSpeaking: Boolean,
    audioOutputRoute: String,
    streamingTextFlow: StateFlow<String?>,
    latestAssistantText: String?,
    modifier: Modifier = Modifier
) {
    val streamingText by streamingTextFlow.collectAsStateWithLifecycle()
    val semantic = YuzinTheme.colors

    val bodyText = when {
        !streamingText.isNullOrBlank() -> streamingText.orEmpty()
        isThinking -> "$yuzinName is thinking…"
        !latestAssistantText.isNullOrBlank() -> latestAssistantText
        else -> "$yuzinName replies will preview here in real time."
    }
    val hasRealContent = !streamingText.isNullOrBlank() || !latestAssistantText.isNullOrBlank()
    val headerLabel = when {
        isSpeaking -> "$yuzinName • Speaking ($audioOutputRoute)"
        !streamingText.isNullOrBlank() || isThinking -> "$yuzinName • Responding"
        else -> "$yuzinName • Preview"
    }

    Surface(
        color = if (isSpeaking) {
            semantic.voiceSpeakingContainer.copy(alpha = 0.6f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        shape = YuzinComponentShapes.Card,
        border = BorderStroke(
            0.75.dp,
            if (isSpeaking) semantic.voiceSpeaking.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .fillMaxWidth()
            .testTag("voice_overlay_assistant_preview_card")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (isSpeaking) Icons.Rounded.GraphicEq else Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = if (isSpeaking) semantic.voiceSpeaking else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = headerLabel,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = bodyText,
                style = MaterialTheme.typography.bodyMedium,
                color = if (hasRealContent) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 6,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("voice_overlay_assistant_preview_text")
            )
        }
    }
}

/**
 * Recoverable error and permanent-permission settings guidance card inside Voice Mode Overlay.
 */
@Composable
fun VoiceOverlayErrorCard(
    visible: Boolean,
    errorMessage: String?,
    micPermissionDeniedPermanently: Boolean,
    reducedMotion: Boolean,
    onRetry: () -> Unit,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = YuzinTheme.colors

    AnimatedVisibility(
        visible = visible && !errorMessage.isNullOrBlank(),
        enter = YuzinMotion.bannerEnter(reducedMotion),
        exit = YuzinMotion.bannerExit(reducedMotion),
        modifier = modifier
    ) {
        Surface(
            color = semantic.errorContainer,
            shape = YuzinComponentShapes.Card,
            border = BorderStroke(1.dp, semantic.error.copy(alpha = 0.55f)),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("voice_overlay_error_card")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = semantic.onErrorContainer,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = semantic.onErrorContainer,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .size(48.dp)
                            .testTag("voice_overlay_dismiss_error_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss error",
                            tint = semantic.onErrorContainer
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (micPermissionDeniedPermanently) {
                        FilledTonalButton(
                            onClick = onOpenSettings,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.onSurface
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("voice_overlay_open_settings_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Settings,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Open Settings", style = MaterialTheme.typography.labelLarge)
                        }
                    } else {
                        OutlinedButton(
                            onClick = onRetry,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                            border = BorderStroke(1.dp, semantic.onErrorContainer.copy(alpha = 0.5f)),
                            modifier = Modifier
                                .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                .testTag("voice_overlay_retry_btn")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                tint = semantic.onErrorContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Retry",
                                style = MaterialTheme.typography.labelLarge,
                                color = semantic.onErrorContainer
                            )
                        }
                    }
                }
            }
        }
    }
}
