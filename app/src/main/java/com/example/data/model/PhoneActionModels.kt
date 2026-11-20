package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "user_notes")
data class UserNote(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val ownerId: String = "local_user",
    val cloudId: String = java.util.UUID.randomUUID().toString(),
    val syncStatus: String = SyncRecordStatus.LOCAL_ONLY,
    val isDeleted: Boolean = false,
    val updatedByDeviceId: String = ""
)

@Entity(tableName = "user_tasks")
data class UserTask(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val isCompleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val dueTimeEpochMillis: Long? = null,
    val ownerId: String = "local_user",
    val cloudId: String = java.util.UUID.randomUUID().toString(),
    val updatedAt: Long = createdAt,
    val syncStatus: String = SyncRecordStatus.LOCAL_ONLY,
    val isDeleted: Boolean = false,
    val updatedByDeviceId: String = ""
)

@Entity(tableName = "action_history")
data class ActionHistoryItem(
    @PrimaryKey val id: String,
    val actionType: String,
    val summary: String,
    val parametersJson: String,
    val status: String, // "PENDING_CONFIRMATION", "EXECUTING", "COMPLETED", "FAILED", "CANCELLED"
    val resultMessage: String,
    val requiresConfirmation: Boolean = false,
    val timestamp: Long = System.currentTimeMillis(),
    val ownerId: String = "local_user"
)

@Entity(tableName = "active_timers")
data class ActiveTimer(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val label: String = "Yuzin Timer",
    val durationMillis: Long,
    val startedAtEpochMillis: Long = System.currentTimeMillis(),
    val endTimeEpochMillis: Long,
    val status: String = "RUNNING", // "RUNNING", "COMPLETED", "CANCELLED"
    val ownerId: String = "local_user"
)
