package com.example.domain.conversation

import com.example.data.model.ConversationMessage
import com.example.domain.ai.PersonalityPromptBuilder
import java.util.Locale
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Extracts conservative, evidence-based emotional cues from text (no fake human feelings,
 * no clinical diagnosis, and technical false-positive protection for words like "error"/"fail"/"kill").
 */
object EmotionalSignalExtractor {

    private val distressCues = listOf(
        "suicidal", "want to die", "kill myself", "hurt myself", "self harm", "end it all",
        "depressed", "feel hopeless", "feeling hopeless", "i am hopeless", "completely hopeless",
        "so hopeless", "panic attack", "having a breakdown", "nobody cares about me",
        "can't take this anymore", "worthless", "hate my life",
        "बहुत दुखी हूँ", "जीने का मन नहीं", "मरना चाहता", "खुद को नुकसान", "सब खत्म"
    )

    private val sadCues = listOf(
        "failed my", "i failed", "failed the", "did not pass", "didn't pass", "not selected",
        "rejected", "disappointed", "discouraged", "bombed my", "heartbroken",
        "feel down", "feeling down", "fail ho gaya", "fail ho gayi", "sab kharab", "bura lag raha", "फेल हो गया"
    )

    private val frustratedCues = listOf(
        "still doesn't work", "still not working", "still broken", "keeps failing", "keep failing",
        "so annoying", "frustrated", "frustrating", "fed up", "sick of", "irritating",
        "nothing is working", "dimag kharab", "pareshan"
    )

    private val anxiousCues = listOf(
        "anxious", "nervous", "worried", "scared", "panicking", "stressed out", "dreading",
        "overthinking", "tensed", "tension ho rahi", "dar lag raha", "ghabrahat"
    )

    private val tiredCues = listOf(
        "so tired", "really tired", "feeling tired", "i'm tired", "im tired", "just tired",
        "exhausted", "drained", "burnt out", "burnout", "long day", "rough day", "hard day",
        "sleepy", "thak gaya", "thak gayi", "thakan", "बहुत थक", "थकान"
    )

    private val excitedCues = listOf(
        "got the job", "got selected", "cleared the exam", "i passed", "got promoted",
        "we won", "finally did it", "finished debugging", "so excited", "great news",
        "best news", "maza aa gaya", "selection ho gaya", "pass ho gaya"
    )

    private val confusedCues = listOf(
        "i'm confused", "im confused", "totally confused", "really confused", "so confused",
        "confused", "completely lost", "makes no sense", "don't get it", "samajh nahi", "sir ke upar"
    )

    private val playfulCues = listOf(
        "just a bot", "if-else", "glorified calculator", "just kidding", "kidding",
        "haha", "lol", "roast me"
    )

    private val negatedMap: List<Pair<String, EmotionCategory>> = listOf(
        "not upset" to EmotionCategory.SAD_DISAPPOINTED,
        "not angry" to EmotionCategory.FRUSTRATED_ANNOYED,
        "not mad" to EmotionCategory.FRUSTRATED_ANNOYED,
        "wasn't mad" to EmotionCategory.FRUSTRATED_ANNOYED,
        "wasnt mad" to EmotionCategory.FRUSTRATED_ANNOYED,
        "wasn't upset" to EmotionCategory.SAD_DISAPPOINTED,
        "not sad" to EmotionCategory.SAD_DISAPPOINTED,
        "not frustrated" to EmotionCategory.FRUSTRATED_ANNOYED,
        "not stressed" to EmotionCategory.ANXIOUS_STRESSED,
        "not worried" to EmotionCategory.ANXIOUS_STRESSED,
        "gussa nahi" to EmotionCategory.FRUSTRATED_ANNOYED,
        "pareshan nahi" to EmotionCategory.ANXIOUS_STRESSED
    )

