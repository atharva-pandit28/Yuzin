package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "user_notes")
data class UserNote(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "user_tasks")
data class UserTask(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val isCompleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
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
    val timestamp: Long = System.currentTimeMillis()
)
