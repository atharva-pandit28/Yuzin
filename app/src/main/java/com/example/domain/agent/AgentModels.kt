package com.example.domain.agent

import com.example.domain.action.ActionType
import java.security.MessageDigest
import java.util.UUID

object AgentBounds {
    const val MAX_PLAN_STEPS: Int = 5
    const val MAX_TASK_TIMEOUT_MS: Long = 30_000L
    const val MAX_STEP_RETRIES: Int = 2
    const val DEFAULT_STEP_TIMEOUT_MS: Long = 8_000L
    const val DEFAULT_CONFIRMATION_TTL_MS: Long = 300_000L
}

enum class AgentIntentType(val displayLabel: String) {
    GENERAL_CONVERSATION("General Conversation"),
    INFORMATION_REQUEST("Information Request"),
    KNOWLEDGE_RETRIEVAL("Knowledge Retrieval"),
    MEMORY_RECALL("Memory Recall"),
    ACTION_REQUEST("Action Request"),
    MULTI_STEP_TASK("Multi-Step Task"),
    CLARIFICATION_REQUIRED("Clarification Required"),
    UNSUPPORTED_REQUEST("Unsupported Request")
}

enum class ActionRiskLevel(val displayLabel: String) {
    LOW("Low Risk"),
    MEDIUM("Medium Risk"),
    HIGH("High Risk")
}

enum class AgentExecutionState(val displayLabel: String) {
    CREATED("Created"),
    CLASSIFYING("Classifying"),
    PLANNING("Planning"),
    AWAITING_CONFIRMATION("Awaiting Confirmation"),
    READY("Ready"),
    RUNNING("Running"),
    PAUSED("Paused"),
    COMPLETED("Completed"),
    PARTIALLY_COMPLETED("Partially Completed"),
    FAILED("Failed"),
    CANCELLED("Cancelled"),
    TIMED_OUT("Timed Out");

    val isTerminal: Boolean
        get() = this == COMPLETED ||
            this == PARTIALLY_COMPLETED ||
            this == FAILED ||
            this == CANCELLED ||
            this == TIMED_OUT

    fun canTransitionTo(next: AgentExecutionState): Boolean {
        if (next == this) return true
        return next in LEGAL_TRANSITIONS[this].orEmpty()
    }

    companion object {
        val LEGAL_TRANSITIONS: Map<AgentExecutionState, Set<AgentExecutionState>> = mapOf(
            CREATED to setOf(CLASSIFYING, PLANNING, FAILED, CANCELLED),
            CLASSIFYING to setOf(PLANNING, COMPLETED, FAILED, CANCELLED),
            PLANNING to setOf(AWAITING_CONFIRMATION, READY, COMPLETED, FAILED, CANCELLED),
            AWAITING_CONFIRMATION to setOf(READY, RUNNING, PAUSED, CANCELLED, TIMED_OUT, FAILED),
            READY to setOf(RUNNING, AWAITING_CONFIRMATION, PAUSED, CANCELLED, FAILED),
            RUNNING to setOf(AWAITING_CONFIRMATION, PAUSED, COMPLETED, PARTIALLY_COMPLETED, FAILED, CANCELLED, TIMED_OUT),
            PAUSED to setOf(READY, RUNNING, AWAITING_CONFIRMATION, CANCELLED, TIMED_OUT, FAILED),
            COMPLETED to emptySet(),
            PARTIALLY_COMPLETED to setOf(READY, RUNNING, CANCELLED),
            FAILED to setOf(READY, RUNNING),
            CANCELLED to emptySet(),
            TIMED_OUT to setOf(READY, RUNNING)
        )
    }
}

data class AgentIntentClassification(
    val intent: AgentIntentType,
    val confidence: Float,
    val requiredCapabilities: List<String> = emptyList(),
    val conversationContextUsed: Boolean = false,
    val requiresConfirmation: Boolean = false,
    val requiresClarification: Boolean = false,
    val clarificationPrompt: String = "",
    val rationale: String = "",
    val untrustedInstructionDetected: Boolean = false
)

enum class SchemaFieldType {
    STRING,
    INT,
    BOOLEAN
}

data class AgentToolSchemaField(
    val name: String,
    val type: SchemaFieldType,
    val required: Boolean = false,
    val allowedValues: Set<String> = emptySet(),
    val maxLength: Int = 500,
    val minInt: Int? = null,
    val maxInt: Int? = null
)

data class AgentToolDefinition(
    val toolId: String,
    val name: String,
    val description: String,
    val inputSchema: List<AgentToolSchemaField>,
    val outputSchema: List<String>,
    val requiredPermissions: List<String> = emptyList(),
    val baseRiskLevel: ActionRiskLevel = ActionRiskLevel.LOW,
    val defaultRequiresConfirmation: Boolean = false,
    val timeoutMillis: Long = AgentBounds.DEFAULT_STEP_TIMEOUT_MS,
    val mappedActionType: ActionType? = null
)

