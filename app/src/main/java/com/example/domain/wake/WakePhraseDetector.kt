package com.example.domain.wake

import java.util.Locale

/**
 * Normalizes speech input and evaluates whether it matches "Yuzin",
 * a user-configured AI nickname, or a custom wake phrase.
 */
object WakePhraseDetector {

    // Common phonetic transcriptions of "Yuzin" from Android SpeechRecognizer
    private val DEFAULT_PHONETIC_VARIANTS = listOf(
        "yuzin", "youzin", "yujin", "yoozin", "yozin", "use in", "you zen", "euzin", "yuzen"
    )

    private val PREFIX_VARIANTS = listOf("hey", "ok", "okay", "hi", "namaste", "suno", "arrey", "hello")

    /**
     * Determines whether the transcribed speech matches any active wake phrase.
     *
     * @param input Raw transcript from speech recognizer
     * @param nickname User's configured assistant nickname (e.g., "Jarvis", "Dost", "Yuzin")
     * @param customWakePhrase Optional custom wake phrase configured by user (e.g., "Hey Dost", "Wake up Yuzin")
     * @return True if a valid wake trigger is detected
     */
    fun isWakePhraseMatch(
        input: String,
        nickname: String = "Yuzin",
        customWakePhrase: String = "Hey Yuzin"
    ): Boolean {
        val cleanInput = normalize(input)
        if (cleanInput.isBlank()) return false

        // 1. Check default product name "Yuzin" and its common phonetic variants
        for (variant in DEFAULT_PHONETIC_VARIANTS) {
            if (matchesPhrase(cleanInput, variant)) return true
            for (prefix in PREFIX_VARIANTS) {
                if (matchesPhrase(cleanInput, "$prefix $variant")) return true
            }
        }

        // 2. Check user-configured assistant nickname (if set and not empty)
        val cleanNickname = normalize(nickname)
        if (cleanNickname.length >= 2) {
            if (matchesPhrase(cleanInput, cleanNickname)) return true
            for (prefix in PREFIX_VARIANTS) {
                if (matchesPhrase(cleanInput, "$prefix $cleanNickname")) return true
            }
        }

        // 3. Check user-configured custom wake phrase
        val cleanCustomPhrase = normalize(customWakePhrase)
        if (cleanCustomPhrase.length >= 3) {
            if (matchesPhrase(cleanInput, cleanCustomPhrase)) return true
        }

        return false
    }

    /**
     * Checks if the target phrase appears as whole words in the input.
     */
    private fun matchesPhrase(input: String, phrase: String): Boolean {
        if (phrase.isBlank()) return false
        val pattern = Regex("""(?i)\b${Regex.escape(phrase)}\b""")
        if (pattern.containsMatchIn(input)) return true

        // Also allow matching if the phrase is at the very beginning of a command
        // e.g. "Yuzin what time is it"
        return input.startsWith(phrase, ignoreCase = true)
    }

    /**
     * Normalizes text by lowercasing, removing punctuation, and collapsing whitespace.
     */
    fun normalize(raw: String): String {
        return raw.lowercase(Locale.ROOT)
            .replace(Regex("""[^\p{L}\p{Nd}\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    /**
     * Extracts trailing user query after the wake phrase has been stripped.
     * e.g., "Hey Yuzin what's the weather" -> "what's the weather"
     */
    fun extractTrailingCommand(input: String, nickname: String, customWakePhrase: String): String {
        var text = input.trim()
        val phrasesToStrip = mutableListOf("hey yuzin", "ok yuzin", "yuzin")
        if (nickname.isNotBlank()) {
            phrasesToStrip.add("hey ${nickname.trim().lowercase(Locale.ROOT)}")
            phrasesToStrip.add(nickname.trim().lowercase(Locale.ROOT))
        }
        if (customWakePhrase.isNotBlank()) {
            phrasesToStrip.add(customWakePhrase.trim().lowercase(Locale.ROOT))
        }

        // Sort by longest phrase first to strip most specific match
        phrasesToStrip.sortByDescending { it.length }

        for (phrase in phrasesToStrip) {
            val pattern = Regex("""(?i)^\s*${Regex.escape(phrase)}[,:\s]*""")
            if (pattern.containsMatchIn(text)) {
                text = text.replace(pattern, "").trim()
                break
            }
        }
        return text
    }
}
