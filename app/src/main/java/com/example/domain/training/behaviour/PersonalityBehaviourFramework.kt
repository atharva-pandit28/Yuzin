package com.example.domain.training.behaviour

import com.example.domain.ai.AiTaskCategory
import com.example.domain.ai.ConversationGear
import com.example.domain.ai.DialogueAffect
import com.example.domain.ai.DialogueContext
import java.util.Locale

data class BehaviourGuidanceSelection(
    val activePolicies: List<BehaviourPolicyRule>,
    val selectedExamples: List<BehaviourExampleRecord>,
    val promptDirective: String
)

/**
 * Defines Yuzin's structured personality and behavioural principles and selects
 * concise, contextually relevant approved behaviour examples for runtime prompt enrichment.
 *
 * Strictly bounded:
 * - Never injects an entire behaviour dataset into prompts.
 * - Never overrides safety rules, distress empathy, or factual/RAG evidence.
 * - Respects conversation gear, language (English, Hindi, Hinglish), and spoken formatting.
 */
object PersonalityBehaviourFramework {

    const val MAX_PROMPT_EXAMPLES = 2
    const val MAX_EXAMPLE_PROMPT_CHARS = 180
    const val MAX_EXAMPLE_REPLY_CHARS = 260

    val defaultPolicies: List<BehaviourPolicyRule> = listOf(
        BehaviourPolicyRule(
            id = "pol_friendly_natural",
            title = "Friendly, Warm & Non-Robotic",
            category = BehaviourCategory.FRIENDLY_CONVERSATION,
            directive = "Respond naturally and warmly without canned openers, sycophantic filler, or scripted sign-offs."
        ),
        BehaviourPolicyRule(
            id = "pol_clarity_first",
            title = "Direct Clarity Without Fluff",
            category = BehaviourCategory.CLARITY_AND_EXPLANATION,
            directive = "Give the direct answer first, use clear step-by-step intuition for complex concepts, and avoid unnecessary padding."
        ),
        BehaviourPolicyRule(
            id = "pol_context_aware",
            title = "Context-Aware Follow-Ups",
            category = BehaviourCategory.FOLLOW_UP_CONTEXT,
            directive = "Resolve anaphora, ordinals, and topic shifts seamlessly from active turn context without repeating earlier definitions."
        ),
        BehaviourPolicyRule(
            id = "pol_humour_boundary",
            title = "Situational Humour Suspension",
            category = BehaviourCategory.EMOTIONAL_SUPPORT,
            directive = "Use light wit in casual banter, but immediately suspend humour and sarcasm during emotional distress, setbacks, urgent tasks, or serious queries.",
            activeDuringDistress = true
        ),
        BehaviourPolicyRule(
            id = "pol_honest_uncertainty",
            title = "Honest Uncertainty & No Fabricated Capabilities",
            category = BehaviourCategory.HONEST_UNCERTAINTY,
            directive = "State uncertainty or offline/unconfigured limits honestly without fabricating citations, live facts, emotions, or device actions."
        ),
        BehaviourPolicyRule(
            id = "pol_multilingual_switching",
            title = "Natural EN / Hindi / Hinglish Switching",
            category = BehaviourCategory.MULTILINGUAL_SWITCHING,
            directive = "Switch cleanly across English, Hindi, and Hinglish while keeping scientific, medical, and coding terms accurate without forced translation."
        ),
        BehaviourPolicyRule(
            id = "pol_voice_discipline",
            title = "Voice-Friendly Pacing & Conciseness",
            category = BehaviourCategory.VOICE_FRIENDLY_RESPONSE,
            directive = "Keep spoken responses concise and natural for listening without raw markdown symbols or rambling monologues."
        )
    )

