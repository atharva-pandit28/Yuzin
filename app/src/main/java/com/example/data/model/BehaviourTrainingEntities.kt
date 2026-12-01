package com.example.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.domain.training.PrivacyClassification
import com.example.domain.training.behaviour.BehaviourCategory
import com.example.domain.training.behaviour.BehaviourConsentSettings
import com.example.domain.training.behaviour.BehaviourDatasetRecord
import com.example.domain.training.behaviour.BehaviourExampleRecord
import com.example.domain.training.behaviour.BehaviourReviewStatus
import com.example.domain.training.behaviour.BehaviourTargetMethod
import com.example.domain.training.behaviour.ConversationFeedbackRecord
import com.example.domain.training.behaviour.DialogueTurnSnippet
import com.example.domain.training.behaviour.FeedbackIssueType
import com.example.domain.training.behaviour.FeedbackRating
import org.json.JSONArray
import org.json.JSONObject

@Entity(
    tableName = "conversation_feedback",
    indices = [
        Index(value = ["ownerId", "createdAt"]),
        Index(value = ["ownerId", "messageId"])
    ]
)
data class ConversationFeedbackEntity(
    @PrimaryKey val feedbackId: String,
    val ownerId: String,
    val sessionId: String,
    val messageId: Long,
    val messageTimestamp: Long,
    val userPromptRedacted: String,
    val assistantReplyRedacted: String,
    val rating: String,
    val reasonCodesJson: String,
    val userCorrectionRedacted: String,
    val writtenNoteRedacted: String,
    val language: String,
    val taskCategory: String,
    val optedInForTraining: Boolean,
    val promotedExampleId: String? = null,
    val createdAt: Long
) {
    fun toDomain(): ConversationFeedbackRecord {
        val parsedRating = try {
            FeedbackRating.valueOf(rating)
        } catch (_: Exception) {
            FeedbackRating.POSITIVE
        }
        val parsedReasons = mutableSetOf<FeedbackIssueType>()
        try {
            val arr = JSONArray(reasonCodesJson.ifBlank { "[]" })
            for (i in 0 until arr.length()) {
                val raw = arr.optString(i)
                try {
                    parsedReasons.add(FeedbackIssueType.valueOf(raw))
                } catch (_: Exception) {
                }
            }
        } catch (_: Exception) {
        }
        return ConversationFeedbackRecord(
            feedbackId = feedbackId,
            ownerId = ownerId,
            sessionId = sessionId,
            messageId = messageId,
            messageTimestamp = messageTimestamp,
            userPromptRedacted = userPromptRedacted,
            assistantReplyRedacted = assistantReplyRedacted,
            rating = parsedRating,
            reasons = parsedReasons,
            userCorrectionRedacted = userCorrectionRedacted,
            writtenNoteRedacted = writtenNoteRedacted,
            language = language,
            taskCategory = taskCategory,
            optedInForTraining = optedInForTraining,
            promotedExampleId = promotedExampleId,
            createdAt = createdAt
        )
    }

    companion object {
        fun fromDomain(record: ConversationFeedbackRecord): ConversationFeedbackEntity {
            val reasonsArr = JSONArray().apply {
                record.reasons.forEach { put(it.name) }
            }
            return ConversationFeedbackEntity(
                feedbackId = record.feedbackId,
                ownerId = record.ownerId,
                sessionId = record.sessionId,
                messageId = record.messageId,
                messageTimestamp = record.messageTimestamp,
                userPromptRedacted = record.userPromptRedacted,
                assistantReplyRedacted = record.assistantReplyRedacted,
                rating = record.rating.name,
                reasonCodesJson = reasonsArr.toString(),
                userCorrectionRedacted = record.userCorrectionRedacted,
                writtenNoteRedacted = record.writtenNoteRedacted,
                language = record.language,
                taskCategory = record.taskCategory,
                optedInForTraining = record.optedInForTraining,
                promotedExampleId = record.promotedExampleId,
                createdAt = record.createdAt
            )
        }
    }
}

