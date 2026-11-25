package com.example.domain.ai

import com.example.data.model.ConversationMessage
import com.example.domain.knowledge.ExplanationStyle
import com.example.domain.knowledge.KnowledgeDepth
import com.example.domain.knowledge.KnowledgeDomain
import com.example.domain.knowledge.KnowledgeQueryAnalysis
import com.example.domain.knowledge.QuestionType
import com.example.domain.research.ResearchPlan
import java.util.Locale

enum class ConfidenceCalibration(val label: String, val guidance: String) {
    HIGH_DETERMINISTIC(
        label = "High — Deterministic Verification",
        guidance = "State verified deterministic results clearly without artificial hedging."
    ),
    HIGH_CONSENSUS(
        label = "High — Established Consensus",
        guidance = "Present established scientific or historical consensus directly while noting scope conditions."
    ),
    MODERATE_ANALYTICAL(
        label = "Moderate — Analytical / Comparative",
        guidance = "Compare explicit criteria neutrally and frame conclusions conditionally based on priorities/context."
    ),
    BOUNDED_HYPOTHETICAL(
        label = "Bounded — Hypothetical Inference",
        guidance = "State initial boundary assumptions explicitly and separate established laws from downstream speculation."
    ),
    UNCERTAIN_TIME_SENSITIVE(
        label = "Uncertain Without Live Verification",
        guidance = "Never guess current/contested facts; state clearly what requires live grounding or external verification."
    )
}

enum class ResponseLengthMode(val label: String, val directive: String) {
    DIRECT_CONCISE(
        label = "Direct & Concise",
        directive = "Keep the reply direct and concise (1–3 crisp sentences for simple facts; no redundant headings, preamble, or filler)."
    ),
    BALANCED_STRUCTURED(
        label = "Balanced & Structured",
        directive = "Lead with the direct answer in 1–2 sentences, then provide clean step-by-step reasoning or core examples."
    ),
    COMPREHENSIVE_MULTI_PART(
        label = "Comprehensive & Multi-Part",
        directive = "Cover every requested sub-question, comparison dimension, and caveat systematically while staying tight and readable."
    )
}

data class ReasoningAssessment(
    val steps: List<String>,
    val detectedContradictions: List<String>,
    val implicitAssumptions: List<String>,
    val confidence: ConfidenceCalibration,
    val confidenceReason: String,
    val lengthMode: ResponseLengthMode,
    val mathVerificationNote: String? = null
) {
    fun buildPromptDirective(): String {
        val sb = StringBuilder()
        sb.appendLine("ADVANCED REASONING & CALIBRATION:")
        sb.appendLine("- Response Length Mode: ${lengthMode.label} — ${lengthMode.directive}")
        sb.appendLine("- Confidence Calibration: ${confidence.label} (${confidenceReason}) — ${confidence.guidance}")

        if (detectedContradictions.isNotEmpty()) {
            sb.appendLine("- Contradiction / Impossibility Check (ADDRESS EXPLICITLY):")
            detectedContradictions.forEach { sb.appendLine("  * $it") }
        }

        if (implicitAssumptions.isNotEmpty()) {
            sb.appendLine("- Implicit Assumptions to Surface Briefly:")
            implicitAssumptions.forEach { sb.appendLine("  * $it") }
        }

        if (steps.isNotEmpty()) {
            sb.appendLine("- Structured Reasoning Plan: ${steps.joinToString(" -> ")}")
        }

        if (!mathVerificationNote.isNullOrBlank()) {
            sb.appendLine("- Deterministic Math Pre-Check: $mathVerificationNote")
        }

        return sb.toString().trim()
    }
}

/**
 * Performs multi-step reasoning planning, contradiction detection, implicit-assumption extraction,
 * confidence calibration, and answer length adaptation without exposing hidden scratchpad tags.
 */
object AdvancedReasoningEngine {

