package com.example.domain.training.behaviour

import com.example.domain.ai.DialogueContextTracker
import com.example.domain.memory.MemoryPrivacyFilter
import com.example.domain.training.DatasetRecord
import com.example.domain.training.DatasetType
import com.example.domain.training.PrivacyClassification
import com.example.domain.training.TrainingSecurityPolicy
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import java.util.regex.Pattern

data class PiiRedactionResult(
    val piiDetected: Boolean,
    val wasRedacted: Boolean,
    val sanitizedText: String
)

data class DuplicateDetectionResult(
    val isDuplicate: Boolean,
    val matchedExampleId: String? = null,
    val similarity: Float = 0f
)

data class LoRaConfigScaffold(
    val baseModelId: String = "Qwen/Qwen2.5-7B-Instruct",
    val targetMethod: BehaviourTargetMethod = BehaviourTargetMethod.QLORA,
    val loraRank: Int = 16,
    val loraAlpha: Int = 32,
    val loraDropout: Float = 0.05f,
    val maxSequenceLength: Int = 2048,
    val epochs: Int = 2,
    val learningRate: Double = 2e-4
)

interface FutureFineTuningPipelineContract {
    fun evaluateReadiness(health: BehaviourDatasetHealthReport): TrainingReadinessStatus
    fun buildLoraScaffold(dataset: BehaviourDatasetRecord, baseModelId: String): LoRaConfigScaffold
}

object UnconfiguredBehaviourTrainingProvider : FutureFineTuningPipelineContract {
    override fun evaluateReadiness(health: BehaviourDatasetHealthReport): TrainingReadinessStatus {
        return when {
            health.exportEligibleCount >= BehaviourExampleCuratorAndExporter.MIN_EXPORT_READY_EXAMPLES ->
                TrainingReadinessStatus.EXPORT_READY
            health.approvedCount >= BehaviourExampleCuratorAndExporter.MIN_APPROVED_READY_EXAMPLES ->
                TrainingReadinessStatus.BEHAVIOUR_DATASET_READY
            else ->
                TrainingReadinessStatus.INSUFFICIENT_APPROVED_EXAMPLES
        }
    }

    override fun buildLoraScaffold(dataset: BehaviourDatasetRecord, baseModelId: String): LoRaConfigScaffold {
        return LoRaConfigScaffold(
            baseModelId = baseModelId.ifBlank { "Qwen/Qwen2.5-7B-Instruct" },
            targetMethod = if (dataset.targetMethod == BehaviourTargetMethod.DPO_PREFERENCE) {
                BehaviourTargetMethod.LORA
            } else {
                dataset.targetMethod
            }
        )
    }
}

object BehaviourExampleCuratorAndExporter {

    const val MIN_APPROVED_READY_EXAMPLES = 5
    const val MIN_EXPORT_READY_EXAMPLES = 1
    const val DUPLICATE_SIMILARITY_THRESHOLD = 0.72f

    private val PHONE_PATTERN = Pattern.compile("""(?<!\d)(?:\+?\d{1,3}[\s\-]?)?\(?\d{3}\)?[\s\-]?\d{3}[\s\-]?\d{4}(?!\d)""")
    private val EMAIL_PATTERN = Pattern.compile("""[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}""")

    private val TECHNICAL_TERMS = listOf(
        "algorithm", "api", "async", "coroutine", "database", "dna", "entropy",
        "equation", "function", "gradient", "http", "json", "kotlin", "matrix",
        "neural", "photosynthesis", "quantum", "regression", "sql", "transformer"
    )

    fun detectLanguageLabel(text: String, explicitHint: String? = null): String {
        if (!explicitHint.isNullOrBlank() && explicitHint != "Auto") {
            return PersonalityBehaviourFramework.normalizeLanguageLabel(explicitHint)
        }
        if (text.any { it in '\u0900'..'\u097F' }) return "Hindi"
        if (DialogueContextTracker.looksLikeHinglish(text)) return "Hinglish"
        return "English"
    }

    fun preservesScientificOrTechnicalTerms(sourceText: String, responseText: String): Boolean {
        val srcLow = sourceText.lowercase(Locale.ROOT)
        val respLow = responseText.lowercase(Locale.ROOT)
        val termsInSource = TECHNICAL_TERMS.filter { Regex("""\b$it\b""").containsMatchIn(srcLow) }
        if (termsInSource.isEmpty()) return true
        return termsInSource.any { respLow.contains(it) }
    }

