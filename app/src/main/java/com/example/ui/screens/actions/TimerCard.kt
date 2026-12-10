package com.example.ui.screens.actions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.ActiveTimer
import com.example.domain.proactive.TimerDisplayState
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import kotlinx.coroutines.flow.StateFlow

@Composable
fun TimersSectionCard(
    timers: List<ActiveTimer>,
    observeTimerDisplayState: (ActiveTimer) -> StateFlow<TimerDisplayState>,
    spokenTimersEnabled: Boolean,
    callbacks: TimerControlCallbacks,
    onOpenCustomTimerDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    YuzinSurfaceCard(modifier = modifier.testTag("timers_section_card")) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Timer,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(YuzinTheme.spacing.xs))
                Text(
                    text = "Countdown Timers",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = onOpenCustomTimerDialog,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("custom_timer_button")
            ) {
                Text(
                    text = "Custom",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        Text(
            text = "Monotonic timers that survive restarts and speak aloud on completion.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Speak timer completion alerts",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f).padding(end = YuzinTheme.spacing.xs)
            )
            Switch(
                checked = spokenTimersEnabled,
                onCheckedChange = callbacks.onToggleSpoken,
                modifier = Modifier.testTag("timer_spoken_toggle")
            )
        }

        if (timers.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs),
                modifier = Modifier.fillMaxWidth()
            ) {
                timers.forEach { timer ->
                    val displayStateFlow = observeTimerDisplayState(timer)
                    TimerCard(
                        timer = timer,
                        displayStateFlow = displayStateFlow,
                        onPause = { callbacks.onPause(timer.id) },
                        onResume = { callbacks.onResume(timer.id) },
                        onReset = { callbacks.onReset(timer.id) },
                        onCancel = { callbacks.onCancel(timer.id) },
                        onDismissCompleted = { callbacks.onDismissCompleted(timer.id) }
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            listOf(5 to "5 min", 10 to "10 min", 15 to "15 min", 30 to "30 min").forEach { (mins, label) ->
                OutlinedButton(
                    onClick = { callbacks.onStart(mins * 60, "$label Timer") },
                    shape = YuzinComponentShapes.Chip,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("quick_timer_${mins}m")
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Isolated leaf timer card. Only this composable collects [displayStateFlow],
 * ensuring 1-second timer countdown ticks never trigger recomposition in parent tabs or screens.
 */
@Composable
fun TimerCard(
    timer: ActiveTimer,
    displayStateFlow: StateFlow<TimerDisplayState>,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onReset: () -> Unit,
    onCancel: () -> Unit,
    onDismissCompleted: () -> Unit,
    modifier: Modifier = Modifier
) {
    val displayState by displayStateFlow.collectAsStateWithLifecycle()
    val semantic = YuzinTheme.colors

    val (badgeLabel, badgeContainer, badgeContent) = when {
        displayState.isCompleted -> Triple(
            "Completed",
            semantic.successContainer,
            semantic.onSuccessContainer
        )
        displayState.isPaused -> Triple(
            "Paused",
            semantic.warningContainer,
            semantic.onWarningContainer
        )
        else -> Triple(
            "Running",
            semantic.selectedContainer,
            semantic.selectedContent
        )
    }

    val containerBg = if (displayState.isCompleted) {
        semantic.successContainer.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerLow
    }

    val borderCol = if (displayState.isCompleted) {
        semantic.success.copy(alpha = 0.55f)
    } else if (displayState.isPaused) {
        semantic.warning.copy(alpha = 0.55f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    val countdownText = when {
        displayState.isCompleted -> "Time's up!"
        displayState.isPaused -> "Paused • ${displayState.formattedRemaining}"
        else -> "${displayState.formattedRemaining} remaining"
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .testTag("active_timer_${timer.id}"),
        shape = YuzinComponentShapes.Card,
        color = containerBg,
        border = BorderStroke(0.75.dp, borderCol)
    ) {
        Column(
            modifier = Modifier.padding(YuzinTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = displayState.label,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(end = YuzinTheme.spacing.xs)
                )
                YuzinBadge(
                    label = badgeLabel,
                    containerColor = badgeContainer,
                    contentColor = badgeContent,
                    icon = if (displayState.isCompleted) Icons.Rounded.CheckCircle else null,
                    modifier = Modifier.testTag("timer_status_badge_${timer.id}")
                )
            }

            Text(
                text = countdownText,
                style = YuzinTheme.typography.metricValue,
                color = when {
                    displayState.isCompleted -> semantic.success
                    displayState.isPaused -> semantic.warning
                    else -> MaterialTheme.colorScheme.primary
                },
                modifier = Modifier
                    .testTag("timer_remaining_text_${timer.id}")
                    .semantics {
                        contentDescription = "${displayState.label}, $countdownText"
                    }
            )

            LinearProgressIndicator(
                progress = { if (displayState.isCompleted) 1f else displayState.progressFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(YuzinComponentShapes.Pill),
                color = when {
                    displayState.isCompleted -> semantic.success
                    displayState.isPaused -> semantic.warning
                    else -> MaterialTheme.colorScheme.primary
                },
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when {
                    displayState.isCompleted -> {
                        FilledTonalButton(
                            onClick = onReset,
                            shape = YuzinComponentShapes.Chip,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("reset_timer_button_${timer.id}")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Restart", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = onDismissCompleted,
                            shape = YuzinComponentShapes.Chip,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("dismiss_timer_button_${timer.id}")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Dismiss", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    displayState.isPaused -> {
                        FilledTonalButton(
                            onClick = onResume,
                            shape = YuzinComponentShapes.Chip,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("resume_timer_button_${timer.id}")
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Resume", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = onReset,
                            shape = YuzinComponentShapes.Chip,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("reset_timer_button_${timer.id}")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset", style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = onCancel,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("cancel_timer_button_${timer.id}")
                        ) {
                            Text("Cancel", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    else -> {
                        FilledTonalButton(
                            onClick = onPause,
                            shape = YuzinComponentShapes.Chip,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("pause_timer_button_${timer.id}")
                        ) {
                            Icon(Icons.Rounded.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Pause", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = onReset,
                            shape = YuzinComponentShapes.Chip,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("reset_timer_button_${timer.id}")
                        ) {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Reset", style = MaterialTheme.typography.labelMedium)
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        TextButton(
                            onClick = onCancel,
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("cancel_timer_button_${timer.id}")
                        ) {
                            Text("Cancel", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}
