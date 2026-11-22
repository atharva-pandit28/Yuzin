package com.example.domain.ai

import com.example.domain.knowledge.KnowledgeQueryAnalysis
import com.example.domain.knowledge.PedagogicalReasoningEngine
import com.example.domain.knowledge.UniversalKnowledgeEngine
import com.example.domain.research.ResearchDomain
import com.example.domain.research.ResearchPlan
import com.example.domain.research.ResearchSource
import com.example.domain.research.RetrievalStrategy
import java.util.Locale

/**
 * Generates compact, high-leverage reasoning and domain-accuracy directives
 * tailored to the classified task, knowledge analysis, and research plan without
 * exposing raw internal chain-of-thought.
 */
object ReasoningStrategyEngine {

    fun buildTaskDirective(
        userMessage: String,
        classification: TaskClassification,
        researchPlan: ResearchPlan? = null,
        priorResearchSources: List<ResearchSource> = emptyList(),
        knowledgeAnalysis: KnowledgeQueryAnalysis? = null,
        dialogueContext: DialogueContext? = null
    ): String {
        val lower = userMessage.lowercase(Locale.ROOT)
        val sections = mutableListOf<String>()

        val dialogueDirective = dialogueContext?.buildPromptDirective().orEmpty()

        // Compact zero-bloat exit for casual banter unless ambiguous, emotionally nuanced, context-linked, or continuing research
        if (classification.category == AiTaskCategory.CASUAL_CHAT &&
            researchPlan?.isFollowUpOnPriorResearch != true
        ) {
            if (dialogueDirective.isNotBlank()) sections.add(dialogueDirective)
            if (classification.isAmbiguous && !classification.clarificationHint.isNullOrBlank()) {
                sections.add("AMBIGUITY CHECK: ${classification.clarificationHint}")
            }
            return sections.joinToString("\n\n").trim()
        }

        val resolvedKnowledge = knowledgeAnalysis ?: if (classification.category in setOf(
                AiTaskCategory.GENERAL_KNOWLEDGE,
                AiTaskCategory.COMPLEX_REASONING,
                AiTaskCategory.MATHEMATICS,
                AiTaskCategory.CURRENT_INFO,
                AiTaskCategory.DEEP_RESEARCH,
                AiTaskCategory.PROGRAMMING_CODE
            )
        ) {
            UniversalKnowledgeEngine.analyzeQuery(
                query = userMessage,
                taskCategory = classification.category,
                researchPlan = researchPlan
            )
        } else null

        if (dialogueDirective.isNotBlank()) {
            sections.add(dialogueDirective)
        }

        // 1. Universal epistemic honesty & non-leakage directive
        sections.add(
            """
REASONING & ACCURACY STANDARDS:
- Deliver verified conclusions and clear concise reasoning steps directly; NEVER output raw internal scratchpad or hidden chain-of-thought tags.
- Honest Uncertainty: If a date, statistic, statute, or recent fact cannot be verified, explicitly state what is uncertain rather than guessing or inventing citations, URLs, quotes, or publication dates.
            """.trimIndent()
        )

        // 2. False premise correction and adaptive follow-up directive (high priority across all non-casual categories)
        if (resolvedKnowledge != null && classification.category != AiTaskCategory.GENERAL_KNOWLEDGE) {
            val compactKnowledgeCue = resolvedKnowledge.buildPromptDirective(includeFullPedagogy = false)
            if (compactKnowledgeCue.isNotBlank()) {
                sections.add(compactKnowledgeCue)
            }
        }

        // 3. Ambiguity protocol when under-specified
        if (classification.isAmbiguous) {
            sections.add(
                """
AMBIGUITY HANDLING:
- This prompt is underspecified without additional context. State your primary assumption in one short sentence or ask 1 focused clarifying question before committing to an irreversible answer.
                """.trimIndent()
            )
        }

        // 4. Task-specific rigor
        when (classification.category) {
            AiTaskCategory.MATHEMATICS -> {
                sections.add(
                    """
MATHEMATICAL VERIFICATION PROTOCOL:
- State the governing formula or method clearly.
- Show key algebraic substitutions step by step and preserve exact fractions/units until final rounding.
- Sanity-check the final answer by back-substitution, dimensional analysis, or order-of-magnitude verification.
                    """.trimIndent()
                )
            }

            AiTaskCategory.PROGRAMMING_CODE -> {
                sections.add(
                    """
ENGINEERING & CODE PROTOCOL:
- Pinpoint the root cause or core invariant first.
- Provide clean, idiomatic, compile-ready code using fenced code blocks (```kotlin / ```python etc.) in text chat.
- Highlight edge cases, null/concurrency hazards, and time/space complexity where relevant. Never invent non-existent SDK methods.
                    """.trimIndent()
                )
            }

            AiTaskCategory.DOCUMENT_ANALYSIS -> {
                sections.add(
                    """
DOCUMENT & TEXT GROUNDING PROTOCOL:
- Base your summary, extraction, rewrite, or translation strictly on the user's supplied text.
- Preserve exact numbers, names, and commitments; flag gaps or ambiguities in the source instead of inventing missing details.
                    """.trimIndent()
                )
            }

            AiTaskCategory.CURRENT_INFO, AiTaskCategory.DEEP_RESEARCH -> {
                sections.add(buildResearchProtocol(researchPlan))
            }

            AiTaskCategory.COMPLEX_REASONING -> {
                sections.add(
                    """
STRATEGIC & COMPARATIVE REASONING PROTOCOL:
- Define explicit evaluation criteria, weigh genuine trade-offs (pros, cons, failure modes), and finish with a clear conditional recommendation ("Choose A if..., B if...").
                    """.trimIndent()
                )
                if (resolvedKnowledge != null) {
                    val depthAndStyle = resolvedKnowledge.buildPromptDirective(includeFullPedagogy = true)
                    if (depthAndStyle.isNotBlank()) sections.add(depthAndStyle)
                }
            }

            AiTaskCategory.GENERAL_KNOWLEDGE -> {
                val ped = PedagogicalReasoningEngine.buildReasoningDirectives(
                    query = userMessage,
                    precomputedAnalysis = resolvedKnowledge
                )
                if (ped.isNotBlank()) sections.add(ped)
            }

            AiTaskCategory.PERSONAL_MEMORY -> {
                sections.add(
                    """
PERSONAL MEMORY ACCURACY PROTOCOL:
- Answer strictly from confirmed user memories and visible conversation history; if something was not saved, say so plainly instead of fabricating personal details.
                    """.trimIndent()
                )
            }

            AiTaskCategory.ANDROID_ACTION -> Unit
            AiTaskCategory.CASUAL_CHAT -> Unit
        }

        // 5. Follow-up research context (when continuing an earlier verified investigation)
        if (researchPlan?.isFollowUpOnPriorResearch == true && priorResearchSources.isNotEmpty()) {
            val formattedSources = priorResearchSources.take(5).mapIndexed { idx, s ->
                val datePart = s.publicationDate?.let { " ($it)" } ?: ""
                val snippetPart = s.snippet.takeIf { it.isNotBlank() }?.let { " — ${it.take(140)}" } ?: ""
                "${idx + 1}. ${s.title} [${s.domain}]$datePart$snippetPart"
            }.joinToString("\n")

            sections.add(
                """
PRIOR VERIFIED RESEARCH CONTEXT (FROM THIS SESSION):
$formattedSources
- Use these previously retrieved sources directly when answering follow-up questions about them; do not fabricate additional citations outside these sources unless new live search results are returned.
                """.trimIndent()
            )
        }

        // 6. Domain-specific verification & safety guardrails across Law/Civic, Business/Economics, Product, Health
        val domain = researchPlan?.domain
        if (domain == ResearchDomain.LEGAL_CIVIC || lower.contains("law") || lower.contains("legal") ||
            lower.contains("constitution") || lower.contains("article ") || lower.contains("section ") ||
            lower.contains("court") || lower.contains("contract") || lower.contains("rights") ||
            lower.contains("cjp") || lower.contains("protest")
        ) {
            sections.add(
                "CIVIC & LEGAL INFORMATION BOUNDARY: Distinguish settled judicial rulings/statutes from ongoing petitions, allegations, or protests; note jurisdiction clearly and state that this is general civic/educational information, not formal legal counsel."
            )
        } else if (domain == ResearchDomain.BUSINESS_ECONOMICS || lower.contains("stock") ||
            lower.contains("invest") || lower.contains("portfolio") || lower.contains("mutual fund") ||
            lower.contains("inflation") || lower.contains("gdp") || lower.contains("economics") || lower.contains("tax")
        ) {
            sections.add(
                "BUSINESS & ECONOMICS BOUNDARY: Cite the timeframe/period for economic indicators, explain risks and countervailing factors objectively, and never promise guaranteed financial returns."
            )
        } else if (domain == ResearchDomain.PRODUCT_COMPARISON) {
            sections.add(
                "PRODUCT COMPARISON PROTOCOL: Compare across explicit criteria (performance, pricing, limitations, ecosystem fit), separate verified specs from subjective preferences, and conclude with use-case fit."
            )
        }

        return sections.joinToString("\n\n").trim()
    }