    fun scanAndRedactPii(raw: String, autoRedact: Boolean = true): PiiRedactionResult {
        if (raw.isBlank()) return PiiRedactionResult(piiDetected = false, wasRedacted = false, sanitizedText = "")
        val hasSensitiveMemory = MemoryPrivacyFilter.containsSensitiveData(raw)
        val hasEmail = EMAIL_PATTERN.matcher(raw).find()
        val hasPhone = PHONE_PATTERN.matcher(raw).find()
        val securityRedacted = TrainingSecurityPolicy.redactSensitiveText(raw, maxLength = raw.length.coerceAtLeast(400))
        val detected = hasSensitiveMemory || hasEmail || hasPhone || securityRedacted != raw
        if (!detected) {
            return PiiRedactionResult(piiDetected = false, wasRedacted = false, sanitizedText = raw.trim())
        }
        if (!autoRedact) {
            return PiiRedactionResult(piiDetected = true, wasRedacted = false, sanitizedText = raw.trim())
        }
        var clean = TrainingSecurityPolicy.redactSensitiveText(raw, maxLength = (raw.length + 128).coerceAtLeast(1000))
        clean = EMAIL_PATTERN.matcher(clean).replaceAll("[REDACTED_EMAIL]")
        clean = PHONE_PATTERN.matcher(clean).replaceAll("[REDACTED_PHONE]")
        return PiiRedactionResult(piiDetected = true, wasRedacted = true, sanitizedText = clean.trim())
    }

    fun findDuplicate(
        instruction: String,
        preferredReply: String,
        existingExamples: List<BehaviourExampleRecord>,
        ignoreExampleId: String? = null
    ): DuplicateDetectionResult {
        val candidateNorm = normalizeForSimilarity("$instruction $preferredReply")
        if (candidateNorm.isEmpty()) return DuplicateDetectionResult(isDuplicate = false)

        var bestMatchId: String? = null
        var bestScore = 0f

        for (existing in existingExamples) {
            if (existing.exampleId == ignoreExampleId) continue
            val existingReply = existing.preferredCorrectedResponse.ifBlank { existing.assistantResponse }
            val existingNorm = normalizeForSimilarity("${existing.userInstruction} $existingReply")
            if (existingNorm.isEmpty()) continue
            val jaccard = jaccardSimilarity(candidateNorm, existingNorm)
            if (jaccard > bestScore) {
                bestScore = jaccard
                bestMatchId = existing.exampleId
            }
        }
        return DuplicateDetectionResult(
            isDuplicate = bestScore >= DUPLICATE_SIMILARITY_THRESHOLD,
            matchedExampleId = if (bestScore >= DUPLICATE_SIMILARITY_THRESHOLD) bestMatchId else null,
            similarity = bestScore
        )
    }

    fun validateDatasetCompatibility(
        targetBehaviourDataset: BehaviourDatasetRecord,
        externalDataset: DatasetRecord?
    ) {
        if (externalDataset == null) return
        val isKnowledgeDocDataset = externalDataset.datasetType in setOf(
            DatasetType.RAG_CORPUS,
            DatasetType.CURATED_KNOWLEDGE
        )
        if (isKnowledgeDocDataset && !targetBehaviourDataset.domainMixingValidated) {
            throw BehaviourDatasetMixingException(
                "Cannot mix knowledge-document corpus ('${externalDataset.name}') with conversational behaviour dataset ('${targetBehaviourDataset.name}') without explicit schema compatibility validation."
            )
        }
    }

    fun scoreExampleQuality(
        instruction: String,
        preferredReply: String,
        expectedCharacteristics: List<String>,
        piiDetected: Boolean,
        isDuplicate: Boolean
    ): Pair<Float, List<String>> {
        val issues = mutableListOf<String>()
        var score = 0.85f
        val trimmedInstr = instruction.trim()
        val trimmedReply = preferredReply.trim()

        if (trimmedInstr.length < 4) {
            issues.add("User instruction is too short")
            score -= 0.35f
        }
        if (trimmedReply.length < 8) {
            issues.add("Assistant response is missing or too short")
            score -= 0.40f
        }
        if (expectedCharacteristics.isEmpty()) {
            issues.add("Missing expected behavioural characteristics annotation")
            score -= 0.12f
        }
        if (trimmedReply.startsWith("great question", ignoreCase = true) ||
            trimmedReply.startsWith("as an ai language model", ignoreCase = true)
        ) {
            issues.add("Response uses banned generic AI boilerplate opener")
            score -= 0.25f
        }
        if (piiDetected) {
            issues.add("PII/sensitive pattern detected")
            score -= 0.25f
        }
        if (isDuplicate) {
            issues.add("Near-duplicate of existing behaviour example")
            score -= 0.20f
        }
        return score.coerceIn(0.05f, 1.0f) to issues
    }

