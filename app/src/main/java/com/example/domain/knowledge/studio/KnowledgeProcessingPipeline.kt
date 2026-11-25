package com.example.domain.knowledge.studio

import com.example.domain.knowledge.KnowledgeDomain
import com.example.domain.knowledge.SemanticKnowledgeRetriever
import com.example.domain.knowledge.UniversalKnowledgeEngine
import com.example.domain.memory.MemoryPrivacyFilter
import com.example.domain.research.SourceAuthorityTier
import com.example.domain.training.KnowledgeLabBridge
import com.example.domain.training.PrivacyClassification
import com.example.domain.training.TrainingSecurityPolicy
import java.util.Calendar
import java.util.Locale
import kotlin.math.min

data class ProcessedKnowledgeDraft(
    val cleanedText: String,
    val detectedLanguage: String,
    val normalizedHashSha256: String,
    val domainTitle: String,
    val mappedKnowledgeDomain: KnowledgeDomain,
    val topic: String,
    val reliabilityTier: SourceReliabilityTier,
    val qualityScore: Float,
    val duplicateOfDocId: String?,
    val duplicateSimilarity: Float,
    val validationIssues: List<QualityValidationIssue>,
    val chunks: List<KnowledgeChunkRecord>,
    val stageLog: Map<PipelineStage, String>,
    val trainingExportEligible: Boolean
)

/**
 * Phase 25 12-Stage Knowledge Processing Pipeline:
 * Normalization -> Cleaning -> Language Detection -> Metadata Enrichment -> Deduplication
 * -> Semantic Chunking -> Domain Classification -> Quality & Trust Validation.
 */
object KnowledgeProcessingPipeline {

    val STUDIO_DOMAINS: List<String> = listOf(
        "Science & Physics",
        "Mathematics",
        "Technology & Engineering",
        "Computer Science & Programming",
        "Cybersecurity",
        "History & Geography",
        "Business & Economics",
        "Medicine & Health Education",
        "Sports",
        "Current Affairs",
        "Education",
        "Literature",
        "General Knowledge"
    )

    private val HINGLISH_HINT_TOKENS = setOf(
        "kya", "hai", "hain", "kaise", "kyun", "kyunki", "aur", "nahi", "nahin",
        "mein", "par", "liye", "samjhao", "batao", "bharat", "samvidhan", "vigyan",
        "seekho", "padhai", "kaam", "karna", "hota", "hoti"
    )

    private val STOP_WORDS = setOf(
        "the", "and", "for", "with", "that", "this", "from", "into", "about", "what",
        "when", "where", "which", "while", "have", "has", "had", "are", "was", "were",
        "will", "would", "could", "should", "can", "may", "might", "also", "more",
        "than", "then", "they", "their", "there", "these", "those", "such", "some",
        "kya", "hai", "hain", "aur", "mein", "par", "kaise", "kyun", "batao",
        "क्या", "है", "हैं", "और", "में", "पर", "कैसे", "क्यों"
    )

    fun cleanText(rawText: String): Pair<String, Float> {
        if (rawText.isBlank()) return "" to 0f
        val withoutControl = buildString(rawText.length) {
            for (ch in rawText) {
                when {
                    ch == '\n' || ch == '\t' -> append(ch)
                    ch == '\r' -> Unit
                    ch.code in 0x00..0x1F || ch.code == 0x7F -> Unit
                    else -> append(ch)
                }
            }
        }
        val lines = withoutControl.lines().mapNotNull { line ->
            val trimmed = line.replace(Regex("""[ \t]+"""), " ").trim()
            when {
                trimmed.isBlank() -> ""
                trimmed.matches(Regex("""(?i)^page\s+\d+(\s+of\s+\d+)?$""")) -> null
                trimmed.matches(Regex("""^[-_=*]{3,}$""")) -> null
                else -> trimmed
            }
        }
        val normalized = lines.joinToString("\n")
            .replace(Regex("""\n{3,}"""), "\n\n")
            .trim()

        if (normalized.isBlank()) return "" to 0f

        val totalChars = normalized.count { !it.isWhitespace() }.coerceAtLeast(1)
        val readableChars = normalized.count {
            it.isLetterOrDigit() || it in '\u0900'..'\u097F' || it in ".,:;!?()-/+'\"%[]{}"
        }
        val printableRatio = readableChars.toFloat() / totalChars.toFloat()
        val words = normalized.split(Regex("""\s+""")).filter { w -> w.any { it.isLetterOrDigit() } }
        val wordFactor = (words.size / 18f).coerceIn(0f, 1f)
        val quality = ((printableRatio * 0.65f) + (wordFactor * 0.35f)).coerceIn(0f, 1f)
        return normalized to quality
    }

