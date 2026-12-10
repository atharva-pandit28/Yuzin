package com.example.ui.screens.actions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme

@Composable
fun ActionsTabStrip(
    selectedTab: ActionsTab,
    runningTimerCount: Int,
    activeRemindersCount: Int,
    openFollowUpCount: Int,
    pendingTasksCount: Int,
    notesCount: Int,
    historyCount: Int,
    commandsCount: Int,
    onSelectTab: (ActionsTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = YuzinTheme.colors

    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs),
        contentPadding = PaddingValues(vertical = YuzinTheme.spacing.xxs),
        modifier = modifier
            .fillMaxWidth()
            .testTag("actions_tab_strip")
    ) {
        items(ActionsTab.entries.toTypedArray(), key = { it.name }) { tab ->
            val isSelected = selectedTab == tab
            val badgeCount = when (tab) {
                ActionsTab.QUICK_TOOLS -> runningTimerCount
                ActionsTab.REMINDERS -> activeRemindersCount
                ActionsTab.PROACTIVE -> openFollowUpCount
                ActionsTab.TASKS -> pendingTasksCount
                ActionsTab.NOTES -> notesCount
                ActionsTab.HISTORY -> historyCount
                ActionsTab.COMMANDS -> commandsCount
            }
            val labelText = when (tab) {
                ActionsTab.PROACTIVE -> if (openFollowUpCount > 0) "${tab.label} ($openFollowUpCount)" else tab.label
                ActionsTab.QUICK_TOOLS -> if (badgeCount > 0) "${tab.label} ($badgeCount active)" else tab.label
                else -> "${tab.label} ($badgeCount)"
            }

            FilterChip(
                selected = isSelected,
                onClick = { onSelectTab(tab) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("actions_tab_${tab.name.lowercase()}"),
                shape = YuzinComponentShapes.Pill,
                label = {
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = semantic.selectedContainer,
                    selectedLabelColor = semantic.selectedContent,
                    containerColor = MaterialTheme.colorScheme.surface,
                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                )
            )
        }
    }
}

@Composable
internal fun <T> TwoColumnAdaptiveRow(
    left: T,
    right: T?,
    horizontalSpacing: androidx.compose.ui.unit.Dp = YuzinTheme.spacing.sm,
    content: @Composable BoxScope.(T) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(horizontalSpacing)
    ) {
        Box(modifier = Modifier.weight(1f)) {
            content(left)
        }
        if (right != null) {
            Box(modifier = Modifier.weight(1f)) {
                content(right)
            }
        } else {
            Spacer(modifier = Modifier.weight(1f))
        }
    }
}
