package com.example.domain.ai

import com.example.data.model.ConversationMessage
import com.example.domain.action.ActionParser
import com.example.domain.research.ResearchMode
import com.example.domain.research.ResearchQueryClassifier
import java.util.Locale

enum class AiTaskCategory(val displayName: String) {
    ANDROID_ACTION("Device Action"),
    PERSONAL_MEMORY("Personal Context & Memory"),
    CASUAL_CHAT("Casual Conversation"),
    MATHEMATICS("Mathematics & Quantitative"),
    PROGRAMMING_CODE("Programming & Debugging"),
    DOCUMENT_ANALYSIS("Document & Text Analysis"),
    CURRENT_INFO("Current Information & Events"),
    DEEP_RESEARCH("Deep Research"),
    COMPLEX_REASONING("Complex Reasoning & Strategy"),
    GENERAL_KNOWLEDGE("General Knowledge")
}

enum class TaskComplexity {
    LOW,
    MEDIUM,
    HIGH
}

enum class ModelTier(val label: String) {
    FAST_LITE("Fast Lite"),
    BALANCED_FLASH("Balanced Flash"),
    DEEP_REASONING("Deep Reasoning")
}

data class TaskClassification(
    val category: AiTaskCategory,
    val complexity: TaskComplexity,
    val recommendedTier: ModelTier,
    val requiresLiveSearch: Boolean,
    val requiresDeepReasoning: Boolean,
    val isAmbiguous: Boolean = false,
    val clarificationHint: String? = null,
    val usesPersonalMemory: Boolean = false,
    val allowResponseCache: Boolean = false,
    val suggestedTemperature: Float = 0.6f,
    val useCompactSystemPrompt: Boolean = false,
    val allowStructuredMarkdown: Boolean = false,
    val reason: String = "",
    val resolvedTopicHint: String? = null
)

object AiTaskClassifier {

    private val greetingTokens = setOf(
        "hi", "hey", "hello", "yo", "sup", "hola", "namaste", "namaskar", "pranam",
        "good morning", "good afternoon", "good evening", "good night",
        "gm", "gn", "ok", "okay", "cool", "nice", "great", "awesome",
        "thanks", "thank you", "ty", "thx", "dhanyawad", "shukriya", "theek hai", "acha", "accha",
        "नमस्ते", "प्रणाम", "शुक्रिया", "धन्यवाद", "ठीक है"
    )

    private val casualStatusMarkers = listOf(
        "nothing just", "just normally", "nothing much", "not much", "just chilling",
        "just working", "just relaxing", "kam kar raha", "kaam kar raha", "kar raha tha",
        "kar rahi thi", "bas yahi", "bas kaam", "kuch khaas nahi", "watching ", "listening to ",
        "how are you", "how're you", "kaise ho", "kya haal", "kya scene", "tell me a joke",
        "funny", "chutkula", "चुटकुला", "feeling tired", "so tired", "exhausted", "rough day",
        "thak gaya", "thak gayi"
    )

    private val memoryKeywords = listOf(
        "what do you remember", "do you remember", "my memories", "about me", "you know about me",
        "my goal", "my goals", "my project", "my projects", "my preference", "my preferences",
        "mera naam", "mere baare", "yaad hai", "kya yaad", "remember that i", "save this memory",
        "save this preference", "what did i say", "earlier i told you", "my favorite", "my favourite"
    )

    private val documentActionVerbs = listOf(
        "summarize", "summarise", "summary of", "tl;dr", "tldr", "paraphrase", "rewrite",
        "proofread", "grammar check", "extract key", "key takeaways", "bullet points from",
        "analyze this text", "analyse this text", "analyze this article", "review this email",
        "translate this", "into english", "into hindi", "hindi mein translate", "english mein translate"
    )