    fun detectLanguage(text: String): String {
        val sample = text.take(4000)
        val devanagariCount = sample.count { it in '\u0900'..'\u097F' }
        val latinCount = sample.count { it in 'a'..'z' || it in 'A'..'Z' }
        if (devanagariCount >= 8 && devanagariCount * 3 >= latinCount) {
            return "Hindi"
        }
        val tokens = sample.lowercase(Locale.ROOT)
            .split(Regex("""[^a-z]+"""))
            .filter { it.length >= 2 }
        val hinglishHits = tokens.count { it in HINGLISH_HINT_TOKENS }
        if (hinglishHits >= 2 || (tokens.size >= 8 && hinglishHits.toFloat() / tokens.size.toFloat() >= 0.08f)) {
            return "Hinglish"
        }
        return "English"
    }

    fun classifyDomainAndTopic(
        cleanedText: String,
        title: String,
        domainOverride: String?,
        topicOverride: String?
    ): Triple<String, KnowledgeDomain, String> {
        val combined = "$title\n${cleanedText.take(2500)}".lowercase(Locale.ROOT)

        val explicitOverride = domainOverride?.trim()?.takeIf { it.isNotBlank() && !it.equals("Auto", true) }
        val inferredDomainTitle = explicitOverride ?: when {
            listOf("cybersecurity", "zero trust", "encryption", "vulnerability", "firewall", "malware", "owasp", "ransomware", "phishing", "साइबर").any { combined.contains(it) } ->
                "Cybersecurity"
            listOf("cricket", "ipl", "world cup", "football", "olympic", "tennis", "badminton", "tournament", "batting", "bowling", "match score").any { combined.contains(it) } ->
                "Sports"
            listOf("breaking news", "parliament passed", "summit 20", "election", "policy update", "current affairs", "gdp growth", "budget 20").any { combined.contains(it) } ->
                "Current Affairs"
            listOf("calculus", "algebra", "geometry", "bayes", "probability", "theorem", "matrix", "statistics", "differential equation", "गणित").any { combined.contains(it) } ->
                "Mathematics"
            listOf("quantum", "physics", "thermodynamics", "relativity", "photon", "chemistry", "molecule", "biology", "astronomy", "genome", "dna").any { combined.contains(it) } ->
                "Science & Physics"
            listOf("kotlin", "python", "java", "algorithm", "compiler", "database", "coroutine", "software architecture", "api", "programming", "artificial intelligence", "neural network").any { combined.contains(it) } ->
                "Computer Science & Programming"
            listOf("semiconductor", "transistor", "turbine", "civil engineering", "robotics", "mechanical", "aerospace", "battery").any { combined.contains(it) } ->
                "Technology & Engineering"
            listOf("vaccine", "clinical", "symptom", "anatomy", "insulin", "hypertension", "cardiac", "medical", "nutrition", "health").any { combined.contains(it) } ->
                "Medicine & Health Education"
            listOf("inflation", "central bank", "economics", "startup", "unit economics", "revenue", "finance", "monetary policy", "supply and demand").any { combined.contains(it) } ->
                "Business & Economics"
            listOf("empire", "dynasty", "treaty", "constitution", "revolution", "civilization", "geography", "continent", "river", "monsoon", "इतिहास").any { combined.contains(it) } ->
                "History & Geography"
            listOf("pedagogy", "curriculum", "spaced repetition", "exam", "classroom", "syllabus", "learning method").any { combined.contains(it) } ->
                "Education"
            listOf("novel", "poetry", "shakespeare", "metaphor", "sanskrit", "grammar", "literature", "essay").any { combined.contains(it) } ->
                "Literature"
            else -> "General Knowledge"
        }

        val mappedKnowledgeDomain = mapTitleToKnowledgeDomain(inferredDomainTitle, combined)
        val inferredTopic = topicOverride?.trim()?.takeIf { it.isNotBlank() }
            ?: title.trim().take(72).ifBlank { mappedKnowledgeDomain.title }

        return Triple(inferredDomainTitle, mappedKnowledgeDomain, inferredTopic)
    }

