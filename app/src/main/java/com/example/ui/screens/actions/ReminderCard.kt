package com.example.ui.screens.actions

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.AddAlarm
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Snooze
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import com.example.data.local.AnnouncementDeliveryState
import com.example.data.local.ReminderAnnouncementRecord
import com.example.data.local.ReminderSchedulerTelemetry
import com.example.data.model.ScheduledReminder
import com.example.domain.proactive.ProactiveManager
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
    modifier: Modifier = Modifier,
    schedulerTelemetry: ReminderSchedulerTelemetry = ReminderSchedulerTelemetry(),
    hideSensitiveOnLockScreen: Boolean = true,
    onSnoozeDuration: (Long, Int) -> Unit = { id, _ -> onSnooze(id) }
) {
    val context = LocalContext.current
    val semantic = YuzinTheme.colors
    var selectedFilter by remember { mutableStateOf(ReminderFilter.ALL) }
    val nowMillis = remember(reminders, reminderRecords) { System.currentTimeMillis() }

    val exactAlarmsReady = remember(reminders, schedulerTelemetry.lastScheduleAttemptAtMillis) {
        ProactiveManager.canScheduleExactAlarms(context)
    }
    val notificationsReady = remember(reminders) {
        ProactiveManager.hasNotificationPermission(context) &&
            NotificationManagerCompat.from(context).areNotificationsEnabled()
    }

    val upcomingCount = remember(reminders, reminderRecords, nowMillis) {
        reminders.count { matchesReminderFilter(it, reminderRecords[it.id], ReminderFilter.UPCOMING, nowMillis) }
    }
    val missedCount = remember(reminders, reminderRecords, nowMillis) {
        reminders.count { matchesReminderFilter(it, reminderRecords[it.id], ReminderFilter.MISSED, nowMillis) }
    }
    val completedCount = remember(reminders, reminderRecords, nowMillis) {
        reminders.count { matchesReminderFilter(it, reminderRecords[it.id], ReminderFilter.COMPLETED, nowMillis) }
    }

    val filteredReminders = remember(reminders, reminderRecords, selectedFilter, nowMillis) {
        reminders.filter { matchesReminderFilter(it, reminderRecords[it.id], selectedFilter, nowMillis) }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
    ) {
        ReminderReadinessBanner(
            exactAlarmsReady = exactAlarmsReady,
            notificationsReady = notificationsReady,
            hideSensitiveOnLockScreen = hideSensitiveOnLockScreen,
            missedCount = missedCount,
            onOpenExactAlarmSettings = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching { context.startActivity(intent) }
                }
            },
            onOpenNotificationSettings = {
                val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                    putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(intent) }
            }
        )

        if (reminders.isEmpty()) {
            Box(
                modifier = Modifier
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
                        text = "Say \"Remind me to study at 7 PM\" or tap + to create one.",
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
            ) {
                ReminderFilter.entries.forEach { filter ->
                    val count = when (filter) {
                        ReminderFilter.ALL -> reminders.size
                        ReminderFilter.UPCOMING -> upcomingCount
                        ReminderFilter.MISSED -> missedCount
                        ReminderFilter.COMPLETED -> completedCount
                    }
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { selectedFilter = filter },
                        label = {
                            Text(
                                text = "${filter.label} ($count)",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (filter == ReminderFilter.MISSED && missedCount > 0 && selectedFilter != filter) {
                                    semantic.error
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                }
                            )
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("reminder_filter_${filter.name.lowercase(Locale.ROOT)}")
                    )
                }
            }

            if (filteredReminders.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("actions_reminders_filter_empty"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No ${selectedFilter.label.lowercase(Locale.ROOT)} reminders.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                val useTwoColumns = windowSize != YuzinWindowSize.COMPACT
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm),
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag("actions_reminders_list"),
                    contentPadding = PaddingValues(bottom = YuzinTheme.spacing.lg)
                ) {
                    if (useTwoColumns) {
                        val pairs = filteredReminders.chunked(2)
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
                                    onSnooze = { onSnoozeDuration(reminder.id, 15) },
                                    onSnoozeDuration = { mins -> onSnoozeDuration(reminder.id, mins) },
                                    onEdit = { onEdit(reminder) },
                                    onDelete = { onDeleteRequest(reminder) }
                                )
                            }
                        }
                    } else {
                        items(filteredReminders, key = { it.id }) { reminder ->
                            ReminderCard(
                                reminder = reminder,
                                announcementRecord = reminderRecords[reminder.id],
                                onToggleComplete = { onToggleComplete(reminder.id) },
                                onSnooze = { onSnoozeDuration(reminder.id, 15) },
                                onSnoozeDuration = { mins -> onSnoozeDuration(reminder.id, mins) },
                                onEdit = { onEdit(reminder) },
                                onDelete = { onDeleteRequest(reminder) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderReadinessBanner(
    exactAlarmsReady: Boolean,
    notificationsReady: Boolean,
    hideSensitiveOnLockScreen: Boolean,
    missedCount: Int,
    onOpenExactAlarmSettings: () -> Unit,
    onOpenNotificationSettings: () -> Unit
) {
    val semantic = YuzinTheme.colors
    val hasIssue = !exactAlarmsReady || !notificationsReady || missedCount > 0
    val accent = when {
        !notificationsReady || missedCount > 0 -> semantic.warning
        !exactAlarmsReady -> semantic.warning
        else -> semantic.success
    }

    Surface(
        color = accent.copy(alpha = 0.09f),
        shape = YuzinComponentShapes.Card,
        border = BorderStroke(0.8.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("reminders_reliability_banner")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                YuzinBadge(
                    label = if (exactAlarmsReady) "Exact Alarms Ready" else "Approximate Alarms Only",
                    containerColor = if (exactAlarmsReady) semantic.successContainer else semantic.warningContainer,
                    contentColor = if (exactAlarmsReady) semantic.onSuccessContainer else semantic.onWarningContainer,
                    icon = if (exactAlarmsReady) Icons.Rounded.Alarm else Icons.Rounded.WarningAmber
                )
                YuzinBadge(
                    label = if (notificationsReady) "Alerts Enabled" else "Notifications Blocked",
                    containerColor = if (notificationsReady) semantic.infoContainer else semantic.errorContainer,
                    contentColor = if (notificationsReady) semantic.onInfoContainer else semantic.onErrorContainer,
                    icon = Icons.Rounded.NotificationsActive
                )
                YuzinBadge(
                    label = if (hideSensitiveOnLockScreen) "Lock Screen Hidden" else "Lock Screen Visible",
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    icon = Icons.Rounded.Lock
                )
            }
            if (hasIssue) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = when {
                            !notificationsReady -> "Enable notifications so due reminders alert reliably."
                            !exactAlarmsReady -> "Grant exact-alarm access for minute-accurate triggers."
                            else -> "$missedCount missed reminder(s) need snooze or reschedule."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    if (!notificationsReady || !exactAlarmsReady) {
                        TextButton(
                            onClick = if (!notificationsReady) onOpenNotificationSettings else onOpenExactAlarmSettings,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("reminders_fix_permission_button")
                        ) {
                            Text("Settings", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderCard(
    reminder: ScheduledReminder,
    announcementRecord: ReminderAnnouncementRecord?,
    onToggleComplete: () -> Unit,
    onSnooze: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onSnoozeDuration: (Int) -> Unit = { onSnooze() }
) {
    val semantic = YuzinTheme.colors
    val targetTime = reminder.snoozeUntilEpochMillis ?: reminder.dueTimeEpochMillis
    val dateStr = remember(targetTime) {
        SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(Date(targetTime))
    }

    val deliveryState = remember(reminder.status, reminder.isCompleted, announcementRecord?.state, targetTime) {
        val base = resolveReminderDeliveryState(reminder, announcementRecord)
        if (base == AnnouncementDeliveryState.PENDING && isReminderMissed(reminder, announcementRecord)) {
            AnnouncementDeliveryState.MISSED
        } else {
            base
        }
    }

    val (badgeBg, badgeFg) = when (deliveryState) {
        AnnouncementDeliveryState.SPOKEN -> semantic.successContainer to semantic.onSuccessContainer
        AnnouncementDeliveryState.COMPLETED -> semantic.successContainer to semantic.onSuccessContainer
        AnnouncementDeliveryState.NOTIFICATION_DELIVERED -> semantic.infoContainer to semantic.onInfoContainer
        AnnouncementDeliveryState.DUE -> semantic.warningContainer to semantic.onWarningContainer
        AnnouncementDeliveryState.MISSED -> semantic.errorContainer to semantic.onErrorContainer
        AnnouncementDeliveryState.DISMISSED,
        AnnouncementDeliveryState.CANCELLED -> semantic.disabledContainer to semantic.disabledContent
        AnnouncementDeliveryState.PENDING -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    val recurrenceDisplay = remember(reminder.recurrenceRule) {
        ProactiveManager.formatRecurrenceRule(reminder.recurrenceRule)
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
                        tint = when {
                            deliveryState == AnnouncementDeliveryState.MISSED -> semantic.error
                            reminder.isSnoozed -> semantic.warning
                            else -> MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(YuzinTheme.spacing.xxs))
                    Text(
                        text = dateStr,
                        style = MaterialTheme.typography.bodySmall,
                        color = when {
                            deliveryState == AnnouncementDeliveryState.MISSED -> semantic.error
                            reminder.isSnoozed -> semantic.warning
                            else -> MaterialTheme.colorScheme.primary
                        }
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
                                text = recurrenceDisplay,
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

                if (deliveryState == AnnouncementDeliveryState.MISSED) {
                    Text(
                        text = "Missed — tap snooze or edit to reschedule",
                        style = MaterialTheme.typography.labelSmall,
                        color = semantic.error
                    )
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

                if (!reminder.isCompleted && !reminder.status.equals("CANCELLED", ignoreCase = true)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(5 to "5m", 15 to "15m", 30 to "30m", 60 to "1h").forEach { (mins, label) ->
                            FilterChip(
                                selected = false,
                                onClick = { onSnoozeDuration(mins) },
                                label = { Text("+$label", style = MaterialTheme.typography.labelSmall) },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Rounded.Snooze,
                                        contentDescription = null,
                                        modifier = Modifier.size(13.dp)
                                    )
                                },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("snooze_${mins}m_button_${reminder.id}")
                            )
                        }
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