    fun assess(
        query: String,
        recentMessages: List<ConversationMessage> = emptyList(),
        classification: TaskClassification? = null,
        knowledgeAnalysis: KnowledgeQueryAnalysis? = null,
        researchPlan: ResearchPlan? = null,
        isDistress: Boolean = false
    ): ReasoningAssessment {
        val trimmed = query.trim()
        val lower = trimmed.lowercase(Locale.ROOT)
        val wordCount = trimmed.split(Regex("\\s+")).count { it.isNotBlank() }

        if (isDistress || classification?.category == AiTaskCategory.CASUAL_CHAT) {
            return ReasoningAssessment(
                steps = listOf("Acknowledge naturally", "Respond empathetically or conversationally"),
                detectedContradictions = emptyList(),
                implicitAssumptions = emptyList(),
                confidence = ConfidenceCalibration.HIGH_CONSENSUS,
                confidenceReason = "Conversational / supportive dialogue turn",
                lengthMode = ResponseLengthMode.DIRECT_CONCISE
            )
        }

        val contradictions = detectContradictions(lower, recentMessages)
        val assumptions = extractImplicitAssumptions(lower, knowledgeAnalysis, researchPlan)
        val lengthMode = resolveLengthMode(wordCount, classification, knowledgeAnalysis, researchPlan)
        val (confidence, reason) = calibrateConfidence(
            lower = lower,
            contradictions = contradictions,
            classification = classification,
            knowledgeAnalysis = knowledgeAnalysis,
            researchPlan = researchPlan
        )
        val steps = buildReasoningSteps(
            contradictions = contradictions,
            classification = classification,
            knowledgeAnalysis = knowledgeAnalysis,
            researchPlan = researchPlan
        )

        return ReasoningAssessment(
            steps = steps,
            detectedContradictions = contradictions,
            implicitAssumptions = assumptions,
            confidence = confidence,
            confidenceReason = reason,
            lengthMode = lengthMode
        )
    }

    fun detectContradictions(
        lower: String,
        recentMessages: List<ConversationMessage> = emptyList()
    ): List<String> {
        val found = mutableListOf<String>()

        // 1. Economic / Financial impossibility: zero risk + guaranteed high returns
        if ((lower.contains("zero risk") || lower.contains("no risk") || lower.contains("risk-free") || lower.contains("risk free")) &&
            (lower.contains("guaranteed high return") || lower.contains("guaranteed profit") || lower.contains("guaranteed 50%") || lower.contains("guaranteed return"))
        ) {
            found.add("Risk-Return Contradiction: Financial markets cannot deliver guaranteed high returns with zero risk; explain the risk-return trade-off plainly.")
        }

        // 2. Thermodynamic impossibility: perpetual motion / 100% thermal efficiency
        if (lower.contains("perpetual motion") ||
            (lower.contains("infinite energy") && (lower.contains("from nothing") || lower.contains("without fuel") || lower.contains("without input"))) ||
            (lower.contains("100% efficient") && (lower.contains("heat engine") || lower.contains("carnot")))
        ) {
            found.add("Thermodynamic Violation: Generating net infinite energy from nothing or a 100%-efficient cyclic heat engine violates the First and Second Laws of Thermodynamics.")
        }

        // 3. Relativistic impossibility: accelerating massive object past c
        if ((lower.contains("faster than light") || lower.contains("exceed speed of light") || lower.contains("travel at 2c")) &&
            (lower.contains("spaceship") || lower.contains("mass") || lower.contains("rocket") || lower.contains("particle with mass"))
        ) {
            found.add("Relativistic Limit: Under Special Relativity, accelerating any object with non-zero rest mass to or beyond c requires infinite energy.")
        }

        // 4. Direct self-contradictory logical predicates
        if ((lower.contains("always increases") && lower.contains("remains constant")) ||
            lower.contains("square circle") ||
            (lower.contains("completely offline") && (lower.contains("real-time cloud sync") || lower.contains("live internet")))
        ) {
            found.add("Logical Contradiction: Two mutually exclusive constraints are requested simultaneously; identify the conflict and propose compatible trade-offs.")
        }

        // 5. Cross-turn constraint conflict against recent user requirements
        val recentUserText = recentMessages
            .filter { it.sender.equals("user", ignoreCase = true) }
            .takeLast(4)
            .joinToString(" ") { it.text.lowercase(Locale.ROOT) }
        if ((recentUserText.contains("strictly offline") || recentUserText.contains("without internet") || recentUserText.contains("no cloud")) &&
            (lower.contains("real-time cloud") || lower.contains("live multiplayer sync") || lower.contains("fetch live web"))
        ) {
            found.add("Session Constraint Conflict: Earlier messages specified offline/no-cloud operation while this prompt requests live cloud connectivity; highlight the constraint conflict.")
        }

        return found
    }

