package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.theme.YuzinMotion
import com.example.ui.theme.YuzinTheme
import kotlinx.coroutines.flow.StateFlow
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

enum class OrbState {
    IDLE,
    REQUESTING_PERMISSION,
    INITIALIZING,
    LISTENING,
    PROCESSING,
    SPEAKING,
    ERROR,
    CANCELLED
}

/**
 * High-performance YuzinOrb 2.0 overload that collects [audioLevelFlow] inside a leaf composable
 * so high-frequency RMS telemetry (~10-20 Hz) never recomposes surrounding overlay screens.
 */
@Composable
fun YuzinOrb(
    state: OrbState,
    audioLevelFlow: StateFlow<Float>,
    modifier: Modifier = Modifier,
    size: Dp = 200.dp,
    onClick: () -> Unit = {}
) {
    YuzinOrbContainer(
        state = state,
        modifier = modifier,
        size = size,
        onClick = onClick
    ) {
        val liveLevel by audioLevelFlow.collectAsStateWithLifecycle()
        val effectiveLevel = if (state == OrbState.LISTENING) liveLevel.coerceIn(0f, 10f) else 0f
        YuzinOrbVisualCanvas(
            state = state,
            size = size,
            audioLevel = effectiveLevel
        )
    }
}

/**
 * Standard YuzinOrb 2.0 composable compatible with static and direct RMS level callers.
 */
@Composable
fun YuzinOrb(
    state: OrbState,
    modifier: Modifier = Modifier,
    size: Dp = 200.dp,
    audioLevel: Float = 0f,
    onClick: () -> Unit = {}
) {
    val effectiveLevel = if (state == OrbState.LISTENING) audioLevel.coerceIn(0f, 10f) else 0f
    YuzinOrbContainer(
        state = state,
        modifier = modifier,
        size = size,
        onClick = onClick
    ) {
        YuzinOrbVisualCanvas(
            state = state,
            size = size,
            audioLevel = effectiveLevel
        )
    }
}

