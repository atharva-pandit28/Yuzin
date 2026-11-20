package com.example.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class OrbState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    ERROR
}

@Composable
fun YuzinOrb(
    state: OrbState,
    modifier: Modifier = Modifier,
    size: Dp = 200.dp,
    audioLevel: Float = 0f, // 0f to 10f rms
    onClick: () -> Unit = {}
) {
    val infiniteTransition = rememberInfiniteTransition(label = "orb_infinite")

    // Idle subtle pulse
    val idlePulse by infiniteTransition.animateFloat(
        initialValue = 0.96f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "idle_pulse"
    )

    // Slow orbital rotation
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    // Thinking fast rotation
    val thinkingRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "thinking_rotation"
    )

    // Speaking wave frequency
    val speakingWave by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "speaking_wave"
    )

    val currentScale = when (state) {
        OrbState.IDLE -> idlePulse
        OrbState.LISTENING -> (1.0f + (audioLevel / 20f).coerceIn(0.05f, 0.35f))
        OrbState.THINKING -> 1.02f
        OrbState.SPEAKING -> 1.05f + 0.08f * sin(speakingWave)
        OrbState.ERROR -> 0.98f
    }

    val colors = LocalYuzinColors.current
    val primaryColor = when (state) {
        OrbState.IDLE -> colors.primary
        OrbState.LISTENING -> colors.secondary
        OrbState.THINKING -> colors.tertiary
        OrbState.SPEAKING -> colors.primaryGlow
        OrbState.ERROR -> StateError
    }

    val secondaryColor = when (state) {
        OrbState.IDLE -> colors.secondary
        OrbState.LISTENING -> colors.primary
        OrbState.THINKING -> YuzinVioletGlow
        OrbState.SPEAKING -> colors.primary
        OrbState.ERROR -> StateWarning
    }

    val orbDescription = when (state) {
        OrbState.IDLE -> "Yuzin orb idle, tap to talk"
        OrbState.LISTENING -> "Yuzin orb listening, tap to cancel"
        OrbState.THINKING -> "Yuzin orb thinking"
        OrbState.SPEAKING -> "Yuzin orb speaking, tap to interrupt"
        OrbState.ERROR -> "Yuzin orb attention needed, tap to retry voice input"
    }

    Box(
        modifier = modifier
            .size(size)
            .testTag("yuzin_orb")
            .semantics {
                contentDescription = orbDescription
                role = Role.Button
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val center = Offset(this.size.width / 2, this.size.height / 2)
            val baseRadius = (this.size.minDimension / 2.8f) * currentScale

            // 1. Outer ambient glow
            val outerGlowBrush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = 0.35f),
                    secondaryColor.copy(alpha = 0.15f),
                    Color.Transparent
                ),
                center = center,
                radius = baseRadius * 1.8f
            )
            drawCircle(brush = outerGlowBrush, radius = baseRadius * 1.8f, center = center)

            // 2. Animated orbital rings
            val activeRotation = if (state == OrbState.THINKING) thinkingRotation else rotation
            rotate(activeRotation, pivot = center) {
                // Ring 1 (dashed / arc)
                drawCircle(
                    color = primaryColor.copy(alpha = 0.5f),
                    radius = baseRadius * 1.25f,
                    center = center,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )

                // Ring 2 Nodes
                for (i in 0 until 4) {
                    val angle = (i * 90) * (PI / 180.0)
                    val nodeX = center.x + (baseRadius * 1.25f) * cos(angle).toFloat()
                    val nodeY = center.y + (baseRadius * 1.25f) * sin(angle).toFloat()
                    drawCircle(
                        color = secondaryColor,
                        radius = 4.dp.toPx(),
                        center = Offset(nodeX, nodeY)
                    )
                }
            }

            // Counter-rotating inner ring
            rotate(-activeRotation * 0.7f, pivot = center) {
                drawCircle(
                    color = secondaryColor.copy(alpha = 0.4f),
                    radius = baseRadius * 1.08f,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // 3. Dense glowing Core Orb
            val coreBrush = Brush.radialGradient(
                colors = listOf(
                    Color.White.copy(alpha = 0.95f),
                    primaryColor.copy(alpha = 0.85f),
                    secondaryColor.copy(alpha = 0.65f),
                    primaryColor.copy(alpha = 0.1f)
                ),
                center = Offset(center.x - baseRadius * 0.2f, center.y - baseRadius * 0.2f),
                radius = baseRadius
            )
            drawCircle(brush = coreBrush, radius = baseRadius, center = center)

            // 4. Harmonic ripples when speaking or listening
            if (state == OrbState.SPEAKING || state == OrbState.LISTENING) {
                val rippleCount = 3
                for (r in 1..rippleCount) {
                    val rippleAlpha = (0.4f / r).coerceIn(0.1f, 0.4f)
                    val rippleRadius = baseRadius * (1.0f + 0.15f * r * (if (state == OrbState.SPEAKING) sin(speakingWave).coerceAtLeast(0f) else (audioLevel / 10f)))
                    drawCircle(
                        color = primaryColor.copy(alpha = rippleAlpha),
                        radius = rippleRadius,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            }
        }
    }
}