@Entity(
    tableName = "behaviour_examples",
    indices = [
        Index(value = ["ownerId", "reviewStatus"]),
        Index(value = ["ownerId", "datasetId"])
    ]
)
data class BehaviourExampleEntity(
    @PrimaryKey val exampleId: String,
    val ownerId: String,
    val datasetId: String,
    val datasetVersion: String,
    val sourceFeedbackId: String? = null,
    val conversationContextJson: String,
    val userInstruction: String,
    val assistantResponse: String,
    val preferredCorrectedResponse: String,
    val language: String,
    val behaviourCategory: String,
    val taskCategory: String,
    val expectedCharacteristicsJson: String,
    val qualityNotes: String,
    val qualityScore: Float,
    val duplicateOfExampleId: String? = null,
    val duplicateSimilarity: Float,
    val provenance: String,
    val license: String,
    val privacyClassification: String,
    val explicitConsentConfirmed: Boolean,
    val piiDetected: Boolean,
    val piiRedacted: Boolean,
    val reviewStatus: String,
    val reviewNotes: String,
    val exportEligible: Boolean,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): BehaviourExampleRecord {
        val contextSnippets = mutableListOf<DialogueTurnSnippet>()
        try {
            val arr = JSONArray(conversationContextJson.ifBlank { "[]" })
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                contextSnippets.add(
                    DialogueTurnSnippet(
                        role = obj.optString("role", "user"),
                        content = obj.optString("content", "")
                    )
                )
            }
        } catch (_: Exception) {
        }

        val characteristics = mutableListOf<String>()
        try {
            val arr = JSONArray(expectedCharacteristicsJson.ifBlank { "[]" })
            for (i in 0 until arr.length()) {
                val item = arr.optString(i).trim()
                if (item.isNotBlank()) characteristics.add(item)
            }
        } catch (_: Exception) {
        }

        val cat = try {
            BehaviourCategory.valueOf(behaviourCategory)
        } catch (_: Exception) {
            BehaviourCategory.FRIENDLY_CONVERSATION
        }
        val privacy = try {
            PrivacyClassification.valueOf(privacyClassification)
        } catch (_: Exception) {
            PrivacyClassification.INTERNAL_NON_PII
        }
        val status = try {
            BehaviourReviewStatus.valueOf(reviewStatus)
        } catch (_: Exception) {
            BehaviourReviewStatus.PENDING_REVIEW
        }

        return BehaviourExampleRecord(
            exampleId = exampleId,
            ownerId = ownerId,
            datasetId = datasetId,
            datasetVersion = datasetVersion,
            sourceFeedbackId = sourceFeedbackId,
            conversationContext = contextSnippets,
            userInstruction = userInstruction,
            assistantResponse = assistantResponse,
            preferredCorrectedResponse = preferredCorrectedResponse,
            language = language,
            behaviourCategory = cat,
            taskCategory = taskCategory,
            expectedCharacteristics = characteristics,
            qualityNotes = qualityNotes,
            qualityScore = qualityScore,
            duplicateOfExampleId = duplicateOfExampleId,
            duplicateSimilarity = duplicateSimilarity,
            provenance = provenance,
            license = license,
            privacyClassification = privacy,
            explicitConsentConfirmed = explicitConsentConfirmed,
            piiDetected = piiDetected,
            piiRedacted = piiRedacted,
            reviewStatus = status,
            reviewNotes = reviewNotes,
            exportEligible = exportEligible,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    companion object {
        fun fromDomain(record: BehaviourExampleRecord): BehaviourExampleEntity {
            val ctxArr = JSONArray().apply {
                record.conversationContext.forEach { turn ->
                    put(
                        JSONObject().apply {
                            put("role", turn.role)
                            put("content", turn.content)
                        }
                    )
                }
            }
            val charArr = JSONArray().apply {
                record.expectedCharacteristics.forEach { put(it) }
            }
            return BehaviourExampleEntity(
                exampleId = record.exampleId,
                ownerId = record.ownerId,
                datasetId = record.datasetId,
                datasetVersion = record.datasetVersion,
                sourceFeedbackId = record.sourceFeedbackId,
                conversationContextJson = ctxArr.toString(),
                userInstruction = record.userInstruction,
                assistantResponse = record.assistantResponse,
                preferredCorrectedResponse = record.preferredCorrectedResponse,
                language = record.language,
                behaviourCategory = record.behaviourCategory.name,
                taskCategory = record.taskCategory,
                expectedCharacteristicsJson = charArr.toString(),
                qualityNotes = record.qualityNotes,
                qualityScore = record.qualityScore,
                duplicateOfExampleId = record.duplicateOfExampleId,
                duplicateSimilarity = record.duplicateSimilarity,
                provenance = record.provenance,
                license = record.license,
                privacyClassification = record.privacyClassification.name,
                explicitConsentConfirmed = record.explicitConsentConfirmed,
                piiDetected = record.piiDetected,
                piiRedacted = record.piiRedacted,
                reviewStatus = record.reviewStatus.name,
                reviewNotes = record.reviewNotes,
                exportEligible = record.exportEligible,
                createdAt = record.createdAt,
                updatedAt = record.updatedAt
            )
        }
    }
}

