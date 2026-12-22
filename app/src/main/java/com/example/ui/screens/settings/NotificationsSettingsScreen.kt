package com.example.ui.screens.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.YuzinBannerSeverity
import com.example.ui.components.YuzinOutlinedButton
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinStatusBanner
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.screens.actions.ActiveRingingBanner
import com.example.ui.screens.actions.ClockSoundPreferencesCard
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.resolveYuzinWindowSize
import com.example.ui.viewmodel.YuzinViewModel
import androidx.compose.ui.platform.LocalContext
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationsSettingsScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onNavigateToActions: () -> Unit
) {
    val context = LocalContext.current
    val profile by viewModel.userProfile.collectAsStateWithLifecycle()
    val spokenTimersEnabled by viewModel.spokenTimersEnabled.collectAsStateWithLifecycle()
    val hideSensitiveOnLockScreen by viewModel.hideSensitiveReminderOnLockScreen.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Text(
                        text = "Notifications",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("notifications_screen_title")
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("notifications_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars),
            contentAlignment = Alignment.TopCenter
        ) {
            val windowSize = resolveYuzinWindowSize(maxWidth)
            val horizontalPad = YuzinTheme.spacing.screenHorizontalPadding(windowSize)

            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.md)
            ) {
                ActiveRingingBanner()

                if (profile.globalNotificationsPaused) {
                    YuzinStatusBanner(
                        title = "All Proactive Alerts Paused",
                        message = "Background check-ins, briefings, and proactive notifications are temporarily paused.",
                        severity = YuzinBannerSeverity.WARNING,
                        modifier = Modifier.testTag("notifications_paused_banner")
                    )
                }

                YuzinSectionHeader(
                    title = "Master Controls",
                    subtitle = "Decide when Yuzin can notify you or offer proactive follow-ups."
                )

                YuzinSurfaceCard {
                    NotificationSwitchRow(
                        title = "Pause All Proactive Alerts",
                        subtitle = "Immediately mute proactive check-ins, briefings, and alerts.",
                        checked = profile.globalNotificationsPaused,
                        onCheckedChange = { viewModel.setGlobalNotificationsPaused(it) },
                        testTag = "notif_settings_pause_all_switch"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    NotificationSwitchRow(
                        title = "Proactive Companion",
                        subtitle = "Offer optional follow-ups and helpful check-ins based on plans you mention.",
                        checked = profile.proactiveEnabled,
                        onCheckedChange = { viewModel.setProactiveEnabled(it) },
                        testTag = "notif_settings_proactive_switch"
                    )
                }

                YuzinSectionHeader(
                    title = "Alert Categories",
                    subtitle = "Fine-tune reminders, spoken alerts, follow-ups, and briefings."
                )

                YuzinSurfaceCard {
                    NotificationSwitchRow(
                        title = "Reminder notifications",
                        subtitle = "Local alerts when your scheduled reminders are due.",
                        checked = profile.reminderNotificationsEnabled,
                        onCheckedChange = { viewModel.setGranularNotificationControls(remindersEnabled = it) },
                        testTag = "notif_settings_reminders_switch"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    NotificationSwitchRow(
                        title = "Spoken reminder announcements",
                        subtitle = "Read due reminders aloud when voice output is active.",
                        checked = profile.spokenRemindersEnabled,
                        onCheckedChange = { viewModel.setSpokenRemindersEnabled(it) },
                        testTag = "notif_settings_spoken_reminders_switch"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    NotificationSwitchRow(
                        title = "Spoken timer announcements",
                        subtitle = "Announce completed timers aloud in your selected language.",
                        checked = spokenTimersEnabled,
                        onCheckedChange = { viewModel.setSpokenTimersEnabled(it) },
                        testTag = "notif_settings_spoken_timers_switch"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    NotificationSwitchRow(
                        title = "Hide reminder details on lock screen",
                        subtitle = "Speak and show only generic reminder alerts while the device is locked.",
                        checked = hideSensitiveOnLockScreen,
                        onCheckedChange = { viewModel.setHideSensitiveReminderOnLockScreen(it) },
                        testTag = "notif_settings_lockscreen_privacy_switch"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    NotificationSwitchRow(
                        title = "Follow-up & check-in alerts",
                        subtitle = "Gentle notifications for approved plans and commitments.",
                        checked = profile.followUpNotificationsEnabled,
                        onCheckedChange = { viewModel.setGranularNotificationControls(followUpsEnabled = it) },
                        testTag = "notif_settings_followups_switch"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    NotificationSwitchRow(
                        title = "Daily briefing notifications",
                        subtitle = "Morning or evening summaries of reminders, tasks, and plans.",
                        checked = profile.briefingNotificationsEnabled,
                        onCheckedChange = { viewModel.setGranularNotificationControls(briefingsEnabled = it) },
                        testTag = "notif_settings_briefings_switch"
                    )
                }

                YuzinSectionHeader(
                    title = "Proactive Schedule & Quiet Hours",
                    subtitle = "Respects Android Do Not Disturb settings."
                )

                YuzinSurfaceCard {
                    NotificationSwitchRow(
                        title = "Intelligent Check-ins",
                        subtitle = "Permission-based follow-ups on items you confirmed.",
                        checked = profile.checkInsEnabled,
                        onCheckedChange = { viewModel.setCheckInsEnabled(it) },
                        testTag = "notif_settings_checkins_switch"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    NotificationSwitchRow(
                        title = "Daily Summary Briefing",
                        subtitle = "Deliver a concise digest of your day.",
                        checked = profile.dailySummaryEnabled,
                        onCheckedChange = { viewModel.setDailySummaryEnabled(it) },
                        testTag = "notif_settings_daily_summary_switch"
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    NotificationSwitchRow(
                        title = "Quiet Hours",
                        subtitle = "${formatTime(profile.quietHoursStartHour, profile.quietHoursStartMinute)} – ${formatTime(profile.quietHoursEndHour, profile.quietHoursEndMinute)} • Respects Android DND",
                        checked = profile.quietHoursEnabled,
                        onCheckedChange = { enabled ->
                            viewModel.setQuietHours(
                                enabled = enabled,
                                startH = profile.quietHoursStartHour,
                                startM = profile.quietHoursStartMinute,
                                endH = profile.quietHoursEndHour,
                                endM = profile.quietHoursEndMinute,
                                allowUrgent = profile.allowUrgentDuringQuietHours
                            )
                        },
                        testTag = "notif_settings_quiet_hours_switch"
                    )
                }

                YuzinSectionHeader(
                    title = "Clock, Reminder & Alarm Sounds",
                    subtitle = "Choose and preview distinct built-in tones."
                )

                ClockSoundPreferencesCard(context = context)

                YuzinOutlinedButton(
                    onClick = onNavigateToActions,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("notif_open_actions_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.size(8.dp))
                    Text("Manage Reminders, Follow-ups & Briefings")
                }

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
            }
        }
    }
}

@Composable
private fun NotificationSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = YuzinTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag(testTag)
        )
    }
}

private fun formatTime(hour24: Int, minute: Int): String {
    val period = if (hour24 >= 12) "PM" else "AM"
    val hour12 = when (val h = hour24 % 12) {
        0 -> 12
        else -> h
    }
    return String.format(Locale.getDefault(), "%d:%02d %s", hour12, minute, period)
}
