package com.example.ui.navigation

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.FilterChip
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.AuthState
import com.example.data.model.UserProfile
import com.example.ui.components.YuzinBrandLogo
import com.example.ui.components.YuzinPrimaryButton
import com.example.ui.history.ConversationHistoryContent
import com.example.ui.history.ConversationHistoryUiState
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme

@Composable
fun YuzinNavigationDrawerContent(
    historyUiState: ConversationHistoryUiState,
    currentDestination: YuzinDestination,
    userProfile: UserProfile,
    authState: AuthState,
    onNewChat: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onSelectSession: (String) -> Unit,
    onTogglePin: (String) -> Unit,
    onRenameSession: (String, String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onNavigateToDestination: (YuzinDestination) -> Unit,
    onOpenProfileOrAccount: () -> Unit,
    onOpenSettings: () -> Unit,
    onCloseDrawer: (() -> Unit)? = null,
    onDismissOnNavigation: (() -> Unit)? = onCloseDrawer,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = YuzinTheme.spacing.md, vertical = YuzinTheme.spacing.sm)
            .testTag("history_drawer_content")
    ) {
        // Brand Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                YuzinBrandLogo(
                    height = 24.dp,
                    contentDescription = "Yuzin brand logo",
                    modifier = Modifier.testTag("drawer_brand_logo")
                )
                Text(
                    text = userProfile.aiNickname.ifBlank { "Yuzin" },
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (onCloseDrawer != null) {
                IconButton(
                    onClick = onCloseDrawer,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("drawer_close_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close navigation drawer",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(YuzinTheme.spacing.sm))

        // Primary New Chat CTA
        YuzinPrimaryButton(
            onClick = onNewChat,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("drawer_new_chat_btn")
        ) {
            Icon(
                imageVector = Icons.Rounded.AddComment,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("New Chat")
        }

        Spacer(modifier = Modifier.height(YuzinTheme.spacing.sm))

        // Searchable, Pinned, and Date-Grouped Conversations
        ConversationHistoryContent(
            uiState = historyUiState,
            onSearchQueryChange = onSearchQueryChange,
            onClearSearch = onClearSearch,
            onSelectSession = { sessionId ->
                onSelectSession(sessionId)
                onDismissOnNavigation?.invoke()
            },
            onTogglePin = onTogglePin,
            onRenameSession = onRenameSession,
            onDeleteSession = onDeleteSession,
            onNewChat = onNewChat,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(YuzinTheme.spacing.xs))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(modifier = Modifier.height(YuzinTheme.spacing.xs))

        // Everyday Companion Quick Destinations (keeps Diagnostics & Training Lab out of drawer)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = currentDestination == YuzinDestination.CHAT,
                onClick = { onNavigateToDestination(YuzinDestination.CHAT) },
                label = { Text("Chat") },
                leadingIcon = {
                    Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                modifier = Modifier.testTag("drawer_quick_chat_btn")
            )
            FilterChip(
                selected = currentDestination == YuzinDestination.ASSISTANT,
                onClick = { onNavigateToDestination(YuzinDestination.ASSISTANT) },
                label = { Text("Assistant") },
                leadingIcon = {
                    Icon(Icons.Rounded.CheckCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                modifier = Modifier.testTag("drawer_quick_assistant_btn")
            )
            FilterChip(
                selected = currentDestination == YuzinDestination.ACTIONS,
                onClick = { onNavigateToDestination(YuzinDestination.ACTIONS) },
                label = { Text("Tools") },
                leadingIcon = {
                    Icon(Icons.Rounded.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                modifier = Modifier.testTag("drawer_quick_tools_btn")
            )
            FilterChip(
                selected = currentDestination == YuzinDestination.MEMORIES,
                onClick = { onNavigateToDestination(YuzinDestination.MEMORIES) },
                label = { Text("Memories") },
                leadingIcon = {
                    Icon(Icons.Rounded.Psychology, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                modifier = Modifier.testTag("drawer_quick_memories_btn")
            )
            FilterChip(
                selected = currentDestination == YuzinDestination.VOICE,
                onClick = { onNavigateToDestination(YuzinDestination.VOICE) },
                label = { Text("Voice") },
                leadingIcon = {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                modifier = Modifier.testTag("drawer_quick_voice_btn")
            )
            FilterChip(
                selected = currentDestination == YuzinDestination.PERSONALITY,
                onClick = { onNavigateToDestination(YuzinDestination.PERSONALITY) },
                label = { Text("Style") },
                leadingIcon = {
                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                modifier = Modifier.testTag("drawer_quick_style_btn")
            )
        }

        Spacer(modifier = Modifier.height(YuzinTheme.spacing.xs))

        // Profile/Account & Settings Footer
        val isSignedIn = authState is AuthState.SignedIn
        val accountTitle = when (authState) {
            is AuthState.SignedIn -> authState.displayName.ifBlank { authState.email.ifBlank { "Google Account" } }
            else -> userProfile.userName.ifBlank { "Guest mode" }
        }
        val accountSubtitle = when (authState) {
            is AuthState.SignedIn -> authState.email.ifBlank { "Synced account" }
            else -> "Local on this device • Sign in"
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(
                onClick = onOpenProfileOrAccount,
                shape = YuzinComponentShapes.Card,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("drawer_account_card")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSignedIn) YuzinTheme.colors.successContainer
                                else MaterialTheme.colorScheme.primaryContainer
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isSignedIn) Icons.Rounded.VerifiedUser else Icons.Rounded.AccountCircle,
                            contentDescription = null,
                            tint = if (isSignedIn) YuzinTheme.colors.success else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = accountTitle,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = accountSubtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            val isSettingsSelected = currentDestination == YuzinDestination.SETTINGS ||
                currentDestination == YuzinDestination.SETTINGS_ACCOUNT ||
                currentDestination == YuzinDestination.APPEARANCE ||
                currentDestination == YuzinDestination.PRIVACY ||
                currentDestination == YuzinDestination.NOTIFICATIONS ||
                currentDestination == YuzinDestination.ADVANCED_STUDIO ||
                currentDestination == YuzinDestination.KNOWLEDGE_STUDIO ||
                currentDestination == YuzinDestination.TRAINING_LAB ||
                currentDestination == YuzinDestination.EVALUATIONS ||
                currentDestination == YuzinDestination.DIAGNOSTICS ||
                currentDestination == YuzinDestination.ABOUT

            Surface(
                onClick = onOpenSettings,
                shape = YuzinComponentShapes.Card,
                color = if (isSettingsSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("drawer_settings_btn")
            ) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = "Settings",
                        tint = if (isSettingsSelected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}
