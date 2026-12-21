package com.example.domain.knowledge.intel

import com.example.domain.knowledge.rag.SourceContradiction
import com.example.domain.knowledge.studio.KnowledgeChunkRecord
import com.example.domain.knowledge.studio.KnowledgeDocumentRecord
import com.example.domain.knowledge.studio.KnowledgeIngestionJobRecord
import com.example.domain.knowledge.studio.PipelineJobStatus
import java.util.Calendar

/**
 * Phase 43 Knowledge Quality & Freshness Auditor.
 *
 * Truthfulness rules:
 * - Never labels an older document "false" solely because of age — flags it as a
 *   revalidation candidate for fast-moving domains only.
 * - Never treats popularity as proof of accuracy.
 */
object KnowledgeQualityAuditor {

    private val YEAR_REGEX = Regex("""\b(19\d{2}|20[0-3]\d)\b""")
    private val FAST_MOVING_DOMAINS = setOf(
        "Current Affairs",
        "Cybersecurity",
        "Computer Science & Programming",
        "Medicine & Health Education",
        "Business & Economics"
    )

    fun auditCorpus(
        ownerId: String,
        documents: List<KnowledgeDocumentRecord>,
        chunksByDocId: Map<String, List<KnowledgeChunkRecord>>,
        jobs: List<KnowledgeIngestionJobRecord> = emptyList(),
        contradictions: List<SourceContradiction> = emptyList(),
        nowMillis: Long = System.currentTimeMillis()
    ): KnowledgeCorpusQualityReport {
        val safeOwner = ownerId.ifBlank { "local_user" }
        val ownerDocs = documents.filter { it.ownerId == safeOwner }
        val currentYear = Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.YEAR)
        val failedIngestions = jobs.count { it.ownerId == safeOwner && it.status == PipelineJobStatus.FAILED }

        val docReports = ownerDocs.map { doc ->
            val chunks = chunksByDocId[doc.docId].orEmpty().filter { it.ownerId == safeOwner }
            auditDocument(doc, chunks, contradictions, currentYear)
        }

        val avgQuality = if (docReports.isEmpty()) 0f else {
            docReports.map { it.overallScore }.average().toFloat()
        }

