package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AccountCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.VerifiedUser
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.example.data.model.AccountDeletionState
import com.example.data.model.AuthState
import com.example.data.model.CloudSyncState
import com.example.data.model.ConflictChoice
import com.example.data.model.ConnectedDeviceInfo
import com.example.data.model.GuestMigrationSummary
import com.example.data.model.MigrationStrategy
import com.example.data.model.SyncConflictEntity
import com.example.data.model.SyncStatusSummary
import com.example.ui.theme.YuzinComponentShapes
import com.example.ui.theme.YuzinTheme
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AccountAndSyncSection(
    authState: AuthState,
    syncSummary: SyncStatusSummary,
    connectedDevices: List<ConnectedDeviceInfo>,
    conflicts: List<SyncConflictEntity>,
    accountStatusMessage: String?,
    isNetworkOnline: Boolean,
    onSignInWithGoogle: () -> Unit,
    onSyncNow: () -> Unit,
    onReviewGuestMigration: () -> Unit,
    onReviewConflicts: () -> Unit,
    onRemoveDevice: (String) -> Unit,
    onExportAccountJson: () -> Unit,
    onRequestSignOut: () -> Unit,
    onRequestDeleteAccount: () -> Unit,
    onDismissStatusMessage: () -> Unit,
    onOpenSignInScreen: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    val semantic = YuzinTheme.colors
    val timeFormatter = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm)
    ) {
        Text(
            text = "Account & Cloud Sync",
            color = scheme.primary,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold
        )

        if (!accountStatusMessage.isNullOrBlank()) {
            Surface(
                shape = YuzinComponentShapes.Chip,
                color = scheme.primary.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, scheme.primary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("account_status_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.Info,
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = accountStatusMessage,
                        color = scheme.onSurface,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismissStatusMessage,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss account notice",
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Surface(
            shape = YuzinComponentShapes.Card,
            color = scheme.surface,
            border = BorderStroke(1.dp, scheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(YuzinTheme.spacing.sm)
            ) {
                when (authState) {
                    is AuthState.Guest,
                    is AuthState.Error,
                    is AuthState.SigningIn -> {
                        val isSigningIn = authState is AuthState.SigningIn
                        val authError = (authState as? AuthState.Error)?.message

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(scheme.surfaceContainerLow),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PersonOutline,
                                    contentDescription = "Guest account",
                                    tint = scheme.primary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Guest Mode (Local-Only)",
                                    color = scheme.onSurface,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "All chats, memories, notes, tasks & reminders stay private on this device.",
                                    color = scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }

                        if (!authError.isNullOrBlank()) {
                            Text(
                                text = authError,
                                color = semantic.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.testTag("auth_error_text")
                            )
                        }

                        Button(
                            onClick = onSignInWithGoogle,
                            enabled = !isSigningIn,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("account_google_signin_btn"),
                            shape = YuzinComponentShapes.Chip,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = scheme.primary,
                                contentColor = scheme.onPrimary
                            )
                        ) {
                            if (isSigningIn) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = scheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Signing in with Google…",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            } else {
                                Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Sign in with Google",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        if (onOpenSignInScreen != null) {
                            OutlinedButton(
                                onClick = onOpenSignInScreen,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("open_dedicated_signin_btn"),
                                shape = YuzinComponentShapes.Chip
                            ) {
                                Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Open Dedicated Sign-In Page",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Text(
                            text = "Optional: sign in to back up and sync across your Android devices. Guest data can be safely merged when you sign in.",
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }

                    is AuthState.SignedIn -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(CircleShape)
                                    .background(scheme.primary.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VerifiedUser,
                                    contentDescription = "Signed in account",
                                    tint = scheme.primary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = authState.displayName.ifBlank { "Yuzin User" },
                                    color = scheme.onSurface,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (authState.email.isNotBlank()) {
                                    Text(
                                        text = authState.email,
                                        color = scheme.onSurfaceVariant,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            SyncBadgeChip(syncSummary = syncSummary, isNetworkOnline = isNetworkOnline)
                        }

                        // Sync metadata details
                        Surface(
                            shape = YuzinComponentShapes.Chip,
                            color = scheme.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val lastSyncedText = if (syncSummary.lastSyncedAtMillis > 0L) {
                                    "Last synced: ${timeFormatter.format(Date(syncSummary.lastSyncedAtMillis))}"
                                } else {
                                    "Not synced yet"
                                }
                                Text(
                                    text = lastSyncedText,
                                    color = scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Text(
                                    text = "Pending local changes: ${syncSummary.pendingChangesCount}",
                                    color = if (syncSummary.pendingChangesCount > 0) semantic.warning else scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = if (syncSummary.pendingChangesCount > 0) FontWeight.SemiBold else FontWeight.Normal
                                )
                                if (!syncSummary.lastErrorMessage.isNullOrBlank()) {
                                    Text(
                                        text = syncSummary.lastErrorMessage,
                                        color = if (syncSummary.state == CloudSyncState.OFFLINE) semantic.warning else semantic.error,
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }

                        // Action row: Sync Now + Check Guest Migration
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onSyncNow,
                                enabled = syncSummary.state != CloudSyncState.SYNCING,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("sync_now_btn"),
                                shape = YuzinComponentShapes.Chip,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = scheme.primary,
                                    contentColor = scheme.onPrimary
                                )
                            ) {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (syncSummary.state == CloudSyncState.SYNCING) "Syncing…" else "Sync Now",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            OutlinedButton(
                                onClick = onReviewGuestMigration,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("review_guest_migration_btn"),
                                shape = YuzinComponentShapes.Chip
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MergeType, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Guest Data",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Conflicts Alert Card
                        if (conflicts.isNotEmpty()) {
                            Surface(
                                shape = YuzinComponentShapes.Chip,
                                color = semantic.warningContainer,
                                border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("sync_conflicts_card")
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.WarningAmber,
                                        contentDescription = "Sync conflicts",
                                        tint = semantic.warning,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${conflicts.size} Sync Conflict(s) Need Review",
                                            color = scheme.onSurface,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Choose whether to keep this device's edit or the cloud version.",
                                            color = scheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                    TextButton(
                                        onClick = onReviewConflicts,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("review_conflicts_btn")
                                    ) {
                                        Text(
                                            text = "Resolve",
                                            color = scheme.primary,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        // Connected Devices List
                        if (connectedDevices.isNotEmpty()) {
                            HorizontalDivider(color = scheme.outlineVariant)
                            Text(
                                text = "Connected Devices (${connectedDevices.size})",
                                color = scheme.onSurface,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            connectedDevices.forEach { dev ->
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PhoneAndroid,
                                        contentDescription = null,
                                        tint = if (dev.isCurrentDevice) scheme.primary else scheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (dev.isCurrentDevice) "${dev.deviceName} (This device)" else dev.deviceName,
                                            color = scheme.onSurface,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = if (dev.isCurrentDevice) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val seen = if (dev.lastSeenAt > 0L) timeFormatter.format(Date(dev.lastSeenAt)) else "Active"
                                        Text(
                                            text = "Last seen: $seen",
                                            color = scheme.onSurfaceVariant,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                    if (!dev.isCurrentDevice) {
                                        IconButton(
                                            onClick = { onRemoveDevice(dev.deviceId) },
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .testTag("remove_device_${dev.deviceId}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.DeleteOutline,
                                                contentDescription = "Remove ${dev.deviceName}",
                                                tint = scheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = scheme.outlineVariant)

                        // Account Data Export & Sign Out / Delete Account
                        OutlinedButton(
                            onClick = onExportAccountJson,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("export_account_json_btn"),
                            shape = YuzinComponentShapes.Chip
                        ) {
                            Icon(Icons.Default.DataObject, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Export Full Account Archive (JSON)",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onRequestSignOut,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("sign_out_btn"),
                                shape = YuzinComponentShapes.Chip
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Sign Out",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            OutlinedButton(
                                onClick = onRequestDeleteAccount,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("delete_account_btn"),
                                shape = YuzinComponentShapes.Chip,
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = semantic.error),
                                border = BorderStroke(1.dp, semantic.error.copy(alpha = 0.5f))
                            ) {
                                Icon(Icons.Default.PersonRemove, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Delete Account",
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SyncBadgeChip(
    syncSummary: SyncStatusSummary,
    isNetworkOnline: Boolean
) {
    val semantic = YuzinTheme.colors
    val scheme = MaterialTheme.colorScheme
    val (bgColor, fgColor, label) = when {
        !isNetworkOnline || syncSummary.state == CloudSyncState.OFFLINE ->
            Triple(semantic.warningContainer, semantic.warning, "Offline")
        syncSummary.state == CloudSyncState.SYNCING ->
            Triple(semantic.selectedContainer, scheme.primary, "Syncing…")
        syncSummary.state == CloudSyncState.SYNC_ERROR ->
            Triple(semantic.errorContainer, semantic.error, "Sync Error")
        syncSummary.state == CloudSyncState.SYNCED ->
            Triple(semantic.successContainer, semantic.success, "Synced")
        else ->
            Triple(scheme.surfaceContainerLow, scheme.onSurfaceVariant, "Local")
    }
    Surface(
        shape = YuzinComponentShapes.Pill,
        color = bgColor
    ) {
        Text(
            text = label,
            color = fgColor,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun GuestMigrationDialog(
    summary: GuestMigrationSummary,
    isMigrating: Boolean,
    onSelectStrategy: (MigrationStrategy) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val semantic = YuzinTheme.colors

    AlertDialog(
        onDismissRequest = {
            if (!isMigrating) onSelectStrategy(MigrationStrategy.DECIDE_LATER)
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        shape = YuzinComponentShapes.Dialog,
        containerColor = scheme.surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.MergeType, contentDescription = null, tint = scheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (summary.isRetry) "Resume Guest Migration" else "Merge Guest Data?",
                    color = scheme.onSurface,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "You have local Guest items on this device. Choose how to combine them with ${summary.targetEmail.ifBlank { summary.targetDisplayName }}.",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )

                Surface(
                    shape = YuzinComponentShapes.Chip,
                    color = scheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Guest Items Found (${summary.totalGuestItemsCount})",
                            color = scheme.onSurface,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Chats: ${summary.guestSessionsCount} • Messages: ${summary.guestMessagesCount} • Memories: ${summary.guestMemoriesCount}",
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                        Text(
                            text = "Notes: ${summary.guestNotesCount} • Tasks: ${summary.guestTasksCount} • Reminders: ${summary.guestRemindersCount} • Follow-ups: ${summary.guestFollowUpsCount}",
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelSmall
                        )
                        if (summary.duplicateCount > 0) {
                            Text(
                                text = "${summary.duplicateCount} matching record(s) already in cloud will be deduplicated automatically.",
                                color = scheme.primary,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                if (summary.hasProfileConflict) {
                    Surface(
                        shape = YuzinComponentShapes.Chip,
                        color = semantic.warningContainer,
                        border = BorderStroke(1.dp, semantic.warning.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Profile Difference Detected",
                                color = semantic.warning,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Local Guest: ${summary.localProfileSummary}",
                                color = scheme.onSurface,
                                style = MaterialTheme.typography.labelSmall
                            )
                            Text(
                                text = "Cloud Account: ${summary.cloudProfileSummary}",
                                color = scheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }

                if (!summary.lastError.isNullOrBlank()) {
                    Text(
                        text = summary.lastError,
                        color = semantic.error,
                        style = MaterialTheme.typography.labelSmall
                    )
                }

                if (isMigrating) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = scheme.primary)
                        Text(
                            text = "Migrating & syncing safely…",
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { onSelectStrategy(MigrationStrategy.MERGE_KEEP_CLOUD_PROFILE) },
                        enabled = !isMigrating,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("migrate_keep_cloud_profile_btn"),
                        shape = YuzinComponentShapes.Chip,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.primary,
                            contentColor = scheme.onPrimary
                        )
                    ) {
                        Text(
                            text = if (summary.hasProfileConflict) "Merge Items & Keep Cloud Profile" else "Merge Guest Data into Account",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    if (summary.hasProfileConflict) {
                        OutlinedButton(
                            onClick = { onSelectStrategy(MigrationStrategy.MERGE_USE_LOCAL_PROFILE) },
                            enabled = !isMigrating,
                            shape = YuzinComponentShapes.Chip,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("migrate_use_local_profile_btn")
                        ) {
                            Text(
                                text = "Merge Items & Use Local Profile",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = { onSelectStrategy(MigrationStrategy.KEEP_CLOUD_ONLY_KEEP_LOCAL_GUEST) },
                        enabled = !isMigrating,
                        shape = YuzinComponentShapes.Chip,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("migrate_keep_guest_separate_btn")
                    ) {
                        Text(
                            text = "Keep Separate (Cloud Only Here)",
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = { onSelectStrategy(MigrationStrategy.DECIDE_LATER) },
                enabled = !isMigrating,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("migrate_decide_later_btn")
            ) {
                Text("Decide Later", color = scheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
fun SyncConflictsDialog(
    conflicts: List<SyncConflictEntity>,
    onResolveConflict: (SyncConflictEntity, ConflictChoice) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val timeFmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        shape = YuzinComponentShapes.Dialog,
        containerColor = scheme.surface,
        title = {
            Text(
                text = "Resolve Sync Conflicts (${conflicts.size})",
                color = scheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            if (conflicts.isEmpty()) {
                Text(
                    text = "All conflicts are resolved.",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    conflicts.forEach { conflict ->
                        Surface(
                            shape = YuzinComponentShapes.Chip,
                            color = scheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, scheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = conflict.title,
                                    color = scheme.onSurface,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "This Device (${timeFmt.format(Date(conflict.localUpdatedAt))}): ${conflict.localSummary}",
                                    color = scheme.primary,
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Text(
                                    text = "Cloud (${timeFmt.format(Date(conflict.cloudUpdatedAt))}): ${conflict.cloudSummary}",
                                    color = scheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.labelSmall
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { onResolveConflict(conflict, ConflictChoice.KEEP_LOCAL) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("conflict_keep_local_${conflict.conflictId}"),
                                        shape = YuzinComponentShapes.Chip,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = scheme.primary,
                                            contentColor = scheme.onPrimary
                                        )
                                    ) {
                                        Text(
                                            text = "Keep Local",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    OutlinedButton(
                                        onClick = { onResolveConflict(conflict, ConflictChoice.KEEP_CLOUD) },
                                        shape = YuzinComponentShapes.Chip,
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("conflict_keep_cloud_${conflict.conflictId}")
                                    ) {
                                        Text(
                                            text = "Keep Cloud",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Done", color = scheme.primary, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun SignOutConfirmDialog(
    onConfirmSignOut: (clearCachedAccountCopy: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var clearCache by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        shape = YuzinComponentShapes.Dialog,
        containerColor = scheme.surface,
        title = {
            Text(
                text = "Sign Out?",
                color = scheme.onSurface,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Yuzin will switch back to Guest mode on this device. Your synced cloud data remains safely stored in your Google account.",
                    color = scheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = clearCache,
                        onCheckedChange = { clearCache = it },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sign_out_clear_cache_checkbox")
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Remove offline cached copy of this account from this device",
                        color = scheme.onSurface,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmSignOut(clearCache) },
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("confirm_sign_out_btn"),
                shape = YuzinComponentShapes.Chip,
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.primary,
                    contentColor = scheme.onPrimary
                )
            ) {
                Text("Sign Out", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.minimumInteractiveComponentSize()
            ) {
                Text("Cancel", color = scheme.onSurfaceVariant)
            }
        }
    )
}

@Composable
fun AccountDeletionDialog(
    deletionState: AccountDeletionState,
    userEmail: String,
    onConfirmDelete: () -> Unit,
    onReauthenticateAndRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val semantic = YuzinTheme.colors
    var confirmChecked by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = {
            if (deletionState !is AccountDeletionState.InProgress) onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        shape = YuzinComponentShapes.Dialog,
        containerColor = scheme.surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.DeleteForever, contentDescription = null, tint = semantic.error)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Delete Account & Cloud Data?",
                    color = semantic.error,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (deletionState) {
                    is AccountDeletionState.InProgress -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = semantic.error)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = deletionState.stage,
                                color = scheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                    is AccountDeletionState.RequiresRecentLogin -> {
                        Text(
                            text = "For your security, Firebase requires a fresh Google verification before deleting your account ($userEmail).",
                            color = scheme.onSurface,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    is AccountDeletionState.PartialFailure -> {
                        Text(
                            text = "Some cloud items (${deletionState.remainingCloudCollections.joinToString()}) could not be deleted: ${deletionState.errorMessage}",
                            color = semantic.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    is AccountDeletionState.Failed -> {
                        Text(
                            text = deletionState.errorMessage,
                            color = semantic.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    is AccountDeletionState.Completed -> {
                        Text(
                            text = "Your account and all synced cloud records have been permanently removed.",
                            color = semantic.success,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    is AccountDeletionState.Idle -> {
                        Text(
                            text = "This permanently deletes your cloud profile, synced conversations, memories, notes, tasks, reminders, and follow-ups for ${userEmail.ifBlank { "this account" }}. Local Guest data (if separate) is not affected.",
                            color = scheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = confirmChecked,
                                onCheckedChange = { confirmChecked = it },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("delete_account_confirm_checkbox")
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "I understand this action cannot be undone",
                                color = scheme.onSurface,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (deletionState) {
                is AccountDeletionState.Idle,
                is AccountDeletionState.Failed -> {
                    Button(
                        onClick = onConfirmDelete,
                        enabled = deletionState is AccountDeletionState.Failed || confirmChecked,
                        shape = YuzinComponentShapes.Chip,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.error,
                            contentColor = scheme.onError
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("confirm_delete_account_btn")
                    ) {
                        Text(if (deletionState is AccountDeletionState.Failed) "Retry Delete" else "Delete Permanently")
                    }
                }
                is AccountDeletionState.RequiresRecentLogin -> {
                    Button(
                        onClick = onReauthenticateAndRetry,
                        shape = YuzinComponentShapes.Chip,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.error,
                            contentColor = scheme.onError
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("reauth_delete_account_btn")
                    ) {
                        Text("Verify Google & Delete")
                    }
                }
                is AccountDeletionState.PartialFailure -> {
                    Button(
                        onClick = onConfirmDelete,
                        shape = YuzinComponentShapes.Chip,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.error,
                            contentColor = scheme.onError
                        ),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("retry_partial_delete_btn")
                    ) {
                        Text("Retry Cloud Cleanup")
                    }
                }
                is AccountDeletionState.Completed -> {
                    Button(
                        onClick = onDismiss,
                        shape = YuzinComponentShapes.Chip,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Text("Done")
                    }
                }
                is AccountDeletionState.InProgress -> {}
            }
        },
        dismissButton = {
            if (deletionState !is AccountDeletionState.InProgress && deletionState !is AccountDeletionState.Completed) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text("Cancel", color = scheme.onSurfaceVariant)
                }
            }
        }
    )
}