    fun mapTitleToKnowledgeDomain(domainTitle: String, textHintLower: String = ""): KnowledgeDomain {
        val clean = domainTitle.trim().lowercase(Locale.ROOT)
        return when {
            clean.contains("cyber") || clean.contains("computer") || clean.contains("program") -> KnowledgeDomain.CS_PROGRAMMING
            clean.contains("math") -> KnowledgeDomain.MATHEMATICS_STATISTICS
            clean.contains("tech") || clean.contains("engineer") -> KnowledgeDomain.ENGINEERING_TECHNOLOGY
            clean.contains("med") || clean.contains("health") -> KnowledgeDomain.MEDICINE_HEALTH_EDUCATION
            clean.contains("bus") || clean.contains("econ") -> KnowledgeDomain.ECONOMICS_FINANCE
            clean.contains("sport") || clean.contains("practical") -> KnowledgeDomain.EVERYDAY_PRACTICAL
            clean.contains("current") || clean.contains("world") || clean.contains("geo") -> KnowledgeDomain.GEOGRAPHY_WORLD_AFFAIRS
            clean.contains("history") -> KnowledgeDomain.HISTORY_CIVILIZATIONS
            clean.contains("edu") -> KnowledgeDomain.EDUCATION_ACADEMIC
            clean.contains("lit") -> KnowledgeDomain.LITERATURE_LANGUAGE_CULTURE
            clean.contains("general") -> UniversalKnowledgeEngine.detectDomain(textHintLower.ifBlank { domainTitle })
            else -> KnowledgeLabBridge.mapToKnowledgeDomain(domainTitle)
        }
    }

    fun inferSourceReliabilityTier(
        source: String,
        provenance: String,
        authorOrPublisher: String?
    ): SourceReliabilityTier {
        val combined = "$source $provenance ${authorOrPublisher.orEmpty()}".lowercase(Locale.ROOT)
        val domainHint = Regex("""([a-z0-9\-]+\.[a-z]{2,}(?:\.[a-z]{2,})?)""").find(combined)?.groupValues?.get(1).orEmpty()
        if (domainHint.isNotBlank()) {
            return when (SourceAuthorityTier.classify(domainHint, combined)) {
                SourceAuthorityTier.PRIMARY_OFFICIAL -> SourceReliabilityTier.PRIMARY_OFFICIAL
                SourceAuthorityTier.PEER_REVIEWED_ACADEMIC -> SourceReliabilityTier.PEER_REVIEWED
                SourceAuthorityTier.ESTABLISHED_INSTITUTION_NEWS -> SourceReliabilityTier.INSTITUTIONAL
                SourceAuthorityTier.REFERENCE_ENCYCLOPEDIA -> SourceReliabilityTier.CURATED_REFERENCE
                else -> SourceReliabilityTier.USER_VERIFIED
            }
        }
        return when {
            listOf("who", "nasa", "isro", "gov", "official", "court", "parliament", "rbi", "nih", "cdc").any { combined.contains(it) } ->
                SourceReliabilityTier.PRIMARY_OFFICIAL
            listOf("ieee", "nature", "lancet", "arxiv", "pubmed", "journal", "peer-reviewed", "textbook", "openstax", "university").any { combined.contains(it) } ->
                SourceReliabilityTier.PEER_REVIEWED
            listOf("docs", "documentation", "rfc", "britannica", "manual", "specification").any { combined.contains(it) } ->
                SourceReliabilityTier.CURATED_REFERENCE
            combined.isNotBlank() && !combined.contains("unknown") && !combined.contains("unspecified") ->
                SourceReliabilityTier.USER_VERIFIED
            else -> SourceReliabilityTier.UNVERIFIED
        }
    }