    private val technicalMarkers = listOf(
        "traceback", "stack trace", "compile", "http 500", "http 404", "exception",
        "pytest", "gradle", "kotlin", "def ", "```", "sql ", "nullpointer"
    )

    fun isPureTechnicalContext(lower: String): Boolean {
        val hasTech = technicalMarkers.any { lower.contains(it) }
        val firstPerson = listOf("i am", "i'm", "im ", "feel ", "feeling", "myself", "mujhe", "main ")
            .any { lower.contains(it) }
        return hasTech && !firstPerson
    }

    fun extract(userMessage: String, history: List<ConversationMessage> = emptyList()): List<EmotionalSignal> {
        val text = userMessage.trim()
        if (text.isEmpty()) return emptyList()
        val lower = text.lowercase(Locale.ROOT)
        val signals = mutableListOf<EmotionalSignal>()

        for (cue in distressCues) {
            if (lower.contains(cue)) {
                signals.add(
                    EmotionalSignal(
                        category = EmotionCategory.DISTRESS_CRISIS,
                        evidenceType = "distress",
                        matchedCue = cue,
                        weight = 1.0f
                    )
                )
            }
        }

        if (isPureTechnicalContext(lower)) return signals

        val negatedCats = negatedMap.filter { lower.contains(it.first) }.map { it.second }.toSet()

        fun collect(cues: List<String>, category: EmotionCategory, weight: Float) {
            if (category in negatedCats) return
            val matched = cues.firstOrNull { lower.contains(it) } ?: return
            signals.add(
                EmotionalSignal(
                    category = category,
                    evidenceType = "lexical_cue",
                    matchedCue = matched,
                    weight = weight
                )
            )
        }

        collect(sadCues, EmotionCategory.SAD_DISAPPOINTED, 0.78f)
        collect(frustratedCues, EmotionCategory.FRUSTRATED_ANNOYED, 0.76f)
        collect(anxiousCues, EmotionCategory.ANXIOUS_STRESSED, 0.76f)
        collect(tiredCues, EmotionCategory.TIRED_DRAINED, 0.74f)
        if (!lower.endsWith("?")) {
            collect(excitedCues, EmotionCategory.EXCITED_POSITIVE, 0.78f)
        }
        collect(confusedCues, EmotionCategory.CONFUSED_OVERWHELMED, 0.72f)
        collect(playfulCues, EmotionCategory.PLAYFUL_BANTER, 0.58f)

        val hasWords = Regex("""[A-Za-z\u0900-\u097F]""").containsMatchIn(text)
        if (hasWords && text.endsWith("...") && signals.isEmpty()) {
            signals.add(
                EmotionalSignal(
                    category = EmotionCategory.TIRED_DRAINED,
                    evidenceType = "punctuation_emphasis",
                    matchedCue = "trailing_ellipsis",
                    weight = 0.35f
                )
            )
        }
        if (hasWords && Regex("!").findAll(text).count() >= 2 &&
            signals.none { it.category == EmotionCategory.EXCITED_POSITIVE }
        ) {
            val cat = if (listOf("broken", "bug", "why", "still").any { lower.contains(it) }) {
                EmotionCategory.FRUSTRATED_ANNOYED
            } else {
                EmotionCategory.EXCITED_POSITIVE
            }
            signals.add(
                EmotionalSignal(
                    category = cat,
                    evidenceType = "punctuation_emphasis",
                    matchedCue = "multiple_exclamation",
                    weight = 0.40f
                )
            )
        }

        // Carry distress posture briefly across very short immediate follow-ups
        if (signals.isEmpty() && text.split(Regex("\\s+")).size <= 5 && history.isNotEmpty()) {
            val prevUser = history.lastOrNull { it.sender.equals("user", true) && it.text.isNotBlank() }?.text?.lowercase(Locale.ROOT)
            if (!prevUser.isNullOrBlank()) {
                val prevDistress = distressCues.firstOrNull { prevUser.contains(it) }
                if (prevDistress != null) {
                    signals.add(
                        EmotionalSignal(
                            category = EmotionCategory.DISTRESS_CRISIS,
                            evidenceType = "context_carryover",
                            matchedCue = prevDistress,
                            weight = 0.65f,
                            fromContext = true
                        )
                    )
                }
            }
        }

        return signals
    }
}

