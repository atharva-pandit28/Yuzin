package com.example.ui.screens.actions

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddAlarm
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActionsTopBar(
    selectedTab: ActionsTab,
    hasHistory: Boolean,
    onBack: () -> Unit,
    onAddReminder: () -> Unit,
    onAddNote: () -> Unit,
    onAddTask: () -> Unit,
    onClearHistory: () -> Unit
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
            titleContentColor = MaterialTheme.colorScheme.onBackground
        ),
        title = {
            Column {
                Text(
                    text = "Phone Actions & Tools",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "Timers, reminders, notes, tasks & device tools",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        navigationIcon = {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("actions_back_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to Chat",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        },
        actions = {
            when (selectedTab) {
                ActionsTab.REMINDERS -> {
                    IconButton(
                        onClick = onAddReminder,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("add_reminder_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AddAlarm,
                            contentDescription = "New Reminder",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                ActionsTab.NOTES -> {
                    IconButton(
                        onClick = onAddNote,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("add_note_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "New Note",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                ActionsTab.TASKS -> {
                    IconButton(
                        onClick = onAddTask,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("add_task_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "New Task",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                ActionsTab.HISTORY -> {
                    if (hasHistory) {
                        IconButton(
                            onClick = onClearHistory,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("clear_history_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Clear History",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
                else -> Unit
            }
        }
    )
}