    fun computeShingles(text: String): Set<Int> {
        val tokens = text.lowercase(Locale.ROOT)
            .split(Regex("""[^a-z0-9\u0900-\u097F]+"""))
            .filter { it.length >= 2 }
        if (tokens.isEmpty()) return emptySet()
        if (tokens.size < 4) return tokens.map { it.hashCode() }.toSet()
        val shingles = HashSet<Int>(tokens.size)
        for (i in 0..(tokens.size - 4)) {
            shingles.add("${tokens[i]} ${tokens[i + 1]} ${tokens[i + 2]} ${tokens[i + 3]}".hashCode())
        }
        return shingles
    }

    fun jaccardSimilarity(a: Set<Int>, b: Set<Int>): Float {
        if (a.isEmpty() || b.isEmpty()) return 0f
        var intersection = 0
        val (small, large) = if (a.size <= b.size) a to b else b to a
        for (item in small) {
            if (item in large) intersection++
        }
        val union = a.size + b.size - intersection
        return if (union <= 0) 0f else intersection.toFloat() / union.toFloat()
    }

    fun chunkSemantically(
        docId: String,
        ownerId: String,
        datasetId: String,
        datasetVersion: String,
        sections: List<ExtractedStructuredSection>,
        cleanedText: String,
        docTitle: String,
        domainTitle: String,
        mappedDomain: KnowledgeDomain,
        language: String,
        sourceLabel: String,
        authorOrPublisher: String?,
        publicationDate: String?,
        importDateMillis: Long,
        confidenceScore: Float,
        reliabilityScore: Float,
        nowMillis: Long,
        targetChars: Int = 650,
        overlapChars: Int = 90
    ): List<KnowledgeChunkRecord> {
        val sourceSections = if (sections.isNotEmpty()) {
            sections
        } else {
            listOf(ExtractedStructuredSection(docTitle, cleanedText))
        }

        val chunks = mutableListOf<KnowledgeChunkRecord>()
        val seenChunkHashes = mutableSetOf<String>()
        var ordinal = 0

        for (sec in sourceSections) {
            val cleanSectionBody = cleanText(sec.body).first
            if (cleanSectionBody.isBlank()) continue

            val segments = splitIntoSentenceBoundedSegments(cleanSectionBody, targetChars, overlapChars)
            for (seg in segments) {
                val hash = TrainingSecurityPolicy.computeSha256Hex(seg.lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ").trim())
                if (!seenChunkHashes.add(hash)) continue
                val keywords = extractKeywords(sec.heading + "\n" + seg, limit = 10)
                val chunkId = "${docId}_c${ordinal}"
                chunks.add(
                    KnowledgeChunkRecord(
                        chunkId = chunkId,
                        docId = docId,
                        ownerId = ownerId,
                        datasetId = datasetId,
                        datasetVersion = datasetVersion,
                        ordinal = ordinal,
                        sectionTitle = sec.heading.take(120).ifBlank { docTitle.take(120) },
                        content = seg,
                        contentHashSha256 = hash,
                        domainTitle = domainTitle,
                        mappedKnowledgeDomain = mappedDomain,
                        language = language,
                        sourceLabel = sourceLabel,
                        authorOrPublisher = authorOrPublisher,
                        publicationDate = publicationDate,
                        importDateMillis = importDateMillis,
                        keywords = keywords,
                        confidenceScore = confidenceScore,
                        reliabilityScore = reliabilityScore,
                        approvalStatus = KnowledgeApprovalStatus.PENDING_APPROVAL,
                        isPublishedToIndex = false,
                        createdAt = nowMillis,
                        updatedAt = nowMillis
                    )
                )
                ordinal++
            }
        }
        return chunks
    }

    private fun splitIntoSentenceBoundedSegments(
        text: String,
        targetChars: Int,
        overlapChars: Int
    ): List<String> {
        if (text.length <= targetChars) return listOf(text.trim())
        val sentences = text.split(Regex("""(?<=[.!?।])\s+|\n+"""))
            .map { it.trim() }
            .filter { it.isNotBlank() }

        val result = mutableListOf<String>()
        val current = StringBuilder()
        for (sentence in sentences) {
            if (sentence.length > targetChars) {
                if (current.isNotBlank()) {
                    result.add(current.toString().trim())
                    current.clear()
                }
                var idx = 0
                while (idx < sentence.length) {
                    val end = min(sentence.length, idx + targetChars)
                    result.add(sentence.substring(idx, end).trim())
                    if (end >= sentence.length) break
                    idx = (end - overlapChars).coerceAtLeast(idx + 1)
                }
                continue
            }

            if (current.length + sentence.length + 1 > targetChars && current.isNotBlank()) {
                val flushed = current.toString().trim()
                result.add(flushed)
                current.clear()
                val tail = flushed.takeLast(overlapChars).substringAfter(' ', "")
                if (tail.isNotBlank()) {
                    current.append(tail).append(' ')
                }
            }
            if (current.isNotEmpty() && !current.endsWith(' ')) current.append(' ')
            current.append(sentence)
        }
        if (current.isNotBlank()) {
            result.add(current.toString().trim())
        }
        return result.filter { it.isNotBlank() }
    }

    fun extractKeywords(text: String, limit: Int = 10): List<String> {
        val freq = LinkedHashMap<String, Int>()
        text.lowercase(Locale.ROOT)
            .split(Regex("""[^a-z0-9\u0900-\u097F\-]+"""))
            .filter { it.length >= 3 && it !in STOP_WORDS && !it.all(Char::isDigit) }
            .forEach { token ->
                freq[token] = (freq[token] ?: 0) + 1
            }
        return freq.entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }
    }

