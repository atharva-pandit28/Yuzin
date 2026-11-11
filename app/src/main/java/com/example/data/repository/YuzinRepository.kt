package com.example.data.repository

import com.example.data.local.AppDatabase
import com.example.data.model.ConversationMessage
import com.example.data.model.ConversationSession
import com.example.data.model.MemoryItem
import com.example.data.model.UserProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.UUID

class YuzinRepository(private val database: AppDatabase) {
    private val profileDao = database.userProfileDao()
    private val memoryDao = database.memoryDao()
    private val conversationDao = database.conversationDao()
    private val noteDao = database.noteDao()
    private val taskDao = database.taskDao()
    private val actionHistoryDao = database.actionHistoryDao()
    private val reminderDao = database.reminderDao()

    val userProfile: Flow<UserProfile?> = profileDao.getUserProfile()
    val allMemories: Flow<List<MemoryItem>> = memoryDao.getAllMemories()
    val allSessions: Flow<List<ConversationSession>> = conversationDao.getAllSessions()
    val allNotes: Flow<List<com.example.data.model.UserNote>> = noteDao.getAllNotes()
    val allTasks: Flow<List<com.example.data.model.UserTask>> = taskDao.getAllTasks()
    val allActionHistory: Flow<List<com.example.data.model.ActionHistoryItem>> = actionHistoryDao.getAllHistory()
    val allReminders: Flow<List<com.example.data.model.ScheduledReminder>> = reminderDao.getAllReminders()
    val activeReminders: Flow<List<com.example.data.model.ScheduledReminder>> = reminderDao.getActiveReminders()

    fun getMessagesForSession(sessionId: String): Flow<List<ConversationMessage>> {
        return conversationDao.getMessagesForSession(sessionId)
    }

    fun searchMemories(query: String): Flow<List<MemoryItem>> {
        return memoryDao.searchMemories(query)
    }

    suspend fun getUserProfileSync(): UserProfile {
        return withContext(Dispatchers.IO) {
            val existing = profileDao.getUserProfileSync()
            if (existing != null) {
                existing
            } else {
                val default = UserProfile()
                profileDao.insertOrUpdateProfile(default)
                default
            }
        }
    }

    suspend fun saveUserProfile(profile: UserProfile) {
        withContext(Dispatchers.IO) {
            profileDao.insertOrUpdateProfile(profile)
        }
    }

    fun getMemoriesByLayer(layer: String): Flow<List<MemoryItem>> {
        return memoryDao.getMemoriesByLayer(layer)
    }

    suspend fun addMemory(memory: MemoryItem): Long {
        return withContext(Dispatchers.IO) {
            memoryDao.insertMemory(memory)
        }
    }

    suspend fun updateMemory(memory: MemoryItem) {
        withContext(Dispatchers.IO) {
            memoryDao.updateMemory(memory)
        }
    }

    suspend fun touchMemory(id: Long) {
        withContext(Dispatchers.IO) {
            memoryDao.updateLastAccessed(id, System.currentTimeMillis())
        }
    }

    suspend fun deleteMemory(id: Long) {
        withContext(Dispatchers.IO) {
            memoryDao.deleteMemoryById(id)
        }
    }

    suspend fun clearAllMemories() {
        withContext(Dispatchers.IO) {
            memoryDao.clearAllMemories()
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
        aiDiagnosticJson: String = ""
    ): Long {
        return withContext(Dispatchers.IO) {
            val msgId = conversationDao.insertMessage(
                ConversationMessage(
                    sessionId = sessionId,
                    sender = sender,
                    text = text,
                    memoryExtracted = memoryExtracted,
                    isResearched = isResearched,
                    researchSourcesJson = researchSourcesJson,
                    researchStatus = researchStatus,
                    isLiveGemini = isLiveGemini,
                    aiDiagnosticJson = aiDiagnosticJson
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
                        lastUpdated = System.currentTimeMillis()
                    )
                )
            }
            msgId
        }
    }

    suspend fun createNewSession(title: String = "New Conversation"): String {
        return withContext(Dispatchers.IO) {
            val id = UUID.randomUUID().toString()
            val session = ConversationSession(
                sessionId = id,
                title = title,
                lastUpdated = System.currentTimeMillis()
            )
            conversationDao.insertSession(session)
            id
        }
    }

    suspend fun deleteSession(sessionId: String) {
        withContext(Dispatchers.IO) {
            conversationDao.deleteMessagesForSession(sessionId)
            conversationDao.deleteSession(sessionId)
        }
    }

    suspend fun clearCurrentSessionMessages(sessionId: String) {
        withContext(Dispatchers.IO) {
            conversationDao.deleteMessagesForSession(sessionId)
        }
    }

