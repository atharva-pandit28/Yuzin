package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "scheduled_reminders")
data class ScheduledReminder(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val description: String = "",
    val dueTimeEpochMillis: Long,
    val isCompleted: Boolean = false,
    val isSnoozed: Boolean = false,
    val snoozeCount: Int = 0,
    val snoozeUntilEpochMillis: Long? = null,
    val recurrenceRule: String = "NONE", // "NONE", "DAILY", "WEEKDAYS", "WEEKLY"
    val category: String = "GENERAL", // "TASK", "PROJECT", "HEALTH", "GENERAL"
    val createdAt: Long = System.currentTimeMillis(),
    val deliveredAt: Long? = null,
    val status: String = "SCHEDULED", // "SCHEDULED", "DELIVERED", "COMPLETED", "CANCELLED", "SNOOZED"
    val ownerId: String = "local_user",
    val contactLookupUri: String? = null,
    val contactDisplayName: String? = null,
    val contactPhoneNumber: String? = null,
    val cloudId: String = java.util.UUID.randomUUID().toString(),
    val updatedAt: Long = createdAt,
    val deliveredByDeviceId: String? = null,
    val syncStatus: String = SyncRecordStatus.LOCAL_ONLY,
    val isDeleted: Boolean = false,
    val updatedByDeviceId: String = ""
)
