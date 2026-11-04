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
import com.example.ui.theme.*

@Composable
fun StateIndicatorBadge(
    state: OrbState,
    errorMessage: String? = null,
    modifier: Modifier = Modifier
) {
    val errorLabel = when {
        errorMessage.isNullOrBlank() -> "Attention"
        errorMessage.contains("speech", ignoreCase = true) || errorMessage.contains("hear", ignoreCase = true) || errorMessage.contains("catch", ignoreCase = true) || errorMessage.contains("words", ignoreCase = true) -> "Tap mic to speak"
        errorMessage.contains("network", ignoreCase = true) || errorMessage.contains("connect", ignoreCase = true) -> "Offline / Local Mode"
        else -> "Attention"
    }

    val (bgColor, borderColor, textColor, text, icon) = when (state) {
        OrbState.IDLE -> Tuple5(
            YuzinSurfaceElevated.copy(alpha = 0.8f),
            YuzinSurfaceBorder,
            YuzinTextSecondary,
            "Idle",
            null
        )
        OrbState.LISTENING -> Tuple5(
            Color(0xFF00382E).copy(alpha = 0.9f),
            Color(0xFF00FFCC),
            Color(0xFF00FFCC),
            "Listening…",
            Icons.Default.Mic
        )
        OrbState.THINKING -> Tuple5(
            Color(0xFF3B1054).copy(alpha = 0.9f),
            YuzinVioletSecondary,
            YuzinVioletGlow,
            "Thinking…",
            Icons.Default.Psychology
        )
        OrbState.SPEAKING -> Tuple5(
            Color(0xFF00334D).copy(alpha = 0.9f),
            YuzinCyanPrimary,
            YuzinCyanPrimary,
            "Speaking…",
            Icons.Default.GraphicEq
        )
        OrbState.ERROR -> Tuple5(
            Color(0xFF451010).copy(alpha = 0.9f),
            YuzinError,
            YuzinError,
            errorLabel,
            Icons.Default.Warning
        )
    }

    AnimatedContent(
        targetState = state,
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
