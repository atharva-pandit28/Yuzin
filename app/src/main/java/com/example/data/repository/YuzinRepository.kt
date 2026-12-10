package com.example.data.repository

import androidx.room.withTransaction
import com.example.data.local.AppDatabase
import com.example.data.model.ActionHistoryItem
import com.example.data.model.ActiveTimer
import com.example.data.model.ConversationMessage
import com.example.data.model.ConversationSession
import com.example.data.model.MemoryItem
import com.example.data.model.MigrationRemoteContext
import com.example.data.model.MigrationStrategy
import com.example.data.model.OwnerProfileSnapshot
import com.example.data.model.ProactiveFollowUp
import com.example.data.model.ScheduledReminder
import com.example.data.model.SyncConflictEntity
import com.example.data.model.SyncRecordStatus
import com.example.data.model.UserNote
import com.example.data.model.UserProfile
import com.example.data.model.UserTask
import com.example.domain.proactive.ProactiveFollowUpEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.withContext
import java.util.UUID

data class FollowUpSaveResult(
    val id: Long,
    val isDuplicate: Boolean,
    val item: ProactiveFollowUp
)

data class GuestDataSnapshot(
    val profileSnapshot: OwnerProfileSnapshot?,
    val sessions: List<ConversationSession>,
    val messages: List<ConversationMessage>,
    val memories: List<MemoryItem>,
    val notes: List<UserNote>,
    val tasks: List<UserTask>,
    val reminders: List<ScheduledReminder>,
    val followUps: List<ProactiveFollowUp>
) {
    val totalCount: Int
        get() = sessions.size + messages.size + memories.size +
            notes.size + tasks.size + reminders.size + followUps.size
}

@OptIn(ExperimentalCoroutinesApi::class)
class YuzinRepository(private val database: AppDatabase) {
    private val profileDao = database.userProfileDao()
    private val memoryDao = database.memoryDao()
    private val conversationDao = database.conversationDao()
    private val noteDao = database.noteDao()
    private val taskDao = database.taskDao()
    private val timerDao = database.timerDao()
    private val actionHistoryDao = database.actionHistoryDao()
    private val reminderDao = database.reminderDao()
    private val followUpDao = database.followUpDao()
    private val accountSyncDao = database.accountSyncDao()

    private val _activeOwnerIdFlow = MutableStateFlow("local_user")
    val activeOwnerIdFlow: StateFlow<String> = _activeOwnerIdFlow.asStateFlow()

    var activeOwnerId: String
        get() = _activeOwnerIdFlow.value
        set(value) {
            _activeOwnerIdFlow.value = value.ifBlank { "local_user" }
        }

    @Volatile
    var currentDeviceId: String = "android_device"

    private val _localMutationEvents = MutableSharedFlow<String>(extraBufferCapacity = 32)
    val localMutationEvents: SharedFlow<String> = _localMutationEvents.asSharedFlow()

    private fun pendingSyncStatusFor(ownerId: String): String {
        return if (ownerId == "local_user") SyncRecordStatus.LOCAL_ONLY else SyncRecordStatus.PENDING_UPLOAD
    }

    private fun notifyLocalMutation(ownerId: String) {
        if (ownerId != "local_user") {
            _localMutationEvents.tryEmit(ownerId)
        }
    }

    val userProfile: Flow<UserProfile?> = profileDao.getUserProfile()

    val allMemories: Flow<List<MemoryItem>> = _activeOwnerIdFlow.flatMapLatest { owner ->
        memoryDao.getMemoriesForOwner(owner)
    }

    val allSessions: Flow<List<ConversationSession>> = _activeOwnerIdFlow.flatMapLatest { owner ->
        conversationDao.getSessionsForOwner(owner)
    }

    val allNotes: Flow<List<UserNote>> = _activeOwnerIdFlow.flatMapLatest { owner ->
        noteDao.getNotesByOwner(owner)
    }

    val allTasks: Flow<List<UserTask>> = _activeOwnerIdFlow.flatMapLatest { owner ->
        taskDao.getTasksByOwner(owner)
    }

    val allTimers: Flow<List<ActiveTimer>> = _activeOwnerIdFlow.flatMapLatest { owner ->
        timerDao.getTimersByOwner(owner)
    }

    val activeTimers: Flow<List<ActiveTimer>> = _activeOwnerIdFlow.flatMapLatest { owner ->
        timerDao.getRunningTimersByOwner(owner)
    }

    val allActionHistory: Flow<List<ActionHistoryItem>> = _activeOwnerIdFlow.flatMapLatest { owner ->
        actionHistoryDao.getHistoryByOwner(owner)
    }

    val allReminders: Flow<List<ScheduledReminder>> = _activeOwnerIdFlow.flatMapLatest { owner ->
        reminderDao.getRemindersByOwner(owner)
    }

    val activeReminders: Flow<List<ScheduledReminder>> = _activeOwnerIdFlow.flatMapLatest { owner ->
        reminderDao.getActiveRemindersByOwner(owner)
    }

    val allFollowUps: Flow<List<ProactiveFollowUp>> = _activeOwnerIdFlow.flatMapLatest { owner ->
        followUpDao.getFollowUpsForOwner(owner)
    }

    val activeConflicts: Flow<List<SyncConflictEntity>> = _activeOwnerIdFlow.flatMapLatest { owner ->
        accountSyncDao.getConflictsForOwner(owner)
    }

    fun getFollowUpsForOwner(ownerId: String): Flow<List<ProactiveFollowUp>> {
        return followUpDao.getFollowUpsForOwner(ownerId)
    }

    fun getMessagesForSession(sessionId: String): Flow<List<ConversationMessage>> {
        return _activeOwnerIdFlow.flatMapLatest { owner ->
            conversationDao.getMessagesForSessionAndOwner(sessionId, owner)
        }
    }

    fun searchMemories(query: String): Flow<List<MemoryItem>> {
        return _activeOwnerIdFlow.flatMapLatest { owner ->
            memoryDao.searchMemoriesForOwner(owner, query)
        }
    }

    fun searchSessions(query: String): Flow<List<ConversationSession>> {
        val trimmed = query.trim()
        return if (trimmed.isBlank()) {
            allSessions
        } else {
            val escaped = trimmed
                .replace("\\", "\\\\")
                .replace("%", "\\%")
                .replace("_", "\\_")
            _activeOwnerIdFlow.flatMapLatest { owner ->
                conversationDao.searchSessionsForOwner(owner, escaped)
            }
        }
    }

    suspend fun getUserProfileSync(): UserProfile {
        return withContext(Dispatchers.IO) {
            val existing = profileDao.getUserProfileSync()
            if (existing != null) {
                if (existing.ownerId != activeOwnerId && activeOwnerId == "local_user") {
                    activeOwnerId = existing.ownerId
                }
                existing
            } else {
                val default = UserProfile(ownerId = activeOwnerId)
                profileDao.insertOrUpdateProfile(default)
                default
            }
        }
    }