    suspend fun clearAllData() {
        withContext(Dispatchers.IO) {
            conversationDao.clearAllMessages()
            conversationDao.clearAllSessions()
            memoryDao.clearAllMemories()
            noteDao.clearAllNotes()
            taskDao.clearAllTasks()
            actionHistoryDao.clearAllHistory()
            reminderDao.clearAllReminders()
            profileDao.insertOrUpdateProfile(UserProfile(isOnboardingCompleted = false))
        }
    }

    suspend fun getAllMemoriesSync(): List<MemoryItem> {
        return withContext(Dispatchers.IO) {
            memoryDao.getAllMemoriesSync()
        }
    }

    suspend fun getRecentMessagesSync(sessionId: String): List<ConversationMessage> {
        return withContext(Dispatchers.IO) {
            conversationDao.getMessagesForSessionSync(sessionId)
        }
    }

    // Notes
    suspend fun addNote(title: String, content: String): Long {
        return withContext(Dispatchers.IO) {
            noteDao.insertNote(
                com.example.data.model.UserNote(
                    title = title.ifBlank { "Untitled Note" },
                    content = content
                )
            )
        }
    }

    suspend fun updateNote(note: com.example.data.model.UserNote) {
        withContext(Dispatchers.IO) {
            noteDao.updateNote(note.copy(updatedAt = System.currentTimeMillis()))
        }
    }

    suspend fun deleteNote(id: Long) {
        withContext(Dispatchers.IO) {
            noteDao.deleteNoteById(id)
        }
    }

    suspend fun clearAllNotes() {
        withContext(Dispatchers.IO) {
            noteDao.clearAllNotes()
        }
    }

    // Tasks
    suspend fun addTask(title: String): Long {
        return withContext(Dispatchers.IO) {
            taskDao.insertTask(
                com.example.data.model.UserTask(
                    title = title
                )
            )
        }
    }

    suspend fun updateTaskStatus(id: Long, completed: Boolean) {
        withContext(Dispatchers.IO) {
            taskDao.updateTaskStatus(id, completed)
        }
    }

    suspend fun deleteTask(id: Long) {
        withContext(Dispatchers.IO) {
            taskDao.deleteTaskById(id)
        }
    }

    suspend fun clearAllTasks() {
        withContext(Dispatchers.IO) {
            taskDao.clearAllTasks()
        }
    }

    // Action History
    suspend fun recordAction(item: com.example.data.model.ActionHistoryItem) {
        withContext(Dispatchers.IO) {
            actionHistoryDao.insertHistory(item)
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
            actionHistoryDao.clearAllHistory()
        }
    }

    // Phase 6: Scheduled Reminders & Proactive Data Access
    suspend fun addReminder(
        title: String,
        dueTimeEpochMillis: Long,
        description: String = "",
        recurrenceRule: String = "NONE",
        category: String = "GENERAL"
    ): Long {
        return withContext(Dispatchers.IO) {
            // Check for duplicate reminder
            val duplicate = reminderDao.findDuplicate(title, dueTimeEpochMillis)
            if (duplicate != null) {
                return@withContext duplicate.id
            }
            reminderDao.insertReminder(
                com.example.data.model.ScheduledReminder(
                    title = title,
                    dueTimeEpochMillis = dueTimeEpochMillis,
                    description = description,
                    recurrenceRule = recurrenceRule,
                    category = category
                )
            )
        }
    }

    suspend fun updateReminder(reminder: com.example.data.model.ScheduledReminder) {
        withContext(Dispatchers.IO) {
            reminderDao.updateReminder(reminder)
        }
    }

    suspend fun markReminderCompleted(id: Long) {
        withContext(Dispatchers.IO) {
            reminderDao.markCompleted(id)
        }
    }

    suspend fun snoozeReminder(id: Long, snoozeMinutes: Int = 15) {
        withContext(Dispatchers.IO) {
            val snoozeUntil = System.currentTimeMillis() + (snoozeMinutes * 60 * 1000L)
            reminderDao.snoozeReminder(id, snoozeUntil)
        }
    }

    suspend fun markReminderDelivered(id: Long, time: Long = System.currentTimeMillis()) {
        withContext(Dispatchers.IO) {
            reminderDao.markDelivered(id, time)
        }
    }

    suspend fun deleteReminder(id: Long) {
        withContext(Dispatchers.IO) {
            reminderDao.deleteReminderById(id)
        }
    }

    suspend fun clearAllReminders() {
        withContext(Dispatchers.IO) {
            reminderDao.clearAllReminders()
        }
    }

    suspend fun getAllRemindersSync(): List<com.example.data.model.ScheduledReminder> {
        return withContext(Dispatchers.IO) {
            reminderDao.getAllRemindersSync()
        }
    }

    suspend fun getActiveRemindersSync(): List<com.example.data.model.ScheduledReminder> {
        return withContext(Dispatchers.IO) {
            reminderDao.getActiveRemindersSync()
        }
    }

    suspend fun getReminderById(id: Long): com.example.data.model.ScheduledReminder? {
        return withContext(Dispatchers.IO) {
            reminderDao.getReminderById(id)
        }
    }
}