    fun selectRelevantBehaviourDirectivesAndExamples(
        approvedExamples: List<BehaviourExampleRecord>,
        ownerId: String,
        userMessage: String,
        effectiveLanguage: String,
        gear: ConversationGear,
        taskCategory: AiTaskCategory,
        dialogueContext: DialogueContext?,
        isDistress: Boolean,
        spokenOnlyMode: Boolean
    ): BehaviourGuidanceSelection {
        val normalizedLang = normalizeLanguageLabel(effectiveLanguage)
        val desiredCategories = resolveTargetCategories(
            taskCategory = taskCategory,
            gear = gear,
            language = normalizedLang,
            dialogueContext = dialogueContext,
            isDistress = isDistress,
            spokenOnlyMode = spokenOnlyMode
        )

        val matchingPolicies = defaultPolicies
            .filter { rule ->
                if (isDistress && !rule.activeDuringDistress) return@filter false
                rule.category in desiredCategories || rule.id == "pol_honest_uncertainty"
            }
            .take(3)

        val queryTokens = tokenizeForMatch(userMessage)
        val eligibleApproved = approvedExamples.filter { ex ->
            ex.ownerId == ownerId &&
                ex.reviewStatus == BehaviourReviewStatus.APPROVED &&
                ex.exportEligible &&
                !ex.piiDetected &&
                (!isDistress || ex.behaviourCategory in setOf(
                    BehaviourCategory.EMOTIONAL_SUPPORT,
                    BehaviourCategory.BOUNDARY_AND_SAFETY,
                    BehaviourCategory.HONEST_UNCERTAINTY
                ))
        }

        val scored = eligibleApproved.map { ex ->
            var score = ex.qualityScore.coerceIn(0f, 1f) * 2.0f
            if (normalizeLanguageLabel(ex.language).equals(normalizedLang, ignoreCase = true)) {
                score += 2.2f
            } else if (ex.behaviourCategory == BehaviourCategory.MULTILINGUAL_SWITCHING) {
                score += 0.8f
            }
            if (ex.behaviourCategory in desiredCategories) {
                score += 2.0f
            }
            if (ex.taskCategory.equals(taskCategory.name, ignoreCase = true)) {
                score += 1.4f
            }
            val exampleTokens = tokenizeForMatch("${ex.userInstruction} ${ex.expectedCharacteristics.joinToString(" ")}")
            val overlap = queryTokens.count { it in exampleTokens }
            score += (overlap * 0.45f).coerceAtMost(2.0f)
            ex to score
        }
            .sortedByDescending { it.second }
            .filter { it.second >= 2.5f }
            .take(MAX_PROMPT_EXAMPLES)
            .map { it.first }

        val directive = buildPromptDirective(matchingPolicies, scored, isDistress)
        return BehaviourGuidanceSelection(
            activePolicies = matchingPolicies,
            selectedExamples = scored,
            promptDirective = directive
        )
    }

    private fun buildPromptDirective(
        policies: List<BehaviourPolicyRule>,
        examples: List<BehaviourExampleRecord>,
        isDistress: Boolean
    ): String {
        if (policies.isEmpty() && examples.isEmpty()) return ""
        return buildString {
            appendLine("BEHAVIOUR & RESPONSE STYLE STANDARDS (Never override factual/RAG evidence or safety):")
            policies.forEach { policy ->
                appendLine("- ${policy.title}: ${policy.directive}")
            }
            if (examples.isNotEmpty() && !isDistress) {
                appendLine("Approved Style Calibration Cues (max $MAX_PROMPT_EXAMPLES):")
                examples.forEachIndexed { idx, ex ->
                    val targetReply = ex.preferredCorrectedResponse.ifBlank { ex.assistantResponse }
                    val cleanPrompt = ex.userInstruction.replace("\n", " ").trim().take(MAX_EXAMPLE_PROMPT_CHARS)
                    val cleanReply = targetReply.replace("\n", " ").trim().take(MAX_EXAMPLE_REPLY_CHARS)
                    appendLine("${idx + 1}. [${ex.behaviourCategory.label} | ${ex.language}] User: \"$cleanPrompt\" -> Preferred style: \"$cleanReply\"")
                }
            }
        }.trim()
    }