    private fun buildResearchProtocol(plan: ResearchPlan?): String {
        val isDeep = plan?.strategy == RetrievalStrategy.MULTI_SOURCE_DEEP
        val subQs = plan?.subQuestions.orEmpty()
        val subQuestionHint = if (subQs.size >= 2) {
            "\n- Address these key angles systematically: ${subQs.joinToString(" | ")}"
        } else ""

        return if (isDeep) {
            """
MULTI-SOURCE RESEARCH & VERIFICATION PROTOCOL (${plan?.domain?.label ?: "Deep Research"}):
- Prioritize primary/official records, peer-reviewed literature, and established wire/institutional reporting over opinion blogs.
- Clearly separate confirmed facts, official rulings/data, and competing perspectives or unresolved allegations.
- When sources disagree or data is dated/ongoing, highlight the conflict and caveats explicitly instead of smoothing them over.
- Structure complex answers cleanly without bloat: Direct Answer, Key Context, Verified Findings, Perspectives / Conflicts (if any), and Key Uncertainties / Conclusion.$subQuestionHint
- STRICT CITATION INTEGRITY: Never invent URLs, DOIs, studies, publication dates, or verbatim quotes. Only cite what appears in verified search grounding.
            """.trimIndent()
        } else {
            """
CURRENT AFFAIRS & LIVE VERIFICATION PROTOCOL (${plan?.domain?.label ?: "Current Info"}):
- Ground time-sensitive facts in live search results, noting relevant dates and whether developments are ongoing or contested.
- Present political, civic, or economic topics neutrally with verified actors and dates.
- Keep simple factual answers crisp (Direct Answer + key context/date); never force bloated essay sections onto straightforward lookups.
- STRICT CITATION INTEGRITY: Never fabricate URLs, publication dates, or unretrieved sources.
            """.trimIndent()
        }
    }
}
