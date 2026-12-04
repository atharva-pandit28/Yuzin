package com.example.data.local

import androidx.room.*
import com.example.data.model.ConversationMessage
import com.example.data.model.ConversationSession
import com.example.data.model.MemoryItem
import com.example.data.model.UserProfile
import kotlinx.coroutines.flow.Flow

@Dao
interface UserProfileDao {
    @Query("SELECT * FROM user_profile WHERE id = 1 LIMIT 1")
    fun getUserProfile(): Flow<UserProfile?>

    @Query("SELECT * FROM user_profile WHERE id = 1 LIMIT 1")
    suspend fun getUserProfileSync(): UserProfile?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertOrUpdateProfile(profile: UserProfile)
}

@Dao
interface MemoryDao {
    @Query("SELECT * FROM memories WHERE isDeleted = 0 ORDER BY timestamp DESC")
    fun getAllMemories(): Flow<List<MemoryItem>>

    @Query("SELECT * FROM memories WHERE ownerId = :ownerId AND isDeleted = 0 ORDER BY timestamp DESC")
    fun getMemoriesForOwner(ownerId: String): Flow<List<MemoryItem>>

    @Query("SELECT * FROM memories WHERE ownerId = :ownerId ORDER BY timestamp DESC")
    suspend fun getAllMemoriesRawForOwnerSync(ownerId: String): List<MemoryItem>

    @Query("SELECT * FROM memories WHERE isDeleted = 0 ORDER BY timestamp DESC")
    suspend fun getAllMemoriesSync(): List<MemoryItem>

    @Query("SELECT * FROM memories WHERE ownerId = :ownerId AND isDeleted = 0 ORDER BY timestamp DESC")
    suspend fun getMemoriesForOwnerSync(ownerId: String): List<MemoryItem>

    @Query("SELECT * FROM memories WHERE ownerId = :ownerId AND category = :category AND isDeleted = 0 ORDER BY timestamp DESC")
    fun getMemoriesByCategoryForOwner(ownerId: String, category: String): Flow<List<MemoryItem>>

    @Query("SELECT * FROM memories WHERE category = :category AND isDeleted = 0 ORDER BY timestamp DESC")
    fun getMemoriesByCategory(category: String): Flow<List<MemoryItem>>

    @Query("SELECT * FROM memories WHERE ownerId = :ownerId AND isDeleted = 0 AND (content LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%') ORDER BY timestamp DESC")
    fun searchMemoriesForOwner(ownerId: String, query: String): Flow<List<MemoryItem>>

    @Query("SELECT * FROM memories WHERE isDeleted = 0 AND (content LIKE '%' || :query || '%' OR category LIKE '%' || :query || '%') ORDER BY timestamp DESC")
    fun searchMemories(query: String): Flow<List<MemoryItem>>

    @Query("SELECT * FROM memories WHERE ownerId = :ownerId AND layer = :layer AND isDeleted = 0 ORDER BY timestamp DESC")
    fun getMemoriesByLayerForOwner(ownerId: String, layer: String): Flow<List<MemoryItem>>

    @Query("SELECT * FROM memories WHERE layer = :layer AND isDeleted = 0 ORDER BY timestamp DESC")
    fun getMemoriesByLayer(layer: String): Flow<List<MemoryItem>>

    @Query("SELECT * FROM memories WHERE layer = :layer AND isDeleted = 0 ORDER BY timestamp DESC")
    suspend fun getMemoriesByLayerSync(layer: String): List<MemoryItem>

    @Query("SELECT * FROM memories WHERE id = :id LIMIT 1")
    suspend fun getMemoryById(id: Long): MemoryItem?

    @Query("SELECT * FROM memories WHERE ownerId = :ownerId AND cloudId = :cloudId LIMIT 1")
    suspend fun getMemoryByCloudId(ownerId: String, cloudId: String): MemoryItem?

    @Query("UPDATE memories SET lastAccessedAt = :time WHERE id = :id")
    suspend fun updateLastAccessed(id: Long, time: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMemory(memory: MemoryItem): Long

    @Update
    suspend fun updateMemory(memory: MemoryItem)

    @Delete
    suspend fun deleteMemory(memory: MemoryItem)

    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun deleteMemoryById(id: Long)

    @Query("DELETE FROM memories WHERE ownerId = :ownerId")
    suspend fun deleteMemoriesForOwner(ownerId: String)

    @Query("DELETE FROM memories")
    suspend fun clearAllMemories()
}

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversation_messages WHERE sessionId = :sessionId AND isDeleted = 0 ORDER BY timestamp ASC")
    fun getMessagesForSession(sessionId: String): Flow<List<ConversationMessage>>

