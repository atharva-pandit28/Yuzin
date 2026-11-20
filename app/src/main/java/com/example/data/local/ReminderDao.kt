package com.example.data.local

import androidx.room.*
import com.example.data.model.ScheduledReminder
import kotlinx.coroutines.flow.Flow

@Dao
interface ReminderDao {
    @Query("SELECT * FROM scheduled_reminders WHERE isDeleted = 0 ORDER BY isCompleted ASC, dueTimeEpochMillis ASC")
    fun getAllReminders(): Flow<List<ScheduledReminder>>

    @Query("SELECT * FROM scheduled_reminders WHERE ownerId = :ownerId AND isDeleted = 0 ORDER BY isCompleted ASC, dueTimeEpochMillis ASC")
    fun getRemindersByOwner(ownerId: String): Flow<List<ScheduledReminder>>

    @Query("SELECT * FROM scheduled_reminders WHERE ownerId = :ownerId ORDER BY isCompleted ASC, dueTimeEpochMillis ASC")
    suspend fun getAllRemindersRawForOwnerSync(ownerId: String): List<ScheduledReminder>

    @Query("SELECT * FROM scheduled_reminders WHERE isDeleted = 0 ORDER BY isCompleted ASC, dueTimeEpochMillis ASC")
    suspend fun getAllRemindersSync(): List<ScheduledReminder>

    @Query("SELECT * FROM scheduled_reminders WHERE isCompleted = 0 AND status != 'CANCELLED' AND isDeleted = 0 ORDER BY dueTimeEpochMillis ASC")
    fun getActiveReminders(): Flow<List<ScheduledReminder>>

    @Query("SELECT * FROM scheduled_reminders WHERE ownerId = :ownerId AND isCompleted = 0 AND status != 'CANCELLED' AND isDeleted = 0 ORDER BY dueTimeEpochMillis ASC")
    fun getActiveRemindersByOwner(ownerId: String): Flow<List<ScheduledReminder>>

    @Query("SELECT * FROM scheduled_reminders WHERE isCompleted = 0 AND status != 'CANCELLED' AND isDeleted = 0 ORDER BY dueTimeEpochMillis ASC")
    suspend fun getActiveRemindersSync(): List<ScheduledReminder>

    @Query("SELECT * FROM scheduled_reminders WHERE id = :id LIMIT 1")
    suspend fun getReminderById(id: Long): ScheduledReminder?

    @Query("SELECT * FROM scheduled_reminders WHERE ownerId = :ownerId AND cloudId = :cloudId LIMIT 1")
    suspend fun getReminderByCloudId(ownerId: String, cloudId: String): ScheduledReminder?

    @Query("SELECT * FROM scheduled_reminders WHERE ownerId = :ownerId AND title = :title AND isCompleted = 0 AND isDeleted = 0 AND ABS(dueTimeEpochMillis - :dueTime) < 60000 LIMIT 1")
    suspend fun findDuplicate(title: String, dueTime: Long, ownerId: String = "local_user"): ScheduledReminder?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertReminder(reminder: ScheduledReminder): Long

    @Update
    suspend fun updateReminder(reminder: ScheduledReminder)

    @Query("UPDATE scheduled_reminders SET isCompleted = 1, status = 'COMPLETED' WHERE id = :id")
    suspend fun markCompleted(id: Long)

    @Query("UPDATE scheduled_reminders SET isSnoozed = 1, snoozeCount = snoozeCount + 1, snoozeUntilEpochMillis = :snoozeUntil, status = 'SNOOZED' WHERE id = :id")
    suspend fun snoozeReminder(id: Long, snoozeUntil: Long)

    @Query("UPDATE scheduled_reminders SET deliveredAt = :time, status = 'DELIVERED' WHERE id = :id")
    suspend fun markDelivered(id: Long, time: Long)

    @Query("UPDATE scheduled_reminders SET isCompleted = 1, status = 'CANCELLED' WHERE id = :id")
    suspend fun cancelReminder(id: Long)

    @Query("DELETE FROM scheduled_reminders WHERE id = :id")
    suspend fun deleteReminderById(id: Long)

    @Query("DELETE FROM scheduled_reminders WHERE ownerId = :ownerId")
    suspend fun deleteRemindersForOwner(ownerId: String)

    @Query("DELETE FROM scheduled_reminders")
    suspend fun clearAllReminders()
}
