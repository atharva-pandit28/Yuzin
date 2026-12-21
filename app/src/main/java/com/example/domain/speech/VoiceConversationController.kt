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
    private val LEADING_VOICE_FILLER_REGEX = Regex("""^(?:um+|uh+|er+|ah+)[,.\s]+""", RegexOption.IGNORE_CASE)

    fun normalize(rawInput: String, fromVoice: Boolean = false): String {
        if (rawInput.isEmpty()) return ""
        var cleaned = rawInput
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .replace(CONTROL_CHARS_REGEX, "")
            .replace(ZERO_WIDTH_NON_JOINERS_REGEX, "")

        if (fromVoice) {
            var candidate = cleaned.replace('\n', ' ').trim()
            while (true) {
                val updated = LEADING_VOICE_FILLER_REGEX.replace(candidate, "").trim()
                if (updated == candidate || updated.isEmpty()) break
                candidate = updated
            }
            if (candidate.isNotEmpty()) {
                cleaned = candidate
            }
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

/**
 * Formats assistant replies cleanly for spoken TextToSpeechService output by stripping
 * markdown/URLs/code blocks and bounding sentence count without changing meaning.
 */
object SpokenResponseFormatter {
    fun format(
        rawReply: String,
        maxSentences: Int = 4,
        behavior: SpokenResponseBehavior = SpokenResponseBehavior.BALANCED
    ): String {
        return NaturalSpeechPreparer.prepareForSpeech(
            rawReply = rawReply,
            behavior = behavior,
            maxSentencesOverride = maxSentences
        )
    }

    fun formatForBehavior(
        rawReply: String,
        behavior: SpokenResponseBehavior
    ): String {
        return NaturalSpeechPreparer.prepareForSpeech(
            rawReply = rawReply,
            behavior = behavior,
            maxSentencesOverride = null
        )
    }
}