    suspend fun saveUserProfile(profile: UserProfile, markDirty: Boolean = true) {
        withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val targetOwner = profile.ownerId.ifBlank { activeOwnerId }
            val updated = if (markDirty && targetOwner != "local_user") {
                profile.copy(
                    ownerId = targetOwner,
                    profileUpdatedAt = maxOf(profile.profileUpdatedAt, now),
                    updatedByDeviceId = currentDeviceId
                )
            } else {
                profile.copy(ownerId = targetOwner)
            }
            profileDao.insertOrUpdateProfile(updated)
            accountSyncDao.upsertOwnerProfileSnapshot(updated.toOwnerSnapshot(targetOwner))
            if (markDirty) {
                notifyLocalMutation(targetOwner)
            }
        }
    }

    /**
     * Switches the active Room owner cleanly while persisting the outgoing owner's profile
     * snapshot and preserving device-local permissions/hardware toggles on the device.
     */
    suspend fun switchActiveOwner(
        newOwnerId: String,
        defaultDisplayName: String? = null,
        markNewAccountOnboarded: Boolean = false
    ): UserProfile = withContext(Dispatchers.IO) {
        val cleanNewOwner = newOwnerId.ifBlank { "local_user" }
        val current = getUserProfileSync()
        val outgoingOwner = current.ownerId.ifBlank { activeOwnerId }
        accountSyncDao.upsertOwnerProfileSnapshot(current.toOwnerSnapshot(outgoingOwner))

        activeOwnerId = cleanNewOwner
        val targetSnapshot = accountSyncDao.getOwnerProfileSnapshot(cleanNewOwner)
        val nextProfile = if (targetSnapshot != null) {
            current.applyOwnerSnapshotPreserveDeviceLocal(targetSnapshot).copy(
                ownerId = cleanNewOwner
            )
        } else {
            val freshDefaults = UserProfile(
                ownerId = cleanNewOwner,
                userName = defaultDisplayName?.takeIf { it.isNotBlank() } ?: "Friend",
                isOnboardingCompleted = markNewAccountOnboarded || current.isOnboardingCompleted
            )
            current.applyOwnerSnapshotPreserveDeviceLocal(freshDefaults.toOwnerSnapshot(cleanNewOwner))
        }
        profileDao.insertOrUpdateProfile(nextProfile)
        accountSyncDao.upsertOwnerProfileSnapshot(nextProfile.toOwnerSnapshot(cleanNewOwner))
        nextProfile
    }

    suspend fun getOwnerProfileSnapshot(ownerId: String): OwnerProfileSnapshot? = withContext(Dispatchers.IO) {
        accountSyncDao.getOwnerProfileSnapshot(ownerId)
    }

    suspend fun saveOwnerProfileSnapshot(snapshot: OwnerProfileSnapshot) = withContext(Dispatchers.IO) {
        accountSyncDao.upsertOwnerProfileSnapshot(snapshot)
        if (snapshot.ownerId == activeOwnerId) {
            val current = getUserProfileSync()
            profileDao.insertOrUpdateProfile(current.applyOwnerSnapshotPreserveDeviceLocal(snapshot))
        }
    }

    fun getMemoriesByLayer(layer: String): Flow<List<MemoryItem>> {
        return _activeOwnerIdFlow.flatMapLatest { owner ->
            memoryDao.getMemoriesByLayerForOwner(owner, layer)
        }
    }

    suspend fun addMemory(memory: MemoryItem): Long {
        return withContext(Dispatchers.IO) {
            val owner = memory.ownerId.ifBlank { activeOwnerId }
            val now = System.currentTimeMillis()
            val prepared = memory.copy(
                ownerId = owner,
                cloudId = memory.cloudId.ifBlank { UUID.randomUUID().toString() },
                updatedAt = maxOf(memory.updatedAt, now),
                syncStatus = if (memory.syncStatus == SyncRecordStatus.SYNCED) SyncRecordStatus.SYNCED else pendingSyncStatusFor(owner),
                updatedByDeviceId = memory.updatedByDeviceId.ifBlank { currentDeviceId }
            )
            val id = memoryDao.insertMemory(prepared)
            notifyLocalMutation(owner)
            id
        }
    }

    suspend fun updateMemory(memory: MemoryItem) {
        withContext(Dispatchers.IO) {
            val owner = memory.ownerId.ifBlank { activeOwnerId }
            val updated = memory.copy(
                ownerId = owner,
                updatedAt = System.currentTimeMillis(),
                syncStatus = pendingSyncStatusFor(owner),
                updatedByDeviceId = currentDeviceId
            )
            memoryDao.updateMemory(updated)
            notifyLocalMutation(owner)
        }
    }

    suspend fun touchMemory(id: Long) {
        withContext(Dispatchers.IO) {
            memoryDao.updateLastAccessed(id, System.currentTimeMillis())
        }
    }

    suspend fun deleteMemory(id: Long) {
        withContext(Dispatchers.IO) {
            val existing = memoryDao.getMemoryById(id) ?: return@withContext
            if (existing.ownerId == "local_user" || existing.syncStatus == SyncRecordStatus.LOCAL_ONLY) {
                memoryDao.deleteMemoryById(id)
            } else {
                memoryDao.updateMemory(
                    existing.copy(
                        isDeleted = true,
                        updatedAt = System.currentTimeMillis(),
                        syncStatus = SyncRecordStatus.PENDING_DELETE,
                        updatedByDeviceId = currentDeviceId
                    )
                )
                notifyLocalMutation(existing.ownerId)
            }
        }
    }

    suspend fun clearAllMemories() {
        withContext(Dispatchers.IO) {
            val owner = activeOwnerId
            if (owner == "local_user") {
                memoryDao.deleteMemoriesForOwner(owner)
            } else {
                val now = System.currentTimeMillis()
                memoryDao.getMemoriesForOwnerSync(owner).forEach { mem ->
                    memoryDao.updateMemory(
                        mem.copy(
                            isDeleted = true,
                            updatedAt = now,
                            syncStatus = SyncRecordStatus.PENDING_DELETE,
                            updatedByDeviceId = currentDeviceId
                        )
                    )
                }
                notifyLocalMutation(owner)
            }
        }
    }

    suspend fun insertMessage(
        sessionId: String,
        sender: String,
        text: String,
        memoryExtracted: String = "",
        isResearched: Boolean = false,
        researchSourcesJson: String = "",
        researchStatus: String = "NOT_ATTEMPTED",
        isLiveGemini: Boolean = true,
        aiDiagnosticJson: String = "",
        ownerId: String = activeOwnerId
    ): Long {
        return withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val syncState = pendingSyncStatusFor(ownerId)
            val msgId = conversationDao.insertMessage(
                ConversationMessage(
                    sessionId = sessionId,
                    sender = sender,
                    text = text,
                    timestamp = now,
                    memoryExtracted = memoryExtracted,
                    isResearched = isResearched,
                    researchSourcesJson = researchSourcesJson,
                    researchStatus = researchStatus,
                    isLiveGemini = isLiveGemini,
                    aiDiagnosticJson = aiDiagnosticJson,
                    cloudId = UUID.randomUUID().toString(),
                    ownerId = ownerId,
                    updatedAt = now,
                    syncStatus = syncState,
                    isDeleted = false,
                    updatedByDeviceId = currentDeviceId
                )
            )
            // Update session timestamp & auto-generate title if default
            val session = conversationDao.getSessionById(sessionId)
            if (session != null) {
                val updatedTitle = if (session.title == "New Conversation" && sender == "user") {
                    text.take(32)
                } else session.title
                conversationDao.insertSession(
                    session.copy(
                        title = updatedTitle,
                        lastUpdated = now,
                        ownerId = ownerId,
                        syncStatus = syncState,
                        updatedByDeviceId = currentDeviceId
                    )
                )
            }
            notifyLocalMutation(ownerId)
            msgId
        }
    }

    suspend fun createNewSession(
        title: String = "New Conversation",
        ownerId: String = activeOwnerId
    ): String {
        return withContext(Dispatchers.IO) {
            val id = UUID.randomUUID().toString()
            val session = ConversationSession(
                sessionId = id,
                title = title,
                lastUpdated = System.currentTimeMillis(),
                ownerId = ownerId,
                syncStatus = pendingSyncStatusFor(ownerId),
                isDeleted = false,
                updatedByDeviceId = currentDeviceId
            )
            conversationDao.insertSession(session)
            notifyLocalMutation(ownerId)
            id
        }
    }

    suspend fun getSessionByIdSync(sessionId: String): ConversationSession? {
        return withContext(Dispatchers.IO) {
            conversationDao.getSessionById(sessionId)
        }
    }

    suspend fun renameSession(sessionId: String, newTitle: String): Boolean {
        val cleaned = newTitle
            .replace("\n", " ")
            .replace("\r", " ")
            .trim()
            .take(120)
        if (cleaned.isBlank()) return false
        return withContext(Dispatchers.IO) {
            val existing = conversationDao.getSessionById(sessionId) ?: return@withContext false
            if (existing.isDeleted || existing.ownerId != activeOwnerId) return@withContext false
            if (existing.title == cleaned) return@withContext true
            val syncState = pendingSyncStatusFor(existing.ownerId)
            conversationDao.insertSession(
                existing.copy(
                    title = cleaned,
                    syncStatus = syncState,
                    updatedByDeviceId = currentDeviceId
                )
            )
            notifyLocalMutation(existing.ownerId)
            true
        }
    }

    suspend fun hasMessagesInSession(sessionId: String): Boolean {
        return withContext(Dispatchers.IO) {
            conversationDao.getMessagesForSessionSync(sessionId)
                .any { it.ownerId == activeOwnerId && !it.isDeleted }
        }
    }

    suspend fun deleteSession(sessionId: String) {
        withContext(Dispatchers.IO) {
            val session = conversationDao.getSessionById(sessionId)
            if (session == null || session.ownerId == "local_user" || session.syncStatus == SyncRecordStatus.LOCAL_ONLY) {
                conversationDao.deleteMessagesForSession(sessionId)
                conversationDao.deleteSession(sessionId)
            } else {
                val now = System.currentTimeMillis()
                conversationDao.getMessagesForSessionSync(sessionId).forEach { msg ->
                    conversationDao.updateMessage(
                        msg.copy(
                            isDeleted = true,
                            updatedAt = now,
                            syncStatus = SyncRecordStatus.PENDING_DELETE,
                            updatedByDeviceId = currentDeviceId
                        )
                    )
                }
                conversationDao.insertSession(
                    session.copy(
                        isDeleted = true,
                        lastUpdated = now,
                        syncStatus = SyncRecordStatus.PENDING_DELETE,
                        updatedByDeviceId = currentDeviceId
                    )
                )
                notifyLocalMutation(session.ownerId)
            }
        }
    }

    suspend fun clearCurrentSessionMessages(sessionId: String) {
        withContext(Dispatchers.IO) {
            val session = conversationDao.getSessionById(sessionId)
            if (session == null || session.ownerId == "local_user") {
                conversationDao.deleteMessagesForSession(sessionId)
            } else {
                val now = System.currentTimeMillis()
                conversationDao.getMessagesForSessionSync(sessionId).forEach { msg ->
                    conversationDao.updateMessage(
                        msg.copy(
                            isDeleted = true,
                            updatedAt = now,
                            syncStatus = SyncRecordStatus.PENDING_DELETE,
                            updatedByDeviceId = currentDeviceId
                        )
                    )
                }
                notifyLocalMutation(session.ownerId)
            }
        }
    }

    suspend fun clearAllData() {
        withContext(Dispatchers.IO) {
            val owner = activeOwnerId
            clearOwnerLocalCache(owner)
            if (owner == "local_user") {
                val reset = UserProfile(ownerId = "local_user", isOnboardingCompleted = false)
                profileDao.insertOrUpdateProfile(reset)
                accountSyncDao.upsertOwnerProfileSnapshot(reset.toOwnerSnapshot("local_user"))
            }
        }
    }

    suspend fun clearOwnerLocalCache(ownerId: String) {
        withContext(Dispatchers.IO) {
            conversationDao.deleteMessagesForOwner(ownerId)
            conversationDao.deleteSessionsForOwner(ownerId)
            memoryDao.deleteMemoriesForOwner(ownerId)
            noteDao.deleteNotesForOwner(ownerId)
            taskDao.deleteTasksForOwner(ownerId)
            timerDao.deleteTimersForOwner(ownerId)
            actionHistoryDao.deleteHistoryForOwner(ownerId)
            reminderDao.deleteRemindersForOwner(ownerId)
            followUpDao.clearFollowUpsForOwner(ownerId)
            accountSyncDao.clearConflictsForOwner(ownerId)
            accountSyncDao.deleteOwnerProfileSnapshot(ownerId)
        }
    }

    suspend fun getAllMemoriesSync(): List<MemoryItem> {
        return withContext(Dispatchers.IO) {
            memoryDao.getMemoriesForOwnerSync(activeOwnerId)
        }
    }

    suspend fun getRecentMessagesSync(sessionId: String): List<ConversationMessage> {
        return withContext(Dispatchers.IO) {
            conversationDao.getMessagesForSessionSync(sessionId)
                .filter { it.ownerId == activeOwnerId && !it.isDeleted }
        }
    }

    // Notes
    suspend fun addNote(title: String, content: String, ownerId: String = activeOwnerId): Long {
        return withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val id = noteDao.insertNote(
                UserNote(
                    title = title.ifBlank { "Untitled Note" },
                    content = content,
                    createdAt = now,
                    updatedAt = now,
                    ownerId = ownerId,
                    cloudId = UUID.randomUUID().toString(),
                    syncStatus = pendingSyncStatusFor(ownerId),
                    updatedByDeviceId = currentDeviceId
                )
            )
            notifyLocalMutation(ownerId)
            id
        }
    }

    suspend fun getAllNotesSync(): List<UserNote> {
        return withContext(Dispatchers.IO) {
            noteDao.getAllNotesSync().filter { it.ownerId == activeOwnerId && !it.isDeleted }
        }
    }

    suspend fun searchNotes(query: String, ownerId: String = activeOwnerId): List<UserNote> {
        return withContext(Dispatchers.IO) {
            if (query.isBlank()) {
                noteDao.getAllNotesSync().filter { it.ownerId == ownerId && !it.isDeleted }
            } else {
                noteDao.searchNotesSync(query.trim(), ownerId)
            }
        }
    }

    suspend fun updateNote(note: UserNote) {
        withContext(Dispatchers.IO) {
            val owner = note.ownerId.ifBlank { activeOwnerId }
            noteDao.updateNote(
                note.copy(
                    ownerId = owner,
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = pendingSyncStatusFor(owner),
                    updatedByDeviceId = currentDeviceId
                )
            )
            notifyLocalMutation(owner)
        }
    }

    suspend fun deleteNote(id: Long) {
        withContext(Dispatchers.IO) {
            val existing = noteDao.getNoteById(id) ?: return@withContext
            if (existing.ownerId == "local_user" || existing.syncStatus == SyncRecordStatus.LOCAL_ONLY) {
                noteDao.deleteNoteById(id)
            } else {
                noteDao.updateNote(
                    existing.copy(
                        isDeleted = true,
                        updatedAt = System.currentTimeMillis(),
                        syncStatus = SyncRecordStatus.PENDING_DELETE,
                        updatedByDeviceId = currentDeviceId
                    )
                )
                notifyLocalMutation(existing.ownerId)
            }
        }
    }

    suspend fun clearAllNotes() {
        withContext(Dispatchers.IO) {
            val owner = activeOwnerId
            if (owner == "local_user") {
                noteDao.deleteNotesForOwner(owner)
            } else {
                val now = System.currentTimeMillis()
                noteDao.getAllNotesRawForOwnerSync(owner).filter { !it.isDeleted }.forEach { note ->
                    noteDao.updateNote(
                        note.copy(
                            isDeleted = true,
                            updatedAt = now,
                            syncStatus = SyncRecordStatus.PENDING_DELETE,
                            updatedByDeviceId = currentDeviceId
                        )
                    )
                }
                notifyLocalMutation(owner)
            }
        }
    }

    // Tasks
    suspend fun addTask(
        title: String,
        dueTimeEpochMillis: Long? = null,
        ownerId: String = activeOwnerId
    ): Long {
        return withContext(Dispatchers.IO) {
            val now = System.currentTimeMillis()
            val id = taskDao.insertTask(
                UserTask(
                    title = title,
                    dueTimeEpochMillis = dueTimeEpochMillis,
                    createdAt = now,
                    updatedAt = now,
                    ownerId = ownerId,
                    cloudId = UUID.randomUUID().toString(),
                    syncStatus = pendingSyncStatusFor(ownerId),
                    updatedByDeviceId = currentDeviceId
                )
            )
            notifyLocalMutation(ownerId)
            id
        }
    }

    suspend fun getAllTasksSync(): List<UserTask> {
        return withContext(Dispatchers.IO) {
            taskDao.getAllTasksSync().filter { it.ownerId == activeOwnerId && !it.isDeleted }
        }
    }

    suspend fun updateTask(task: UserTask) {
        withContext(Dispatchers.IO) {
            val owner = task.ownerId.ifBlank { activeOwnerId }
            taskDao.updateTask(
                task.copy(
                    ownerId = owner,
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = pendingSyncStatusFor(owner),
                    updatedByDeviceId = currentDeviceId
                )
            )
            notifyLocalMutation(owner)
        }
    }

    suspend fun updateTaskStatus(id: Long, completed: Boolean) {
        withContext(Dispatchers.IO) {
            val existing = taskDao.getTaskById(id) ?: return@withContext
            taskDao.updateTask(
                existing.copy(
                    isCompleted = completed,
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = pendingSyncStatusFor(existing.ownerId),
                    updatedByDeviceId = currentDeviceId
                )
            )
            notifyLocalMutation(existing.ownerId)
        }
    }

    suspend fun updateTaskDeadline(id: Long, dueTimeEpochMillis: Long?) {
        withContext(Dispatchers.IO) {
            val existing = taskDao.getTaskById(id) ?: return@withContext
            taskDao.updateTask(
                existing.copy(
                    dueTimeEpochMillis = dueTimeEpochMillis,
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = pendingSyncStatusFor(existing.ownerId),
                    updatedByDeviceId = currentDeviceId
                )
            )
            notifyLocalMutation(existing.ownerId)
        }
    }

    suspend fun deleteTask(id: Long) {
        withContext(Dispatchers.IO) {
            val existing = taskDao.getTaskById(id) ?: return@withContext
            if (existing.ownerId == "local_user" || existing.syncStatus == SyncRecordStatus.LOCAL_ONLY) {
                taskDao.deleteTaskById(id)
            } else {
                taskDao.updateTask(
                    existing.copy(
                        isDeleted = true,
                        updatedAt = System.currentTimeMillis(),
                        syncStatus = SyncRecordStatus.PENDING_DELETE,
                        updatedByDeviceId = currentDeviceId
                    )
                )
                notifyLocalMutation(existing.ownerId)
            }
        }
    }

    suspend fun clearAllTasks() {
        withContext(Dispatchers.IO) {
            val owner = activeOwnerId
            if (owner == "local_user") {
                taskDao.deleteTasksForOwner(owner)
            } else {
                val now = System.currentTimeMillis()
                taskDao.getAllTasksRawForOwnerSync(owner).filter { !it.isDeleted }.forEach { task ->
                    taskDao.updateTask(
                        task.copy(
                            isDeleted = true,
                            updatedAt = now,
                            syncStatus = SyncRecordStatus.PENDING_DELETE,
                            updatedByDeviceId = currentDeviceId
                        )
                    )
                }
                notifyLocalMutation(owner)
            }
        }
    }

    // Timers
    suspend fun addTimer(
        label: String,
        durationMillis: Long,
        startedAtEpochMillis: Long = System.currentTimeMillis(),
        ownerId: String = activeOwnerId
    ): Long {
        return withContext(Dispatchers.IO) {
            timerDao.insertTimer(
                ActiveTimer(
                    label = label.ifBlank { "Yuzin Timer" },
                    durationMillis = durationMillis,
                    startedAtEpochMillis = startedAtEpochMillis,
                    endTimeEpochMillis = startedAtEpochMillis + durationMillis,
                    status = "RUNNING",
                    ownerId = ownerId
                )
            )
        }
    }

    suspend fun getRunningTimersSync(): List<ActiveTimer> {
        return withContext(Dispatchers.IO) {
            timerDao.getRunningTimersSync().filter { it.ownerId == activeOwnerId }
        }
    }

    suspend fun getTimersForOwnerSync(ownerId: String = activeOwnerId): List<ActiveTimer> {
        return withContext(Dispatchers.IO) {
            timerDao.getTimersForOwnerSync(ownerId)
        }
    }

    suspend fun getTimerById(id: Long): ActiveTimer? {
        return withContext(Dispatchers.IO) {
            timerDao.getTimerById(id)
        }
    }

    suspend fun updateTimer(timer: ActiveTimer) {
        withContext(Dispatchers.IO) {
            timerDao.updateTimer(timer)
        }
    }

    suspend fun updateTimerStatus(id: Long, status: String) {
        withContext(Dispatchers.IO) {
            timerDao.updateTimerStatus(id, status)
        }
    }

    suspend fun deleteTimer(id: Long) {
        withContext(Dispatchers.IO) {
            timerDao.deleteTimerById(id)
        }
    }

    suspend fun clearAllTimers() {
        withContext(Dispatchers.IO) {
            timerDao.deleteTimersForOwner(activeOwnerId)
        }
    }

    // Action History
    suspend fun recordAction(item: ActionHistoryItem) {
        withContext(Dispatchers.IO) {
            actionHistoryDao.insertHistory(item.copy(ownerId = item.ownerId.ifBlank { activeOwnerId }))
        }
    }

    suspend fun updateActionStatus(id: String, status: String, resultMessage: String) {
        withContext(Dispatchers.IO) {
            actionHistoryDao.updateStatus(id, status, resultMessage)
        }
    }

    suspend fun deleteAction(id: String) {
        withContext(Dispatchers.IO) {
            actionHistoryDao.deleteHistoryById(id)
        }
    }

    suspend fun clearActionHistory() {
        withContext(Dispatchers.IO) {
            actionHistoryDao.deleteHistoryForOwner(activeOwnerId)
        }
    }

    // Scheduled Reminders
    suspend fun addReminder(
        title: String,
        dueTimeEpochMillis: Long,
        description: String = "",
        recurrenceRule: String = "NONE",
        category: String = "GENERAL",
        ownerId: String = activeOwnerId,
        contactLookupUri: String? = null,
        contactDisplayName: String? = null,
        contactPhoneNumber: String? = null
    ): Long {
        return withContext(Dispatchers.IO) {
            val duplicate = reminderDao.findDuplicate(title, dueTimeEpochMillis, ownerId)
            if (duplicate != null && duplicate.ownerId == ownerId) {
                return@withContext duplicate.id
            }
            val now = System.currentTimeMillis()
            val id = reminderDao.insertReminder(
                ScheduledReminder(
                    title = title,
                    dueTimeEpochMillis = dueTimeEpochMillis,
                    description = description,
                    recurrenceRule = recurrenceRule,
                    category = category,
                    createdAt = now,
                    ownerId = ownerId,
                    contactLookupUri = contactLookupUri,
                    contactDisplayName = contactDisplayName,
                    contactPhoneNumber = contactPhoneNumber,
                    cloudId = UUID.randomUUID().toString(),
                    updatedAt = now,
                    syncStatus = pendingSyncStatusFor(ownerId),
                    updatedByDeviceId = currentDeviceId
                )
            )
            notifyLocalMutation(ownerId)
            id
        }
    }

    suspend fun updateReminderContact(
        reminderId: Long,
        contactLookupUri: String?,
        contactDisplayName: String?,
        contactPhoneNumber: String?
    ) {
        withContext(Dispatchers.IO) {
            val existing = reminderDao.getReminderById(reminderId) ?: return@withContext
            reminderDao.updateReminder(
                existing.copy(
                    contactLookupUri = contactLookupUri,
                    contactDisplayName = contactDisplayName,
                    contactPhoneNumber = contactPhoneNumber,
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = pendingSyncStatusFor(existing.ownerId),
                    updatedByDeviceId = currentDeviceId
                )
            )
            notifyLocalMutation(existing.ownerId)
        }
    }

    suspend fun updateReminder(reminder: ScheduledReminder) {
        withContext(Dispatchers.IO) {
            val owner = reminder.ownerId.ifBlank { activeOwnerId }
            reminderDao.updateReminder(
                reminder.copy(
                    ownerId = owner,
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = pendingSyncStatusFor(owner),
                    updatedByDeviceId = currentDeviceId
                )
            )
            notifyLocalMutation(owner)
        }
    }

    suspend fun markReminderCompleted(id: Long) {
        withContext(Dispatchers.IO) {
            val existing = reminderDao.getReminderById(id) ?: return@withContext
            reminderDao.updateReminder(
                existing.copy(
                    isCompleted = true,
                    status = "COMPLETED",
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = pendingSyncStatusFor(existing.ownerId),
                    updatedByDeviceId = currentDeviceId
                )
            )
            notifyLocalMutation(existing.ownerId)
        }
    }

    suspend fun cancelReminder(id: Long) {
        withContext(Dispatchers.IO) {
            val existing = reminderDao.getReminderById(id) ?: return@withContext
            reminderDao.updateReminder(
                existing.copy(
                    isCompleted = true,
                    status = "CANCELLED",
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = pendingSyncStatusFor(existing.ownerId),
                    updatedByDeviceId = currentDeviceId
                )
            )
            notifyLocalMutation(existing.ownerId)
        }
    }

    suspend fun snoozeReminder(id: Long, snoozeMinutes: Int = 15, baseTimeMillis: Long = System.currentTimeMillis()) {
        withContext(Dispatchers.IO) {
            val existing = reminderDao.getReminderById(id) ?: return@withContext
            val snoozeUntil = baseTimeMillis + (snoozeMinutes * 60 * 1000L)
            reminderDao.updateReminder(
                existing.copy(
                    isSnoozed = true,
                    snoozeCount = existing.snoozeCount + 1,
                    snoozeUntilEpochMillis = snoozeUntil,
                    status = "SNOOZED",
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = pendingSyncStatusFor(existing.ownerId),
                    updatedByDeviceId = currentDeviceId
                )
            )
            notifyLocalMutation(existing.ownerId)
        }
    }

    suspend fun markReminderDelivered(id: Long, time: Long = System.currentTimeMillis()) {
        withContext(Dispatchers.IO) {
            val existing = reminderDao.getReminderById(id) ?: return@withContext
            reminderDao.updateReminder(
                existing.copy(
                    deliveredAt = time,
                    deliveredByDeviceId = currentDeviceId,
                    status = "DELIVERED",
                    updatedAt = time,
                    syncStatus = pendingSyncStatusFor(existing.ownerId),
                    updatedByDeviceId = currentDeviceId
                )
            )
            notifyLocalMutation(existing.ownerId)
        }
    }

    suspend fun deleteReminder(id: Long) {
        withContext(Dispatchers.IO) {
            val existing = reminderDao.getReminderById(id) ?: return@withContext
            if (existing.ownerId == "local_user" || existing.syncStatus == SyncRecordStatus.LOCAL_ONLY) {
                reminderDao.deleteReminderById(id)
            } else {
                reminderDao.updateReminder(
                    existing.copy(
                        isDeleted = true,
                        updatedAt = System.currentTimeMillis(),
                        syncStatus = SyncRecordStatus.PENDING_DELETE,
                        updatedByDeviceId = currentDeviceId
                    )
                )
                notifyLocalMutation(existing.ownerId)
            }
        }
    }

    suspend fun clearAllReminders() {
        withContext(Dispatchers.IO) {
            val owner = activeOwnerId
            if (owner == "local_user") {
                reminderDao.deleteRemindersForOwner(owner)
            } else {
                val now = System.currentTimeMillis()
                reminderDao.getAllRemindersRawForOwnerSync(owner).filter { !it.isDeleted }.forEach { rem ->
                    reminderDao.updateReminder(
                        rem.copy(
                            isDeleted = true,
                            updatedAt = now,
                            syncStatus = SyncRecordStatus.PENDING_DELETE,
                            updatedByDeviceId = currentDeviceId
                        )
                    )
                }
                notifyLocalMutation(owner)
            }
        }
    }

    suspend fun getAllRemindersSync(): List<ScheduledReminder> {
        return withContext(Dispatchers.IO) {
            reminderDao.getAllRemindersSync().filter { it.ownerId == activeOwnerId && !it.isDeleted }
        }
    }

    suspend fun getActiveRemindersSync(): List<ScheduledReminder> {
        return withContext(Dispatchers.IO) {
            reminderDao.getActiveRemindersSync().filter {
                it.ownerId == activeOwnerId && !it.isDeleted && it.deliveredAt == null && it.status != "DELIVERED"
            }
        }
    }

    suspend fun getReminderById(id: Long): ScheduledReminder? {
        return withContext(Dispatchers.IO) {
            reminderDao.getReminderById(id)
        }
    }

    // Proactive Follow-Ups
    suspend fun addFollowUp(
        title: String,
        contextSnippet: String = "",
        category: String = "GENERAL",
        suggestedTimeEpochMillis: Long? = null,
        sourceSessionId: String = "",
        isUserApproved: Boolean = false,
        ownerId: String = activeOwnerId
    ): FollowUpSaveResult = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim().ifBlank { "Follow-up" }
        val normalizedKey = ProactiveFollowUpEngine.normalizeKey(cleanTitle).ifBlank { cleanTitle.lowercase() }
        val existingForOwner = followUpDao.getFollowUpsForOwnerSync(ownerId)
        val remindersForOwner = reminderDao.getActiveRemindersSync().filter { it.ownerId == ownerId && !it.isDeleted }
        val tasksForOwner = taskDao.getAllTasksSync().filter { it.ownerId == ownerId && !it.isDeleted }

        val duplicate = ProactiveFollowUpEngine.findDuplicate(
            candidateKey = normalizedKey,
            candidateTitle = cleanTitle,
            existingFollowUps = existingForOwner,
            existingReminders = remindersForOwner,
            existingTasks = tasksForOwner,
            ownerId = ownerId
        )
        if (duplicate != null) {
            return@withContext FollowUpSaveResult(
                id = duplicate.id,
                isDuplicate = true,
                item = duplicate
            )
        }

        val now = System.currentTimeMillis()
        val syncState = if (isUserApproved) pendingSyncStatusFor(ownerId) else SyncRecordStatus.LOCAL_ONLY
        val item = ProactiveFollowUp(
            title = cleanTitle,
            normalizedKey = normalizedKey,
            contextSnippet = contextSnippet.take(180),
            category = category,
            suggestedTimeEpochMillis = suggestedTimeEpochMillis,
            sourceSessionId = sourceSessionId,
            sourceTurnTimestamp = now,
            status = if (isUserApproved) "APPROVED" else "SUGGESTED",
            isUserApproved = isUserApproved,
            createdAt = now,
            updatedAt = now,
            ownerId = ownerId,
            cloudId = UUID.randomUUID().toString(),
            syncStatus = syncState,
            updatedByDeviceId = currentDeviceId
        )
        val newId = followUpDao.insertFollowUp(item)
        if (isUserApproved) {
            notifyLocalMutation(ownerId)
        }
        FollowUpSaveResult(
            id = newId,
            isDuplicate = false,
            item = item.copy(id = newId)
        )
    }

    suspend fun getFollowUpById(id: Long): ProactiveFollowUp? = withContext(Dispatchers.IO) {
        followUpDao.getFollowUpById(id)
    }

    suspend fun getFollowUpsSync(ownerId: String = activeOwnerId): List<ProactiveFollowUp> = withContext(Dispatchers.IO) {
        followUpDao.getFollowUpsForOwnerSync(ownerId)
    }

    suspend fun getOpenFollowUpsSync(ownerId: String = activeOwnerId): List<ProactiveFollowUp> = withContext(Dispatchers.IO) {
        followUpDao.getOpenFollowUpsForOwnerSync(ownerId)
    }

    suspend fun approveFollowUp(
        id: Long,
        scheduledTimeEpochMillis: Long? = null
    ) = withContext(Dispatchers.IO) {
        val existing = followUpDao.getFollowUpById(id) ?: return@withContext
        followUpDao.updateFollowUp(
            existing.copy(
                status = "APPROVED",
                isUserApproved = true,
                suggestedTimeEpochMillis = scheduledTimeEpochMillis ?: existing.suggestedTimeEpochMillis,
                snoozeUntilEpochMillis = null,
                updatedAt = System.currentTimeMillis(),
                syncStatus = pendingSyncStatusFor(existing.ownerId),
                updatedByDeviceId = currentDeviceId
            )
        )
        notifyLocalMutation(existing.ownerId)
    }

    suspend fun completeFollowUp(id: Long) = withContext(Dispatchers.IO) {
        val existing = followUpDao.getFollowUpById(id) ?: return@withContext
        followUpDao.updateFollowUp(
            existing.copy(
                status = "COMPLETED",
                updatedAt = System.currentTimeMillis(),
                syncStatus = pendingSyncStatusFor(existing.ownerId),
                updatedByDeviceId = currentDeviceId
            )
        )
        notifyLocalMutation(existing.ownerId)
    }

    suspend fun postponeFollowUp(
        id: Long,
        postponeUntilEpochMillis: Long
    ) = withContext(Dispatchers.IO) {
        val existing = followUpDao.getFollowUpById(id) ?: return@withContext
        followUpDao.updateFollowUp(
            existing.copy(
                status = "SNOOZED",
                isUserApproved = true,
                snoozeUntilEpochMillis = postponeUntilEpochMillis,
                updatedAt = System.currentTimeMillis(),
                syncStatus = pendingSyncStatusFor(existing.ownerId),
                updatedByDeviceId = currentDeviceId
            )
        )
        notifyLocalMutation(existing.ownerId)
    }

    suspend fun dismissFollowUp(id: Long) = withContext(Dispatchers.IO) {
        val existing = followUpDao.getFollowUpById(id) ?: return@withContext
        followUpDao.updateFollowUp(
            existing.copy(
                status = "DISMISSED",
                updatedAt = System.currentTimeMillis(),
                syncStatus = if (existing.isUserApproved) pendingSyncStatusFor(existing.ownerId) else existing.syncStatus,
                updatedByDeviceId = currentDeviceId
            )
        )
        if (existing.isUserApproved) notifyLocalMutation(existing.ownerId)
    }

    suspend fun markFollowUpFollowedUp(id: Long, timestamp: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        val existing = followUpDao.getFollowUpById(id) ?: return@withContext
        followUpDao.updateFollowUp(
            existing.copy(
                followUpAttempts = existing.followUpAttempts + 1,
                lastFollowedUpAt = timestamp,
                notificationDeliveredAt = timestamp,
                updatedAt = timestamp,
                syncStatus = if (existing.isUserApproved) pendingSyncStatusFor(existing.ownerId) else existing.syncStatus,
                updatedByDeviceId = currentDeviceId
            )
        )
        if (existing.isUserApproved) notifyLocalMutation(existing.ownerId)
    }

    suspend fun markFollowUpConvertedToReminder(followUpId: Long, reminderId: Long) = withContext(Dispatchers.IO) {
        val existing = followUpDao.getFollowUpById(followUpId) ?: return@withContext
        followUpDao.updateFollowUp(
            existing.copy(
                status = "CONVERTED_REMINDER",
                isUserApproved = true,
                convertedReminderId = reminderId,
                updatedAt = System.currentTimeMillis(),
                syncStatus = pendingSyncStatusFor(existing.ownerId),
                updatedByDeviceId = currentDeviceId
            )
        )
        notifyLocalMutation(existing.ownerId)
    }

    suspend fun markFollowUpConvertedToTask(followUpId: Long, taskId: Long) = withContext(Dispatchers.IO) {
        val existing = followUpDao.getFollowUpById(followUpId) ?: return@withContext
        followUpDao.updateFollowUp(
            existing.copy(
                status = "CONVERTED_TASK",
                isUserApproved = true,
                convertedTaskId = taskId,
                updatedAt = System.currentTimeMillis(),
                syncStatus = pendingSyncStatusFor(existing.ownerId),
                updatedByDeviceId = currentDeviceId
            )
        )
        notifyLocalMutation(existing.ownerId)
    }

    suspend fun deleteFollowUp(id: Long) = withContext(Dispatchers.IO) {
        val existing = followUpDao.getFollowUpById(id) ?: return@withContext
        if (existing.ownerId == "local_user" || existing.syncStatus == SyncRecordStatus.LOCAL_ONLY) {
            followUpDao.deleteFollowUpById(id)
        } else {
            followUpDao.updateFollowUp(
                existing.copy(
                    isDeleted = true,
                    updatedAt = System.currentTimeMillis(),
                    syncStatus = SyncRecordStatus.PENDING_DELETE,
                    updatedByDeviceId = currentDeviceId
                )
            )
            notifyLocalMutation(existing.ownerId)
        }
    }

    suspend fun clearFollowUps(ownerId: String = activeOwnerId) = withContext(Dispatchers.IO) {
        if (ownerId == "local_user") {
            followUpDao.clearFollowUpsForOwner(ownerId)
        } else {
            val now = System.currentTimeMillis()
            followUpDao.getAllFollowUpsRawForOwnerSync(ownerId).filter { !it.isDeleted }.forEach { fu ->
                followUpDao.updateFollowUp(
                    fu.copy(
                        isDeleted = true,
                        updatedAt = now,
                        syncStatus = SyncRecordStatus.PENDING_DELETE,
                        updatedByDeviceId = currentDeviceId
                    )
                )
            }
            notifyLocalMutation(ownerId)
        }
    }

    // --- Cloud Sync & Guest-to-Account Migration Data Helpers ---

    suspend fun getGuestDataSnapshot(): GuestDataSnapshot = withContext(Dispatchers.IO) {
        val guestOwner = "local_user"
        val profileSnapshot = accountSyncDao.getOwnerProfileSnapshot(guestOwner)
            ?: getUserProfileSync().takeIf { it.ownerId == guestOwner }?.toOwnerSnapshot(guestOwner)
        GuestDataSnapshot(
            profileSnapshot = profileSnapshot,
            sessions = conversationDao.getSessionsForOwnerSync(guestOwner),
            messages = conversationDao.getMessagesForOwnerSync(guestOwner),
            memories = memoryDao.getMemoriesForOwnerSync(guestOwner),
            notes = noteDao.getAllNotesSync().filter { it.ownerId == guestOwner && !it.isDeleted },
            tasks = taskDao.getAllTasksSync().filter { it.ownerId == guestOwner && !it.isDeleted },
            reminders = reminderDao.getAllRemindersSync().filter { it.ownerId == guestOwner && !it.isDeleted },
            followUps = followUpDao.getFollowUpsForOwnerSync(guestOwner)
        )
    }

    /**
     * Copies eligible non-duplicate guest ("local_user") data into [targetUid] inside a Room
     * transaction, preserving timestamps and relationships (sessions->messages, reminders/tasks).
     * Idempotent: running twice for the same [targetUid] never creates duplicate copies.
     */
    suspend fun migrateGuestDataToOwner(
        targetUid: String,
        strategy: MigrationStrategy,
        deviceId: String,
        remoteContext: MigrationRemoteContext? = null
    ): Int = withContext(Dispatchers.IO) {
        if (strategy == MigrationStrategy.KEEP_CLOUD_ONLY_KEEP_LOCAL_GUEST ||
            strategy == MigrationStrategy.DECIDE_LATER
        ) {
            return@withContext 0
        }

        val guest = getGuestDataSnapshot()
        var migratedCount = 0

        database.withTransaction {
            val existingSessions = conversationDao.getSessionsForOwnerSync(targetUid).associateBy { it.sessionId }.toMutableMap()
            val remoteSessions = remoteContext?.sessions.orEmpty()
            val existingMessages = conversationDao.getMessagesForOwnerSync(targetUid) + remoteContext?.messages.orEmpty()
            val existingMemories = memoryDao.getMemoriesForOwnerSync(targetUid) + remoteContext?.memories.orEmpty()
            val existingNotes = noteDao.getAllNotesSync().filter { it.ownerId == targetUid && !it.isDeleted } + remoteContext?.notes.orEmpty()
            val localTasks = taskDao.getAllTasksSync().filter { it.ownerId == targetUid && !it.isDeleted }
            val remoteTasks = remoteContext?.tasks.orEmpty()
            val localReminders = reminderDao.getAllRemindersSync().filter { it.ownerId == targetUid && !it.isDeleted }
            val remoteReminders = remoteContext?.reminders.orEmpty()
            val existingFollowUps = followUpDao.getFollowUpsForOwnerSync(targetUid) + remoteContext?.followUps.orEmpty()

            // 1. Sessions (map deterministic target sessionId to avoid PK collisions while remaining idempotent)
            val sessionMap = mutableMapOf<String, String>()
            for (s in guest.sessions) {
                val mappedSessionId = "guest_${targetUid.take(8)}_${s.sessionId}"
                sessionMap[s.sessionId] = mappedSessionId
                val allKnownSessions = existingSessions.values + remoteSessions
                if (!existingSessions.containsKey(mappedSessionId) &&
                    remoteSessions.none { it.sessionId == mappedSessionId } &&
                    allKnownSessions.none { it.title == s.title && kotlin.math.abs(it.lastUpdated - s.lastUpdated) < 2000L }
                ) {
                    val cloned = s.copy(
                        sessionId = mappedSessionId,
                        ownerId = targetUid,
                        syncStatus = SyncRecordStatus.PENDING_UPLOAD,
                        updatedByDeviceId = deviceId
                    )
                    conversationDao.insertSession(cloned)
                    existingSessions[mappedSessionId] = cloned
                    migratedCount++
                }
            }

            // 2. Messages (linked to migrated sessions, deduplicated by cloudId or session+sender+timestamp+text)
            for (m in guest.messages) {
                val targetSess = sessionMap[m.sessionId] ?: m.sessionId
                val dup = existingMessages.any {
                    it.cloudId == m.cloudId ||
                        (it.sessionId == targetSess && it.sender == m.sender && it.text == m.text && kotlin.math.abs(it.timestamp - m.timestamp) < 2000L)
                }
                if (!dup) {
                    conversationDao.insertMessage(
                        m.copy(
                            id = 0,
                            sessionId = targetSess,
                            ownerId = targetUid,
                            syncStatus = SyncRecordStatus.PENDING_UPLOAD,
                            updatedByDeviceId = deviceId
                        )
                    )
                    migratedCount++
                }
            }

            // 3. Memories
            for (mem in guest.memories) {
                val dup = existingMemories.any {
                    it.cloudId == mem.cloudId ||
                        (it.content.trim().equals(mem.content.trim(), ignoreCase = true) && it.category.equals(mem.category, ignoreCase = true))
                }
                if (!dup) {
                    memoryDao.insertMemory(
                        mem.copy(
                            id = 0,
                            ownerId = targetUid,
                            syncStatus = SyncRecordStatus.PENDING_UPLOAD,
                            updatedByDeviceId = deviceId
                        )
                    )
                    migratedCount++
                }
            }

            // 4. Notes
            for (note in guest.notes) {
                val dup = existingNotes.any {
                    it.cloudId == note.cloudId ||
                        (it.title.trim().equals(note.title.trim(), ignoreCase = true) && it.content.trim() == note.content.trim())
                }
                if (!dup) {
                    noteDao.insertNote(
                        note.copy(
                            id = 0,
                            ownerId = targetUid,
                            syncStatus = SyncRecordStatus.PENDING_UPLOAD,
                            updatedByDeviceId = deviceId
                        )
                    )
                    migratedCount++
                }
            }

            // 5. Tasks (map old task id -> new task id for follow-up relationship preservation)
            val taskIdMap = mutableMapOf<Long, Long>()
            for (task in guest.tasks) {
                val localMatch = localTasks.firstOrNull {
                    it.cloudId == task.cloudId ||
                        (it.title.trim().equals(task.title.trim(), ignoreCase = true) && it.dueTimeEpochMillis == task.dueTimeEpochMillis)
                }
                val remoteMatch = remoteTasks.any {
                    it.cloudId == task.cloudId ||
                        (it.title.trim().equals(task.title.trim(), ignoreCase = true) && it.dueTimeEpochMillis == task.dueTimeEpochMillis)
                }
                if (localMatch != null) {
                    taskIdMap[task.id] = localMatch.id
                } else if (!remoteMatch) {
                    val newTaskId = taskDao.insertTask(
                        task.copy(
                            id = 0,
                            ownerId = targetUid,
                            syncStatus = SyncRecordStatus.PENDING_UPLOAD,
                            updatedByDeviceId = deviceId
                        )
                    )
                    taskIdMap[task.id] = newTaskId
                    migratedCount++
                }
            }

            // 6. Reminders (map old reminder id -> new reminder id)
            val reminderIdMap = mutableMapOf<Long, Long>()
            for (rem in guest.reminders) {
                val localMatch = localReminders.firstOrNull {
                    it.cloudId == rem.cloudId ||
                        (it.title.trim().equals(rem.title.trim(), ignoreCase = true) && kotlin.math.abs(it.dueTimeEpochMillis - rem.dueTimeEpochMillis) < 60_000L)
                }
                val remoteMatch = remoteReminders.any {
                    it.cloudId == rem.cloudId ||
                        (it.title.trim().equals(rem.title.trim(), ignoreCase = true) && kotlin.math.abs(it.dueTimeEpochMillis - rem.dueTimeEpochMillis) < 60_000L)
                }
                if (localMatch != null) {
                    reminderIdMap[rem.id] = localMatch.id
                } else if (!remoteMatch) {
                    val newRemId = reminderDao.insertReminder(
                        rem.copy(
                            id = 0,
                            ownerId = targetUid,
                            syncStatus = SyncRecordStatus.PENDING_UPLOAD,
                            updatedByDeviceId = deviceId
                        )
                    )
                    reminderIdMap[rem.id] = newRemId
                    migratedCount++
                }
            }

            // 7. Proactive Follow-ups (preserving sourceSessionId, convertedReminderId, convertedTaskId)
            for (fu in guest.followUps) {
                val dup = existingFollowUps.any {
                    it.cloudId == fu.cloudId ||
                        (it.normalizedKey == fu.normalizedKey && it.status == fu.status)
                }
                if (!dup) {
                    followUpDao.insertFollowUp(
                        fu.copy(
                            id = 0,
                            ownerId = targetUid,
                            sourceSessionId = sessionMap[fu.sourceSessionId] ?: fu.sourceSessionId,
                            convertedReminderId = fu.convertedReminderId?.let { reminderIdMap[it] ?: it },
                            convertedTaskId = fu.convertedTaskId?.let { taskIdMap[it] ?: it },
                            syncStatus = if (fu.isUserApproved) SyncRecordStatus.PENDING_UPLOAD else SyncRecordStatus.LOCAL_ONLY,
                            updatedByDeviceId = deviceId
                        )
                    )
                    migratedCount++
                }
            }

            // 8. Profile merge choice
            val guestSnap = guest.profileSnapshot
            if (guestSnap != null) {
                accountSyncDao.upsertOwnerProfileSnapshot(guestSnap.copy(migratedGuestToUid = targetUid))
                if (strategy == MigrationStrategy.MERGE_USE_LOCAL_PROFILE) {
                    val updatedTarget = guestSnap.copy(
                        ownerId = targetUid,
                        profileUpdatedAt = maxOf(guestSnap.profileUpdatedAt, System.currentTimeMillis()),
                        updatedByDeviceId = deviceId,
                        migratedGuestToUid = ""
                    )
                    accountSyncDao.upsertOwnerProfileSnapshot(updatedTarget)
                    if (activeOwnerId == targetUid) {
                        val activeProfile = getUserProfileSync()
                        profileDao.insertOrUpdateProfile(activeProfile.applyOwnerSnapshotPreserveDeviceLocal(updatedTarget))
                    }
                }
            }
        }

        if (migratedCount > 0 || strategy == MigrationStrategy.MERGE_USE_LOCAL_PROFILE) {
            notifyLocalMutation(targetUid)
        }
        migratedCount
    }

    // Raw owner sync helpers for CloudSyncEngine
    suspend fun getSessionsRawSync(ownerId: String): List<ConversationSession> = withContext(Dispatchers.IO) {
        conversationDao.getAllSessionsRawForOwnerSync(ownerId)
    }

    suspend fun getMessagesRawSync(ownerId: String): List<ConversationMessage> = withContext(Dispatchers.IO) {
        conversationDao.getAllMessagesRawForOwnerSync(ownerId)
    }

    suspend fun getMemoriesRawSync(ownerId: String): List<MemoryItem> = withContext(Dispatchers.IO) {
        memoryDao.getAllMemoriesRawForOwnerSync(ownerId)
    }

    suspend fun getNotesRawSync(ownerId: String): List<UserNote> = withContext(Dispatchers.IO) {
        noteDao.getAllNotesRawForOwnerSync(ownerId)
    }

    suspend fun getTasksRawSync(ownerId: String): List<UserTask> = withContext(Dispatchers.IO) {
        taskDao.getAllTasksRawForOwnerSync(ownerId)
    }

    suspend fun getRemindersRawSync(ownerId: String): List<ScheduledReminder> = withContext(Dispatchers.IO) {
        reminderDao.getAllRemindersRawForOwnerSync(ownerId)
    }

    suspend fun getFollowUpsRawSync(ownerId: String): List<ProactiveFollowUp> = withContext(Dispatchers.IO) {
        followUpDao.getAllFollowUpsRawForOwnerSync(ownerId)
    }

    suspend fun upsertSyncedSession(session: ConversationSession) = withContext(Dispatchers.IO) {
        conversationDao.insertSession(session)
    }

    suspend fun upsertSyncedMessage(message: ConversationMessage) = withContext(Dispatchers.IO) {
        val existing = conversationDao.getMessageByCloudId(message.ownerId, message.cloudId)
        conversationDao.insertMessage(if (existing != null) message.copy(id = existing.id) else message)
    }

    suspend fun upsertSyncedMemory(memory: MemoryItem) = withContext(Dispatchers.IO) {
        val existing = memoryDao.getMemoryByCloudId(memory.ownerId, memory.cloudId)
        memoryDao.insertMemory(if (existing != null) memory.copy(id = existing.id) else memory)
    }

    suspend fun upsertSyncedNote(note: UserNote) = withContext(Dispatchers.IO) {
        val existing = noteDao.getNoteByCloudId(note.ownerId, note.cloudId)
        noteDao.insertNote(if (existing != null) note.copy(id = existing.id) else note)
    }

    suspend fun upsertSyncedTask(task: UserTask) = withContext(Dispatchers.IO) {
        val existing = taskDao.getTaskByCloudId(task.ownerId, task.cloudId)
        taskDao.insertTask(if (existing != null) task.copy(id = existing.id) else task)
    }

    suspend fun upsertSyncedReminder(reminder: ScheduledReminder) = withContext(Dispatchers.IO) {
        val existing = reminderDao.getReminderByCloudId(reminder.ownerId, reminder.cloudId)
        reminderDao.insertReminder(if (existing != null) reminder.copy(id = existing.id) else reminder)
    }

    suspend fun upsertSyncedFollowUp(followUp: ProactiveFollowUp) = withContext(Dispatchers.IO) {
        val existing = followUpDao.getFollowUpByCloudId(followUp.ownerId, followUp.cloudId)
        followUpDao.insertFollowUp(if (existing != null) followUp.copy(id = existing.id) else followUp)
    }

    suspend fun getPendingUploadCount(ownerId: String): Int = withContext(Dispatchers.IO) {
        if (ownerId == "local_user") return@withContext 0
        var count = 0
        count += conversationDao.getAllSessionsRawForOwnerSync(ownerId)
            .count { it.syncStatus == SyncRecordStatus.PENDING_UPLOAD || it.syncStatus == SyncRecordStatus.PENDING_DELETE }
        count += conversationDao.getAllMessagesRawForOwnerSync(ownerId)
            .count { it.syncStatus == SyncRecordStatus.PENDING_UPLOAD || it.syncStatus == SyncRecordStatus.PENDING_DELETE }
        count += memoryDao.getAllMemoriesRawForOwnerSync(ownerId)
            .count { it.syncStatus == SyncRecordStatus.PENDING_UPLOAD || it.syncStatus == SyncRecordStatus.PENDING_DELETE }
        count += noteDao.getAllNotesRawForOwnerSync(ownerId)
            .count { it.syncStatus == SyncRecordStatus.PENDING_UPLOAD || it.syncStatus == SyncRecordStatus.PENDING_DELETE }
        count += taskDao.getAllTasksRawForOwnerSync(ownerId)
            .count { it.syncStatus == SyncRecordStatus.PENDING_UPLOAD || it.syncStatus == SyncRecordStatus.PENDING_DELETE }
        count += reminderDao.getAllRemindersRawForOwnerSync(ownerId)
            .count { it.syncStatus == SyncRecordStatus.PENDING_UPLOAD || it.syncStatus == SyncRecordStatus.PENDING_DELETE }
        count += followUpDao.getAllFollowUpsRawForOwnerSync(ownerId)
            .count { it.isUserApproved && (it.syncStatus == SyncRecordStatus.PENDING_UPLOAD || it.syncStatus == SyncRecordStatus.PENDING_DELETE) }
        count
    }

    suspend fun getConflictsSync(ownerId: String = activeOwnerId): List<SyncConflictEntity> = withContext(Dispatchers.IO) {
        accountSyncDao.getConflictsForOwnerSync(ownerId)
    }

    suspend fun upsertConflict(conflict: SyncConflictEntity) = withContext(Dispatchers.IO) {
        accountSyncDao.upsertConflict(conflict)
    }

    suspend fun removeConflict(conflictId: String) = withContext(Dispatchers.IO) {
        accountSyncDao.deleteConflict(conflictId)
    }
}
