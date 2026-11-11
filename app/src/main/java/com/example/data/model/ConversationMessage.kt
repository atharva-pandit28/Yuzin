package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "conversation_messages")
data class ConversationMessage(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: String,
    val sender: String, // "user" or "yuzin"
    val text: String,
    val timestamp: Long = System.currentTimeMillis(),
    val speechPlayed: Boolean = false,
    val memoryExtracted: String = "", // Optional note if a memory was learned here
    val isResearched: Boolean = false,
    val researchSourcesJson: String = "",
    val researchStatus: String = "NOT_ATTEMPTED",
    val isLiveGemini: Boolean = true,
    val aiDiagnosticJson: String = ""
)

@Entity(tableName = "conversation_sessions")
data class ConversationSession(
    @PrimaryKey val sessionId: String,
    val title: String,
    val summary: String = "",
    val lastUpdated: Long = System.currentTimeMillis()
)