    fun computeHealthReport(
        feedbackList: List<ConversationFeedbackRecord>,
        examples: List<BehaviourExampleRecord>
    ): BehaviourDatasetHealthReport {
        val approved = examples.count { it.reviewStatus == BehaviourReviewStatus.APPROVED }
        val pending = examples.count { it.reviewStatus == BehaviourReviewStatus.PENDING_REVIEW }
        val rejected = examples.count { it.reviewStatus == BehaviourReviewStatus.REJECTED }
        val reviewed = approved + rejected
        val exportEligible = examples.count { isExampleExportEligible(it) }
        val duplicates = examples.count { !it.duplicateOfExampleId.isNullOrBlank() || it.duplicateSimilarity >= DUPLICATE_SIMILARITY_THRESHOLD }
        val piiFlagged = examples.count { it.piiDetected || it.privacyClassification == PrivacyClassification.RESTRICTED_PII_BLOCKED }
        val missingAnnotations = examples.count { it.expectedCharacteristics.isEmpty() || it.qualityNotes.isBlank() }
        val invalidCount = examples.count {
            it.userInstruction.trim().length < 4 ||
                it.preferredCorrectedResponse.ifBlank { it.assistantResponse }.trim().length < 8
        }

        val langDist = examples.groupingBy { PersonalityBehaviourFramework.normalizeLanguageLabel(it.language) }.eachCount()
        val catDist = examples.groupingBy { it.behaviourCategory }.eachCount()

        val recommendations = mutableListOf<String>()
        if (approved < MIN_APPROVED_READY_EXAMPLES) {
            recommendations.add("Approve at least $MIN_APPROVED_READY_EXAMPLES curated examples before planning Phase 29 LoRA/SFT runs (currently $approved).")
        }
        if ((langDist["Hindi"] ?: 0) == 0 || (langDist["Hinglish"] ?: 0) == 0) {
            recommendations.add("Add approved Hindi and Hinglish behaviour examples to balance multilingual quality.")
        }
        if (duplicates > 0) {
            recommendations.add("Review $duplicates duplicate-flagged example(s) to prevent dataset overfitting.")
        }
        if (missingAnnotations > 0) {
            recommendations.add("Add expected behavioural characteristics and quality notes to $missingAnnotations example(s).")
        }
        if (invalidCount > 0) {
            recommendations.add("Fix or remove $invalidCount invalid/underspecified example(s).")
        }

        val baseReport = BehaviourDatasetHealthReport(
            totalFeedbackCount = feedbackList.size,
            positiveFeedbackCount = feedbackList.count { it.rating == FeedbackRating.POSITIVE },
            negativeFeedbackCount = feedbackList.count { it.rating == FeedbackRating.NEGATIVE },
            totalExamples = examples.size,
            reviewedCount = reviewed,
            approvedCount = approved,
            pendingReviewCount = pending,
            rejectedCount = rejected,
            exportEligibleCount = exportEligible,
            duplicateFlaggedCount = duplicates,
            piiFlaggedCount = piiFlagged,
            missingAnnotationCount = missingAnnotations,
            invalidExampleCount = invalidCount,
            languageDistribution = langDist,
            categoryDistribution = catDist,
            fineTuningExecutionStatus = TrainingReadinessStatus.TRAINING_PROVIDER_NOT_CONFIGURED,
            recommendations = recommendations
        )
        val readiness = UnconfiguredBehaviourTrainingProvider.evaluateReadiness(baseReport)
        return baseReport.copy(readinessStatus = readiness)
    }

    fun isExampleExportEligible(example: BehaviourExampleRecord): Boolean {
        if (example.reviewStatus != BehaviourReviewStatus.APPROVED) return false
        if (!example.exportEligible) return false
        if (example.privacyClassification == PrivacyClassification.RESTRICTED_PII_BLOCKED) return false
        if (example.privacyClassification == PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION && !example.explicitConsentConfirmed) {
            return false
        }
        val targetReply = example.preferredCorrectedResponse.ifBlank { example.assistantResponse }.trim()
        if (example.userInstruction.trim().length < 4 || targetReply.length < 8) return false
        if (MemoryPrivacyFilter.containsSensitiveData("${example.userInstruction}\n$targetReply")) return false
        return true
    }

