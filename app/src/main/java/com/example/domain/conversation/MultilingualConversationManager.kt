package com.example.domain.conversation

import com.example.data.model.ConversationMessage
import com.example.domain.ai.DialogueContextTracker
import java.util.Locale

/**
 * Handles natural multilingual detection across English, Hindi (Devanagari), and Hinglish
 * while preserving explicit technical identifiers and avoiding forcing Hindi onto pure English queries.
 */
object MultilingualConversationManager {

    private val technicalPreserveTokens = setOf(
        "yuzin", "kotlin", "compose", "jetpack", "android", "fastapi", "python", "jwt", "oauth",
        "firestore", "firebase", "room", "sqlite", "groq", "gemini", "chatgpt", "openai", "claude",
        "tensorflow", "pytorch", "github", "docker", "kubernetes", "sql", "nosql", "typescript",
        "javascript", "sse", "http", "https", "json", "api", "sdk", "gradle", "coroutine",
        "coroutines", "stateflow", "viewmodel", "rag", "llm", "tts", "stt"
    )

    private val scriptHindiMarkers = Regex("""[\u0900-\u097F]""")

    private val hinglishFollowUpMarkers = listOf(
        "ek example", "aur batao", "aur samjhao", "iska matlab", "iske baare",
        "short mein", "simple mein", "detail mein", "phir se", "dobara", "ek aur"
    )

    fun detect(
        userMessage: String,
        history: List<ConversationMessage> = emptyList(),
        preferredLanguage: String? = null
    ): MultilingualDetection {
        val text = userMessage.trim()
        val lower = text.lowercase(Locale.ROOT)
        val explicitSwitch = DialogueContextTracker.detectExplicitLanguageSwitch(text)
        val hasDevanagari = scriptHindiMarkers.containsMatchIn(text)
        val isHinglish = DialogueContextTracker.looksLikeHinglish(text) ||
            hinglishFollowUpMarkers.any { lower.contains(it) }
        val hasLatinWords = Regex("""\b[A-Za-z]{2,}\b""").containsMatchIn(text)

        val preservedTerms = Regex("""[A-Za-z][A-Za-z0-9_.\-+]{1,31}""")
            .findAll(text)
            .map { it.value }
            .filter {
                it.lowercase(Locale.ROOT) in technicalPreserveTokens ||
                    (it.length >= 2 && it.all { ch -> ch.isUpperCase() })
            }
            .distinct()
            .take(8)
            .toList()

        val priorUsers = history.filter {
            it.sender.equals("user", true) && it.text.isNotBlank() &&
                !it.text.trim().equals(text, ignoreCase = true)
        }

        val wordCount = text.split(Regex("\\s+")).count { it.isNotBlank() }
        val isPureEnglishTurn = hasLatinWords && !hasDevanagari && !isHinglish && explicitSwitch == null && wordCount >= 4

        val effectiveLanguage = when {
            explicitSwitch != null -> explicitSwitch
            hasDevanagari && !hasLatinWords -> "Hindi"
            hasDevanagari && hasLatinWords -> "Hinglish"
            isHinglish -> "Hinglish"
            isPureEnglishTurn -> "English"
            else -> {
                val priorExplicit = priorUsers.asReversed()
                    .firstNotNullOfOrNull { DialogueContextTracker.detectExplicitLanguageSwitch(it.text) }
                if (priorExplicit != null) {
                    priorExplicit
                } else {
                    val lastPrior = priorUsers.lastOrNull()?.text.orEmpty()
                    when {
                        lastPrior.isNotBlank() && scriptHindiMarkers.containsMatchIn(lastPrior) -> "Hindi"
                        lastPrior.isNotBlank() && DialogueContextTracker.looksLikeHinglish(lastPrior) -> "Hinglish"
                        preferredLanguage.equals("Hindi", true) -> "Hindi"
                        preferredLanguage.equals("Hinglish", true) -> "Hinglish"
                        else -> "English"
                    }
                }
            }
        }

        val script = when {
            hasDevanagari && hasLatinWords -> "mixed_devanagari_latin"
            hasDevanagari -> "devanagari"
            else -> "latin"
        }

        val localeTag = when (effectiveLanguage) {
            "Hindi" -> "hi-IN"
            "Hinglish" -> "en-IN"
            else -> "en-US"
        }

        return MultilingualDetection(
            effectiveLanguage = effectiveLanguage,
            detectedInputScript = script,
            codeMixed = (hasDevanagari && hasLatinWords) || effectiveLanguage == "Hinglish",
            explicitSwitchRequested = explicitSwitch,
            spokenLocaleTag = localeTag,
            preservedTechnicalTerms = preservedTerms
        )
    }
}