    private val codingStrongMarkers = listOf(
        "```", "fun ", "class ", "interface ", "val ", "var ", "def ", "import ", "SELECT ", "FROM ",
        "nullpointerexception", "stacktrace", "stack trace", "compile error", "syntax error",
        "gradle", "kotlin", "jetpack compose", "python", "javascript", "typescript",
        "c++", "golang", "regex", "http 403", "http 404", "http 500",
        "algorithm", "time complexity", "big o", "binary search", "linked list", "recursion",
        "dependency injection", "rest api", "android architecture",
        "refactor", "debug ", "fix this code", "write a function", "write code", "unit test",
        "api endpoint", "json schema", "coroutines", "stateflow", "room database", "proguard"
    )
    private val codingLanguageWordRegex = Regex("""\b(rust|java|sql)\b""")

    private val mathStrongMarkers = listOf(
        "calculate", "solve ", "equation", "derivative", "integral", "calculus", "algebra",
        "trigonometry", "logarithm", "probability", "permutation", "combination", "matrix",
        "determinant", "eigenvalue", "factorial", "prime number", "percentage", "percent of",
        "compound interest", "simple interest", "quadratic", "pythagoras", "hypotenuse",
        "sqrt", "square root", "area of", "volume of", "circumference", "perimeter",
        "mean of", "average of", "median of", "standard deviation", "variance of", "range of",
        "ncr", "npr", "sin(", "cos(", "tan(", "ohm's law", "ohms law",
        "kinetic energy", "potential energy", "density", "divide ", "ratio ",
        "convert ", "how many miles", "how many km", "celsius to fahrenheit", "kelvin"
    )

    private val deepResearchMarkers = listOf(
        "deep dive", "deep research", "comprehensive analysis", "thoroughly research",
        "detailed report", "literature review", "compare multiple sources", "multi-source",
        "step-by-step research", "pros and cons in depth", "complete history and analysis",
        "investigative breakdown", "full policy analysis"
    )

    private val complexReasoningMarkers = listOf(
        "compare ", " vs ", "versus", "trade-off", "tradeoff", "trade offs", "trade-offs",
        "pros and cons", "difference between",
        "strategy for", "architecture for", "system design", "how should i decide",
        "should i choose", "why does ", "philosophical", "ethical dilemma", "paradox",
        "convince me", "change my mind", "devil's advocate", "counterargument", "counter-argument",
        "analyze whether", "evaluate ", "implications of", "root cause", "first principles"
    )

    private val ambiguousReferentialPrompts = setOf(
        "fix it", "fix this", "explain this", "explain that", "what about it",
        "which is better", "which one is better", "compare them", "do it", "help with this",
        "summarize it", "translate this", "check this", "why?", "why", "how?", "how"
    )

