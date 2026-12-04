package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.domain.speech.SpeechRecognitionState
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinMotion
import com.example.ui.theme.YuzinTheme

@Composable
fun StateIndicatorBadge(
    state: OrbState,
    errorMessage: String? = null,
    speechState: SpeechRecognitionState = SpeechRecognitionState.Idle,
    modifier: Modifier = Modifier
) {
    val errorLabel = when {
        errorMessage.isNullOrBlank() -> "Attention"
        errorMessage.contains("permission", ignoreCase = true) || errorMessage.contains("settings", ignoreCase = true) -> "Mic permission needed"
        errorMessage.contains("words", ignoreCase = true) || errorMessage.contains("hear", ignoreCase = true) || errorMessage.contains("catch", ignoreCase = true) -> "No speech heard"
        errorMessage.contains("speech", ignoreCase = true) || errorMessage.contains("recognizer", ignoreCase = true) || errorMessage.contains("tts", ignoreCase = true) -> "Voice error"
        errorMessage.contains("quota", ignoreCase = true) || errorMessage.contains("rate limit", ignoreCase = true) || errorMessage.contains("429") -> "Quota Reached (Local Mode)"
        errorMessage.contains("model", ignoreCase = true) || errorMessage.contains("404") -> "Model Unavailable (Local Mode)"
        errorMessage.contains("app check", ignoreCase = true) || errorMessage.contains("403") -> "App Check Required (Local Mode)"
        errorMessage.contains("network", ignoreCase = true) || errorMessage.contains("connect", ignoreCase = true) || errorMessage.contains("offline", ignoreCase = true) -> "Offline / Local Mode"
        else -> "Attention"
    }

    val semantic = YuzinTheme.colors
    val reducedMotion = YuzinTheme.motion.reducedMotion

    val (bgColor, borderColor, textColor, text, icon) = when {
        state == OrbState.REQUESTING_PERMISSION || speechState is SpeechRecognitionState.RequestingPermission -> Tuple5(
            semantic.surfaceElevated,
            semantic.warning.copy(alpha = 0.65f),
            semantic.warning,
            "Requesting mic permission…",
            Icons.Rounded.Security
        )
        state == OrbState.INITIALIZING || speechState is SpeechRecognitionState.Starting -> Tuple5(
            semantic.surfaceElevated,
            semantic.primary.copy(alpha = 0.6f),
            semantic.primary,
            "Connecting mic…",
            Icons.Rounded.HourglassTop
        )
        speechState is SpeechRecognitionState.Processing -> Tuple5(
            semantic.voiceProcessingContainer,
            semantic.voiceProcessing,
            semantic.voiceProcessing,
            "Processing speech…",
            Icons.Rounded.Psychology
        )
        speechState is SpeechRecognitionState.Success -> Tuple5(
            semantic.voiceSpeakingContainer,
            semantic.primary,
            semantic.primary,
            "Transcript received",
            Icons.Rounded.Mic
        )
        state == OrbState.CANCELLED || speechState is SpeechRecognitionState.Cancelled -> Tuple5(
            semantic.surfaceElevated,
            semantic.border,
            semantic.textSecondary,
            "Voice cancelled",
            Icons.Rounded.Close
        )
        state == OrbState.IDLE -> Tuple5(
            semantic.surfaceElevated,
            semantic.border,
            semantic.textSecondary,
            "Ready to listen",
            null
        )
        state == OrbState.LISTENING -> Tuple5(
            semantic.voiceListeningContainer,
            semantic.voiceListening,
            semantic.voiceListening,
            "Listening…",
            Icons.Rounded.Mic
        )
        state == OrbState.PROCESSING -> Tuple5(
            semantic.voiceProcessingContainer,
            semantic.voiceProcessing,
            semantic.voiceProcessing,
            "Thinking…",
            Icons.Rounded.Psychology
        )
        state == OrbState.SPEAKING -> Tuple5(
            semantic.voiceSpeakingContainer,
            semantic.voiceSpeaking,
            semantic.voiceSpeaking,
            "Speaking…",
            Icons.Rounded.GraphicEq
        )
        else -> Tuple5(
            semantic.errorContainer,
            semantic.error,
            semantic.onErrorContainer,
            errorLabel,
            Icons.Rounded.WarningAmber
        )
    }

    AnimatedContent(
        targetState = Triple(state, speechState, errorLabel),
        transitionSpec = {
            fadeIn(YuzinMotion.standardTween(reducedMotion)) togetherWith
                fadeOut(YuzinMotion.standardTween(reducedMotion))
        },
        label = "state_badge",
        modifier = modifier
    ) { _ ->
        Row(
            modifier = Modifier
                .testTag("state_indicator_badge")
                .semantics { liveRegion = LiveRegionMode.Polite }
                .clip(YuzinComponentShapes.Pill)
                .background(bgColor)
                .border(1.dp, borderColor, YuzinComponentShapes.Pill)
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = textColor,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
            } else {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(textColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
            }

            Text(
                text = text,
                color = textColor,
                style = MaterialTheme.typography.labelMedium
            )
        }
    }
}

private data class Tuple5<A, B, C, D, E>(
    val a: A, val b: B, val c: C, val d: D, val e: E
)
