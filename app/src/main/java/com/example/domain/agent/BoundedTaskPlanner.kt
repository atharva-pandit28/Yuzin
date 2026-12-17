package com.example.domain.agent

import com.example.domain.action.ActionParser
import java.util.Locale

data class ProposedStepSpec(
    val stepId: String? = null,
    val toolId: String,
    val title: String? = null,
    val arguments: Map<String, String> = emptyMap(),
    val dependsOn: List<String> = emptyList(),
    val maxRetries: Int? = null,
    val timeoutMillis: Long? = null,
    val expectedOutcome: String? = null
)

class BoundedTaskPlanner(
    private val registry: AgentToolRegistry,
    private val safetyManager: ActionSafetyManager
) {

    fun buildPlan(
        ownerUid: String,
        conversationId: String,
        userMessage: String,
        classification: AgentIntentClassification,
        nowMillis: Long,
        proposedSteps: List<ProposedStepSpec>? = null
    ): Result<AgentTaskPlan> {
        val specs = proposedSteps ?: decomposePrompt(userMessage, classification, nowMillis)
        if (specs.isEmpty()) {
            return Result.failure(IllegalArgumentException("No executable steps could be planned from this prompt."))
        }
        if (specs.size > AgentBounds.MAX_PLAN_STEPS) {
            return Result.failure(
                IllegalArgumentException(
                    "Task plan exceeds bounded limit of ${AgentBounds.MAX_PLAN_STEPS} steps."
                )
            )
        }

        val steps = mutableListOf<AgentTaskStep>()
        val seenIds = mutableSetOf<String>()

        for ((index, spec) in specs.withIndex()) {
            val stepId = (spec.stepId?.takeIf { it.isNotBlank() } ?: "step_${index + 1}").trim()
            if (!seenIds.add(stepId)) {
                return Result.failure(IllegalArgumentException("Duplicate step ID '$stepId' in plan."))
            }

            val validation = registry.validateArguments(spec.toolId, spec.arguments)
            val tool = validation.getOrElse { return Result.failure(it) }

            val effectiveRisk = safetyManager.resolveEffectiveRisk(tool, spec.arguments)
            val needsConfirm = safetyManager.requiresConfirmation(ownerUid, effectiveRisk)
            val boundedTimeout = (spec.timeoutMillis ?: tool.timeoutMillis)
                .coerceIn(200L, AgentBounds.MAX_TASK_TIMEOUT_MS)
            val maxRetries = (spec.maxRetries ?: AgentBounds.MAX_STEP_RETRIES)
                .coerceIn(0, AgentBounds.MAX_STEP_RETRIES)
                .let { if (effectiveRisk == ActionRiskLevel.LOW) it else minOf(it, 1) }

            steps.add(
                AgentTaskStep(
                    stepId = stepId,
                    orderIndex = index,
                    toolId = tool.toolId,
                    title = (spec.title?.takeIf { it.isNotBlank() } ?: tool.name).trim(),
                    arguments = spec.arguments.toMap(),
                    dependsOn = spec.dependsOn.map { it.trim() }.filter { it.isNotBlank() },
                    riskLevel = effectiveRisk,
                    requiresConfirmation = needsConfirm,
                    state = AgentExecutionState.CREATED,
                    maxRetries = maxRetries,
                    timeoutMillis = boundedTimeout,
                    expectedOutcome = spec.expectedOutcome ?: tool.description,
                    actionType = tool.mappedActionType
                )
            )
        }

        validateDag(steps).onFailure { return Result.failure(it) }

        val plan = AgentTaskPlan(
            ownerUid = ownerUid,
            conversationId = conversationId,
            intent = classification.intent,
            goalSummary = userMessage.trim().take(200),
            steps = steps,
            state = AgentExecutionState.PLANNING,
            createdAtMillis = nowMillis,
            updatedAtMillis = nowMillis,
            stateHistory = listOf(
                AgentExecutionState.CREATED,
                AgentExecutionState.CLASSIFYING,
                AgentExecutionState.PLANNING
            )
        )
        return Result.success(plan)
    }

    private fun validateDag(steps: List<AgentTaskStep>): Result<Unit> {
        val byId = steps.associateBy { it.stepId }
        for (step in steps) {
            for (dep in step.dependsOn) {
                if (dep !in byId) {
                    return Result.failure(
                        IllegalArgumentException("Step '${step.stepId}' depends on unknown step '$dep'.")
                    )
                }
                if (dep == step.stepId) {
                    return Result.failure(
                        IllegalArgumentException("Step '${step.stepId}' cannot depend on itself.")
                    )
                }
            }
        }

        val visiting = mutableSetOf<String>()
        val visited = mutableSetOf<String>()

        fun hasCycle(id: String): Boolean {
            if (id in visiting) return true
            if (id in visited) return false
            visiting.add(id)
            val node = byId[id] ?: return false
            for (dep in node.dependsOn) {
                if (hasCycle(dep)) return true
            }
            visiting.remove(id)
            visited.add(id)
            return false
        }

        for (step in steps) {
            if (hasCycle(step.stepId)) {
                return Result.failure(IllegalArgumentException("Cyclic dependency detected in task plan."))
            }
        }
        return Result.success(Unit)
    }

    private fun decomposePrompt(
        userMessage: String,
        classification: AgentIntentClassification,
        nowMillis: Long
    ): List<ProposedStepSpec> {
        if (classification.intent in setOf(
                AgentIntentType.GENERAL_CONVERSATION,
                AgentIntentType.INFORMATION_REQUEST,
                AgentIntentType.CLARIFICATION_REQUIRED,
                AgentIntentType.UNSUPPORTED_REQUEST
            )
        ) {
            return emptyList()
        }

        val clauses = AgentIntentClassifier.splitMultiStepClauses(userMessage)
            .ifEmpty { listOf(userMessage.trim()) }
        val specs = mutableListOf<ProposedStepSpec>()
        val readStepIds = mutableListOf<String>()

        for (clause in clauses) {
            if (specs.size >= AgentBounds.MAX_PLAN_STEPS) {
                return specs + ProposedStepSpec(toolId = "overflow.marker", title = "Overflow")
            }
            val cl = clause.lowercase(Locale.ROOT)
            val sid = "step_${specs.size + 1}"

            when {
                Regex("""\b(?:knowledge(?:\s+library)?|documents?|docs?|library|files?)\b""").containsMatchIn(cl) &&
                    Regex("""\b(?:search|find|check|look\s+up|according|from)\b""").containsMatchIn(cl) -> {
                    val q = clause.replace(
                        Regex("""(?i)\b(?:search|check|look\s+up|find\s+in|from|in|my|knowledge(?:\s+library)?|documents?|docs?|library|for|about)\b"""),
                        " "
                    ).replace(Regex("""\s+"""), " ").trim().ifBlank { clause }
                    specs.add(
                        ProposedStepSpec(
                            stepId = sid,
                            toolId = "knowledge.search",
                            title = "Search knowledge library for '${q.take(40)}'",
                            arguments = mapOf("query" to q.take(220), "topK" to "5")
                        )
                    )
                    readStepIds.add(sid)
                }

                Regex("""\b(?:remember|memor(?:y|ies)|recall)\b""").containsMatchIn(cl) -> {
                    val q = clause.replace(
                        Regex("""(?i)\b(?:what\s+do\s+you\s+remember|do\s+you\s+remember|check|search|my|memories|about)\b"""),
                        " "
                    ).replace(Regex("""\s+"""), " ").trim().ifBlank { clause }
                    specs.add(
                        ProposedStepSpec(
                            stepId = sid,
                            toolId = "memory.search",
                            title = "Search approved memories for '${q.take(40)}'",
                            arguments = mapOf("query" to q.take(180), "maxResults" to "5")
                        )
                    )
                    readStepIds.add(sid)
                }

                cl.contains("summarize") && (cl.contains("chat") || cl.contains("conversation")) -> {
                    specs.add(
                        ProposedStepSpec(
                            stepId = sid,
                            toolId = "conversation.summarize",
                            title = "Summarize conversation context",
                            arguments = mapOf("focus" to clause.take(140))
                        )
                    )
                    readStepIds.add(sid)
                }

                else -> {
                    val parsed = ActionParser.parseCommand(clause, nowMillis)
                    if (parsed != null) {
                        val toolId = AgentIntentClassifier.mapActionTypeToToolId(parsed.actionType)
                        val isReadOnly = toolId == "calendar.view" ||
                            toolId == "web.search" ||
                            (toolId == "note.manage" && parsed.parameters["operation"] in setOf("LIST", "SEARCH")) ||
                            (toolId == "task.manage" && parsed.parameters["operation"] == "LIST") ||
                            (toolId == "reminder.manage" && parsed.parameters["operation"] == "LIST") ||
                            (toolId == "timer.manage" && parsed.parameters["operation"] == "CHECK")

                        val deps = if (!isReadOnly && readStepIds.isNotEmpty() && (cl.contains("summary") || cl.contains("result") || specs.isNotEmpty())) {
                            listOf(readStepIds.last())
                        } else {
                            emptyList()
                        }

                        specs.add(
                            ProposedStepSpec(
                                stepId = sid,
                                toolId = toolId,
                                title = parsed.summary,
                                arguments = parsed.parameters,
                                dependsOn = deps
                            )
                        )
                        if (isReadOnly) readStepIds.add(sid)
                    }
                }
            }
        }
        return specs
    }
}