    fun extractImplicitAssumptions(
        lower: String,
        knowledgeAnalysis: KnowledgeQueryAnalysis?,
        researchPlan: ResearchPlan?
    ): List<String> {
        val assumptions = mutableListOf<String>()
        val domain = knowledgeAnalysis?.primaryDomain

        if (domain == KnowledgeDomain.LAW_CONSTITUTIONAL ||
            lower.contains("tax") || lower.contains("constitutional") || lower.contains("legal")
        ) {
            if (!lower.contains("india") && !lower.contains("indian") && !lower.contains("us ") && !lower.contains("u.s.") && !lower.contains("uk ")) {
                assumptions.add("Jurisdiction is unspecified; state which legal jurisdiction or general doctrine is assumed.")
            }
        }

        if (domain in setOf(
                KnowledgeDomain.SCIENCE_PHYSICS,
                KnowledgeDomain.CHEMISTRY_BIOLOGY,
                KnowledgeDomain.MATHEMATICS_STATISTICS,
                KnowledgeDomain.ENGINEERING_TECHNOLOGY
            )
        ) {
            if (lower.contains("fall") || lower.contains("projectile") || lower.contains("kinetic energy") ||
                lower.contains("potential energy") || lower.contains("gravity") || lower.contains("boil") || lower.contains("gas")
            ) {
                assumptions.add("Assumes standard conditions (Earth gravity g ≈ 9.81 m/s², negligible air drag, or STP) unless specified otherwise.")
            }
        }

        if (knowledgeAnalysis?.questionType == QuestionType.HYPOTHETICAL_SCENARIO) {
            assumptions.add("Hypothetical counterfactual: separate laws held constant from the single altered parameter.")
        }

        if (lower.contains("always causes") || lower.contains("proves that") || lower.contains("correlation")) {
            assumptions.add("Check causal inference: correlation or co-occurrence alone does not prove direct causation.")
        }

        if (researchPlan?.isTimeSensitive == true && !lower.contains("2025") && !lower.contains("2026")) {
            assumptions.add("Time-sensitive inquiry: anchor claims explicitly to the latest verified date/period available.")
        }

        return assumptions.take(3)
    }

    private fun resolveLengthMode(
        wordCount: Int,
        classification: TaskClassification?,
        knowledgeAnalysis: KnowledgeQueryAnalysis?,
        researchPlan: ResearchPlan?
    ): ResponseLengthMode {
        val styles = knowledgeAnalysis?.styleModifiers.orEmpty()
        if (ExplanationStyle.SHORTER in styles) return ResponseLengthMode.DIRECT_CONCISE

        val depth = knowledgeAnalysis?.targetDepth
        val qType = knowledgeAnalysis?.questionType
        val category = classification?.category

        if (depth == KnowledgeDepth.ADVANCED ||
            category == AiTaskCategory.DEEP_RESEARCH ||
            category == AiTaskCategory.COMPLEX_REASONING ||
            qType == QuestionType.MULTI_PART ||
            qType == QuestionType.COMPARATIVE ||
            (researchPlan?.subQuestions?.size ?: 0) >= 2
        ) {
            return ResponseLengthMode.COMPREHENSIVE_MULTI_PART
        }

        val isSimpleFactoid = wordCount <= 12 &&
            (qType == QuestionType.DIRECT_FACTUAL || classification?.complexity == TaskComplexity.LOW) &&
            category !in setOf(AiTaskCategory.PROGRAMMING_CODE, AiTaskCategory.DOCUMENT_ANALYSIS)
        if (isSimpleFactoid) {
            return ResponseLengthMode.DIRECT_CONCISE
        }

        return ResponseLengthMode.BALANCED_STRUCTURED
    }

