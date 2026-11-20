package com.example.data.local

import androidx.room.*
import com.example.data.model.ActionHistoryItem
import com.example.data.model.ActiveTimer
import com.example.data.model.UserNote
import com.example.data.model.UserTask
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {
    @Query("SELECT * FROM user_notes WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    fun getAllNotes(): Flow<List<UserNote>>

    @Query("SELECT * FROM user_notes WHERE ownerId = :ownerId AND isDeleted = 0 ORDER BY updatedAt DESC")
    fun getNotesByOwner(ownerId: String): Flow<List<UserNote>>

    @Query("SELECT * FROM user_notes WHERE ownerId = :ownerId ORDER BY updatedAt DESC")
    suspend fun getAllNotesRawForOwnerSync(ownerId: String): List<UserNote>

    @Query("SELECT * FROM user_notes WHERE isDeleted = 0 ORDER BY updatedAt DESC")
    suspend fun getAllNotesSync(): List<UserNote>

    @Query("SELECT * FROM user_notes WHERE ownerId = :ownerId AND isDeleted = 0 AND (title LIKE '%' || :query || '%' OR content LIKE '%' || :query || '%') ORDER BY updatedAt DESC")
    suspend fun searchNotesSync(query: String, ownerId: String = "local_user"): List<UserNote>

    @Query("SELECT * FROM user_notes WHERE id = :id LIMIT 1")
    suspend fun getNoteById(id: Long): UserNote?

    @Query("SELECT * FROM user_notes WHERE ownerId = :ownerId AND cloudId = :cloudId LIMIT 1")
    suspend fun getNoteByCloudId(ownerId: String, cloudId: String): UserNote?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: UserNote): Long

    @Update
    suspend fun updateNote(note: UserNote)

    @Query("DELETE FROM user_notes WHERE id = :id")
    suspend fun deleteNoteById(id: Long)

    @Query("DELETE FROM user_notes WHERE ownerId = :ownerId")
    suspend fun deleteNotesForOwner(ownerId: String)

    @Query("DELETE FROM user_notes")
    suspend fun clearAllNotes()
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM user_tasks WHERE isDeleted = 0 ORDER BY isCompleted ASC, createdAt DESC")
    fun getAllTasks(): Flow<List<UserTask>>

    @Query("SELECT * FROM user_tasks WHERE ownerId = :ownerId AND isDeleted = 0 ORDER BY isCompleted ASC, createdAt DESC")
    fun getTasksByOwner(ownerId: String): Flow<List<UserTask>>

    @Query("SELECT * FROM user_tasks WHERE ownerId = :ownerId ORDER BY isCompleted ASC, createdAt DESC")
    suspend fun getAllTasksRawForOwnerSync(ownerId: String): List<UserTask>

    @Query("SELECT * FROM user_tasks WHERE isDeleted = 0 ORDER BY isCompleted ASC, createdAt DESC")
    suspend fun getAllTasksSync(): List<UserTask>

    @Query("SELECT * FROM user_tasks WHERE id = :id LIMIT 1")
    suspend fun getTaskById(id: Long): UserTask?

    @Query("SELECT * FROM user_tasks WHERE ownerId = :ownerId AND cloudId = :cloudId LIMIT 1")
    suspend fun getTaskByCloudId(ownerId: String, cloudId: String): UserTask?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: UserTask): Long

    @Update
    suspend fun updateTask(task: UserTask)

    @Query("UPDATE user_tasks SET isCompleted = :completed WHERE id = :id")
    suspend fun updateTaskStatus(id: Long, completed: Boolean)

    @Query("UPDATE user_tasks SET dueTimeEpochMillis = :dueTimeEpochMillis WHERE id = :id")
    suspend fun updateTaskDeadline(id: Long, dueTimeEpochMillis: Long?)

    @Query("DELETE FROM user_tasks WHERE id = :id")
    suspend fun deleteTaskById(id: Long)

    @Query("DELETE FROM user_tasks WHERE ownerId = :ownerId")
    suspend fun deleteTasksForOwner(ownerId: String)

    @Query("DELETE FROM user_tasks")
    suspend fun clearAllTasks()
}

@Dao
interface TimerDao {
    @Query("SELECT * FROM active_timers ORDER BY startedAtEpochMillis DESC")
    fun getAllTimers(): Flow<List<ActiveTimer>>

    @Query("SELECT * FROM active_timers WHERE ownerId = :ownerId ORDER BY startedAtEpochMillis DESC")
    fun getTimersByOwner(ownerId: String): Flow<List<ActiveTimer>>

    @Query("SELECT * FROM active_timers WHERE status = 'RUNNING' ORDER BY endTimeEpochMillis ASC")
    fun getRunningTimers(): Flow<List<ActiveTimer>>

    @Query("SELECT * FROM active_timers WHERE ownerId = :ownerId AND status = 'RUNNING' ORDER BY endTimeEpochMillis ASC")
    fun getRunningTimersByOwner(ownerId: String): Flow<List<ActiveTimer>>

    @Query("SELECT * FROM active_timers WHERE ownerId = :ownerId ORDER BY startedAtEpochMillis DESC")
    suspend fun getTimersForOwnerSync(ownerId: String): List<ActiveTimer>

    @Query("SELECT * FROM active_timers WHERE status = 'RUNNING' ORDER BY endTimeEpochMillis ASC")
    suspend fun getRunningTimersSync(): List<ActiveTimer>

    @Query("SELECT * FROM active_timers WHERE id = :id LIMIT 1")
    suspend fun getTimerById(id: Long): ActiveTimer?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTimer(timer: ActiveTimer): Long

    @Update
    suspend fun updateTimer(timer: ActiveTimer)

    @Query("UPDATE active_timers SET status = :status WHERE id = :id")
    suspend fun updateTimerStatus(id: Long, status: String)

    @Query("DELETE FROM active_timers WHERE id = :id")
    suspend fun deleteTimerById(id: Long)

    @Query("DELETE FROM active_timers WHERE ownerId = :ownerId")
    suspend fun deleteTimersForOwner(ownerId: String)

    @Query("DELETE FROM active_timers")
    suspend fun clearAllTimers()
}

@Dao
interface ActionHistoryDao {
    @Query("SELECT * FROM action_history ORDER BY timestamp DESC")
    fun getAllHistory(): Flow<List<ActionHistoryItem>>

    @Query("SELECT * FROM action_history WHERE ownerId = :ownerId ORDER BY timestamp DESC")
    fun getHistoryByOwner(ownerId: String): Flow<List<ActionHistoryItem>>

    @Query("SELECT * FROM action_history ORDER BY timestamp DESC LIMIT 20")
    suspend fun getRecentHistorySync(): List<ActionHistoryItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(item: ActionHistoryItem)

    @Query("UPDATE action_history SET status = :status, resultMessage = :resultMessage WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, resultMessage: String)

    @Query("DELETE FROM action_history WHERE id = :id")
    suspend fun deleteHistoryById(id: String)

    @Query("DELETE FROM action_history WHERE ownerId = :ownerId")
    suspend fun deleteHistoryForOwner(ownerId: String)

    @Query("DELETE FROM action_history")
    suspend fun clearAllHistory()
}
