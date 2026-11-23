package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "user_profile")
data class UserProfile(
    @PrimaryKey val id: Int = 1,
    val userName: String = "Friend",
    val aiNickname: String = "Yuzin",
    val primaryLanguage: String = "English",
    val secondaryLanguages: String = "Hindi, Spanish",
    val voiceGender: String = "Neutral", // "Masculine", "Feminine", "Neutral"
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
    val wakeWordEnabled: Boolean = false,
    val wakeWordPhrase: String = "Hey Yuzin",
    val memoryEnabled: Boolean = true,
    val ttsEngineMode: String = "NEURAL_CLOUD", // "NEURAL_CLOUD" or "DEVICE_SYSTEM"
    
    // Personality sliders serialized or stored
    val humor: Float = 0.7f,
    val sarcasm: Float = 0.5f,
    val darkHumor: Float = 0.3f,
    val directness: Float = 0.7f,
    val debate: Float = 0.6f,
    val emotionalSupport: Float = 0.7f,
    val verbosity: Float = 0.45f,
    val formality: Float = 0.1f,
    val curiosity: Float = 0.8f,

    // Adaptive style & learned communication preferences
    val adaptivePacing: String = "Balanced",       // "Concise", "Balanced", "In-Depth"
    val conversationTone: String = "Playful & Witty", // "Balanced Companion", "Playful & Witty", "Thoughtful & Philosophical", "Direct & Challenging", "Gentle & Supportive"
    val codeSwitchingStyle: String = "Natural",     // "Natural", "Pure Language", "Casual Slang"
    val inferredShortMessageCount: Int = 0,
    val inferredLongMessageCount: Int = 0,
    val inferredHindiCount: Int = 0,
    val inferredEnglishCount: Int = 0,
    val researchMode: String = "AUTO", // "AUTO", "ALWAYS", "OFF"

    // Phase 6 & 12: Proactive Companion & Automation (Strictly Opt-in)
    val proactiveEnabled: Boolean = false,
    val checkInsEnabled: Boolean = false,
    val checkInFrequency: String = "LOW", // "MINIMAL", "LOW", "BALANCED" (also supports legacy "ONCE_DAILY", "TWICE_DAILY", "EVERY_6_HOURS")
    val checkInTimeHour: Int = 14,
    val checkInTimeMinute: Int = 0,
    val dailySummaryEnabled: Boolean = false,
    val morningSummaryHour: Int = 8,
    val morningSummaryMinute: Int = 0,
    val eveningSummaryHour: Int = 20,
    val eveningSummaryMinute: Int = 0,
    val dailySummaryPreference: String = "MORNING", // "MORNING", "EVENING", "BOTH"
    val quietHoursEnabled: Boolean = true,
    val quietHoursStartHour: Int = 22, // 10:00 PM
    val quietHoursStartMinute: Int = 0,
    val quietHoursEndHour: Int = 7,   // 7:00 AM
    val quietHoursEndMinute: Int = 0,
    val allowUrgentDuringQuietHours: Boolean = false,
    val globalNotificationsPaused: Boolean = false,
    val hasRequestedNotificationPermission: Boolean = false,
    val notificationPermissionDenied: Boolean = false,
    val reminderNotificationsEnabled: Boolean = true,
    val spokenRemindersEnabled: Boolean = true,
    val followUpNotificationsEnabled: Boolean = true,
    val briefingNotificationsEnabled: Boolean = true,
    val calendarAccessForBriefingEnabled: Boolean = false,
    val lastCheckInDeliveredEpochMillis: Long = 0L,
    val lastDailyBriefingDeliveredDateKey: String = "",
    val conversationGear: String = "ADAPTIVE", // "FRIEND", "ASSISTANT", "DEBATE", "ADAPTIVE"
    val themeMode: String = "SYSTEM",          // "SYSTEM", "DARK", "LIGHT"

    // Phase 11: Quick Activation & Privacy Controls (All Opt-In / Default OFF)
    val autoListenOnOpen: Boolean = false,
    val notificationShortcutEnabled: Boolean = false,
    val backgroundListeningEnabled: Boolean = false,

    // Phase 13: Account & Cloud Sync Metadata (device-local flags stay local)
    val ownerId: String = "local_user",
    val profileUpdatedAt: Long = 0L,
    val lastSyncedAt: Long = 0L,
    val updatedByDeviceId: String = "",
    val migratedGuestToUid: String = ""
) {
    fun toPersonalityProfile(): PersonalityProfile {
        return PersonalityProfile(
            humor = humor,
            sarcasm = sarcasm,
            darkHumor = darkHumor,
            directness = directness,
            debate = debate,
            emotionalSupport = emotionalSupport,
            verbosity = verbosity,
            formality = formality,
            curiosity = curiosity
        )
    }

    fun toOwnerSnapshot(targetOwnerId: String = ownerId): OwnerProfileSnapshot {
        return OwnerProfileSnapshot(
            ownerId = targetOwnerId,
            userName = userName,
            aiNickname = aiNickname,
            primaryLanguage = primaryLanguage,
            secondaryLanguages = secondaryLanguages,
            voiceGender = voiceGender,
            voiceName = voiceName,
            speakingSpeed = speakingSpeed,
            speakingPitch = speakingPitch,
            autoSpeakResponse = autoSpeakResponse,
            spokenResponseEnabled = spokenResponseEnabled,
            voiceConversationEnabled = voiceConversationEnabled,
            interruptWhileSpeaking = interruptWhileSpeaking,
            isOnboardingCompleted = isOnboardingCompleted,
            currentPresetName = currentPresetName,
            interests = interests,
            wakeWordPhrase = wakeWordPhrase,
            memoryEnabled = memoryEnabled,
            ttsEngineMode = ttsEngineMode,
            humor = humor,
            sarcasm = sarcasm,
            darkHumor = darkHumor,
            directness = directness,
            debate = debate,
            emotionalSupport = emotionalSupport,
            verbosity = verbosity,
            formality = formality,
            curiosity = curiosity,
            adaptivePacing = adaptivePacing,
            conversationTone = conversationTone,
            codeSwitchingStyle = codeSwitchingStyle,
            researchMode = researchMode,
            conversationGear = conversationGear,
            proactiveEnabled = proactiveEnabled,
            checkInsEnabled = checkInsEnabled,
            checkInFrequency = checkInFrequency,
            checkInTimeHour = checkInTimeHour,
            checkInTimeMinute = checkInTimeMinute,
            dailySummaryEnabled = dailySummaryEnabled,
            morningSummaryHour = morningSummaryHour,
            morningSummaryMinute = morningSummaryMinute,
            eveningSummaryHour = eveningSummaryHour,
            eveningSummaryMinute = eveningSummaryMinute,
            dailySummaryPreference = dailySummaryPreference,
            quietHoursEnabled = quietHoursEnabled,
            quietHoursStartHour = quietHoursStartHour,
            quietHoursStartMinute = quietHoursStartMinute,
            quietHoursEndHour = quietHoursEndHour,
            quietHoursEndMinute = quietHoursEndMinute,
            allowUrgentDuringQuietHours = allowUrgentDuringQuietHours,
            profileUpdatedAt = profileUpdatedAt,
            lastSyncedAt = lastSyncedAt,
            updatedByDeviceId = updatedByDeviceId,
            migratedGuestToUid = migratedGuestToUid
        )
    }

    fun applyOwnerSnapshotPreserveDeviceLocal(snapshot: OwnerProfileSnapshot): UserProfile {
        return copy(
            ownerId = snapshot.ownerId,
            userName = snapshot.userName,
            aiNickname = snapshot.aiNickname,
            primaryLanguage = snapshot.primaryLanguage,
            secondaryLanguages = snapshot.secondaryLanguages,
            voiceGender = snapshot.voiceGender,
            voiceName = snapshot.voiceName,
            speakingSpeed = snapshot.speakingSpeed,
            speakingPitch = snapshot.speakingPitch,
            autoSpeakResponse = snapshot.autoSpeakResponse,
            spokenResponseEnabled = snapshot.spokenResponseEnabled,
            voiceConversationEnabled = snapshot.voiceConversationEnabled,
            interruptWhileSpeaking = snapshot.interruptWhileSpeaking,
            isOnboardingCompleted = snapshot.isOnboardingCompleted,
            currentPresetName = snapshot.currentPresetName,
            interests = snapshot.interests,
            wakeWordPhrase = snapshot.wakeWordPhrase,
            memoryEnabled = snapshot.memoryEnabled,
            ttsEngineMode = snapshot.ttsEngineMode,
            humor = snapshot.humor,
            sarcasm = snapshot.sarcasm,
            darkHumor = snapshot.darkHumor,
            directness = snapshot.directness,
            debate = snapshot.debate,
            emotionalSupport = snapshot.emotionalSupport,
            verbosity = snapshot.verbosity,
            formality = snapshot.formality,
            curiosity = snapshot.curiosity,
            adaptivePacing = snapshot.adaptivePacing,
            conversationTone = snapshot.conversationTone,
            codeSwitchingStyle = snapshot.codeSwitchingStyle,
            researchMode = snapshot.researchMode,
            conversationGear = snapshot.conversationGear,
            proactiveEnabled = snapshot.proactiveEnabled,
            checkInsEnabled = snapshot.checkInsEnabled,
            checkInFrequency = snapshot.checkInFrequency,
            checkInTimeHour = snapshot.checkInTimeHour,
            checkInTimeMinute = snapshot.checkInTimeMinute,
            dailySummaryEnabled = snapshot.dailySummaryEnabled,
            morningSummaryHour = snapshot.morningSummaryHour,
            morningSummaryMinute = snapshot.morningSummaryMinute,
            eveningSummaryHour = snapshot.eveningSummaryHour,
            eveningSummaryMinute = snapshot.eveningSummaryMinute,
            dailySummaryPreference = snapshot.dailySummaryPreference,
            quietHoursEnabled = snapshot.quietHoursEnabled,
            quietHoursStartHour = snapshot.quietHoursStartHour,
            quietHoursStartMinute = snapshot.quietHoursStartMinute,
            quietHoursEndHour = snapshot.quietHoursEndHour,
            quietHoursEndMinute = snapshot.quietHoursEndMinute,
            allowUrgentDuringQuietHours = snapshot.allowUrgentDuringQuietHours,
            profileUpdatedAt = snapshot.profileUpdatedAt,
            lastSyncedAt = snapshot.lastSyncedAt,
            updatedByDeviceId = snapshot.updatedByDeviceId,
            migratedGuestToUid = snapshot.migratedGuestToUid
        )
    }
}