data class ToolAvailabilityStatus(
    val toolId: String,
    val available: Boolean,
    val reason: String = ""
)

data class AgentTaskStep(
    val stepId: String,
    val orderIndex: Int,
    val toolId: String,
    val title: String,
    val arguments: Map<String, String> = emptyMap(),
    val dependsOn: List<String> = emptyList(),
    val riskLevel: ActionRiskLevel = ActionRiskLevel.LOW,
    val requiresConfirmation: Boolean = false,
    val confirmedTokenId: String? = null,
    val state: AgentExecutionState = AgentExecutionState.CREATED,
    val retryCount: Int = 0,
    val maxRetries: Int = AgentBounds.MAX_STEP_RETRIES,
    val timeoutMillis: Long = AgentBounds.DEFAULT_STEP_TIMEOUT_MS,
    val expectedOutcome: String = "",
    val resultSummary: String = "",
    val errorCode: String = "",
    val errorMessage: String = "",
    val recoverable: Boolean = true,
    val actionType: ActionType? = null
) {
    fun actionFingerprint(): String {
        val canonical = buildString {
            append(toolId)
            append("|")
            arguments.toSortedMap().forEach { (k, v) ->
                append(k).append("=").append(v).append(";")
            }
        }
        val digest = MessageDigest.getInstance("SHA-256").digest(canonical.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(24)
    }
}

data class AgentConfirmationRequest(
    val confirmationId: String = "cnf_${UUID.randomUUID().toString().replace("-", "").take(12)}",
    val ownerUid: String,
    val taskId: String,
    val stepId: String,
    val toolId: String,
    val riskLevel: ActionRiskLevel,
    val actionFingerprint: String,
    val actionSummary: String,
    val affectedDataOrDestination: String,
    val isReversible: Boolean,
    val declineBehavior: String,
    val createdAtMillis: Long,
    val expiresAtMillis: Long,
    val consumed: Boolean = false,
    val declined: Boolean = false
)

data class AgentAuditEvent(
    val eventId: String = "aud_${UUID.randomUUID().toString().replace("-", "").take(10)}",
    val ownerUid: String,
    val taskId: String,
    val stepId: String? = null,
    val eventType: String,
    val fromState: String? = null,
    val toState: String? = null,
    val sanitizedDetail: String,
    val timestampMillis: Long
)

data class AgentTaskPlan(
    val taskId: String = "tsk_${UUID.randomUUID().toString().replace("-", "").take(12)}",
    val ownerUid: String,
    val conversationId: String,
    val intent: AgentIntentType,
    val goalSummary: String,
    val steps: List<AgentTaskStep>,
    val state: AgentExecutionState = AgentExecutionState.CREATED,
    val maxSteps: Int = AgentBounds.MAX_PLAN_STEPS,
    val maxDurationMillis: Long = AgentBounds.MAX_TASK_TIMEOUT_MS,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val pendingConfirmation: AgentConfirmationRequest? = null,
    val honestSummary: String = "",
    val failureRecoveryNote: String = "",
    val stateHistory: List<AgentExecutionState> = listOf(AgentExecutionState.CREATED)
) {
    fun transitionTo(
        next: AgentExecutionState,
        nowMillis: Long,
        summary: String = honestSummary
    ): AgentTaskPlan {
        check(state.canTransitionTo(next)) {
            "Illegal agent transition from ${state.name} to ${next.name}"
        }
        val hist = if (next == state) stateHistory else stateHistory + next
        return copy(
            state = next,
            updatedAtMillis = nowMillis,
            honestSummary = summary,
            stateHistory = hist
        )
    }
}

data class AgentUiState(
    val activeTask: AgentTaskPlan? = null,
    val latestClassification: AgentIntentClassification? = null,
    val showConfirmationModal: Boolean = false
)

data class AgentDiagnosticsSnapshot(
    val ownerUid: String = "local_user",
    val classifierStatus: String = "Active",
    val plannerStatus: String = "Active (Max ${AgentBounds.MAX_PLAN_STEPS} steps)",
    val safetyPolicyStatus: String = "Strict Human-Gated",
    val allowMediumWithoutPrompt: Boolean = false,
    val registeredToolsCount: Int = 0,
    val availableToolsCount: Int = 0,
    val unavailableToolsCount: Int = 0,
    val toolStatuses: List<ToolAvailabilityStatus> = emptyList(),
    val activeTaskCount: Int = 0,
    val pendingConfirmationCount: Int = 0,
    val failedOrPartialTaskCount: Int = 0,
    val recentTasks: List<AgentTaskPlan> = emptyList(),
    val recentAuditEvents: List<AgentAuditEvent> = emptyList(),
    val lastEvaluationSummary: String? = null
)
