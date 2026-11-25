package com.example.domain.knowledge.studio

import com.example.domain.memory.MemoryPrivacyFilter
import com.example.domain.training.PrivacyClassification
import com.example.domain.training.TrainingSecurityPolicy
import org.json.JSONObject
import java.util.UUID

/**
 * Exports approved, non-restricted, explicitly consented Knowledge Library documents
 * into standardized JSONL formats for downstream cloud training or evaluation.
 *
 * Strictly enforces:
 * - Only [KnowledgeApprovalStatus.APPROVED] documents with [KnowledgeDocumentRecord.trainingExportEligible] == true
 * - Never includes [PrivacyClassification.RESTRICTED_PII_BLOCKED]
 * - Never includes [PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION] without confirmed opt-in
 * - Never includes restricted or unspecified licenses
 * - Scans chunk payloads for accidental secrets/PII before emitting
 * - Clearly distinct from RAG retrieval: exporting produces JSONL corpus files only; no GPU training is started.
 */
object KnowledgeTrainingExporter {

    fun isDocumentEligibleForTrainingExport(doc: KnowledgeDocumentRecord): Pair<Boolean, String?> {
        if (doc.approvalStatus != KnowledgeApprovalStatus.APPROVED) {
            return false to "Document '${doc.title}' is not approved (${doc.approvalStatus.label})."
        }
        if (doc.validationIssues.any { it.severity == QualitySeverity.BLOCKING }) {
            return false to "Document '${doc.title}' has blocking validation issues."
        }
        if (doc.privacyClassification == PrivacyClassification.RESTRICTED_PII_BLOCKED) {
            return false to "Document '${doc.title}' is classified as Restricted PII."
        }
        if (doc.privacyClassification == PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION &&
            !doc.privateConversationOptInConfirmed
        ) {
            return false to "Private conversation document '${doc.title}' lacks explicit opt-in consent."
        }
        val licenseLower = doc.license.trim().lowercase()
        if (licenseLower.isBlank() || licenseLower.contains("unspecified") || licenseLower.contains("unknown")) {
            return false to "Document '${doc.title}' has an unspecified license."
        }
        if (listOf("proprietary", "all rights reserved", "confidential", "restricted", "non-commercial", "-nc")
                .any { licenseLower.contains(it) }
        ) {
            return false to "Document '${doc.title}' has a training-restricted license (${doc.license})."
        }
        if (!doc.trainingExportEligible) {
            return false to "Document '${doc.title}' is marked ineligible for training export."
        }
        return true to null
    }

    fun exportApprovedKnowledge(
        documents: List<KnowledgeDocumentRecord>,
        chunksByDocId: Map<String, List<KnowledgeChunkRecord>>,
        format: TrainingExportFormat,
        selectedDocIds: Set<String>? = null,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<TrainingExportBundle> {
        val candidateDocs = documents
            .filter { selectedDocIds == null || it.docId in selectedDocIds }
            .filter { isDocumentEligibleForTrainingExport(it).first }

        if (candidateDocs.isEmpty()) {
            return Result.failure(
                IllegalStateException(
                    "No eligible approved documents found for training export. Documents must be approved, have a non-restricted license, and pass PII & consent checks."
                )
            )
        }

        val lines = mutableListOf<String>()
        var exportedDocs = 0

        for (doc in candidateDocs) {
            val docChunks = chunksByDocId[doc.docId].orEmpty()
                .filter { it.isPublishedToIndex && it.approvalStatus == KnowledgeApprovalStatus.APPROVED }
                .filter { !MemoryPrivacyFilter.containsSensitiveData(it.content) }
                .sortedBy { it.ordinal }

            if (docChunks.isEmpty()) continue
            exportedDocs++

            for (chunk in docChunks) {
                val obj = when (format) {
                    TrainingExportFormat.INSTRUCTION -> JSONObject().apply {
                        put("instruction", "Explain '${chunk.sectionTitle}' based on verified knowledge in ${doc.domainTitle}.")
                        put("input", "Topic: ${doc.topic} | Keywords: ${chunk.keywords.take(5).joinToString(", ")}")
                        put("output", chunk.content)
                        put("source", doc.source)
                        put("domain", doc.domainTitle)
                        put("language", chunk.language)
                        put("license", doc.license)
                        put("dataset_id", doc.datasetId)
                        put("dataset_version", doc.datasetVersion)
                    }

                    TrainingExportFormat.KNOWLEDGE -> JSONObject().apply {
                        put("id", chunk.chunkId)
                        put("title", doc.title)
                        put("section", chunk.sectionTitle)
                        put("text", chunk.content)
                        put("domain", doc.domainTitle)
                        put("topic", doc.topic)
                        put("language", chunk.language)
                        put("source", doc.source)
                        doc.authorOrPublisher?.let { put("author_or_publisher", it) }
                        doc.publicationDate?.let { put("publication_date", it) }
                        put("license", doc.license)
                        put("dataset_id", doc.datasetId)
                        put("version", doc.datasetVersion)
                    }

                    TrainingExportFormat.QA -> JSONObject().apply {
                        put("question", "What are the key facts about ${chunk.sectionTitle} in ${doc.domainTitle}?")
                        put("answer", chunk.content)
                        put("context_title", doc.title)
                        put("source", doc.source)
                        put("domain", doc.domainTitle)
                        put("language", chunk.language)
                        put("license", doc.license)
                    }

                    TrainingExportFormat.MULTILINGUAL -> JSONObject().apply {
                        put("language", chunk.language)
                        put("domain", doc.domainTitle)
                        put("prompt", "Summarize '${chunk.sectionTitle}' (${doc.topic}) in ${chunk.language}.")
                        put("completion", chunk.content)
                        put("source", doc.source)
                        put("license", doc.license)
                    }

                    TrainingExportFormat.EVALUATION -> JSONObject().apply {
                        put("eval_id", "eval_${chunk.chunkId}")
                        put("query", "Explain ${chunk.sectionTitle} (${chunk.keywords.take(3).joinToString(", ")})")
                        put("reference_answer", chunk.content)
                        put("expected_source", doc.source)
                        put("expected_domain", doc.domainTitle)
                        put("language", chunk.language)
                        put("reliability_score", chunk.reliabilityScore.toDouble())
                    }
                }
                lines.add(obj.toString())
            }
        }

        if (lines.isEmpty()) {
            return Result.failure(
                IllegalStateException("Approved documents contained zero safe publishable chunks after PII filtering.")
            )
        }

        val payload = lines.joinToString("\n")
        val checksum = TrainingSecurityPolicy.computeSha256Hex(payload)
        return Result.success(
            TrainingExportBundle(
                exportId = "exp_${UUID.randomUUID().toString().take(12)}",
                format = format,
                documentCount = exportedDocs,
                recordCount = lines.size,
                payloadJsonl = payload,
                checksumSha256 = checksum,
                excludesPrivateConversations = true,
                generatedAt = nowMillis
            )
        )
    }
}
