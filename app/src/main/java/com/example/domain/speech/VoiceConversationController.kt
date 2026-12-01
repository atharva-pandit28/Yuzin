package com.example.domain.speech

enum class UnifiedConversationTurnPhase {
    IDLE,
    LISTENING,
    PROCESSING_SPEECH,
    GENERATING_REPLY,
    SPEAKING,
    ERROR,
    CANCELLED
}

enum class ConversationInputChannel {
    NONE,
    TEXT,
    VOICE
}

data class VoiceConversationUiState(
    val turnPhase: UnifiedConversationTurnPhase = UnifiedConversationTurnPhase.IDLE,
    val lastInputChannel: ConversationInputChannel = ConversationInputChannel.NONE,
    val activeTurnId: Long = 0L,
    val isTranscriptEditable: Boolean = false,
    val canInterruptSpeaking: Boolean = false,
    val canRetryVoice: Boolean = false,
    val statusLabel: String = "Ready"
)

data class TtsPlaybackTelemetry(
    val lastLocale: String = "en-IN",
    val chunkCount: Int = 0,
    val wasInterrupted: Boolean = false,
    val lastOutcome: String = "IDLE"
)

/**
 * Normalizes both typed text and recognized speech transcripts before entering
 * [com.example.domain.ai.ConversationEngine] without translating or altering user intent.
 */
object ConversationInputNormalizer {
    private val CONTROL_CHARS_REGEX = Regex("""[\u0000-\u0008\u000B\u000C\u000E-\u001F\u007F]""")
    private val ZERO_WIDTH_NON_JOINERS_REGEX = Regex("""[\u200B\uFEFF]""")
    private val INLINE_WHITESPACE_REGEX = Regex("""[ \t]+""")
    private val EXCESS_NEWLINES_REGEX = Regex("""\n{3,}""")

    fun normalize(rawInput: String, fromVoice: Boolean = false): String {
        if (rawInput.isEmpty()) return ""
        var cleaned = rawInput
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(CONTROL_CHARS_REGEX, "")
            .replace(ZERO_WIDTH_NON_JOINERS_REGEX, "")

        if (fromVoice) {
            cleaned = cleaned.replace('\n', ' ')
        } else {
            cleaned = cleaned.replace(EXCESS_NEWLINES_REGEX, "\n\n")
        }

        return cleaned
            .replace(INLINE_WHITESPACE_REGEX, " ")
            .lines()
            .joinToString("\n") { it.trim() }
            .trim()
    }
}
