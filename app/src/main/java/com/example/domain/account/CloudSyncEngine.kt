package com.example.domain.account

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import com.example.data.model.AuthState
import com.example.data.model.CloudSyncState
import com.example.data.model.ConflictChoice
import com.example.data.model.ConnectedDeviceInfo
import com.example.data.model.ConversationSession
import com.example.data.model.GuestMigrationSummary
import com.example.data.model.MemoryItem
import com.example.data.model.MigrationRemoteContext
import com.example.data.model.MigrationStrategy
import com.example.data.model.OwnerProfileSnapshot
import com.example.data.model.ProactiveFollowUp
import com.example.data.model.ScheduledReminder
import com.example.data.model.SyncConflictEntity
import com.example.data.model.SyncRecordStatus
import com.example.data.model.SyncStatusSummary
import com.example.data.model.UserNote
import com.example.data.model.UserTask
import com.example.data.repository.YuzinRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class CloudSyncEngine(
    private val appContext: Context,
    private val repository: YuzinRepository,
    var transport: CloudSyncTransport = FirestoreCloudSyncTransport(appContext),
    private val scope: CoroutineScope
) {
    private val prefs = appContext.getSharedPreferences("yuzin_device_prefs", Context.MODE_PRIVATE)

    val deviceId: String by lazy {
        val existing = prefs.getString("device_id", null)
        if (!existing.isNullOrBlank()) {
            existing
        } else {
            val generated = "dev_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            prefs.edit().putString("device_id", generated).apply()
            generated
        }
    }

    val deviceDisplayName: String
        get() {
            val manu = Build.MANUFACTURER?.trim().orEmpty()
            val model = Build.MODEL?.trim().orEmpty()
            return listOf(manu, model)
                .filter { it.isNotBlank() }
                .distinct()
                .joinToString(" ")
                .ifBlank { "Android Device" }
                .take(100)
        }

    private val _syncSummary = MutableStateFlow(SyncStatusSummary())
    val syncSummary: StateFlow<SyncStatusSummary> = _syncSummary.asStateFlow()

    private val _connectedDevices = MutableStateFlow<List<ConnectedDeviceInfo>>(emptyList())
    val connectedDevices: StateFlow<List<ConnectedDeviceInfo>> = _connectedDevices.asStateFlow()

    private val _isOnline = MutableStateFlow(checkCurrentConnectivity())
    val isOnline: StateFlow<Boolean> = _isOnline.asStateFlow()

    private var listenerRegistration: CloudSyncListenerRegistration? = null
    private var observedUid: String? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private val syncMutex = Mutex()

    @Volatile
    internal var overrideNetworkOnlineForTest: Boolean? = null

    private val lastAnalyzedBundles = mutableMapOf<String, RemoteUserBundle>()

    var onRemindersConverged: (() -> Unit)? = null

    init {
        repository.currentDeviceId = deviceId
        registerConnectivityCallback()
    }

    fun isNetworkCurrentlyOnline(): Boolean {
        return overrideNetworkOnlineForTest ?: _isOnline.value
    }

    internal fun setNetworkOnlineForTest(online: Boolean) {
        overrideNetworkOnlineForTest = online
        _isOnline.value = online
    }

    private fun checkCurrentConnectivity(): Boolean {
        return try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return true
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
        } catch (_: Exception) {
            true
        }
    }

    private fun registerConnectivityCallback() {
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    _isOnline.value = true
                }

                override fun onLost(network: Network) {
                    _isOnline.value = checkCurrentConnectivity()
                }
            }
            networkCallback = callback
            cm.registerDefaultNetworkCallback(callback)
        } catch (_: Exception) {
        }
    }

    fun startRealtimeObserver(uid: String) {
        if (uid == "local_user" || uid.isBlank()) {
            stopRealtimeObserver()
            return
        }
        if (observedUid == uid && listenerRegistration != null) return
        stopRealtimeObserver()
        observedUid = uid
        listenerRegistration = transport.observeUserChanges(
            uid = uid,
            onRemoteChange = {
                scope.launch {
                    val user = AuthState.SignedIn(uid = uid)
                    syncForAccount(user, notificationsActive = true)
                }
            },
            onListenerError = { message ->
                _syncSummary.value = _syncSummary.value.copy(
                    state = if (isNetworkCurrentlyOnline()) CloudSyncState.SYNC_ERROR else CloudSyncState.OFFLINE,
                    lastErrorMessage = message
                )
            }
        )
    }

    fun stopRealtimeObserver() {
        listenerRegistration?.remove()
        listenerRegistration = null
        observedUid = null
    }

    fun setGuestSyncStatus() {
        stopRealtimeObserver()
        _connectedDevices.value = emptyList()
        _syncSummary.value = SyncStatusSummary(
            state = CloudSyncState.LOCAL_ONLY,
            pendingChangesCount = 0,
            lastSyncedAtMillis = 0L,
            lastErrorMessage = null
        )
    }

    suspend fun refreshPendingStatus(ownerId: String) {
        if (ownerId == "local_user") {
            setGuestSyncStatus()
            return
        }
        val pending = repository.getPendingUploadCount(ownerId)
        val snap = repository.getOwnerProfileSnapshot(ownerId)
        val state = when {
            !isNetworkCurrentlyOnline() -> CloudSyncState.OFFLINE
            pending > 0 && _syncSummary.value.state == CloudSyncState.SYNC_ERROR -> CloudSyncState.SYNC_ERROR
            _syncSummary.value.state == CloudSyncState.SYNCING -> CloudSyncState.SYNCING
            else -> _syncSummary.value.state.takeIf { it != CloudSyncState.LOCAL_ONLY } ?: CloudSyncState.SYNCED
        }
        _syncSummary.value = _syncSummary.value.copy(
            state = state,
            pendingChangesCount = pending,
            lastSyncedAtMillis = snap?.lastSyncedAt ?: _syncSummary.value.lastSyncedAtMillis
        )
    }

    suspend fun analyzeGuestMigration(user: AuthState.SignedIn): Result<GuestMigrationSummary> {
        val guest = repository.getGuestDataSnapshot()
        val guestSnap = guest.profileSnapshot
        val bundle = transport.fetchUserBundle(user.uid).getOrElse { err ->
            return Result.failure(err)
        }
        lastAnalyzedBundles[user.uid] = bundle

        val remoteSessionsById = bundle.sessions.associateBy { it.sessionId }
        val duplicateSessions = guest.sessions.count { gs ->
            val mappedId = "guest_${user.uid.take(8)}_${gs.sessionId}"
            remoteSessionsById.containsKey(mappedId) ||
                bundle.sessions.any { it.title == gs.title && kotlin.math.abs(it.lastUpdated - gs.lastUpdated) < 2000L }
        }
        val duplicateMemories = guest.memories.count { gm ->
            bundle.memories.any {
                it.cloudId == gm.cloudId ||
                    (it.content.trim().equals(gm.content.trim(), ignoreCase = true) && it.category.equals(gm.category, ignoreCase = true))
            }
        }
        val duplicateNotes = guest.notes.count { gn ->
            bundle.notes.any {
                it.cloudId == gn.cloudId ||
                    (it.title.trim().equals(gn.title.trim(), ignoreCase = true) && it.content.trim() == gn.content.trim())
            }
        }
        val duplicateTasks = guest.tasks.count { gt ->
            bundle.tasks.any {
                it.cloudId == gt.cloudId ||
                    (it.title.trim().equals(gt.title.trim(), ignoreCase = true) && it.dueTimeEpochMillis == gt.dueTimeEpochMillis)
            }
        }
        val duplicateReminders = guest.reminders.count { gr ->
            bundle.reminders.any {
                it.cloudId == gr.cloudId ||
                    (it.title.trim().equals(gr.title.trim(), ignoreCase = true) && kotlin.math.abs(it.dueTimeEpochMillis - gr.dueTimeEpochMillis) < 60_000L)
            }
        }
        val duplicateFollowUps = guest.followUps.count { gf ->
            bundle.followUps.any { it.cloudId == gf.cloudId || it.normalizedKey == gf.normalizedKey }
        }
        val duplicateMessages = guest.messages.count { gm ->
            val mappedSess = "guest_${user.uid.take(8)}_${gm.sessionId}"
            bundle.messages.any {
                it.cloudId == gm.cloudId ||
                    (it.sessionId == mappedSess && it.sender == gm.sender && it.text == gm.text)
            }
        }

        val remoteMerged = bundle.toMergedSnapshot(user.uid)
        val hasLocalCustomization = guestSnap != null && (
            guestSnap.userName != "Friend" ||
                guestSnap.aiNickname != "Yuzin" ||
                guestSnap.primaryLanguage != "English" ||
                guestSnap.isOnboardingCompleted
            )
        val hasProfileConflict = remoteMerged != null && hasLocalCustomization && (
            remoteMerged.userName != guestSnap!!.userName ||
                remoteMerged.aiNickname != guestSnap.aiNickname ||
                remoteMerged.primaryLanguage != guestSnap.primaryLanguage ||
                remoteMerged.currentPresetName != guestSnap.currentPresetName
            )

        val localSummary = guestSnap?.let {
            "${it.userName} • ${it.aiNickname} • ${it.primaryLanguage} • ${it.currentPresetName}"
        } ?: "Default guest profile"
        val cloudSummary = remoteMerged?.let {
            "${it.userName} • ${it.aiNickname} • ${it.primaryLanguage} • ${it.currentPresetName}"
        } ?: "No existing cloud profile"

        return Result.success(
            GuestMigrationSummary(
                targetUid = user.uid,
                targetEmail = user.email,
                targetDisplayName = user.displayName,
                guestSessionsCount = guest.sessions.size,
                guestMessagesCount = guest.messages.size,
                guestMemoriesCount = guest.memories.size,
                guestNotesCount = guest.notes.size,
                guestTasksCount = guest.tasks.size,
                guestRemindersCount = guest.reminders.size,
                guestFollowUpsCount = guest.followUps.size,
                cloudExistingRecordsCount = bundle.totalSyncedRecordsCount + (if (remoteMerged != null) 1 else 0),
                duplicateCount = duplicateSessions + duplicateMessages + duplicateMemories +
                    duplicateNotes + duplicateTasks + duplicateReminders + duplicateFollowUps,
                hasProfileConflict = hasProfileConflict,
                localProfileSummary = localSummary,
                cloudProfileSummary = cloudSummary,
                isRetry = guestSnap?.migratedGuestToUid == user.uid
            )
        )
    }

    suspend fun executeGuestMigration(
        user: AuthState.SignedIn,
        strategy: MigrationStrategy
    ): Int {
        val remote = lastAnalyzedBundles[user.uid]
            ?: if (isNetworkCurrentlyOnline()) transport.fetchUserBundle(user.uid).getOrNull()?.also { lastAnalyzedBundles[user.uid] = it } else null
        val remoteContext = remote?.let {
            MigrationRemoteContext(
                sessions = it.sessions,
                messages = it.messages,
                memories = it.memories,
                notes = it.notes,
                tasks = it.tasks,
                reminders = it.reminders,
                followUps = it.followUps
            )
        }
        return repository.migrateGuestDataToOwner(
            targetUid = user.uid,
            strategy = strategy,
            deviceId = deviceId,
            remoteContext = remoteContext
        )
    }

    suspend fun syncForAccount(
        user: AuthState.SignedIn,
        notificationsActive: Boolean = true
    ): Result<SyncStatusSummary> = syncMutex.withLock {
        val uid = user.uid
        val pendingCountBefore = repository.getPendingUploadCount(uid)
        if (!isNetworkCurrentlyOnline()) {
            val offlineSummary = SyncStatusSummary(
                state = CloudSyncState.OFFLINE,
                pendingChangesCount = pendingCountBefore,
                lastSyncedAtMillis = repository.getOwnerProfileSnapshot(uid)?.lastSyncedAt ?: 0L,
                lastErrorMessage = "Offline — edits stay saved locally and will sync automatically when online."
            )
            _syncSummary.value = offlineSummary
            return Result.success(offlineSummary)
        }

        _syncSummary.value = _syncSummary.value.copy(
            state = CloudSyncState.SYNCING,
            pendingChangesCount = pendingCountBefore,
            lastErrorMessage = null
        )

        return try {
            // 1. Register / update root account metadata & current device heartbeat
            transport.upsertRootAccount(
                uid = uid,
                displayName = user.displayName,
                email = user.email,
                authProvider = user.authProvider,
                activeNotificationDeviceId = if (notificationsActive) deviceId else null
            ).getOrElse { throw it }

            val now = System.currentTimeMillis()
            transport.registerDevice(
                uid,
                ConnectedDeviceInfo(
                    deviceId = deviceId,
                    deviceName = deviceDisplayName,
                    platform = "android",
                    appVersion = "1.0",
                    notificationsActive = notificationsActive,
                    lastSeenAt = now,
                    isCurrentDevice = true
                )
            )

            // 2. Pull remote bundle to detect conflicts and merge cleanly
            val remote = transport.fetchUserBundle(uid).getOrElse { throw it }

            // 3. Converge profile settings
            convergeProfileSettings(uid, remote)

            // 4. Push local pending writes & converge remote writes with conflict detection
            convergeSessions(uid, remote.sessions)
            convergeMessages(uid, remote.messages)
            convergeMemories(uid, remote.memories)
            convergeNotes(uid, remote.notes)
            convergeTasks(uid, remote.tasks)
            convergeReminders(uid, remote.reminders)
            convergeFollowUps(uid, remote.followUps)

            val devicesWithSelfFlag = remote.devices.map {
                it.copy(isCurrentDevice = it.deviceId == deviceId)
            }
            _connectedDevices.value = devicesWithSelfFlag

            val syncedAt = System.currentTimeMillis()
            repository.getOwnerProfileSnapshot(uid)?.let { snap ->
                repository.saveOwnerProfileSnapshot(snap.copy(lastSyncedAt = syncedAt))
            }

            val remainingPending = repository.getPendingUploadCount(uid)
            val summary = SyncStatusSummary(
                state = CloudSyncState.SYNCED,
                pendingChangesCount = remainingPending,
                lastSyncedAtMillis = syncedAt,
                lastErrorMessage = null
            )
            _syncSummary.value = summary
            onRemindersConverged?.invoke()
            Result.success(summary)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val remaining = repository.getPendingUploadCount(uid)
            val errState = if (!isNetworkCurrentlyOnline()) CloudSyncState.OFFLINE else CloudSyncState.SYNC_ERROR
            val errSummary = SyncStatusSummary(
                state = errState,
                pendingChangesCount = remaining,
                lastSyncedAtMillis = repository.getOwnerProfileSnapshot(uid)?.lastSyncedAt ?: 0L,
                lastErrorMessage = com.example.domain.memory.MemoryPrivacyFilter.redactTechnicalError(
                    e.localizedMessage ?: "Cloud sync failed.",
                    300
                )
            )
            _syncSummary.value = errSummary
            Result.failure(e)
        }
    }

    private suspend fun convergeProfileSettings(uid: String, remote: RemoteUserBundle) {
        val localSnap = repository.getOwnerProfileSnapshot(uid)
        val remoteSnap = remote.toMergedSnapshot(uid, localSnap)

        if (remoteSnap == null && localSnap != null) {
            val uploadSnap = localSnap.copy(
                profileUpdatedAt = maxOf(localSnap.profileUpdatedAt, System.currentTimeMillis()),
                updatedByDeviceId = deviceId
            )
            transport.upsertProfileSettings(uid, uploadSnap, deviceId).getOrThrow()
            repository.saveOwnerProfileSnapshot(uploadSnap)
            return
        }

        if (remoteSnap != null && localSnap == null) {
            repository.saveOwnerProfileSnapshot(remoteSnap)
            return
        }

        if (remoteSnap != null && localSnap != null) {
            val localDirtySinceSync = localSnap.profileUpdatedAt > localSnap.lastSyncedAt
            val remoteChangedByOtherDevice = remoteSnap.updatedByDeviceId.isNotBlank() &&
                remoteSnap.updatedByDeviceId != deviceId &&
                remoteSnap.profileUpdatedAt > localSnap.lastSyncedAt
            val differs = localSnap.userName != remoteSnap.userName ||
                localSnap.aiNickname != remoteSnap.aiNickname ||
                localSnap.primaryLanguage != remoteSnap.primaryLanguage ||
                localSnap.currentPresetName != remoteSnap.currentPresetName ||
                localSnap.proactiveEnabled != remoteSnap.proactiveEnabled

            if (localDirtySinceSync && remoteChangedByOtherDevice && differs) {
                repository.upsertConflict(
                    SyncConflictEntity(
                        conflictId = "$uid:preferences:profile",
                        ownerId = uid,
                        entityType = "PREFERENCES",
                        cloudId = "profile",
                        title = "Companion & Profile Preferences",
                        localSummary = "${localSnap.userName} • ${localSnap.aiNickname} • ${localSnap.primaryLanguage}",
                        cloudSummary = "${remoteSnap.userName} • ${remoteSnap.aiNickname} • ${remoteSnap.primaryLanguage}",
                        localUpdatedAt = localSnap.profileUpdatedAt,
                        cloudUpdatedAt = remoteSnap.profileUpdatedAt,
                        cloudPayloadJson = JSONObject().apply {
                            put("userName", remoteSnap.userName)
                            put("aiNickname", remoteSnap.aiNickname)
                            put("primaryLanguage", remoteSnap.primaryLanguage)
                            put("currentPresetName", remoteSnap.currentPresetName)
                            put("proactiveEnabled", remoteSnap.proactiveEnabled)
                            put("profileUpdatedAt", remoteSnap.profileUpdatedAt)
                        }.toString(),
                        isDeleteConflict = false
                    )
                )
            } else if (remoteSnap.profileUpdatedAt > localSnap.profileUpdatedAt) {
                repository.saveOwnerProfileSnapshot(remoteSnap)
            } else if (localDirtySinceSync) {
                transport.upsertProfileSettings(uid, localSnap, deviceId).getOrThrow()
            }
        }
    }

    private suspend fun convergeSessions(uid: String, remoteList: List<ConversationSession>) {
        val localList = repository.getSessionsRawSync(uid)
        val localById = localList.associateBy { it.sessionId }
        val remoteById = remoteList.associateBy { it.sessionId }

        for (local in localList) {
            val remote = remoteById[local.sessionId]
            val isDirty = local.syncStatus == SyncRecordStatus.PENDING_UPLOAD || local.syncStatus == SyncRecordStatus.PENDING_DELETE
            if (isDirty) {
                if (remote != null && remote.updatedByDeviceId != deviceId && remote.lastUpdated > local.lastUpdated && local.isDeleted != remote.isDeleted) {
                    repository.upsertConflict(
                        SyncConflictEntity(
                            conflictId = "$uid:sessions:${local.sessionId}",
                            ownerId = uid,
                            entityType = "SESSION",
                            cloudId = local.sessionId,
                            title = "Conversation: ${local.title}",
                            localSummary = if (local.isDeleted) "Deleted on this device" else local.title,
                            cloudSummary = if (remote.isDeleted) "Deleted on another device" else remote.title,
                            localUpdatedAt = local.lastUpdated,
                            cloudUpdatedAt = remote.lastUpdated,
                            cloudPayloadJson = JSONObject().apply {
                                put("sessionId", remote.sessionId)
                                put("title", remote.title)
                                put("summary", remote.summary)
                                put("lastUpdated", remote.lastUpdated)
                                put("deleted", remote.isDeleted)
                            }.toString(),
                            isDeleteConflict = local.isDeleted || remote.isDeleted
                        )
                    )
                } else {
                    transport.upsertSession(uid, local, deviceId).getOrThrow()
                    repository.upsertSyncedSession(local.copy(syncStatus = SyncRecordStatus.SYNCED))
                }
            }
        }

        for (remote in remoteList) {
            val local = localById[remote.sessionId]
            if (local == null || (local.syncStatus == SyncRecordStatus.SYNCED && remote.lastUpdated >= local.lastUpdated)) {
                repository.upsertSyncedSession(remote.copy(ownerId = uid, syncStatus = SyncRecordStatus.SYNCED))
            }
        }
    }

    private suspend fun convergeMessages(uid: String, remoteList: List<com.example.data.model.ConversationMessage>) {
        val localList = repository.getMessagesRawSync(uid)
        val localByCloudId = localList.associateBy { it.cloudId }

        for (local in localList) {
            if (local.syncStatus == SyncRecordStatus.PENDING_UPLOAD || local.syncStatus == SyncRecordStatus.PENDING_DELETE) {
                transport.upsertMessage(uid, local, deviceId).getOrThrow()
                repository.upsertSyncedMessage(local.copy(syncStatus = SyncRecordStatus.SYNCED))
            }
        }

        for (remote in remoteList) {
            val local = localByCloudId[remote.cloudId]
            if (local == null || (local.syncStatus == SyncRecordStatus.SYNCED && remote.updatedAt >= local.updatedAt)) {
                repository.upsertSyncedMessage(remote.copy(ownerId = uid, syncStatus = SyncRecordStatus.SYNCED))
            }
        }
    }

    private suspend fun convergeMemories(uid: String, remoteList: List<MemoryItem>) {
        val localList = repository.getMemoriesRawSync(uid)
        val localByCloudId = localList.associateBy { it.cloudId }
        val remoteByCloudId = remoteList.associateBy { it.cloudId }

        for (local in localList) {
            val isDirty = local.syncStatus == SyncRecordStatus.PENDING_UPLOAD || local.syncStatus == SyncRecordStatus.PENDING_DELETE
            if (!isDirty) continue
            val remote = remoteByCloudId[local.cloudId]
            val concurrentOtherDevice = remote != null &&
                remote.updatedByDeviceId.isNotBlank() &&
                remote.updatedByDeviceId != deviceId &&
                remote.updatedAt > local.updatedAt - 1000L &&
                (remote.content != local.content || remote.isDeleted != local.isDeleted)

            if (concurrentOtherDevice) {
                repository.upsertConflict(
                    SyncConflictEntity(
                        conflictId = "$uid:memories:${local.cloudId}",
                        ownerId = uid,
                        entityType = "MEMORY",
                        cloudId = local.cloudId,
                        title = "Memory (${local.category})",
                        localSummary = if (local.isDeleted) "Deleted locally" else local.content,
                        cloudSummary = if (remote!!.isDeleted) "Deleted on another device" else remote.content,
                        localUpdatedAt = local.updatedAt,
                        cloudUpdatedAt = remote.updatedAt,
                        cloudPayloadJson = JSONObject().apply {
                            put("category", remote.category)
                            put("content", remote.content)
                            put("confidence", remote.confidence)
                            put("layer", remote.layer)
                            put("timestamp", remote.timestamp)
                            put("sourceContext", remote.sourceContext)
                            put("lastAccessedAt", remote.lastAccessedAt)
                            put("updatedAt", remote.updatedAt)
                            put("deleted", remote.isDeleted)
                        }.toString(),
                        isDeleteConflict = local.isDeleted || remote.isDeleted
                    )
                )
            } else {
                transport.upsertMemory(uid, local, deviceId).getOrThrow()
                repository.upsertSyncedMemory(local.copy(syncStatus = SyncRecordStatus.SYNCED))
            }
        }

        for (remote in remoteList) {
            val local = localByCloudId[remote.cloudId]
            if (local == null || (local.syncStatus == SyncRecordStatus.SYNCED && remote.updatedAt >= local.updatedAt)) {
                repository.upsertSyncedMemory(remote.copy(ownerId = uid, syncStatus = SyncRecordStatus.SYNCED))
            }
        }
    }

    private suspend fun convergeNotes(uid: String, remoteList: List<UserNote>) {
        val localList = repository.getNotesRawSync(uid)
        val localByCloudId = localList.associateBy { it.cloudId }
        val remoteByCloudId = remoteList.associateBy { it.cloudId }

        for (local in localList) {
            val isDirty = local.syncStatus == SyncRecordStatus.PENDING_UPLOAD || local.syncStatus == SyncRecordStatus.PENDING_DELETE
            if (!isDirty) continue
            val remote = remoteByCloudId[local.cloudId]
            val conflict = remote != null &&
                remote.updatedByDeviceId.isNotBlank() &&
                remote.updatedByDeviceId != deviceId &&
                remote.updatedAt > 0L &&
                (remote.title != local.title || remote.content != local.content || remote.isDeleted != local.isDeleted)

            if (conflict) {
                repository.upsertConflict(
                    SyncConflictEntity(
                        conflictId = "$uid:notes:${local.cloudId}",
                        ownerId = uid,
                        entityType = "NOTE",
                        cloudId = local.cloudId,
                        title = "Note: ${local.title}",
                        localSummary = if (local.isDeleted) "Deleted locally" else "${local.title} — ${local.content.take(80)}",
                        cloudSummary = if (remote!!.isDeleted) "Deleted on another device" else "${remote.title} — ${remote.content.take(80)}",
                        localUpdatedAt = local.updatedAt,
                        cloudUpdatedAt = remote.updatedAt,
                        cloudPayloadJson = JSONObject().apply {
                            put("title", remote.title)
                            put("content", remote.content)
                            put("createdAt", remote.createdAt)
                            put("updatedAt", remote.updatedAt)
                            put("deleted", remote.isDeleted)
                        }.toString(),
                        isDeleteConflict = local.isDeleted || remote.isDeleted
                    )
                )
            } else {
                transport.upsertNote(uid, local, deviceId).getOrThrow()
                repository.upsertSyncedNote(local.copy(syncStatus = SyncRecordStatus.SYNCED))
            }
        }

        for (remote in remoteList) {
            val local = localByCloudId[remote.cloudId]
            if (local == null || (local.syncStatus == SyncRecordStatus.SYNCED && remote.updatedAt >= local.updatedAt)) {
                repository.upsertSyncedNote(remote.copy(ownerId = uid, syncStatus = SyncRecordStatus.SYNCED))
            }
        }
    }

    private suspend fun convergeTasks(uid: String, remoteList: List<UserTask>) {
        val localList = repository.getTasksRawSync(uid)
        val localByCloudId = localList.associateBy { it.cloudId }
        val remoteByCloudId = remoteList.associateBy { it.cloudId }

        for (local in localList) {
            val isDirty = local.syncStatus == SyncRecordStatus.PENDING_UPLOAD || local.syncStatus == SyncRecordStatus.PENDING_DELETE
            if (!isDirty) continue
            val remote = remoteByCloudId[local.cloudId]
            val conflict = remote != null &&
                remote.updatedByDeviceId.isNotBlank() &&
                remote.updatedByDeviceId != deviceId &&
                (remote.title != local.title || remote.isCompleted != local.isCompleted || remote.isDeleted != local.isDeleted)

            if (conflict) {
                repository.upsertConflict(
                    SyncConflictEntity(
                        conflictId = "$uid:tasks:${local.cloudId}",
                        ownerId = uid,
                        entityType = "TASK",
                        cloudId = local.cloudId,
                        title = "Task: ${local.title}",
                        localSummary = if (local.isDeleted) "Deleted locally" else "${local.title} (${if (local.isCompleted) "Done" else "Pending"})",
                        cloudSummary = if (remote!!.isDeleted) "Deleted on another device" else "${remote.title} (${if (remote.isCompleted) "Done" else "Pending"})",
                        localUpdatedAt = local.updatedAt,
                        cloudUpdatedAt = remote.updatedAt,
                        cloudPayloadJson = JSONObject().apply {
                            put("title", remote.title)
                            put("completed", remote.isCompleted)
                            put("createdAt", remote.createdAt)
                            remote.dueTimeEpochMillis?.let { put("dueTimeEpochMillis", it) }
                            put("updatedAt", remote.updatedAt)
                            put("deleted", remote.isDeleted)
                        }.toString(),
                        isDeleteConflict = local.isDeleted || remote.isDeleted
                    )
                )
            } else {
                transport.upsertTask(uid, local, deviceId).getOrThrow()
                repository.upsertSyncedTask(local.copy(syncStatus = SyncRecordStatus.SYNCED))
            }
        }

        for (remote in remoteList) {
            val local = localByCloudId[remote.cloudId]
            if (local == null || (local.syncStatus == SyncRecordStatus.SYNCED && remote.updatedAt >= local.updatedAt)) {
                repository.upsertSyncedTask(remote.copy(ownerId = uid, syncStatus = SyncRecordStatus.SYNCED))
            }
        }
    }

    private suspend fun convergeReminders(uid: String, remoteList: List<ScheduledReminder>) {
        val localList = repository.getRemindersRawSync(uid)
        val localByCloudId = localList.associateBy { it.cloudId }
        val remoteByCloudId = remoteList.associateBy { it.cloudId }

        for (local in localList) {
            val isDirty = local.syncStatus == SyncRecordStatus.PENDING_UPLOAD || local.syncStatus == SyncRecordStatus.PENDING_DELETE
            if (!isDirty) continue
            val remote = remoteByCloudId[local.cloudId]
            val conflict = remote != null &&
                remote.updatedByDeviceId.isNotBlank() &&
                remote.updatedByDeviceId != deviceId &&
                (remote.title != local.title || remote.dueTimeEpochMillis != local.dueTimeEpochMillis || remote.isDeleted != local.isDeleted) &&
                !(remote.deliveredAt != null && local.deliveredAt == null)

            if (conflict) {
                repository.upsertConflict(
                    SyncConflictEntity(
                        conflictId = "$uid:reminders:${local.cloudId}",
                        ownerId = uid,
                        entityType = "REMINDER",
                        cloudId = local.cloudId,
                        title = "Reminder: ${local.title}",
                        localSummary = if (local.isDeleted) "Deleted locally" else "${local.title} (${local.status})",
                        cloudSummary = if (remote!!.isDeleted) "Deleted on another device" else "${remote.title} (${remote.status})",
                        localUpdatedAt = local.updatedAt,
                        cloudUpdatedAt = remote.updatedAt,
                        cloudPayloadJson = JSONObject().apply {
                            put("title", remote.title)
                            put("description", remote.description)
                            put("dueTimeEpochMillis", remote.dueTimeEpochMillis)
                            put("completed", remote.isCompleted)
                            put("snoozed", remote.isSnoozed)
                            put("snoozeCount", remote.snoozeCount)
                            remote.snoozeUntilEpochMillis?.let { put("snoozeUntilEpochMillis", it) }
                            put("recurrenceRule", remote.recurrenceRule)
                            put("category", remote.category)
                            put("createdAt", remote.createdAt)
                            remote.deliveredAt?.let { put("deliveredAt", it) }
                            remote.deliveredByDeviceId?.let { put("deliveredByDeviceId", it) }
                            put("status", remote.status)
                            remote.contactDisplayName?.let { put("contactDisplayName", it) }
                            remote.contactPhoneNumber?.let { put("contactPhoneNumber", it) }
                            put("updatedAt", remote.updatedAt)
                            put("deleted", remote.isDeleted)
                        }.toString(),
                        isDeleteConflict = local.isDeleted || remote.isDeleted
                    )
                )
            } else {
                transport.upsertReminder(uid, local, deviceId).getOrThrow()
                repository.upsertSyncedReminder(local.copy(syncStatus = SyncRecordStatus.SYNCED))
            }
        }

        for (remote in remoteList) {
            val local = localByCloudId[remote.cloudId]
            val remoteDeliveredWins = local != null && remote.deliveredAt != null && local.deliveredAt == null
            if (local == null || remoteDeliveredWins || (local.syncStatus == SyncRecordStatus.SYNCED && remote.updatedAt >= local.updatedAt)) {
                repository.upsertSyncedReminder(remote.copy(ownerId = uid, syncStatus = SyncRecordStatus.SYNCED))
            }
        }
    }

    private suspend fun convergeFollowUps(uid: String, remoteList: List<ProactiveFollowUp>) {
        val localList = repository.getFollowUpsRawSync(uid)
        val localByCloudId = localList.associateBy { it.cloudId }

        for (local in localList) {
            if (!local.isUserApproved) continue // Keep ephemeral unapproved suggestions strictly device-local
            if (local.syncStatus == SyncRecordStatus.PENDING_UPLOAD || local.syncStatus == SyncRecordStatus.PENDING_DELETE) {
                transport.upsertFollowUp(uid, local, deviceId).getOrThrow()
                repository.upsertSyncedFollowUp(local.copy(syncStatus = SyncRecordStatus.SYNCED))
            }
        }

        for (remote in remoteList) {
            if (!remote.isUserApproved) continue
            val local = localByCloudId[remote.cloudId]
            if (local == null || (local.syncStatus == SyncRecordStatus.SYNCED && remote.updatedAt >= local.updatedAt)) {
                repository.upsertSyncedFollowUp(remote.copy(ownerId = uid, syncStatus = SyncRecordStatus.SYNCED))
            }
        }
    }

    suspend fun resolveConflict(
        conflict: SyncConflictEntity,
        choice: ConflictChoice,
        signedInUser: AuthState.SignedIn
    ): Result<Unit> {
        val uid = signedInUser.uid
        if (conflict.ownerId != uid) {
            return Result.failure(IllegalStateException("Conflict belongs to a different account."))
        }
        return try {
            val now = System.currentTimeMillis()
            val payload = runCatching { JSONObject(conflict.cloudPayloadJson) }.getOrDefault(JSONObject())
            when (conflict.entityType) {
                "PREFERENCES" -> {
                    val localSnap = repository.getOwnerProfileSnapshot(uid) ?: OwnerProfileSnapshot(ownerId = uid)
                    if (choice == ConflictChoice.KEEP_LOCAL) {
                        val updated = localSnap.copy(profileUpdatedAt = now, updatedByDeviceId = deviceId)
                        transport.upsertProfileSettings(uid, updated, deviceId).getOrThrow()
                        repository.saveOwnerProfileSnapshot(updated.copy(lastSyncedAt = now))
                    } else {
                        val updated = localSnap.copy(
                            userName = payload.optString("userName", localSnap.userName),
                            aiNickname = payload.optString("aiNickname", localSnap.aiNickname),
                            primaryLanguage = payload.optString("primaryLanguage", localSnap.primaryLanguage),
                            currentPresetName = payload.optString("currentPresetName", localSnap.currentPresetName),
                            proactiveEnabled = payload.optBoolean("proactiveEnabled", localSnap.proactiveEnabled),
                            profileUpdatedAt = payload.optLong("profileUpdatedAt", now),
                            lastSyncedAt = now
                        )
                        repository.saveOwnerProfileSnapshot(updated)
                    }
                }
                "NOTE" -> {
                    val existing = repository.getNotesRawSync(uid).firstOrNull { it.cloudId == conflict.cloudId }
                    if (choice == ConflictChoice.KEEP_LOCAL && existing != null) {
                        val updated = existing.copy(updatedAt = now, syncStatus = SyncRecordStatus.SYNCED, updatedByDeviceId = deviceId)
                        transport.upsertNote(uid, updated, deviceId).getOrThrow()
                        repository.upsertSyncedNote(updated)
                    } else {
                        val applied = UserNote(
                            id = existing?.id ?: 0,
                            title = payload.optString("title", existing?.title ?: "Note"),
                            content = payload.optString("content", existing?.content ?: ""),
                            createdAt = payload.optLong("createdAt", existing?.createdAt ?: now),
                            updatedAt = payload.optLong("updatedAt", now),
                            ownerId = uid,
                            cloudId = conflict.cloudId,
                            syncStatus = SyncRecordStatus.SYNCED,
                            isDeleted = payload.optBoolean("deleted", false),
                            updatedByDeviceId = deviceId
                        )
                        repository.upsertSyncedNote(applied)
                        if (choice == ConflictChoice.KEEP_CLOUD) {
                            transport.upsertNote(uid, applied, deviceId)
                        }
                    }
                }
                "MEMORY" -> {
                    val existing = repository.getMemoriesRawSync(uid).firstOrNull { it.cloudId == conflict.cloudId }
                    if (choice == ConflictChoice.KEEP_LOCAL && existing != null) {
                        val updated = existing.copy(updatedAt = now, syncStatus = SyncRecordStatus.SYNCED, updatedByDeviceId = deviceId)
                        transport.upsertMemory(uid, updated, deviceId).getOrThrow()
                        repository.upsertSyncedMemory(updated)
                    } else {
                        val applied = MemoryItem(
                            id = existing?.id ?: 0,
                            category = payload.optString("category", existing?.category ?: "Fact"),
                            content = payload.optString("content", existing?.content ?: ""),
                            confidence = payload.optString("confidence", existing?.confidence ?: "Confirmed"),
                            layer = payload.optString("layer", existing?.layer ?: "SEMANTIC"),
                            timestamp = payload.optLong("timestamp", existing?.timestamp ?: now),
                            sourceContext = payload.optString("sourceContext", existing?.sourceContext ?: ""),
                            lastAccessedAt = payload.optLong("lastAccessedAt", now),
                            cloudId = conflict.cloudId,
                            ownerId = uid,
                            updatedAt = payload.optLong("updatedAt", now),
                            syncStatus = SyncRecordStatus.SYNCED,
                            isDeleted = payload.optBoolean("deleted", false),
                            updatedByDeviceId = deviceId
                        )
                        repository.upsertSyncedMemory(applied)
                    }
                }
                "TASK" -> {
                    val existing = repository.getTasksRawSync(uid).firstOrNull { it.cloudId == conflict.cloudId }
                    if (choice == ConflictChoice.KEEP_LOCAL && existing != null) {
                        val updated = existing.copy(updatedAt = now, syncStatus = SyncRecordStatus.SYNCED, updatedByDeviceId = deviceId)
                        transport.upsertTask(uid, updated, deviceId).getOrThrow()
                        repository.upsertSyncedTask(updated)
                    } else {
                        val applied = UserTask(
                            id = existing?.id ?: 0,
                            title = payload.optString("title", existing?.title ?: "Task"),
                            isCompleted = payload.optBoolean("completed", false),
                            createdAt = payload.optLong("createdAt", existing?.createdAt ?: now),
                            dueTimeEpochMillis = if (payload.has("dueTimeEpochMillis")) payload.optLong("dueTimeEpochMillis") else null,
                            ownerId = uid,
                            cloudId = conflict.cloudId,
                            updatedAt = payload.optLong("updatedAt", now),
                            syncStatus = SyncRecordStatus.SYNCED,
                            isDeleted = payload.optBoolean("deleted", false),
                            updatedByDeviceId = deviceId
                        )
                        repository.upsertSyncedTask(applied)
                    }
                }
                "REMINDER" -> {
                    val existing = repository.getRemindersRawSync(uid).firstOrNull { it.cloudId == conflict.cloudId }
                    if (choice == ConflictChoice.KEEP_LOCAL && existing != null) {
                        val updated = existing.copy(updatedAt = now, syncStatus = SyncRecordStatus.SYNCED, updatedByDeviceId = deviceId)
                        transport.upsertReminder(uid, updated, deviceId).getOrThrow()
                        repository.upsertSyncedReminder(updated)
                    } else {
                        val applied = ScheduledReminder(
                            id = existing?.id ?: 0,
                            title = payload.optString("title", existing?.title ?: "Reminder"),
                            description = payload.optString("description", ""),
                            dueTimeEpochMillis = payload.optLong("dueTimeEpochMillis", existing?.dueTimeEpochMillis ?: now),
                            isCompleted = payload.optBoolean("completed", false),
                            isSnoozed = payload.optBoolean("snoozed", false),
                            snoozeCount = payload.optInt("snoozeCount", 0),
                            snoozeUntilEpochMillis = if (payload.has("snoozeUntilEpochMillis")) payload.optLong("snoozeUntilEpochMillis") else null,
                            recurrenceRule = payload.optString("recurrenceRule", "NONE"),
                            category = payload.optString("category", "GENERAL"),
                            createdAt = payload.optLong("createdAt", existing?.createdAt ?: now),
                            deliveredAt = if (payload.has("deliveredAt")) payload.optLong("deliveredAt") else null,
                            status = payload.optString("status", "SCHEDULED"),
                            ownerId = uid,
                            contactDisplayName = payload.optString("contactDisplayName").takeIf { it.isNotBlank() },
                            contactPhoneNumber = payload.optString("contactPhoneNumber").takeIf { it.isNotBlank() },
                            cloudId = conflict.cloudId,
                            updatedAt = payload.optLong("updatedAt", now),
                            deliveredByDeviceId = payload.optString("deliveredByDeviceId").takeIf { it.isNotBlank() },
                            syncStatus = SyncRecordStatus.SYNCED,
                            isDeleted = payload.optBoolean("deleted", false),
                            updatedByDeviceId = deviceId
                        )
                        repository.upsertSyncedReminder(applied)
                    }
                    onRemindersConverged?.invoke()
                }
                "SESSION" -> {
                    val existing = repository.getSessionsRawSync(uid).firstOrNull { it.sessionId == conflict.cloudId }
                    if (choice == ConflictChoice.KEEP_LOCAL && existing != null) {
                        val updated = existing.copy(lastUpdated = now, syncStatus = SyncRecordStatus.SYNCED, updatedByDeviceId = deviceId)
                        transport.upsertSession(uid, updated, deviceId).getOrThrow()
                        repository.upsertSyncedSession(updated)
                    } else {
                        val applied = ConversationSession(
                            sessionId = conflict.cloudId,
                            title = payload.optString("title", existing?.title ?: "Conversation"),
                            summary = payload.optString("summary", existing?.summary ?: ""),
                            lastUpdated = payload.optLong("lastUpdated", now),
                            ownerId = uid,
                            syncStatus = SyncRecordStatus.SYNCED,
                            isDeleted = payload.optBoolean("deleted", false),
                            updatedByDeviceId = deviceId
                        )
                        repository.upsertSyncedSession(applied)
                    }
                }
            }
            repository.removeConflict(conflict.conflictId)
            refreshPendingStatus(uid)
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun removeConnectedDevice(uid: String, targetDeviceId: String): Result<Unit> {
        val res = transport.removeDevice(uid, targetDeviceId)
        if (res.isSuccess) {
            _connectedDevices.value = _connectedDevices.value.filterNot { it.deviceId == targetDeviceId }
        }
        return res
    }

    suspend fun prepareSignOutCleanup(uid: String) {
        withContext(NonCancellable) {
            lastAnalyzedBundles.remove(uid)
            stopRealtimeObserver()
            if (isNetworkCurrentlyOnline() && uid != "local_user") {
                try {
                    transport.registerDevice(
                        uid,
                        ConnectedDeviceInfo(
                            deviceId = deviceId,
                            deviceName = deviceDisplayName,
                            platform = "android",
                            appVersion = "1.0",
                            notificationsActive = false,
                            lastSeenAt = System.currentTimeMillis()
                        )
                    )
                } catch (_: Exception) {
                }
            }
        }
    }

    suspend fun buildAccountExportJson(ownerId: String, authState: AuthState): String {
        val profile = repository.getUserProfileSync()
        val sessions = repository.getSessionsRawSync(ownerId).filter { !it.isDeleted }
        val messages = repository.getMessagesRawSync(ownerId).filter { !it.isDeleted }
        val memories = repository.getMemoriesRawSync(ownerId).filter { !it.isDeleted }
        val notes = repository.getNotesRawSync(ownerId).filter { !it.isDeleted }
        val tasks = repository.getTasksRawSync(ownerId).filter { !it.isDeleted }
        val reminders = repository.getRemindersRawSync(ownerId).filter { !it.isDeleted }
        val followUps = repository.getFollowUpsRawSync(ownerId).filter { !it.isDeleted }

        val root = JSONObject().apply {
            put("exportedAtEpochMillis", System.currentTimeMillis())
            put("ownerId", ownerId)
            put("authMode", when (authState) {
                is AuthState.SignedIn -> "GOOGLE:${authState.email}"
                else -> "GUEST_LOCAL"
            })
            put("profile", JSONObject().apply {
                put("userName", profile.userName)
                put("aiNickname", profile.aiNickname)
                put("primaryLanguage", profile.primaryLanguage)
                put("preset", profile.currentPresetName)
            })
            put("sessionsCount", sessions.size)
            put("messages", JSONArray().apply {
                messages.forEach { m ->
                    put(JSONObject().apply {
                        put("sessionId", m.sessionId)
                        put("sender", m.sender)
                        put("text", m.text)
                        put("timestamp", m.timestamp)
                    })
                }
            })
            put("memories", JSONArray().apply {
                memories.forEach { mem ->
                    put(JSONObject().apply {
                        put("category", mem.category)
                        put("layer", mem.layer)
                        put("content", mem.content)
                        put("confidence", mem.confidence)
                    })
                }
            })
            put("notes", JSONArray().apply {
                notes.forEach { n ->
                    put(JSONObject().apply {
                        put("title", n.title)
                        put("content", n.content)
                        put("updatedAt", n.updatedAt)
                    })
                }
            })
            put("tasks", JSONArray().apply {
                tasks.forEach { t ->
                    put(JSONObject().apply {
                        put("title", t.title)
                        put("completed", t.isCompleted)
                        put("dueTimeEpochMillis", t.dueTimeEpochMillis)
                    })
                }
            })
            put("reminders", JSONArray().apply {
                reminders.forEach { r ->
                    put(JSONObject().apply {
                        put("title", r.title)
                        put("dueTimeEpochMillis", r.dueTimeEpochMillis)
                        put("status", r.status)
                    })
                }
            })
            put("followUps", JSONArray().apply {
                followUps.forEach { f ->
                    put(JSONObject().apply {
                        put("title", f.title)
                        put("status", f.status)
                        put("userApproved", f.isUserApproved)
                    })
                }
            })
        }
        return root.toString(2)
    }

    fun shutdown() {
        stopRealtimeObserver()
        try {
            val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            networkCallback?.let { cm?.unregisterNetworkCallback(it) }
        } catch (_: Exception) {
        }
        networkCallback = null
    }
}
