package com.example.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddComment
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemColors
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.PermanentDrawerSheet
import androidx.compose.material3.PermanentNavigationDrawer
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.screens.ActionsScreen
import com.example.ui.screens.ChatScreen
import com.example.ui.screens.DiagnosticsScreen
import com.example.ui.screens.HistoryScreen
import com.example.ui.screens.MemoriesScreen
import com.example.ui.screens.PersonalityScreen
import com.example.ui.screens.PrivacyScreen
import com.example.ui.screens.SignInScreen
import com.example.ui.screens.TrainingLabScreen
import com.example.ui.screens.VoiceLanguageScreen
import com.example.ui.screens.settings.AboutYuzinScreen
import com.example.ui.screens.settings.AdvancedStudioScreen
import com.example.ui.screens.settings.AppearanceSettingsScreen
import com.example.ui.screens.settings.NotificationsSettingsScreen
import com.example.ui.screens.settings.SettingsAccountScreen
import com.example.ui.screens.settings.SettingsScreen
import com.example.ui.screens.studio.KnowledgeStudioScreen
import com.example.ui.screens.studio.StudioAgentIntelScreen
import com.example.ui.screens.studio.StudioConversationIntelScreen
import com.example.ui.screens.studio.StudioEvaluationScreen
import com.example.ui.screens.studio.StudioModelAdaptationScreen
import com.example.ui.screens.studio.StudioModelOrchestrationScreen
import com.example.ui.screens.studio.StudioResearchIntelScreen
import com.example.ui.screens.studio.StudioSection
import com.example.ui.screens.studio.StudioTeacherCouncilScreen
import com.example.ui.screens.voice.VoiceModeOverlay
import com.example.ui.theme.YuzinMotion
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.YuzinWindowSize
import com.example.ui.theme.resolveYuzinWindowSize
import com.example.ui.viewmodel.YuzinViewModel
import kotlinx.coroutines.launch

enum class YuzinDestination(val route: String) {
    CHAT("chat"),
    ASSISTANT("assistant"),
    ACTIONS("actions"),
    MEMORIES("memories"),
    PERSONALITY("personality"),
    VOICE("voice"),
    SETTINGS("settings"),
    SETTINGS_ACCOUNT("settings_account"),
    APPEARANCE("appearance"),
    PRIVACY("privacy"),
    NOTIFICATIONS("notifications"),
    ADVANCED_STUDIO("advanced_studio"),
    KNOWLEDGE_STUDIO("knowledge_studio"),
    EVALUATIONS("evaluations"),
    CONVERSATION_INTEL("conversation_intel"),
    AGENT_INTEL("agent_intel"),
    MODEL_ORCHESTRATION("model_orchestration"),
    RESEARCH_INTEL("research_intel"),
    TEACHER_COUNCIL("teacher_council"),
    MODEL_ADAPTATION("model_adaptation"),
    ABOUT("about"),
    DIAGNOSTICS("diagnostics"),
    TRAINING_LAB("training_lab"),
    HISTORY("history"),
    SIGN_IN("sign_in");

    fun isTopLevelCompanionDestination(): Boolean =
        this == CHAT || this == ASSISTANT || this == ACTIONS || this == MEMORIES || this == VOICE || this == PERSONALITY || this == SETTINGS || this == PRIVACY
}

