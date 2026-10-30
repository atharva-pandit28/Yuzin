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
    val autoSpeakResponse: Boolean = true,
    val spokenResponseEnabled: Boolean = true,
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
    val researchMode: String = "AUTO" // "AUTO", "ALWAYS", "OFF"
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
}
