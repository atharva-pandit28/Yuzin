package com.example.ui.screens.chat

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AuthState
import com.example.ui.components.YuzinBrandLogo
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme

@Composable
fun ChatTopBar(
    aiNickname: String,
    isDark: Boolean,
    authState: AuthState,
    aiStatus: ChatAiStatusUi,
    syncStatus: ChatSyncStatusUi,
    isVoiceModeEnabled: Boolean,
    isWakeActive: Boolean,
    onOpenHistory: () -> Unit,
    onNewChat: () -> Unit,
    onToggleTheme: () -> Unit,
    onOpenSignIn: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    onToggleVoiceMode: () -> Unit,
    onOpenVoiceSettings: () -> Unit,
    onOpenVoiceOverlay: () -> Unit = {},
    onSyncPillClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val semantic = YuzinTheme.colors

    Surface(
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
        ) {
            // Minimal ~56dp primary bar: Drawer toggle + Brand + Calm actions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = YuzinTheme.spacing.topBarHeight)
                    .padding(horizontal = 2.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onOpenHistory,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("history_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "Open conversation history",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    YuzinBrandLogo(
                        height = 18.dp,
                        contentDescription = null
                    )
                    Text(
                        text = aiNickname.ifBlank { "Yuzin" },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("app_title_text")
                    )
                }

                IconButton(
                    onClick = onNewChat,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("new_chat_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AddComment,
                        contentDescription = "New Chat",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onToggleTheme,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("theme_toggle_btn")
                ) {
                    Icon(
                        imageVector = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = if (isDark) "Switch to light theme" else "Switch to dark theme",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onOpenSignIn,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("chat_account_signin_btn")
                ) {
                    Icon(
                        imageVector = if (authState is AuthState.SignedIn) {
                            Icons.Rounded.VerifiedUser
                        } else {
                            Icons.Rounded.AccountCircle
                        },
                        contentDescription = if (authState is AuthState.SignedIn) {
                            "Google Account and Sync"
                        } else {
                            "Sign in with Google"
                        },
                        tint = if (authState is AuthState.SignedIn) {
                            semantic.success
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("settings_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings and Privacy",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Quiet compact status strip preserving accessible >=48dp touch targets cleanly
            val aiPillColor = when (aiStatus.tone) {
                ChatAiStatusTone.THINKING -> MaterialTheme.colorScheme.primary
                ChatAiStatusTone.LIVE -> semantic.success
                ChatAiStatusTone.READY -> MaterialTheme.colorScheme.onSurfaceVariant
                ChatAiStatusTone.OFFLINE, ChatAiStatusTone.LIMITED -> semantic.warning
            }
            val syncPillColor = when (syncStatus.tone) {
                ChatSyncStatusTone.SYNCED -> semantic.success
                ChatSyncStatusTone.SYNCING -> MaterialTheme.colorScheme.primary
                ChatSyncStatusTone.OFFLINE, ChatSyncStatusTone.WARNING -> semantic.warning
                ChatSyncStatusTone.ERROR -> semantic.error
                ChatSyncStatusTone.GUEST -> MaterialTheme.colorScheme.onSurfaceVariant
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HeaderStatusPill(
                    label = aiStatus.label,
                    accentColor = aiPillColor,
                    isActive = aiStatus.tone == ChatAiStatusTone.LIVE || aiStatus.tone == ChatAiStatusTone.THINKING,
                    contentDesc = "Assistant status ${aiStatus.label}, tap for details",
                    testTag = "chat_ai_status_pill",
                    onClick = onOpenDiagnostics
                )

                HeaderStatusPill(
                    label = if (isVoiceModeEnabled) "Voice ON" else "Voice OFF",
                    accentColor = if (isVoiceModeEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    isActive = isVoiceModeEnabled,
                    icon = if (isVoiceModeEnabled) Icons.Rounded.RecordVoiceOver else Icons.AutoMirrored.Rounded.VolumeOff,
                    stateDesc = if (isVoiceModeEnabled) "On" else "Off",
                    contentDesc = "Voice conversation mode",
                    testTag = "voice_mode_toggle_pill",
                    onClick = onToggleVoiceMode
                )

                HeaderStatusPill(
                    label = if (isWakeActive) "Wake ON" else "Wake OFF",
                    accentColor = if (isWakeActive) semantic.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                    isActive = isWakeActive,
                    stateDesc = if (isWakeActive) "Active" else "Off",
                    contentDesc = "Hands-free wake status",
                    testTag = "wake_status_pill",
                    onClick = onOpenVoiceSettings
                )

                HeaderStatusPill(
                    label = syncStatus.label,
                    accentColor = syncPillColor,
                    isActive = syncStatus.tone == ChatSyncStatusTone.SYNCED || syncStatus.tone == ChatSyncStatusTone.WARNING,
                    contentDesc = "Sync status ${syncStatus.label}",
                    testTag = "chat_sync_status_pill",
                    onClick = onSyncPillClick
                )

                HeaderStatusPill(
                    label = "Voice Overlay",
                    accentColor = MaterialTheme.colorScheme.primary,
                    isActive = false,
                    icon = Icons.Rounded.GraphicEq,
                    contentDesc = "Open full screen Voice Mode overlay",
                    testTag = "open_voice_overlay_pill",
                    onClick = onOpenVoiceOverlay
                )
            }

            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
                thickness = 0.5.dp
            )
        }
    }
}

@Composable
private fun HeaderStatusPill(
    label: String,
    accentColor: Color,
    isActive: Boolean,
    contentDesc: String,
    testTag: String,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    stateDesc: String? = null
) {
    Box(
        modifier = Modifier
            .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
            .clip(YuzinComponentShapes.Pill)
            .clickable(onClick = onClick)
            .semantics {
                role = Role.Button
                contentDescription = contentDesc
                if (!stateDesc.isNullOrBlank()) {
                    stateDescription = stateDesc
                }
            }
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = YuzinComponentShapes.Pill,
            color = if (isActive) {
                accentColor.copy(alpha = 0.12f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            },
            border = BorderStroke(
                width = 0.5.dp,
                color = if (isActive) accentColor.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                if (icon != null) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(12.dp)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium,
                    color = accentColor,
                    maxLines = 1
                )
            }
        }
    }
}
