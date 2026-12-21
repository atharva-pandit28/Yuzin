package com.example.domain.knowledge.intel

import com.example.domain.assistant.AssistantExecutionResult
import com.example.domain.assistant.PersonalAssistantCoordinator
import com.example.domain.assistant.TaskPriority
import com.example.domain.assistant.TaskProvenance
import com.example.domain.knowledge.studio.KnowledgeApprovalStatus
import com.example.domain.knowledge.studio.KnowledgeDocumentRecord
import com.example.domain.research.ClaimVerificationStatus
import com.example.domain.research.ResearchTaskSession

/**
 * Phase 43 <-> Phase 42 Personal Assistant Bridge.
 *
 * Converts verified Knowledge Library insights, research sessions, and graph knowledge gaps
 * into confirmation-required [KnowledgeActionSuggestion] items — NEVER auto-creating tasks
 * or silently marking anything completed.
 */
object KnowledgeAssistantBridge {

    fun generateSuggestions(
        ownerId: String,
        documents: List<KnowledgeDocumentRecord>,
        researchSessions: List<ResearchTaskSession>,
        graphSnapshot: KnowledgeGraphSnapshot
    ): List<KnowledgeActionSuggestion> {
        val safeOwner = ownerId.ifBlank { "local_user" }
        val suggestions = mutableListOf<KnowledgeActionSuggestion>()

        // 1. Unverified / conflicting research claims -> unanswered questions
        researchSessions
            .filter { it.ownerUid == safeOwner }
            .take(5)
            .forEach { session ->
                session.claims
                    .filter {
                        it.status == ClaimVerificationStatus.CONFLICTING ||
                            it.status == ClaimVerificationStatus.UNVERIFIED ||
                            it.status == ClaimVerificationStatus.INSUFFICIENT_EVIDENCE
                    }
                    .take(2)
                    .forEach { claim ->
                        suggestions.add(
                            KnowledgeActionSuggestion(
                                id = "rq_${session.taskId}_${claim.claimId}",
                                kind = KnowledgeActionSuggestionKind.UNANSWERED_QUESTION,
                                title = "Investigate: ${claim.claimText.take(64)}",
                                summary = "Claim status is ${claim.status.displayLabel}. Review primary sources before treating this as settled.",
                                priority = if (claim.status == ClaimVerificationStatus.CONFLICTING) TaskPriority.HIGH else TaskPriority.MEDIUM,
                                sourceTitle = session.query.take(80),
                                sourceUrl = session.evidenceItems.firstOrNull { it.source.url.isNotBlank() }?.source?.url,
                                requiresConfirmation = true,
                                isCompleted = false
                            )
                        )
                    }

                // Follow-up review suggestion for completed research
                if (session.evidenceItems.isNotEmpty()) {
                    suggestions.add(
                        KnowledgeActionSuggestion(
                            id = "rf_${session.taskId}",
                            kind = KnowledgeActionSuggestionKind.CREATE_TASK,
                            title = "Review research: ${session.query.take(60)}",
                            summary = "Synthesize findings from ${session.evidenceItems.size} retrieved source(s) into actionable next steps.",
                            priority = TaskPriority.MEDIUM,
                            sourceTitle = "Research: ${session.query.take(60)}",
                            sourceUrl = session.evidenceItems.firstOrNull { it.source.url.isNotBlank() }?.source?.url,
                            requiresConfirmation = true,
                            isCompleted = false
                        )
                    )
                }
            }

        // 2. Single-source knowledge gaps -> study plan steps
        graphSnapshot.knowledgeGapTopics.take(3).forEachIndexed { idx, topic ->
            suggestions.add(
                KnowledgeActionSuggestion(
                    id = "gap_${idx}_${topic.lowercase().replace(Regex("[^a-z0-9]+"), "_")}",
                    kind = KnowledgeActionSuggestionKind.STUDY_PLAN_STEP,
                    title = "Add corroborating source for $topic",
                    summary = "Only a single approved document currently covers '$topic'. Adding a second source strengthens reliability.",
                    priority = TaskPriority.LOW,
                    sourceTitle = "Knowledge Library ($topic)",
                    sourceUrl = null,
                    requiresConfirmation = true,
                    isCompleted = false
                )
            )
        }

        // 3. Pending approval docs -> reminder suggestion
        documents
            .filter { it.ownerId == safeOwner && it.approvalStatus == KnowledgeApprovalStatus.PENDING_APPROVAL }
            .take(2)
            .forEach { doc ->
                suggestions.add(
                    KnowledgeActionSuggestion(
                        id = "approve_${doc.docId}",
                        kind = KnowledgeActionSuggestionKind.FOLLOW_UP_REMINDER,
                        title = "Review & approve '${doc.title.take(52)}'",
                        summary = "Document is ingested (${doc.chunkCount} chunks) and waiting for human approval before indexing.",
                        priority = TaskPriority.LOW,
                        sourceTitle = doc.title,
                        sourceUrl = null,
                        requiresConfirmation = true,
                        isCompleted = false
                    )
                )
            }

        return suggestions.take(10)
    }

    /**
     * Commits a user-confirmed [KnowledgeActionSuggestion] to Phase 42 [PersonalAssistantCoordinator]
     * preserving explicit provenance ([TaskProvenance.RESEARCH] or [TaskProvenance.KNOWLEDGE]).
     */
    suspend fun acceptSuggestionAsTask(
        suggestion: KnowledgeActionSuggestion,
        userConfirmed: Boolean,
        assistantCoordinator: PersonalAssistantCoordinator,
        ownerId: String,
        dueTimeEpochMillis: Long? = null
    ): AssistantExecutionResult {
        if (!userConfirmed) {
            return AssistantExecutionResult(
                isSuccess = false,
                message = "User confirmation is required before creating a task from a knowledge suggestion.",
                lifecycle = com.example.domain.assistant.AssistantActionLifecycle.CANCELLED
            )
        }
        val provenance = if (suggestion.id.startsWith("r")) {
            TaskProvenance.RESEARCH
        } else {
            TaskProvenance.KNOWLEDGE
        }
        return assistantCoordinator.createTaskFromVerifiedSource(
            title = suggestion.title,
            summary = suggestion.summary,
            provenance = provenance,
            sourceTitle = suggestion.sourceTitle,
            sourceUrl = suggestion.sourceUrl,
            dueTimeEpochMillis = dueTimeEpochMillis,
            priority = suggestion.priority,
            ownerId = ownerId
        )
    }
}
