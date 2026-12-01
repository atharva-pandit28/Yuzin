package com.example.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.speech.SpeechRecognitionState
import com.example.ui.theme.*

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

    val colors = LocalYuzinColors.current
    val errorAccent = MaterialTheme.colorScheme.error
    val (bgColor, borderColor, textColor, text, icon) = when {
        speechState is SpeechRecognitionState.RequestingPermission -> Tuple5(
            colors.surfaceElevated,
            colors.primary.copy(alpha = 0.6f),
            colors.primary,
            "Mic permission…",
            Icons.Default.Mic
        )
        speechState is SpeechRecognitionState.Starting -> Tuple5(
            colors.surfaceElevated,
            colors.primary.copy(alpha = 0.6f),
            colors.primary,
            "Connecting mic…",
            Icons.Default.Mic
        )
        speechState is SpeechRecognitionState.Processing -> Tuple5(
            colors.secondary.copy(alpha = if (colors.isDark) 0.22f else 0.14f),
            colors.secondary,
            colors.secondary,
            "Processing speech…",
            Icons.Default.Psychology
        )
        speechState is SpeechRecognitionState.Success -> Tuple5(
            colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.14f),
            colors.primary,
            colors.primary,
            "Transcript received",
            Icons.Default.Mic
        )
        speechState is SpeechRecognitionState.Cancelled -> Tuple5(
            colors.surfaceElevated,
            colors.outline,
            colors.textSecondary,
            "Voice cancelled",
            null
        )
        state == OrbState.IDLE -> Tuple5(
            colors.surfaceElevated,
            colors.outline,
            colors.textSecondary,
            "Idle",
            null
        )
        state == OrbState.LISTENING -> Tuple5(
            colors.secondary.copy(alpha = if (colors.isDark) 0.22f else 0.14f),
            colors.secondary,
            colors.secondary,
            "Listening…",
            Icons.Default.Mic
        )
        state == OrbState.THINKING -> Tuple5(
            colors.tertiary.copy(alpha = if (colors.isDark) 0.22f else 0.14f),
            colors.tertiary,
            colors.tertiary,
            "Thinking…",
            Icons.Default.Psychology
        )
        state == OrbState.SPEAKING -> Tuple5(
            colors.primary.copy(alpha = if (colors.isDark) 0.22f else 0.14f),
            colors.primary,
            colors.primary,
            "Speaking…",
            Icons.Default.GraphicEq
        )
        else -> Tuple5(
            errorAccent.copy(alpha = if (colors.isDark) 0.22f else 0.12f),
            errorAccent,
            errorAccent,
            errorLabel,
            Icons.Default.Warning
        )
    }

    AnimatedContent(
        targetState = Triple(state, speechState, errorLabel),
        transitionSpec = { fadeIn() togetherWith fadeOut() },
        label = "state_badge",
        modifier = modifier
    ) { _ ->
        Row(
            modifier = Modifier
                .testTag("state_indicator_badge")
                .clip(RoundedCornerShape(20.dp))
                .background(bgColor)
                .border(1.dp, borderColor, RoundedCornerShape(20.dp))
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
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.5.sp
            )
        }
    }
}

private data class Tuple5<A, B, C, D, E>(
    val a: A, val b: B, val c: C, val d: D, val e: E
)