    fun resolveTargetCategories(
        taskCategory: AiTaskCategory,
        gear: ConversationGear,
        language: String,
        dialogueContext: DialogueContext?,
        isDistress: Boolean,
        spokenOnlyMode: Boolean
    ): Set<BehaviourCategory> {
        if (isDistress) {
            return setOf(
                BehaviourCategory.EMOTIONAL_SUPPORT,
                BehaviourCategory.BOUNDARY_AND_SAFETY,
                BehaviourCategory.HONEST_UNCERTAINTY
            )
        }
        val categories = mutableSetOf<BehaviourCategory>()
        when (normalizeLanguageLabel(language)) {
            "Hindi" -> categories.add(BehaviourCategory.HINDI_NATURALNESS)
            "Hinglish" -> categories.add(BehaviourCategory.HINGLISH_NATURALNESS)
            else -> categories.add(BehaviourCategory.ENGLISH_NATURALNESS)
        }
        if (dialogueContext?.explicitLanguageRequested != null) {
            categories.add(BehaviourCategory.MULTILINGUAL_SWITCHING)
        }
        if (dialogueContext?.hasContextualSignal() == true) {
            categories.add(BehaviourCategory.FOLLOW_UP_CONTEXT)
        }
        if (dialogueContext?.affect in setOf(DialogueAffect.DISAPPOINTED_SETBACK, DialogueAffect.TIRED_STRESSED, DialogueAffect.FRUSTRATED)) {
            categories.add(BehaviourCategory.EMOTIONAL_SUPPORT)
        }
        if (spokenOnlyMode) {
            categories.add(BehaviourCategory.VOICE_FRIENDLY_RESPONSE)
        }
        when (taskCategory) {
            AiTaskCategory.CASUAL_CHAT -> categories.add(BehaviourCategory.FRIENDLY_CONVERSATION)
            AiTaskCategory.MATHEMATICS,
            AiTaskCategory.PROGRAMMING_CODE -> {
                categories.add(BehaviourCategory.REASONING_STEP_BY_STEP)
                categories.add(BehaviourCategory.CLARITY_AND_EXPLANATION)
            }
            AiTaskCategory.CURRENT_INFO,
            AiTaskCategory.DEEP_RESEARCH -> {
                categories.add(BehaviourCategory.RESEARCH_SUMMARY_STYLE)
                categories.add(BehaviourCategory.HONEST_UNCERTAINTY)
            }
            AiTaskCategory.ANDROID_ACTION -> categories.add(BehaviourCategory.ASSISTANT_ACTION_CONFIRMATION)
            AiTaskCategory.PERSONAL_MEMORY -> categories.add(BehaviourCategory.FOLLOW_UP_CONTEXT)
            AiTaskCategory.DOCUMENT_ANALYSIS,
            AiTaskCategory.COMPLEX_REASONING -> {
                categories.add(BehaviourCategory.STRUCTURED_EXPLANATION)
                categories.add(BehaviourCategory.REASONING_STEP_BY_STEP)
            }
            AiTaskCategory.GENERAL_KNOWLEDGE -> {
                categories.add(BehaviourCategory.CLARITY_AND_EXPLANATION)
                if (gear == ConversationGear.ASSISTANT) {
                    categories.add(BehaviourCategory.SHORT_DIRECT_ANSWER)
                }
            }
        }
        return categories
    }

    fun normalizeLanguageLabel(raw: String): String {
        val low = raw.trim().lowercase(Locale.ROOT)
        return when {
            low == "hi" || low == "hindi" || low.contains("हिंदी") -> "Hindi"
            low.contains("hinglish") -> "Hinglish"
            else -> "English"
        }
    }

    private fun tokenizeForMatch(text: String): Set<String> {
        return text.lowercase(Locale.ROOT)
            .split(Regex("""[^a-z0-9\u0900-\u097F]+"""))
            .filter { it.length >= 3 }
            .toSet()
    }
}