object EmotionConfidenceManager {

    fun assess(
        signals: List<EmotionalSignal>,
        userMessage: String,
        correctedEmotion: EmotionCategory? = null,
        correctionNote: String? = null
    ): EmotionAnalysisResult {
        if (correctedEmotion != null) {
            return EmotionAnalysisResult(
                primaryEmotion = correctedEmotion,
                assessmentState = EmotionAssessmentState.USER_CORRECTED,
                confidence = 0.95f,
                signals = signals,
                isDistress = (correctedEmotion == EmotionCategory.DISTRESS_CRISIS),
                correctedByUser = true,
                correctionNote = correctionNote,
                cautionNote = "Updated directly from explicit user correction."
            )
        }

        val clean = userMessage.trim()
        val words = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (signals.isEmpty()) {
            if (words.size <= 2 && clean.lowercase(Locale.ROOT) in setOf("...", "hmm", "ok", "k")) {
                return EmotionAnalysisResult(
                    primaryEmotion = EmotionCategory.NEUTRAL,
                    assessmentState = EmotionAssessmentState.INSUFFICIENT_CONTEXT,
                    confidence = 0.85f,
                    cautionNote = "Very brief message; avoid assuming any strong emotional state."
                )
            }
            return EmotionAnalysisResult(
                primaryEmotion = EmotionCategory.NEUTRAL,
                assessmentState = EmotionAssessmentState.NEUTRAL,
                confidence = 0.90f,
                cautionNote = "No clear emotional cues detected; keep steady helpful tone."
            )
        }

        val distressSignals = signals.filter { it.category == EmotionCategory.DISTRESS_CRISIS }
        if (distressSignals.isNotEmpty()) {
            val topWeight = distressSignals.maxOf { it.weight }.coerceIn(0.82f, 0.99f)
            return EmotionAnalysisResult(
                primaryEmotion = EmotionCategory.DISTRESS_CRISIS,
                assessmentState = EmotionAssessmentState.CLEAR_EMOTION,
                confidence = (topWeight * 1000f).roundToInt() / 1000f,
                signals = signals,
                isDistress = true,
                cautionNote = "Distress/crisis cues detected; apply compassionate safety posture without diagnosis."
            )
        }

        val ranked = signals.sortedByDescending { it.weight }
        val primary = ranked.first()
        val distinct = ranked.map { it.category }.distinct()
        val secondary = distinct.getOrNull(1)

        val (state, conf, caution) = when {
            distinct.size >= 2 && ranked[1].weight >= 0.55f -> Triple(
                EmotionAssessmentState.MULTIPLE_SIGNALS,
                min(0.75f, (primary.weight + ranked[1].weight) / 2.2f),
                "Multiple emotional cues detected; respond gently without locking onto a single label."
            )
            primary.weight >= 0.72f -> Triple(
                EmotionAssessmentState.CLEAR_EMOTION,
                min(0.92f, primary.weight),
                "Recognized clear textual cues; respond thoughtfully without claiming human feelings."
            )
            primary.weight >= 0.50f -> Triple(
                EmotionAssessmentState.POSSIBLE_EMOTION,
                primary.weight,
                "Moderate/tentative cue; keep response supportive without assuming intensity."
            )
            else -> Triple(
                EmotionAssessmentState.UNCERTAIN,
                primary.weight,
                "Ambiguous or punctuation-only cue; avoid jumping to emotional conclusions."
            )
        }

        return EmotionAnalysisResult(
            primaryEmotion = primary.category,
            secondaryEmotion = secondary,
            assessmentState = state,
            confidence = (conf * 1000f).roundToInt() / 1000f,
            signals = signals,
            isDistress = false,
            cautionNote = caution
        )
    }
}

