package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The 5 core memory layers representing human-like cognitive recall:
 * - SHORT_TERM: Current conversation context and active thoughts
 * - EPISODIC: Important past conversations, life milestones, and shared events
 * - SEMANTIC: Stable user preferences, interests, habits, facts, and recurring topics
 * - PROJECT: Ongoing projects, goals, technical decisions, and milestones
 * - INTERACTION: Communication style, humour preference, language (Hindi/English/Hinglish), and length
 */
enum class MemoryLayer(val displayName: String, val description: String) {
    SHORT_TERM("Short-Term", "Active conversation turns and recent discussion"),
    EPISODIC("Episodic", "Important past events, milestones, and shared moments"),
    SEMANTIC("Semantic", "Stable user preferences, interests, and recurring topics"),
    PROJECT("Project", "Ongoing projects, goals, decisions, and architectures"),
    PROCEDURAL("Procedural", "Workflows, coding conventions, and preferred response formats"),
    INTERACTION("Interaction", "Communication style, language, and response length");

    companion object {
        fun fromString(value: String): MemoryLayer {
            val trimmed = value.trim()
            entries.find {
                it.name.equals(trimmed, ignoreCase = true) ||
                    it.displayName.equals(trimmed, ignoreCase = true)
            }?.let { return it }
            return when (trimmed.lowercase()) {
                "workflow", "rule", "convention", "format", "procedural" -> PROCEDURAL
                "goal", "project" -> PROJECT
                "milestone", "event", "episode" -> EPISODIC
                "style", "language", "tone", "communication style" -> INTERACTION
                else -> SEMANTIC
            }
        }
    }
}

/**
 * Memory certainty level:
 * - CONFIRMED: Directly stated by the user (e.g. "I'm building an Android app", "I prefer Hinglish")
 * - INFERRED: Detected through behavioral patterns or frequency (must NEVER be treated as a confirmed fact)
 */
enum class MemoryCertainty(val displayName: String) {
    CONFIRMED("Confirmed"),
    INFERRED("Inferred");

    companion object {
        fun fromString(value: String): MemoryCertainty {
            val trimmed = value.trim()
            return entries.find {
                it.name.equals(trimmed, ignoreCase = true) ||
                it.displayName.equals(trimmed, ignoreCase = true)
            } ?: INFERRED
        }
    }
}

@Entity(tableName = "memories")
data class MemoryItem(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val category: String, // e.g. "Goal", "Project", "Preference", "Fact", "Language", "Style", "Decision"
    val content: String,
    val confidence: String = "Confirmed", // "Confirmed" or "Inferred"
    val layer: String = MemoryLayer.SEMANTIC.name, // "SHORT_TERM", "EPISODIC", "SEMANTIC", "PROJECT", "INTERACTION"
    val timestamp: Long = System.currentTimeMillis(),
    val sourceContext: String = "",
    val lastAccessedAt: Long = System.currentTimeMillis(),
    val cloudId: String = java.util.UUID.randomUUID().toString(),
    val ownerId: String = "local_user",
    val updatedAt: Long = timestamp,
    val syncStatus: String = SyncRecordStatus.LOCAL_ONLY,
    val isDeleted: Boolean = false,
    val updatedByDeviceId: String = ""
) {
    val memoryLayer: MemoryLayer
        get() = MemoryLayer.fromString(layer)

    val isConfirmed: Boolean
        get() = confidence.equals("Confirmed", ignoreCase = true) || confidence.equals("Explicit", ignoreCase = true)

    val isInferred: Boolean
        get() = confidence.equals("Inferred", ignoreCase = true)
}