    fun classify(
        userMessage: String,
        recentMessages: List<ConversationMessage> = emptyList(),
        researchMode: ResearchMode = ResearchMode.AUTO,
        nowMillis: Long = System.currentTimeMillis(),
        precomputedDialogueContext: DialogueContext? = null
    ): TaskClassification {
        val trimmed = userMessage.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        val wordCount = trimmed.split(Regex("\\s+")).count { it.isNotBlank() }

        // 1. Deterministic Android Actions (never send simple device commands to LLM)
        if (ActionParser.parseCommand(trimmed, nowMillis) != null) {
            return TaskClassification(
                category = AiTaskCategory.ANDROID_ACTION,
                complexity = TaskComplexity.LOW,
                recommendedTier = ModelTier.FAST_LITE,
                requiresLiveSearch = false,
                requiresDeepReasoning = false,
                usesPersonalMemory = false,
                allowResponseCache = false,
                suggestedTemperature = 0.0f,
                useCompactSystemPrompt = true,
                reason = "Matched deterministic local Android action parser"
            )
        }

        // 2. Personal Memory & User-Context Queries (never cache globally, always retrieve memories)
        if (memoryKeywords.any { lower.contains(it) }) {
            return TaskClassification(
                category = AiTaskCategory.PERSONAL_MEMORY,
                complexity = TaskComplexity.LOW,
                recommendedTier = ModelTier.BALANCED_FLASH,
                requiresLiveSearch = false,
                requiresDeepReasoning = false,
                usesPersonalMemory = true,
                allowResponseCache = false,
                suggestedTemperature = 0.45f,
                useCompactSystemPrompt = false,
                reason = "Explicit personal memory or prior-conversation recall query"
            )
        }

        val isDistress = PersonalityPromptBuilder.isDistressContext(trimmed)
        val dialogueContext = precomputedDialogueContext ?: DialogueContextTracker.analyze(
            userMessage = trimmed,
            recentMessages = recentMessages,
            profileLanguage = "English",
            isDistress = isDistress
        )

        // 3. Distress / Crisis always uses safe full companion context without web search
        if (isDistress) {
            return TaskClassification(
                category = AiTaskCategory.CASUAL_CHAT,
                complexity = TaskComplexity.MEDIUM,
                recommendedTier = ModelTier.BALANCED_FLASH,
                requiresLiveSearch = false,
                requiresDeepReasoning = false,
                usesPersonalMemory = true,
                allowResponseCache = false,
                suggestedTemperature = 0.55f,
                useCompactSystemPrompt = false,
                resolvedTopicHint = dialogueContext.resolvedReferent ?: dialogueContext.activeTopic,
                reason = "Emotional distress safety override"
            )
        }

        val hasSubstantialContext = recentMessages.any { it.text.isNotBlank() }
        val isAmbiguous = checkAmbiguity(lower, wordCount, hasSubstantialContext)

        // 4. Document & Long Text Analysis
        val isLongPastedText = trimmed.length >= 260 && (
            trimmed.contains('\n') ||
                documentActionVerbs.any { lower.contains(it) } ||
                lower.contains("here is the text") ||
                lower.contains("following passage") ||
                lower.contains("below email")
            )
        if (isLongPastedText || documentActionVerbs.any { lower.contains(it) }) {
            val isLong = trimmed.length >= 600
            return TaskClassification(
                category = AiTaskCategory.DOCUMENT_ANALYSIS,
                complexity = if (isLong) TaskComplexity.HIGH else TaskComplexity.MEDIUM,
                recommendedTier = ModelTier.BALANCED_FLASH,
                requiresLiveSearch = false,
                requiresDeepReasoning = isLong,
                isAmbiguous = isAmbiguous && trimmed.length < 40,
                clarificationHint = if (isAmbiguous && trimmed.length < 40) {
                    "No source passage was provided—ask the user to paste or share the text."
                } else null,
                usesPersonalMemory = false,
                allowResponseCache = false,
                suggestedTemperature = 0.25f,
                useCompactSystemPrompt = false,
                allowStructuredMarkdown = true,
                reason = "Text/document summarization, extraction, translation, or editing request"
            )
        }

        // 5. Programming & Debugging (allow architectural comparisons like "Compare SQL vs NoSQL trade-offs" to route to COMPLEX_REASONING)
        val hasCodeSyntax = trimmed.contains("```") ||
            Regex("""[a-zA-Z_]\w*\(.*\)\s*\{""").containsMatchIn(trimmed) ||
            Regex("""\b(println|val\s+\w+|var\s+\w+|def\s+\w+|class\s+\w+|SELECT\s+.+\s+FROM)\b""").containsMatchIn(trimmed)
        val isArchitecturalComparison = !hasCodeSyntax &&
            !lower.contains("debug") && !lower.contains("fix this code") &&
            !lower.contains("write a function") && !lower.contains("write code") &&
            !lower.contains("exception") && !lower.contains("stacktrace") &&
            (lower.contains("compare ") || lower.contains(" vs ") || lower.contains("trade-off") ||
                lower.contains("tradeoff") || lower.contains("pros and cons") || lower.contains("should i choose"))
        if (!isArchitecturalComparison && (hasCodeSyntax || codingLanguageWordRegex.containsMatchIn(lower) || codingStrongMarkers.any { lower.contains(it) })) {
            val isComplexCode = trimmed.length > 220 ||
                lower.contains("debug") || lower.contains("architecture") ||
                lower.contains("error") || lower.contains("exception") ||
                lower.contains("optimize") || lower.contains("concurrency")
            return TaskClassification(
                category = AiTaskCategory.PROGRAMMING_CODE,
                complexity = if (isComplexCode) TaskComplexity.HIGH else TaskComplexity.MEDIUM,
                recommendedTier = if (isComplexCode) ModelTier.DEEP_REASONING else ModelTier.BALANCED_FLASH,
                requiresLiveSearch = false,
                requiresDeepReasoning = isComplexCode,
                isAmbiguous = isAmbiguous,
                clarificationHint = if (isAmbiguous) "Ask for the missing code snippet, language, or error trace if unclear." else null,
                usesPersonalMemory = true,
                allowResponseCache = !isAmbiguous && recentMessages.isEmpty() && trimmed.length < 180,
                suggestedTemperature = 0.2f,
                useCompactSystemPrompt = false,
                allowStructuredMarkdown = true,
                reason = "Code writing, debugging, software design, or algorithmic question"
            )
        }

        // 6. Mathematics, Statistics & Quantitative Scientific Computation
        val hasArithmeticExpr = Regex("""\d+\s*[\+\-\*/\^×÷%]\s*\d+""").containsMatchIn(lower) ||
            Regex("""\d+(\.\d+)?\s*%(\s+of\b|\b)""").containsMatchIn(lower) ||
            Regex("""\b\d+!""").containsMatchIn(lower) ||
            Regex("""\b\d+\s*(?:[cp]|choose)\s*\d+\b""").containsMatchIn(lower) ||
            Regex("""\b(c|celsius|f|fahrenheit|k|kelvin|km|kilometers|miles|m|meters|feet|ft|inches|cm|kg|kilograms|g|grams|lbs|pounds|km/h|m/s|liters|ml|hours|minutes|seconds|joules|calories)\s+(?:to|in|into)\s+(c|celsius|f|fahrenheit|k|kelvin|km|kilometers|miles|m|meters|feet|ft|inches|cm|kg|kilograms|g|grams|lbs|pounds|km/h|m/s|liters|ml|hours|minutes|seconds|joules|calories)\b""").containsMatchIn(lower)
        val hasEquation = Regex("""\b\d*[a-z](?:\^2)?\s*[\+\-\*/=<>]\s*\d+""").containsMatchIn(lower) &&
            (lower.contains("=") || lower.contains("<") || lower.contains(">") || lower.contains("solve"))
        val hasPhysicsCalc = (lower.contains("mass") && (lower.contains("velocity") || lower.contains("speed") || lower.contains("acceleration") || lower.contains("height") || lower.contains("volume"))) ||
            ((lower.contains("voltage") || lower.contains("current")) && lower.contains("resistance"))
        if (hasArithmeticExpr || hasEquation || hasPhysicsCalc || mathStrongMarkers.any { lower.contains(it) }) {
            val isMultiStepMath = wordCount >= 14 || lower.contains("prove") ||
                lower.contains("integral") || lower.contains("derivative") ||
                lower.contains("probability") || lower.contains("matrix") ||
                lower.contains("quadratic") || lower.contains("standard deviation")
            return TaskClassification(
                category = AiTaskCategory.MATHEMATICS,
                complexity = if (isMultiStepMath) TaskComplexity.HIGH else TaskComplexity.MEDIUM,
                recommendedTier = if (isMultiStepMath) ModelTier.DEEP_REASONING else ModelTier.BALANCED_FLASH,
                requiresLiveSearch = false,
                requiresDeepReasoning = isMultiStepMath,
                usesPersonalMemory = false,
                allowResponseCache = true,
                suggestedTemperature = 0.15f,
                useCompactSystemPrompt = false,
                allowStructuredMarkdown = true,
                reason = "Quantitative arithmetic, algebra, statistics, geometry, conversion, or scientific formula"
            )
        }

        // 7. Deep Research & Current Information
        val searchDecision = ResearchQueryClassifier.shouldTriggerResearch(trimmed, researchMode)
        if (deepResearchMarkers.any { lower.contains(it) }) {
            return TaskClassification(
                category = AiTaskCategory.DEEP_RESEARCH,
                complexity = TaskComplexity.HIGH,
                recommendedTier = ModelTier.BALANCED_FLASH,
                requiresLiveSearch = researchMode != ResearchMode.OFF,
                requiresDeepReasoning = true,
                isAmbiguous = isAmbiguous,
                usesPersonalMemory = true,
                allowResponseCache = false,
                suggestedTemperature = 0.25f,
                useCompactSystemPrompt = false,
                allowStructuredMarkdown = true,
                reason = "Multi-angle deep research request"
            )
        }
        if (searchDecision) {
            return TaskClassification(
                category = AiTaskCategory.CURRENT_INFO,
                complexity = TaskComplexity.MEDIUM,
                recommendedTier = ModelTier.BALANCED_FLASH,
                requiresLiveSearch = true,
                requiresDeepReasoning = false,
                isAmbiguous = isAmbiguous,
                usesPersonalMemory = false,
                allowResponseCache = false, // Time-sensitive: never serve stale cache
                suggestedTemperature = 0.25f,
                useCompactSystemPrompt = false,
                allowStructuredMarkdown = true,
                reason = "Real-time / current-affairs / verification query"
            )
        }

        // 8. Complex Reasoning, Comparisons, Trade-offs, Strategy, Debates
        if (complexReasoningMarkers.any { lower.contains(it) } ||
            (wordCount >= 18 && lower.contains("?"))
        ) {
            return TaskClassification(
                category = AiTaskCategory.COMPLEX_REASONING,
                complexity = TaskComplexity.HIGH,
                recommendedTier = ModelTier.DEEP_REASONING,
                requiresLiveSearch = false,
                requiresDeepReasoning = true,
                isAmbiguous = isAmbiguous,
                clarificationHint = if (isAmbiguous) "State reasonable assumptions or ask 1 targeted clarifying question." else null,
                usesPersonalMemory = true,
                allowResponseCache = false,
                suggestedTemperature = 0.55f,
                useCompactSystemPrompt = false,
                allowStructuredMarkdown = true,
                reason = "Multi-factor analysis, comparison, strategy, or debate"
            )
        }

        // 8.5. Adaptive Explanation Follow-ups ("Make it shorter", "Explain like I am a beginner", "Test my understanding", "Explain in Hinglish", etc.)
        if (com.example.domain.knowledge.UniversalKnowledgeEngine.isAdaptiveFollowUpCommand(trimmed, recentMessages)) {
            val isComparativeFollowUp = lower.contains("compare")
            val isDeepFollowUp = lower.contains("in depth") || lower.contains("deep")
            return TaskClassification(
                category = if (isComparativeFollowUp) AiTaskCategory.COMPLEX_REASONING else AiTaskCategory.GENERAL_KNOWLEDGE,
                complexity = if (isDeepFollowUp || isComparativeFollowUp) TaskComplexity.HIGH else TaskComplexity.MEDIUM,
                recommendedTier = if (isDeepFollowUp) ModelTier.DEEP_REASONING else ModelTier.BALANCED_FLASH,
                requiresLiveSearch = false,
                requiresDeepReasoning = isDeepFollowUp || isComparativeFollowUp,
                isAmbiguous = false,
                usesPersonalMemory = false,
                allowResponseCache = false, // Context-dependent follow-up
                suggestedTemperature = 0.4f,
                useCompactSystemPrompt = false,
                allowStructuredMarkdown = true,
                resolvedTopicHint = dialogueContext.resolvedReferent ?: dialogueContext.activeTopic,
                reason = "Adaptive pedagogical follow-up preserving prior topic context"
            )
        }

        val cleanNoPunct = lower.trimEnd('!', '.', '?', ' ')
        val isBriefConversationalFollowUp = cleanNoPunct in setOf(
            "why", "how", "what do you think", "what do you think about this",
            "what do you think about that", "what about it", "thoughts", "really", "and",
            "kyun", "kya lagta hai"
        )

        // 8.7. Multi-turn Ordinal, Anaphora, Correction, & Topic-Return Follow-ups
        if (!isBriefConversationalFollowUp &&
            dialogueContext.transition in setOf(
                DialogueTransition.ORDINAL_OR_ANAPHORA,
                DialogueTransition.USER_CORRECTION,
                DialogueTransition.TOPIC_RETURN
            ) && (dialogueContext.resolvedReferent != null || dialogueContext.activeTopic != null)
        ) {
            val isComparative = lower.contains("disadvantage") || lower.contains("advantage") ||
                lower.contains("pros") || lower.contains("cons") || lower.contains("compare") ||
                lower.contains("better") || lower.contains("trade-off") || lower.contains("nuksan") ||
                lower.contains("fayda")
            return TaskClassification(
                category = if (isComparative) AiTaskCategory.COMPLEX_REASONING else AiTaskCategory.GENERAL_KNOWLEDGE,
                complexity = if (isComparative) TaskComplexity.MEDIUM else TaskComplexity.MEDIUM,
                recommendedTier = ModelTier.BALANCED_FLASH,
                requiresLiveSearch = false,
                requiresDeepReasoning = isComparative,
                isAmbiguous = false,
                usesPersonalMemory = false,
                allowResponseCache = false, // Context-dependent multi-turn reference
                suggestedTemperature = 0.4f,
                useCompactSystemPrompt = false,
                allowStructuredMarkdown = true,
                resolvedTopicHint = dialogueContext.resolvedReferent ?: dialogueContext.activeTopic,
                reason = "Resolved multi-turn reference (${dialogueContext.transition.name})"
            )
        }

        // 8.8. Emotional Setbacks, Frustration, Confusion, Good News
        if (dialogueContext.affect in setOf(
                DialogueAffect.DISAPPOINTED_SETBACK,
                DialogueAffect.FRUSTRATED,
                DialogueAffect.CONFUSED,
                DialogueAffect.EXCITED_GOOD_NEWS
            )
        ) {
            val needsRichSupport = dialogueContext.affect in setOf(
                DialogueAffect.DISAPPOINTED_SETBACK,
                DialogueAffect.FRUSTRATED,
                DialogueAffect.CONFUSED
            )
            return TaskClassification(
                category = AiTaskCategory.CASUAL_CHAT,
                complexity = if (needsRichSupport) TaskComplexity.MEDIUM else TaskComplexity.LOW,
                recommendedTier = if (dialogueContext.affect == DialogueAffect.DISAPPOINTED_SETBACK) {
                    ModelTier.BALANCED_FLASH
                } else {
                    ModelTier.FAST_LITE
                },
                requiresLiveSearch = false,
                requiresDeepReasoning = false,
                isAmbiguous = false,
                usesPersonalMemory = false, // Avoid polluting emotional moments with unrelated memories
                allowResponseCache = false,
                suggestedTemperature = if (dialogueContext.affect == DialogueAffect.FRUSTRATED) 0.45f else 0.7f,
                useCompactSystemPrompt = !needsRichSupport,
                allowStructuredMarkdown = false,
                resolvedTopicHint = dialogueContext.activeTopic,
                reason = "Emotionally aware dialogue turn (${dialogueContext.affect.name})"
            )
        }

        // 9. Casual Chat, Greetings, Banter, Short Acks & Brief Follow-ups
        val isGreetingOrAck = cleanNoPunct in greetingTokens ||
            greetingTokens.any { lower.startsWith("$it ") && wordCount <= 5 }
        val isCasualStatus = casualStatusMarkers.any { lower.contains(it) } ||
            dialogueContext.affect == DialogueAffect.CASUAL_STATUS ||
            dialogueContext.affect == DialogueAffect.TIRED_STRESSED ||
            dialogueContext.affect == DialogueAffect.PLAYFUL_SARCASTIC
        val knowledgePrefixes = listOf(
            "define ", "explain ", "state ", "describe ", "list ", "name ", "teach ",
            "tell me about ", "what ", "who ", "why ", "when ", "where ", "how "
        )
        val hinglishKnowledgeCues = listOf(
            "samjhao", "kya hai", "kaise ", "kyun ", "fayda", "nuksan", "matlab kya",
            "iska use", "iska practical", "udaaharan", "example do"
        )
        val isCasualShort = wordCount <= 5 && !lower.endsWith("?") &&
            knowledgePrefixes.none { lower.startsWith(it) } &&
            hinglishKnowledgeCues.none { lower.contains(it) }

        if (isGreetingOrAck || isCasualStatus || isBriefConversationalFollowUp || isCasualShort) {
            val isTired = dialogueContext.affect == DialogueAffect.TIRED_STRESSED
            return TaskClassification(
                category = AiTaskCategory.CASUAL_CHAT,
                complexity = TaskComplexity.LOW,
                recommendedTier = ModelTier.FAST_LITE,
                requiresLiveSearch = false,
                requiresDeepReasoning = false,
                isAmbiguous = isAmbiguous,
                usesPersonalMemory = !isCasualStatus && !isGreetingOrAck,
                allowResponseCache = false, // Conversational replies stay fresh & personal
                suggestedTemperature = if (isTired) 0.65f else 0.85f,
                useCompactSystemPrompt = !isTired,
                allowStructuredMarkdown = false,
                resolvedTopicHint = dialogueContext.activeTopic,
                reason = "Casual conversation, greeting, banter, or status check-in"
            )
        }

        // 10. General Knowledge (Science, History, Geography, Law, Economics, Health Ed, Philosophy)
        val isStaticFactual = !lower.contains("my ") && !lower.contains("i ") &&
            !lower.contains("mere ") && !lower.contains("mujhe ") && !isAmbiguous &&
            recentMessages.isEmpty()
        return TaskClassification(
            category = AiTaskCategory.GENERAL_KNOWLEDGE,
            complexity = if (wordCount >= 14) TaskComplexity.MEDIUM else TaskComplexity.LOW,
            recommendedTier = ModelTier.BALANCED_FLASH,
            requiresLiveSearch = false,
            requiresDeepReasoning = wordCount >= 18,
            isAmbiguous = isAmbiguous,
            clarificationHint = if (isAmbiguous) "Briefly state key assumption or ask one concise clarifying question." else null,
            usesPersonalMemory = false,
            allowResponseCache = isStaticFactual,
            suggestedTemperature = 0.4f,
            useCompactSystemPrompt = false,
            allowStructuredMarkdown = true,
            resolvedTopicHint = dialogueContext.resolvedReferent ?: dialogueContext.activeTopic,
            reason = "General knowledge, concept explanation, or educational inquiry"
        )
    }

    private fun checkAmbiguity(
        lower: String,
        wordCount: Int,
        hasRecentContext: Boolean
    ): Boolean {
        val cleaned = lower.trim()
        if (cleaned in ambiguousReferentialPrompts && !hasRecentContext) return true
        if (wordCount <= 2 && cleaned.endsWith("?") && !hasRecentContext &&
            cleaned !in setOf("who?", "time?", "date?")
        ) {
            return true
        }
        val underspecifiedCompare = (cleaned == "which is better" || cleaned == "which one is better?" || cleaned == "compare them")
        if (underspecifiedCompare && !hasRecentContext) return true
        return false
    }
}
