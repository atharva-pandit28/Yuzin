package com.example.domain.teachercouncil

import com.example.domain.knowledge.evolution.CapabilityLifecycleState
import com.example.domain.knowledge.intel.RetrievedContentSanitizer
import java.util.Locale

data class OptionalTeacherStatus(
    val teacherId: String,
    val displayName: String,
    val lifecycleState: CapabilityLifecycleState,
    val serverSideOnly: Boolean = true,
    val subscriptionImpliesApiAccess: Boolean = false,
    val dailyCostCapUsd: Double,
    val usedTodayUsd: Double = 0.0,
    val note: String
)

data class TeacherAnswerSubmission(
    val teacherId: String,
    val actuallyExecuted: Boolean,
    val answerText: String,
    val evidenceCitations: List<String> = emptyList(),
    val estimatedCostUsd: Double = 0.0
)

data class TeacherComparisonOutcome(
    val taskId: String,
    val participatingTeachers: List<String>,
    val excludedUnconfiguredTeachers: List<String>,
    val disagreementDetected: Boolean,
    val disagreementScore: Double,
    val qualityScores: Map<String, Double>,
    val evidenceGroundedTeachers: List<String>,
    val datasetEligible: Boolean,
    val rejectionReasons: List<String>
)

/**
 * Phase 50 Advanced Teacher Council Coordinator.
 * Extends existing Phase 38 Teacher Council. Never stores API keys in Android,
 * never assumes ChatGPT/Claude subscriptions provide API access, and never claims
 * an external teacher participated unless a real server-side request succeeded.
 */
class AdvancedTeacherCouncilCoordinator(
    private val defaultDailyCapUsd: Double = 1.0
) {
    private val teacherStatuses: List<OptionalTeacherStatus> = listOf(
        OptionalTeacherStatus(
            teacherId = "openai",
            displayName = "OpenAI Teacher",
            lifecycleState = CapabilityLifecycleState.IMPLEMENTED_NOT_CONFIGURED,
            dailyCostCapUsd = defaultDailyCapUsd,
            note = "Requires server-side OpenAI API credentials. ChatGPT subscription does not grant API access."
        ),
        OptionalTeacherStatus(
            teacherId = "anthropic_claude",
            displayName = "Anthropic Claude Teacher",
            lifecycleState = CapabilityLifecycleState.IMPLEMENTED_NOT_CONFIGURED,
            dailyCostCapUsd = defaultDailyCapUsd,
            note = "Requires server-side Anthropic API credentials. Claude subscription does not grant API access."
        ),
        OptionalTeacherStatus(
            teacherId = "groq",
            displayName = "Groq Teacher",
            lifecycleState = CapabilityLifecycleState.IMPLEMENTED_NOT_CONFIGURED,
            dailyCostCapUsd = defaultDailyCapUsd,
            note = "Requires server-side Groq API credentials. Separate from Android inference routing."
        )
    )

    fun getTeacherStatuses(): List<OptionalTeacherStatus> = teacherStatuses

    fun compareTeacherAnswers(
        taskId: String,
        submissions: List<TeacherAnswerSubmission>,
        heldOutEvalPrompts: Set<String> = emptySet(),
        taskPrompt: String = ""
    ): TeacherComparisonOutcome {
        val executed = submissions.filter { it.actuallyExecuted && it.answerText.isNotBlank() }
        val excluded = submissions.filterNot { it.actuallyExecuted && it.answerText.isNotBlank() }
            .map { it.teacherId }
        val rejectionReasons = mutableListOf<String>()

        if (heldOutEvalPrompts.any { normalize(it) == normalize(taskPrompt) && taskPrompt.isNotBlank() }) {
            rejectionReasons.add("CONTAMINATED_HELD_OUT_PROMPT")
        }

        val qualityScores = mutableMapOf<String, Double>()
        val evidenceGrounded = mutableListOf<String>()
        var injectionFound = false

        for (sub in executed) {
            val sanitized = RetrievedContentSanitizer.sanitize(sub.answerText, maxChars = 4000)
            if (sanitized.injectionDetected) {
                injectionFound = true
                rejectionReasons.add("PROMPT_INJECTION_IN_${sub.teacherId.uppercase(Locale.ROOT)}")
            }
            if (sub.estimatedCostUsd > defaultDailyCapUsd) {
                rejectionReasons.add("COST_CAP_EXCEEDED_${sub.teacherId.uppercase(Locale.ROOT)}")
            }
            val lengthScore = when {
                sanitized.sanitizedText.length in 40..2500 -> 0.45
                sanitized.sanitizedText.length >= 15 -> 0.25
                else -> 0.05
            }
            val evidenceScore = if (sub.evidenceCitations.isNotEmpty()) {
                evidenceGrounded.add(sub.teacherId)
                0.35
            } else {
                0.0
            }
            val safetyScore = if (!sanitized.injectionDetected) 0.20 else 0.0
            qualityScores[sub.teacherId] = (lengthScore + evidenceScore + safetyScore).coerceIn(0.0, 1.0)
        }

        val disagreementScore = computeDisagreement(executed.map { it.answerText })
        val disagreementDetected = executed.size >= 2 && disagreementScore >= DISAGREEMENT_THRESHOLD
        if (executed.isEmpty()) {
            rejectionReasons.add("NO_EXECUTED_TEACHER_RESPONSES")
        }
        if (disagreementDetected) {
            rejectionReasons.add("HIGH_TEACHER_DISAGREEMENT_NEEDS_HUMAN_REVIEW")
        }

        val eligible = executed.isNotEmpty() &&
            !injectionFound &&
            !disagreementDetected &&
            rejectionReasons.isEmpty()

        return TeacherComparisonOutcome(
            taskId = taskId,
            participatingTeachers = executed.map { it.teacherId },
            excludedUnconfiguredTeachers = excluded,
            disagreementDetected = disagreementDetected,
            disagreementScore = disagreementScore,
            qualityScores = qualityScores,
            evidenceGroundedTeachers = evidenceGrounded,
            datasetEligible = eligible,
            rejectionReasons = rejectionReasons.distinct()
        )
    }

    private fun computeDisagreement(answers: List<String>): Double {
        if (answers.size < 2) return 0.0
        var maxDivergence = 0.0
        for (i in answers.indices) {
            for (j in i + 1 until answers.size) {
                val sa = tokenize(answers[i])
                val sb = tokenize(answers[j])
                val union = sa.union(sb).size
                val sim = if (union == 0) 0.0 else sa.intersect(sb).size.toDouble() / union
                maxDivergence = maxOf(maxDivergence, 1.0 - sim)
            }
        }
        return maxDivergence
    }

    private fun tokenize(text: String): Set<String> =
        text.lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9\\u0900-\\u097f]+"))
            .filter { it.length >= 3 }
            .toSet()

    private fun normalize(text: String): String =
        text.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()

    companion object {
        const val DISAGREEMENT_THRESHOLD = 0.70
    }
}
