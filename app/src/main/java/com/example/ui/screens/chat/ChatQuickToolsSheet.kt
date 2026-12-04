package com.example.ui.screens.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.PersonalityProfile
import com.example.data.model.Preset
import com.example.ui.theme.YuzinComponentShapes

/**
 * Context-sensitive bottom sheet for conversation gears, personality presets, prompt helpers,
 * and assistant shortcuts without cluttering the conversation canvas or exposing developer telemetry.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChatQuickToolsSheet(
    activeGear: String,
    activePresetName: String,
    onGearSelected: (String) -> Unit,
    onPresetSelected: (Preset) -> Unit,
    onPromptSelected: (String) -> Unit,
    onNavigateToPersonality: () -> Unit,
    onNavigateToMemories: () -> Unit,
    onNavigateToActions: () -> Unit,
    onNavigateToVoice: () -> Unit,
    onOpenVoiceOverlay: () -> Unit = {},
    onNavigateToSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val gears = listOf(
        "ADAPTIVE" to "Adaptive",
        "FRIEND" to "Friend",
        "ASSISTANT" to "Assistant",
        "DEBATE" to "Debate"
    )
    val quickPrompts = listOf(
        "Summarize what's on my agenda today",
        "Help me outline an idea clearly",
        "Remind me in 15 minutes to take a break",
        "Tell me something surprising and insightful"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = YuzinComponentShapes.BottomSheet,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("chat_quick_tools_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = "Conversation Tools",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                TextButton(
                    onClick = {
                        onDismiss()
                        onNavigateToPersonality()
                    },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text("Fine-tune", style = MaterialTheme.typography.labelLarge)
                }
            }

            // 1. Conversation Gear
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Conversation Mode",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    gears.forEach { (key, label) ->
                        val isSelected = activeGear.equals(key, ignoreCase = true)
                        Surface(
                            shape = YuzinComponentShapes.Pill,
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                0.75.dp,
                                if (isSelected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .clip(YuzinComponentShapes.Pill)
                                .clickable {
                                    onGearSelected(key)
                                    onDismiss()
                                }
                                .testTag("gear_pill_$key")
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 6.dp)) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            // 2. Personality Tone Presets
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Companion Tone",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PersonalityProfile.Presets.take(5).forEach { preset ->
                        val selected = activePresetName.equals(preset.name, ignoreCase = true)
                        FilterChip(
                            selected = selected,
                            onClick = {
                                onPresetSelected(preset)
                                onDismiss()
                            },
                            label = {
                                Text(
                                    text = preset.name,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("quick_preset_${preset.name.replace(" ", "_")}")
                        )
                    }
                }
            }

            // 3. Prompt Helpers
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Suggested Prompts",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                quickPrompts.forEachIndexed { idx, prompt ->
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        shape = YuzinComponentShapes.Card,
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .clip(YuzinComponentShapes.Card)
                            .clickable {
                                onDismiss()
                                onPromptSelected(prompt)
                            }
                            .testTag("quick_tool_prompt_$idx")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = prompt,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)

            // 4. Companion Navigation Shortcuts (user-facing only, no dev tools)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Companion Shortcuts",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                QuickToolShortcutTile(
                    icon = Icons.Rounded.Mic,
                    label = "Voice Overlay",
                    testTag = "quick_tool_voice_overlay",
                    onClick = {
                        onDismiss()
                        onOpenVoiceOverlay()
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickToolShortcutTile(
                        icon = Icons.Rounded.Psychology,
                        label = "Memories",
                        testTag = "quick_tool_memories",
                        onClick = {
                            onDismiss()
                            onNavigateToMemories()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    QuickToolShortcutTile(
                        icon = Icons.Rounded.Bolt,
                        label = "Actions",
                        testTag = "quick_tool_actions",
                        onClick = {
                            onDismiss()
                            onNavigateToActions()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickToolShortcutTile(
                        icon = Icons.Rounded.GraphicEq,
                        label = "Voice",
                        testTag = "quick_tool_voice",
                        onClick = {
                            onDismiss()
                            onNavigateToVoice()
                        },
                        modifier = Modifier.weight(1f)
                    )
                    QuickToolShortcutTile(
                        icon = Icons.Rounded.Settings,
                        label = "Settings",
                        testTag = "quick_tool_settings",
                        onClick = {
                            onDismiss()
                            onNavigateToSettings()
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun QuickToolShortcutTile(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = YuzinComponentShapes.Card,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(YuzinComponentShapes.Card)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
