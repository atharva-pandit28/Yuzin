package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.ActionsScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.MemoriesScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PersonalityScreen
import com.example.ui.screens.PrivacyScreen
import com.example.ui.screens.VoiceLanguageScreen
import com.example.ui.theme.LocalYuzinColors
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.YuzinCyanPrimary
import com.example.ui.theme.YuzinSurface
import com.example.ui.theme.YuzinSurfaceBorder
import com.example.ui.theme.YuzinTextMuted
import com.example.ui.theme.YuzinTextPrimary
import com.example.ui.viewmodel.YuzinViewModel
import com.example.util.configureAppCheck

enum class ScreenTab {
    CHAT,
    ACTIONS,
    MEMORIES,
    PERSONALITY,
    VOICE,
    PRIVACY,
    HISTORY
}

class MainActivity : ComponentActivity() {

    private val viewModel: YuzinViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        handleWakeIntent(intent)
        setContent {
            val userProfile by viewModel.userProfile.collectAsState()
            MyApplicationTheme(themeMode = userProfile.themeMode) {
                YuzinApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleWakeIntent(intent)
    }

    private fun handleWakeIntent(intent: android.content.Intent?) {
        val startListening = intent?.getBooleanExtra(com.example.domain.wake.WakePhraseService.EXTRA_START_LISTENING, false) ?: false
        val trailing = intent?.getStringExtra(com.example.domain.wake.WakePhraseService.EXTRA_TRAILING_COMMAND).orEmpty()
        if (startListening) {
            viewModel.handleWakeActivation(trailing)
        }
    }

    override fun onPause() {
        super.onPause()
        viewModel.stopVoiceInput()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun YuzinApp(viewModel: YuzinViewModel) {
    val userProfile by viewModel.userProfile.collectAsState()
    var currentTab by remember { mutableStateOf(ScreenTab.CHAT) }

    // First-run onboarding check
    if (!userProfile.isOnboardingCompleted) {
        OnboardingScreen(
            viewModel = viewModel,
            onFinished = {
                currentTab = ScreenTab.CHAT
            }
        )
    } else {
        // Back button navigation
        BackHandler(enabled = currentTab != ScreenTab.CHAT) {
            currentTab = ScreenTab.CHAT
        }

        val isImeVisible = WindowInsets.isImeVisible
        val showBottomNav = currentTab != ScreenTab.HISTORY && !(currentTab == ScreenTab.CHAT && isImeVisible)

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0.dp),
            bottomBar = {
                // Show bottom navigation on primary screens, hiding when keyboard opens in Chat
                if (showBottomNav) {
                    val colors = LocalYuzinColors.current
                    NavigationBar(
                        containerColor = colors.surface,
                        windowInsets = WindowInsets.navigationBars,
                        tonalElevation = 6.dp
                    ) {
                        NavigationBarItem(
                            selected = currentTab == ScreenTab.CHAT,
                            onClick = { currentTab = ScreenTab.CHAT },
                            icon = { Icon(Icons.Default.ChatBubble, contentDescription = "Chat") },
                            label = { Text("Chat", fontSize = 11.sp) },
                            colors = navigationItemColors(),
                            modifier = Modifier.testTag("nav_chat_tab")
                        )
                        NavigationBarItem(
                            selected = currentTab == ScreenTab.ACTIONS,
                            onClick = { currentTab = ScreenTab.ACTIONS },
                            icon = { Icon(Icons.Default.Bolt, contentDescription = "Tools") },
                            label = { Text("Tools", fontSize = 11.sp) },
                            colors = navigationItemColors(),
                            modifier = Modifier.testTag("nav_tools_tab")
                        )
                        NavigationBarItem(
                            selected = currentTab == ScreenTab.MEMORIES,
                            onClick = { currentTab = ScreenTab.MEMORIES },
                            icon = { Icon(Icons.Default.Psychology, contentDescription = "Memories") },
                            label = { Text("Memories", fontSize = 11.sp) },
                            colors = navigationItemColors(),
                            modifier = Modifier.testTag("nav_memories_tab")
                        )
                        NavigationBarItem(
                            selected = currentTab == ScreenTab.VOICE,
                            onClick = { currentTab = ScreenTab.VOICE },
                            icon = { Icon(Icons.Default.GraphicEq, contentDescription = "Voice") },
                            label = { Text("Voice", fontSize = 11.sp) },
                            colors = navigationItemColors(),
                            modifier = Modifier.testTag("nav_voice_tab")
                        )
                        NavigationBarItem(
                            selected = currentTab == ScreenTab.PERSONALITY,
                            onClick = { currentTab = ScreenTab.PERSONALITY },
                            icon = { Icon(Icons.Default.Tune, contentDescription = "Personality") },
                            label = { Text("Personality", fontSize = 11.sp) },
                            colors = navigationItemColors(),
                            modifier = Modifier.testTag("nav_personality_tab")
                        )
                    }
                }
            }
        ) { innerPadding ->
            Crossfade(
                targetState = currentTab,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                label = "screen_transition"
            ) { target ->
                when (target) {
                    ScreenTab.CHAT -> ChatScreen(
                        viewModel = viewModel,
                        onNavigateToMemories = { currentTab = ScreenTab.MEMORIES },
                        onNavigateToPersonality = { currentTab = ScreenTab.PERSONALITY },
                        onNavigateToVoice = { currentTab = ScreenTab.VOICE },
                        onNavigateToHistory = { currentTab = ScreenTab.HISTORY },
                        onNavigateToPrivacy = { currentTab = ScreenTab.PRIVACY },
                        onNavigateToActions = { currentTab = ScreenTab.ACTIONS }
                    )
                    ScreenTab.ACTIONS -> ActionsScreen(
                        viewModel = viewModel,
                        onBack = { currentTab = ScreenTab.CHAT }
                    )
                    ScreenTab.MEMORIES -> MemoriesScreen(
                        viewModel = viewModel,
                        onBack = { currentTab = ScreenTab.CHAT }
                    )
                    ScreenTab.PERSONALITY -> PersonalityScreen(
                        viewModel = viewModel,
                        onBack = { currentTab = ScreenTab.CHAT }
                    )
                    ScreenTab.VOICE -> VoiceLanguageScreen(
                        viewModel = viewModel,
                        onBack = { currentTab = ScreenTab.CHAT }
                    )
                    ScreenTab.PRIVACY -> PrivacyScreen(
                        viewModel = viewModel,
                        onBack = { currentTab = ScreenTab.CHAT }
                    )
                    ScreenTab.HISTORY -> HistoryScreen(
                        viewModel = viewModel,
                        onBack = { currentTab = ScreenTab.CHAT },
                        onSessionSelected = { currentTab = ScreenTab.CHAT }
                    )
                }
            }
        }
    }
}

@Composable
private fun navigationItemColors(): NavigationBarItemColors {
    val colors = LocalYuzinColors.current
    return NavigationBarItemDefaults.colors(
        selectedIconColor = colors.primary,
        selectedTextColor = colors.primary,
        indicatorColor = colors.primary.copy(alpha = 0.15f),
        unselectedIconColor = colors.textMuted,
        unselectedTextColor = colors.textMuted
    )
}
