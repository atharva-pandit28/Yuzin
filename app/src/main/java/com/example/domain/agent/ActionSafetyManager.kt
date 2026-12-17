package com.example.domain.agent

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class ActionSafetyManager(
    private val confirmationTtlMillis: Long = AgentBounds.DEFAULT_CONFIRMATION_TTL_MS
) {
    private val confirmations = ConcurrentHashMap<String, AgentConfirmationRequest>()
    private val mediumAutoApproveOwners = ConcurrentHashMap.newKeySet<String>()

    fun setOwnerMediumAutoApprove(ownerUid: String, enabled: Boolean) {
        val owner = ownerUid.ifBlank { "local_user" }
        if (enabled) {
            mediumAutoApproveOwners.add(owner)
        } else {
            mediumAutoApproveOwners.remove(owner)
        }
    }

    fun isMediumAutoApproveEnabled(ownerUid: String): Boolean {
        return mediumAutoApproveOwners.contains(ownerUid.ifBlank { "local_user" })
    }

    fun resolveEffectiveRisk(tool: AgentToolDefinition, arguments: Map<String, String>): ActionRiskLevel {
        val op = arguments["operation"]?.uppercase(Locale.ROOT).orEmpty()
        return when (tool.toolId) {
            "note.manage", "task.manage", "reminder.manage" -> when (op) {
                "DELETE", "CANCEL" -> ActionRiskLevel.HIGH
                "LIST", "SEARCH", "CHECK" -> ActionRiskLevel.LOW
                else -> ActionRiskLevel.MEDIUM
            }
            "timer.manage" -> if (op == "CHECK") ActionRiskLevel.LOW else ActionRiskLevel.MEDIUM
            else -> tool.baseRiskLevel
        }
    }

    fun requiresConfirmation(ownerUid: String, riskLevel: ActionRiskLevel): Boolean {
        return when (riskLevel) {
            ActionRiskLevel.HIGH -> true
            ActionRiskLevel.MEDIUM -> !isMediumAutoApproveEnabled(ownerUid)
            ActionRiskLevel.LOW -> false
        }
    }

    fun createConfirmationRequest(
        ownerUid: String,
        taskId: String,
        step: AgentTaskStep,
        nowMillis: Long
    ): AgentConfirmationRequest {
        val target = step.arguments["title"]
            ?: step.arguments["query"]
            ?: step.arguments["appName"]
            ?: step.arguments["url"]
            ?: step.arguments["text"]?.take(60)
            ?: step.arguments["label"]
            ?: step.toolId

        val destination = when (step.toolId) {
            "system.share_text" -> "External Android Share Sheet (leaves Yuzin)"
            "web.open_url", "web.search" -> "External Android Browser"
            "app.open" -> "Launch app '${step.arguments["appName"].orEmpty()}'"
            else -> "Local Yuzin storage/scheduler (${target.take(64)})"
        }

        val reversible = step.riskLevel != ActionRiskLevel.HIGH
        val declineBehavior = "If declined, this step and any dependent steps will be cancelled with no changes made."

        val req = AgentConfirmationRequest(
            ownerUid = ownerUid,
            taskId = taskId,
            stepId = step.stepId,
            toolId = step.toolId,
            riskLevel = step.riskLevel,
            actionFingerprint = step.actionFingerprint(),
            actionSummary = step.title,
            affectedDataOrDestination = destination,
            isReversible = reversible,
            declineBehavior = declineBehavior,
            createdAtMillis = nowMillis,
            expiresAtMillis = nowMillis + confirmationTtlMillis
        )
        confirmations[req.confirmationId] = req
        return req
    }

    fun consumeConfirmation(
        ownerUid: String,
        taskId: String,
        step: AgentTaskStep,
        confirmationId: String,
        approved: Boolean,
        approverRole: String = "user",
        proposedByModel: Boolean = false,
        nowMillis: Long
    ): Result<AgentConfirmationRequest> {
        if (proposedByModel || !approverRole.equals("user", ignoreCase = true)) {
            return Result.failure(
                SecurityException("Action confirmation cannot be self-approved by the AI model.")
            )
        }
        if (confirmationId.isBlank()) {
            return Result.failure(
                SecurityException("Explicit confirmation token is required; silence is never treated as consent.")
            )
        }
        val stored = confirmations[confirmationId]
            ?: return Result.failure(SecurityException("Confirmation request not found or cleared."))

        if (stored.ownerUid != ownerUid) {
            return Result.failure(SecurityException("Confirmation request belongs to a different account."))
        }
        if (stored.taskId != taskId || stored.stepId != step.stepId) {
            return Result.failure(SecurityException("Confirmation token cannot be reused across tasks or steps."))
        }
        if (stored.actionFingerprint != step.actionFingerprint()) {
            return Result.failure(SecurityException("Action parameters changed since confirmation was issued."))
        }
        if (stored.consumed || stored.declined) {
            return Result.failure(SecurityException("Confirmation token has already been used."))
        }
        if (nowMillis > stored.expiresAtMillis) {
            return Result.failure(SecurityException("Confirmation request expired; request a fresh confirmation."))
        }

        val updated = stored.copy(consumed = approved, declined = !approved)
        confirmations[confirmationId] = updated
        return Result.success(updated)
    }

    fun revalidateBeforeExecution(
        currentOwnerUid: String,
        plan: AgentTaskPlan,
        step: AgentTaskStep
    ): Result<Unit> {
        if (currentOwnerUid.isBlank() || currentOwnerUid != plan.ownerUid) {
            return Result.failure(SecurityException("Task ownership mismatch at execution time."))
        }
        if (!step.requiresConfirmation) {
            return Result.success(Unit)
        }
        val cid = step.confirmedTokenId
            ?: return Result.failure(SecurityException("Step '${step.stepId}' has no valid user confirmation."))
        val conf = confirmations[cid]
        if (conf == null ||
            conf.ownerUid != currentOwnerUid ||
            conf.taskId != plan.taskId ||
            conf.stepId != step.stepId ||
            conf.actionFingerprint != step.actionFingerprint() ||
            !conf.consumed ||
            conf.declined
        ) {
            return Result.failure(SecurityException("Pre-execution confirmation revalidation failed for '${step.stepId}'."))
        }
        return Result.success(Unit)
    }

    fun clearOwnerState(ownerUid: String): Int {
        mediumAutoApproveOwners.remove(ownerUid)
        val keys = confirmations.values.filter { it.ownerUid == ownerUid }.map { it.confirmationId }
        keys.forEach { confirmations.remove(it) }
        return keys.size
    }
}
