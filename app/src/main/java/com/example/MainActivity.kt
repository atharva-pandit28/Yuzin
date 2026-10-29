package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.MemoriesScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PersonalityScreen
import com.example.ui.screens.PrivacyScreen
import com.example.ui.screens.VoiceLanguageScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.YuzinCyanPrimary
import com.example.ui.theme.YuzinSurface
import com.example.ui.theme.YuzinSurfaceBorder
import com.example.ui.theme.YuzinTextMuted
import com.example.ui.theme.YuzinTextPrimary
import com.example.ui.viewmodel.YuzinViewModel

enum class ScreenTab {
    CHAT,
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
        enableEdgeToEdge()
        setContent {
            MyApplicationTheme {
                YuzinApp(viewModel = viewModel)
            }
        }
    }
}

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

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            contentWindowInsets = WindowInsets(0.dp),
            bottomBar = {
                // Show bottom navigation on primary screens
                if (currentTab != ScreenTab.HISTORY) {
                    NavigationBar(
                        containerColor = YuzinSurface,
                        windowInsets = WindowInsets.navigationBars,
                        tonalElevation = 8.dp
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
                            selected = currentTab == ScreenTab.MEMORIES,
                            onClick = { currentTab = ScreenTab.MEMORIES },
                            icon = { Icon(Icons.Default.Psychology, contentDescription = "Memories") },
                            label = { Text("Memories", fontSize = 11.sp) },
                            colors = navigationItemColors(),
                            modifier = Modifier.testTag("nav_memories_tab")
                        )
                        NavigationBarItem(
                            selected = currentTab == ScreenTab.PERSONALITY,
                            onClick = { currentTab = ScreenTab.PERSONALITY },
                            icon = { Icon(Icons.Default.Tune, contentDescription = "Personality") },
                            label = { Text("Personality", fontSize = 11.sp) },
                            colors = navigationItemColors(),
                            modifier = Modifier.testTag("nav_personality_tab")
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
                            selected = currentTab == ScreenTab.PRIVACY,
                            onClick = { currentTab = ScreenTab.PRIVACY },
                            icon = { Icon(Icons.Default.Security, contentDescription = "Privacy") },
                            label = { Text("Privacy", fontSize = 11.sp) },
                            colors = navigationItemColors(),
                            modifier = Modifier.testTag("nav_privacy_tab")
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
                        onNavigateToPrivacy = { currentTab = ScreenTab.PRIVACY }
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
private fun navigationItemColors() = NavigationBarItemDefaults.colors(
    selectedIconColor = YuzinCyanPrimary,
    selectedTextColor = YuzinCyanPrimary,
    indicatorColor = YuzinCyanPrimary.copy(alpha = 0.15f),
    unselectedIconColor = YuzinTextMuted,
    unselectedTextColor = YuzinTextMuted
)
