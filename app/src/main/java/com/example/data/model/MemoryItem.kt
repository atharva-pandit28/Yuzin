package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "memories")
data class MemoryItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String, // "Goal", "Project", "Preference", "Fact", "Unresolved Plan", "Idea"
    val content: String,
    val confidence: String = "Confirmed", // "Confirmed" or "Inferred"
    val timestamp: Long = System.currentTimeMillis(),
    val sourceContext: String = ""
)
