package com.example

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.rememberNavController
import com.example.ui.navigation.YuzinNavigationShell
import com.example.ui.screens.GuestMigrationDialog
import com.example.ui.screens.OnboardingScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.YuzinViewModel
import com.example.util.configureAppCheck
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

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
            val themeMode by remember(viewModel) {
                viewModel.userProfile.map { it.themeMode }.distinctUntilChanged()
            }.collectAsStateWithLifecycle(initialValue = "SYSTEM")
            MyApplicationTheme(themeMode = themeMode) {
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

    private fun handleLaunchIntent(intent: Intent?) {
        val startListening = intent?.getBooleanExtra(
            com.example.domain.wake.WakePhraseService.EXTRA_START_LISTENING,
            false
        ) ?: false
        val trailing = intent?.getStringExtra(
            com.example.domain.wake.WakePhraseService.EXTRA_TRAILING_COMMAND
        ).orEmpty()
        viewModel.handleQuickActivationIntent(
            action = intent?.action,
            startListeningExtra = startListening,
            trailingCommand = trailing
        )
        val dueReminderId = intent?.getLongExtra(
            com.example.domain.proactive.ProactiveManager.EXTRA_DUE_REMINDER_ID,
            -1L
        ) ?: -1L
        if (dueReminderId > 0L) {
            viewModel.onReminderNotificationOpened(dueReminderId)
        }
        if (intent?.action == com.example.domain.proactive.ProactiveManager.ACTION_OPEN_FOLLOWUP_CHAT) {
            val followUpId = intent.getLongExtra(
                com.example.domain.proactive.ProactiveManager.EXTRA_FOLLOWUP_ID,
                -1L
            )
            val sourceSession = intent.getStringExtra(
                com.example.domain.proactive.ProactiveManager.EXTRA_SOURCE_SESSION_ID
            ).orEmpty()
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

@Composable
fun YuzinApp(viewModel: YuzinViewModel) {
    val userProfile by viewModel.userProfile.collectAsState()
    val bypassOnboarding by viewModel.bypassOnboardingForVoiceEntry.collectAsState()
    val pendingGuestMigration by viewModel.pendingGuestMigration.collectAsState()
    val isMigrationInProgress by viewModel.isMigrationInProgress.collectAsState()
    val context = LocalContext.current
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
            onFinished = {}
        )
    } else {
        val navController = rememberNavController()
        YuzinNavigationShell(
            viewModel = viewModel,
            navController = navController
        )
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