    fun processExtractedDocument(
        docId: String,
        ownerId: String,
        datasetId: String,
        datasetVersion: String,
        extraction: DocumentExtractionResult,
        metadata: DocumentImportMetadataInput,
        existingDocsForOwner: List<KnowledgeDocumentRecord>,
        existingApprovedChunks: List<KnowledgeChunkRecord>,
        nowMillis: Long = System.currentTimeMillis()
    ): ProcessedKnowledgeDraft {
        val stageLog = linkedMapOf<PipelineStage, String>()
        stageLog[PipelineStage.DOCUMENT_ACQUISITION] = "COMPLETED (${extraction.fileSizeBytes} bytes)"
        stageLog[PipelineStage.FORMAT_DETECTION] = "COMPLETED (${extraction.detectedFormat?.name ?: "UNKNOWN"})"
        stageLog[PipelineStage.TEXT_EXTRACTION] = "COMPLETED (${extraction.rawExtractedText.length} chars)"

        // Stage 4: Content Cleaning
        val (cleanedText, textQuality) = cleanText(extraction.rawExtractedText)
        val issues = mutableListOf<QualityValidationIssue>()
        if (cleanedText.isBlank() || textQuality < 0.40f) {
            issues.add(
                QualityValidationIssue(
                    code = "LOW_QUALITY_EXTRACTED_TEXT",
                    severity = QualitySeverity.BLOCKING,
                    message = "Extracted text quality score (${(textQuality * 100).toInt()}%) is too low or unreadable."
                )
            )
            stageLog[PipelineStage.CONTENT_CLEANING] = "FAILED (Low quality text)"
        } else {
            stageLog[PipelineStage.CONTENT_CLEANING] = "COMPLETED (Quality ${(textQuality * 100).toInt()}%)"
        }

        // Stage 5: Language Detection
        val detectedLang = detectLanguage(cleanedText)
        stageLog[PipelineStage.LANGUAGE_DETECTION] = "COMPLETED ($detectedLang)"

        // Stage 6: Metadata Enrichment (never invent missing fields)
        val resolvedTitle = metadata.title?.trim()?.takeIf { it.isNotBlank() }
            ?: extraction.extractedTitle
            ?: extraction.fileName.substringBeforeLast('.').ifBlank { extraction.fileName }
        val resolvedAuthor = metadata.authorOrPublisher?.trim()?.takeIf { it.isNotBlank() }
            ?: extraction.extractedAuthor
        val resolvedDate = metadata.publicationDate?.trim()?.takeIf { it.isNotBlank() }
            ?: extraction.extractedDate
        val resolvedSource = metadata.source.trim().ifBlank { "User Imported (${extraction.fileName})" }
        val resolvedProvenance = metadata.provenance.trim().ifBlank { resolvedSource }
        val resolvedLicense = metadata.license.trim().ifBlank { "Unspecified" }
        stageLog[PipelineStage.METADATA_ENRICHMENT] = "COMPLETED ($resolvedTitle)"

        // Stage 7: Deduplication (exact hash + shingle overlap)
        val normalizedHash = TrainingSecurityPolicy.computeSha256Hex(
            cleanedText.lowercase(Locale.ROOT).replace(Regex("""\s+"""), " ")
        )
        val exactMatchDoc = existingDocsForOwner.firstOrNull {
            it.docId != docId &&
                (it.contentHashSha256 == extraction.contentHashSha256 || it.contentHashSha256 == normalizedHash)
        }
        var duplicateOfId: String? = exactMatchDoc?.docId
        var duplicateSimilarity = if (exactMatchDoc != null) 1.0f else 0f

        if (duplicateOfId == null && existingApprovedChunks.isNotEmpty() && cleanedText.isNotBlank()) {
            val incomingShingles = computeShingles(cleanedText.take(3000))
            val byDoc = existingApprovedChunks.groupBy { it.docId }
            for ((otherDocId, docChunks) in byDoc) {
                if (otherDocId == docId) continue
                val otherSample = docChunks.take(4).joinToString(" ") { it.content }
                val sim = jaccardSimilarity(incomingShingles, computeShingles(otherSample))
                if (sim > duplicateSimilarity) {
                    duplicateSimilarity = sim
                    if (sim >= 0.72f) duplicateOfId = otherDocId
                }
            }
        }
        if (duplicateSimilarity >= 0.96f) {
            issues.add(
                QualityValidationIssue(
                    code = "EXACT_OR_NEAR_DUPLICATE",
                    severity = QualitySeverity.BLOCKING,
                    message = "Duplicate content detected (${(duplicateSimilarity * 100).toInt()}% match with document $duplicateOfId)."
                )
            )
            stageLog[PipelineStage.DEDUPLICATION] = "BLOCKED (Duplicate of $duplicateOfId)"
        } else if (duplicateSimilarity >= 0.72f) {
            issues.add(
                QualityValidationIssue(
                    code = "PARTIAL_DUPLICATE_OVERLAP",
                    severity = QualitySeverity.WARNING,
                    message = "High similarity (${(duplicateSimilarity * 100).toInt()}%) with existing document $duplicateOfId."
                )
            )
            stageLog[PipelineStage.DEDUPLICATION] = "WARNING (${(duplicateSimilarity * 100).toInt()}% overlap)"
        } else {
            stageLog[PipelineStage.DEDUPLICATION] = "COMPLETED (Unique content)"
        }

        // Stage 9 (computed before chunk tagging so chunks inherit domain classification)
        val (domainTitle, mappedDomain, topic) = classifyDomainAndTopic(
            cleanedText = cleanedText,
            title = resolvedTitle,
            domainOverride = metadata.domainOverride,
            topicOverride = metadata.topicOverride
        )
        stageLog[PipelineStage.KNOWLEDGE_CLASSIFICATION] = "COMPLETED ($domainTitle -> ${mappedDomain.name})"

        // Stage 10 Quality & Trust checks
        val reliabilityTier = inferSourceReliabilityTier(resolvedSource, resolvedProvenance, resolvedAuthor)
        if (metadata.source.isBlank() || resolvedSource.startsWith("User Imported")) {
            issues.add(
                QualityValidationIssue(
                    code = "MISSING_PROVENANCE",
                    severity = QualitySeverity.WARNING,
                    message = "No explicit external source/publisher provided; treated with lower source reliability."
                )
            )
        }
        val licenseLower = resolvedLicense.lowercase(Locale.ROOT)
        if (licenseLower.contains("unspecified") || licenseLower.contains("unknown")) {
            issues.add(
                QualityValidationIssue(
                    code = "UNSPECIFIED_LICENSE",
                    severity = QualitySeverity.WARNING,
                    message = "License is unspecified; excluded from model training dataset export until verified."
                )
            )
        }
        val isRestrictedLicense = listOf("proprietary", "all rights reserved", "confidential", "restricted", "non-commercial", "-nc")
            .any { licenseLower.contains(it) }
        if (isRestrictedLicense) {
            issues.add(
                QualityValidationIssue(
                    code = "LICENSE_TRAINING_RESTRICTION",
                    severity = QualitySeverity.WARNING,
                    message = "License '$resolvedLicense' restricts commercial/model training export; allowed only for local private retrieval if approved."
                )
            )
        }

        // Check outdated information using extracted publication year where available
        val pubYear = Regex("""\b(19\d{2}|20[0-3]\d)\b""").find(resolvedDate.orEmpty())?.value?.toIntOrNull()
        val currentYear = Calendar.getInstance().apply { timeInMillis = nowMillis }.get(Calendar.YEAR)
        val timeSensitiveDomain = domainTitle in setOf("Current Affairs", "Cybersecurity", "Technology & Engineering", "Computer Science & Programming", "Medicine & Health Education", "Sports")
        if (pubYear != null && timeSensitiveDomain && (currentYear - pubYear) >= 4) {
            issues.add(
                QualityValidationIssue(
                    code = "OUTDATED_PUBLICATION_DATE",
                    severity = QualitySeverity.WARNING,
                    message = "Source dated $pubYear in fast-moving domain '$domainTitle' may contain outdated details."
                )
            )
        }

        // PII & Secrets check (never ingest credentials, private keys, or sensitive personal numbers)
        val hasPiiOrSecrets = MemoryPrivacyFilter.containsSensitiveData(cleanedText.take(40_000)) ||
            TrainingSecurityPolicy.redactSensitiveText(cleanedText.take(8000), 8000) != cleanedText.take(8000)
        if (hasPiiOrSecrets || metadata.privacyClassification == PrivacyClassification.RESTRICTED_PII_BLOCKED) {
            issues.add(
                QualityValidationIssue(
                    code = "PII_OR_SECRET_DETECTED",
                    severity = QualitySeverity.BLOCKING,
                    message = "Potential PII, private tokens, credentials, or keys detected; blocked from publishing."
                )
            )
        }

        // Contradiction check against approved library entries
        val contradictionHint = detectPotentialContradictions(cleanedText, existingApprovedChunks)
        if (contradictionHint != null) {
            issues.add(
                QualityValidationIssue(
                    code = "CONTRADICTORY_CLAIM_DETECTED",
                    severity = QualitySeverity.WARNING,
                    message = contradictionHint
                )
            )
        }

        // Unsupported absolute/medical cure claim heuristic
        if (domainTitle == "Medicine & Health Education" &&
            Regex("""(?i)\b(100%\s+guaranteed\s+cure|miracle\s+cure|replaces\s+all\s+doctors)\b""").containsMatchIn(cleanedText)
        ) {
            issues.add(
                QualityValidationIssue(
                    code = "UNSUPPORTED_MEDICAL_CLAIM",
                    severity = QualitySeverity.WARNING,
                    message = "Contains sweeping unsupported health claim language; requires cautious review."
                )
            )
        }

        val blockingCount = issues.count { it.severity == QualitySeverity.BLOCKING }
        val warningCount = issues.count { it.severity == QualitySeverity.WARNING }
        val qualityScore = when {
            blockingCount > 0 -> 0.15f
            else -> (textQuality * 0.50f + reliabilityTier.weight * 0.45f - (warningCount * 0.08f)).coerceIn(0.25f, 0.99f)
        }

        // Stage 8: Semantic Chunking
        val chunks = if (cleanedText.isNotBlank()) {
            chunkSemantically(
                docId = docId,
                ownerId = ownerId,
                datasetId = datasetId,
                datasetVersion = datasetVersion,
                sections = extraction.sections,
                cleanedText = cleanedText,
                docTitle = resolvedTitle,
                domainTitle = domainTitle,
                mappedDomain = mappedDomain,
                language = detectedLang,
                sourceLabel = resolvedSource,
                authorOrPublisher = resolvedAuthor,
                publicationDate = resolvedDate,
                importDateMillis = nowMillis,
                confidenceScore = qualityScore,
                reliabilityScore = reliabilityTier.weight,
                nowMillis = nowMillis
            )
        } else {
            emptyList()
        }

        stageLog[PipelineStage.SEMANTIC_CHUNKING] = "COMPLETED (${chunks.size} chunks)"
        stageLog[PipelineStage.QUALITY_VALIDATION] = if (blockingCount > 0) {
            "BLOCKED ($blockingCount blocking, $warningCount warnings)"
        } else {
            "COMPLETED (Score ${(qualityScore * 100).toInt()}%, $warningCount warnings)"
        }
        stageLog[PipelineStage.APPROVAL] = if (blockingCount > 0) "REJECTED" else "AWAITING_HUMAN_APPROVAL"
        stageLog[PipelineStage.INDEX_PUBLICATION] = "PENDING_APPROVAL"

        val exportEligible = blockingCount == 0 &&
            !isRestrictedLicense &&
            !licenseLower.contains("unspecified") &&
            (metadata.privacyClassification != PrivacyClassification.PRIVATE_OPT_IN_CONVERSATION || metadata.privateConversationOptInConfirmed) &&
            metadata.privacyClassification != PrivacyClassification.RESTRICTED_PII_BLOCKED

        return ProcessedKnowledgeDraft(
            cleanedText = cleanedText,
            detectedLanguage = detectedLang,
            normalizedHashSha256 = normalizedHash,
            domainTitle = domainTitle,
            mappedKnowledgeDomain = mappedDomain,
            topic = topic,
            reliabilityTier = reliabilityTier,
            qualityScore = qualityScore,
            duplicateOfDocId = duplicateOfId,
            duplicateSimilarity = duplicateSimilarity,
            validationIssues = issues,
            chunks = chunks,
            stageLog = stageLog,
            trainingExportEligible = exportEligible
        )
    }