object EmotionCorrectionHandler {

    private val negations = listOf(
        "not upset", "not angry", "not mad", "wasn't mad", "wasnt mad", "wasn't upset",
        "not sad", "not frustrated", "not stressed", "not worried",
        "i'm fine", "im fine", "actually i'm", "actually im", "just kidding",
        "gussa nahi", "pareshan nahi", "chill,", "relax,"
    )

    fun detectInlineCorrection(userMessage: String): Pair<EmotionCategory, String>? {
        val low = userMessage.trim().lowercase(Locale.ROOT)
        if (low.isEmpty()) return null
        if (negations.none { low.contains(it) }) return null

        val target = when {
            listOf("just tired", "just exhausted", "just sleepy", "thaka", "thakan").any { low.contains(it) } ->
                EmotionCategory.TIRED_DRAINED
            listOf("just kidding", "joking", "haha", "mazak").any { low.contains(it) } ->
                EmotionCategory.PLAYFUL_BANTER
            else -> EmotionCategory.NEUTRAL
        }
        return target to "User clarified emotional state inline -> ${target.displayLabel}"
    }
}

class EmotionalContextManager {
    private val manualCorrections = linkedMapOf<Pair<String, String>, Pair<EmotionCategory, String>>()

    @Synchronized
    fun recordCorrection(
        ownerUid: String,
        conversationId: String,
        correctedEmotion: EmotionCategory,
        note: String = "Explicit user correction via diagnostics or UI"
    ) {
        manualCorrections[ownerUid to conversationId] = correctedEmotion to note
    }

    @Synchronized
    fun consumeOrNull(ownerUid: String, conversationId: String): Pair<EmotionCategory, String>? {
        return manualCorrections.remove(ownerUid to conversationId)
    }

    @Synchronized
    fun clearOwner(ownerUid: String): Int {
        val keys = manualCorrections.keys.filter { it.first == ownerUid }
        keys.forEach { manualCorrections.remove(it) }
        return keys.size
    }
}

class EmotionContextAnalyzer(
    val contextManager: EmotionalContextManager = EmotionalContextManager()
) {
    fun analyze(
        userMessage: String,
        history: List<ConversationMessage> = emptyList(),
        ownerUid: String = "",
        conversationId: String = "",
        isTechnicalOrFactual: Boolean = false,
        spokenOptimized: Boolean = false,
        conciseRequested: Boolean = false
    ): Pair<EmotionAnalysisResult, ResponseStylePlan> {
        val manual = if (ownerUid.isNotBlank() && conversationId.isNotBlank()) {
            contextManager.consumeOrNull(ownerUid, conversationId)
        } else null

        val inline = if (manual == null) {
            EmotionCorrectionHandler.detectInlineCorrection(userMessage)
        } else null

        val signals = EmotionalSignalExtractor.extract(userMessage, history).toMutableList()
        if (PersonalityPromptBuilder.isDistressContext(userMessage) &&
            signals.none { it.category == EmotionCategory.DISTRESS_CRISIS }
        ) {
            signals.add(
                EmotionalSignal(
                    category = EmotionCategory.DISTRESS_CRISIS,
                    evidenceType = "distress",
                    matchedCue = "distress_keyword",
                    weight = 1.0f
                )
            )
        }

        val correction = manual ?: inline
        val emotion = EmotionConfidenceManager.assess(
            signals = signals,
            userMessage = userMessage,
            correctedEmotion = correction?.first,
            correctionNote = correction?.second
        )
        val stylePlan = ResponseStyleAdapter.buildPlan(
            emotion = emotion,
            isTechnicalOrFactual = isTechnicalOrFactual,
            spokenOptimized = spokenOptimized,
            conciseRequested = conciseRequested
        )
        return emotion to stylePlan
    }
}
