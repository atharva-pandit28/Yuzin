package com.example.ui.screens.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.data.model.AuthState
import com.example.data.model.CloudSyncState
import com.example.ui.components.YuzinBadge
import com.example.ui.components.YuzinOutlinedButton
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.resolveYuzinWindowSize
import com.example.ui.viewmodel.YuzinViewModel

private data class SettingsCategoryItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val section: String,
    val keywords: String,
    val icon: ImageVector,
    val badgeText: String? = null,
    val badgeAccent: Color? = null,
    val testTag: String,
    val onClick: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onNavigateToAccount: () -> Unit,
    onNavigateToAppearance: () -> Unit,
    onNavigateToVoice: () -> Unit,
    onNavigateToPersonality: () -> Unit,
    onNavigateToMemories: () -> Unit,
    onNavigateToPrivacy: () -> Unit,
    onNavigateToNotifications: () -> Unit,
    onNavigateToAdvancedStudio: () -> Unit,
    onNavigateToAbout: () -> Unit
) {
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val syncSummary by viewModel.syncSummary.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val semantic = YuzinTheme.colors

    var searchQuery by rememberSaveable { mutableStateOf("") }

    val themeLabel = when (userProfile.themeMode.uppercase()) {
        "DARK" -> "Dark mode"
        "LIGHT" -> "Light mode"
        else -> "System Auto"
    }

    val gearLabel = when (userProfile.conversationGear.uppercase()) {
        "FRIEND" -> "Friend"
        "ASSISTANT" -> "Assistant"
        "DEBATE" -> "Debate"
        else -> "Adaptive"
    }

    val accountSubtitle = when (val auth = authState) {
        is AuthState.SignedIn -> buildString {
            append(auth.email.ifBlank { auth.displayName.ifBlank { "Google Account" } })
            append(" • ")
            append(
                when (syncSummary.state) {
                    CloudSyncState.SYNCED -> "Synced"
                    CloudSyncState.SYNCING -> "Syncing"
                    CloudSyncState.OFFLINE -> "Offline"
                    CloudSyncState.SYNC_ERROR -> "Attention needed"
                    CloudSyncState.LOCAL_ONLY -> "Connected"
                }
            )
        }
        is AuthState.SigningIn -> "Signing in with Google…"
        else -> "Guest mode • Saved only on this device"
    }

    val notificationsSubtitle = when {
        userProfile.globalNotificationsPaused -> "Paused • No alerts or proactive check-ins"
        userProfile.proactiveEnabled && userProfile.dailySummaryEnabled -> "Reminders, proactive check-ins & daily briefings"
        userProfile.proactiveEnabled -> "Reminders & proactive follow-ups enabled"
        userProfile.reminderNotificationsEnabled -> "Reminders enabled"
        else -> "Notifications muted"
    }

    val primaryColor = MaterialTheme.colorScheme.primary

    val allCategories = remember(
        accountSubtitle,
        authState,
        themeLabel,
        userProfile.primaryLanguage,
        userProfile.autoSpeakResponse,
        userProfile.voiceConversationEnabled,
        gearLabel,
        userProfile.currentPresetName,
        memories.size,
        userProfile.memoryEnabled,
        notificationsSubtitle,
        semantic,
        primaryColor
    ) {
        listOf(
            SettingsCategoryItem(
                id = "account",
                title = "Your Account",
                subtitle = accountSubtitle,
                section = "Account & Look",
                keywords = "google sign in sync devices backup export profile guest",
                icon = Icons.Rounded.AccountCircle,
                badgeText = if (authState is AuthState.SignedIn) "Signed in" else "Guest",
                badgeAccent = if (authState is AuthState.SignedIn) semantic.success else primaryColor,
                testTag = "settings_item_account",
                onClick = onNavigateToAccount
            ),
            SettingsCategoryItem(
                id = "appearance",
                title = "Appearance",
                subtitle = "$themeLabel • Calm canvas theme",
                section = "Account & Look",
                keywords = "theme dark light system auto colors surface appearance",
                icon = Icons.Rounded.Palette,
                badgeText = themeLabel,
                testTag = "settings_item_appearance",
                onClick = onNavigateToAppearance
            ),
            SettingsCategoryItem(
                id = "voice",
                title = "Voice & Language",
                subtitle = "${userProfile.primaryLanguage} • ${if (userProfile.voiceConversationEnabled) "Voice replies on" else if (userProfile.autoSpeakResponse) "Spoken replies on" else "Tap to speak"}",
                section = "Companion & Memory",
                keywords = "voice speech language english hindi hinglish tts speed wake word mic",
                icon = Icons.Rounded.GraphicEq,
                badgeText = userProfile.primaryLanguage,
                testTag = "settings_item_voice",
                onClick = onNavigateToVoice
            ),
            SettingsCategoryItem(
                id = "personality",
                title = "Personality",
                subtitle = "$gearLabel gear • ${userProfile.currentPresetName}",
                section = "Companion & Memory",
                keywords = "personality gear tone humor sarcasm debate preset style pacing",
                icon = Icons.Rounded.Tune,
                badgeText = gearLabel,
                testTag = "settings_item_personality",
                onClick = onNavigateToPersonality
            ),
            SettingsCategoryItem(
                id = "memories",
                title = "Memories",
                subtitle = if (userProfile.memoryEnabled) {
                    "${memories.size} saved • Learning active"
                } else {
                    "${memories.size} saved • Memory paused"
                },
                section = "Companion & Memory",
                keywords = "memory remember facts projects pause forget clear edit",
                icon = Icons.Rounded.Psychology,
                badgeText = if (userProfile.memoryEnabled) "Active" else "Paused",
                badgeAccent = if (userProfile.memoryEnabled) semantic.success else semantic.warning,
                testTag = "settings_item_memories",
                onClick = onNavigateToMemories
            ),
            SettingsCategoryItem(
                id = "privacy",
                title = "Privacy & Data",
                subtitle = "Storage scope, microphone permission, exports & data removal",
                section = "Privacy & Alerts",
                keywords = "privacy data clear delete export permission mic storage local cloud",
                icon = Icons.Rounded.Shield,
                testTag = "settings_item_privacy",
                onClick = onNavigateToPrivacy
            ),
            SettingsCategoryItem(
                id = "notifications",
                title = "Notifications",
                subtitle = notificationsSubtitle,
                section = "Privacy & Alerts",
                keywords = "notifications alerts quiet hours reminders check-ins briefing pause",
                icon = Icons.Rounded.Notifications,
                testTag = "settings_item_notifications",
                onClick = onNavigateToNotifications
            ),
            SettingsCategoryItem(
                id = "advanced_studio",
                title = "Advanced Studio",
                subtitle = "Connectivity diagnostics, Training Lab, Knowledge Studio & AI usage",
                section = "Studio & Info",
                keywords = "advanced diagnostics training lab knowledge rag studio token usage budget model probe",
                icon = Icons.Rounded.Build,
                testTag = "settings_item_advanced_studio",
                onClick = onNavigateToAdvancedStudio
            ),
            SettingsCategoryItem(
                id = "about",
                title = "About Yuzin",
                subtitle = "Version ${BuildConfig.VERSION_NAME} • How local & cloud features work",
                section = "Studio & Info",
                keywords = "about version build yuzin architecture info",
                icon = Icons.Rounded.Info,
                badgeText = "v${BuildConfig.VERSION_NAME}",
                testTag = "settings_item_about",
                onClick = onNavigateToAbout
            )
        )
    }

    val filteredCategories = remember(allCategories, searchQuery) {
        val q = searchQuery.trim()
        if (q.isBlank()) {
            allCategories
        } else {
            allCategories.filter { item ->
                item.title.contains(q, ignoreCase = true) ||
                    item.subtitle.contains(q, ignoreCase = true) ||
                    item.keywords.contains(q, ignoreCase = true)
            }
        }
    }

    val groupedCategories = remember(filteredCategories) {
        filteredCategories.groupBy { it.section }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("settings_screen_title")
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_back_btn")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .windowInsetsPadding(WindowInsets.navigationBars),
            contentAlignment = Alignment.TopCenter
        ) {
            val windowSize = resolveYuzinWindowSize(maxWidth)
            val horizontalPad = YuzinTheme.spacing.screenHorizontalPadding(windowSize)
            val maxContentWidth = when {
                maxWidth >= 840.dp -> 760.dp
                maxWidth >= 600.dp -> 640.dp
                else -> 640.dp
            }

            LazyColumn(
                modifier = Modifier
                    .widthIn(max = maxContentWidth)
                    .fillMaxSize()
                    .testTag("settings_hub_list"),
                contentPadding = PaddingValues(
                    horizontal = horizontalPad,
                    vertical = YuzinTheme.spacing.md
                ),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm)
            ) {
                item(key = "settings_search_header") {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = {
                            Text(
                                text = "Search settings, theme, voice, privacy…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        trailingIcon = {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchQuery = "" },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("settings_search_clear_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        singleLine = true,
                        shape = YuzinComponentShapes.Card,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
                            focusedContainerColor = MaterialTheme.colorScheme.surface,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = YuzinTheme.spacing.inputMinHeight)
                            .testTag("settings_search_input")
                    )
                }

                if (filteredCategories.isEmpty()) {
                    item(key = "settings_search_empty") {
                        YuzinSurfaceCard(
                            modifier = Modifier
                                .padding(top = YuzinTheme.spacing.sm)
                                .testTag("settings_search_empty_card")
                        ) {
                            Text(
                                text = "No matching settings found",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Try searching for Account, Appearance, Voice, Personality, Memories, Privacy, Notifications, or Advanced Studio.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(YuzinTheme.spacing.xs))
                            YuzinOutlinedButton(
                                onClick = { searchQuery = "" },
                                modifier = Modifier.testTag("settings_empty_clear_btn")
                            ) {
                                Text("Clear search")
                            }
                        }
                    }
                } else {
                    groupedCategories.forEach { (sectionTitle, itemsInSection) ->
                        item(key = "section_$sectionTitle") {
                            Text(
                                text = sectionTitle,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(
                                    top = YuzinTheme.spacing.xs,
                                    bottom = YuzinTheme.spacing.xxs
                                )
                            )
                        }

                        items(itemsInSection, key = { it.id }) { category ->
                            SettingsCategoryRowCard(item = category)
                        }
                    }
                }

                item(key = "settings_bottom_spacer") {
                    Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
                }
            }
        }
    }
}

@Composable
private fun SettingsCategoryRowCard(
    item: SettingsCategoryItem
) {
    Surface(
        onClick = item.onClick,
        shape = YuzinComponentShapes.Card,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(0.75.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .clip(YuzinComponentShapes.Card)
            .testTag(item.testTag)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = YuzinTheme.spacing.md,
                    vertical = YuzinTheme.spacing.sm
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(YuzinComponentShapes.Chip)
                    .background(MaterialTheme.colorScheme.surfaceContainerLow),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = item.icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
            }

            Spacer(modifier = Modifier.width(YuzinTheme.spacing.sm))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = item.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = item.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!item.badgeText.isNullOrBlank()) {
                Spacer(modifier = Modifier.width(YuzinTheme.spacing.xs))
                val badgeAccent = item.badgeAccent
                YuzinBadge(
                    label = item.badgeText,
                    containerColor = badgeAccent?.copy(alpha = 0.14f),
                    contentColor = badgeAccent
                )
            }

            Spacer(modifier = Modifier.width(YuzinTheme.spacing.xxs))

            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = "Open ${item.title}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
