package com.example.domain.training.behaviour

import com.example.domain.training.PrivacyClassification

enum class FeedbackRating(val label: String) {
    POSITIVE("Helpful"),
    NEGATIVE("Needs Improvement")
}

enum class FeedbackIssueType(val label: String) {
    INCORRECT_ANSWER("Incorrect Answer"),
    INCOMPLETE_ANSWER("Incomplete Answer"),
    POOR_REASONING("Poor Reasoning"),
    WRONG_LANGUAGE("Wrong Language"),
    POOR_TONE("Poor Tone"),
    CONTEXT_MISUNDERSTANDING("Context Misunderstanding"),
    INCORRECT_INSTRUCTION_FOLLOWING("Instruction Following"),
    UNHELPFUL_VOICE_RESPONSE("Unhelpful Voice Response"),
    INCORRECT_ACTION_SUGGESTION("Action Suggestion"),
    USER_CORRECTION("User Correction")
}

enum class BehaviourCategory(val label: String, val group: String) {
    FRIENDLY_CONVERSATION("Friendly Conversation", "Tone & Persona"),
    CLARITY_AND_EXPLANATION("Clarity & Explanation", "Explanation"),
    MULTILINGUAL_SWITCHING("Multilingual Switching", "Multilingual"),
    HINGLISH_NATURALNESS("Hinglish Naturalness", "Multilingual"),
    HINDI_NATURALNESS("Hindi Naturalness", "Multilingual"),
    ENGLISH_NATURALNESS("English Naturalness", "Multilingual"),
    FOLLOW_UP_CONTEXT("Follow-Up Context", "Context"),
    REASONING_STEP_BY_STEP("Reasoning Step-by-Step", "Reasoning"),
    HONEST_UNCERTAINTY("Honest Uncertainty", "Truthfulness"),
    EMOTIONAL_SUPPORT("Emotional Support", "Empathy"),
    BOUNDARY_AND_SAFETY("Boundary & Safety", "Safety"),
    VOICE_FRIENDLY_RESPONSE("Voice-Friendly Response", "Voice"),
    SHORT_DIRECT_ANSWER("Short Direct Answer", "Formatting"),
    STRUCTURED_EXPLANATION("Structured Explanation", "Formatting"),
    PRACTICAL_ADVICE("Practical Advice", "Guidance"),
    CREATIVE_CONVERSATION("Creative Conversation", "Tone & Persona"),
    RESEARCH_SUMMARY_STYLE("Research Summary Style", "Evidence"),
    ASSISTANT_ACTION_CONFIRMATION("Action Confirmation", "Actions")
}

enum class BehaviourReviewStatus(val label: String) {
    PENDING_REVIEW("Pending Review"),
    APPROVED("Approved"),
    REJECTED("Rejected")
}

enum class BehaviourExportFormat(val label: String, val extension: String) {
    SFT_JSONL("SFT / ChatML JSONL", "jsonl"),
    INSTRUCTION_JSONL("Instruction-Input-Output JSONL", "jsonl"),
    CONVERSATION_BEHAVIOUR_JSONL("Multi-Turn Conversation JSONL", "jsonl"),
    PREFERENCE_PAIRS_JSONL("Preference Pairs (DPO) JSONL", "jsonl"),
    MULTILINGUAL_JSONL("Multilingual (EN/HI/Hinglish) JSONL", "jsonl"),
    EVALUATION_JSONL("Behaviour Evaluation JSONL", "jsonl")
}

enum class BehaviourTargetMethod(val label: String) {
    SFT("Supervised Fine-Tuning (SFT)"),
    DPO_PREFERENCE("Preference Alignment (DPO)"),
    LORA("LoRA Adapter"),
    QLORA("QLoRA (4-bit Adapter)"),
    EVALUATION("Behaviour Evaluation")
}

enum class TrainingReadinessStatus(val label: String) {
    BEHAVIOUR_DATASET_READY("BEHAVIOUR_DATASET_READY"),
    INSUFFICIENT_APPROVED_EXAMPLES("INSUFFICIENT_APPROVED_EXAMPLES"),
    EXPORT_READY("EXPORT_READY"),
    TRAINING_NOT_STARTED("TRAINING_NOT_STARTED"),
    TRAINING_PROVIDER_NOT_CONFIGURED("TRAINING_PROVIDER_NOT_CONFIGURED")
}

data class DialogueTurnSnippet(
    val role: String,
    val content: String
)

data class ConversationFeedbackRecord(
    val feedbackId: String,
    val ownerId: String,
    val sessionId: String,
    val messageId: Long,
    val messageTimestamp: Long,
    val userPromptRedacted: String,
    val assistantReplyRedacted: String,
    val rating: FeedbackRating,
    val reasons: Set<FeedbackIssueType> = emptySet(),
    val userCorrectionRedacted: String = "",
    val writtenNoteRedacted: String = "",
    val language: String = "English",
    val taskCategory: String = "GENERAL_KNOWLEDGE",
    val optedInForTraining: Boolean = false,
    val promotedExampleId: String? = null,
    val createdAt: Long = System.currentTimeMillis()
)

