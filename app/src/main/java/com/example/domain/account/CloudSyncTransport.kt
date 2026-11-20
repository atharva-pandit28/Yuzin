package com.example.domain.account

import com.example.data.model.ConnectedDeviceInfo
import com.example.data.model.ConversationMessage
import com.example.data.model.ConversationSession
import com.example.data.model.MemoryItem
import com.example.data.model.OwnerProfileSnapshot
import com.example.data.model.ProactiveFollowUp
import com.example.data.model.ScheduledReminder
import com.example.data.model.UserNote
import com.example.data.model.UserTask

data class RemotePreferencesBundle(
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
    val onboardingCompleted: Boolean = false,
    val currentPresetName: String = "The Sarcastic Best Friend",
    val interests: String = "Philosophy, Tech, Music, Sci-Fi",
    val wakeWordPhrase: String = "Hey Yuzin",
    val memoryEnabled: Boolean = true,
    val ttsEngineMode: String = "NEURAL_CLOUD",
    val adaptivePacing: String = "Balanced",
    val conversationTone: String = "Playful & Witty",
    val codeSwitchingStyle: String = "Natural",
    val researchMode: String = "AUTO",
    val conversationGear: String = "ADAPTIVE",
    val clientUpdatedAt: Long = 0L,
    val updatedByDeviceId: String = ""
)

data class RemotePersonalityBundle(
    val humor: Float = 0.7f,
    val sarcasm: Float = 0.5f,
    val darkHumor: Float = 0.3f,
    val directness: Float = 0.7f,
    val debate: Float = 0.6f,
    val emotionalSupport: Float = 0.7f,
    val verbosity: Float = 0.45f,
    val formality: Float = 0.1f,
    val curiosity: Float = 0.8f,
    val clientUpdatedAt: Long = 0L,
    val updatedByDeviceId: String = ""
)

data class RemoteProactiveBundle(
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
    val clientUpdatedAt: Long = 0L,
    val updatedByDeviceId: String = ""
)

data class RemoteUserBundle(
    val hasAccountDoc: Boolean = false,
    val preferences: RemotePreferencesBundle? = null,
    val personality: RemotePersonalityBundle? = null,
    val proactive: RemoteProactiveBundle? = null,
    val sessions: List<ConversationSession> = emptyList(),
    val messages: List<ConversationMessage> = emptyList(),
    val memories: List<MemoryItem> = emptyList(),
    val notes: List<UserNote> = emptyList(),
    val tasks: List<UserTask> = emptyList(),
    val reminders: List<ScheduledReminder> = emptyList(),
    val followUps: List<ProactiveFollowUp> = emptyList(),
    val devices: List<ConnectedDeviceInfo> = emptyList()
) {
    val totalSyncedRecordsCount: Int
        get() = sessions.size + messages.size + memories.size +
            notes.size + tasks.size + reminders.size + followUps.size

    fun toMergedSnapshot(uid: String, base: OwnerProfileSnapshot? = null): OwnerProfileSnapshot? {
        if (preferences == null && personality == null && proactive == null) return null
        val pref = preferences
        val pers = personality
        val pro = proactive
        val latestUpdatedAt = maxOf(
            pref?.clientUpdatedAt ?: 0L,
            pers?.clientUpdatedAt ?: 0L,
            pro?.clientUpdatedAt ?: 0L
        )
        val latestDevice = listOfNotNull(
            pref?.updatedByDeviceId?.takeIf { it.isNotBlank() },
            pers?.updatedByDeviceId?.takeIf { it.isNotBlank() },
            pro?.updatedByDeviceId?.takeIf { it.isNotBlank() }
        ).firstOrNull().orEmpty()

        return (base ?: OwnerProfileSnapshot(ownerId = uid)).copy(
            ownerId = uid,
            userName = pref?.userName ?: base?.userName ?: "Friend",
            aiNickname = pref?.aiNickname ?: base?.aiNickname ?: "Yuzin",
            primaryLanguage = pref?.primaryLanguage ?: base?.primaryLanguage ?: "English",
            secondaryLanguages = pref?.secondaryLanguages ?: base?.secondaryLanguages ?: "Hindi, Spanish",
            voiceGender = pref?.voiceGender ?: base?.voiceGender ?: "Neutral",
            voiceName = pref?.voiceName ?: base?.voiceName ?: "",
            speakingSpeed = pref?.speakingSpeed ?: base?.speakingSpeed ?: 1.0f,
            speakingPitch = pref?.speakingPitch ?: base?.speakingPitch ?: 1.0f,
            autoSpeakResponse = pref?.autoSpeakResponse ?: base?.autoSpeakResponse ?: false,
            spokenResponseEnabled = pref?.spokenResponseEnabled ?: base?.spokenResponseEnabled ?: true,
            voiceConversationEnabled = pref?.voiceConversationEnabled ?: base?.voiceConversationEnabled ?: false,
            interruptWhileSpeaking = pref?.interruptWhileSpeaking ?: base?.interruptWhileSpeaking ?: true,
            isOnboardingCompleted = pref?.onboardingCompleted ?: base?.isOnboardingCompleted ?: false,
            currentPresetName = pref?.currentPresetName ?: base?.currentPresetName ?: "The Sarcastic Best Friend",
            interests = pref?.interests ?: base?.interests ?: "",
            wakeWordPhrase = pref?.wakeWordPhrase ?: base?.wakeWordPhrase ?: "Hey Yuzin",
            memoryEnabled = pref?.memoryEnabled ?: base?.memoryEnabled ?: true,
            ttsEngineMode = pref?.ttsEngineMode ?: base?.ttsEngineMode ?: "NEURAL_CLOUD",
            adaptivePacing = pref?.adaptivePacing ?: base?.adaptivePacing ?: "Balanced",
            conversationTone = pref?.conversationTone ?: base?.conversationTone ?: "Playful & Witty",
            codeSwitchingStyle = pref?.codeSwitchingStyle ?: base?.codeSwitchingStyle ?: "Natural",
            researchMode = pref?.researchMode ?: base?.researchMode ?: "AUTO",
            conversationGear = pref?.conversationGear ?: base?.conversationGear ?: "ADAPTIVE",
            humor = pers?.humor ?: base?.humor ?: 0.7f,
            sarcasm = pers?.sarcasm ?: base?.sarcasm ?: 0.5f,
            darkHumor = pers?.darkHumor ?: base?.darkHumor ?: 0.3f,
            directness = pers?.directness ?: base?.directness ?: 0.7f,
            debate = pers?.debate ?: base?.debate ?: 0.6f,
            emotionalSupport = pers?.emotionalSupport ?: base?.emotionalSupport ?: 0.7f,
            verbosity = pers?.verbosity ?: base?.verbosity ?: 0.45f,
            formality = pers?.formality ?: base?.formality ?: 0.1f,
            curiosity = pers?.curiosity ?: base?.curiosity ?: 0.8f,
            proactiveEnabled = pro?.proactiveEnabled ?: base?.proactiveEnabled ?: false,
            checkInsEnabled = pro?.checkInsEnabled ?: base?.checkInsEnabled ?: false,
            checkInFrequency = pro?.checkInFrequency ?: base?.checkInFrequency ?: "LOW",
            checkInTimeHour = pro?.checkInTimeHour ?: base?.checkInTimeHour ?: 14,
            checkInTimeMinute = pro?.checkInTimeMinute ?: base?.checkInTimeMinute ?: 0,
            dailySummaryEnabled = pro?.dailySummaryEnabled ?: base?.dailySummaryEnabled ?: false,
            morningSummaryHour = pro?.morningSummaryHour ?: base?.morningSummaryHour ?: 8,
            morningSummaryMinute = pro?.morningSummaryMinute ?: base?.morningSummaryMinute ?: 0,
            eveningSummaryHour = pro?.eveningSummaryHour ?: base?.eveningSummaryHour ?: 20,
            eveningSummaryMinute = pro?.eveningSummaryMinute ?: base?.eveningSummaryMinute ?: 0,
            dailySummaryPreference = pro?.dailySummaryPreference ?: base?.dailySummaryPreference ?: "MORNING",
            quietHoursEnabled = pro?.quietHoursEnabled ?: base?.quietHoursEnabled ?: true,
            quietHoursStartHour = pro?.quietHoursStartHour ?: base?.quietHoursStartHour ?: 22,
            quietHoursStartMinute = pro?.quietHoursStartMinute ?: base?.quietHoursStartMinute ?: 0,
            quietHoursEndHour = pro?.quietHoursEndHour ?: base?.quietHoursEndHour ?: 7,
            quietHoursEndMinute = pro?.quietHoursEndMinute ?: base?.quietHoursEndMinute ?: 0,
            allowUrgentDuringQuietHours = pro?.allowUrgentDuringQuietHours ?: base?.allowUrgentDuringQuietHours ?: false,
            profileUpdatedAt = latestUpdatedAt,
            updatedByDeviceId = latestDevice
        )
    }
}

