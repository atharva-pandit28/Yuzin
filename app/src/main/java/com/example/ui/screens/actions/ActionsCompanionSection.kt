package com.example.ui.screens.actions

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.EventNote
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Summarize
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.ProactiveFollowUp
import com.example.data.model.UserProfile
import com.example.domain.proactive.DailySummary
import com.example.domain.proactive.ProactiveManager
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinBannerSeverity
import com.example.ui.components.YuzinPrimaryButton
import com.example.ui.components.YuzinStatusBanner
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.YuzinViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProactiveSettingsView(
    profile: UserProfile,
    followUps: List<ProactiveFollowUp>,
    spokenTimersEnabled: Boolean,
    viewModel: YuzinViewModel,
    dailySummary: DailySummary?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val semantic = YuzinTheme.colors
    val hasCalendarPerm = ProactiveManager.hasCalendarPermission(context)

    val calendarPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.setCalendarAccessForBriefingEnabled(granted)
        if (!granted) {
            Toast.makeText(
                context,
                "Calendar permission denied. Briefings will not include calendar events.",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    LazyColumn(
        verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm),
        modifier = modifier
            .fillMaxSize()
            .testTag("companion_lazy_list"),
        contentPadding = PaddingValues(bottom = YuzinTheme.spacing.xl)
    ) {
        item(key = "proactive_master_card") {
            YuzinSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = YuzinTheme.spacing.xs)
                    ) {
                        Text(
                            text = "Proactive Companion",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Detect conversational plans and offer opt-in follow-ups, check-ins, and briefings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = profile.proactiveEnabled,
                        onCheckedChange = { viewModel.setProactiveEnabled(it) },
                        modifier = Modifier.testTag("switch_proactive_companion")
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = YuzinTheme.spacing.xs)
                    ) {
                        Text(
                            text = "Pause All Proactive Activity",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Immediately halt check-ins, briefings, and proactive notifications.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = profile.globalNotificationsPaused,
                        onCheckedChange = { viewModel.setGlobalNotificationsPaused(it) },
                        modifier = Modifier.testTag("switch_pause_proactive")
                    )
                }

                if (profile.globalNotificationsPaused) {
                    YuzinStatusBanner(
                        title = "Proactive Activity Paused",
                        message = "No background check-ins or briefings will fire.",
                        severity = YuzinBannerSeverity.WARNING
                    )
                }
            }
        }

        item(key = "followups_card") {
            YuzinSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Contextual Follow-ups (${followUps.size})",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Only confirmed items become active check-ins.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (followUps.isNotEmpty()) {
                        TextButton(
                            onClick = { viewModel.clearAllFollowUps() },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("clear_all_followups_btn")
                        ) {
                            Text(
                                text = "Clear All",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                if (followUps.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(YuzinComponentShapes.Card)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                            .padding(YuzinTheme.spacing.md),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.EventNote,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "No contextual follow-ups yet",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "When Proactive Companion is ON, Yuzin will ask before saving plans or commitments you share.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)) {
                        followUps.forEach { item ->
                            ProactiveFollowUpCard(
                                item = item,
                                onApprove = { viewModel.approveFollowUp(item.id) },
                                onComplete = { viewModel.completeFollowUp(item.id) },
                                onPostpone = { viewModel.postponeFollowUp(item.id) },
                                onConvertReminder = {
                                    val now = System.currentTimeMillis()
                                    val due = item.suggestedTimeEpochMillis?.takeIf { it > now + 60_000L }
                                        ?: (now + 3L * 3600_000L)
                                    viewModel.convertFollowUpToReminder(item, due)
                                },
                                onConvertTask = { viewModel.convertFollowUpToTask(item) },
                                onDismiss = { viewModel.dismissFollowUp(item.id) },
                                onDelete = { viewModel.deleteFollowUp(item.id) }
                            )
                        }
                    }
                }
            }
        }

        item(key = "intelligent_checkins_card") {
            YuzinSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = YuzinTheme.spacing.xs)
                    ) {
                        Text(
                            text = "Intelligent Check-ins",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Light, permission-based follow-ups on approved commitments",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = profile.checkInsEnabled,
                        onCheckedChange = { enabled -> viewModel.setCheckInsEnabled(enabled) },
                        modifier = Modifier.testTag("switch_checkins_enabled")
                    )
                }

                if (profile.checkInsEnabled) {
                    Text(
                        text = "Check-in Frequency:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)) {
                        listOf("MINIMAL" to "Minimal", "LOW" to "Low", "BALANCED" to "Balanced").forEach { (key, label) ->
                            FilterChip(
                                selected = profile.checkInFrequency.equals(key, ignoreCase = true) ||
                                    (key == "LOW" && profile.checkInFrequency.equals("ONCE_DAILY", ignoreCase = true)),
                                onClick = { viewModel.setCheckInFrequency(key) },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("freq_chip_${key.lowercase()}")
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { viewModel.triggerCheckInNow() },
                        shape = YuzinComponentShapes.Chip,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Psychology, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Preview Next Check-in In Chat", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        item(key = "daily_briefing_card") {
            YuzinSurfaceCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = YuzinTheme.spacing.xs)
                    ) {
                        Text(
                            text = "Daily Briefing",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Concise summary of reminders, tasks, follow-ups & plans",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = profile.dailySummaryEnabled,
                        onCheckedChange = { viewModel.setDailySummaryEnabled(it) },
                        modifier = Modifier.testTag("switch_daily_briefing")
                    )
                }

                if (profile.dailySummaryEnabled) {
                    Text(
                        text = "Briefing Cadence:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)) {
                        listOf("MORNING" to "Morning", "EVENING" to "Evening", "BOTH" to "Both").forEach { (key, label) ->
                            FilterChip(
                                selected = profile.dailySummaryPreference.equals(key, ignoreCase = true),
                                onClick = {
                                    viewModel.setDailySummaryPreferences(
                                        profile.morningSummaryHour,
                                        profile.morningSummaryMinute,
                                        key,
                                        profile.eveningSummaryHour,
                                        profile.eveningSummaryMinute
                                    )
                                },
                                label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                                modifier = Modifier.minimumInteractiveComponentSize()
                            )
                        }
                    }

                    if (profile.dailySummaryPreference != "EVENING") {
                        HourStepperRow(
                            label = "Morning time",
                            hour = profile.morningSummaryHour,
                            minute = profile.morningSummaryMinute,
                            onAdjustHour = { delta ->
                                val nextH = (profile.morningSummaryHour + delta + 24) % 24
                                viewModel.setDailySummaryPreferences(
                                    nextH,
                                    profile.morningSummaryMinute,
                                    profile.dailySummaryPreference,
                                    profile.eveningSummaryHour,
                                    profile.eveningSummaryMinute
                                )
                            }
                        )
                    }

                    if (profile.dailySummaryPreference != "MORNING") {
                        HourStepperRow(
                            label = "Evening time",
                            hour = profile.eveningSummaryHour,
                            minute = profile.eveningSummaryMinute,
                            onAdjustHour = { delta ->
                                val nextH = (profile.eveningSummaryHour + delta + 24) % 24
                                viewModel.setDailySummaryPreferences(
                                    profile.morningSummaryHour,
                                    profile.morningSummaryMinute,
                                    profile.dailySummaryPreference,
                                    nextH,
                                    profile.eveningSummaryMinute
                                )
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = YuzinTheme.spacing.xs)
                        ) {
                            Text(
                                text = "Include Device Calendar Events",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = if (!hasCalendarPerm) "Optional • Requests local READ_CALENDAR permission when enabled"
                                else "Calendar permission granted locally",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = profile.calendarAccessForBriefingEnabled && hasCalendarPerm,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    if (ProactiveManager.hasCalendarPermission(context)) {
                                        viewModel.setCalendarAccessForBriefingEnabled(true)
                                    } else {
                                        calendarPermissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                                    }
                                } else {
                                    viewModel.setCalendarAccessForBriefingEnabled(false)
                                }
                            },
                            modifier = Modifier.testTag("switch_briefing_calendar")
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = { viewModel.loadDailySummaryPreview() },
                            shape = YuzinComponentShapes.Chip,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("preview_briefing_btn")
                        ) {
                            Icon(Icons.Rounded.Summarize, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Preview Briefing", style = MaterialTheme.typography.labelMedium)
                        }
                        YuzinPrimaryButton(
                            onClick = { viewModel.sendDailyBriefingToChat() },
                            shape = YuzinComponentShapes.Chip,
                            modifier = Modifier.testTag("send_briefing_chat_btn")
                        ) {
                            Text("Send to Chat", style = MaterialTheme.typography.labelMedium)
                        }
                    }

                    if (dailySummary != null) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = YuzinComponentShapes.Card,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("daily_briefing_preview_card")
                        ) {
                            Text(
                                text = dailySummary.summaryBody,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(YuzinTheme.spacing.sm)
                            )
                        }
                    }
                }
            }
        }

        item(key = "notification_categories_card") {
            YuzinSurfaceCard {
                Text(
                    text = "Notification & Voice Announcements",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )

                CompanionSwitchRow(
                    title = "Reminder notifications",
                    checked = profile.reminderNotificationsEnabled,
                    onCheckedChange = { viewModel.setGranularNotificationControls(remindersEnabled = it) },
                    testTag = "switch_notif_reminders"
                )
                CompanionSwitchRow(
                    title = "Spoken reminder announcements",
                    checked = profile.spokenRemindersEnabled,
                    onCheckedChange = { viewModel.setSpokenRemindersEnabled(it) },
                    testTag = "reminders_spoken_toggle"
                )
                CompanionSwitchRow(
                    title = "Spoken timer announcements",
                    checked = spokenTimersEnabled,
                    onCheckedChange = { viewModel.setSpokenTimersEnabled(it) },
                    testTag = "companion_timer_spoken_toggle"
                )
                CompanionSwitchRow(
                    title = "Follow-up & check-in alerts",
                    checked = profile.followUpNotificationsEnabled,
                    onCheckedChange = { viewModel.setGranularNotificationControls(followUpsEnabled = it) },
                    testTag = "switch_notif_followups"
                )
                CompanionSwitchRow(
                    title = "Daily briefing notifications",
                    checked = profile.briefingNotificationsEnabled,
                    onCheckedChange = { viewModel.setGranularNotificationControls(briefingsEnabled = it) },
                    testTag = "switch_notif_briefings"
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = YuzinTheme.spacing.xs)
                    ) {
                        Text(
                            text = "Quiet Hours",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${formatClockHour(profile.quietHoursStartHour, profile.quietHoursStartMinute)} – ${formatClockHour(profile.quietHoursEndHour, profile.quietHoursEndMinute)} • Respects Android DND",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = profile.quietHoursEnabled,
                        onCheckedChange = {
                            viewModel.setQuietHours(
                                it,
                                profile.quietHoursStartHour,
                                profile.quietHoursStartMinute,
                                profile.quietHoursEndHour,
                                profile.quietHoursEndMinute,
                                profile.allowUrgentDuringQuietHours
                            )
                        },
                        modifier = Modifier.testTag("switch_quiet_hours")
                    )
                }

                if (profile.quietHoursEnabled) {
                    HourStepperRow(
                        label = "Quiet starts",
                        hour = profile.quietHoursStartHour,
                        minute = profile.quietHoursStartMinute,
                        onAdjustHour = { delta ->
                            val nextH = (profile.quietHoursStartHour + delta + 24) % 24
                            viewModel.setQuietHours(
                                true,
                                nextH,
                                profile.quietHoursStartMinute,
                                profile.quietHoursEndHour,
                                profile.quietHoursEndMinute,
                                profile.allowUrgentDuringQuietHours
                            )
                        }
                    )
                    HourStepperRow(
                        label = "Quiet ends",
                        hour = profile.quietHoursEndHour,
                        minute = profile.quietHoursEndMinute,
                        onAdjustHour = { delta ->
                            val nextH = (profile.quietHoursEndHour + delta + 24) % 24
                            viewModel.setQuietHours(
                                true,
                                profile.quietHoursStartHour,
                                profile.quietHoursStartMinute,
                                nextH,
                                profile.quietHoursEndMinute,
                                profile.allowUrgentDuringQuietHours
                            )
                        }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Allow urgent reminders during quiet hours",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Checkbox(
                            checked = profile.allowUrgentDuringQuietHours,
                            onCheckedChange = {
                                viewModel.setQuietHours(
                                    profile.quietHoursEnabled,
                                    profile.quietHoursStartHour,
                                    profile.quietHoursStartMinute,
                                    profile.quietHoursEndHour,
                                    profile.quietHoursEndMinute,
                                    it
                                )
                            },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CompanionSwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .weight(1f)
                .padding(end = YuzinTheme.spacing.xs)
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun ProactiveFollowUpCard(
    item: ProactiveFollowUp,
    onApprove: () -> Unit,
    onComplete: () -> Unit,
    onPostpone: () -> Unit,
    onConvertReminder: () -> Unit,
    onConvertTask: () -> Unit,
    onDismiss: () -> Unit,
    onDelete: () -> Unit
) {
    val semantic = YuzinTheme.colors
    val (statusLabel, badgeBg, badgeFg) = when (item.status) {
        "SUGGESTED" -> Triple("Awaiting approval", semantic.warningContainer, semantic.onWarningContainer)
        "APPROVED" -> Triple("Active", semantic.selectedContainer, semantic.selectedContent)
        "SNOOZED" -> Triple("Postponed", semantic.warningContainer, semantic.onWarningContainer)
        "COMPLETED" -> Triple("Completed", semantic.successContainer, semantic.onSuccessContainer)
        "CONVERTED_REMINDER" -> Triple("Reminder", semantic.successContainer, semantic.onSuccessContainer)
        "CONVERTED_TASK" -> Triple("Task", semantic.successContainer, semantic.onSuccessContainer)
        "DISMISSED" -> Triple("Dismissed", semantic.disabledContainer, semantic.disabledContent)
        else -> Triple(item.status, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val displayTime = item.snoozeUntilEpochMillis ?: item.suggestedTimeEpochMillis

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("followup_card_${item.id}"),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = YuzinComponentShapes.Card,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(YuzinTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xxs)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f).padding(end = YuzinTheme.spacing.xs)
                )
                YuzinBadge(
                    label = statusLabel,
                    containerColor = badgeBg,
                    contentColor = badgeFg
                )
            }

            if (item.contextSnippet.isNotBlank()) {
                Text(
                    text = item.contextSnippet,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2
                )
            }

            if (displayTime != null) {
                val timeStr = remember(displayTime) {
                    SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(Date(displayTime))
                }
                Text(
                    text = "Target: $timeStr",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (item.status == "SUGGESTED") {
                    item {
                        FilledTonalButton(
                            onClick = onApprove,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("followup_approve_${item.id}")
                        ) {
                            Text("Approve", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                if (item.status in setOf("APPROVED", "SNOOZED")) {
                    item {
                        FilledTonalButton(
                            onClick = onComplete,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("followup_complete_${item.id}")
                        ) {
                            Text("Complete", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = onPostpone,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("followup_postpone_${item.id}")
                        ) {
                            Text("Postpone 2h", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = onConvertReminder,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("followup_to_reminder_${item.id}")
                        ) {
                            Text("Reminder", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = onConvertTask,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("followup_to_task_${item.id}")
                        ) {
                            Text("Task", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                if (item.status in setOf("SUGGESTED", "APPROVED", "SNOOZED")) {
                    item {
                        TextButton(
                            onClick = onDismiss,
                            modifier = Modifier.heightIn(min = 48.dp).testTag("followup_dismiss_${item.id}")
                        ) {
                            Text("Dismiss", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
                item {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.size(48.dp).testTag("followup_delete_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Delete,
                            contentDescription = "Delete Follow-up",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HourStepperRow(
    label: String,
    hour: Int,
    minute: Int,
    onAdjustHour: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = "$label: ${formatClockHour(hour, minute)}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedButton(
                onClick = { onAdjustHour(-1) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("-1h", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = { onAdjustHour(1) },
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("+1h", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}
