package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "proactive_follow_ups")
data class ProactiveFollowUp(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val normalizedKey: String,
    val contextSnippet: String = "",
    val category: String = "GENERAL", // "ASSIGNMENT", "INTERVIEW", "CALL", "APPLICATION", "PLAN", "TASK", "GENERAL"
    val suggestedTimeEpochMillis: Long? = null,
    val sourceSessionId: String = "",
    val sourceTurnTimestamp: Long = System.currentTimeMillis(),
    val status: String = "SUGGESTED", // "SUGGESTED", "APPROVED", "SNOOZED", "COMPLETED", "DISMISSED", "CONVERTED_REMINDER", "CONVERTED_TASK"
    val isUserApproved: Boolean = false,
    val followUpAttempts: Int = 0,
    val lastFollowedUpAt: Long? = null,
    val snoozeUntilEpochMillis: Long? = null,
    val convertedReminderId: Long? = null,
    val convertedTaskId: Long? = null,
    val notificationDeliveredAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val ownerId: String = "local_user",
    val cloudId: String = java.util.UUID.randomUUID().toString(),
    val syncStatus: String = SyncRecordStatus.LOCAL_ONLY,
    val isDeleted: Boolean = false,
    val updatedByDeviceId: String = ""
)
