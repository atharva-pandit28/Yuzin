package com.example.domain.agent

import android.content.Context
import com.example.data.model.ActionHistoryItem
import com.example.data.model.ConversationMessage
import com.example.data.repository.YuzinRepository
import com.example.domain.action.ActionExecutor
import com.example.domain.action.ActionRequest
import com.example.domain.action.ActionStatus
import com.example.domain.action.ExecutionResult
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import com.example.domain.memory.ContextualMemoryRetriever
import com.example.domain.memory.MemoryPrivacyFilter
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

fun interface DeviceActionRunner {
    suspend fun execute(
        context: Context,
        request: ActionRequest,
        repository: YuzinRepository,
        nowMillis: Long
    ): ExecutionResult
}

class AgentExecutionEngine(
    private val context: Context,
    private val repository: YuzinRepository,
    val classifier: AgentIntentClassifier = AgentIntentClassifier(),
    val registry: AgentToolRegistry = AgentToolRegistry(),
    val safetyManager: ActionSafetyManager = ActionSafetyManager(),
    val planner: BoundedTaskPlanner = BoundedTaskPlanner(registry, safetyManager),
    private val clockMillisProvider: () -> Long = { System.currentTimeMillis() },
    private val researchCoordinator: com.example.domain.research.ResearchIntelligenceCoordinator? = null,
    private val deviceActionRunner: DeviceActionRunner = DeviceActionRunner { ctx, req, repo, now ->
        ActionExecutor.executeAction(ctx, req, repo, now)
    }
) {
    private val tasksById = ConcurrentHashMap<String, AgentTaskPlan>()
    private val auditEvents = java.util.Collections.synchronizedList(mutableListOf<AgentAuditEvent>())
    private val idempotencyMap = ConcurrentHashMap<String, String>()
    private val cancelledTasks = ConcurrentHashMap<String, AtomicBoolean>()

    private val _uiState = MutableStateFlow(AgentUiState())
    val uiState: StateFlow<AgentUiState> = _uiState.asStateFlow()

    private val _diagnostics = MutableStateFlow(refreshSnapshotLocked("local_user"))
    val diagnostics: StateFlow<AgentDiagnosticsSnapshot> = _diagnostics.asStateFlow()

    private var lastEvalSummary: String? = null

    fun classify(
        userMessage: String,
        hasRecentContext: Boolean = false
    ): AgentIntentClassification {
        val result = classifier.classify(
            userMessage = userMessage,
            nowMillis = clockMillisProvider(),
            hasRecentContext = hasRecentContext
        )
        _uiState.value = _uiState.value.copy(latestClassification = result)
        return result
    }

    suspend fun submitAndExecute(
        ownerUid: String,
        conversationId: String,
        userMessage: String,
        recentMessages: List<ConversationMessage> = emptyList(),
        proposedSteps: List<ProposedStepSpec>? = null,
        idempotencyKey: String? = null
    ): AgentTaskPlan? {
        val cleanOwner = ownerUid.ifBlank { "local_user" }
        val cleanIdem = idempotencyKey?.trim().orEmpty()
        if (cleanIdem.isNotBlank()) {
            val existingId = idempotencyMap["$cleanOwner:$cleanIdem"]
            val existing = existingId?.let { tasksById[it] }
            if (existing != null) {
                syncFlows(cleanOwner, existing)
                return existing
            }
        }

        val classification = classify(userMessage, hasRecentContext = recentMessages.isNotEmpty())
        if (proposedSteps == null && classification.intent in setOf(
                AgentIntentType.GENERAL_CONVERSATION,
                AgentIntentType.INFORMATION_REQUEST,
                AgentIntentType.CLARIFICATION_REQUIRED,
                AgentIntentType.UNSUPPORTED_REQUEST
            )
        ) {
            return null
        }

        val now = clockMillisProvider()
        val planResult = planner.buildPlan(
            ownerUid = cleanOwner,
            conversationId = conversationId,
            userMessage = userMessage,
            classification = classification,
            nowMillis = now,
            proposedSteps = proposedSteps
        )

        val plan = planResult.getOrElse { err ->
            val failed = AgentTaskPlan(
                ownerUid = cleanOwner,
                conversationId = conversationId,
                intent = classification.intent,
                goalSummary = MemoryPrivacyFilter.sanitize(userMessage.take(180)),
                steps = emptyList(),
                state = AgentExecutionState.FAILED,
                createdAtMillis = now,
                updatedAtMillis = now,
                honestSummary = err.message ?: "Could not plan this request.",
                stateHistory = listOf(AgentExecutionState.CREATED, AgentExecutionState.PLANNING, AgentExecutionState.FAILED)
            )
            tasksById[failed.taskId] = failed
            recordAudit(cleanOwner, failed.taskId, null, "PLAN_REJECTED", "PLANNING", "FAILED", failed.honestSummary)
            syncFlows(cleanOwner, failed)
            return failed
        }

        tasksById[plan.taskId] = plan
        if (cleanIdem.isNotBlank()) {
            idempotencyMap["$cleanOwner:$cleanIdem"] = plan.taskId
        }
        cancelledTasks[plan.taskId] = AtomicBoolean(false)
        recordAudit(
            cleanOwner,
            plan.taskId,
            null,
            "TASK_PLANNED",
            "CLASSIFYING",
            "PLANNING",
            "Planned ${plan.steps.size} step(s) for ${classification.intent.name}"
        )

        val executed = executePlanLoop(plan, cleanOwner, recentMessages)
        tasksById[executed.taskId] = executed
        syncFlows(cleanOwner, executed)
        return executed
    }

    suspend fun confirmActiveTask(
        ownerUid: String,
        taskId: String,
        confirmationId: String,
        approved: Boolean,
        approverRole: String = "user",
        proposedByModel: Boolean = false,
        recentMessages: List<ConversationMessage> = emptyList()
    ): Result<AgentTaskPlan> {
        val cleanOwner = ownerUid.ifBlank { "local_user" }
        val plan = tasksById[taskId]
            ?: return Result.failure(IllegalArgumentException("Task '$taskId' not found."))
        if (plan.ownerUid != cleanOwner) {
            return Result.failure(SecurityException("Task belongs to a different account."))
        }
        if (plan.state != AgentExecutionState.AWAITING_CONFIRMATION || plan.pendingConfirmation == null) {
            return Result.failure(IllegalStateException("Task is not awaiting confirmation."))
        }
        val pendingStep = plan.steps.firstOrNull { it.stepId == plan.pendingConfirmation.stepId }
            ?: return Result.failure(IllegalStateException("Pending step missing from task."))

        val consume = safetyManager.consumeConfirmation(
            ownerUid = cleanOwner,
            taskId = taskId,
            step = pendingStep,
            confirmationId = confirmationId,
            approved = approved,
            approverRole = approverRole,
            proposedByModel = proposedByModel,
            nowMillis = clockMillisProvider()
        )
        val conf = consume.getOrElse { return Result.failure(it) }
        val now = clockMillisProvider()

        if (!approved) {
            val updatedSteps = plan.steps.map { s ->
                if (!s.state.isTerminal) {
                    s.copy(state = AgentExecutionState.CANCELLED, errorMessage = "Declined by user.")
                } else s
            }
            val cancelled = plan.transitionTo(
                AgentExecutionState.CANCELLED,
                now,
                "Action declined by user; no changes applied."
            ).copy(steps = updatedSteps, pendingConfirmation = null)
            tasksById[taskId] = cancelled
            recordAudit(cleanOwner, taskId, pendingStep.stepId, "CONFIRMATION_DECLINED", "AWAITING_CONFIRMATION", "CANCELLED", pendingStep.title)
            syncFlows(cleanOwner, cancelled)
            return Result.success(cancelled)
        }

        val readySteps = plan.steps.map { s ->
            if (s.stepId == pendingStep.stepId) {
                s.copy(state = AgentExecutionState.READY, confirmedTokenId = conf.confirmationId)
            } else s
        }
        val resumed = plan.copy(steps = readySteps, pendingConfirmation = null)
        recordAudit(cleanOwner, taskId, pendingStep.stepId, "CONFIRMATION_GRANTED", "AWAITING_CONFIRMATION", "READY", pendingStep.title)

        val executed = executePlanLoop(resumed, cleanOwner, recentMessages)
        tasksById[taskId] = executed
        syncFlows(cleanOwner, executed)
        return Result.success(executed)
    }

    fun cancelTask(ownerUid: String, taskId: String): Result<AgentTaskPlan> {
        val cleanOwner = ownerUid.ifBlank { "local_user" }
        val plan = tasksById[taskId]
            ?: return Result.failure(IllegalArgumentException("Task '$taskId' not found."))
        if (plan.ownerUid != cleanOwner) {
            return Result.failure(SecurityException("Cannot cancel another account's task."))
        }
        cancelledTasks.computeIfAbsent(taskId) { AtomicBoolean(true) }.set(true)
        if (plan.state == AgentExecutionState.COMPLETED || plan.state == AgentExecutionState.CANCELLED) {
            return Result.success(plan)
        }
        val now = clockMillisProvider()
        val updatedSteps = plan.steps.map { s ->
            if (s.state.isTerminal) s else s.copy(state = AgentExecutionState.CANCELLED, errorMessage = "Cancelled by user.")
        }
        val cancelled = plan.transitionTo(AgentExecutionState.CANCELLED, now, "Task cancelled by user.")
            .copy(steps = updatedSteps, pendingConfirmation = null)
        tasksById[taskId] = cancelled
        recordAudit(cleanOwner, taskId, null, "TASK_CANCELLED", plan.state.name, "CANCELLED", "Cancelled by user")
        syncFlows(cleanOwner, cancelled)
        return Result.success(cancelled)
    }

    suspend fun retryFailedSteps(
        ownerUid: String,
        taskId: String,
        recentMessages: List<ConversationMessage> = emptyList()
    ): Result<AgentTaskPlan> {
        val cleanOwner = ownerUid.ifBlank { "local_user" }
        val plan = tasksById[taskId]
            ?: return Result.failure(IllegalArgumentException("Task '$taskId' not found."))
        if (plan.ownerUid != cleanOwner) {
            return Result.failure(SecurityException("Cannot retry another account's task."))
        }
        if (plan.state !in setOf(
                AgentExecutionState.FAILED,
                AgentExecutionState.PARTIALLY_COMPLETED,
                AgentExecutionState.TIMED_OUT
            )
        ) {
            return Result.failure(IllegalStateException("Task in ${plan.state.name} cannot be retried."))
        }

        var hasRetryable = false
        val updatedSteps = plan.steps.map { s ->
            if (s.state in setOf(AgentExecutionState.FAILED, AgentExecutionState.TIMED_OUT) && s.recoverable) {
                hasRetryable = true
                s.copy(
                    state = AgentExecutionState.READY,
                    errorCode = "",
                    errorMessage = "",
                    confirmedTokenId = if (s.requiresConfirmation) null else s.confirmedTokenId
                )
            } else s
        }
        if (!hasRetryable) {
            return Result.failure(IllegalStateException("No recoverable failed steps available to retry."))
        }
        val requeued = plan.copy(steps = updatedSteps)
        val executed = executePlanLoop(requeued, cleanOwner, recentMessages)
        tasksById[taskId] = executed
        syncFlows(cleanOwner, executed)
        return Result.success(executed)
    }

    fun dismissActiveTaskCard() {
        _uiState.value = _uiState.value.copy(activeTask = null, showConfirmationModal = false)
    }

    fun openConfirmationModal() {
        if (_uiState.value.activeTask?.pendingConfirmation != null) {
            _uiState.value = _uiState.value.copy(showConfirmationModal = true)
        }
    }

    fun closeConfirmationModal() {
        _uiState.value = _uiState.value.copy(showConfirmationModal = false)
    }

    fun setMediumAutoApprove(ownerUid: String, enabled: Boolean) {
        val cleanOwner = ownerUid.ifBlank { "local_user" }
        safetyManager.setOwnerMediumAutoApprove(cleanOwner, enabled)
        _diagnostics.value = refreshSnapshotLocked(cleanOwner)
    }

    fun recordEvaluationSummary(ownerUid: String, summary: String) {
        lastEvalSummary = summary
        _diagnostics.value = refreshSnapshotLocked(ownerUid.ifBlank { "local_user" })
    }

    fun clearOwnerState(ownerUid: String) {
        val cleanOwner = ownerUid.ifBlank { "local_user" }
        val toRemove = tasksById.values.filter { it.ownerUid == cleanOwner }.map { it.taskId }
        toRemove.forEach { tid ->
            tasksById.remove(tid)
            cancelledTasks.remove(tid)
        }
        synchronized(auditEvents) {
            auditEvents.removeAll { it.ownerUid == cleanOwner }
        }
        idempotencyMap.keys.filter { it.startsWith("$cleanOwner:") }.forEach { idempotencyMap.remove(it) }
        safetyManager.clearOwnerState(cleanOwner)
        if (_uiState.value.activeTask?.ownerUid == cleanOwner) {
            _uiState.value = AgentUiState()
        }
        _diagnostics.value = refreshSnapshotLocked(cleanOwner)
    }

    private suspend fun executePlanLoop(
        initialPlan: AgentTaskPlan,
        currentOwnerUid: String,
        recentMessages: List<ConversationMessage>
    ): AgentTaskPlan {
        var current = initialPlan
        val startedAt = clockMillisProvider()
        val cancelFlag = cancelledTasks.computeIfAbsent(current.taskId) { AtomicBoolean(false) }

        if (current.state in setOf(
                AgentExecutionState.PLANNING,
                AgentExecutionState.AWAITING_CONFIRMATION,
                AgentExecutionState.PAUSED
            )
        ) {
            val initialReady = findReadySteps(current.steps)
            val unconfirmed = initialReady.firstOrNull { it.requiresConfirmation && it.confirmedTokenId == null }
            if (unconfirmed != null) {
                val conf = safetyManager.createConfirmationRequest(
                    ownerUid = currentOwnerUid,
                    taskId = current.taskId,
                    step = unconfirmed,
                    nowMillis = clockMillisProvider()
                )
                val nextSteps = replaceStep(current.steps, unconfirmed.copy(state = AgentExecutionState.AWAITING_CONFIRMATION))
                val waiting = current.transitionTo(
                    AgentExecutionState.AWAITING_CONFIRMATION,
                    clockMillisProvider(),
                    "Waiting for your confirmation before running: ${unconfirmed.title}."
                ).copy(steps = nextSteps, pendingConfirmation = conf)
                recordAudit(currentOwnerUid, current.taskId, unconfirmed.stepId, "CONFIRMATION_REQUESTED", current.state.name, "AWAITING_CONFIRMATION", unconfirmed.title)
                return waiting
            }
            current = current.transitionTo(AgentExecutionState.READY, clockMillisProvider(), "Ready to run.")
        }

        if (current.state == AgentExecutionState.READY ||
            current.state in setOf(AgentExecutionState.FAILED, AgentExecutionState.PARTIALLY_COMPLETED, AgentExecutionState.TIMED_OUT)
        ) {
            current = current.transitionTo(AgentExecutionState.RUNNING, clockMillisProvider(), "Executing steps…")
        }

        while (current.state == AgentExecutionState.RUNNING) {
            if (cancelFlag.get()) {
                val cancelledSteps = current.steps.map { s ->
                    if (s.state.isTerminal) s else s.copy(state = AgentExecutionState.CANCELLED, errorMessage = "Cancelled by user.")
                }
                return current.transitionTo(AgentExecutionState.CANCELLED, clockMillisProvider(), "Task cancelled by user.")
                    .copy(steps = cancelledSteps, pendingConfirmation = null)
            }

            if (clockMillisProvider() - startedAt > current.maxDurationMillis) {
                val timedSteps = current.steps.map { s ->
                    if (s.state.isTerminal) s else s.copy(state = AgentExecutionState.TIMED_OUT, errorCode = "TASK_TIMEOUT", errorMessage = "Task timeout exceeded.", recoverable = true)
                }
                return current.transitionTo(AgentExecutionState.TIMED_OUT, clockMillisProvider(), "Stopped because task timeout elapsed.")
                    .copy(steps = timedSteps, pendingConfirmation = null)
            }

            val ready = findReadySteps(current.steps)
            if (ready.isEmpty()) {
                return finalizePlan(current, currentOwnerUid)
            }

            val needConfirm = ready.firstOrNull { it.requiresConfirmation && it.confirmedTokenId == null }
            if (needConfirm != null) {
                val conf = safetyManager.createConfirmationRequest(
                    ownerUid = currentOwnerUid,
                    taskId = current.taskId,
                    step = needConfirm,
                    nowMillis = clockMillisProvider()
                )
                val nextSteps = replaceStep(current.steps, needConfirm.copy(state = AgentExecutionState.AWAITING_CONFIRMATION))
                recordAudit(currentOwnerUid, current.taskId, needConfirm.stepId, "CONFIRMATION_REQUESTED", "RUNNING", "AWAITING_CONFIRMATION", needConfirm.title)
                return current.transitionTo(
                    AgentExecutionState.AWAITING_CONFIRMATION,
                    clockMillisProvider(),
                    "Waiting for your confirmation before running: ${needConfirm.title}."
                ).copy(steps = nextSteps, pendingConfirmation = conf)
            }

            val lowParallel = ready.filter { it.riskLevel == ActionRiskLevel.LOW }
            if (lowParallel.size > 1) {
                var runningSteps = current.steps
                lowParallel.forEach { st -> runningSteps = replaceStep(runningSteps, st.copy(state = AgentExecutionState.RUNNING)) }
                current = current.copy(steps = runningSteps)

                val results = coroutineScope {
                    lowParallel.map { st ->
                        async { runStepWithBounds(current, st, currentOwnerUid, recentMessages) }
                    }.awaitAll()
                }
                var updatedSteps = current.steps
                results.forEach { resStep ->
                    updatedSteps = replaceStep(updatedSteps, resStep)
                    recordAudit(currentOwnerUid, current.taskId, resStep.stepId, "STEP_${resStep.state.name}", "RUNNING", resStep.state.name, resStep.resultSummary.ifBlank { resStep.errorMessage })
                }
                current = current.copy(steps = updatedSteps)
            } else {
                val st = ready.first()
                current = current.copy(steps = replaceStep(current.steps, st.copy(state = AgentExecutionState.RUNNING)))
                val resStep = runStepWithBounds(current, st, currentOwnerUid, recentMessages)
                current = current.copy(steps = replaceStep(current.steps, resStep))
                recordAudit(currentOwnerUid, current.taskId, resStep.stepId, "STEP_${resStep.state.name}", "RUNNING", resStep.state.name, resStep.resultSummary.ifBlank { resStep.errorMessage })
                if (resStep.state == AgentExecutionState.TIMED_OUT) {
                    val remainingTimed = current.steps.map { s ->
                        if (s.state.isTerminal || s.stepId == resStep.stepId) s
                        else s.copy(state = AgentExecutionState.TIMED_OUT, errorCode = "TASK_TIMEOUT", errorMessage = "Stopped after step timeout.", recoverable = true)
                    }
                    return current.transitionTo(AgentExecutionState.TIMED_OUT, clockMillisProvider(), resStep.errorMessage)
                        .copy(steps = remainingTimed, pendingConfirmation = null)
                }
            }
        }
        return current
    }

    private suspend fun runStepWithBounds(
        plan: AgentTaskPlan,
        step: AgentTaskStep,
        currentOwnerUid: String,
        recentMessages: List<ConversationMessage>
    ): AgentTaskStep {
        val reval = safetyManager.revalidateBeforeExecution(currentOwnerUid, plan, step)
        if (reval.isFailure) {
            return step.copy(
                state = AgentExecutionState.FAILED,
                errorCode = "AUTHORIZATION_REJECTED",
                errorMessage = reval.exceptionOrNull()?.message ?: "Confirmation check failed.",
                recoverable = false
            )
        }

        val tool = registry.getTool(step.toolId)
            ?: return step.copy(
                state = AgentExecutionState.FAILED,
                errorCode = "UNKNOWN_TOOL",
                errorMessage = "Tool '${step.toolId}' is not registered.",
                recoverable = false
            )

        val avail = registry.checkAvailability(context, tool)
        if (!avail.available) {
            return step.copy(
                state = AgentExecutionState.FAILED,
                errorCode = "TOOL_UNAVAILABLE",
                errorMessage = avail.reason,
                recoverable = false
            )
        }

        var attempt = step.retryCount
        var lastError = ""
        while (attempt <= step.maxRetries) {
            val outcome = withTimeoutOrNull(step.timeoutMillis) {
                executeToolOnce(tool, step, currentOwnerUid, recentMessages)
            }
            if (outcome == null) {
                return step.copy(
                    state = AgentExecutionState.TIMED_OUT,
                    retryCount = attempt,
                    errorCode = "STEP_TIMEOUT",
                    errorMessage = "'${step.title}' timed out after ${step.timeoutMillis}ms.",
                    recoverable = true
                )
            }
            if (outcome.isSuccess) {
                return step.copy(
                    state = AgentExecutionState.COMPLETED,
                    retryCount = attempt,
                    resultSummary = outcome.message,
                    errorCode = "",
                    errorMessage = ""
                )
            }
            lastError = outcome.message
            if (step.riskLevel != ActionRiskLevel.LOW || attempt >= step.maxRetries) {
                return step.copy(
                    state = AgentExecutionState.FAILED,
                    retryCount = attempt,
                    errorCode = "TOOL_EXECUTION_FAILED",
                    errorMessage = lastError,
                    recoverable = true
                )
            }
            attempt++
        }
        return step.copy(
            state = AgentExecutionState.FAILED,
            retryCount = attempt,
            errorCode = "RETRY_EXHAUSTED",
            errorMessage = lastError,
            recoverable = false
        )
    }

    private suspend fun executeToolOnce(
        tool: AgentToolDefinition,
        step: AgentTaskStep,
        ownerUid: String,
        recentMessages: List<ConversationMessage>
    ): ToolExecOutcome {
        return try {
            when (tool.toolId) {
                "knowledge.search" -> {
                    val query = step.arguments["query"].orEmpty()
                    val limit = step.arguments["topK"]?.toIntOrNull() ?: 5
                    val hits = SemanticKnowledgeRetriever.searchLibraryChunks(
                        query = query,
                        ownerId = ownerUid,
                        limit = limit
                    )
                    if (hits.isEmpty()) {
                        ToolExecOutcome(true, "No matching documents found in your Knowledge Library for \"$query\".")
                    } else {
                        val citeList = hits.take(3).joinToString("; ") { "${it.chunk.documentTitle} (${it.chunk.sectionTitle})" }
                        ToolExecOutcome(true, "Found ${hits.size} grounded passage(s): $citeList.")
                    }
                }
                "memory.search" -> {
                    val query = step.arguments["query"].orEmpty()
                    val maxRes = step.arguments["maxResults"]?.toIntOrNull() ?: 5
                    val allMem = repository.getAllMemoriesSync()
                    val hits = ContextualMemoryRetriever.retrieveRelevant(
                        userPrompt = query,
                        allMemories = allMem,
                        maxResults = maxRes,
                        recentMessages = recentMessages,
                        nowMillis = clockMillisProvider()
                    )
                    if (hits.isEmpty()) {
                        ToolExecOutcome(true, "No relevant saved memories matched \"$query\".")
                    } else {
                        val preview = hits.take(3).joinToString("; ") { it.content.take(70) }
                        ToolExecOutcome(true, "Found ${hits.size} approved memory item(s): $preview.")
                    }
                }
                "conversation.summarize" -> {
                    if (recentMessages.isEmpty()) {
                        ToolExecOutcome(true, "No conversation turns in this session yet.")
                    } else {
                        val summary = recentMessages.takeLast(5).joinToString(" | ") { msg ->
                            "${if (msg.sender.equals("user", ignoreCase = true)) "User" else "Yuzin"}: ${msg.text.take(70)}"
                        }
                        ToolExecOutcome(true, "Session summary (${recentMessages.size} turns): $summary")
                    }
                }
                "research.investigate" -> {
                    val query = step.arguments["query"].orEmpty()
                    val force = step.arguments["forceResearch"]?.toBooleanStrictOrNull() ?: true
                    val coord = researchCoordinator ?: com.example.domain.research.ResearchIntelligenceCoordinator(
                        adapters = com.example.domain.research.ResearchIntelligenceCoordinator.buildDefaultAdapters()
                    )
                    val res = coord.investigate(
                        ownerUid = ownerUid,
                        query = query,
                        mode = if (force) com.example.domain.research.ResearchMode.ALWAYS else com.example.domain.research.ResearchMode.AUTO,
                        recentMessages = recentMessages
                    )
                    ToolExecOutcome(
                        true,
                        "Research [${res.overallStatus.displayLabel}] (${res.evidenceItems.size} source(s)): ${res.answerMarkdown.take(180)}"
                    )
                }
                else -> {
                    val actionType = tool.mappedActionType
                        ?: return ToolExecOutcome(false, "No Android handler mapped for '${tool.toolId}'.")
                    val req = ActionRequest(
                        actionType = actionType,
                        parameters = step.arguments,
                        summary = step.title,
                        requiresConfirmation = false
                    )
                    val res = deviceActionRunner.execute(context, req, repository, clockMillisProvider())
                    repository.recordAction(
                        ActionHistoryItem(
                            id = req.id,
                            actionType = req.actionType.name,
                            summary = MemoryPrivacyFilter.sanitize(req.summary),
                            parametersJson = MemoryPrivacyFilter.sanitize(step.arguments.toString()),
                            status = if (res.isSuccess) ActionStatus.COMPLETED.name else ActionStatus.FAILED.name,
                            resultMessage = MemoryPrivacyFilter.sanitize(res.message),
                            requiresConfirmation = step.requiresConfirmation,
                            ownerId = ownerUid
                        )
                    )
                    ToolExecOutcome(res.isSuccess, res.message)
                }
            }
        } catch (e: Exception) {
            ToolExecOutcome(false, e.localizedMessage ?: "Tool execution failed")
        }
    }

    private fun finalizePlan(plan: AgentTaskPlan, ownerUid: String): AgentTaskPlan {
        val completed = plan.steps.count { it.state == AgentExecutionState.COMPLETED }
        val failed = plan.steps.count { it.state == AgentExecutionState.FAILED }
        val updatedSteps = if (failed > 0) {
            plan.steps.map { s ->
                if (!s.state.isTerminal) {
                    s.copy(
                        state = AgentExecutionState.CANCELLED,
                        errorCode = "DEPENDENCY_FAILED",
                        errorMessage = "Skipped because an earlier step failed."
                    )
                } else s
            }
        } else {
            plan.steps
        }

        val finalState = when {
            completed == plan.steps.size -> AgentExecutionState.COMPLETED
            completed > 0 -> AgentExecutionState.PARTIALLY_COMPLETED
            else -> AgentExecutionState.FAILED
        }
        val summary = when (finalState) {
            AgentExecutionState.COMPLETED ->
                updatedSteps.joinToString("\n") { "• ${it.title}: ${it.resultSummary}" }
            AgentExecutionState.PARTIALLY_COMPLETED ->
                "Completed $completed/${plan.steps.size} steps ($failed failed):\n" +
                    updatedSteps.joinToString("\n") {
                        "• ${it.title} [${it.state.displayLabel}]: ${it.resultSummary.ifBlank { it.errorMessage }}"
                    }
            else -> updatedSteps.firstOrNull { it.errorMessage.isNotBlank() }?.errorMessage ?: "Task could not complete."
        }
        val finalized = plan.transitionTo(finalState, clockMillisProvider(), summary)
            .copy(
                steps = updatedSteps,
                pendingConfirmation = null,
                failureRecoveryNote = if (finalState == AgentExecutionState.PARTIALLY_COMPLETED || finalState == AgentExecutionState.FAILED) {
                    "You can retry recoverable steps without repeating already-completed work."
                } else ""
            )
        recordAudit(ownerUid, plan.taskId, null, "TASK_${finalState.name}", "RUNNING", finalState.name, summary.take(140))
        return finalized
    }

    private fun findReadySteps(steps: List<AgentTaskStep>): List<AgentTaskStep> {
        val byId = steps.associateBy { it.stepId }
        return steps.filter { s ->
            (s.state == AgentExecutionState.CREATED ||
                s.state == AgentExecutionState.READY ||
                s.state == AgentExecutionState.AWAITING_CONFIRMATION) &&
                s.dependsOn.all { dep -> byId[dep]?.state == AgentExecutionState.COMPLETED }
        }
    }

    private fun replaceStep(steps: List<AgentTaskStep>, updated: AgentTaskStep): List<AgentTaskStep> {
        return steps.map { if (it.stepId == updated.stepId) updated else it }
    }

    private fun recordAudit(
        ownerUid: String,
        taskId: String,
        stepId: String?,
        eventType: String,
        fromState: String?,
        toState: String?,
        detail: String
    ) {
        auditEvents.add(
            AgentAuditEvent(
                ownerUid = ownerUid,
                taskId = taskId,
                stepId = stepId,
                eventType = eventType,
                fromState = fromState,
                toState = toState,
                sanitizedDetail = MemoryPrivacyFilter.sanitize(detail.take(180)),
                timestampMillis = clockMillisProvider()
            )
        )
    }

    private fun syncFlows(ownerUid: String, latestTask: AgentTaskPlan) {
        val showModal = latestTask.state == AgentExecutionState.AWAITING_CONFIRMATION &&
            latestTask.pendingConfirmation != null
        _uiState.value = _uiState.value.copy(
            activeTask = latestTask,
            showConfirmationModal = showModal
        )
        _diagnostics.value = refreshSnapshotLocked(ownerUid)
    }

    fun refreshDiagnostics(ownerUid: String) {
        _diagnostics.value = refreshSnapshotLocked(ownerUid.ifBlank { "local_user" })
    }

    private fun refreshSnapshotLocked(ownerUid: String): AgentDiagnosticsSnapshot {
        val tools = registry.listTools()
        val statuses = tools.map { registry.checkAvailability(context, it) }
        val ownedTasks = tasksById.values.filter { it.ownerUid == ownerUid }.sortedByDescending { it.updatedAtMillis }
        val ownedEvents = synchronized(auditEvents) {
            auditEvents.filter { it.ownerUid == ownerUid }.takeLast(12)
        }
        return AgentDiagnosticsSnapshot(
            ownerUid = ownerUid,
            allowMediumWithoutPrompt = safetyManager.isMediumAutoApproveEnabled(ownerUid),
            registeredToolsCount = tools.size,
            availableToolsCount = statuses.count { it.available },
            unavailableToolsCount = statuses.count { !it.available },
            toolStatuses = statuses,
            activeTaskCount = ownedTasks.count { !it.state.isTerminal },
            pendingConfirmationCount = ownedTasks.count { it.state == AgentExecutionState.AWAITING_CONFIRMATION },
            failedOrPartialTaskCount = ownedTasks.count {
                it.state in setOf(
                    AgentExecutionState.FAILED,
                    AgentExecutionState.PARTIALLY_COMPLETED,
                    AgentExecutionState.TIMED_OUT
                )
            },
            recentTasks = ownedTasks.take(8),
            recentAuditEvents = ownedEvents,
            lastEvaluationSummary = lastEvalSummary
        )
    }

    private data class ToolExecOutcome(val isSuccess: Boolean, val message: String)
}
