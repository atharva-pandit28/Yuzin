package com.example.domain.knowledge.rag

import com.example.domain.knowledge.SemanticKnowledgeRetriever.LibraryRetrievalMatch
import java.util.Calendar
import java.util.Locale

data class CitationValidationResult(
    val validatedCitations: List<StructuredKnowledgeCitation>,
    val rejectedFabricatedReferences: List<String> = emptyList()
)

/**
 * Phase 26 Multi-Document Reasoning, Conflict Detection & Citation Verification Engine.
 * - Clusters retrieved chunks by distinct document (`docId`).
 * - Detects polarity & numeric/date contradictions across retrieved documents.
 * - Flags outdated or low-reliability source metadata honestly.
 * - Separates verified facts, interpretations/conflicts, and missing/unsupported aspects.
 * - Validates every emitted citation against retrieved chunks so fabricated sources are stripped.
 */
object MultiDocumentReasoningEngine {

    private val NEGATION_PAIRS: List<Pair<Regex, Regex>> = listOf(
        Regex("""\b(?:is|are)\s+safe\b""") to Regex("""\b(?:is|are)\s+not\s+safe|\bunsafe\b"""),
        Regex("""\brecommended\b""") to Regex("""\bnot\s+recommended|\bavoid\b|\bcontraindicated\b"""),
        Regex("""\bincreases?\b""") to Regex("""\bdecreases?\b|\breduces?\b"""),
        Regex("""\bcauses?\b""") to Regex("""\bdoes\s+not\s+cause\b"""),
        Regex("""\bmandatory\b|\brequired\b""") to Regex("""\boptional\b|\bnot\s+required\b"""),
        Regex("""\bapproved\b|\bpermitted\b""") to Regex("""\bbanned\b|\bprohibited\b|\bnot\s+approved\b"""),
        Regex("""\bpossible\b|\bfeasible\b""") to Regex("""\bimpossible\b|\bnot\s+possible\b|\binfeasible\b"""),
        Regex("""\bsupports?\b""") to Regex("""\bcontradicts?\b|\brefutes?\b|\bdoes\s+not\s+support\b""")
    )

    private val NUMBER_UNIT_REGEX = Regex(
        """\b(\d+(?:\.\d+)?)\s*(%|percent|°c|celsius|kelvin|km|m|kg|mg|gb|mb|ms|hours?|hrs?|days?|years?|million|billion|crore|lakhs?)\b""",
        RegexOption.IGNORE_CASE
    )

    private val YEAR_REGEX = Regex("""\b(18\d{2}|19\d{2}|20[0-3]\d)\b""")

    private val NON_CONFLICT_STOP = setOf(
        "the", "and", "for", "with", "that", "this", "from", "into", "about", "what",
        "are", "was", "were", "have", "has", "been", "being", "their", "there", "which"
    )

