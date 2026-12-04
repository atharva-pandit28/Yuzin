package com.example.ui.screens.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.domain.contacts.ContactCandidate
import com.example.domain.contacts.ContactLookupService
import com.example.domain.contacts.ContactPhoneOption
import com.example.domain.proactive.FollowUpCandidate
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.training.behaviour.FeedbackIssueType
import com.example.domain.training.behaviour.FeedbackRating
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import com.example.ui.viewmodel.DueCallReminderPrompt
import com.example.ui.viewmodel.PendingContactResolution
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Coherent single-surface priority banner slot so multiple background notices never stack noisily.
 */
@Composable
fun ChatBannerSlot(
    banner: ChatBannerModel?,
    micPermissionDeniedPermanently: Boolean,
    speechState: SpeechRecognitionState,
    onOpenMicSettings: () -> Unit,
    onRetryVoice: () -> Unit,
    onDismissError: () -> Unit,
    onReviewConflicts: () -> Unit,
    onDismissAccountStatus: () -> Unit,
    onDismissVoiceNotice: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (banner == null) return
    val semantic = YuzinTheme.colors

    val containerColor = when (banner.kind) {
        ChatBannerKind.ERROR -> semantic.errorContainer
        ChatBannerKind.SYNC_CONFLICT -> semantic.warningContainer
        ChatBannerKind.ACCOUNT_STATUS, ChatBannerKind.VOICE_NOTICE -> semantic.infoContainer
    }
    val contentColor = when (banner.kind) {
        ChatBannerKind.ERROR -> semantic.onErrorContainer
        ChatBannerKind.SYNC_CONFLICT -> semantic.onWarningContainer
        ChatBannerKind.ACCOUNT_STATUS, ChatBannerKind.VOICE_NOTICE -> semantic.onInfoContainer
    }
    val iconTint = when (banner.kind) {
        ChatBannerKind.ERROR -> semantic.error
        ChatBannerKind.SYNC_CONFLICT -> semantic.warning
        ChatBannerKind.ACCOUNT_STATUS, ChatBannerKind.VOICE_NOTICE -> MaterialTheme.colorScheme.primary
    }
    val icon = when (banner.kind) {
        ChatBannerKind.ERROR, ChatBannerKind.SYNC_CONFLICT -> Icons.Rounded.WarningAmber
        ChatBannerKind.ACCOUNT_STATUS -> Icons.Rounded.AccountCircle
        ChatBannerKind.VOICE_NOTICE -> Icons.Rounded.Info
    }

    val bannerModifier = when (banner.kind) {
        ChatBannerKind.SYNC_CONFLICT -> modifier.fillMaxWidth().testTag("chat_sync_conflict_banner")
        ChatBannerKind.ACCOUNT_STATUS -> modifier.fillMaxWidth().testTag("chat_account_status_banner")
        else -> modifier.fillMaxWidth().testTag("chat_priority_banner")
    }

    Surface(
        color = containerColor,
        modifier = bannerModifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = banner.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = contentColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (banner.queuedNoticeCount > 0) {
                    Text(
                        text = "+${banner.queuedNoticeCount} more notice(s)",
                        style = MaterialTheme.typography.labelSmall,
                        color = contentColor.copy(alpha = 0.78f)
                    )
                }
            }

            when (banner.kind) {
                ChatBannerKind.ERROR -> {
                    if (micPermissionDeniedPermanently) {
                        TextButton(
                            onClick = onOpenMicSettings,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("open_mic_settings_btn")
                        ) {
                            Text("Settings", style = MaterialTheme.typography.labelLarge, color = iconTint)
                        }
                    } else if (speechState is SpeechRecognitionState.Error) {
                        TextButton(
                            onClick = onRetryVoice,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("voice_retry_button")
                        ) {
                            Text("Retry", style = MaterialTheme.typography.labelLarge, color = iconTint)
                        }
                    }
                    IconButton(
                        onClick = onDismissError,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss error",
                            tint = contentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                ChatBannerKind.SYNC_CONFLICT -> {
                    TextButton(
                        onClick = onReviewConflicts,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("chat_resolve_conflicts_btn")
                    ) {
                        Text("Review", style = MaterialTheme.typography.labelLarge, color = iconTint)
                    }
                }

                ChatBannerKind.ACCOUNT_STATUS -> {
                    IconButton(
                        onClick = onDismissAccountStatus,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("dismiss_account_status_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss account notice",
                            tint = contentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                ChatBannerKind.VOICE_NOTICE -> {
                    IconButton(
                        onClick = onDismissVoiceNotice,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss notice",
                            tint = contentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DueCallReminderCard(
    prompt: DueCallReminderPrompt,
    onCallNow: () -> Unit,
    onLater: () -> Unit,
    onDismiss: () -> Unit,
    onEditReminder: () -> Unit,
    onGrantContacts: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = YuzinComponentShapes.ActionCard,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("due_call_prompt_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Call,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Time to call ${prompt.displayName}.",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = if (prompt.isContactAvailable && !prompt.phoneNumber.isNullOrBlank()) {
                    "Would you like me to call ${prompt.displayName} on ${prompt.phoneNumber}?"
                } else {
                    prompt.unavailableReason ?: "Saved contact or number is no longer available."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (prompt.isContactAvailable) {
                    Button(
                        onClick = onCallNow,
                        shape = YuzinComponentShapes.Chip,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("due_call_now_btn")
                    ) {
                        Text("Call Now", style = MaterialTheme.typography.labelLarge)
                    }
                } else {
                    Button(
                        onClick = onEditReminder,
                        shape = YuzinComponentShapes.Chip,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("due_call_edit_btn")
                    ) {
                        Text("Edit Reminder", style = MaterialTheme.typography.labelMedium)
                    }
                    if (prompt.unavailableReason?.contains("permission", ignoreCase = true) == true) {
                        OutlinedButton(
                            onClick = onGrantContacts,
                            shape = YuzinComponentShapes.Chip,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Allow", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                OutlinedButton(
                    onClick = onLater,
                    shape = YuzinComponentShapes.Chip,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("due_call_later_btn")
                ) {
                    Text("Later", style = MaterialTheme.typography.labelLarge)
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("due_call_dismiss_btn")
                ) {
                    Text("Dismiss", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
fun PendingContactResolutionCard(
    pending: PendingContactResolution,
    onRequestPermission: () -> Unit,
    onSelectCandidate: (ContactCandidate) -> Unit,
    onSelectPhoneOption: (ContactCandidate, ContactPhoneOption) -> Unit,
    onSubmitManualNumber: (String) -> Unit,
    onSaveNormalReminder: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier
) {
    var manualPhone by remember(pending) { mutableStateOf("") }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = YuzinComponentShapes.ActionCard,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("pending_contact_resolution_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            when (pending) {
                is PendingContactResolution.AwaitingPermission -> {
                    Text(
                        text = "Contacts Access Needed",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "Allow READ_CONTACTS so Yuzin can match \"${pending.queryName}\" locally on your device.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = onRequestPermission,
                            shape = YuzinComponentShapes.Chip,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("allow_contacts_permission_btn")
                        ) {
                            Text("Allow Contacts", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = onSaveNormalReminder,
                            shape = YuzinComponentShapes.Chip,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("save_without_contact_btn")
                        ) {
                            Text("Normal Reminder", style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Cancel", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                is PendingContactResolution.DisambiguateContact -> {
                    Text(
                        text = "Select contact for \"${pending.queryName}\":",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    pending.candidates.take(5).forEach { candidate ->
                        val preview = candidate.phoneNumbers.firstOrNull()?.phoneNumber ?: "No number"
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = YuzinComponentShapes.Chip,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onSelectCandidate(candidate) }
                                .testTag("contact_candidate_${candidate.contactId}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Person,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${candidate.displayName} • $preview",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onSaveNormalReminder,
                            shape = YuzinComponentShapes.Chip,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("save_without_contact_btn")
                        ) {
                            Text("Normal Reminder", style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Cancel", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                is PendingContactResolution.DisambiguateNumber -> {
                    Text(
                        text = "Choose phone number for ${pending.candidate.displayName}:",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    pending.candidate.phoneNumbers.take(5).forEachIndexed { idx, opt ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = YuzinComponentShapes.Chip,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .clickable { onSelectPhoneOption(pending.candidate, opt) }
                                .testTag("contact_phone_option_$idx")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Call,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "${opt.label}: ${opt.phoneNumber}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                        Text("Cancel", style = MaterialTheme.typography.labelMedium)
                    }
                }

                is PendingContactResolution.NoMatchChoice -> {
                    Text(
                        text = if (pending.permissionDenied) {
                            "Contacts permission denied for \"${pending.queryName}\""
                        } else {
                            "No contact found for \"${pending.queryName}\""
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    OutlinedTextField(
                        value = manualPhone,
                        onValueChange = { manualPhone = it },
                        label = { Text("Enter phone number (optional)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manual_contact_phone_input")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onSubmitManualNumber(manualPhone) },
                            enabled = ContactLookupService.isValidManualPhoneNumber(manualPhone),
                            shape = YuzinComponentShapes.Chip,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("submit_manual_number_btn")
                        ) {
                            Text("Save Number", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = onSaveNormalReminder,
                            shape = YuzinComponentShapes.Chip,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("save_without_contact_btn")
                        ) {
                            Text("Normal Reminder", style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text("Cancel", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PendingFollowUpSuggestionCard(
    candidate: FollowUpCandidate,
    onConfirmFollowUp: () -> Unit,
    onMakeReminder: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = YuzinTheme.colors
    val timePreview = remember(candidate.suggestedTimeEpochMillis, candidate.isTimingUnclear) {
        candidate.suggestedTimeEpochMillis?.let { ts ->
            val fmt = SimpleDateFormat("EEE, MMM d • h:mm a", Locale.getDefault()).format(Date(ts))
            if (candidate.isTimingUnclear) "Suggested: $fmt (needs your timing)" else "Suggested: $fmt"
        } ?: "Timing needs your confirmation"
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = YuzinComponentShapes.ActionCard,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("pending_followup_suggestion_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = "Follow-up suggestion",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = candidate.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = candidate.confirmationPrompt,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = timePreview,
                style = MaterialTheme.typography.labelSmall,
                color = if (candidate.isTimingUnclear) semantic.warning else MaterialTheme.colorScheme.primary
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onConfirmFollowUp,
                    shape = YuzinComponentShapes.Chip,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("confirm_followup_btn")
                ) {
                    Text("Save Follow-up", style = MaterialTheme.typography.labelMedium)
                }
                OutlinedButton(
                    onClick = onMakeReminder,
                    shape = YuzinComponentShapes.Chip,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("convert_followup_reminder_btn")
                ) {
                    Text("Make Reminder", style = MaterialTheme.typography.labelMedium)
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("dismiss_followup_suggestion_btn")
                ) {
                    Text("Dismiss", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
fun ConversationFeedbackDialog(
    initialRating: FeedbackRating,
    onDismiss: () -> Unit,
    onSubmit: (FeedbackRating, Set<FeedbackIssueType>, String, String) -> Unit
) {
    var rating by remember { mutableStateOf(initialRating) }
    var selectedReasons by remember { mutableStateOf(setOf<FeedbackIssueType>()) }
    var correction by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .widthIn(max = 520.dp),
        title = {
            Text(
                text = "Response Feedback",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 380.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Feedback helps diagnose tone or clarity issues locally. Private chats do not enter training datasets unless you opt in later.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FeedbackIssueType.entries.forEach { reason ->
                        val active = reason in selectedReasons
                        FilterChip(
                            selected = active,
                            onClick = {
                                selectedReasons = if (active) selectedReasons - reason else selectedReasons + reason
                            },
                            label = { Text(reason.label, style = MaterialTheme.typography.labelSmall) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("feedback_reason_${reason.name}")
                        )
                    }
                }
                Text(
                    text = "Preferred response / correction (optional)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = correction,
                    onValueChange = { correction = it },
                    placeholder = {
                        Text(
                            text = "Enter preferred correction",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("feedback_correction_input")
                )
                Text(
                    text = "Notes (optional)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    placeholder = {
                        Text(
                            text = "Describe tone or clarity issue",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("feedback_note_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSubmit(rating, selectedReasons, correction, note) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("feedback_submit_btn")
            ) {
                Text("Submit Feedback")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}