@Composable
fun YuzinNavigationShell(
    viewModel: YuzinViewModel,
    navController: NavHostController = rememberNavController()
) {
    val userProfile by viewModel.userProfile.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val historyUiState by viewModel.historyUiState.collectAsStateWithLifecycle()
    val durableExpandedDrawerVisible by viewModel.isExpandedDrawerVisible.collectAsStateWithLifecycle()
    val isVoiceOverlayVisible by viewModel.isVoiceOverlayVisible.collectAsStateWithLifecycle()

    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: YuzinDestination.CHAT.route
    val currentDestination = YuzinDestination.entries.firstOrNull { it.route == currentRoute } ?: YuzinDestination.CHAT

    // Authoritative presentation state:
    // - drawerState (rememberSaveable via Material3) handles transient modal visibility in COMPACT/MEDIUM only.
    // - durableExpandedDrawerVisible (DataStore) stores ONLY the user's explicit EXPANDED sidebar preference.
    // - expandedSessionOverride carries an active modal-open intent into EXPANDED without mutating DataStore.
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var expandedSessionOverride by rememberSaveable { mutableStateOf<Boolean?>(null) }
    var previousWindowSize by rememberSaveable { mutableStateOf<YuzinWindowSize?>(null) }
    val scope = rememberCoroutineScope()

    val navigateTo: (YuzinDestination) -> Unit = { target ->
        val activeRoute = navController.currentBackStackEntry?.destination?.route
        if (target == YuzinDestination.CHAT) {
            navController.navigate(YuzinDestination.CHAT.route) {
                popUpTo(YuzinDestination.CHAT.route) { inclusive = false }
                launchSingleTop = true
            }
        } else if (activeRoute != target.route) {
            navController.navigate(target.route) {
                launchSingleTop = true
            }
        }
    }

    val navigateBack: () -> Unit = {
        if (!navController.popBackStack()) {
            navigateTo(YuzinDestination.CHAT)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.navigateToChatEvents.collect {
            if (drawerState.isOpen) drawerState.close()
            navigateTo(YuzinDestination.CHAT)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.navigateToActionsEvents.collect {
            if (drawerState.isOpen) drawerState.close()
            navigateTo(YuzinDestination.ACTIONS)
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val windowSize = resolveYuzinWindowSize(maxWidth)
        val effectiveExpandedDrawerVisible = expandedSessionOverride ?: durableExpandedDrawerVisible
        val allowGestures = !isVoiceOverlayVisible &&
            windowSize != YuzinWindowSize.EXPANDED &&
            (currentDestination.isTopLevelCompanionDestination() || drawerState.isOpen)

        LaunchedEffect(windowSize) {
            val prev = previousWindowSize
            if (prev != null && prev != windowSize) {
                when {
                    prev != YuzinWindowSize.EXPANDED && windowSize == YuzinWindowSize.EXPANDED -> {
                        if (drawerState.isOpen) {
                            expandedSessionOverride = true
                            drawerState.snapTo(DrawerValue.Closed)
                        } else {
                            expandedSessionOverride = null
                        }
                    }

                    prev == YuzinWindowSize.EXPANDED && windowSize != YuzinWindowSize.EXPANDED -> {
                        // Do not pop a blocking modal drawer unexpectedly when shrinking from a desktop sidebar.
                        expandedSessionOverride = null
                    }
                }
            }
            previousWindowSize = windowSize
        }

        BackHandler(enabled = windowSize != YuzinWindowSize.EXPANDED && drawerState.isOpen) {
            scope.launch { drawerState.close() }
        }

        val onOpenHistoryAction: () -> Unit = {
            if (windowSize == YuzinWindowSize.EXPANDED) {
                val targetVisible = !effectiveExpandedDrawerVisible
                expandedSessionOverride = null
                viewModel.setExpandedDrawerVisible(targetVisible)
            } else {
                scope.launch { drawerState.open() }
            }
        }
        val latestOnOpenHistoryAction by rememberUpdatedState(onOpenHistoryAction)
        val latestNavigateTo by rememberUpdatedState(navigateTo)
        val latestNavigateBack by rememberUpdatedState(navigateBack)

        val sharedNavHost = remember(viewModel, navController) {
            movableContentOf {
                YuzinNavHost(
                    viewModel = viewModel,
                    navController = navController,
                    onOpenHistoryFromChat = { latestOnOpenHistoryAction() },
                    onNavigateTo = { destination -> latestNavigateTo(destination) },
                    onNavigateBack = { latestNavigateBack() }
                )
            }
        }

        val drawerContent: @Composable (onClose: (() -> Unit)?, onDismissOnNav: (() -> Unit)?) -> Unit = { onClose, onDismissOnNav ->
            YuzinNavigationDrawerContent(
                historyUiState = historyUiState,
                currentDestination = currentDestination,
                userProfile = userProfile,
                authState = authState,
                onNewChat = {
                    viewModel.startNewChat()
                    viewModel.clearHistorySearch()
                    navigateTo(YuzinDestination.CHAT)
                    onDismissOnNav?.invoke()
                },
                onSearchQueryChange = { viewModel.updateHistorySearch(it) },
                onClearSearch = { viewModel.clearHistorySearch() },
                onSelectSession = { sessionId ->
                    viewModel.selectSession(sessionId)
                    navigateTo(YuzinDestination.CHAT)
                },
                onTogglePin = { sessionId -> viewModel.togglePinSession(sessionId) },
                onRenameSession = { sessionId, title -> viewModel.renameSession(sessionId, title) },
                onDeleteSession = { sessionId -> viewModel.deleteSession(sessionId) },
                onNavigateToDestination = { destination ->
                    navigateTo(destination)
                    onDismissOnNav?.invoke()
                },
                onOpenProfileOrAccount = {
                    navigateTo(YuzinDestination.SIGN_IN)
                    onDismissOnNav?.invoke()
                },
                onOpenSettings = {
                    navigateTo(YuzinDestination.SETTINGS)
                    onDismissOnNav?.invoke()
                },
                onCloseDrawer = onClose,
                onDismissOnNavigation = onDismissOnNav
            )
        }

        when (windowSize) {
            YuzinWindowSize.COMPACT, YuzinWindowSize.MEDIUM -> {
                val sheetModifier = if (windowSize == YuzinWindowSize.COMPACT) {
                    Modifier
                        .fillMaxWidth(0.84f)
                        .widthIn(max = 320.dp)
                } else {
                    Modifier.width(312.dp)
                }
                ModalNavigationDrawer(
                    drawerState = drawerState,
                    gesturesEnabled = allowGestures,
                    drawerContent = {
                        ModalDrawerSheet(
                            drawerContainerColor = MaterialTheme.colorScheme.surface,
                            windowInsets = WindowInsets(0.dp),
                            modifier = sheetModifier.testTag("modal_navigation_drawer_sheet")
                        ) {
                            val closeModal: () -> Unit = { scope.launch { drawerState.close() } }
                            drawerContent(closeModal, closeModal)
                        }
                    }
                ) {
                    if (windowSize == YuzinWindowSize.MEDIUM) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            YuzinAdaptiveNavigationRail(
                                currentDestination = currentDestination,
                                onOpenDrawer = { scope.launch { drawerState.open() } },
                                onNewChat = {
                                    viewModel.startNewChat()
                                    navigateTo(YuzinDestination.CHAT)
                                },
                                onNavigateTo = navigateTo
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                            ) {
                                sharedNavHost()
                            }
                        }
                    } else {
                        sharedNavHost()
                    }
                }
            }

            YuzinWindowSize.EXPANDED -> {
                if (effectiveExpandedDrawerVisible) {
                    PermanentNavigationDrawer(
                        modifier = Modifier.testTag("permanent_navigation_drawer"),
                        drawerContent = {
                            PermanentDrawerSheet(
                                drawerContainerColor = MaterialTheme.colorScheme.surface,
                                windowInsets = WindowInsets(0.dp),
                                modifier = Modifier
                                    .width(296.dp)
                                    .fillMaxHeight()
                                    .testTag("permanent_navigation_drawer_sheet")
                            ) {
                                drawerContent(
                                    {
                                        expandedSessionOverride = null
                                        viewModel.setExpandedDrawerVisible(false)
                                    },
                                    null
                                )
                            }
                        }
                    ) {
                        sharedNavHost()
                    }
                } else {
                    Row(modifier = Modifier.fillMaxSize()) {
                        YuzinAdaptiveNavigationRail(
                            currentDestination = currentDestination,
                            onOpenDrawer = {
                                expandedSessionOverride = null
                                viewModel.setExpandedDrawerVisible(true)
                            },
                            onNewChat = {
                                viewModel.startNewChat()
                                navigateTo(YuzinDestination.CHAT)
                            },
                            onNavigateTo = navigateTo
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        ) {
                            sharedNavHost()
                        }
                    }
                }
            }
        }

        val reducedMotion = YuzinTheme.motion.reducedMotion
        AnimatedVisibility(
            visible = isVoiceOverlayVisible,
            enter = fadeIn(YuzinMotion.standardTween(reducedMotion)),
            exit = fadeOut(YuzinMotion.standardTween(reducedMotion)),
            modifier = Modifier.fillMaxSize()
        ) {
            VoiceModeOverlay(
                viewModel = viewModel,
                onClose = { viewModel.closeVoiceOverlay() }
            )
        }
    }
}

@Composable
private fun YuzinNavHost(
    viewModel: YuzinViewModel,
    navController: NavHostController,
    onOpenHistoryFromChat: () -> Unit,
    onNavigateTo: (YuzinDestination) -> Unit,
    onNavigateBack: () -> Unit
) {
    val reducedMotion = YuzinTheme.motion.reducedMotion
    val studioSubRoutes = remember {
        setOf(
            YuzinDestination.KNOWLEDGE_STUDIO.route,
            YuzinDestination.TRAINING_LAB.route,
            YuzinDestination.EVALUATIONS.route,
            YuzinDestination.CONVERSATION_INTEL.route,
            YuzinDestination.AGENT_INTEL.route,
            YuzinDestination.MODEL_ORCHESTRATION.route,
            YuzinDestination.RESEARCH_INTEL.route,
            YuzinDestination.TEACHER_COUNCIL.route,
            YuzinDestination.MODEL_ADAPTATION.route,
            YuzinDestination.DIAGNOSTICS.route
        )
    }

    val switchStudioSection: (StudioSection) -> Unit = { section ->
        val target = when (section) {
            StudioSection.OVERVIEW -> YuzinDestination.ADVANCED_STUDIO
            StudioSection.KNOWLEDGE -> YuzinDestination.KNOWLEDGE_STUDIO
            StudioSection.TRAINING -> YuzinDestination.TRAINING_LAB
            StudioSection.EVALUATION -> YuzinDestination.EVALUATIONS
            StudioSection.DIAGNOSTICS -> YuzinDestination.DIAGNOSTICS
        }
        val activeRoute = navController.currentBackStackEntry?.destination?.route
        if (activeRoute != target.route) {
            if (target == YuzinDestination.ADVANCED_STUDIO) {
                val popped = navController.popBackStack(
                    route = YuzinDestination.ADVANCED_STUDIO.route,
                    inclusive = false
                )
                if (!popped) {
                    navController.navigate(YuzinDestination.ADVANCED_STUDIO.route) {
                        if (activeRoute != null && activeRoute in studioSubRoutes) {
                            popUpTo(activeRoute) { inclusive = true }
                        }
                        launchSingleTop = true
                    }
                }
            } else {
                navController.navigate(target.route) {
                    if (activeRoute != null && activeRoute in studioSubRoutes) {
                        popUpTo(activeRoute) { inclusive = true }
                    }
                    launchSingleTop = true
                }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = YuzinDestination.CHAT.route,
        enterTransition = {
            if (reducedMotion) EnterTransition.None
            else fadeIn(YuzinMotion.navigationTween(false))
        },
        exitTransition = {
            if (reducedMotion) ExitTransition.None
            else fadeOut(YuzinMotion.navigationTween(false))
        },
        popEnterTransition = {
            if (reducedMotion) EnterTransition.None
            else fadeIn(YuzinMotion.navigationTween(false))
        },
        popExitTransition = {
            if (reducedMotion) ExitTransition.None
            else fadeOut(YuzinMotion.navigationTween(false))
        },
        modifier = Modifier.fillMaxSize()
    ) {
        composable(YuzinDestination.CHAT.route) {
            ChatScreen(
                viewModel = viewModel,
                onNavigateToMemories = { onNavigateTo(YuzinDestination.MEMORIES) },
                onNavigateToPersonality = { onNavigateTo(YuzinDestination.PERSONALITY) },
                onNavigateToVoice = { onNavigateTo(YuzinDestination.VOICE) },
                onNavigateToHistory = onOpenHistoryFromChat,
                onNavigateToPrivacy = { onNavigateTo(YuzinDestination.PRIVACY) },
                onNavigateToActions = { onNavigateTo(YuzinDestination.ACTIONS) },
                onNavigateToSignIn = { onNavigateTo(YuzinDestination.SIGN_IN) },
                onNavigateToDiagnostics = { onNavigateTo(YuzinDestination.DIAGNOSTICS) },
                onNavigateToSettings = { onNavigateTo(YuzinDestination.SETTINGS) },
                isVoiceOverlayHostedExternally = true
            )
        }
        composable(YuzinDestination.SETTINGS.route) {
            SettingsScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onNavigateToAccount = { onNavigateTo(YuzinDestination.SETTINGS_ACCOUNT) },
                onNavigateToAppearance = { onNavigateTo(YuzinDestination.APPEARANCE) },
                onNavigateToVoice = { onNavigateTo(YuzinDestination.VOICE) },
                onNavigateToPersonality = { onNavigateTo(YuzinDestination.PERSONALITY) },
                onNavigateToMemories = { onNavigateTo(YuzinDestination.MEMORIES) },
                onNavigateToPrivacy = { onNavigateTo(YuzinDestination.PRIVACY) },
                onNavigateToNotifications = { onNavigateTo(YuzinDestination.NOTIFICATIONS) },
                onNavigateToAdvancedStudio = { onNavigateTo(YuzinDestination.ADVANCED_STUDIO) },
                onNavigateToAbout = { onNavigateTo(YuzinDestination.ABOUT) }
            )
        }
        composable(YuzinDestination.SETTINGS_ACCOUNT.route) {
            SettingsAccountScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onNavigateToSignIn = { onNavigateTo(YuzinDestination.SIGN_IN) }
            )
        }
        composable(YuzinDestination.APPEARANCE.route) {
            AppearanceSettingsScreen(
                viewModel = viewModel,
                onBack = onNavigateBack
            )
        }
        composable(YuzinDestination.NOTIFICATIONS.route) {
            NotificationsSettingsScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onNavigateToActions = { onNavigateTo(YuzinDestination.ACTIONS) }
            )
        }
        composable(YuzinDestination.ADVANCED_STUDIO.route) {
            AdvancedStudioScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onNavigateToDiagnostics = { onNavigateTo(YuzinDestination.DIAGNOSTICS) },
                onNavigateToTrainingLab = { onNavigateTo(YuzinDestination.TRAINING_LAB) },
                onNavigateToKnowledgeStudio = { onNavigateTo(YuzinDestination.KNOWLEDGE_STUDIO) },
                onNavigateToEvaluations = { onNavigateTo(YuzinDestination.EVALUATIONS) },
                onNavigateToMemories = { onNavigateTo(YuzinDestination.MEMORIES) },
                onNavigateToConversationIntel = { onNavigateTo(YuzinDestination.CONVERSATION_INTEL) },
                onNavigateToAgentIntel = { onNavigateTo(YuzinDestination.AGENT_INTEL) },
                onNavigateToModelOrchestration = { onNavigateTo(YuzinDestination.MODEL_ORCHESTRATION) },
                onNavigateToResearchIntel = { onNavigateTo(YuzinDestination.RESEARCH_INTEL) },
                onNavigateToTeacherCouncil = { onNavigateTo(YuzinDestination.TEACHER_COUNCIL) },
                onNavigateToModelAdaptation = { onNavigateTo(YuzinDestination.MODEL_ADAPTATION) },
                onSelectStudioSection = switchStudioSection
            )
        }
        composable(YuzinDestination.KNOWLEDGE_STUDIO.route) {
            KnowledgeStudioScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onNavigateToSignIn = { onNavigateTo(YuzinDestination.SIGN_IN) },
                onSelectStudioSection = switchStudioSection
            )
        }
        composable(YuzinDestination.EVALUATIONS.route) {
            StudioEvaluationScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onNavigateToSignIn = { onNavigateTo(YuzinDestination.SIGN_IN) },
                onSelectStudioSection = switchStudioSection
            )
        }
        composable(YuzinDestination.CONVERSATION_INTEL.route) {
            StudioConversationIntelScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onSelectStudioSection = switchStudioSection
            )
        }
        composable(YuzinDestination.AGENT_INTEL.route) {
            StudioAgentIntelScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onSelectStudioSection = switchStudioSection
            )
        }
        composable(YuzinDestination.MODEL_ORCHESTRATION.route) {
            StudioModelOrchestrationScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onSelectStudioSection = switchStudioSection
            )
        }
        composable(YuzinDestination.RESEARCH_INTEL.route) {
            StudioResearchIntelScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onSelectStudioSection = switchStudioSection
            )
        }
        composable(YuzinDestination.TEACHER_COUNCIL.route) {
            StudioTeacherCouncilScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onSelectStudioSection = switchStudioSection
            )
        }
        composable(YuzinDestination.MODEL_ADAPTATION.route) {
            StudioModelAdaptationScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onSelectStudioSection = switchStudioSection
            )
        }
        composable(YuzinDestination.ABOUT.route) {
            AboutYuzinScreen(
                onBack = onNavigateBack,
                onNavigateToPrivacy = { onNavigateTo(YuzinDestination.PRIVACY) },
                onNavigateToAdvancedStudio = { onNavigateTo(YuzinDestination.ADVANCED_STUDIO) }
            )
        }
        composable(YuzinDestination.ASSISTANT.route) {
            com.example.ui.screens.assistant.PersonalAssistantScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onNavigateToActions = { onNavigateTo(YuzinDestination.ACTIONS) }
            )
        }
        composable(YuzinDestination.ACTIONS.route) {
            ActionsScreen(
                viewModel = viewModel,
                onBack = onNavigateBack
            )
        }
        composable(YuzinDestination.MEMORIES.route) {
            MemoriesScreen(
                viewModel = viewModel,
                onBack = onNavigateBack
            )
        }
        composable(YuzinDestination.PERSONALITY.route) {
            PersonalityScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onNavigateToVoice = { onNavigateTo(YuzinDestination.VOICE) }
            )
        }
        composable(YuzinDestination.VOICE.route) {
            VoiceLanguageScreen(
                viewModel = viewModel,
                onBack = onNavigateBack
            )
        }
        composable(YuzinDestination.PRIVACY.route) {
            PrivacyScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onNavigateToSignIn = { onNavigateTo(YuzinDestination.SIGN_IN) },
                onNavigateToAccount = { onNavigateTo(YuzinDestination.SETTINGS_ACCOUNT) },
                onNavigateToMemories = { onNavigateTo(YuzinDestination.MEMORIES) }
            )
        }
        composable(YuzinDestination.DIAGNOSTICS.route) {
            DiagnosticsScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onNavigateToSignIn = { onNavigateTo(YuzinDestination.SIGN_IN) },
                onSelectStudioSection = switchStudioSection
            )
        }
        composable(YuzinDestination.TRAINING_LAB.route) {
            TrainingLabScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onNavigateToSignIn = { onNavigateTo(YuzinDestination.SIGN_IN) },
                onNavigateToKnowledgeStudio = { switchStudioSection(StudioSection.KNOWLEDGE) },
                onSelectStudioSection = switchStudioSection
            )
        }
        composable(YuzinDestination.HISTORY.route) {
            HistoryScreen(
                viewModel = viewModel,
                onBack = onNavigateBack,
                onSessionSelected = { onNavigateTo(YuzinDestination.CHAT) }
            )
        }
        composable(YuzinDestination.SIGN_IN.route) {
            SignInScreen(
                viewModel = viewModel,
                onBack = onNavigateBack
            )
        }
    }
}

