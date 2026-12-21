package com.example.domain.personalization

import com.example.data.model.MemoryItem
import com.example.domain.assistant.TaskPriority
import com.example.domain.specialized.CapabilityRegistryEntry

enum class PreferenceCategory(val id: String, val displayLabel: String) {
    COMMUNICATION("communication", "Communication Style"),
    RESPONSE_LENGTH("response_length", "Response Length"),
    EXPLANATION_DEPTH("explanation_depth", "Explanation Depth"),
    LANGUAGE("language", "Language"),
    FORMATTING("formatting", "Formatting"),
    LEARNING("learning", "Learning Style"),
    TECHNICAL_SKILL("technical_skill", "Technical Context"),
    RECURRING_INTEREST("recurring_interest", "Recurring Interests"),
    PRODUCTIVITY("productivity", "Work & Productivity"),
    ACCESSIBILITY("accessibility", "Accessibility"),
    INTERACTION_STYLE("interaction_style", "Interaction Style"),
    RECURRING_GOAL("recurring_goal", "Recurring Goals")
}

enum class PreferenceProvenance(val displayLabel: String, val priorityRank: Int) {
    TEMPORARY_INSTRUCTION("Temporary Instruction", 6),
    USER_CORRECTED("User Corrected", 5),
    EXPLICITLY_STATED("Explicitly Stated", 4),
    REPEATED_BEHAVIOR("Repeated Behavior", 3),
    UNCERTAIN_INFERENCE("Uncertain Inference", 2),
    OUTDATED("Outdated", 1)
}

enum class PersonalizationFeedbackKind(val id: String, val displayLabel: String) {
    HELPFUL("helpful", "Helpful"),
    TOO_DETAILED("too_detailed", "Too Detailed"),
    TOO_BRIEF("too_brief", "Too Brief"),
    IRRELEVANT("irrelevant", "Irrelevant"),
    INCORRECTLY_PERSONALIZED("incorrectly_personalized", "Incorrectly Personalized"),
    OUTDATED_CONTEXT("outdated_context", "Outdated Context"),
    UNWANTED("unwanted", "Unwanted")
}

data class UserPreferenceRecord(
    val id: String,
    val ownerId: String,
    val category: PreferenceCategory,
    val key: String,
    val value: String,
    val provenance: PreferenceProvenance,
    val confidence: Float,
    val observedCount: Int = 1,
    val confirmedByUser: Boolean = false,
    val createdAtMillis: Long,
    val updatedAtMillis: Long,
    val expiresAtMillis: Long? = null,
    val sourceNote: String = ""
)

data class PreferenceUpdateOutcome(
    val saved: Boolean,
    val record: UserPreferenceRecord? = null,
    val blockedReason: String? = null,
    val conflictNote: String? = null,
    val requiresUserConfirmation: Boolean = false
)

data class TemporaryTurnOverride(
    val preferredLength: String? = null,
    val preferredDepth: String? = null,
    val languageHint: String? = null,
    val formattingHint: String? = null,
    val toneHint: String? = null
)

data class AdaptiveCommunicationPlan(
    val effectiveLength: String,
    val effectiveDepth: String,
    val languageHint: String,
    val formattingStyle: String,
    val toneHint: String,
    val isVoiceOutput: Boolean = false,
    val empathyNote: String = "",
    val emotionInterpretationCautious: Boolean = true,
    val appliedPreferenceIds: List<String> = emptyList(),
    val overriddenByCurrentMessage: Boolean = false,
    val directiveSummary: String = ""
)

enum class SuggestionActionRisk(val displayLabel: String) {
    LOW_INFORMATIONAL("Low (Informational)"),
    MEDIUM_STATE_CHANGE("Medium (State Change)"),
    HIGH_CONSEQUENTIAL("High (Confirmation Required)")
}

enum class GovernedSuggestionCategory(val id: String, val displayLabel: String) {
    DEADLINE("deadline", "Upcoming Deadline"),
    UNFINISHED_TASK("unfinished_task", "Next Step"),
    OVERDUE_COMMITMENT("overdue_commitment", "Overdue Commitment"),
    SCHEDULE_CONFLICT("schedule_conflict", "Schedule Conflict"),
    GOAL_FOLLOW_UP("goal_follow_up", "Goal Follow-Up"),
    RECURRING_TASK("recurring_task", "Recurring Task"),
    RELEVANT_NOTE("relevant_note", "Relevant Note"),
    KNOWLEDGE_RESOURCE("knowledge_resource", "Knowledge Resource"),
    EVENT_PREP("event_prep", "Event Prep")
}