        return KnowledgeCorpusQualityReport(
            ownerId = safeOwner,
            evaluatedDocumentCount = docReports.size,
            averageQualityScore = avgQuality,
            duplicateDocumentsCount = docReports.count { it.isDuplicate },
            missingMetadataDocumentsCount = docReports.count { it.missingMetadataFields.isNotEmpty() },
            staleRevalidationCandidatesCount = docReports.count { it.needsRevalidation },
            contradictionCount = contradictions.size,
            failedIngestionCount = failedIngestions,
            documentReports = docReports,
            generatedAtMillis = nowMillis
        )
    }

    fun auditDocument(
        doc: KnowledgeDocumentRecord,
        chunks: List<KnowledgeChunkRecord>,
        contradictions: List<SourceContradiction>,
        currentYear: Int
    ): KnowledgeDocumentQualityReport {
        val missingMeta = mutableListOf<String>()
        if (doc.authorOrPublisher.isNullOrBlank()) missingMeta.add("authorOrPublisher")
        if (doc.publicationDate.isNullOrBlank()) missingMeta.add("publicationDate")
        if (doc.source.isBlank() || doc.source.equals("unknown", ignoreCase = true)) missingMeta.add("source")
        if (doc.topic.isBlank()) missingMeta.add("topic")

        val completeness = (1f - (missingMeta.size * 0.18f)).coerceIn(0.25f, 1.0f)
        val pubYear = YEAR_REGEX.find(doc.publicationDate.orEmpty())?.value?.toIntOrNull()
        val ageYears = pubYear?.let { (currentYear - it).coerceAtLeast(0) }
        val isFastMoving = doc.domainTitle in FAST_MOVING_DOMAINS
        val needsRevalidation = ageYears != null && isFastMoving && ageYears >= 3
        val revalidationReason = if (needsRevalidation) {
            "Published in $pubYear (${ageYears}y ago) in a fast-moving domain (${doc.domainTitle}). Consider revalidating — age alone does not mean it is false."
        } else if (doc.publicationDate.isNullOrBlank() && isFastMoving) {
            "Missing publication date in a fast-moving domain; verify recency before relying on time-sensitive claims."
        } else null

        val isDup = doc.duplicateOfDocId != null
        val docContradictions = contradictions.count { it.docIdA == doc.docId || it.docIdB == doc.docId }
        val hasValidChunks = chunks.isNotEmpty() && chunks.all { it.docId == doc.docId && it.content.isNotBlank() }
        val citationIntegrityOk = hasValidChunks && doc.source.isNotBlank() && doc.title.isNotBlank()
        val ingestionQuality = doc.qualityScore.coerceIn(0f, 1f)
        val reliability = doc.reliabilityTier.weight.coerceIn(0.1f, 1.0f)

        var overall = (reliability * 0.35f) +
            (ingestionQuality * 0.25f) +
            (completeness * 0.20f) +
            (if (citationIntegrityOk) 0.20f else 0.05f)
        if (isDup) overall -= 0.15f
        if (docContradictions > 0) overall -= 0.12f
        overall = overall.coerceIn(0.05f, 1.0f)

        val checks = listOf(
            QualityCheckItem(
                name = "Source Reliability",
                passed = reliability >= 0.55f,
                score = reliability,
                detail = "Tier: ${doc.reliabilityTier.label} (${(reliability * 100).toInt()}%)"
            ),
            QualityCheckItem(
                name = "Metadata Completeness",
                passed = missingMeta.isEmpty(),
                score = completeness,
                detail = if (missingMeta.isEmpty()) "All core fields present" else "Missing: ${missingMeta.joinToString(", ")}"
            ),
            QualityCheckItem(
                name = "Recency & Revalidation",
                passed = !needsRevalidation,
                score = if (needsRevalidation) 0.6f else 1.0f,
                detail = revalidationReason ?: (pubYear?.let { "Dated $it (no automatic falsity assumed)" } ?: "Undated reference"),
                needsRevalidation = needsRevalidation || (doc.publicationDate.isNullOrBlank() && isFastMoving)
            ),
            QualityCheckItem(
                name = "Duplicate Check",
                passed = !isDup,
                score = if (isDup) 0.4f else 1.0f,
                detail = if (isDup) "Duplicate of ${doc.duplicateOfDocId}" else "Unique document"
            ),
            QualityCheckItem(
                name = "Citation Integrity",
                passed = citationIntegrityOk,
                score = if (citationIntegrityOk) 1.0f else 0.3f,
                detail = if (citationIntegrityOk) "${chunks.size} chunk(s) linked to source '${doc.source}'" else "Missing chunks or source attribution"
            ),
            QualityCheckItem(
                name = "Contradictions",
                passed = docContradictions == 0,
                score = if (docContradictions == 0) 1.0f else 0.5f,
                detail = if (docContradictions == 0) "No conflicts detected" else "$docContradictions potential conflict(s) flagged"
            )
        )

        return KnowledgeDocumentQualityReport(
            docId = doc.docId,
            title = doc.title,
            overallScore = overall,
            sourceReliabilityScore = reliability,
            recencyAgeYears = ageYears,
            completenessScore = completeness,
            isDuplicate = isDup,
            contradictionCount = docContradictions,
            missingMetadataFields = missingMeta,
            citationIntegrityOk = citationIntegrityOk,
            ingestionQualityScore = ingestionQuality,
            needsRevalidation = needsRevalidation || (doc.publicationDate.isNullOrBlank() && isFastMoving),
            revalidationReason = revalidationReason,
            checks = checks
        )
    }
}
