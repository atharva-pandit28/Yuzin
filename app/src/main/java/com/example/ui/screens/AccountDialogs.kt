package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.MergeType
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.model.*
import com.example.ui.theme.LocalYuzinColors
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
    val colors = LocalYuzinColors.current
    val timeFormatter = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Account & Cloud Sync",
            color = colors.primary,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold
        )

        if (!accountStatusMessage.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = colors.primary.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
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
                        tint = colors.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = accountStatusMessage,
                        color = colors.textPrimary,
                        fontSize = 12.sp,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismissStatusMessage,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss account notice",
                            tint = colors.textMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(14.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outline),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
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
                                    .background(colors.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PersonOutline,
                                    contentDescription = "Guest account",
                                    tint = colors.primary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Guest Mode (Local-Only)",
                                    color = colors.textPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "All chats, memories, notes, tasks & reminders stay private on this device.",
                                    color = colors.textSecondary,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp
                                )
                            }
                        }

                        if (!authError.isNullOrBlank()) {
                            Text(
                                text = authError,
                                color = YuzinTheme.colors.error,
                                fontSize = 12.sp,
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
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            if (isSigningIn) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Signing in with Google…", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            } else {
                                Icon(Icons.Default.AccountCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Sign in with Google", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }

                        if (onOpenSignInScreen != null) {
                            OutlinedButton(
                                onClick = onOpenSignInScreen,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("open_dedicated_signin_btn"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Open Dedicated Sign-In Page", fontSize = 12.sp)
                            }
                        }

                        Text(
                            text = "Optional: sign in to back up and sync across your Android devices. Guest data can be safely merged when you sign in.",
                            color = colors.textMuted,
                            fontSize = 11.sp,
                            lineHeight = 15.sp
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
                                    .background(colors.primary.copy(alpha = 0.16f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VerifiedUser,
                                    contentDescription = "Signed in account",
                                    tint = colors.primary
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = authState.displayName.ifBlank { "Yuzin User" },
                                    color = colors.textPrimary,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (authState.email.isNotBlank()) {
                                    Text(
                                        text = authState.email,
                                        color = colors.textSecondary,
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            SyncBadgeChip(syncSummary = syncSummary, isNetworkOnline = isNetworkOnline)
                        }

                        // Sync metadata details
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = colors.surfaceVariant,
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
                                    color = colors.textSecondary,
                                    fontSize = 11.sp
                                )
                                Text(
                                    text = "Pending local changes: ${syncSummary.pendingChangesCount}",
                                    color = if (syncSummary.pendingChangesCount > 0) YuzinTheme.colors.warning else colors.textSecondary,
                                    fontSize = 11.sp,
                                    fontWeight = if (syncSummary.pendingChangesCount > 0) FontWeight.SemiBold else FontWeight.Normal
                                )
                                if (!syncSummary.lastErrorMessage.isNullOrBlank()) {
                                    Text(
                                        text = syncSummary.lastErrorMessage,
                                        color = if (syncSummary.state == CloudSyncState.OFFLINE) YuzinTheme.colors.warning else YuzinTheme.colors.error,
                                        fontSize = 11.sp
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
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                )
                            ) {
                                Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (syncSummary.state == CloudSyncState.SYNCING) "Syncing…" else "Sync Now",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }

                            OutlinedButton(
                                onClick = onReviewGuestMigration,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("review_guest_migration_btn"),
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.MergeType, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Guest Data", fontSize = 12.sp)
                            }
                        }

                        // Conflicts Alert Card
                        if (conflicts.isNotEmpty()) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = YuzinTheme.colors.warningContainer,
                                border = BorderStroke(1.dp, YuzinTheme.colors.warning.copy(alpha = 0.6f)),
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
                                        tint = YuzinTheme.colors.warning,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${conflicts.size} Sync Conflict(s) Need Review",
                                            color = colors.textPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                        Text(
                                            text = "Choose whether to keep this device's edit or the cloud version.",
                                            color = colors.textSecondary,
                                            fontSize = 11.sp
                                        )
                                    }
                                    TextButton(
                                        onClick = onReviewConflicts,
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("review_conflicts_btn")
                                    ) {
                                        Text("Resolve", color = colors.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        // Connected Devices List
                        if (connectedDevices.isNotEmpty()) {
                            HorizontalDivider(color = colors.outline.copy(alpha = 0.5f))
                            Text(
                                text = "Connected Devices (${connectedDevices.size})",
                                color = colors.textPrimary,
                                fontSize = 12.sp,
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
                                        tint = if (dev.isCurrentDevice) colors.primary else colors.textMuted,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (dev.isCurrentDevice) "${dev.deviceName} (This device)" else dev.deviceName,
                                            color = colors.textPrimary,
                                            fontSize = 12.sp,
                                            fontWeight = if (dev.isCurrentDevice) FontWeight.SemiBold else FontWeight.Normal,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val seen = if (dev.lastSeenAt > 0L) timeFormatter.format(Date(dev.lastSeenAt)) else "Active"
                                        Text(
                                            text = "Last seen: $seen",
                                            color = colors.textMuted,
                                            fontSize = 10.sp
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
                                                tint = colors.textMuted,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = colors.outline.copy(alpha = 0.5f))

                        // Account Data Export & Sign Out / Delete Account
                        OutlinedButton(
                            onClick = onExportAccountJson,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("export_account_json_btn"),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(Icons.Default.DataObject, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Export Full Account Archive (JSON)", fontSize = 12.sp)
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
                                shape = RoundedCornerShape(10.dp)
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Sign Out", fontSize = 12.sp)
                            }

                            OutlinedButton(
                                onClick = onRequestDeleteAccount,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("delete_account_btn"),
                                shape = RoundedCornerShape(10.dp),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = YuzinTheme.colors.error),
                                border = BorderStroke(1.dp, YuzinTheme.colors.error.copy(alpha = 0.5f))
                            ) {
                                Icon(Icons.Default.PersonRemove, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Delete Account", fontSize = 12.sp)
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
    val (bgColor, fgColor, label) = when {
        !isNetworkOnline || syncSummary.state == CloudSyncState.OFFLINE ->
            Triple(semantic.warningContainer, semantic.warning, "Offline")
        syncSummary.state == CloudSyncState.SYNCING ->
            Triple(semantic.selectedContainer, semantic.primary, "Syncing…")
        syncSummary.state == CloudSyncState.SYNC_ERROR ->
            Triple(semantic.errorContainer, semantic.error, "Sync Error")
        syncSummary.state == CloudSyncState.SYNCED ->
            Triple(semantic.successContainer, semantic.success, "Synced")
        else ->
            Triple(semantic.surfaceVariant, semantic.textMuted, "Local")
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bgColor
    ) {
        Text(
            text = label,
            color = fgColor,
            fontSize = 10.sp,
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
    val colors = LocalYuzinColors.current
    AlertDialog(
        onDismissRequest = {
            if (!isMigrating) onSelectStrategy(MigrationStrategy.DECIDE_LATER)
        },
        containerColor = colors.surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.AutoMirrored.Filled.MergeType, contentDescription = null, tint = colors.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (summary.isRetry) "Resume Guest Migration" else "Merge Guest Data?",
                    color = colors.textPrimary,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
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
                    color = colors.textSecondary,
                    fontSize = 12.sp,
                    lineHeight = 17.sp
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = colors.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Guest Items Found (${summary.totalGuestItemsCount})",
                            color = colors.textPrimary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Chats: ${summary.guestSessionsCount} • Messages: ${summary.guestMessagesCount} • Memories: ${summary.guestMemoriesCount}",
                            color = colors.textSecondary,
                            fontSize = 11.sp
                        )
                        Text(
                            text = "Notes: ${summary.guestNotesCount} • Tasks: ${summary.guestTasksCount} • Reminders: ${summary.guestRemindersCount} • Follow-ups: ${summary.guestFollowUpsCount}",
                            color = colors.textSecondary,
                            fontSize = 11.sp
                        )
                        if (summary.duplicateCount > 0) {
                            Text(
                                text = "${summary.duplicateCount} matching record(s) already in cloud will be deduplicated automatically.",
                                color = colors.primary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                if (summary.hasProfileConflict) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = YuzinTheme.colors.warningContainer,
                        border = BorderStroke(1.dp, YuzinTheme.colors.warning.copy(alpha = 0.45f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "Profile Difference Detected",
                                color = YuzinTheme.colors.warning,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text("Local Guest: ${summary.localProfileSummary}", color = colors.textPrimary, fontSize = 11.sp)
                            Text("Cloud Account: ${summary.cloudProfileSummary}", color = colors.textSecondary, fontSize = 11.sp)
                        }
                    }
                }

                if (!summary.lastError.isNullOrBlank()) {
                    Text(
                        text = summary.lastError,
                        color = YuzinTheme.colors.error,
                        fontSize = 11.sp
                    )
                }

                if (isMigrating) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = colors.primary)
                        Text("Migrating & syncing safely…", color = colors.textSecondary, fontSize = 12.sp)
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
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(
                            text = if (summary.hasProfileConflict) "Merge Items & Keep Cloud Profile" else "Merge Guest Data into Account",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    if (summary.hasProfileConflict) {
                        OutlinedButton(
                            onClick = { onSelectStrategy(MigrationStrategy.MERGE_USE_LOCAL_PROFILE) },
                            enabled = !isMigrating,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("migrate_use_local_profile_btn")
                        ) {
                            Text("Merge Items & Use Local Profile", fontSize = 12.sp)
                        }
                    }

                    OutlinedButton(
                        onClick = { onSelectStrategy(MigrationStrategy.KEEP_CLOUD_ONLY_KEEP_LOCAL_GUEST) },
                        enabled = !isMigrating,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("migrate_keep_guest_separate_btn")
                    ) {
                        Text("Keep Separate (Cloud Only Here)", fontSize = 12.sp)
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(
                onClick = { onSelectStrategy(MigrationStrategy.DECIDE_LATER) },
                enabled = !isMigrating,
                modifier = Modifier.testTag("migrate_decide_later_btn")
            ) {
                Text("Decide Later", color = colors.textMuted)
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
    val colors = LocalYuzinColors.current
    val timeFmt = remember { SimpleDateFormat("MMM d, h:mm a", Locale.getDefault()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text(
                text = "Resolve Sync Conflicts (${conflicts.size})",
                color = colors.textPrimary,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            if (conflicts.isEmpty()) {
                Text("All conflicts are resolved.", color = colors.textSecondary, fontSize = 13.sp)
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
                            shape = RoundedCornerShape(10.dp),
                            color = colors.surfaceVariant,
                            border = BorderStroke(1.dp, colors.outline),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = conflict.title,
                                    color = colors.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                                Text(
                                    text = "This Device (${timeFmt.format(Date(conflict.localUpdatedAt))}): ${conflict.localSummary}",
                                    color = colors.primary,
                                    fontSize = 11.sp
                                )
                                Text(
                                    text = "Cloud (${timeFmt.format(Date(conflict.cloudUpdatedAt))}): ${conflict.cloudSummary}",
                                    color = colors.textSecondary,
                                    fontSize = 11.sp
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
                                        colors = ButtonDefaults.buttonColors(containerColor = colors.primary)
                                    ) {
                                        Text("Keep Local", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = { onResolveConflict(conflict, ConflictChoice.KEEP_CLOUD) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp)
                                            .testTag("conflict_keep_cloud_${conflict.conflictId}")
                                    ) {
                                        Text("Keep Cloud", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", color = colors.primary, fontWeight = FontWeight.Bold)
            }
        }
    )
}

@Composable
fun SignOutConfirmDialog(
    onConfirmSignOut: (clearCachedAccountCopy: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalYuzinColors.current
    var clearCache by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        title = {
            Text("Sign Out?", color = colors.textPrimary, fontWeight = FontWeight.Bold)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Yuzin will switch back to Guest mode on this device. Your synced cloud data remains safely stored in your Google account.",
                    color = colors.textSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Checkbox(
                        checked = clearCache,
                        onCheckedChange = { clearCache = it },
                        modifier = Modifier.testTag("sign_out_clear_cache_checkbox")
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Remove offline cached copy of this account from this device",
                        color = colors.textPrimary,
                        fontSize = 12.sp
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirmSignOut(clearCache) },
                modifier = Modifier.testTag("confirm_sign_out_btn"),
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary)
            ) {
                Text("Sign Out", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = colors.textMuted)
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
    val colors = LocalYuzinColors.current
    var confirmChecked by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = {
            if (deletionState !is AccountDeletionState.InProgress) onDismiss()
        },
        containerColor = colors.surface,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.DeleteForever, contentDescription = null, tint = YuzinTheme.colors.error)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Delete Account & Cloud Data?", color = YuzinTheme.colors.error, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (deletionState) {
                    is AccountDeletionState.InProgress -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = YuzinTheme.colors.error)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(deletionState.stage, color = colors.textPrimary, fontSize = 13.sp)
                        }
                    }
                    is AccountDeletionState.RequiresRecentLogin -> {
                        Text(
                            text = "For your security, Firebase requires a fresh Google verification before deleting your account ($userEmail).",
                            color = colors.textPrimary,
                            fontSize = 13.sp,
                            lineHeight = 18.sp
                        )
                    }
                    is AccountDeletionState.PartialFailure -> {
                        Text(
                            text = "Some cloud items (${deletionState.remainingCloudCollections.joinToString()}) could not be deleted: ${deletionState.errorMessage}",
                            color = YuzinTheme.colors.error,
                            fontSize = 12.sp
                        )
                    }
                    is AccountDeletionState.Failed -> {
                        Text(
                            text = deletionState.errorMessage,
                            color = YuzinTheme.colors.error,
                            fontSize = 12.sp
                        )
                    }
                    is AccountDeletionState.Completed -> {
                        Text(
                            text = "Your account and all synced cloud records have been permanently removed.",
                            color = YuzinTheme.colors.success,
                            fontSize = 13.sp
                        )
                    }
                    is AccountDeletionState.Idle -> {
                        Text(
                            text = "This permanently deletes your cloud profile, synced conversations, memories, notes, tasks, reminders, and follow-ups for ${userEmail.ifBlank { "this account" }}. Local Guest data (if separate) is not affected.",
                            color = colors.textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = confirmChecked,
                                onCheckedChange = { confirmChecked = it },
                                modifier = Modifier.testTag("delete_account_confirm_checkbox")
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "I understand this action cannot be undone",
                                color = colors.textPrimary,
                                fontSize = 12.sp,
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
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier.testTag("confirm_delete_account_btn")
                    ) {
                        Text(if (deletionState is AccountDeletionState.Failed) "Retry Delete" else "Delete Permanently")
                    }
                }
                is AccountDeletionState.RequiresRecentLogin -> {
                    Button(
                        onClick = onReauthenticateAndRetry,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier.testTag("reauth_delete_account_btn")
                    ) {
                        Text("Verify Google & Delete")
                    }
                }
                is AccountDeletionState.PartialFailure -> {
                    Button(
                        onClick = onConfirmDelete,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.error,
                            contentColor = MaterialTheme.colorScheme.onError
                        ),
                        modifier = Modifier.testTag("retry_partial_delete_btn")
                    ) {
                        Text("Retry Cloud Cleanup")
                    }
                }
                is AccountDeletionState.Completed -> {
                    Button(onClick = onDismiss) {
                        Text("Done")
                    }
                }
                is AccountDeletionState.InProgress -> {}
            }
        },
        dismissButton = {
            if (deletionState !is AccountDeletionState.InProgress && deletionState !is AccountDeletionState.Completed) {
                TextButton(onClick = onDismiss) {
                    Text("Cancel", color = colors.textMuted)
                }
            }
        }
    )
}
