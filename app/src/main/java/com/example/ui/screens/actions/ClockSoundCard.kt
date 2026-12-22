package com.example.ui.screens.actions

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlarmOn
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.domain.proactive.AlarmTone
import com.example.domain.proactive.ProactiveManager
import com.example.domain.proactive.ReminderTone
import com.example.domain.proactive.RingKind
import com.example.domain.proactive.YuzinSoundEngine
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme

/**
 * Prominent banner shown whenever a Yuzin alarm, timer, reminder sound, or tone preview is active.
 */
@Composable
fun ActiveRingingBanner(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activeRing by YuzinSoundEngine.activeRinging.collectAsStateWithLifecycle()

    AnimatedVisibility(visible = activeRing != null) {
        activeRing?.let { ring ->
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                shape = YuzinComponentShapes.Card,
                tonalElevation = 2.dp,
                modifier = modifier
                    .fillMaxWidth()
                    .testTag("active_ringing_banner")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = YuzinTheme.spacing.sm, vertical = YuzinTheme.spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (ring.kind == RingKind.ALARM_TIMER) {
                                Icons.Rounded.AlarmOn
                            } else {
                                Icons.Rounded.NotificationsActive
                            },
                            contentDescription = "Active sound",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(YuzinTheme.spacing.xs))
                        Column {
                            Text(
                                text = when (ring.kind) {
                                    RingKind.ALARM_TIMER -> "Alarm Ringing"
                                    RingKind.REMINDER -> "Reminder Alert"
                                    RingKind.PREVIEW -> "Previewing Tone"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                text = ring.label,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(YuzinTheme.spacing.xs))
                    Button(
                        onClick = { YuzinSoundEngine.stopActiveAlert(context) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        shape = YuzinComponentShapes.Chip,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("stop_active_alarm_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (ring.isPreview) "Stop" else "Stop Alarm")
                    }
                }
            }
        }
    }
}

/**
 * Shared reminder & alarm tone selector with built-in Yuzin WAV previews and sound/vibration controls.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ClockSoundPreferencesCard(
    context: Context,
    modifier: Modifier = Modifier
) {
    val soundSettings by YuzinSoundEngine.settings.collectAsStateWithLifecycle()
    val activeRing by YuzinSoundEngine.activeRinging.collectAsStateWithLifecycle()

    LaunchedEffect(context) {
        YuzinSoundEngine.ensureLoaded(context)
        ProactiveManager.ensureNotificationChannels(context)
    }

    // Stop tone preview cleanly when leaving the screen
    DisposableEffect(Unit) {
        onDispose {
            if (YuzinSoundEngine.activeRinging.value?.isPreview == true) {
                YuzinSoundEngine.stopActiveAlert(context)
            }
        }
    }

    val isPreviewingReminder = activeRing?.isPreview == true &&
        activeRing?.toneId == soundSettings.reminderTone.id &&
        activeRing?.targetId == -1L
    val isPreviewingAlarm = activeRing?.isPreview == true &&
        activeRing?.toneId == soundSettings.alarmTone.id &&
        activeRing?.targetId == -2L

    YuzinSurfaceCard(modifier = modifier.testTag("clock_sound_preferences_card")) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(YuzinTheme.spacing.xs))
            Column {
                Text(
                    text = "Reminder & Alarm Sounds",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Distinct built-in Yuzin tones for reminders vs. alarms and timers.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Reminder tone selector + preview
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Reminder tone",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = soundSettings.reminderTone.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = {
                    if (isPreviewingReminder) {
                        YuzinSoundEngine.stopActiveAlert(context)
                    } else {
                        YuzinSoundEngine.previewReminderTone(context, soundSettings.reminderTone)
                    }
                },
                enabled = soundSettings.reminderTone != ReminderTone.SILENT,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("preview_reminder_tone_btn")
            ) {
                Icon(
                    imageVector = if (isPreviewingReminder) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPreviewingReminder) "Stop reminder tone preview" else "Preview reminder tone",
                    tint = if (soundSettings.reminderTone != ReminderTone.SILENT) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    }
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ReminderTone.entries.forEach { tone ->
                FilterChip(
                    selected = soundSettings.reminderTone == tone,
                    onClick = {
                        YuzinSoundEngine.setReminderTone(context, tone)
                        if (tone != ReminderTone.SILENT) {
                            YuzinSoundEngine.previewReminderTone(context, tone)
                        } else {
                            YuzinSoundEngine.stopActiveAlert(context)
                        }
                    },
                    label = { Text(tone.displayName, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("reminder_tone_chip_${tone.id}")
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        // Alarm & timer tone selector + preview
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Alarm & timer tone",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = soundSettings.alarmTone.description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = {
                    if (isPreviewingAlarm) {
                        YuzinSoundEngine.stopActiveAlert(context)
                    } else {
                        YuzinSoundEngine.previewAlarmTone(context, soundSettings.alarmTone)
                    }
                },
                enabled = soundSettings.alarmTone != AlarmTone.SILENT,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("preview_alarm_tone_btn")
            ) {
                Icon(
                    imageVector = if (isPreviewingAlarm) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPreviewingAlarm) "Stop alarm tone preview" else "Preview alarm tone",
                    tint = if (soundSettings.alarmTone != AlarmTone.SILENT) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                    }
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            AlarmTone.entries.forEach { tone ->
                FilterChip(
                    selected = soundSettings.alarmTone == tone,
                    onClick = {
                        YuzinSoundEngine.setAlarmTone(context, tone)
                        if (tone != AlarmTone.SILENT) {
                            YuzinSoundEngine.previewAlarmTone(context, tone)
                        } else {
                            YuzinSoundEngine.stopActiveAlert(context)
                        }
                    },
                    label = { Text(tone.displayName, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("alarm_tone_chip_${tone.id}")
                )
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        SoundToggleRow(
            title = "Reminder sound",
            subtitle = "Play selected chime when reminders arrive",
            checked = soundSettings.reminderSoundEnabled,
            onCheckedChange = { YuzinSoundEngine.setReminderSoundEnabled(context, it) },
            testTag = "clock_reminder_sound_switch"
        )
        SoundToggleRow(
            title = "Alarm & timer sound",
            subtitle = "Play melodic alarm loop when timers finish",
            checked = soundSettings.alarmSoundEnabled,
            onCheckedChange = { YuzinSoundEngine.setAlarmSoundEnabled(context, it) },
            testTag = "clock_alarm_sound_switch"
        )
        SoundToggleRow(
            title = "Vibration",
            subtitle = "Vibrate alongside sound alerts when enabled",
            checked = soundSettings.vibrationEnabled,
            onCheckedChange = { YuzinSoundEngine.setVibrationEnabled(context, it) },
            testTag = "clock_vibration_switch"
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.VolumeUp,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
            Text(
                text = "Respects Android Do Not Disturb and system volume.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SoundToggleRow(
    title: String,
    subtitle: String,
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
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = YuzinTheme.spacing.sm)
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
