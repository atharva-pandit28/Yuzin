package com.example.domain.memory

enum class MemoryLifecycleState(val label: String) {
    CANDIDATE("Candidate"),
    PENDING_APPROVAL("Pending Approval"),
    ACTIVE("Active"),
    OUTDATED("Outdated"),
    SUPERSEDED("Superseded"),
    EXPIRED("Expired"),
    DELETED("Deleted")
}

enum class MemoryRetentionPolicy(val label: String, val ttlMs: Long?) {
    TRANSIENT_7D("7 Days", 7L * 86_400_000L),
    SHORT_30D("30 Days", 30L * 86_400_000L),
    STANDARD_180D("180 Days", 180L * 86_400_000L),
    PERSISTENT("Persistent", null)
}

enum class MemorySensitivity(val label: String) {
    SAFE("Standard"),
    PERSONAL_PRIVATE("Personal (Consent)"),
    SENSITIVE_BLOCKED("Sensitive (Blocked)"),
    CREDENTIAL_SECRET("Credential / Secret (Blocked)")
}

enum class MemoryRetrievalMode(val label: String) {
    KEYWORD_ONLY("Keyword Retrieval"),
    HYBRID("Hybrid Semantic + Keyword"),
    DISABLED("Disabled"),
    UNAVAILABLE("Unavailable")
}

enum class MemoryEngineState(val label: String, val explanation: String) {
    EMPTY("No Memories Yet", "Yuzin has not stored any conversational memories for this account yet."),
    DISABLED("Memory Paused", "Memory learning and recall are turned off for this account."),
    CANDIDATES_AVAILABLE("Suggestions Ready", "Memory suggestions are ready for your review."),
    PENDING_APPROVAL("Approval Needed", "Suggested memories or updates await your confirmation."),
    ACTIVE("Active", "Verified memories are active and safely scoped to your account."),
    RETRIEVING("Retrieving", "Searching relevant memories for the current turn."),
    UNAVAILABLE("Unavailable", "Memory backend service is currently unavailable; local memories remain intact."),
    FAILED("Error", "A memory operation could not be completed.")
}

data class MemoryIntelligenceSettings(
    val ownerId: String = "local_user",
    val memoryEnabled: Boolean = true,
    val autoSuggestEnabled: Boolean = true,
    val autoSaveExplicit: Boolean = false,
    val defaultRetentionPolicy: MemoryRetentionPolicy = MemoryRetentionPolicy.STANDARD_180D,
    val allowProceduralMemories: Boolean = true,
    val allowSensitivePersonalWithConsent: Boolean = false,
    val usedForModelTraining: Boolean = false,
    val updatedAtMs: Long = 0L
)

data class MemoryVersionSnapshot(
    val version: Int,
    val content: String,
    val lifecycleState: MemoryLifecycleState,
    val updatedAtMs: Long,
    val reason: String
)

data class MemoryLifecycleMetadata(
    val memoryCloudId: String,
    val ownerId: String,
    val lifecycleState: MemoryLifecycleState = MemoryLifecycleState.ACTIVE,
    val retentionPolicy: MemoryRetentionPolicy = MemoryRetentionPolicy.STANDARD_180D,
    val sensitivity: MemorySensitivity = MemorySensitivity.SAFE,
    val importanceScore: Float = 0.78f,
    val topicKey: String = "",
    val sourceConversationId: String = "",
    val sourceExcerpt: String = "",
    val pinned: Boolean = false,
    val observationCount: Int = 1,
    val accessCount: Int = 0,
    val version: Int = 1,
    val supersededByCloudId: String? = null,
    val supersedesCloudId: String? = null,
    val expiresAtMs: Long? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = createdAtMs,
    val lastAccessedAtMs: Long = createdAtMs,
    val versionHistory: List<MemoryVersionSnapshot> = emptyList()
) {
    fun isRetrievable(nowMs: Long): Boolean {
        if (lifecycleState != MemoryLifecycleState.ACTIVE) return false
        if (expiresAtMs != null && nowMs >= expiresAtMs) return false
        return true
    }
}

data class MemoryCandidateSuggestion(
    val candidateId: String,
    val ownerId: String,
    val content: String,
    val category: String,
    val layer: String,
    val certainty: String,
    val sensitivity: MemorySensitivity = MemorySensitivity.SAFE,
    val retentionPolicy: MemoryRetentionPolicy = MemoryRetentionPolicy.STANDARD_180D,
    val importanceScore: Float = 0.65f,
    val confidenceScore: Float = 0.65f,
    val sourceConversationId: String = "",
    val sourceExcerpt: String = "",
    val topicKey: String = "",
    val isExplicitCorrection: Boolean = false,
    val expiresAtMs: Long? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val rationale: String = ""
)

data class MemoryConflictItem(
    val conflictId: String,
    val ownerId: String,
    val existingMemoryId: Long,
    val existingMemoryCloudId: String,
    val conflictingCandidateId: String?,
    val existingContent: String,
    val newContent: String,
    val topicKey: String,
    val status: String = "OPEN",
    val createdAtMs: Long = System.currentTimeMillis(),
    val resolvedAtMs: Long? = null
)

data class MemoryIntelligenceStatus(
    val ownerId: String = "local_user",
    val engineState: MemoryEngineState = MemoryEngineState.EMPTY,
    val retrievalMode: MemoryRetrievalMode = MemoryRetrievalMode.KEYWORD_ONLY,
    val activeCount: Int = 0,
    val pendingApprovalCount: Int = 0,
    val openConflictCount: Int = 0,
    val outdatedOrSupersededCount: Int = 0,
    val expiredCount: Int = 0,
    val lastRejectionNotice: String? = null,
    val settings: MemoryIntelligenceSettings = MemoryIntelligenceSettings()
)
