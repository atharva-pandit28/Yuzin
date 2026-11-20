package com.example.domain.wake

import java.util.Locale

/**
 * Normalizes speech input and evaluates whether it matches "Yuzin",
 * a user-configured assistant nickname, or a custom wake phrase.
 *
 * Note: This operates on text transcripts produced by Android SpeechRecognizer.
 * It keeps "Yuzin" as the product identity regardless of custom nicknames.
 */
object WakePhraseDetector {

    // Common phonetic transcriptions of "Yuzin" from Android SpeechRecognizer
    private val DEFAULT_PHONETIC_VARIANTS = listOf(
        "yuzin", "youzin", "yujin", "yoozin", "yozin", "use in", "you zen", "euzin", "yuzen"
    )

    private val PREFIX_VARIANTS = listOf("hey", "ok", "okay", "hi", "namaste", "suno", "arrey", "hello")

    private val PRESET_WAKE_PHRASES = listOf(
        "Hey Yuzin",
        "Hey Buddy",
        "Suno Yuzin"
    )

    fun presetWakePhrases(): List<String> = PRESET_WAKE_PHRASES

    /**
     * Parses custom wake phrase field (supports single phrase or comma/newline-separated variants).
     */
    fun parseCustomPhrases(customWakePhrase: String): List<String> {
        return customWakePhrase
            .split(',', ';', '\n')
            .map { normalize(it) }
            .filter { it.length >= 3 }
            .distinct()
    }

    /**
     * Determines whether the transcribed speech matches any active wake phrase.
     */
    fun isWakePhraseMatch(
        input: String,
        nickname: String = "Yuzin",
        customWakePhrase: String = "Hey Yuzin"
    ): Boolean {
        val cleanInput = normalize(input)
        if (cleanInput.isBlank()) return false

        // 1. Always recognize default product name "Yuzin" and common phonetic variants
        for (variant in DEFAULT_PHONETIC_VARIANTS) {
            if (matchesPhrase(cleanInput, variant)) return true
            for (prefix in PREFIX_VARIANTS) {
                if (matchesPhrase(cleanInput, "$prefix $variant")) return true
            }
        }

        // 2. Check user-configured assistant nickname (user preference, >= 2 chars)
        val cleanNickname = normalize(nickname)
        if (cleanNickname.length >= 2) {
            if (matchesPhrase(cleanInput, cleanNickname)) return true
            for (prefix in PREFIX_VARIANTS) {
                if (matchesPhrase(cleanInput, "$prefix $cleanNickname")) return true
            }
        }

        // 3. Check user-configured custom wake phrase(s) (e.g., "Hey Buddy", "Suno Dost")
        for (phrase in parseCustomPhrases(customWakePhrase)) {
            if (matchesPhrase(cleanInput, phrase)) return true
        }

        return false
    }

    /**
     * Returns true if any part-match occurs on whole-word boundaries or prefix.
     */
    private fun matchesPhrase(input: String, phrase: String): Boolean {
        if (phrase.isBlank()) return false
        val pattern = Regex("""(?i)\b${Regex.escape(phrase)}\b""")
        if (pattern.containsMatchIn(input)) return true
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
     * Formats the primary active trigger phrase to show honestly in UI / notifications.
     */
    fun primaryDisplayPhrase(nickname: String, customWakePhrase: String): String {
        val custom = customWakePhrase.trim()
        if (custom.isNotBlank()) return custom
        val cleanNick = nickname.trim()
        return if (cleanNick.isNotBlank() && !cleanNick.equals("Yuzin", ignoreCase = true)) {
            "Hey $cleanNick"
        } else {
            "Hey Yuzin"
        }
    }

    /**
     * Extracts trailing user query after the wake phrase has been stripped.
     * e.g., "Hey Buddy what's the weather" -> "what's the weather"
     */
    fun extractTrailingCommand(input: String, nickname: String, customWakePhrase: String): String {
        var text = input.trim()
        val phrasesToStrip = mutableListOf<String>()
        for (variant in DEFAULT_PHONETIC_VARIANTS) {
            for (prefix in PREFIX_VARIANTS) {
                phrasesToStrip.add("$prefix $variant")
            }
            phrasesToStrip.add(variant)
        }

        val cleanNick = normalize(nickname)
        if (cleanNick.length >= 2) {
            for (prefix in PREFIX_VARIANTS) {
                phrasesToStrip.add("$prefix $cleanNick")
            }
            phrasesToStrip.add(cleanNick)
        }

        for (phrase in parseCustomPhrases(customWakePhrase)) {
            phrasesToStrip.add(phrase)
        }

        val uniqueSorted = phrasesToStrip.distinct().sortedByDescending { it.length }
        for (phrase in uniqueSorted) {
            val pattern = Regex("""(?i)^\s*${Regex.escape(phrase)}[,:\s]*""")
            if (pattern.containsMatchIn(text)) {
                text = text.replace(pattern, "").trim()
                break
            }
        }
        return text
    }
}