data class BehaviourExampleRecord(
    val exampleId: String,
    val ownerId: String,
    val datasetId: String,
    val datasetVersion: String,
    val sourceFeedbackId: String? = null,
    val conversationContext: List<DialogueTurnSnippet> = emptyList(),
    val userInstruction: String,
    val assistantResponse: String,
    val preferredCorrectedResponse: String = "",
    val language: String = "English",
    val behaviourCategory: BehaviourCategory = BehaviourCategory.FRIENDLY_CONVERSATION,
    val taskCategory: String = "GENERAL_KNOWLEDGE",
    val expectedCharacteristics: List<String> = emptyList(),
    val qualityNotes: String = "",
    val qualityScore: Float = 0.75f,
    val duplicateOfExampleId: String? = null,
    val duplicateSimilarity: Float = 0f,
    val provenance: String = "Owner-authored behaviour example",
    val license: String = "Private User Behaviour Data",
    val privacyClassification: PrivacyClassification = PrivacyClassification.INTERNAL_NON_PII,
    val explicitConsentConfirmed: Boolean = false,
    val piiDetected: Boolean = false,
    val piiRedacted: Boolean = false,
    val reviewStatus: BehaviourReviewStatus = BehaviourReviewStatus.PENDING_REVIEW,
    val reviewNotes: String = "",
    val exportEligible: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class BehaviourDatasetRecord(
    val datasetId: String,
    val ownerId: String,
    val name: String,
    val description: String,
    val version: String = "1.0.0",
    val targetMethod: BehaviourTargetMethod = BehaviourTargetMethod.SFT,
    val languageScope: String = "English, Hindi, Hinglish",
    val domainMixingValidated: Boolean = false,
    val lifecycleStatus: String = "ACTIVE",
    val exampleCount: Int = 0,
    val approvedCount: Int = 0,
    val piiBlockedCount: Int = 0,
    val provenance: String = "Yuzin Behaviour Training Studio",
    val license: String = "Private Owner Behaviour Corpus",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class BehaviourConsentSettings(
    val ownerId: String = "local_user",
    val allowFeedbackCollection: Boolean = true,
    val allowPrivateConversationTrainingOptIn: Boolean = false,
    val autoRedactPiiOnCreate: Boolean = true,
    val allowMultiTurnContextExamples: Boolean = false,
    val allowCloudUploadOnFuturePhase29: Boolean = false,
    val updatedAt: Long = System.currentTimeMillis()
)

data class BehaviourDatasetHealthReport(
    val totalFeedbackCount: Int = 0,
    val positiveFeedbackCount: Int = 0,
    val negativeFeedbackCount: Int = 0,
    val totalExamples: Int = 0,
    val reviewedCount: Int = 0,
    val approvedCount: Int = 0,
    val pendingReviewCount: Int = 0,
    val rejectedCount: Int = 0,
    val exportEligibleCount: Int = 0,
    val duplicateFlaggedCount: Int = 0,
    val piiFlaggedCount: Int = 0,
    val missingAnnotationCount: Int = 0,
    val invalidExampleCount: Int = 0,
    val languageDistribution: Map<String, Int> = emptyMap(),
    val categoryDistribution: Map<BehaviourCategory, Int> = emptyMap(),
    val readinessStatus: TrainingReadinessStatus = TrainingReadinessStatus.INSUFFICIENT_APPROVED_EXAMPLES,
    val fineTuningExecutionStatus: TrainingReadinessStatus = TrainingReadinessStatus.TRAINING_PROVIDER_NOT_CONFIGURED,
    val recommendations: List<String> = emptyList()
)

data class BehaviourExportBundle(
    val exportId: String,
    val datasetId: String,
    val datasetVersion: String,
    val format: BehaviourExportFormat,
    val recordCount: Int,
    val skippedCount: Int,
    val checksumSha256: String,
    val payloadJsonl: String,
    val readinessStatus: TrainingReadinessStatus,
    val generatedAt: Long = System.currentTimeMillis()
)

data class BehaviourTrainingOperationResult(
    val success: Boolean,
    val message: String,
    val affectedId: String? = null
)

data class BehaviourTrainingUiState(
    val isLoading: Boolean = false,
    val isGuestMode: Boolean = true,
    val activeOwnerId: String = "local_user",
    val feedbackList: List<ConversationFeedbackRecord> = emptyList(),
    val examples: List<BehaviourExampleRecord> = emptyList(),
    val datasets: List<BehaviourDatasetRecord> = emptyList(),
    val consentSettings: BehaviourConsentSettings = BehaviourConsentSettings(),
    val healthReport: BehaviourDatasetHealthReport = BehaviourDatasetHealthReport(),
    val policyRules: List<BehaviourPolicyRule> = emptyList(),
    val searchQuery: String = "",
    val selectedCategoryFilter: BehaviourCategory? = null,
    val selectedLanguageFilter: String = "All",
    val selectedReviewFilter: BehaviourReviewStatus? = null,
    val latestExportBundle: BehaviourExportBundle? = null,
    val lastBanner: String? = null,
    val isLastBannerError: Boolean = false
)

data class BehaviourPolicyRule(
    val id: String,
    val title: String,
    val category: BehaviourCategory,
    val directive: String,
    val activeDuringDistress: Boolean = true
)

class BehaviourDatasetMixingException(message: String) : IllegalStateException(message)
