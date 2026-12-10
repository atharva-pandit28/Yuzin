package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EventBusy
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AuthState
import com.example.ui.components.YuzinBannerSeverity
import com.example.ui.components.YuzinBoundedDialog
import com.example.ui.components.YuzinDestructiveButton
import com.example.ui.components.YuzinOutlinedButton
import com.example.ui.components.YuzinSectionHeader
import com.example.ui.components.YuzinStatusBanner
import com.example.ui.components.YuzinSurfaceCard
import com.example.ui.components.YuzinTonalButton
import com.example.ui.theme.YuzinTheme
import com.example.ui.theme.resolveYuzinWindowSize
import com.example.ui.viewmodel.YuzinViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyScreen(
    viewModel: YuzinViewModel,
    onBack: () -> Unit,
    onNavigateToSignIn: () -> Unit = {},
    onNavigateToAccount: () -> Unit = onNavigateToSignIn,
    onNavigateToMemories: () -> Unit = {}
) {
    val context = LocalContext.current
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val followUps by viewModel.allFollowUps.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val scrollState = rememberScrollState()

    var showPurgeConfirm by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                title = {
                    Text(
                        text = "Privacy & Data",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.testTag("privacy_screen_title")
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("privacy_back_btn")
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
                    .widthIn(max = 680.dp)
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .padding(horizontal = horizontalPad, vertical = YuzinTheme.spacing.md),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.md)
            ) {
                YuzinStatusBanner(
                    title = if (authState is AuthState.SignedIn) {
                        "Signed-In Cloud Sync + Local Device Storage"
                    } else {
                        "100% Local-First Guest Mode"
                    },
                    message = if (authState is AuthState.SignedIn) {
                        "Data is cached locally in Room for offline use and synced strictly under your authenticated Firebase user ID with owner-only security rules."
                    } else {
                        "In Guest mode, conversations, memories, notes, tasks, and reminders remain solely on this device in local Room SQLite storage."
                    },
                    severity = YuzinBannerSeverity.INFO,
                    modifier = Modifier.testTag("privacy_storage_banner")
                )

                YuzinSectionHeader(
                    title = "What Each Control Affects",
                    subtitle = "Clear boundaries between device permissions, local records, and your cloud account."
                )

                YuzinSurfaceCard(modifier = Modifier.testTag("privacy_scope_card")) {
                    PrivacyScopeRow(
                        title = "Android Microphone Permission",
                        body = "Revoking microphone access in Android Settings stops voice capture immediately without deleting any chats or memories."
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PrivacyScopeRow(
                        title = "Saved Memories vs Conversation History",
                        body = "Deleting a saved memory removes that learned fact only. Deleting chats from the History drawer removes conversation threads for the active profile."
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PrivacyScopeRow(
                        title = "Memory Consent & Sensitive Data Protection",
                        body = "Inferred observations require your approval before saving, credentials and sensitive personal disclosures are filtered out, and memories are never used to train models."
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    PrivacyScopeRow(
                        title = "Sign Out vs Account Deletion",
                        body = "Signing out disconnects this device from cloud sync and returns to Guest mode. Permanent cloud account & remote data deletion is available in Your Account."
                    )

                    Spacer(modifier = Modifier.height(YuzinTheme.spacing.xxs))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.xs)
                    ) {
                        YuzinOutlinedButton(
                            onClick = onNavigateToMemories,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("privacy_open_memories_btn")
                        ) {
                            Icon(Icons.Rounded.Psychology, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Memories")
                        }
                        YuzinOutlinedButton(
                            onClick = onNavigateToAccount,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("privacy_open_account_btn")
                        ) {
                            Icon(Icons.Rounded.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Your Account")
                        }
                    }
                }

                YuzinSectionHeader(
                    title = "Permissions & Exports",
                    subtitle = "Inspect Android permissions or take a copy of your saved memories."
                )

                YuzinSurfaceCard {
                    YuzinTonalButton(
                        onClick = {
                            runCatching {
                                val intent = Intent(
                                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                    Uri.fromParts("package", context.packageName, null)
                                ).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            }.onFailure {
                                Toast.makeText(context, "Open Android Settings > Apps > Yuzin to adjust permissions", Toast.LENGTH_SHORT).show()
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("privacy_open_app_settings_btn")
                    ) {
                        Icon(Icons.Rounded.MicOff, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Manage Android Microphone & App Permissions")
                    }

                    YuzinOutlinedButton(
                        onClick = {
                            val formatted = memories.joinToString("\n\n") {
                                "[${it.category}] (${it.confidence})\n${it.content}\nSource: ${it.sourceContext}"
                            }
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("Yuzin Memories Export", formatted))
                            Toast.makeText(context, "Exported ${memories.size} memories to clipboard", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("export_data_btn")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Export Saved Memories (${memories.size})")
                    }

                    YuzinOutlinedButton(
                        onClick = {
                            viewModel.clearAllFollowUps()
                            Toast.makeText(context, "Cleared proactive follow-ups", Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("clear_followups_btn")
                    ) {
                        Icon(Icons.Rounded.EventBusy, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Clear Proactive Follow-ups (${followUps.size})")
                    }
                }

                YuzinSectionHeader(
                    title = "Local Data Removal",
                    subtitle = "Deletes device-local data for the active profile only."
                )

                YuzinSurfaceCard(
                    borderColor = MaterialTheme.colorScheme.error.copy(alpha = 0.4f)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Security,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "Clears local conversation history, learned memories, notes, tasks, and reminders on this device for the current profile. If you are signed in and want to erase your cloud copy and Firebase account too, use Delete Account inside Your Account.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(modifier = Modifier.height(YuzinTheme.spacing.xxs))

                    YuzinDestructiveButton(
                        onClick = { showPurgeConfirm = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("purge_data_btn")
                    ) {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Erase Local Data & Memories", fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(modifier = Modifier.height(YuzinTheme.spacing.md))
            }
        }
    }

    if (showPurgeConfirm) {
        YuzinBoundedDialog(
            onDismissRequest = { showPurgeConfirm = false },
            title = "Erase Local Data?",
            subtitle = "This action cannot be undone on this device.",
            confirmButton = {
                YuzinDestructiveButton(
                    onClick = {
                        viewModel.clearAllData()
                        showPurgeConfirm = false
                        Toast.makeText(context, "Local data cleared", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.testTag("confirm_purge_data_btn")
                ) {
                    Text("Erase Local Data")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showPurgeConfirm = false },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancel")
                }
            }
        ) {
            Text(
                text = "This permanently clears local chat history, saved memories, notes, tasks, and scheduled reminders for the active profile on this device. Cloud-synced data (if signed in) is unaffected unless you delete your account.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PrivacyScopeRow(
    title: String,
    body: String
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