    fun synthesize(
        query: String,
        subQueries: List<String>,
        matches: List<LibraryRetrievalMatch>,
        isTimeSensitiveQuery: Boolean = false,
        currentYear: Int = Calendar.getInstance().get(Calendar.YEAR)
    ): KnowledgeReasoningReport {
        if (matches.isEmpty()) {
            return KnowledgeReasoningReport(
                sufficiency = EvidenceSufficiency.INSUFFICIENT_OR_EMPTY,
                calibratedConfidence = 0f,
                uniqueDocumentCount = 0,
                supportingFacts = emptyList(),
                contradictions = emptyList(),
                outdatedWarnings = emptyList(),
                unsupportedOrMissingAspects = subQueries.ifEmpty { listOf(query) },
                structuredCitations = emptyList(),
                synthesisSummary = "No approved Knowledge Library passages matched this query."
            )
        }

        val citations = matches.map { match ->
            val chunk = match.chunk
            StructuredKnowledgeCitation(
                citationId = chunk.chunkId,
                docId = chunk.docId,
                chunkId = chunk.chunkId,
                documentTitle = chunk.documentTitle,
                sectionTitle = chunk.sectionTitle,
                sourceLabel = chunk.sourceLabel,
                authorOrPublisher = chunk.authorOrPublisher,
                publicationDate = chunk.publicationDate,
                domainTitle = chunk.domainTitle,
                language = chunk.language,
                pageOrSectionRef = chunk.sectionTitle.takeIf { it.isNotBlank() },
                snippetExcerpt = chunk.content.take(260),
                relevanceScore = match.score,
                attributionLine = match.attributionLine,
                isValidatedAgainstRetrievedChunks = true
            )
        }

        val docsById = matches.groupBy { it.chunk.docId }
        val uniqueDocCount = docsById.size
        val contradictions = detectContradictionsAcrossDocuments(matches)

        val outdatedWarnings = mutableListOf<String>()
        matches.forEach { m ->
            val year = YEAR_REGEX.find(m.chunk.publicationDate.orEmpty())?.value?.toIntOrNull()
            if (year != null) {
                val age = (currentYear - year).coerceAtLeast(0)
                val fastMoving = m.chunk.domainTitle in setOf(
                    "Current Affairs", "Medicine & Health Education", "Computer Science & Programming",
                    "Cybersecurity", "Business & Economics"
                ) || isTimeSensitiveQuery
                if (fastMoving && age >= 5) {
                    outdatedWarnings.add("Source '${m.chunk.documentTitle}' is dated $year (${age}y old) for a time-sensitive topic.")
                }
            }
            if (m.chunk.reliabilityScore < 0.55f) {
                outdatedWarnings.add("Source '${m.chunk.documentTitle}' has lower reliability score (${(m.chunk.reliabilityScore * 100).toInt()}%).")
            }
        }

        val missingAspects = mutableListOf<String>()
        if (subQueries.size >= 2) {
            for (sq in subQueries) {
                val sqTokens = sq.lowercase(Locale.ROOT)
                    .split(Regex("""[^a-z0-9\u0900-\u097F]+"""))
                    .filter { it.length >= 3 && it !in NON_CONFLICT_STOP }
                if (sqTokens.isNotEmpty()) {
                    val covered = matches.any { m ->
                        val text = "${m.chunk.documentTitle} ${m.chunk.sectionTitle} ${m.chunk.content}".lowercase(Locale.ROOT)
                        sqTokens.any { tok -> text.contains(tok) }
                    }
                    if (!covered) {
                        missingAspects.add("No approved passage found for sub-topic: '$sq'")
                    }
                }
            }
        }
        if (isTimeSensitiveQuery) {
            missingAspects.add("Static approved documents alone cannot confirm real-time/live developments.")
        }

        val topScore = matches.maxOf { it.score }
        val avgReliability = matches.map { it.chunk.reliabilityScore }.average().toFloat()

        val sufficiency = when {
            contradictions.isNotEmpty() -> EvidenceSufficiency.CONFLICTING_SOURCES
            missingAspects.isNotEmpty() || outdatedWarnings.isNotEmpty() -> EvidenceSufficiency.PARTIAL_OR_CAVEATED
            uniqueDocCount >= 2 && topScore >= 0.018f -> EvidenceSufficiency.SUFFICIENT_MULTI_DOC
            else -> EvidenceSufficiency.SUFFICIENT_SINGLE_DOC
        }

        var confidence = (0.48f + minOf(topScore * 4.5f, 0.25f) + (avgReliability * 0.20f) + if (uniqueDocCount >= 2) 0.08f else 0f)
        if (contradictions.isNotEmpty()) confidence -= 0.22f
        if (outdatedWarnings.isNotEmpty()) confidence -= 0.12f
        if (missingAspects.isNotEmpty()) confidence -= 0.14f
        confidence = confidence.coerceIn(0.15f, 0.96f)

        val supportingFacts = matches.take(5).map { m ->
            val firstSentence = m.chunk.content
                .split(Regex("""(?<=[.!?।])\s+"""))
                .firstOrNull { it.isNotBlank() }
                ?.take(220)
                ?: m.chunk.content.take(220)
            "[${m.chunk.sourceLabel}] $firstSentence"
        }

        val summary = buildString {
            append("Synthesized across $uniqueDocCount approved document(s) (${matches.size} passage(s)): ${sufficiency.label}.")
            if (contradictions.isNotEmpty()) {
                append(" Detected ${contradictions.size} potential source disagreement(s).")
            }
            if (outdatedWarnings.isNotEmpty()) {
                append(" Includes ${outdatedWarnings.size} freshness/reliability caveat(s).")
            }
            if (missingAspects.isNotEmpty()) {
                append(" ${missingAspects.size} aspect(s) lack full library coverage.")
            }
        }

        return KnowledgeReasoningReport(
            sufficiency = sufficiency,
            calibratedConfidence = confidence,
            uniqueDocumentCount = uniqueDocCount,
            supportingFacts = supportingFacts,
            contradictions = contradictions,
            outdatedWarnings = outdatedWarnings.distinct(),
            unsupportedOrMissingAspects = missingAspects.distinct(),
            structuredCitations = citations,
            synthesisSummary = summary
        )
    }

