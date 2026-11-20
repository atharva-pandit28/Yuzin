package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

object SyncRecordStatus {
    const val LOCAL_ONLY = "LOCAL_ONLY"
    const val PENDING_UPLOAD = "PENDING_UPLOAD"
    const val SYNCED = "SYNCED"
    const val PENDING_DELETE = "PENDING_DELETE"
    const val CONFLICT = "CONFLICT"
}

enum class CloudSyncState(val label: String) {
    LOCAL_ONLY("Guest Mode (Local)"),
    SYNCED("Synced"),
    SYNCING("Syncing"),
    OFFLINE("Offline"),
    SYNC_ERROR("Sync Error")
}

data class SyncStatusSummary(
    val state: CloudSyncState = CloudSyncState.LOCAL_ONLY,
    val pendingChangesCount: Int = 0,
    val lastSyncedAtMillis: Long = 0L,
    val lastErrorMessage: String? = null
)

sealed interface AuthState {
    data object Guest : AuthState
    data object SigningIn : AuthState
    data class SignedIn(
        val uid: String,
        val email: String = "",
        val displayName: String = "Friend",
        val authProvider: String = "google.com"
    ) : AuthState
    data class Error(val message: String) : AuthState
}

data class ConnectedDeviceInfo(
    val deviceId: String,
    val deviceName: String,
    val platform: String = "android",
    val appVersion: String = "1.0",
    val notificationsActive: Boolean = false,
    val lastSeenAt: Long = 0L,
    val isCurrentDevice: Boolean = false
)

enum class ConflictChoice {
    KEEP_LOCAL,
    KEEP_CLOUD
}

enum class MigrationStrategy {
    MERGE_KEEP_CLOUD_PROFILE,
    MERGE_USE_LOCAL_PROFILE,
    KEEP_CLOUD_ONLY_KEEP_LOCAL_GUEST,
    DECIDE_LATER
}

data class GuestMigrationSummary(
    val targetUid: String,
    val targetEmail: String,
    val targetDisplayName: String,
    val guestSessionsCount: Int,
    val guestMessagesCount: Int,
    val guestMemoriesCount: Int,
    val guestNotesCount: Int,
    val guestTasksCount: Int,
    val guestRemindersCount: Int,
    val guestFollowUpsCount: Int,
    val cloudExistingRecordsCount: Int,
    val duplicateCount: Int,
    val hasProfileConflict: Boolean,
    val localProfileSummary: String,
    val cloudProfileSummary: String,
    val isRetry: Boolean = false,
    val lastError: String? = null
) {
    val totalGuestItemsCount: Int
        get() = guestSessionsCount + guestMessagesCount + guestMemoriesCount +
            guestNotesCount + guestTasksCount + guestRemindersCount + guestFollowUpsCount
}

sealed interface AccountDeletionState {
    data object Idle : AccountDeletionState
    data class InProgress(val stage: String) : AccountDeletionState
    data object RequiresRecentLogin : AccountDeletionState
    data class PartialFailure(
        val deletedItemsCount: Int,
        val remainingCloudCollections: List<String>,
        val errorMessage: String
    ) : AccountDeletionState
    data object Completed : AccountDeletionState
    data class Failed(val errorMessage: String) : AccountDeletionState
}

@Entity(tableName = "owner_profiles")
data class OwnerProfileSnapshot(
    @PrimaryKey val ownerId: String,
    val userName: String = "Friend",
    val aiNickname: String = "Yuzin",
    val primaryLanguage: String = "English",
    val secondaryLanguages: String = "Hindi, Spanish",
    val voiceGender: String = "Neutral",
    val voiceName: String = "",
    val speakingSpeed: Float = 1.0f,
    val speakingPitch: Float = 1.0f,
    val autoSpeakResponse: Boolean = false,
    val spokenResponseEnabled: Boolean = true,
    val voiceConversationEnabled: Boolean = false,
    val interruptWhileSpeaking: Boolean = true,
    val isOnboardingCompleted: Boolean = false,
    val currentPresetName: String = "The Sarcastic Best Friend",
    val interests: String = "Philosophy, Tech, Music, Sci-Fi",
    val wakeWordPhrase: String = "Hey Yuzin",
    val memoryEnabled: Boolean = true,
    val ttsEngineMode: String = "NEURAL_CLOUD",
    val humor: Float = 0.7f,
    val sarcasm: Float = 0.5f,
    val darkHumor: Float = 0.3f,
    val directness: Float = 0.7f,
    val debate: Float = 0.6f,
    val emotionalSupport: Float = 0.7f,
    val verbosity: Float = 0.45f,
    val formality: Float = 0.1f,
    val curiosity: Float = 0.8f,
    val adaptivePacing: String = "Balanced",
    val conversationTone: String = "Playful & Witty",
    val codeSwitchingStyle: String = "Natural",
    val researchMode: String = "AUTO",
    val conversationGear: String = "ADAPTIVE",
    val proactiveEnabled: Boolean = false,
    val checkInsEnabled: Boolean = false,
    val checkInFrequency: String = "LOW",
    val checkInTimeHour: Int = 14,
    val checkInTimeMinute: Int = 0,
    val dailySummaryEnabled: Boolean = false,
    val morningSummaryHour: Int = 8,
    val morningSummaryMinute: Int = 0,
    val eveningSummaryHour: Int = 20,
    val eveningSummaryMinute: Int = 0,
    val dailySummaryPreference: String = "MORNING",
    val quietHoursEnabled: Boolean = true,
    val quietHoursStartHour: Int = 22,
    val quietHoursStartMinute: Int = 0,
    val quietHoursEndHour: Int = 7,
    val quietHoursEndMinute: Int = 0,
    val allowUrgentDuringQuietHours: Boolean = false,
    val profileUpdatedAt: Long = 0L,
    val lastSyncedAt: Long = 0L,
    val updatedByDeviceId: String = "",
    val migratedGuestToUid: String = ""
)

@Entity(tableName = "sync_conflicts")
data class SyncConflictEntity(
    @PrimaryKey val conflictId: String, // e.g. "memories:<cloudId>"
    val ownerId: String,
    val entityType: String, // "PREFERENCES", "MEMORY", "NOTE", "TASK", "REMINDER", "FOLLOW_UP", "SESSION"
    val cloudId: String,
    val title: String,
    val localSummary: String,
    val cloudSummary: String,
    val localUpdatedAt: Long,
    val cloudUpdatedAt: Long,
    val cloudPayloadJson: String,
    val isDeleteConflict: Boolean = false,
    val detectedAt: Long = System.currentTimeMillis()
)

data class MigrationRemoteContext(
    val sessions: List<ConversationSession> = emptyList(),
    val messages: List<ConversationMessage> = emptyList(),
    val memories: List<MemoryItem> = emptyList(),
    val notes: List<UserNote> = emptyList(),
    val tasks: List<UserTask> = emptyList(),
    val reminders: List<ScheduledReminder> = emptyList(),
    val followUps: List<ProactiveFollowUp> = emptyList()
)