    private fun calibrateConfidence(
        lower: String,
        contradictions: List<String>,
        classification: TaskClassification?,
        knowledgeAnalysis: KnowledgeQueryAnalysis?,
        researchPlan: ResearchPlan?
    ): Pair<ConfidenceCalibration, String> {
        if (contradictions.isNotEmpty() || knowledgeAnalysis?.falsePremise?.hasFalsePremise == true) {
            return ConfidenceCalibration.HIGH_CONSENSUS to "Premise or logical contradiction is deterministically identifiable"
        }
        if (classification?.category == AiTaskCategory.MATHEMATICS ||
            knowledgeAnalysis?.questionType == QuestionType.QUANTITATIVE_SCIENTIFIC
        ) {
            return ConfidenceCalibration.HIGH_DETERMINISTIC to "Mathematical and symbolic equations admit exact verification"
        }
        if (researchPlan?.shouldTriggerSearch == true || classification?.requiresLiveSearch == true ||
            researchPlan?.isTimeSensitive == true || lower.contains("latest") || lower.contains("2026")
        ) {
            return ConfidenceCalibration.UNCERTAIN_TIME_SENSITIVE to "Facts are time-sensitive or contested and depend on verified live sources"
        }
        if (knowledgeAnalysis?.questionType == QuestionType.HYPOTHETICAL_SCENARIO) {
            return ConfidenceCalibration.BOUNDED_HYPOTHETICAL to "Counterfactual outcome depends on explicit boundary assumptions"
        }
        if (classification?.category in setOf(AiTaskCategory.COMPLEX_REASONING, AiTaskCategory.DEEP_RESEARCH) ||
            knowledgeAnalysis?.questionType == QuestionType.COMPARATIVE
        ) {
            return ConfidenceCalibration.MODERATE_ANALYTICAL to "Trade-offs depend on weights, priorities, and deployment context"
        }
        return ConfidenceCalibration.HIGH_CONSENSUS to "Core conceptual and scientific principles have strong consensus"
    }

    private fun buildReasoningSteps(
        contradictions: List<String>,
        classification: TaskClassification?,
        knowledgeAnalysis: KnowledgeQueryAnalysis?,
        researchPlan: ResearchPlan?
    ): List<String> {
        val steps = mutableListOf<String>()
        if (contradictions.isNotEmpty() || knowledgeAnalysis?.falsePremise?.hasFalsePremise == true) {
            steps.add("Clarify false premise or conflicting constraint")
        }
        when {
            classification?.category == AiTaskCategory.MATHEMATICS -> {
                steps.add("State governing formula")
                steps.add("Substitute known values step-by-step")
                steps.add("Verify result by back-substitution or dimensional check")
            }
            knowledgeAnalysis?.questionType == QuestionType.MULTI_PART -> {
                steps.add("Answer each sub-question explicitly in order")
                steps.add("Synthesize key connections concisely")
            }
            knowledgeAnalysis?.questionType == QuestionType.COMPARATIVE -> {
                steps.add("Define clear comparison criteria")
                steps.add("Contrast strengths and failure modes")
                steps.add("Give conditional recommendation")
            }
            researchPlan?.shouldTriggerSearch == true -> {
                steps.add("State verified findings with dates")
                steps.add("Separate confirmed facts from contested/ongoing claims")
            }
            else -> {
                steps.add("Deliver direct core answer first")
                steps.add("Explain mechanism or evidence cleanly")
            }
        }
        return steps
    }
}
