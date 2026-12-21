package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.ScheduledReminder
import com.example.domain.contacts.ContactCandidate
import com.example.domain.contacts.ContactLookupService
import com.example.domain.contacts.ContactMatchResult
import com.example.domain.proactive.ProactiveTimeParser
import com.example.ui.components.YuzinBoundedDialog
import com.example.ui.components.YuzinDestructiveButton
import com.example.ui.components.YuzinPrimaryButton
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme

@Composable
internal fun ConfirmDeleteDialog(
    title: String,
    message: String,
    confirmLabel: String = "Delete",
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = title,
        confirmButton = {
            YuzinDestructiveButton(
                onClick = onConfirm,
                modifier = Modifier.testTag("confirm_delete_button")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurface)
            }
        }
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
internal fun CustomTimerDialog(
    onDismiss: () -> Unit,
    onConfirm: (durationSeconds: Int, label: String) -> Unit
) {
    var minutesText by remember { mutableStateOf("5") }
    var secondsText by remember { mutableStateOf("0") }
    var labelText by remember { mutableStateOf("Focus Timer") }
    val minutes = minutesText.toIntOrNull() ?: 0
    val seconds = (secondsText.toIntOrNull() ?: 0).coerceIn(0, 59)
    val totalSeconds = (minutes * 60) + seconds

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Start Custom Timer",
        confirmButton = {
            YuzinPrimaryButton(
                onClick = {
                    if (totalSeconds > 0) {
                        onConfirm(totalSeconds, labelText.trim().ifBlank { "Yuzin Timer" })
                    }
                },
                enabled = totalSeconds > 0,
                modifier = Modifier.testTag("start_custom_timer_button")
            ) {
                Text("Start Timer")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurface)
            }
        }
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
        ) {
            OutlinedTextField(
                value = minutesText,
                onValueChange = { input ->
                    if (input.all { it.isDigit() } && input.length <= 4) {
                        minutesText = input
                    }
                },
                label = { Text("Minutes") },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("custom_timer_minutes_input")
            )
            OutlinedTextField(
                value = secondsText,
                onValueChange = { input ->
                    if (input.all { it.isDigit() } && input.length <= 2) {
                        secondsText = input
                    }
                },
                label = { Text("Seconds") },
                singleLine = true,
                modifier = Modifier
                    .weight(1f)
                    .testTag("custom_timer_seconds_input")
            )
        }
        OutlinedTextField(
            value = labelText,
            onValueChange = { labelText = it },
            label = { Text("Label (optional)") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("custom_timer_label_input")
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReminderEditorDialog(
    existing: ScheduledReminder? = null,
    onDismiss: () -> Unit,
    onConfirm: (
        title: String,
        dueMillis: Long,
        recurrenceRule: String,
        contactLookupUri: String?,
        contactDisplayName: String?,
        contactPhoneNumber: String?
    ) -> Unit
) {
    val context = LocalContext.current
    val semantic = YuzinTheme.colors

    var title by remember { mutableStateOf(existing?.title ?: "") }
    var customScheduleText by remember { mutableStateOf("") }
    var selectedOffsetMinutes by remember { mutableStateOf(-1) }
    var selectedDateTimeMillis by remember {
        mutableStateOf(
            existing?.let { it.snoozeUntilEpochMillis ?: it.dueTimeEpochMillis }
                ?: (System.currentTimeMillis() + 3_600_000L)
        )
    }
    var recurrenceRule by remember { mutableStateOf(existing?.recurrenceRule ?: "NONE") }
    var customDaysCount by remember {
        val existingDays = existing?.recurrenceRule
            ?.takeIf { it.startsWith("CUSTOM:DAYS:") }
            ?.removePrefix("CUSTOM:DAYS:")
            ?.toIntOrNull()
            ?: 3
        mutableStateOf(existingDays.coerceIn(2, 90))
    }
    var parseError by remember { mutableStateOf<String?>(null) }

    val selectedPreviewText = remember(selectedDateTimeMillis, selectedOffsetMinutes, customScheduleText) {
        if (customScheduleText.isNotBlank() || selectedOffsetMinutes > 0) {
            null
        } else {
            java.text.SimpleDateFormat("EEE, MMM d • h:mm a", java.util.Locale.getDefault())
                .format(java.util.Date(selectedDateTimeMillis))
        }
    }

    var contactLookupUri by remember { mutableStateOf(existing?.contactLookupUri) }
    var contactDisplayName by remember { mutableStateOf(existing?.contactDisplayName) }
    var contactPhoneNumber by remember { mutableStateOf(existing?.contactPhoneNumber) }
    var showContactPicker by remember { mutableStateOf(false) }
    var contactSearchQuery by remember { mutableStateOf("") }
    var manualPhoneInput by remember { mutableStateOf("") }
    var contactsPermissionNote by remember { mutableStateOf<String?>(null) }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            contactsPermissionNote = null
            showContactPicker = true
        } else {
            contactsPermissionNote = "Contacts permission denied. You can still enter a phone number manually."
            showContactPicker = true
        }
    }

    val matchingContacts = remember(contactSearchQuery, showContactPicker) {
        if (!showContactPicker || !ContactLookupService.hasContactsPermission(context)) {
            emptyList()
        } else if (contactSearchQuery.isBlank()) {
            ContactLookupService.contactSource.queryAllContactsWithPhones(context).take(8)
        } else {
            when (val res = ContactLookupService.searchContactsByName(context, contactSearchQuery)) {
                is ContactMatchResult.SingleMatch -> listOf(res.candidate)
                is ContactMatchResult.MultiplePhoneNumbers -> listOf(res.candidate)
                is ContactMatchResult.MultipleContacts -> res.candidates
                else -> emptyList()
            }
        }
    }

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = if (existing == null) "Schedule New Reminder" else "Edit Reminder",
        confirmButton = {
            YuzinPrimaryButton(
                onClick = {
                    val cleanTitle = title.trim()
                    if (cleanTitle.isBlank()) return@YuzinPrimaryButton
                    val now = System.currentTimeMillis()
                    val resolvedDue: Long? = when {
                        customScheduleText.isNotBlank() -> {
                            val parsed = ProactiveTimeParser.parseDateTimeExpression(customScheduleText.trim(), now)
                            if (parsed == null || parsed.isPastTime || parsed.epochMillis <= now) {
                                parseError = "Please enter a valid future time (e.g., \"tomorrow 8 AM\" or \"6 PM\")."
                                null
                            } else {
                                parsed.epochMillis
                            }
                        }
                        selectedOffsetMinutes > 0 -> now + (selectedOffsetMinutes * 60_000L)
                        selectedDateTimeMillis > now -> selectedDateTimeMillis
                        else -> {
                            parseError = "Selected date and time must be in the future."
                            null
                        }
                    }
                    if (resolvedDue != null) {
                        onConfirm(
                            cleanTitle,
                            resolvedDue,
                            recurrenceRule,
                            contactLookupUri,
                            contactDisplayName,
                            contactPhoneNumber
                        )
                    }
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("save_reminder_button")
            ) {
                Text(if (existing == null) "Save Reminder" else "Update")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurface)
            }
        }
    ) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            placeholder = { Text("What should Yuzin remind you of?") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reminder_title_input"),
            singleLine = true
        )

        OutlinedTextField(
            value = customScheduleText,
            onValueChange = {
                customScheduleText = it
                parseError = null
                if (it.isNotBlank()) selectedOffsetMinutes = -1
            },
            label = { Text("Time phrase (e.g. \"tomorrow 9 AM\", \"6 PM\")") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("reminder_custom_time_input"),
            singleLine = true
        )

        if (parseError != null) {
            Text(
                text = parseError!!,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall
            )
        }

        Text(
            text = "Exact Date & Time:",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedButton(
                onClick = {
                    val cal = java.util.Calendar.getInstance().apply { timeInMillis = selectedDateTimeMillis }
                    android.app.DatePickerDialog(
                        context,
                        { _, year, month, dayOfMonth ->
                            val nextCal = java.util.Calendar.getInstance().apply {
                                timeInMillis = selectedDateTimeMillis
                                set(java.util.Calendar.YEAR, year)
                                set(java.util.Calendar.MONTH, month)
                                set(java.util.Calendar.DAY_OF_MONTH, dayOfMonth)
                            }
                            selectedDateTimeMillis = nextCal.timeInMillis
                            selectedOffsetMinutes = -1
                            customScheduleText = ""
                            parseError = null
                        },
                        cal.get(java.util.Calendar.YEAR),
                        cal.get(java.util.Calendar.MONTH),
                        cal.get(java.util.Calendar.DAY_OF_MONTH)
                    ).show()
                },
                shape = YuzinComponentShapes.Chip,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("reminder_date_picker_button")
            ) {
                Text("Pick Date", style = MaterialTheme.typography.labelMedium)
            }
            OutlinedButton(
                onClick = {
                    val cal = java.util.Calendar.getInstance().apply { timeInMillis = selectedDateTimeMillis }
                    android.app.TimePickerDialog(
                        context,
                        { _, hourOfDay, minute ->
                            val nextCal = java.util.Calendar.getInstance().apply {
                                timeInMillis = selectedDateTimeMillis
                                set(java.util.Calendar.HOUR_OF_DAY, hourOfDay)
                                set(java.util.Calendar.MINUTE, minute)
                                set(java.util.Calendar.SECOND, 0)
                                set(java.util.Calendar.MILLISECOND, 0)
                            }
                            selectedDateTimeMillis = nextCal.timeInMillis
                            selectedOffsetMinutes = -1
                            customScheduleText = ""
                            parseError = null
                        },
                        cal.get(java.util.Calendar.HOUR_OF_DAY),
                        cal.get(java.util.Calendar.MINUTE),
                        false
                    ).show()
                },
                shape = YuzinComponentShapes.Chip,
                modifier = Modifier
                    .weight(1f)
                    .heightIn(min = 48.dp)
                    .testTag("reminder_time_picker_button")
            ) {
                Text("Pick Time", style = MaterialTheme.typography.labelMedium)
            }
        }
        if (selectedPreviewText != null) {
            Text(
                text = "Scheduled: $selectedPreviewText",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.testTag("reminder_selected_schedule_preview")
            )
        }

        Text(
            text = "Or quick schedule:",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(15 to "+15m", 60 to "+1h", 180 to "+3h", 1440 to "+24h").forEach { (mins, label) ->
                FilterChip(
                    selected = selectedOffsetMinutes == mins,
                    onClick = {
                        selectedOffsetMinutes = mins
                        customScheduleText = ""
                        parseError = null
                    },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
        }

        Text(
            text = "Repeat:",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                "NONE" to "Once",
                "DAILY" to "Daily",
                "WEEKDAYS" to "Weekdays",
                "WEEKLY" to "Weekly",
                "MONTHLY" to "Monthly",
                "CUSTOM:DAYS:$customDaysCount" to "Every ${customDaysCount}d"
            ).forEach { (rule, label) ->
                val isSelected = if (rule.startsWith("CUSTOM:DAYS:")) {
                    recurrenceRule.startsWith("CUSTOM:DAYS:")
                } else {
                    recurrenceRule == rule
                }
                FilterChip(
                    selected = isSelected,
                    onClick = { recurrenceRule = rule },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("reminder_recurrence_${rule.substringBefore(':').lowercase()}_chip")
                )
            }
        }
        if (recurrenceRule.startsWith("CUSTOM:DAYS:")) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Repeat interval:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = {
                        customDaysCount = (customDaysCount - 1).coerceIn(2, 90)
                        recurrenceRule = "CUSTOM:DAYS:$customDaysCount"
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("custom_days_decrement_btn")
                ) {
                    Text("-1d", style = MaterialTheme.typography.labelSmall)
                }
                Text(
                    text = "Every $customDaysCount days",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium
                )
                OutlinedButton(
                    onClick = {
                        customDaysCount = (customDaysCount + 1).coerceIn(2, 90)
                        recurrenceRule = "CUSTOM:DAYS:$customDaysCount"
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("custom_days_increment_btn")
                ) {
                    Text("+1d", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
            text = "Linked Contact (Optional):",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (!contactPhoneNumber.isNullOrBlank()) {
            Surface(
                color = semantic.selectedContainer.copy(alpha = 0.45f),
                shape = YuzinComponentShapes.Chip,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = contactDisplayName?.ifBlank { null } ?: "Linked Number",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = contactPhoneNumber.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    TextButton(
                        onClick = {
                            if (ContactLookupService.hasContactsPermission(context)) {
                                showContactPicker = true
                            } else {
                                contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("change_reminder_contact_button")
                    ) {
                        Text("Change", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(
                        onClick = {
                            contactLookupUri = null
                            contactDisplayName = null
                            contactPhoneNumber = null
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("remove_reminder_contact_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Remove Contact",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        } else {
            OutlinedButton(
                onClick = {
                    if (ContactLookupService.hasContactsPermission(context)) {
                        showContactPicker = true
                    } else {
                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                    }
                },
                shape = YuzinComponentShapes.Chip,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("link_reminder_contact_button")
            ) {
                Icon(Icons.Rounded.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Link Contact or Phone Number", style = MaterialTheme.typography.labelMedium)
            }
        }
    }

    if (showContactPicker) {
        YuzinBoundedDialog(
            onDismissRequest = { showContactPicker = false },
            title = "Link Contact to Reminder",
            confirmButton = {
                TextButton(
                    onClick = { showContactPicker = false },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Close", color = MaterialTheme.colorScheme.onSurface)
                }
            }
        ) {
            if (contactsPermissionNote != null) {
                Text(
                    text = contactsPermissionNote!!,
                    color = semantic.warning,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            if (ContactLookupService.hasContactsPermission(context)) {
                OutlinedTextField(
                    value = contactSearchQuery,
                    onValueChange = { contactSearchQuery = it },
                    label = { Text("Search local contacts") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("contact_picker_search_input")
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 180.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    items(matchingContacts) { candidate: ContactCandidate ->
                        candidate.phoneNumbers.forEach { opt ->
                            Surface(
                                shape = YuzinComponentShapes.Chip,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        contactLookupUri = candidate.lookupUri
                                        contactDisplayName = candidate.displayName
                                        contactPhoneNumber = opt.phoneNumber
                                        showContactPicker = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${candidate.displayName} • ${opt.label}: ${opt.phoneNumber}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            OutlinedTextField(
                value = manualPhoneInput,
                onValueChange = { manualPhoneInput = it },
                label = { Text("Or enter phone number directly") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dialog_manual_phone_input")
            )
            YuzinPrimaryButton(
                onClick = {
                    if (ContactLookupService.isValidManualPhoneNumber(manualPhoneInput)) {
                        contactLookupUri = null
                        contactDisplayName = contactDisplayName?.ifBlank { null } ?: title.ifBlank { "Manual Number" }
                        contactPhoneNumber = manualPhoneInput.trim()
                        showContactPicker = false
                    }
                },
                enabled = ContactLookupService.isValidManualPhoneNumber(manualPhoneInput),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Use Manual Number")
            }
        }
    }
}

@Composable
internal fun NoteEditDialog(
    initialTitle: String,
    initialContent: String,
    titleText: String,
    onDismiss: () -> Unit,
    onConfirm: (title: String, content: String) -> Unit
) {
    var title by remember { mutableStateOf(initialTitle) }
    var content by remember { mutableStateOf(initialContent) }

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = titleText,
        confirmButton = {
            YuzinPrimaryButton(
                onClick = {
                    if (content.isNotBlank()) onConfirm(title.trim(), content.trim())
                },
                enabled = content.isNotBlank(),
                modifier = Modifier.testTag("save_note_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurface)
            }
        }
    ) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            placeholder = { Text("Note Title (optional)") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("note_title_input"),
            singleLine = true
        )
        OutlinedTextField(
            value = content,
            onValueChange = { content = it },
            placeholder = { Text("Write your note here…") },
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .testTag("note_content_input")
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TaskAddDialog(
    onDismiss: () -> Unit,
    onConfirm: (title: String, dueMillis: Long?) -> Unit
) {
    var title by remember { mutableStateOf("") }
    var selectedDeadlineHours by remember { mutableStateOf<Int?>(null) }

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "New To-Do Task",
        confirmButton = {
            YuzinPrimaryButton(
                onClick = {
                    if (title.isNotBlank()) {
                        val due = selectedDeadlineHours?.let { System.currentTimeMillis() + (it * 3_600_000L) }
                        onConfirm(title.trim(), due)
                    }
                },
                enabled = title.isNotBlank(),
                modifier = Modifier.testTag("save_task_button")
            ) {
                Text("Add Task")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurface)
            }
        }
    ) {
        OutlinedTextField(
            value = title,
            onValueChange = { title = it },
            placeholder = { Text("What needs to be done?") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("task_title_input"),
            singleLine = true
        )
        Text(
            text = "Optional Deadline:",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(null to "None", 2 to "2h", 24 to "Tomorrow", 168 to "1 Week").forEach { (hours, label) ->
                FilterChip(
                    selected = selectedDeadlineHours == hours,
                    onClick = { selectedDeadlineHours = hours },
                    label = { Text(label, style = MaterialTheme.typography.labelSmall) },
                    modifier = Modifier.minimumInteractiveComponentSize()
                )
            }
        }
    }
}

@Composable
internal fun SearchWebDialog(
    onDismiss: () -> Unit,
    onSearch: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Search the Web",
        confirmButton = {
            YuzinPrimaryButton(
                onClick = { if (query.isNotBlank()) onSearch(query.trim()) },
                enabled = query.isNotBlank()
            ) {
                Text("Search")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurface)
            }
        }
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Enter search query…") },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true
        )
    }
}

@Composable
internal fun ShareTextDialog(
    onDismiss: () -> Unit,
    onShare: (String) -> Unit
) {
    var textToShare by remember { mutableStateOf("") }
    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Share Text via Apps",
        confirmButton = {
            YuzinPrimaryButton(
                onClick = { if (textToShare.isNotBlank()) onShare(textToShare.trim()) },
                enabled = textToShare.isNotBlank()
            ) {
                Text("Share")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurface)
            }
        }
    ) {
        OutlinedTextField(
            value = textToShare,
            onValueChange = { textToShare = it },
            placeholder = { Text("Message or note to share…") },
            modifier = Modifier
                .fillMaxWidth()
                .height(100.dp)
        )
    }
}