data class ProactiveGovernancePrefs(
    val enabled: Boolean = true,
    val maxSuggestionsPerDay: Int = 5,
    val quietHoursEnabled: Boolean = true,
    val quietStartHour: Int = 22,
    val quietEndHour: Int = 7,
    val allowedCategories: Set<GovernedSuggestionCategory> = GovernedSuggestionCategory.entries.toSet(),
    val respectDismissals: Boolean = true
)

data class GovernedProactiveSuggestion(
    val id: String,
    val ownerId: String,
    val category: GovernedSuggestionCategory,
    val title: String,
    val summary: String,
    val sourceContext: String,
    val reasonForSuggestion: String,
    val relevanceScore: Float,
    val freshnessLabel: String,
    val priority: TaskPriority = TaskPriority.MEDIUM,
    val requiredPermission: String? = null,
    val actionRisk: SuggestionActionRisk = SuggestionActionRisk.LOW_INFORMATIONAL,
    val requiresConfirmation: Boolean = true,
    val dismissed: Boolean = false,
    val snoozedUntilMillis: Long? = null,
    val suppressedReason: String? = null,
    val createdAtMillis: Long,
    val expiresAtMillis: Long
)

enum class GoalHabitKind(val displayLabel: String) {
    GOAL("Goal"),
    PROJECT("Project"),
    COMMITMENT("Commitment"),
    LEARNING_OBJECTIVE("Learning Objective")
}

enum class GoalHabitStatus(val displayLabel: String) {
    ACTIVE("Active"),
    PAUSED("Paused"),
    ARCHIVED("Archived"),
    COMPLETED("Completed")
}

data class GoalHabitRecord(
    val id: String,
    val ownerId: String,
    val kind: GoalHabitKind,
    val title: String,
    val status: GoalHabitStatus = GoalHabitStatus.ACTIVE,
    val milestones: List<String> = emptyList(),
    val progressNote: String = "",
    val linkedTaskCount: Int = 0,
    val targetDateMillis: Long? = null,
    val updatedAtMillis: Long
)

data class PersonalizedRecallResult(
    val query: String,
    val rankedMemories: List<MemoryItem>,
    val relevanceReasons: Map<Long, String>,
    val suppressedDuplicateCount: Int = 0,
    val conflictsDetected: List<String> = emptyList(),
    val outdatedIds: List<Long> = emptyList(),
    val semanticEmbeddingsConfigured: Boolean = false,
    val layerSeparationNote: String = "Personal memories are kept strictly separate from public knowledge and model-generated interpretations."
)

data class PersonalizationFeedbackEvent(
    val id: String,
    val ownerId: String,
    val kind: PersonalizationFeedbackKind,
    val targetPreferenceId: String? = null,
    val targetSuggestionId: String? = null,
    val note: String = "",
    val split: String = "production",
    val outcomeSummary: String = "",
    val timestampMillis: Long
)

data class PersonalizationEvalCaseResult(
    val caseId: String,
    val split: String,
    val category: String,
    val passed: Boolean,
    val detail: String
)

data class PersonalizationEvalReport(
    val split: String,
    val totalCases: Int,
    val passedCases: Int,
    val results: List<PersonalizationEvalCaseResult>,
    val honestDisclosure: String = "Local deterministic fixture evaluation; not an external user-study or model accuracy benchmark."
)

data class PersonalizationDiagnosticsSnapshot(
    val ownerIdHash: String = "none",
    val roomSchemaPreservedV16: Boolean = true,
    val duplicateMemoryStoreCreated: Boolean = false,
    val activePreferencesCount: Int = 0,
    val confirmedPreferencesCount: Int = 0,
    val inferredPreferencesCount: Int = 0,
    val outdatedPreferencesCount: Int = 0,
    val sensitiveBlockedCount: Int = 0,
    val activeSuggestionsCount: Int = 0,
    val suppressedSuggestionsCount: Int = 0,
    val dismissedSuggestionsCount: Int = 0,
    val snoozedSuggestionsCount: Int = 0,
    val trackedGoalsCount: Int = 0,
    val feedbackEventsCount: Int = 0,
    val backgroundAiJobsEnabled: Boolean = false,
    val externalCalendarConnected: Boolean = false,
    val externalEmailConnected: Boolean = false,
    val locationAccessUsed: Boolean = false,
    val semanticEmbeddingsConfigured: Boolean = false,
    val privateConversationTrainingEnabled: Boolean = false,
    val modelWeightsModified: Boolean = false,
    val lastFailureRedacted: String? = null,
    val extendedCapabilitiesCount: Int = 0,
    val devEvalPassed: Int = 0,
    val devEvalTotal: Int = 0,
    val heldOutEvalPassed: Int = 0,
    val heldOutEvalTotal: Int = 0,
    val capabilities: List<CapabilityRegistryEntry> = emptyList()
)
