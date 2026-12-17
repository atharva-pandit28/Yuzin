package com.example.ui.screens.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.domain.agent.ActionRiskLevel
import com.example.domain.agent.AgentConfirmationRequest
import com.example.domain.agent.AgentExecutionState
import com.example.domain.agent.AgentTaskPlan
import com.example.ui.components.YuzinBadge
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme

@Composable
fun AgentTaskProgressCard(
    task: AgentTaskPlan,
    onReviewConfirmation: () -> Unit,
    onCancelTask: () -> Unit,
    onRetryTask: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = YuzinTheme.colors
    val borderColor = when (task.state) {
        AgentExecutionState.AWAITING_CONFIRMATION -> semantic.warning
        AgentExecutionState.FAILED, AgentExecutionState.TIMED_OUT -> semantic.error
        AgentExecutionState.COMPLETED -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = YuzinComponentShapes.ActionCard,
        border = BorderStroke(1.dp, borderColor.copy(alpha = 0.6f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("agent_task_progress_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = when (task.state) {
                        AgentExecutionState.COMPLETED -> Icons.Rounded.CheckCircle
                        AgentExecutionState.AWAITING_CONFIRMATION -> Icons.Rounded.Shield
                        AgentExecutionState.FAILED, AgentExecutionState.TIMED_OUT -> Icons.Rounded.ErrorOutline
                        else -> Icons.Rounded.AutoFixHigh
                    },
                    contentDescription = "Task status",
                    tint = borderColor,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = task.goalSummary.ifBlank { "Orchestrated Task" },
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                YuzinBadge(
                    label = task.state.displayLabel,
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (task.state.isTerminal) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("agent_task_dismiss_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss task card",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                task.steps.take(4).forEach { step ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = when (step.state) {
                                AgentExecutionState.COMPLETED -> Icons.Rounded.CheckCircle
                                AgentExecutionState.FAILED, AgentExecutionState.TIMED_OUT -> Icons.Rounded.ErrorOutline
                                AgentExecutionState.AWAITING_CONFIRMATION -> Icons.Rounded.WarningAmber
                                else -> Icons.Rounded.HourglassTop
                            },
                            contentDescription = null,
                            tint = when (step.state) {
                                AgentExecutionState.COMPLETED -> MaterialTheme.colorScheme.primary
                                AgentExecutionState.FAILED, AgentExecutionState.TIMED_OUT -> semantic.error
                                AgentExecutionState.AWAITING_CONFIRMATION -> semantic.warning
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "${step.orderIndex + 1}. ${step.title}",
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = step.state.displayLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (task.honestSummary.isNotBlank() && task.state != AgentExecutionState.RUNNING) {
                Text(
                    text = task.honestSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (task.state == AgentExecutionState.AWAITING_CONFIRMATION && task.pendingConfirmation != null) {
                    Button(
                        onClick = onReviewConfirmation,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("agent_task_review_confirm_btn")
                    ) {
                        Text("Review & Confirm")
                    }
                }
                if (task.state in setOf(
                        AgentExecutionState.FAILED,
                        AgentExecutionState.PARTIALLY_COMPLETED,
                        AgentExecutionState.TIMED_OUT
                    ) && task.steps.any { it.recoverable && it.state in setOf(AgentExecutionState.FAILED, AgentExecutionState.TIMED_OUT) }
                ) {
                    OutlinedButton(
                        onClick = onRetryTask,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("agent_task_retry_btn")
                    ) {
                        Text("Retry Failed")
                    }
                }
                if (!task.state.isTerminal) {
                    TextButton(
                        onClick = onCancelTask,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("agent_task_cancel_btn")
                    ) {
                        Text("Cancel")
                    }
                }
            }
        }
    }
}

@Composable
fun AgentActionConfirmationDialog(
    confirmation: AgentConfirmationRequest,
    onConfirm: () -> Unit,
    onDecline: () -> Unit,
    onDismiss: () -> Unit
) {
    val semantic = YuzinTheme.colors
    val isHighRisk = confirmation.riskLevel == ActionRiskLevel.HIGH

    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = if (isHighRisk) Icons.Rounded.WarningAmber else Icons.Rounded.Shield,
                contentDescription = "Confirmation safety check",
                tint = if (isHighRisk) semantic.error else MaterialTheme.colorScheme.primary
            )
        },
        title = {
            Text(
                text = if (isHighRisk) "Confirm High-Risk Action" else "Confirm Action",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier.testTag("agent_confirmation_dialog"),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                YuzinBadge(
                    label = confirmation.riskLevel.displayLabel,
                    containerColor = if (isHighRisk) semantic.errorContainer else MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = if (isHighRisk) semantic.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer
                )
                Text(
                    text = "Action: ${confirmation.actionSummary}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Destination / Target: ${confirmation.affectedDataOrDestination}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (confirmation.isReversible) {
                        "Reversibility: Reversible within app."
                    } else {
                        "Reversibility: Permanent or external action (cannot be undone)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isHighRisk) semantic.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = confirmation.declineBehavior,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = if (isHighRisk) {
                    ButtonDefaults.buttonColors(containerColor = semantic.error)
                } else {
                    ButtonDefaults.buttonColors()
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("agent_confirm_approve_btn")
            ) {
                Text("Confirm & Run")
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = onDecline,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("agent_confirm_decline_btn")
            ) {
                Text("Decline")
            }
        }
    )
}