@Composable
private fun YuzinAdaptiveNavigationRail(
    currentDestination: YuzinDestination,
    onOpenDrawer: () -> Unit,
    onNewChat: () -> Unit,
    onNavigateTo: (YuzinDestination) -> Unit
) {
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surface,
        header = {
            IconButton(
                onClick = onOpenDrawer,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("rail_drawer_toggle_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Menu,
                    contentDescription = "Open conversation history drawer",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            IconButton(
                onClick = onNewChat,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("rail_new_chat_btn")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AddComment,
                    contentDescription = "New Chat",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        },
        modifier = Modifier
            .fillMaxHeight()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .testTag("adaptive_navigation_rail")
    ) {
        NavigationRailItem(
            selected = currentDestination == YuzinDestination.CHAT,
            onClick = { onNavigateTo(YuzinDestination.CHAT) },
            icon = { Icon(Icons.Rounded.ChatBubble, contentDescription = "Chat") },
            label = { Text("Chat", style = MaterialTheme.typography.labelSmall) },
            colors = navigationRailColors(),
            modifier = Modifier.testTag("nav_chat_tab")
        )
        NavigationRailItem(
            selected = currentDestination == YuzinDestination.ACTIONS,
            onClick = { onNavigateTo(YuzinDestination.ACTIONS) },
            icon = { Icon(Icons.Rounded.Bolt, contentDescription = "Tools") },
            label = { Text("Tools", style = MaterialTheme.typography.labelSmall) },
            colors = navigationRailColors(),
            modifier = Modifier.testTag("nav_tools_tab")
        )
        NavigationRailItem(
            selected = currentDestination == YuzinDestination.MEMORIES,
            onClick = { onNavigateTo(YuzinDestination.MEMORIES) },
            icon = { Icon(Icons.Rounded.Psychology, contentDescription = "Memories") },
            label = { Text("Memories", style = MaterialTheme.typography.labelSmall) },
            colors = navigationRailColors(),
            modifier = Modifier.testTag("nav_memories_tab")
        )
        NavigationRailItem(
            selected = currentDestination == YuzinDestination.VOICE,
            onClick = { onNavigateTo(YuzinDestination.VOICE) },
            icon = { Icon(Icons.Rounded.GraphicEq, contentDescription = "Voice") },
            label = { Text("Voice", style = MaterialTheme.typography.labelSmall) },
            colors = navigationRailColors(),
            modifier = Modifier.testTag("nav_voice_tab")
        )
        Spacer(modifier = Modifier.weight(1f))
        NavigationRailItem(
            selected = currentDestination == YuzinDestination.SETTINGS ||
                currentDestination == YuzinDestination.SETTINGS_ACCOUNT ||
                currentDestination == YuzinDestination.APPEARANCE ||
                currentDestination == YuzinDestination.PRIVACY ||
                currentDestination == YuzinDestination.NOTIFICATIONS ||
                currentDestination == YuzinDestination.ADVANCED_STUDIO ||
                currentDestination == YuzinDestination.KNOWLEDGE_STUDIO ||
                currentDestination == YuzinDestination.TRAINING_LAB ||
                currentDestination == YuzinDestination.EVALUATIONS ||
                currentDestination == YuzinDestination.CONVERSATION_INTEL ||
                currentDestination == YuzinDestination.AGENT_INTEL ||
                currentDestination == YuzinDestination.MODEL_ORCHESTRATION ||
                currentDestination == YuzinDestination.RESEARCH_INTEL ||
                currentDestination == YuzinDestination.TEACHER_COUNCIL ||
                currentDestination == YuzinDestination.MODEL_ADAPTATION ||
                currentDestination == YuzinDestination.DIAGNOSTICS ||
                currentDestination == YuzinDestination.ABOUT,
            onClick = { onNavigateTo(YuzinDestination.SETTINGS) },
            icon = { Icon(Icons.Rounded.Settings, contentDescription = "Settings") },
            label = { Text("Settings", style = MaterialTheme.typography.labelSmall) },
            colors = navigationRailColors(),
            modifier = Modifier.testTag("rail_settings_btn")
        )
    }
}

@Composable
private fun navigationRailColors(): NavigationRailItemColors {
    val scheme = MaterialTheme.colorScheme
    return NavigationRailItemDefaults.colors(
        selectedIconColor = scheme.onPrimaryContainer,
        selectedTextColor = scheme.primary,
        indicatorColor = scheme.primaryContainer,
        unselectedIconColor = scheme.onSurfaceVariant,
        unselectedTextColor = scheme.onSurfaceVariant
    )
}
