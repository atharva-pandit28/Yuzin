package com.example.ui.screens.actions

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.AddAlarm
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.AnnouncementDeliveryState
import com.example.data.local.ReminderAnnouncementRecord
import com.example.data.model.ScheduledReminder
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinPrimaryButton
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.YuzinWindowSize
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RemindersListView(
    reminders: List<ScheduledReminder>,
    reminderRecords: Map<Long, ReminderAnnouncementRecord>,
    windowSize: YuzinWindowSize,
    onToggleComplete: (Long) -> Unit,
    onSnooze: (Long) -> Unit,
    onEdit: (ScheduledReminder) -> Unit,
    onDeleteRequest: (ScheduledReminder) -> Unit,
    onAddReminder: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (reminders.isEmpty()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .testTag("actions_reminders_empty"),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(YuzinTheme.spacing.lg)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Alarm,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(48.dp)
                )
                Spacer(modifier = Modifier.height(YuzinTheme.spacing.xs))
                Text(
                    text = "No scheduled reminders",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(YuzinTheme.spacing.xxs))
                Text(
                    text = "Say \"Remind me to call Mom at 7 PM\" or tap + to create one.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
                YuzinPrimaryButton(
                    onClick = onAddReminder,
                    modifier = Modifier.testTag("empty_add_reminder_button")
                ) {
                    Icon(Icons.Rounded.AddAlarm, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(YuzinTheme.spacing.xs))
                    Text("Add Reminder")
                }
            }
        }
    } else {
        val useTwoColumns = windowSize != YuzinWindowSize.COMPACT
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm),
            modifier = modifier
                .fillMaxSize()
                .testTag("actions_reminders_list"),
            contentPadding = PaddingValues(bottom = YuzinTheme.spacing.lg)
        ) {
            if (useTwoColumns) {
                val pairs = reminders.chunked(2)
                items(
                    items = pairs,
                    key = { pair -> pair.first().id }
                ) { pair ->
                    TwoColumnAdaptiveRow(
                        left = pair[0],
                        right = pair.getOrNull(1)
                    ) { reminder ->
                        ReminderCard(
                            reminder = reminder,
                            announcementRecord = reminderRecords[reminder.id],
                            onToggleComplete = { onToggleComplete(reminder.id) },
                            onSnooze = { onSnooze(reminder.id) },
                            onEdit = { onEdit(reminder) },
                            onDelete = { onDeleteRequest(reminder) }
                        )
                    }
                }
            } else {
                items(reminders, key = { it.id }) { reminder ->
                    ReminderCard(
                        reminder = reminder,
                        announcementRecord = reminderRecords[reminder.id],
                        onToggleComplete = { onToggleComplete(reminder.id) },
                        onSnooze = { onSnooze(reminder.id) },
                        onEdit = { onEdit(reminder) },
                        onDelete = { onDeleteRequest(reminder) }
                    )
                }
            }
        }
    }
}

@Composable
fun ReminderCard(
    reminder: ScheduledReminder,
    announcementRecord: ReminderAnnouncementRecord?,
    onToggleComplete: () -> Unit,
    onSnooze: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = YuzinTheme.colors
    val targetTime = reminder.snoozeUntilEpochMillis ?: reminder.dueTimeEpochMillis
    val dateStr = remember(targetTime) {
        SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(Date(targetTime))
    }

    val deliveryState = remember(reminder.status, reminder.isCompleted, announcementRecord?.state) {
        resolveReminderDeliveryState(reminder, announcementRecord)
    }

    val (badgeBg, badgeFg) = when (deliveryState) {
        AnnouncementDeliveryState.SPOKEN -> semantic.successContainer to semantic.onSuccessContainer
        AnnouncementDeliveryState.COMPLETED -> semantic.successContainer to semantic.onSuccessContainer
        AnnouncementDeliveryState.NOTIFICATION_DELIVERED -> semantic.infoContainer to semantic.onInfoContainer
        AnnouncementDeliveryState.DUE -> semantic.warningContainer to semantic.onWarningContainer
        AnnouncementDeliveryState.DISMISSED,
        AnnouncementDeliveryState.CANCELLED -> semantic.disabledContainer to semantic.disabledContent
        AnnouncementDeliveryState.PENDING -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    YuzinSurfaceCard(
        modifier = modifier.testTag("reminder_card_${reminder.id}"),
        contentPadding = YuzinTheme.spacing.compactCardPadding
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Checkbox(
                checked = reminder.isCompleted,
                onCheckedChange = { onToggleComplete() },
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.primary,
                    checkmarkColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.minimumInteractiveComponentSize()
            )
            Spacer(modifier = Modifier.width(YuzinTheme.spacing.xxs))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xxs)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                ) {
                    Text(
                        text = reminder.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = if (reminder.isCompleted) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        textDecoration = if (reminder.isCompleted) TextDecoration.LineThrough else TextDecoration.None,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    YuzinBadge(
                        label = deliveryState.label,
                        containerColor = badgeBg,
                        contentColor = badgeFg,
                        icon = if (deliveryState == AnnouncementDeliveryState.SPOKEN) Icons.AutoMirrored.Rounded.VolumeUp else null,
                        modifier = Modifier.testTag("reminder_status_badge_${reminder.id}")
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.AccessTime,
                        contentDescription = null,
                        tint = if (reminder.isSnoozed) semantic.warning else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(YuzinTheme.spacing.xxs))
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (reminder.isSnoozed) semantic.warning else MaterialTheme.colorScheme.primary
                    )
                    if (reminder.recurrenceRule != "NONE") {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(YuzinComponentShapes.Pill)
                                .background(semantic.selectedContainer)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = reminder.recurrenceRule.lowercase(Locale.ROOT),
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.selectedContent
                            )
                        }
                    }
                    if (reminder.snoozeCount > 0 && !reminder.isCompleted) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .clip(YuzinComponentShapes.Pill)
                                .background(semantic.warningContainer)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = "Snoozed (${reminder.snoozeCount}x)",
                                style = MaterialTheme.typography.labelSmall,
                                color = semantic.onWarningContainer
                            )
                        }
                    }
                }

                if (!reminder.contactPhoneNumber.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(YuzinComponentShapes.Pill)
                            .background(semantic.infoContainer)
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Call,
                            contentDescription = "Linked contact",
                            tint = semantic.onInfoContainer,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "${reminder.contactDisplayName?.ifBlank { null } ?: "Contact"} • ${reminder.contactPhoneNumber}",
                            style = MaterialTheme.typography.labelSmall,
                            color = semantic.onInfoContainer,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!reminder.isCompleted) {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("edit_reminder_button_${reminder.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Edit,
                            contentDescription = "Edit Reminder",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    IconButton(
                        onClick = onSnooze,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("snooze_reminder_button_${reminder.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Snooze,
                            contentDescription = "Snooze 15m",
                            tint = semantic.warning,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("delete_reminder_button_${reminder.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete Reminder",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
