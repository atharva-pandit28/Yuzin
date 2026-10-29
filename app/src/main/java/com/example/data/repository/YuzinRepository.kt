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

    val userProfile: Flow<UserProfile?> = profileDao.getUserProfile()
    val allMemories: Flow<List<MemoryItem>> = memoryDao.getAllMemories()
    val allSessions: Flow<List<ConversationSession>> = conversationDao.getAllSessions()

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
        memoryExtracted: String = ""
    ): Long {
        return withContext(Dispatchers.IO) {
            val msgId = conversationDao.insertMessage(
                ConversationMessage(
                    sessionId = sessionId,
                    sender = sender,
                    text = text,
                    memoryExtracted = memoryExtracted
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
}
