package com.example.data.local

import androidx.room.*
import com.example.data.model.ActionHistoryItem
import com.example.data.model.UserNote
import com.example.data.model.UserTask
import kotlinx.coroutines.flow.Flow

@Dao
interface NoteDao {
    @Query("SELECT * FROM user_notes ORDER BY updatedAt DESC")
    fun getAllNotes(): Flow<List<UserNote>>

    @Query("SELECT * FROM user_notes ORDER BY updatedAt DESC")
    suspend fun getAllNotesSync(): List<UserNote>

    @Query("SELECT * FROM user_notes WHERE id = :id LIMIT 1")
    suspend fun getNoteById(id: Long): UserNote?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertNote(note: UserNote): Long

    @Update
    suspend fun updateNote(note: UserNote)

    @Query("DELETE FROM user_notes WHERE id = :id")
    suspend fun deleteNoteById(id: Long)

    @Query("DELETE FROM user_notes")
    suspend fun clearAllNotes()
}

@Dao
interface TaskDao {
    @Query("SELECT * FROM user_tasks ORDER BY isCompleted ASC, createdAt DESC")
    fun getAllTasks(): Flow<List<UserTask>>

    @Query("SELECT * FROM user_tasks ORDER BY isCompleted ASC, createdAt DESC")
    suspend fun getAllTasksSync(): List<UserTask>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertTask(task: UserTask): Long

    @Query("UPDATE user_tasks SET isCompleted = :completed WHERE id = :id")
    suspend fun updateTaskStatus(id: Long, completed: Boolean)

    @Query("DELETE FROM user_tasks WHERE id = :id")
    suspend fun deleteTaskById(id: Long)

    @Query("DELETE FROM user_tasks")
    suspend fun clearAllTasks()
}

@Dao
interface ActionHistoryDao {
    @Query("SELECT * FROM action_history ORDER BY timestamp DESC")
    fun getAllHistory(): Flow<List<ActionHistoryItem>>

    @Query("SELECT * FROM action_history ORDER BY timestamp DESC LIMIT 20")
    suspend fun getRecentHistorySync(): List<ActionHistoryItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(item: ActionHistoryItem)

    @Query("UPDATE action_history SET status = :status, resultMessage = :resultMessage WHERE id = :id")
    suspend fun updateStatus(id: String, status: String, resultMessage: String)

    @Query("DELETE FROM action_history WHERE id = :id")
    suspend fun deleteHistoryById(id: String)

    @Query("DELETE FROM action_history")
    suspend fun clearAllHistory()
}
