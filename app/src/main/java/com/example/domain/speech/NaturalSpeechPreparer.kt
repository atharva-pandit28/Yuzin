package com.example.domain.speech

import com.example.domain.conversation.ConversationTone
import com.example.domain.conversation.EmotionAnalysisResult
import com.example.domain.conversation.EmotionCategory
import com.example.domain.conversation.ResponseStylePlan
import java.util.Locale

/**
 * User-configurable spoken response verbosity preference persisted via Preferences DataStore
 * (keeps Room DB v16 completely untouched).
 */
enum class SpokenResponseBehavior(
    val displayLabel: String,
    val description: String,
    val defaultMaxSentences: Int,
    val defaultMaxChars: Int
) {
    CONCISE(
        displayLabel = "Concise",
        description = "Quick 1–2 sentence spoken summaries",
        defaultMaxSentences = 2,
        defaultMaxChars = 280
    ),
    BALANCED(
        displayLabel = "Natural",
        description = "Conversational 3–4 sentence replies",
        defaultMaxSentences = 4,
        defaultMaxChars = 560
    ),
    DETAILED(
        displayLabel = "Detailed",
        description = "Full explanations broken into paused chunks",
        defaultMaxSentences = 10,
        defaultMaxChars = 1400
    );

    companion object {
        fun fromName(raw: String?): SpokenResponseBehavior {
            if (raw.isNullOrBlank()) return BALANCED
            return entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: BALANCED
        }
    }
}

/**
 * Conservative, natural prosody adjustments derived from Phase 34 emotional context.
 * Always stays within natural human-sounding bounds and never introduces artificial
 * enthusiasm during serious, stressed, disappointed, or distress conversations.
 */
data class SpeechProsodyProfile(
    val rateMultiplier: Float = 1.0f,
    val pitchMultiplier: Float = 1.0f,
    val maxPauseChunkChars: Int = 240,
    val styleLabel: String = "balanced",
    val calmModeActive: Boolean = false
) {
    fun applyToSpeed(baseSpeed: Float): Float = (baseSpeed * rateMultiplier).coerceIn(0.65f, 1.75f)
    fun applyToPitch(basePitch: Float): Float = (basePitch * pitchMultiplier).coerceIn(0.80f, 1.20f)
}

/**
 * Single source of truth for preparing Yuzin's written replies into natural, expressive,
 * abbreviation-safe, pause-aware spoken text for Android TextToSpeechService.
 *
 * Strictly preserves written meaning while stripping visual-only syntax (markdown, URLs,
 * citations, code blocks, emojis, repetitive filler openers).
 */
object NaturalSpeechPreparer {

    private const val SENTENCE_DOT_PLACEHOLDER = "\uE000"

    private val NON_BREAKING_ABBREVIATIONS = listOf(
        "Dr", "Mr", "Mrs", "Ms", "Prof", "Sr", "Jr", "St", "Ave", "No", "Fig", "Sec", "Ch",
        "vs", "etc", "approx", "est", "min", "max", "e.g", "i.e", "a.m", "p.m", "U.S", "U.K"
    )

    private val REPETITIVE_INTRO_PATTERNS = listOf(
        Regex("""^(?:sure|certainly|absolutely|of course|definitely)[!,.\s]+(?:i(?:'d| would)\s+be\s+(?:happy|glad)\s+to\s+help(?: you)?(?:\s+with\s+that)?[!,.\s]*)?""", RegexOption.IGNORE_CASE),
        Regex("""^(?:great|good|excellent|wonderful)\s+question[!,.\s]+""", RegexOption.IGNORE_CASE),
        Regex("""^i(?:'d| would)\s+be\s+(?:happy|glad)\s+to\s+(?:help|explain|answer)(?:\s+(?:with\s+)?that)?[!,.\s]+""", RegexOption.IGNORE_CASE),
        Regex("""^here(?:'s| is)\s+(?:what\s+you\s+need\s+to\s+know|the\s+information|an\s+explanation)[:!,.\s]+""", RegexOption.IGNORE_CASE),
        Regex("""^(?:बिल्कुल|ज़रूर|जी\s+बिल्कुल|अच्छा\s+सवाल\s+है)[!,।.\s]+"""),
        Regex("""^(?:bilkul|zaroor|accha\s+sawal\s+hai)[!,.\s]+""", RegexOption.IGNORE_CASE)
    )

