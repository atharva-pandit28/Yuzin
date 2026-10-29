package com.example.domain.speech

import kotlinx.coroutines.flow.StateFlow

enum class TtsEngineMode {
    NEURAL_CLOUD,  // Google Cloud Neural2 high-fidelity lifelike neural speech
    DEVICE_SYSTEM  // Android system TextToSpeech (local on-device)
}

enum class HindiVoiceAvailability {
    CHECKING,
    AVAILABLE,
    MISSING_DATA,
    NOT_SUPPORTED
}

data class NeuralVoiceDescriptor(
    val voiceId: String,
    val displayName: String,
    val languageCode: String,
    val gender: String, // "Masculine", "Feminine"
    val description: String
)

interface SpeechSynthesizer {
    val providerName: String
    val isSpeaking: StateFlow<Boolean>

    suspend fun speak(
        text: String,
        voiceId: String,
        gender: String,
        language: String,
        speakingRate: Float,
        pitch: Float,
        onStart: (() -> Unit)? = null,
        onDone: (() -> Unit)? = null,
        onError: ((String) -> Unit)? = null
    )

    fun stop()
    fun shutdown()
}