    private fun detectPotentialContradictions(
        incomingText: String,
        approvedChunks: List<KnowledgeChunkRecord>
    ): String? {
        if (approvedChunks.isEmpty() || incomingText.isBlank()) return null
        val incomingSentences = incomingText.split(Regex("""(?<=[.!?।])\s+"""))
            .map { it.trim() }
            .filter { it.length in 25..240 }
            .take(12)

        for (sentence in incomingSentences) {
            val sLower = sentence.lowercase(Locale.ROOT)
            val sTokens = extractKeywords(sLower, 5).toSet()
            if (sTokens.size < 2) continue
            val sNegated = Regex("""\b(not|never|no|false|cannot|isn't|aren't|doesn't|n't)\b""").containsMatchIn(sLower)
            val sNumbers = Regex("""\b\d+(?:\.\d+)?%?\b""").findAll(sLower).map { it.value }.toSet()

            for (chunk in approvedChunks.take(120)) {
                val cLower = chunk.content.lowercase(Locale.ROOT)
                val cTokens = chunk.keywords.toSet()
                val overlap = sTokens.intersect(cTokens).size
                if (overlap < 2) continue

                val cNegated = Regex("""\b(not|never|no|false|cannot|isn't|aren't|doesn't|n't)\b""").containsMatchIn(cLower)
                val cNumbers = Regex("""\b\d+(?:\.\d+)?%?\b""").findAll(cLower).map { it.value }.toSet()

                if (sNegated != cNegated && overlap >= 3) {
                    return "Potential polarity contradiction with approved source '${chunk.sourceLabel}' on topic keywords (${sTokens.intersect(cTokens).joinToString()})."
                }
                if (sNumbers.isNotEmpty() && cNumbers.isNotEmpty() && sNumbers != cNumbers && overlap >= 3) {
                    return "Numeric figure mismatch (${sNumbers.first()} vs ${cNumbers.first()}) compared with approved source '${chunk.sourceLabel}'."
                }
            }
        }
        return null
    }
}