    private val MONTH_NAMES = arrayOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December"
    )

    private val SYSTEM_TAG_PATTERNS = listOf(
        Regex("""\[MEMORY:\s*[^\]]+\]""", RegexOption.IGNORE_CASE),
        Regex("""\[Research Notice:\s*[^\]]+\]""", RegexOption.IGNORE_CASE),
        Regex("""\[Verification Caveat:\s*[^\]]+\]""", RegexOption.IGNORE_CASE),
        Regex("""\[Note:\s*[^\]]+\]""", RegexOption.IGNORE_CASE),
        Regex("""\[\s*(?:(?:source|ref|citation|doc)\s*)?\d+(?:\s*,\s*\d+)*\s*]""", RegexOption.IGNORE_CASE),
        Regex("""【[^】]+】""")
    )

    private val ISO_DATE_REGEX = Regex("""\b(\d{4})-(\d{2})-(\d{2})\b""")
    private val SLASH_DATE_REGEX = Regex("""\b(\d{1,2})/(\d{1,2})/(\d{4})\b""")

    private fun stripEmojis(input: String): String {
        val sb = StringBuilder(input.length)
        var i = 0
        while (i < input.length) {
            val cp = input.codePointAt(i)
            val charCount = Character.charCount(cp)
            val isEmojiOrDingbat = cp in 0x1F000..0x1FAFF ||
                cp in 0x2600..0x27BF ||
                cp in 0x23E9..0x23FA ||
                cp == 0x2B50 ||
                cp == 0x2B55 ||
                cp == 0x200D ||
                cp == 0xFE0F
            if (!isEmojiOrDingbat) {
                sb.appendCodePoint(cp)
            }
            i += charCount
        }
        return sb.toString()
    }

    /**
     * Cleans visual-only artifacts and normalizes abbreviations, dates, currency, units, and
     * pauses without truncating sentence count. Suitable for direct TTS playback.
     */
    fun cleanForSpeech(
        raw: String,
        stripRepetitiveIntro: Boolean = true
    ): String {
        if (raw.isBlank()) return ""
        var text = raw.replace("\r\n", "\n").replace('\r', '\n')

        SYSTEM_TAG_PATTERNS.forEach { regex ->
            text = text.replace(regex, "")
        }

        // Remove code blocks and inline formatting without losing spoken meaning
        text = text.replace(Regex("""```[\s\S]*?```"""), " Code snippet omitted. ")
        text = text.replace(Regex("""`([^`]+)`"""), "$1")
        text = text.replace(Regex("""\[([^\]]+)\]\((https?://[^\)]+)\)"""), "$1")
        text = text.replace(Regex("""~~([^~]+)~~"""), "$1")
        text = text.replace(Regex("""\*{1,3}([^*]+)\*{1,3}"""), "$1")
        text = text.replace(Regex("""_{1,3}([^_]+)_{1,3}"""), "$1")
        text = text.replace(Regex("""(?m)^>\s*"""), "")
        text = text.replace(Regex("""(?m)^[-*_]{3,}\s*$"""), "")
        text = text.replace(Regex("""(?m)^#{1,6}\s*(.+)$""")) { m ->
            val line = m.groupValues[1].trim()
            if (line.endsWith(".") || line.endsWith(":") || line.endsWith("?") || line.endsWith("!") || line.endsWith("।")) {
                line
            } else {
                "$line."
            }
        }
        text = text.replace(Regex("""(?m)^\s*[\*\-\•]\s+"""), "")
        text = text.replace(Regex("""(?m)^\s*\d+[.)]\s+"""), "")
        text = text.replace(Regex("""https?://\S+"""), "")
        text = text.replace(Regex("""\bwww\.\S+""", RegexOption.IGNORE_CASE), "")
        text = text.replace(Regex("""\s*\|\s*"""), ", ")
        text = stripEmojis(text)
        text = text.replace(Regex("""[*_`#>]"""), "")

        // Convert ISO and DD/MM/YYYY dates into natural spoken forms
        text = ISO_DATE_REGEX.replace(text) { m ->
            val year = m.groupValues[1]
            val month = m.groupValues[2].toIntOrNull()
            val day = m.groupValues[3].toIntOrNull()
            if (month != null && month in 1..12 && day != null && day in 1..31) {
                "$day ${MONTH_NAMES[month - 1]} $year"
            } else {
                m.value
            }
        }
        text = SLASH_DATE_REGEX.replace(text) { m ->
            val day = m.groupValues[1].toIntOrNull()
            val month = m.groupValues[2].toIntOrNull()
            val year = m.groupValues[3]
            if (month != null && month in 1..12 && day != null && day in 1..31) {
                "$day ${MONTH_NAMES[month - 1]} $year"
            } else {
                m.value
            }
        }

        // Normalize common written abbreviations & symbols for natural pronunciation
        text = text.replace(Regex("""\be\.g\.?,?\s*""", RegexOption.IGNORE_CASE), "for example, ")
        text = text.replace(Regex("""\bi\.e\.?,?\s*""", RegexOption.IGNORE_CASE), "that is, ")
        text = text.replace(Regex("""\bDr\.\s+"""), "Doctor ")
        text = text.replace(Regex("""\bMr\.\s+"""), "Mister ")
        text = text.replace(Regex("""\bMrs\.\s+"""), "Missus ")
        text = text.replace(Regex("""\bProf\.\s+"""), "Professor ")
        text = text.replace(Regex("""\bvs\.?\b""", RegexOption.IGNORE_CASE), "versus")
        text = text.replace(Regex("""\bapprox\.?\b""", RegexOption.IGNORE_CASE), "approximately")
        text = text.replace(Regex("""\betc\.?\b""", RegexOption.IGNORE_CASE), "etcetera")
        text = text.replace(Regex("""\bNo\.\s*(\d)"""), "number $1")
        text = text.replace("°C", " degrees Celsius")
        text = text.replace("°F", " degrees Fahrenheit")
        text = text.replace(Regex("""(\d)\s*%"""), "$1 percent")
        text = text.replace(Regex("""₹\s*(\d+(?:[.,]\d+)?)"""), "$1 rupees")
        text = text.replace(Regex("""\$\s*(\d+(?:[.,]\d+)?)"""), "$1 dollars")
        text = text.replace(Regex("""\s+&\s+"""), " and ")
        text = text.replace("km/h", "kilometers per hour")
        text = text.replace("km/s", "kilometers per second")
        text = text.replace(Regex("""(\d)\s*ms\b""", RegexOption.IGNORE_CASE), "$1 milliseconds")
        text = text.replace(Regex("""\bYuzin\b""", RegexOption.IGNORE_CASE), "Yuzin")
        text = text.replace(Regex("""\bAPI\b"""), "A P I")
        text = text.replace(Regex("""\bTTS\b"""), "T T S")
        text = text.replace(Regex("""\bSTT\b"""), "S T T")

        // Preserve natural pauses at line breaks rather than smashing lines together
        text = text.replace(Regex("""([.!?।:])\s*\n+"""), "$1 ")
        text = text.replace(Regex("""\n{2,}"""), ". ")
        text = text.replace(Regex("""\n+"""), ", ")
        text = text.replace(Regex("""\s*,\s*\."""), ".")
        text = text.replace(Regex("""\.\s*\."""), ".")
        text = text.replace(Regex("""\s+([!?.,])"""), "$1")
        text = text.replace(Regex("""\s{2,}"""), " ").trim()

        if (stripRepetitiveIntro && text.length > 40) {
            for (pattern in REPETITIVE_INTRO_PATTERNS) {
                val stripped = pattern.replace(text, "").trim()
                if (stripped.length >= 16 && stripped != text) {
                    text = stripped
                    break
                }
            }
        }

        return text.replace(Regex("""^\s*[,;:\-]+\s*"""), "").trim()
    }

    /**
     * Formats an assistant reply for spoken output obeying [behavior] or an explicit
     * [maxSentencesOverride] without chopping mid-sentence or distorting meaning.
     */
    fun prepareForSpeech(
        rawReply: String,
        behavior: SpokenResponseBehavior = SpokenResponseBehavior.BALANCED,
        maxSentencesOverride: Int? = null,
        stripRepetitiveIntro: Boolean = true
    ): String {
        val cleaned = cleanForSpeech(rawReply, stripRepetitiveIntro = stripRepetitiveIntro)
        if (cleaned.isEmpty()) return ""

        val maxSentences = (maxSentencesOverride ?: behavior.defaultMaxSentences).coerceAtLeast(1)
        val maxChars = if (maxSentencesOverride != null) {
            maxOf(behavior.defaultMaxChars, maxSentencesOverride * 180)
        } else {
            behavior.defaultMaxChars
        }

        val sentences = splitSentencesSafe(cleaned)
        if (sentences.isEmpty()) return cleaned

        val selected = mutableListOf<String>()
        var charCount = 0
        for (sentence in sentences) {
            if (selected.size >= maxSentences) break
            val nextLen = if (selected.isEmpty()) sentence.length else charCount + 1 + sentence.length
            if (selected.isNotEmpty() && nextLen > maxChars) break
            selected.add(sentence)
            charCount = nextLen
        }

        return selected.joinToString(" ").trim()
    }

    /**
     * Splits text into sentences safely without breaking after decimals (`3.14`), abbreviations
     * (`Dr.`, `Mr.`, `e.g.`, `i.e.`, `a.m.`), or Hindi danda mis-groupings.
     */
    fun splitSentencesSafe(text: String): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()

        var protected = trimmed
        // Protect decimal numbers (e.g., 3.14, 16.0)
        protected = protected.replace(Regex("""(\d)\.(\d)"""), "$1$SENTENCE_DOT_PLACEHOLDER$2")
        // Protect known abbreviations followed by whitespace
        for (abbr in NON_BREAKING_ABBREVIATIONS) {
            val escaped = Regex.escape(abbr)
            protected = protected.replace(
                Regex("""\b$escaped\.(?=\s)""", RegexOption.IGNORE_CASE)
            ) { m -> m.value.replace('.', SENTENCE_DOT_PLACEHOLDER[0]) }
        }
        // Protect single-letter initials like "A. P. J."
        protected = protected.replace(Regex("""\b([A-Za-z])\.(?=\s+[A-Za-z])"""), "$1$SENTENCE_DOT_PLACEHOLDER")

        return protected
            .split(Regex("""(?<=[.!?।])\s+"""))
            .map { it.replace(SENTENCE_DOT_PLACEHOLDER, ".").trim() }
            .filter { it.isNotEmpty() }
    }

    /**
     * Splits spoken text into natural sentence- and clause-bounded chunks so Android TTS
     * pauses comfortably and never stalls on excessively long utterances.
     */
    fun chunkForSpeech(speechText: String, maxChunkChars: Int = 240): List<String> {
        val trimmed = speechText.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.length <= maxChunkChars) return listOf(trimmed)

        val chunks = mutableListOf<String>()
        val sentences = splitSentencesSafe(trimmed)
        val current = StringBuilder()

        fun flushCurrent() {
            val out = current.toString().trim()
            if (out.isNotEmpty()) chunks.add(out)
            current.setLength(0)
        }

        for (sentence in sentences) {
            if (sentence.length <= maxChunkChars) {
                if (current.isEmpty()) {
                    current.append(sentence)
                } else if (current.length + 1 + sentence.length <= maxChunkChars) {
                    current.append(' ').append(sentence)
                } else {
                    flushCurrent()
                    current.append(sentence)
                }
            } else {
                flushCurrent()
                val clauses = sentence.split(Regex("""(?<=[,;:])\s+""")).map { it.trim() }.filter { it.isNotEmpty() }
                for (clause in clauses) {
                    if (clause.length <= maxChunkChars) {
                        if (current.isEmpty()) {
                            current.append(clause)
                        } else if (current.length + 1 + clause.length <= maxChunkChars) {
                            current.append(' ').append(clause)
                        } else {
                            flushCurrent()
                            current.append(clause)
                        }
                    } else {
                        flushCurrent()
                        // Hard word-boundary split as final safety net for giant run-on sentences
                        val words = clause.split(Regex("""\s+"""))
                        for (word in words) {
                            if (current.isEmpty()) {
                                current.append(word)
                            } else if (current.length + 1 + word.length <= maxChunkChars) {
                                current.append(' ').append(word)
                            } else {
                                flushCurrent()
                                current.append(word)
                            }
                        }
                    }
                }
                flushCurrent()
            }
        }
        flushCurrent()
        return chunks
    }

    /**
     * Maps Phase 34 emotional & tone analysis to gentle, respectful spoken prosody modulation.
     * Deliberately avoids artificial enthusiasm or exaggerated pitch shifts.
     */
    fun resolveProsody(
        emotion: EmotionAnalysisResult?,
        stylePlan: ResponseStylePlan?
    ): SpeechProsodyProfile {
        if (emotion == null && stylePlan == null) return SpeechProsodyProfile()
        if (emotion?.isDistress == true || stylePlan?.recommendedTone == ConversationTone.GROUNDED_SAFE) {
            return SpeechProsodyProfile(
                rateMultiplier = 0.90f,
                pitchMultiplier = 0.96f,
                maxPauseChunkChars = 175,
                styleLabel = "calm_grounded_safe",
                calmModeActive = true
            )
        }
        if (stylePlan?.recommendedTone == ConversationTone.CALM_DEESCALATING ||
            emotion?.primaryEmotion == EmotionCategory.FRUSTRATED_ANNOYED
        ) {
            return SpeechProsodyProfile(
                rateMultiplier = 0.94f,
                pitchMultiplier = 0.97f,
                maxPauseChunkChars = 195,
                styleLabel = "calm_deescalating",
                calmModeActive = true
            )
        }
        if (emotion?.primaryEmotion in setOf(
                EmotionCategory.SAD_DISAPPOINTED,
                EmotionCategory.ANXIOUS_STRESSED,
                EmotionCategory.TIRED_DRAINED
            )
        ) {
            return SpeechProsodyProfile(
                rateMultiplier = 0.92f,
                pitchMultiplier = 0.96f,
                maxPauseChunkChars = 185,
                styleLabel = "warm_gentle",
                calmModeActive = true
            )
        }
        if (emotion?.primaryEmotion == EmotionCategory.CONFUSED_OVERWHELMED ||
            stylePlan?.recommendedTone == ConversationTone.CONCISE_PRACTICAL
        ) {
            return SpeechProsodyProfile(
                rateMultiplier = 0.95f,
                pitchMultiplier = 1.0f,
                maxPauseChunkChars = 200,
                styleLabel = "clear_step_by_step",
                calmModeActive = false
            )
        }
        if (emotion?.primaryEmotion == EmotionCategory.EXCITED_POSITIVE &&
            !emotion.correctedByUser &&
            stylePlan?.recommendedTone != ConversationTone.DIRECT_ANALYTICAL
        ) {
            return SpeechProsodyProfile(
                rateMultiplier = 1.03f,
                pitchMultiplier = 1.02f,
                maxPauseChunkChars = 240,
                styleLabel = "warm_upbeat",
                calmModeActive = false
            )
        }
        return SpeechProsodyProfile(
            rateMultiplier = 1.0f,
            pitchMultiplier = 1.0f,
            maxPauseChunkChars = 240,
            styleLabel = stylePlan?.recommendedTone?.name?.lowercase(Locale.ROOT) ?: "balanced",
            calmModeActive = false
        )
    }
}