data class CloudDeletionReport(
    val deletedDocumentsCount: Int,
    val failedCollections: List<String>,
    val errorMessage: String? = null
) {
    val isCompleteSuccess: Boolean
        get() = failedCollections.isEmpty() && errorMessage == null
}

interface CloudSyncListenerRegistration {
    fun remove()
}

interface CloudSyncTransport {
    suspend fun fetchUserBundle(uid: String): Result<RemoteUserBundle>
    suspend fun upsertRootAccount(
        uid: String,
        displayName: String,
        email: String,
        authProvider: String,
        activeNotificationDeviceId: String?
    ): Result<Unit>

    suspend fun upsertProfileSettings(
        uid: String,
        snapshot: OwnerProfileSnapshot,
        deviceId: String
    ): Result<Unit>

    suspend fun upsertSession(uid: String, session: ConversationSession, deviceId: String): Result<Unit>
    suspend fun upsertMessage(uid: String, message: ConversationMessage, deviceId: String): Result<Unit>
    suspend fun upsertMemory(uid: String, memory: MemoryItem, deviceId: String): Result<Unit>
    suspend fun upsertNote(uid: String, note: UserNote, deviceId: String): Result<Unit>
    suspend fun upsertTask(uid: String, task: UserTask, deviceId: String): Result<Unit>
    suspend fun upsertReminder(uid: String, reminder: ScheduledReminder, deviceId: String): Result<Unit>
    suspend fun upsertFollowUp(uid: String, followUp: ProactiveFollowUp, deviceId: String): Result<Unit>

    suspend fun registerDevice(uid: String, device: ConnectedDeviceInfo): Result<Unit>
    suspend fun fetchDevices(uid: String): Result<List<ConnectedDeviceInfo>>
    suspend fun removeDevice(uid: String, deviceId: String): Result<Unit>

    suspend fun deleteAllUserCloudData(uid: String): CloudDeletionReport

    fun observeUserChanges(
        uid: String,
        onRemoteChange: () -> Unit,
        onListenerError: (String) -> Unit
    ): CloudSyncListenerRegistration
}
