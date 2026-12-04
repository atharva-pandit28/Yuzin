package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.ScheduledReminder
import com.example.domain.contacts.ContactCandidate
import com.example.domain.contacts.ContactLookupService
import com.example.domain.contacts.ContactMatchResult
import com.example.domain.proactive.ProactiveTimeParser
import com.example.ui.theme.LocalYuzinColors

@Composable
internal fun ConfirmDeleteDialog(
    title: String,
    message: String,
    confirmLabel: String = "Delete",
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val colors = LocalYuzinColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text(title, color = colors.textPrimary, fontWeight = FontWeight.Bold) },
        text = { Text(message, color = colors.textSecondary, fontSize = 13.sp) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.error,
                    contentColor = MaterialTheme.colorScheme.onError
                ),
                modifier = Modifier.testTag("confirm_delete_button")
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textPrimary)
            }
        }
    )
}

@Composable
internal fun CustomTimerDialog(
    onDismiss: () -> Unit,
    onConfirm: (durationSeconds: Int, label: String) -> Unit
) {
    val colors = LocalYuzinColors.current
    var minutesText by remember { mutableStateOf("5") }
    var labelText by remember { mutableStateOf("Focus Timer") }
    val minutes = minutesText.toIntOrNull() ?: 0

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text("Start Custom Timer", color = colors.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = minutesText,
                    onValueChange = { input ->
                        if (input.all { it.isDigit() } && input.length <= 4) {
                            minutesText = input
                        }
                    },
                    label = { Text("Duration (minutes)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("custom_timer_minutes_input")
                )
                OutlinedTextField(
                    value = labelText,
                    onValueChange = { labelText = it },
                    label = { Text("Label (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("custom_timer_label_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (minutes > 0) {
                        onConfirm(minutes * 60, labelText.trim().ifBlank { "Yuzin Timer" })
                    }
                },
                enabled = minutes > 0,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("Start Timer")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textPrimary)
            }
        }
    )
}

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
    val colors = LocalYuzinColors.current
    var title by remember { mutableStateOf(existing?.title ?: "") }
    var customScheduleText by remember { mutableStateOf("") }
    var selectedOffsetMinutes by remember { mutableStateOf(if (existing == null) 60 else -1) }
    var recurrenceRule by remember { mutableStateOf(existing?.recurrenceRule ?: "NONE") }
    var parseError by remember { mutableStateOf<String?>(null) }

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

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text(
                text = if (existing == null) "Schedule New Reminder" else "Edit Reminder",
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("What should Yuzin remind you of?", color = colors.textMuted) },
                    modifier = Modifier.fillMaxWidth().testTag("reminder_title_input"),
                    singleLine = true
                )

                OutlinedTextField(
                    value = customScheduleText,
                    onValueChange = {
                        customScheduleText = it
                        parseError = null
                        if (it.isNotBlank()) selectedOffsetMinutes = -1
                    },
                    label = { Text("Time phrase (optional, e.g. \"tomorrow 9 AM\", \"6 PM\")") },
                    modifier = Modifier.fillMaxWidth().testTag("reminder_custom_time_input"),
                    singleLine = true
                )

                if (parseError != null) {
                    Text(parseError!!, color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                }

                Text("Or quick schedule:", color = colors.textSecondary, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(15 to "+15m", 60 to "+1h", 180 to "+3h", 1440 to "+24h").forEach { (mins, label) ->
                        FilterChip(
                            selected = selectedOffsetMinutes == mins,
                            onClick = {
                                selectedOffsetMinutes = mins
                                customScheduleText = ""
                                parseError = null
                            },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }

                Text("Repeat:", color = colors.textSecondary, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("NONE" to "Once", "DAILY" to "Daily", "WEEKDAYS" to "Weekdays", "WEEKLY" to "Weekly").forEach { (rule, label) ->
                        FilterChip(
                            selected = recurrenceRule == rule,
                            onClick = { recurrenceRule = rule },
                            label = { Text(label, fontSize = 10.sp) }
                        )
                    }
                }

                HorizontalDivider(color = colors.outline.copy(alpha = 0.5f))
                Text("Linked Contact (Optional):", color = colors.textSecondary, fontSize = 11.sp)
                if (!contactPhoneNumber.isNullOrBlank()) {
                    Surface(
                        color = colors.primary.copy(alpha = 0.1f),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(0.5.dp, colors.primary.copy(alpha = 0.4f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Default.Person, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = contactDisplayName?.ifBlank { null } ?: "Linked Number",
                                    color = colors.textPrimary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(text = contactPhoneNumber.orEmpty(), color = colors.primary, fontSize = 11.sp)
                            }
                            TextButton(
                                onClick = {
                                    if (ContactLookupService.hasContactsPermission(context)) {
                                        showContactPicker = true
                                    } else {
                                        contactsPermissionLauncher.launch(Manifest.permission.READ_CONTACTS)
                                    }
                                },
                                modifier = Modifier.testTag("change_reminder_contact_button")
                            ) {
                                Text("Change", fontSize = 11.sp, color = colors.primary)
                            }
                            IconButton(
                                onClick = {
                                    contactLookupUri = null
                                    contactDisplayName = null
                                    contactPhoneNumber = null
                                },
                                modifier = Modifier.size(48.dp).testTag("remove_reminder_contact_button")
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Remove Contact", tint = colors.textMuted, modifier = Modifier.size(16.dp))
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
                        modifier = Modifier.fillMaxWidth().testTag("link_reminder_contact_button")
                    ) {
                        Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Link Contact or Phone Number", fontSize = 11.sp)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanTitle = title.trim()
                    if (cleanTitle.isBlank()) return@Button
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
                        existing != null -> existing.dueTimeEpochMillis
                        else -> now + 3_600_000L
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
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("save_reminder_button")
            ) {
                Text(if (existing == null) "Save Reminder" else "Update")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textPrimary)
            }
        }
    )

    if (showContactPicker) {
        AlertDialog(
            onDismissRequest = { showContactPicker = false },
            containerColor = colors.surface,
            title = { Text("Link Contact to Reminder", color = colors.textPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (contactsPermissionNote != null) {
                        Text(contactsPermissionNote!!, color = colors.tertiary, fontSize = 11.sp)
                    }
                    if (ContactLookupService.hasContactsPermission(context)) {
                        OutlinedTextField(
                            value = contactSearchQuery,
                            onValueChange = { contactSearchQuery = it },
                            label = { Text("Search local contacts") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("contact_picker_search_input")
                        )
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 180.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(matchingContacts) { candidate: ContactCandidate ->
                                candidate.phoneNumbers.forEach { opt ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = colors.background,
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
                                                color = colors.textPrimary,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = colors.outline.copy(alpha = 0.5f))
                    OutlinedTextField(
                        value = manualPhoneInput,
                        onValueChange = { manualPhoneInput = it },
                        label = { Text("Or enter phone number directly") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("dialog_manual_phone_input")
                    )
                    Button(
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
                        Text("Use Manual Number", fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showContactPicker = false }) {
                    Text("Close", color = colors.textPrimary)
                }
            }
        )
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
    val colors = LocalYuzinColors.current
    var title by remember { mutableStateOf(initialTitle) }
    var content by remember { mutableStateOf(initialContent) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text(titleText, color = colors.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("Note Title (optional)", color = colors.textMuted) },
                    modifier = Modifier.fillMaxWidth().testTag("note_title_input"),
                    singleLine = true
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    placeholder = { Text("Write your note here…", color = colors.textMuted) },
                    modifier = Modifier.fillMaxWidth().height(120.dp).testTag("note_content_input")
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (content.isNotBlank()) onConfirm(title.trim(), content.trim())
                },
                enabled = content.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("save_note_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textPrimary)
            }
        }
    )
}

@Composable
internal fun TaskAddDialog(
    onDismiss: () -> Unit,
    onConfirm: (title: String, dueMillis: Long?) -> Unit
) {
    val colors = LocalYuzinColors.current
    var title by remember { mutableStateOf("") }
    var selectedDeadlineHours by remember { mutableStateOf<Int?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text("New To-Do Task", color = colors.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    placeholder = { Text("What needs to be done?", color = colors.textMuted) },
                    modifier = Modifier.fillMaxWidth().testTag("task_title_input"),
                    singleLine = true
                )
                Text("Optional Deadline:", color = colors.textSecondary, fontSize = 11.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null to "None", 2 to "2h", 24 to "Tomorrow", 168 to "1 Week").forEach { (hours, label) ->
                        FilterChip(
                            selected = selectedDeadlineHours == hours,
                            onClick = { selectedDeadlineHours = hours },
                            label = { Text(label, fontSize = 11.sp) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (title.isNotBlank()) {
                        val due = selectedDeadlineHours?.let { System.currentTimeMillis() + (it * 3_600_000L) }
                        onConfirm(title.trim(), due)
                    }
                },
                enabled = title.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag("save_task_button")
            ) {
                Text("Add Task")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textPrimary)
            }
        }
    )
}

@Composable
internal fun SearchWebDialog(
    onDismiss: () -> Unit,
    onSearch: (String) -> Unit
) {
    val colors = LocalYuzinColors.current
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text("Search the Web", color = colors.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Enter search query…", color = colors.textMuted) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )
        },
        confirmButton = {
            Button(
                onClick = { if (query.isNotBlank()) onSearch(query.trim()) },
                enabled = query.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("Search")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = colors.textPrimary) }
        }
    )
}

@Composable
internal fun ShareTextDialog(
    onDismiss: () -> Unit,
    onShare: (String) -> Unit
) {
    val colors = LocalYuzinColors.current
    var textToShare by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = { Text("Share Text via Apps", color = colors.textPrimary, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = textToShare,
                onValueChange = { textToShare = it },
                placeholder = { Text("Message or note to share…", color = colors.textMuted) },
                modifier = Modifier.fillMaxWidth().height(100.dp)
            )
        },
        confirmButton = {
            Button(
                onClick = { if (textToShare.isNotBlank()) onShare(textToShare.trim()) },
                enabled = textToShare.isNotBlank(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
            ) {
                Text("Share")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = colors.textPrimary) }
        }
    )
}