    @Query("SELECT * FROM conversation_messages WHERE sessionId = :sessionId AND ownerId = :ownerId AND isDeleted = 0 ORDER BY timestamp ASC")
    fun getMessagesForSessionAndOwner(sessionId: String, ownerId: String): Flow<List<ConversationMessage>>

    @Query("SELECT * FROM conversation_messages WHERE sessionId = :sessionId AND isDeleted = 0 ORDER BY timestamp ASC")
    suspend fun getMessagesForSessionSync(sessionId: String): List<ConversationMessage>

    @Query("SELECT * FROM conversation_messages WHERE ownerId = :ownerId ORDER BY timestamp ASC")
    suspend fun getAllMessagesRawForOwnerSync(ownerId: String): List<ConversationMessage>

    @Query("SELECT * FROM conversation_messages WHERE ownerId = :ownerId AND isDeleted = 0 ORDER BY timestamp ASC")
    suspend fun getMessagesForOwnerSync(ownerId: String): List<ConversationMessage>

    @Query("SELECT * FROM conversation_messages WHERE ownerId = :ownerId AND cloudId = :cloudId LIMIT 1")
    suspend fun getMessageByCloudId(ownerId: String, cloudId: String): ConversationMessage?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: ConversationMessage): Long

    @Update
    suspend fun updateMessage(message: ConversationMessage)

    @Query("UPDATE conversation_messages SET speechPlayed = 1 WHERE id = :id")
    suspend fun markSpeechPlayed(id: Long)

    @Query("DELETE FROM conversation_messages WHERE sessionId = :sessionId")
    suspend fun deleteMessagesForSession(sessionId: String)

    @Query("DELETE FROM conversation_messages WHERE ownerId = :ownerId")
    suspend fun deleteMessagesForOwner(ownerId: String)

    @Query("DELETE FROM conversation_messages")
    suspend fun clearAllMessages()

    // Sessions
    @Query("SELECT * FROM conversation_sessions WHERE isDeleted = 0 ORDER BY lastUpdated DESC")
    fun getAllSessions(): Flow<List<ConversationSession>>

    @Query("SELECT * FROM conversation_sessions WHERE ownerId = :ownerId AND isDeleted = 0 ORDER BY lastUpdated DESC")
    fun getSessionsForOwner(ownerId: String): Flow<List<ConversationSession>>

    @Query(
        """
        SELECT DISTINCT s.* FROM conversation_sessions s
        WHERE s.ownerId = :ownerId AND s.isDeleted = 0
          AND (
            s.title LIKE '%' || :escapedQuery || '%' ESCAPE '\' COLLATE NOCASE
            OR s.summary LIKE '%' || :escapedQuery || '%' ESCAPE '\' COLLATE NOCASE
            OR EXISTS (
                SELECT 1 FROM conversation_messages m
                WHERE m.sessionId = s.sessionId
                  AND m.ownerId = :ownerId
                  AND m.isDeleted = 0
                  AND m.text LIKE '%' || :escapedQuery || '%' ESCAPE '\' COLLATE NOCASE
            )
          )
        ORDER BY s.lastUpdated DESC
        """
    )
    fun searchSessionsForOwner(ownerId: String, escapedQuery: String): Flow<List<ConversationSession>>

    @Query("SELECT * FROM conversation_sessions WHERE ownerId = :ownerId AND isDeleted = 0 ORDER BY lastUpdated DESC")
    suspend fun getSessionsForOwnerSync(ownerId: String): List<ConversationSession>

    @Query("SELECT * FROM conversation_sessions WHERE ownerId = :ownerId ORDER BY lastUpdated DESC")
    suspend fun getAllSessionsRawForOwnerSync(ownerId: String): List<ConversationSession>

    @Query("SELECT * FROM conversation_sessions WHERE sessionId = :sessionId LIMIT 1")
    suspend fun getSessionById(sessionId: String): ConversationSession?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSession(session: ConversationSession)

    @Query("DELETE FROM conversation_sessions WHERE sessionId = :sessionId")
    suspend fun deleteSession(sessionId: String)

    @Query("DELETE FROM conversation_sessions WHERE ownerId = :ownerId")
    suspend fun deleteSessionsForOwner(ownerId: String)

    @Query("DELETE FROM conversation_sessions")
    suspend fun clearAllSessions()
}
