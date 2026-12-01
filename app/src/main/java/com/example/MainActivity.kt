package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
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
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.GuestMigrationDialog
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.MemoriesScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.screens.PersonalityScreen
import com.example.ui.screens.PrivacyScreen
import com.example.ui.screens.SignInScreen
import com.example.ui.screens.TrainingLabScreen
import com.example.ui.screens.VoiceLanguageScreen
import com.example.ui.theme.LocalYuzinColors
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.example.util.configureAppCheck

enum class ScreenTab {
    CHAT,
    ACTIONS,
    MEMORIES,
    PERSONALITY,
    VOICE,
    PRIVACY,
    DIAGNOSTICS,
    TRAINING_LAB,
    HISTORY,
    SIGN_IN
}

class MainActivity : ComponentActivity() {

    private val viewModel: YuzinViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Configure App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            handleLaunchIntent(intent)
        }
        setContent {
            val userProfile by viewModel.userProfile.collectAsState()
            MyApplicationTheme(themeMode = userProfile.themeMode) {
                YuzinApp(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleLaunchIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        com.example.domain.wake.QuickActivationHelper.setAppForegrounded(true)
        val hasMic = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        viewModel.onAppForegrounded(hasMicPermission = hasMic)
    }

    private fun handleLaunchIntent(intent: android.content.Intent?) {
        val startListening = intent?.getBooleanExtra(com.example.domain.wake.WakePhraseService.EXTRA_START_LISTENING, false) ?: false
        val trailing = intent?.getStringExtra(com.example.domain.wake.WakePhraseService.EXTRA_TRAILING_COMMAND).orEmpty()
        viewModel.handleQuickActivationIntent(
            action = intent?.action,
            startListeningExtra = startListening,
            trailingCommand = trailing
        )
        val dueReminderId = intent?.getLongExtra(com.example.domain.proactive.ProactiveManager.EXTRA_DUE_REMINDER_ID, -1L) ?: -1L
        if (dueReminderId > 0L) {
            viewModel.onReminderNotificationOpened(dueReminderId)
        }
        if (intent?.action == com.example.domain.proactive.ProactiveManager.ACTION_OPEN_FOLLOWUP_CHAT) {
            val followUpId = intent.getLongExtra(com.example.domain.proactive.ProactiveManager.EXTRA_FOLLOWUP_ID, -1L)
            val sourceSession = intent.getStringExtra(com.example.domain.proactive.ProactiveManager.EXTRA_SOURCE_SESSION_ID).orEmpty()
            viewModel.onFollowUpNotificationOpened(followUpId, sourceSession)
        }
    }

    override fun onPause() {
        super.onPause()
        if (!isChangingConfigurations) {
            com.example.domain.wake.QuickActivationHelper.setAppForegrounded(false)
            viewModel.onAppBackgrounded()
        }
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) {
            com.example.domain.wake.QuickActivationHelper.setAppForegrounded(false)
            viewModel.onAppBackgrounded()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun YuzinApp(viewModel: YuzinViewModel) {
    val userProfile by viewModel.userProfile.collectAsState()
    val bypassOnboarding by viewModel.bypassOnboardingForVoiceEntry.collectAsState()
    val pendingGuestMigration by viewModel.pendingGuestMigration.collectAsState()
    val isMigrationInProgress by viewModel.isMigrationInProgress.collectAsState()
    val context = androidx.compose.ui.platform.LocalContext.current
    var currentTab by remember { mutableStateOf(ScreenTab.CHAT) }
    var hasRequestedRootMic by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        (context as? ComponentActivity)?.let { activity ->
            viewModel.trySilentAutoSignIn(activity)
        }
    }

    val rootMicPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val activity = context as? ComponentActivity
        val showRationale = activity?.let {
            ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
        } ?: true
        viewModel.onMicrophonePermissionResult(
            granted = granted,
            shouldShowRationale = if (hasRequestedRootMic) showRationale else true
        )
    }

    LaunchedEffect(viewModel) {
        viewModel.navigateToChatEvents.collect {
            currentTab = ScreenTab.CHAT
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.navigateToActionsEvents.collect {
            currentTab = ScreenTab.ACTIONS
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.requestMicPermissionEvents.collect {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (granted) {
                viewModel.onMicrophonePermissionResult(granted = true, shouldShowRationale = true)
            } else {
                hasRequestedRootMic = true
                viewModel.onMicrophonePermissionRequested()
                rootMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    // First-run onboarding check (bypassed if launched directly via Talk to Yuzin / Open Chat shortcut)
    if (!userProfile.isOnboardingCompleted && !bypassOnboarding) {
        OnboardingScreen(
            viewModel = viewModel,
            onFinished = {
                currentTab = ScreenTab.CHAT
            }
        )
    } else {
        // Back button navigation
        BackHandler(enabled = currentTab != ScreenTab.CHAT) {
            currentTab = when (currentTab) {
                ScreenTab.DIAGNOSTICS, ScreenTab.TRAINING_LAB -> ScreenTab.PRIVACY
                else -> ScreenTab.CHAT
            }
        }

        val isImeVisible = WindowInsets.isImeVisible
        val showPrimaryNav = currentTab != ScreenTab.HISTORY &&
            currentTab != ScreenTab.SIGN_IN &&
            currentTab != ScreenTab.DIAGNOSTICS &&
            currentTab != ScreenTab.TRAINING_LAB

        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 720.dp
            val showBottomNav = !useNavigationRail && showPrimaryNav && !(currentTab == ScreenTab.CHAT && isImeVisible)

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                contentWindowInsets = WindowInsets(0.dp),
                bottomBar = {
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
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavigationRail && showPrimaryNav) {
                        val colors = LocalYuzinColors.current
                        NavigationRail(
                            containerColor = colors.surface,
                            modifier = Modifier
                                .fillMaxHeight()
                                .windowInsetsPadding(WindowInsets.statusBars)
                        ) {
                            NavigationRailItem(
                                selected = currentTab == ScreenTab.CHAT,
                                onClick = { currentTab = ScreenTab.CHAT },
                                icon = { Icon(Icons.Default.ChatBubble, contentDescription = "Chat") },
                                label = { Text("Chat", fontSize = 11.sp) },
                                colors = navigationRailItemColors(),
                                modifier = Modifier.testTag("nav_chat_tab")
                            )
                            NavigationRailItem(
                                selected = currentTab == ScreenTab.ACTIONS,
                                onClick = { currentTab = ScreenTab.ACTIONS },
                                icon = { Icon(Icons.Default.Bolt, contentDescription = "Tools") },
                                label = { Text("Tools", fontSize = 11.sp) },
                                colors = navigationRailItemColors(),
                                modifier = Modifier.testTag("nav_tools_tab")
                            )
                            NavigationRailItem(
                                selected = currentTab == ScreenTab.MEMORIES,
                                onClick = { currentTab = ScreenTab.MEMORIES },
                                icon = { Icon(Icons.Default.Psychology, contentDescription = "Memories") },
                                label = { Text("Memories", fontSize = 11.sp) },
                                colors = navigationRailItemColors(),
                                modifier = Modifier.testTag("nav_memories_tab")
                            )
                            NavigationRailItem(
                                selected = currentTab == ScreenTab.VOICE,
                                onClick = { currentTab = ScreenTab.VOICE },
                                icon = { Icon(Icons.Default.GraphicEq, contentDescription = "Voice") },
                                label = { Text("Voice", fontSize = 11.sp) },
                                colors = navigationRailItemColors(),
                                modifier = Modifier.testTag("nav_voice_tab")
                            )
                            NavigationRailItem(
                                selected = currentTab == ScreenTab.PERSONALITY,
                                onClick = { currentTab = ScreenTab.PERSONALITY },
                                icon = { Icon(Icons.Default.Tune, contentDescription = "Personality") },
                                label = { Text("Personality", fontSize = 11.sp) },
                                colors = navigationRailItemColors(),
                                modifier = Modifier.testTag("nav_personality_tab")
                            )
                        }
                    }

                    Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                        Crossfade(
                            targetState = currentTab,
                            modifier = Modifier.fillMaxSize(),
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
                                    onNavigateToActions = { currentTab = ScreenTab.ACTIONS },
                                    onNavigateToSignIn = { currentTab = ScreenTab.SIGN_IN },
                                    onNavigateToDiagnostics = { currentTab = ScreenTab.DIAGNOSTICS }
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
                                    onBack = { currentTab = ScreenTab.CHAT },
                                    onNavigateToSignIn = { currentTab = ScreenTab.SIGN_IN },
                                    onNavigateToDiagnostics = { currentTab = ScreenTab.DIAGNOSTICS },
                                    onNavigateToTrainingLab = { currentTab = ScreenTab.TRAINING_LAB }
                                )
                                ScreenTab.DIAGNOSTICS -> DiagnosticsScreen(
                                    viewModel = viewModel,
                                    onBack = { currentTab = ScreenTab.PRIVACY },
                                    onNavigateToSignIn = { currentTab = ScreenTab.SIGN_IN }
                                )
                                ScreenTab.TRAINING_LAB -> TrainingLabScreen(
                                    viewModel = viewModel,
                                    onBack = { currentTab = ScreenTab.PRIVACY },
                                    onNavigateToSignIn = { currentTab = ScreenTab.SIGN_IN }
                                )
                                ScreenTab.HISTORY -> HistoryScreen(
                                    viewModel = viewModel,
                                    onBack = { currentTab = ScreenTab.CHAT },
                                    onSessionSelected = { currentTab = ScreenTab.CHAT }
                                )
                                ScreenTab.SIGN_IN -> SignInScreen(
                                    viewModel = viewModel,
                                    onBack = { currentTab = ScreenTab.CHAT }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingGuestMigration?.let { summary ->
        GuestMigrationDialog(
            summary = summary,
            isMigrating = isMigrationInProgress,
            onSelectStrategy = { strategy ->
                viewModel.executeGuestMigration(strategy)
            }
        )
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

@Composable
private fun navigationRailItemColors(): NavigationRailItemColors {
    val colors = LocalYuzinColors.current
    return NavigationRailItemDefaults.colors(
        selectedIconColor = colors.primary,
        selectedTextColor = colors.primary,
        indicatorColor = colors.primary.copy(alpha = 0.15f),
        unselectedIconColor = colors.textMuted,
        unselectedTextColor = colors.textMuted
    )
}
