package com.example.ui.screens.actions

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccessTime
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ActiveTimer
import com.example.data.model.UserProfile
import com.example.domain.action.ActionRequest
import com.example.domain.action.ExecutionResult
import com.example.domain.proactive.ProactiveManager
import com.example.domain.proactive.TimerDisplayState
import com.example.ui.components.YuzinBannerSeverity
import com.example.ui.components.YuzinPrimaryButton
import com.example.ui.components.YuzinStatusBanner
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.components.YuzinTonalButton
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.YuzinWindowSize
import kotlinx.coroutines.flow.StateFlow

@Composable
fun ActionsBannersSection(
    context: Context,
    profile: UserProfile,
    latestFeedback: ExecutionResult?,
    pendingAction: ActionRequest?,
    onDismissFeedback: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onConfirmPendingAction: () -> Unit,
    onCancelPendingAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
    ) {
        ActiveRingingBanner()

        AnimatedVisibility(visible = latestFeedback != null) {
            latestFeedback?.let { feedback ->
                YuzinStatusBanner(
                    title = if (feedback.isSuccess) "Action completed" else "Action notice",
                    message = feedback.message,
                    severity = if (feedback.isSuccess) YuzinBannerSeverity.SUCCESS else YuzinBannerSeverity.ERROR,
                    onDismiss = onDismissFeedback,
                    modifier = Modifier.testTag("action_feedback_banner")
                )
            }
        }

        if (!ProactiveManager.hasNotificationPermission(context) && !profile.notificationPermissionDenied) {
            YuzinStatusBanner(
                title = "Enable Notifications",
                message = "Needed for timer alerts, reminder alarms, and summaries.",
                severity = YuzinBannerSeverity.INFO,
                actionLabel = "Allow",
                onActionClick = onRequestNotificationPermission,
                modifier = Modifier.testTag("actions_notification_permission_banner")
            )
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !ProactiveManager.canScheduleExactAlarms(context)) {
            YuzinStatusBanner(
                title = "Exact Alarms Restricted",
                message = "Timers & reminders fall back to approximate alarms unless enabled in Settings.",
                severity = YuzinBannerSeverity.WARNING,
                actionLabel = "Settings",
                onActionClick = {
                    val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    try {
                        context.startActivity(intent)
                    } catch (_: Exception) {
                        Toast.makeText(
                            context,
                            "Open Settings > Apps > Yuzin > Alarms & reminders",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                },
                modifier = Modifier.testTag("actions_exact_alarm_banner")
            )
        }

        AnimatedVisibility(visible = pendingAction != null) {
            pendingAction?.let { pending ->
                val semantic = YuzinTheme.colors
                YuzinSurfaceCard(
                    borderColor = semantic.warning,
                    containerColor = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.testTag("actions_pending_confirmation_card")
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = semantic.warning,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(YuzinTheme.spacing.xs))
                        Text(
                            text = "Confirmation Required",
                            style = MaterialTheme.typography.titleSmall,
                            color = semantic.warning
                        )
                    }
                    Text(
                        text = pending.confirmationMessage ?: pending.summary,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = onCancelPendingAction,
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(modifier = Modifier.width(YuzinTheme.spacing.xs))
                        YuzinPrimaryButton(onClick = onConfirmPendingAction) {
                            Text("Confirm & Run")
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QuickToolsDashboardSection(
    context: Context,
    timers: List<ActiveTimer>,
    observeTimerDisplayState: (ActiveTimer) -> StateFlow<TimerDisplayState>,
    spokenTimersEnabled: Boolean,
    timerCallbacks: TimerControlCallbacks,
    windowSize: YuzinWindowSize,
    onRecordAction: (type: String, summary: String, status: String, resultMessage: String) -> Unit,
    onOpenCustomTimerDialog: () -> Unit,
    onOpenReminderDialog: () -> Unit,
    onOpenNoteDialog: () -> Unit,
    onOpenTaskDialog: () -> Unit,
    onOpenSearchDialog: () -> Unit,
    onOpenShareDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val useTwoColumns = windowSize != YuzinWindowSize.COMPACT

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("quick_tools_dashboard_list"),
        verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm),
        contentPadding = PaddingValues(bottom = YuzinTheme.spacing.lg)
    ) {
        item(key = "timers_section") {
            TimersSectionCard(
                timers = timers,
                observeTimerDisplayState = observeTimerDisplayState,
                spokenTimersEnabled = spokenTimersEnabled,
                callbacks = timerCallbacks,
                onOpenCustomTimerDialog = onOpenCustomTimerDialog
            )
        }

        if (useTwoColumns) {
            item(key = "alarms_and_search_row") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm)
                ) {
                    InstantSystemAlarmsCard(
                        context = context,
                        onRecordAction = onRecordAction,
                        modifier = Modifier.weight(1f)
                    )
                    SearchAndCalendarCard(
                        context = context,
                        onRecordAction = onRecordAction,
                        onOpenSearchDialog = onOpenSearchDialog,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            item(key = "shortcuts_and_create_row") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm)
                ) {
                    SystemShortcutsCard(
                        context = context,
                        onRecordAction = onRecordAction,
                        onOpenShareDialog = onOpenShareDialog,
                        modifier = Modifier.weight(1f)
                    )
                    InstantCreateCard(
                        onOpenReminderDialog = onOpenReminderDialog,
                        onOpenNoteDialog = onOpenNoteDialog,
                        onOpenTaskDialog = onOpenTaskDialog,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            item(key = "instant_alarms") {
                InstantSystemAlarmsCard(
                    context = context,
                    onRecordAction = onRecordAction
                )
            }
            item(key = "search_calendar") {
                SearchAndCalendarCard(
                    context = context,
                    onRecordAction = onRecordAction,
                    onOpenSearchDialog = onOpenSearchDialog
                )
            }
            item(key = "system_shortcuts") {
                SystemShortcutsCard(
                    context = context,
                    onRecordAction = onRecordAction,
                    onOpenShareDialog = onOpenShareDialog
                )
            }
            item(key = "instant_create") {
                InstantCreateCard(
                    onOpenReminderDialog = onOpenReminderDialog,
                    onOpenNoteDialog = onOpenNoteDialog,
                    onOpenTaskDialog = onOpenTaskDialog
                )
            }
        }

        item(key = "clock_sound_preferences") {
            ClockSoundPreferencesCard(context = context)
        }
    }
}

@Composable
private fun InstantSystemAlarmsCard(
    context: Context,
    onRecordAction: (type: String, summary: String, status: String, resultMessage: String) -> Unit,
    modifier: Modifier = Modifier
) {
    YuzinSurfaceCard(modifier = modifier.testTag("instant_alarms_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Alarm,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(YuzinTheme.spacing.xs))
            Text(
                text = "Instant System Alarms",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Text(
            text = "Schedules an alarm in your device Clock app.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            listOf(
                Triple(7, 0, "7:00 AM"),
                Triple(14, 0, "2:00 PM"),
                Triple(22, 0, "10:00 PM")
            ).forEach { (h, m, label) ->
                OutlinedButton(
                    onClick = {
                        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                            putExtra(AlarmClock.EXTRA_HOUR, h)
                            putExtra(AlarmClock.EXTRA_MINUTES, m)
                            putExtra(AlarmClock.EXTRA_MESSAGE, "$label Alarm - Yuzin")
                            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        try {
                            context.startActivity(intent)
                            onRecordAction("SET_ALARM", "Set alarm for $label", "COMPLETED", "Alarm scheduled")
                            Toast.makeText(context, "Alarm set for $label", Toast.LENGTH_SHORT).show()
                        } catch (_: Exception) {
                            onRecordAction("SET_ALARM", "Set alarm for $label", "FAILED", "Clock app unavailable")
                            Toast.makeText(context, "Clock app not available", Toast.LENGTH_SHORT).show()
                        }
                    },
                    shape = YuzinComponentShapes.Chip,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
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
        YuzinTonalButton(
            onClick = {
                val cal = java.util.Calendar.getInstance()
                val dialog = android.app.TimePickerDialog(
                    context,
                    { _, hourOfDay, minute ->
                        val h12 = when (val h = hourOfDay % 12) { 0 -> 12; else -> h }
                        val amPm = if (hourOfDay >= 12) "PM" else "AM"
                        val label = "$h12:${minute.toString().padStart(2, '0')} $amPm"
                        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                            putExtra(AlarmClock.EXTRA_HOUR, hourOfDay)
                            putExtra(AlarmClock.EXTRA_MINUTES, minute)
                            putExtra(AlarmClock.EXTRA_MESSAGE, "$label Alarm - Yuzin")
                            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        }
                        try {
                            context.startActivity(intent)
                            onRecordAction("SET_ALARM", "Set alarm for $label", "COMPLETED", "Alarm scheduled")
                            Toast.makeText(context, "Opening Clock for $label alarm", Toast.LENGTH_SHORT).show()
                        } catch (_: Exception) {
                            onRecordAction("SET_ALARM", "Set alarm for $label", "FAILED", "Clock app unavailable")
                            Toast.makeText(context, "Clock app not available", Toast.LENGTH_SHORT).show()
                        }
                    },
                    cal.get(java.util.Calendar.HOUR_OF_DAY),
                    cal.get(java.util.Calendar.MINUTE),
                    false
                )
                dialog.show()
            },
            shape = YuzinComponentShapes.Chip,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("custom_system_alarm_btn")
        ) {
            Icon(Icons.Rounded.Alarm, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Pick Custom Alarm Time", style = MaterialTheme.typography.labelMedium)
        }
    }
}

@Composable
private fun SearchAndCalendarCard(
    context: Context,
    onRecordAction: (type: String, summary: String, status: String, resultMessage: String) -> Unit,
    onOpenSearchDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    YuzinSurfaceCard(modifier = modifier.testTag("search_calendar_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Language,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(YuzinTheme.spacing.xs))
            Text(
                text = "Search & Calendar",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            YuzinPrimaryButton(
                onClick = onOpenSearchDialog,
                shape = YuzinComponentShapes.Chip,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Web Search", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
            YuzinTonalButton(
                onClick = {
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        data = Uri.parse("content://com.android.calendar/time/${System.currentTimeMillis()}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    try {
                        context.startActivity(intent)
                        onRecordAction("VIEW_CALENDAR", "Opened Android Calendar", "COMPLETED", "Calendar opened")
                    } catch (_: Exception) {
                        Toast.makeText(context, "Calendar app not found", Toast.LENGTH_SHORT).show()
                    }
                },
                shape = YuzinComponentShapes.Chip,
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Calendar", style = MaterialTheme.typography.labelMedium, maxLines = 1)
            }
        }
    }
}

@Composable
private fun SystemShortcutsCard(
    context: Context,
    onRecordAction: (type: String, summary: String, status: String, resultMessage: String) -> Unit,
    onOpenShareDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = YuzinTheme.colors
    YuzinSurfaceCard(modifier = modifier.testTag("system_shortcuts_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Apps,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(YuzinTheme.spacing.xs))
            Text(
                text = "System Shortcuts",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround
        ) {
            listOf(
                Triple("Camera", Icons.Rounded.CameraAlt) {
                    val intent = Intent(MediaStore.ACTION_IMAGE_CAPTURE).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    try {
                        context.startActivity(intent)
                        onRecordAction("OPEN_APP", "Opened Camera", "COMPLETED", "Camera opened")
                    } catch (_: Exception) {
                        Toast.makeText(context, "Camera not accessible", Toast.LENGTH_SHORT).show()
                    }
                },
                Triple("Clock", Icons.Rounded.AccessTime) {
                    val intent = Intent(AlarmClock.ACTION_SHOW_ALARMS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    try {
                        context.startActivity(intent)
                        onRecordAction("OPEN_APP", "Opened Clock", "COMPLETED", "Clock opened")
                    } catch (_: Exception) {
                        Toast.makeText(context, "Clock app not accessible", Toast.LENGTH_SHORT).show()
                    }
                },
                Triple("Settings", Icons.Rounded.Settings) {
                    val intent = Intent(Settings.ACTION_SETTINGS).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                    try {
                        context.startActivity(intent)
                        onRecordAction("OPEN_APP", "Opened Settings", "COMPLETED", "Settings opened")
                    } catch (_: Exception) {
                        Toast.makeText(context, "Settings not accessible", Toast.LENGTH_SHORT).show()
                    }
                },
                Triple("Share", Icons.Rounded.Share) {
                    onOpenShareDialog()
                }
            ).forEach { (label, icon, action) ->
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .clip(YuzinComponentShapes.Chip)
                        .clickable { action() }
                        .padding(YuzinTheme.spacing.xxs)
                ) {
                    Surface(
                        shape = CircleShape,
                        color = semantic.selectedContainer,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = label,
                                tint = semantic.selectedContent,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun InstantCreateCard(
    onOpenReminderDialog: () -> Unit,
    onOpenNoteDialog: () -> Unit,
    onOpenTaskDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    YuzinSurfaceCard(modifier = modifier.testTag("instant_create_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.Bolt,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(YuzinTheme.spacing.xs))
            Text(
                text = "Instant Create",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            OutlinedButton(
                onClick = onOpenReminderDialog,
                shape = YuzinComponentShapes.Chip,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("quick_add_reminder")
            ) {
                Text(
                    text = "+ Reminder",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }
            OutlinedButton(
                onClick = onOpenNoteDialog,
                shape = YuzinComponentShapes.Chip,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("quick_add_note")
            ) {
                Text(
                    text = "+ Note",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }
            OutlinedButton(
                onClick = onOpenTaskDialog,
                shape = YuzinComponentShapes.Chip,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("quick_add_task")
            ) {
                Text(
                    text = "+ Task",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }
        }
    }
}
