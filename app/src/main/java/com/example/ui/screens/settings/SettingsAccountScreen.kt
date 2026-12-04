package com.example.ui.screens.settings

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AccountDeletionState
import com.example.data.model.AuthState
import com.example.ui.components.YuzinBannerSeverity
import com.example.ui.components.YuzinStatusBanner
import com.example.ui.screens.AccountAndSyncSection
import com.example.ui.screens.AccountDeletionDialog
import com.example.ui.screens.SignOutConfirmDialog
import com.example.ui.screens.SyncConflictsDialog
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.resolveYuzinWindowSize
import com.example.ui.viewmodel.YuzinViewModel
import kotlinx.coroutines.launch

private tailrec fun Context.findActivityForSettingsAuth(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivityForSettingsAuth()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsAccountScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onNavigateToSignIn: () -> Unit
) {
    val context = LocalContext.current
    val activityContext = remember(context) { context.findActivityForSettingsAuth() ?: context }
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val syncSummary by viewModel.syncSummary.collectAsStateWithLifecycle()
    val connectedDevices by viewModel.connectedDevices.collectAsStateWithLifecycle()
    val conflicts by viewModel.syncConflicts.collectAsStateWithLifecycle()
    val isNetworkOnline by viewModel.isNetworkOnline.collectAsStateWithLifecycle()
    val accountStatusMessage by viewModel.accountStatusMessage.collectAsStateWithLifecycle()
    val accountDeletionState by viewModel.accountDeletionState.collectAsStateWithLifecycle()

    var showConflictsDialog by remember { mutableStateOf(false) }
    var showSignOutConfirm by remember { mutableStateOf(false) }
    var showDeleteAccountDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Text(
                        text = "Your Account",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("settings_account_screen_title")
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("settings_account_back_btn")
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

            Column(
                modifier = Modifier
                    .widthIn(max = 640.dp)
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.md)
            ) {
                YuzinStatusBanner(
                    title = if (authState is AuthState.SignedIn) {
                        "Signed-In Cloud Sync + Offline Cache"
                    } else {
                        "Guest Mode (On This Device)"
                    },
                    message = if (authState is AuthState.SignedIn) {
                        "Your conversations, memories, and preferences sync strictly under your signed-in Firebase account while keeping an offline Room copy."
                    } else {
                        "In Guest mode, everything stays locally in Room on this device. Sign in anytime to back up and sync."
                    },
                    severity = YuzinBannerSeverity.INFO
                )

                AccountAndSyncSection(
                    authState = authState,
                    syncSummary = syncSummary,
                    connectedDevices = connectedDevices,
                    conflicts = conflicts,
                    accountStatusMessage = accountStatusMessage,
                    isNetworkOnline = isNetworkOnline,
                    onSignInWithGoogle = { viewModel.signInWithGoogle(activityContext) },
                    onSyncNow = { viewModel.syncCloudNow() },
                    onReviewGuestMigration = { viewModel.triggerManualGuestMigrationReview() },
                    onReviewConflicts = { showConflictsDialog = true },
                    onRemoveDevice = { deviceId -> viewModel.removeConnectedDevice(deviceId) },
                    onExportAccountJson = {
                        scope.launch {
                            val json = viewModel.exportAccountDataJson()
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("Yuzin Account Archive", json))
                            Toast.makeText(context, "Exported account archive JSON to clipboard", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onRequestSignOut = { showSignOutConfirm = true },
                    onRequestDeleteAccount = {
                        viewModel.resetAccountDeletionState()
                        showDeleteAccountDialog = true
                    },
                    onDismissStatusMessage = { viewModel.clearAccountStatusMessage() },
                    onOpenSignInScreen = onNavigateToSignIn
                )

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
            }
        }
    }

    if (showConflictsDialog) {
        SyncConflictsDialog(
            conflicts = conflicts,
            onResolveConflict = { conflict, choice ->
                viewModel.resolveSyncConflict(conflict, choice)
            },
            onDismiss = { showConflictsDialog = false }
        )
    }

    if (showSignOutConfirm) {
        SignOutConfirmDialog(
            onConfirmSignOut = { clearCache ->
                showSignOutConfirm = false
                viewModel.signOut(clearCachedAccountCopy = clearCache)
            },
            onDismiss = { showSignOutConfirm = false }
        )
    }

    if (showDeleteAccountDialog) {
        val signedInEmail = (authState as? AuthState.SignedIn)?.email.orEmpty()
        AccountDeletionDialog(
            deletionState = accountDeletionState,
            userEmail = signedInEmail,
            onConfirmDelete = { viewModel.deleteAccountAndData(activityContext) },
            onReauthenticateAndRetry = { viewModel.deleteAccountAndData(activityContext) },
            onDismiss = {
                showDeleteAccountDialog = false
                if (accountDeletionState is AccountDeletionState.Completed) {
                    viewModel.resetAccountDeletionState()
                }
            }
        )
    }
}