@Composable
private fun YuzinOrbContainer(
    state: OrbState,
    modifier: Modifier,
    size: Dp,
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val (orbDescription, orbStateLabel) = when (state) {
        OrbState.IDLE -> "Yuzin orb idle, tap to start listening" to "Idle"
        OrbState.REQUESTING_PERMISSION -> "Yuzin orb waiting for microphone permission" to "Requesting permission"
        OrbState.INITIALIZING -> "Yuzin orb initializing microphone" to "Initializing"
        OrbState.LISTENING -> "Yuzin orb listening, tap to stop and process" to "Listening"
        OrbState.PROCESSING -> "Yuzin orb processing speech and thinking" to "Processing"
        OrbState.SPEAKING -> "Yuzin orb speaking reply, tap to interrupt" to "Speaking"
        OrbState.ERROR -> "Yuzin orb attention needed, tap to retry voice input" to "Error"
        OrbState.CANCELLED -> "Yuzin orb voice input cancelled" to "Cancelled"
    }

    Box(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .size(size)
            .testTag("yuzin_orb")
            .semantics {
                contentDescription = orbDescription
                stateDescription = orbStateLabel
                role = Role.Button
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

@Composable
private fun YuzinOrbVisualCanvas(
    state: OrbState,
    size: Dp,
    audioLevel: Float
) {
    val semantic = YuzinTheme.colors
    val reducedMotion = YuzinTheme.motion.reducedMotion

    val idlePulse: Float
    val ambientRotation: Float
    val processingRotation: Float
    val speakingPhase: Float
    val initializingSweep: Float

    if (reducedMotion) {
        idlePulse = 1.0f
        ambientRotation = 0f
        processingRotation = 0f
        speakingPhase = (PI / 2).toFloat()
        initializingSweep = 45f
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "orb_2_infinite")

        val animatedIdlePulse by infiniteTransition.animateFloat(
            initialValue = 0.965f,
            targetValue = 1.035f,
            animationSpec = infiniteRepeatable(
                animation = tween(2800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "idle_breathing"
        )

        val animatedAmbientRotation by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(14000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ambient_rotation"
        )

        val animatedProcessingRotation by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(1600, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "processing_rotation"
        )

        val animatedSpeakingPhase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = (2 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "speaking_phase"
        )

        val animatedInitSweep by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "initializing_sweep"
        )

        idlePulse = animatedIdlePulse
        ambientRotation = animatedAmbientRotation
        processingRotation = animatedProcessingRotation
        speakingPhase = animatedSpeakingPhase
        initializingSweep = animatedInitSweep
    }

    // Genuine RMS normalization: remains 0f when microphone input is silent (never fabricated)
    val normalizedRms = if (state == OrbState.LISTENING && audioLevel > 0f) {
        (audioLevel / 10f).coerceIn(0f, 1f)
    } else {
        0f
    }
    val smoothRms by animateFloatAsState(
        targetValue = normalizedRms,
        animationSpec = if (reducedMotion) {
            androidx.compose.animation.core.snap()
        } else {
            spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioNoBouncy)
        },
        label = "orb_rms"
    )

    val targetScale = when (state) {
        OrbState.IDLE -> idlePulse
        OrbState.REQUESTING_PERMISSION -> if (reducedMotion) 0.99f else 0.98f + 0.025f * sin(speakingPhase * 0.4f)
        OrbState.INITIALIZING -> if (reducedMotion) 1.0f else 0.99f + 0.02f * sin(speakingPhase * 0.5f)
        OrbState.LISTENING -> 1.0f + (smoothRms * 0.24f)
        OrbState.PROCESSING -> 1.02f
        OrbState.SPEAKING -> if (reducedMotion) 1.05f else 1.04f + 0.075f * sin(speakingPhase)
        OrbState.ERROR -> 0.96f
        OrbState.CANCELLED -> 0.92f
    }
    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = YuzinMotion.microSpring(reducedMotion),
        label = "orb_scale"
    )

    val targetPrimaryColor = when (state) {
        OrbState.IDLE -> semantic.orbCore
        OrbState.REQUESTING_PERMISSION -> semantic.warning
        OrbState.INITIALIZING -> semantic.orbSecondary
        OrbState.LISTENING -> semantic.voiceListening
        OrbState.PROCESSING -> semantic.voiceProcessing
        OrbState.SPEAKING -> semantic.voiceSpeaking
        OrbState.ERROR -> semantic.error
        OrbState.CANCELLED -> semantic.textMuted
    }
    val primaryColor by animateColorAsState(
        targetValue = targetPrimaryColor,
        animationSpec = YuzinMotion.standardTween(reducedMotion),
        label = "orb_primary_color"
    )

    val targetSecondaryColor = when (state) {
        OrbState.IDLE -> semantic.orbSecondary
        OrbState.REQUESTING_PERMISSION -> semantic.orbCore
        OrbState.INITIALIZING -> semantic.orbGlow
        OrbState.LISTENING -> semantic.orbCore
        OrbState.PROCESSING -> semantic.orbGlow
        OrbState.SPEAKING -> semantic.orbSecondary
        OrbState.ERROR -> semantic.warning
        OrbState.CANCELLED -> semantic.border
    }
    val secondaryColor by animateColorAsState(
        targetValue = targetSecondaryColor,
        animationSpec = YuzinMotion.standardTween(reducedMotion),
        label = "orb_secondary_color"
    )

    val highlightCenterColor = if (semantic.isDark) semantic.textPrimary else semantic.surface

    Canvas(modifier = Modifier.size(size)) {
        val center = Offset(this.size.width / 2f, this.size.height / 2f)
        val baseRadius = (this.size.minDimension / 2.9f) * animatedScale

        // 1. Soft atmospheric radial aura
        val glowAlpha = when (state) {
            OrbState.CANCELLED -> 0.14f
            OrbState.LISTENING -> 0.30f + smoothRms * 0.18f
            OrbState.SPEAKING -> 0.36f
            else -> 0.28f
        }
        val outerGlowRadius = baseRadius * when (state) {
            OrbState.LISTENING -> 1.75f + smoothRms * 0.3f
            OrbState.SPEAKING -> 1.88f
            else -> 1.72f
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    primaryColor.copy(alpha = glowAlpha),
                    secondaryColor.copy(alpha = glowAlpha * 0.45f),
                    Color.Transparent
                ),
                center = center,
                radius = outerGlowRadius
            ),
            radius = outerGlowRadius,
            center = center
        )

        // 2. State-specific perimeter choreography
        when (state) {
            OrbState.IDLE, OrbState.CANCELLED -> {
                val ringAlpha = if (state == OrbState.CANCELLED) 0.28f else 0.48f
                rotate(ambientRotation, pivot = center) {
                    drawCircle(
                        color = primaryColor.copy(alpha = ringAlpha),
                        radius = baseRadius * 1.24f,
                        center = center,
                        style = Stroke(width = 1.75.dp.toPx(), cap = StrokeCap.Round)
                    )
                    for (i in 0 until 4) {
                        val angle = (i * 90.0) * (PI / 180.0)
                        val nodeOffset = Offset(
                            x = center.x + (baseRadius * 1.24f) * cos(angle).toFloat(),
                            y = center.y + (baseRadius * 1.24f) * sin(angle).toFloat()
                        )
                        drawCircle(
                            color = secondaryColor.copy(alpha = ringAlpha + 0.18f),
                            radius = 3.2.dp.toPx(),
                            center = nodeOffset
                        )
                    }
                }
            }

            OrbState.REQUESTING_PERMISSION -> {
                val dashEffect = PathEffect.dashPathEffect(
                    floatArrayOf(14.dp.toPx(), 10.dp.toPx()),
                    phase = if (reducedMotion) 0f else ambientRotation
                )
                drawCircle(
                    color = primaryColor.copy(alpha = 0.78f),
                    radius = baseRadius * 1.26f,
                    center = center,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, pathEffect = dashEffect)
                )
            }

            OrbState.INITIALIZING -> {
                val arcRadius = baseRadius * 1.24f
                drawCircle(
                    color = primaryColor.copy(alpha = 0.22f),
                    radius = arcRadius,
                    center = center,
                    style = Stroke(width = 2.dp.toPx())
                )
                drawArc(
                    color = primaryColor.copy(alpha = 0.85f),
                    startAngle = initializingSweep,
                    sweepAngle = 110f,
                    useCenter = false,
                    topLeft = Offset(center.x - arcRadius, center.y - arcRadius),
                    size = Size(arcRadius * 2f, arcRadius * 2f),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            OrbState.LISTENING -> {
                // Steady listening ring + real RMS-driven acoustic notches/ripples (0 when silent)
                drawCircle(
                    color = primaryColor.copy(alpha = 0.65f),
                    radius = baseRadius * 1.2f,
                    center = center,
                    style = Stroke(width = 2.2.dp.toPx(), cap = StrokeCap.Round)
                )
                if (smoothRms > 0.01f) {
                    for (r in 1..3) {
                        val rippleAlpha = (0.48f / r).coerceIn(0.10f, 0.48f)
                        val rippleRadius = baseRadius * (1.12f + 0.18f * r * smoothRms)
                        drawCircle(
                            color = primaryColor.copy(alpha = rippleAlpha),
                            radius = rippleRadius,
                            center = center,
                            style = Stroke(width = 1.8.dp.toPx())
                        )
                    }
                    // Symmetric radial acoustic ticks modulated directly by real RMS level
                    val tickCount = 24
                    val innerR = baseRadius * 1.18f
                    for (i in 0 until tickCount) {
                        val angle = (i * (360f / tickCount)) * (PI / 180.0)
                        val harmonic = 0.55f + 0.45f * sin(angle * 3.0 + (ambientRotation * PI / 180.0)).toFloat()
                        val tickLen = (6.dp.toPx() + 18.dp.toPx() * smoothRms) * harmonic
                        val start = Offset(
                            x = center.x + innerR * cos(angle).toFloat(),
                            y = center.y + innerR * sin(angle).toFloat()
                        )
                        val end = Offset(
                            x = center.x + (innerR + tickLen) * cos(angle).toFloat(),
                            y = center.y + (innerR + tickLen) * sin(angle).toFloat()
                        )
                        drawLine(
                            color = primaryColor.copy(alpha = 0.55f + 0.35f * smoothRms),
                            start = start,
                            end = end,
                            strokeWidth = 2.2.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            OrbState.PROCESSING -> {
                rotate(processingRotation, pivot = center) {
                    val outerOrbit = baseRadius * 1.28f
                    drawArc(
                        color = primaryColor.copy(alpha = 0.85f),
                        startAngle = 0f,
                        sweepAngle = 120f,
                        useCenter = false,
                        topLeft = Offset(center.x - outerOrbit, center.y - outerOrbit),
                        size = Size(outerOrbit * 2f, outerOrbit * 2f),
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = secondaryColor.copy(alpha = 0.72f),
                        startAngle = 180f,
                        sweepAngle = 100f,
                        useCenter = false,
                        topLeft = Offset(center.x - outerOrbit, center.y - outerOrbit),
                        size = Size(outerOrbit * 2f, outerOrbit * 2f),
                        style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
                rotate(-processingRotation * 0.65f, pivot = center) {
                    drawCircle(
                        color = secondaryColor.copy(alpha = 0.45f),
                        radius = baseRadius * 1.1f,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            }

            OrbState.SPEAKING -> {
                for (r in 1..3) {
                    val rippleAlpha = (0.44f / r).coerceIn(0.12f, 0.44f)
                    val waveAmp = if (reducedMotion) 0.55f else (0.5f + 0.5f * sin(speakingPhase - r * 0.7f))
                    val rippleRadius = baseRadius * (1.08f + 0.16f * r * waveAmp)
                    drawCircle(
                        color = primaryColor.copy(alpha = rippleAlpha),
                        radius = rippleRadius,
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            OrbState.ERROR -> {
                drawCircle(
                    color = primaryColor.copy(alpha = 0.85f),
                    radius = baseRadius * 1.24f,
                    center = center,
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )
                drawCircle(
                    color = secondaryColor.copy(alpha = 0.5f),
                    radius = baseRadius * 1.1f,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )
            }
        }

        // 3. Inner companion sphere
        val coreBrush = Brush.radialGradient(
            colors = listOf(
                highlightCenterColor.copy(alpha = if (state == OrbState.CANCELLED) 0.65f else 0.94f),
                primaryColor.copy(alpha = if (state == OrbState.CANCELLED) 0.45f else 0.86f),
                secondaryColor.copy(alpha = if (state == OrbState.CANCELLED) 0.30f else 0.62f),
                primaryColor.copy(alpha = 0.12f)
            ),
            center = Offset(center.x - baseRadius * 0.22f, center.y - baseRadius * 0.22f),
            radius = baseRadius
        )
        drawCircle(brush = coreBrush, radius = baseRadius, center = center)

        // Subtle calm center emblem for ERROR / REQUESTING_PERMISSION so meaning is readable beyond color
        if (state == OrbState.ERROR) {
            val markHalf = baseRadius * 0.22f
            drawLine(
                color = highlightCenterColor,
                start = Offset(center.x, center.y - markHalf),
                end = Offset(center.x, center.y + markHalf * 0.35f),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
            drawCircle(
                color = highlightCenterColor,
                radius = 2.2.dp.toPx(),
                center = Offset(center.x, center.y + markHalf * 0.85f)
            )
        }
    }
}