@Entity(
    tableName = "behaviour_datasets",
    indices = [
        Index(value = ["ownerId", "updatedAt"])
    ]
)
data class BehaviourDatasetEntity(
    @PrimaryKey val datasetId: String,
    val ownerId: String,
    val name: String,
    val description: String,
    val version: String,
    val targetMethod: String,
    val languageScope: String,
    val domainMixingValidated: Boolean,
    val lifecycleStatus: String,
    val exampleCount: Int,
    val approvedCount: Int,
    val piiBlockedCount: Int,
    val provenance: String,
    val license: String,
    val createdAt: Long,
    val updatedAt: Long
) {
    fun toDomain(): BehaviourDatasetRecord {
        val method = try {
            BehaviourTargetMethod.valueOf(targetMethod)
        } catch (_: Exception) {
            BehaviourTargetMethod.SFT
        }
        return BehaviourDatasetRecord(
            datasetId = datasetId,
            ownerId = ownerId,
            name = name,
            description = description,
            version = version,
            targetMethod = method,
            languageScope = languageScope,
            domainMixingValidated = domainMixingValidated,
            lifecycleStatus = lifecycleStatus,
            exampleCount = exampleCount,
            approvedCount = approvedCount,
            piiBlockedCount = piiBlockedCount,
            provenance = provenance,
            license = license,
            createdAt = createdAt,
            updatedAt = updatedAt
        )
    }

    companion object {
        fun fromDomain(record: BehaviourDatasetRecord): BehaviourDatasetEntity = BehaviourDatasetEntity(
            datasetId = record.datasetId,
            ownerId = record.ownerId,
            name = record.name,
            description = record.description,
            version = record.version,
            targetMethod = record.targetMethod.name,
            languageScope = record.languageScope,
            domainMixingValidated = record.domainMixingValidated,
            lifecycleStatus = record.lifecycleStatus,
            exampleCount = record.exampleCount,
            approvedCount = record.approvedCount,
            piiBlockedCount = record.piiBlockedCount,
            provenance = record.provenance,
            license = record.license,
            createdAt = record.createdAt,
            updatedAt = record.updatedAt
        )
    }
}

@Entity(tableName = "behaviour_privacy_consent")
data class BehaviourConsentEntity(
    @PrimaryKey val ownerId: String,
    val allowFeedbackCollection: Boolean,
    val allowPrivateConversationTrainingOptIn: Boolean,
    val autoRedactPiiOnCreate: Boolean,
    val allowMultiTurnContextExamples: Boolean,
    val allowCloudUploadOnFuturePhase29: Boolean,
    val updatedAt: Long
) {
    fun toDomain(): BehaviourConsentSettings = BehaviourConsentSettings(
        ownerId = ownerId,
        allowFeedbackCollection = allowFeedbackCollection,
        allowPrivateConversationTrainingOptIn = allowPrivateConversationTrainingOptIn,
        autoRedactPiiOnCreate = autoRedactPiiOnCreate,
        allowMultiTurnContextExamples = allowMultiTurnContextExamples,
        allowCloudUploadOnFuturePhase29 = allowCloudUploadOnFuturePhase29,
        updatedAt = updatedAt
    )

    companion object {
        fun fromDomain(settings: BehaviourConsentSettings): BehaviourConsentEntity = BehaviourConsentEntity(
            ownerId = settings.ownerId,
            allowFeedbackCollection = settings.allowFeedbackCollection,
            allowPrivateConversationTrainingOptIn = settings.allowPrivateConversationTrainingOptIn,
            autoRedactPiiOnCreate = settings.autoRedactPiiOnCreate,
            allowMultiTurnContextExamples = settings.allowMultiTurnContextExamples,
            allowCloudUploadOnFuturePhase29 = settings.allowCloudUploadOnFuturePhase29,
            updatedAt = settings.updatedAt
        )
    }
}