    fun detectContradictionsAcrossDocuments(matches: List<LibraryRetrievalMatch>): List<SourceContradiction> {
        if (matches.size < 2) return emptyList()
        val found = mutableListOf<SourceContradiction>()
        val seenPairs = mutableSetOf<String>()

        for (i in 0 until matches.size) {
            for (j in i + 1 until matches.size) {
                val a = matches[i].chunk
                val b = matches[j].chunk
                if (a.docId == b.docId) continue
                val pairKey = listOf(a.docId, b.docId).sorted().joinToString("|")
                if (pairKey in seenPairs) continue

                val tokensA = meaningfulTokens("${a.sectionTitle} ${a.content}")
                val tokensB = meaningfulTokens("${b.sectionTitle} ${b.content}")
                val shared = tokensA.intersect(tokensB)
                if (shared.size < 2) continue

                val lowerA = a.content.lowercase(Locale.ROOT)
                val lowerB = b.content.lowercase(Locale.ROOT)

                // 1. Polarity / Negation opposition check
                var detectedType: String? = null
                for ((pos, neg) in NEGATION_PAIRS) {
                    val aPos = pos.containsMatchIn(lowerA)
                    val aNeg = neg.containsMatchIn(lowerA)
                    val bPos = pos.containsMatchIn(lowerB)
                    val bNeg = neg.containsMatchIn(lowerB)
                    if ((aPos && bNeg) || (aNeg && bPos)) {
                        detectedType = "POLARITY_CONFLICT"
                        break
                    }
                }

                // 2. Quantitative / Unit value disagreement check on shared subject
                if (detectedType == null) {
                    val valsA = extractUnitQuantities(lowerA)
                    val valsB = extractUnitQuantities(lowerB)
                    for ((unit, numA) in valsA) {
                        val numB = valsB[unit] ?: continue
                        val diff = kotlin.math.abs(numA - numB)
                        val rel = if (maxOf(numA, numB) > 0.0) diff / maxOf(numA, numB) else 0.0
                        if (diff > 0.01 && rel >= 0.05) {
                            detectedType = "NUMERIC_DISAGREEMENT ($unit: $numA vs $numB)"
                            break
                        }
                    }
                }

                // 3. Explicit year mismatch if both cite "established/founded/discovered/released in YEAR"
                if (detectedType == null && (lowerA.contains("year") || lowerA.contains("in ") || lowerB.contains("in "))) {
                    val yearsA = YEAR_REGEX.findAll(lowerA).map { it.value }.toSet()
                    val yearsB = YEAR_REGEX.findAll(lowerB).map { it.value }.toSet()
                    if (yearsA.size == 1 && yearsB.size == 1 && yearsA != yearsB && shared.size >= 3) {
                        detectedType = "DATE_DISCREPANCY (${yearsA.first()} vs ${yearsB.first()})"
                    }
                }

                if (detectedType != null) {
                    seenPairs.add(pairKey)
                    found.add(
                        SourceContradiction(
                            topicHint = shared.take(4).joinToString(", "),
                            sourceA = "${a.documentTitle} (${a.sourceLabel})",
                            docIdA = a.docId,
                            claimA = a.content.take(160),
                            sourceB = "${b.documentTitle} (${b.sourceLabel})",
                            docIdB = b.docId,
                            claimB = b.content.take(160),
                            contradictionType = detectedType
                        )
                    )
                }
            }
        }
        return found
    }

    /**
     * Post-generation verification: validates any citation strings in an AI reply against
     * the exact retrieved [StructuredKnowledgeCitation] set and rejects invented/unretrieved labels.
     */
    fun validateCitationsInReply(
        replyText: String,
        retrievedCitations: List<StructuredKnowledgeCitation>
    ): CitationValidationResult {
        val validSourcesLower = retrievedCitations.flatMap { c ->
            listOf(c.sourceLabel, c.documentTitle, c.sectionTitle, c.docId, c.chunkId)
        }.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.toSet()

        val citedTags = Regex("""\[(?:Source|Doc|Ref):\s*([^\]]+)\]""", RegexOption.IGNORE_CASE)
            .findAll(replyText)
            .map { it.groupValues[1].trim() }
            .toList()

        val fabricated = mutableListOf<String>()
        for (tag in citedTags) {
            val tagLower = tag.lowercase(Locale.ROOT)
            val grounded = validSourcesLower.any { v -> tagLower.contains(v) || v.contains(tagLower) }
            if (!grounded) {
                fabricated.add(tag)
            }
        }

        // Only emit citations that genuinely came from retrieved approved chunks
        val strictlyValidated = retrievedCitations.filter { it.isValidatedAgainstRetrievedChunks }
        return CitationValidationResult(
            validatedCitations = strictlyValidated,
            rejectedFabricatedReferences = fabricated.distinct()
        )
    }

    private fun extractUnitQuantities(lower: String): Map<String, Double> {
        val map = mutableMapOf<String, Double>()
        for (m in NUMBER_UNIT_REGEX.findAll(lower)) {
            val num = m.groupValues[1].toDoubleOrNull() ?: continue
            val unit = normalizeUnit(m.groupValues[2].lowercase(Locale.ROOT))
            map.putIfAbsent(unit, num)
        }
        return map
    }

    private fun normalizeUnit(u: String): String = when {
        u == "%" || u == "percent" -> "percent"
        u == "°c" || u == "celsius" -> "celsius"
        u.startsWith("hour") || u.startsWith("hr") -> "hours"
        u.startsWith("day") -> "days"
        u.startsWith("year") -> "years"
        else -> u
    }

    private fun meaningfulTokens(text: String): Set<String> {
        return text.lowercase(Locale.ROOT)
            .split(Regex("""[^a-z0-9\u0900-\u097F]+"""))
            .filter { it.length >= 4 && it !in NON_CONFLICT_STOP }
            .toSet()
    }
}