    fun exportApprovedExamplesJsonl(
        dataset: BehaviourDatasetRecord,
        examples: List<BehaviourExampleRecord>,
        format: BehaviourExportFormat,
        nowMillis: Long = System.currentTimeMillis()
    ): BehaviourExportBundle {
        val eligible = examples.filter { isExampleExportEligible(it) }
        val skipped = examples.size - eligible.size

        val lines = eligible.mapNotNull { ex ->
            val idealResponse = ex.preferredCorrectedResponse.ifBlank { ex.assistantResponse }.trim()
            when (format) {
                BehaviourExportFormat.SFT_JSONL -> JSONObject().apply {
                    put("id", ex.exampleId)
                    put("dataset_id", dataset.datasetId)
                    put("dataset_version", dataset.version)
                    put("language", ex.language)
                    put("behaviour_category", ex.behaviourCategory.name)
                    put("messages", JSONArray().apply {
                        ex.conversationContext.forEach { ctx ->
                            put(JSONObject().put("role", ctx.role).put("content", ctx.content))
                        }
                        put(JSONObject().put("role", "user").put("content", ex.userInstruction.trim()))
                        put(JSONObject().put("role", "assistant").put("content", idealResponse))
                    })
                }.toString()

                BehaviourExportFormat.INSTRUCTION_JSONL -> JSONObject().apply {
                    put("id", ex.exampleId)
                    put("instruction", ex.userInstruction.trim())
                    put("input", ex.conversationContext.joinToString("\n") { "${it.role}: ${it.content}" })
                    put("output", idealResponse)
                    put("language", ex.language)
                    put("category", ex.behaviourCategory.name)
                    put("characteristics", JSONArray(ex.expectedCharacteristics))
                }.toString()

                BehaviourExportFormat.CONVERSATION_BEHAVIOUR_JSONL -> JSONObject().apply {
                    put("id", ex.exampleId)
                    put("task_category", ex.taskCategory)
                    put("behaviour_category", ex.behaviourCategory.name)
                    put("language", ex.language)
                    put("provenance", ex.provenance)
                    put("turns", JSONArray().apply {
                        ex.conversationContext.forEach { ctx ->
                            put(JSONObject().put("role", ctx.role).put("content", ctx.content))
                        }
                        put(JSONObject().put("role", "user").put("content", ex.userInstruction.trim()))
                        put(JSONObject().put("role", "assistant").put("content", idealResponse))
                    })
                }.toString()

                BehaviourExportFormat.PREFERENCE_PAIRS_JSONL -> {
                    val chosen = ex.preferredCorrectedResponse.trim()
                    val rejected = ex.assistantResponse.trim()
                    if (chosen.isBlank() || rejected == chosen) {
                        null
                    } else {
                        JSONObject().apply {
                            put("id", ex.exampleId)
                            put("prompt", ex.userInstruction.trim())
                            put("chosen", chosen)
                            put("rejected", rejected)
                            put("language", ex.language)
                            put("behaviour_category", ex.behaviourCategory.name)
                        }.toString()
                    }
                }

                BehaviourExportFormat.MULTILINGUAL_JSONL -> JSONObject().apply {
                    put("id", ex.exampleId)
                    put("language", PersonalityBehaviourFramework.normalizeLanguageLabel(ex.language))
                    put("prompt", ex.userInstruction.trim())
                    put("response", idealResponse)
                    put("behaviour_category", ex.behaviourCategory.name)
                    put("preserves_technical_terms", preservesScientificOrTechnicalTerms(ex.userInstruction, idealResponse))
                }.toString()

                BehaviourExportFormat.EVALUATION_JSONL -> JSONObject().apply {
                    put("id", ex.exampleId)
                    put("prompt", ex.userInstruction.trim())
                    put("reference_response", idealResponse)
                    put("baseline_response", ex.assistantResponse.trim())
                    put("expected_characteristics", JSONArray(ex.expectedCharacteristics))
                    put("behaviour_category", ex.behaviourCategory.name)
                    put("language", ex.language)
                    put("quality_score", ex.qualityScore.toDouble())
                }.toString()
            }
        }

        val payload = lines.joinToString("\n")
        val checksum = if (payload.isBlank()) "" else TrainingSecurityPolicy.computeSha256Hex(payload)
        val readiness = if (lines.isNotEmpty()) {
            TrainingReadinessStatus.EXPORT_READY
        } else {
            TrainingReadinessStatus.INSUFFICIENT_APPROVED_EXAMPLES
        }

        return BehaviourExportBundle(
            exportId = "bexp_${UUID.randomUUID().toString().take(8)}",
            datasetId = dataset.datasetId,
            datasetVersion = dataset.version,
            format = format,
            recordCount = lines.size,
            skippedCount = examples.size - lines.size + (if (skipped > 0) 0 else 0),
            checksumSha256 = checksum,
            payloadJsonl = payload,
            readinessStatus = readiness,
            generatedAt = nowMillis
        )
    }

    private fun normalizeForSimilarity(text: String): Set<String> {
        return text.lowercase(Locale.ROOT)
            .split(Regex("""[^a-z0-9\u0900-\u097F]+"""))
            .filter { it.length >= 2 }
            .toSet()
    }

    private fun jaccardSimilarity(a: Set<String>, b: Set<String>): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        val intersection = a.count { it in b }
        val union = (a + b).size
        return if (union == 0) 0f else intersection.toFloat() / union.toFloat()
    }
}
