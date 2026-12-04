package com.example.ui.history

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.ui.components.YuzinBoundedDialog
import com.example.ui.components.YuzinDestructiveButton
import com.example.ui.components.YuzinOutlinedButton
import com.example.ui.components.YuzinPrimaryButton
import com.example.ui.theme.YuzinComponentShapes

@Composable
fun RenameConversationDialog(
    initialTitle: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var titleText by remember(initialTitle) {
        mutableStateOf(
            if (initialTitle == ConversationHistoryOrganizer.UNTITLED_FALLBACK) "" else initialTitle
        )
    }
    val trimmed = titleText.replace("\n", " ").trim()
    val canConfirm = trimmed.isNotEmpty()

    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Rename conversation",
        subtitle = "Update how this chat appears in your history.",
        modifier = Modifier.testTag("rename_session_dialog"),
        dismissButton = {
            YuzinOutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("rename_session_cancel_btn")
            ) {
                Text("Cancel")
            }
        },
        confirmButton = {
            YuzinPrimaryButton(
                onClick = { if (canConfirm) onConfirm(trimmed) },
                enabled = canConfirm,
                modifier = Modifier.testTag("rename_session_confirm_btn")
            ) {
                Text("Save")
            }
        }
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = titleText,
                onValueChange = { if (it.length <= 120) titleText = it },
                placeholder = { Text("Conversation title") },
                singleLine = true,
                shape = YuzinComponentShapes.Chip,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onDone = { if (canConfirm) onConfirm(trimmed) }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("rename_session_input")
            )
            if (titleText.isNotEmpty() && !canConfirm) {
                Text(
                    text = "Title cannot be empty.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
fun DeleteConversationDialog(
    conversationTitle: String,
    isActiveSession: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    YuzinBoundedDialog(
        onDismissRequest = onDismiss,
        title = "Delete conversation?",
        subtitle = if (isActiveSession) {
            "This removes the current chat and switches you to a safe next conversation."
        } else {
            "This removes the conversation and its messages from your history."
        },
        modifier = Modifier.testTag("delete_session_dialog"),
        dismissButton = {
            YuzinOutlinedButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("delete_session_cancel_btn")
            ) {
                Text("Cancel")
            }
        },
        confirmButton = {
            YuzinDestructiveButton(
                onClick = onConfirm,
                modifier = Modifier.testTag("delete_session_confirm_btn")
            ) {
                Text("Delete")
            }
        }
    ) {
        Text(
            text = "\"${ConversationHistoryOrganizer.resolveDisplayTitle(conversationTitle)}\"",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
