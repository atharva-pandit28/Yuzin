package com.example.domain.research

import java.util.Locale

object EvidenceAndSynthesisEngine {

    private val positiveMarkers = Regex(
        """\b(supports?|confirms?|verified|shows?|demonstrates?|provides?|introduced|released|available|enables?|fixed)\b""",
        RegexOption.IGNORE_CASE
    )
    private val negativeMarkers = Regex(
        """\b(does not|do not|cannot|can't|disputed|contradicts?|refutes?|false|deprecated|removed|unavailable|no longer|however|contrary|not fixed)\b""",
        RegexOption.IGNORE_CASE
    )
    private val estimateMarkers = Regex(
        """\b(approximately|about|around|estimated?|roughly|projected|forecast|expected|likely|may|might)\b""",
        RegexOption.IGNORE_CASE
    )
    private val opinionMarkers = Regex(
        """\b(best|worst|prefer|recommended|subjective|opinion|argues?|believes?|feels?)\b""",
        RegexOption.IGNORE_CASE
    )
    private val promoMarkers = listOf("sponsored", "affiliate link", "paid partnership", "advertorial")
    private val citationPattern = Regex("""\[(\d+)]""")

    fun assessAndRank(
        rawEvidence: List<RetrievedSourceEvidence>,
        query: String,
        isTimeSensitive: Boolean,
        nowMillis: Long,
        maxTotalSources: Int = ResearchEngineBounds.MAX_TOTAL_SOURCES
    ): Pair<List<RetrievedSourceEvidence>, ResearchVerificationReport> {
        val seenKeys = mutableSetOf<String>()
        val scored = rawEvidence.mapNotNull { item ->
            val isKnowledgeUri = item.source.url.startsWith("knowledge://")
            if (!isKnowledgeUri && item.source.url.isNotBlank() &&
                !SourceEvaluationEngine.validateUrl(item.source.url, rejectPlaceholders = true)
            ) {
                return@mapNotNull null
            }
            val key = if (item.source.url.isNotBlank()) {
                item.source.url.trim().lowercase(Locale.ROOT)
            } else {
                "${item.source.title.lowercase(Locale.ROOT)}::${item.source.snippet.take(60).lowercase(Locale.ROOT)}"
            }
            if (!seenKeys.add(key)) return@mapNotNull null

            val coi = promoMarkers.any { item.source.snippet.lowercase(Locale.ROOT).contains(it) }
            val rel = scoreRelevance(query, "${item.source.title} ${item.source.snippet}")
            var base = item.source.authorityTier.baseScore / 100f
            val dateStatus = SourceEvaluationEngine.evaluateRecency(listOf(item.source), nowMillis)
            if (isTimeSensitive && dateStatus == RecencyStatus.DATED) base -= 0.30f
            if (isTimeSensitive && dateStatus == RecencyStatus.UNDATED) base -= 0.08f
            if (coi) base -= 0.18f
            if (item.sanitizedFromInjection) base -= 0.25f

            val finalQuality = ((base * 0.7f) + (rel * 0.3f)).coerceIn(0.05f, 1.0f)
            item.copy(
                qualityScore = finalQuality,
                relevanceScore = rel,
                conflictOfInterestRisk = coi
            )
        }.sortedByDescending { it.qualityScore }
            .take(maxTotalSources.coerceAtLeast(1))
            .mapIndexed { idx, item -> item.copy(citationIndex = idx + 1) }

        val externalOnly = scored.map { it.source }.filter {
            it.url.isNotBlank() && !it.url.startsWith("knowledge://")
        }
        val report = if (externalOnly.isNotEmpty()) {
            SourceEvaluationEngine.evaluate(
                rawSources = externalOnly,
                replyText = "",
                isTimeSensitive = isTimeSensitive,
                requiresMultipleSources = externalOnly.size >= 2,
                nowMillis = nowMillis
            )
        } else {
            ResearchVerificationReport(verified = scored.isNotEmpty(), vettedSources = scored.map { it.source })
        }
        return scored to report
    }

    fun extractClaims(
        query: String,
        subQuestions: List<String>,
        sources: List<RetrievedSourceEvidence>,
        isTimeSensitive: Boolean,
        nowMillis: Long
    ): Pair<List<ClaimEvidenceRecord>, ClaimVerificationStatus> {
        if (sources.isEmpty()) {
            val missing = ClaimEvidenceRecord(
                claimId = "clm_insufficient",
                claimText = "Evidence for '$query' could not be verified from currently configured sources.",
                statementType = ClaimStatementType.FACT,
                status = ClaimVerificationStatus.INSUFFICIENT_EVIDENCE,
                confidence = 0.10f,
                supportingSourceIds = emptyList(),
                contradictingSourceIds = emptyList(),
                supportingCitationIndices = emptyList(),
                contradictingCitationIndices = emptyList(),
                timeSensitive = isTimeSensitive,
                caveat = "No verified sources matched this query."
            )
            return listOf(missing) to ClaimVerificationStatus.INSUFFICIENT_EVIDENCE
        }

        val candidates = if (subQuestions.size > 1) {
            subQuestions.take(3).map { sq ->
                val matching = sources.filter { overlaps(sq, "${it.source.title} ${it.source.snippet}") }
                    .ifEmpty { sources.take(2) }
                bestSentence(matching) to matching
            }
        } else {
            listOf(bestSentence(sources) to sources)
        }

        val totalUniqueDomains = sources.map { it.source.domain }.filter { it.isNotBlank() }.toSet().size
        val claims = candidates.mapIndexed { idx, (claimText, group) ->
            val supporting = mutableListOf<RetrievedSourceEvidence>()
            val contradicting = mutableListOf<RetrievedSourceEvidence>()
            for (src in group) {
                val neg = negativeMarkers.containsMatchIn(src.source.snippet)
                if (neg) contradicting.add(src) else supporting.add(src)
            }
            if (supporting.isEmpty() && contradicting.isNotEmpty()) {
                supporting.add(contradicting.removeAt(0))
            }
            for (other in sources) {
                if (other in supporting || other in contradicting) continue
                val claimNeg = negativeMarkers.containsMatchIn(claimText)
                val candNeg = negativeMarkers.containsMatchIn(other.source.snippet)
                if (claimNeg != candNeg && overlaps(claimText, other.source.snippet)) {
                    contradicting.add(other)
                }
            }

            val recencyAll = SourceEvaluationEngine.evaluateRecency(
                (supporting.ifEmpty { sources }).map { it.source },
                nowMillis
            )
            val allDated = isTimeSensitive && recencyAll == RecencyStatus.DATED
            val avgQuality = supporting.map { it.qualityScore }.average().toFloat().takeIf { !it.isNaN() } ?: 0.5f
            val uniqueGroupDomains = supporting.map { it.source.domain }.filter { it.isNotBlank() }.toSet().size

            val (status, confidence, caveat) = when {
                contradicting.isNotEmpty() -> Triple(
                    ClaimVerificationStatus.CONFLICTING,
                    (avgQuality * 0.55f).coerceIn(0.25f, 0.55f),
                    "Sources disagree or contain conflicting findings."
                )
                allDated -> Triple(
                    ClaimVerificationStatus.OUTDATED,
                    (avgQuality * 0.5f).coerceIn(0.20f, 0.45f),
                    "Available sources appear outdated for a time-sensitive question."
                )
                uniqueGroupDomains >= 2 && avgQuality >= 0.48f -> Triple(
                    ClaimVerificationStatus.SUPPORTED,
                    avgQuality.coerceIn(0.65f, 0.95f),
                    ""
                )
                supporting.isNotEmpty() && avgQuality >= 0.32f -> {
                    val missingDate = isTimeSensitive && supporting.none { !it.source.publicationDate.isNullOrBlank() }
                    val singleOverall = totalUniqueDomains < 2 && sources.size == 1
                    if (missingDate || singleOverall || avgQuality < 0.56f) {
                        Triple(
                            ClaimVerificationStatus.PARTIALLY_SUPPORTED,
                            (avgQuality * 0.9f).coerceAtMost(0.80f),
                            "Supported by a single domain or missing explicit publication date."
                        )
                    } else {
                        Triple(ClaimVerificationStatus.SUPPORTED, (avgQuality * 0.92f).coerceAtMost(0.90f), "")
                    }
                }
                else -> Triple(
                    ClaimVerificationStatus.UNVERIFIED,
                    (avgQuality * 0.6f).coerceAtMost(0.45f),
                    "Limited source authority or topical corroboration."
                )
            }

            val stmtType = when {
                estimateMarkers.containsMatchIn(claimText) -> ClaimStatementType.ESTIMATE
                opinionMarkers.containsMatchIn(claimText) -> ClaimStatementType.OPINION
                supporting.size > 1 -> ClaimStatementType.FACT
                else -> ClaimStatementType.INTERPRETATION
            }

            ClaimEvidenceRecord(
                claimId = "clm_${idx + 1}",
                claimText = claimText,
                statementType = stmtType,
                status = status,
                confidence = confidence,
                supportingSourceIds = supporting.map { it.sourceId },
                contradictingSourceIds = contradicting.map { it.sourceId },
                supportingCitationIndices = supporting.map { it.citationIndex },
                contradictingCitationIndices = contradicting.map { it.citationIndex },
                timeSensitive = isTimeSensitive,
                caveat = caveat
            )
        }

        val overall = when {
            claims.any { it.status == ClaimVerificationStatus.CONFLICTING } -> ClaimVerificationStatus.CONFLICTING
            claims.all { it.status == ClaimVerificationStatus.OUTDATED } -> ClaimVerificationStatus.OUTDATED
            claims.all { it.status == ClaimVerificationStatus.INSUFFICIENT_EVIDENCE } -> ClaimVerificationStatus.INSUFFICIENT_EVIDENCE
            claims.all { it.status == ClaimVerificationStatus.SUPPORTED } -> ClaimVerificationStatus.SUPPORTED
            claims.any { it.status == ClaimVerificationStatus.SUPPORTED || it.status == ClaimVerificationStatus.PARTIALLY_SUPPORTED } ->
                ClaimVerificationStatus.PARTIALLY_SUPPORTED
            else -> ClaimVerificationStatus.UNVERIFIED
        }
        return claims to overall
    }

    fun synthesize(
        query: String,
        sources: List<RetrievedSourceEvidence>,
        claims: List<ClaimEvidenceRecord>,
        overallStatus: ClaimVerificationStatus,
        unavailableAdapters: List<String>,
        partialWarnings: List<String>
    ): Pair<String, Float> {
        if (sources.isEmpty() || overallStatus == ClaimVerificationStatus.INSUFFICIENT_EVIDENCE) {
            val unavail = if (unavailableAdapters.isNotEmpty()) {
                " Unavailable adapters: ${unavailableAdapters.joinToString(", ")}."
            } else ""
            val answer = "I could not verify sufficient source-backed evidence for \"$query\" using currently configured retrieval adapters.$unavail No live web claims or URLs were fabricated."
            return answer to 0f
        }

        val validIndices = sources.map { it.citationIndex }.toSet()
        val lines = mutableListOf<String>()
        lines.add(
            when (overallStatus) {
                ClaimVerificationStatus.CONFLICTING -> "Available sources disagree or include important caveats:"
                ClaimVerificationStatus.OUTDATED -> "Available sources appear outdated for a time-sensitive query:"
                ClaimVerificationStatus.PARTIALLY_SUPPORTED -> "Findings are partially verified across available sources:"
                else -> "Verified findings from retrieved sources:"
            }
        )

        var groundedCount = 0
        for (claim in claims) {
            val sup = claim.supportingCitationIndices.filter { it in validIndices }
            val con = claim.contradictingCitationIndices.filter { it in validIndices }
            if (sup.isNotEmpty()) groundedCount++
            val prefix = when (claim.statementType) {
                ClaimStatementType.FACT -> ""
                ClaimStatementType.INTERPRETATION -> "(Interpretation) "
                ClaimStatementType.ESTIMATE -> "(Estimate) "
                ClaimStatementType.OPINION -> "(Perspective) "
            }
            val tags = sup.joinToString(" ") { "[$it]" }
            var row = "- $prefix${claim.claimText} $tags".trim()
            if (con.isNotEmpty()) {
                row += " (Counter-evidence in ${con.joinToString(" ") { "[$it]" }})"
            } else if (claim.caveat.isNotBlank()) {
                row += " (${claim.caveat})"
            }
            lines.add(row)
        }

        if (partialWarnings.isNotEmpty()) {
            lines.add("Retrieval notes: ${partialWarnings.take(3).joinToString("; ")}.")
        }
        if (unavailableAdapters.isNotEmpty()) {
            lines.add("Offline/unconfigured adapters not queried: ${unavailableAdapters.joinToString(", ")}.")
        }
        lines.add("")
        lines.add("Sources:")
        for (item in sources) {
            val dateNote = item.source.publicationDate?.let { "Published $it" } ?: "Publication date unavailable"
            val ref = item.source.url.ifBlank { "user://${item.sourceId}" }
            lines.add("[${item.citationIndex}] ${item.source.title} (${item.source.authorityTier.label}, $dateNote) — $ref")
        }

        val rawOut = lines.joinToString("\n")
        val sanitized = citationPattern.replace(rawOut) { match ->
            val idx = match.groupValues[1].toIntOrNull()
            if (idx != null && idx in validIndices) match.value else ""
        }
        val coverage = (groundedCount.toFloat() / claims.size.coerceAtLeast(1)).coerceIn(0f, 1f)
        return sanitized to coverage
    }

    private fun bestSentence(sources: List<RetrievedSourceEvidence>): String {
        val raw = sources.firstOrNull()?.source?.snippet.orEmpty().trim()
        val first = raw.split(Regex("""(?<=[.!?])\s+""")).firstOrNull { it.isNotBlank() } ?: raw
        return first.take(240)
    }

    private val queryStopWords = setOf(
        "the", "and", "for", "from", "with", "into", "about", "what", "when", "where",
        "which", "this", "that", "verify", "check", "compare", "research", "docs",
        "documentation", "official", "latest", "current", "recent", "how", "does"
    )

    private fun scoreRelevance(query: String, text: String): Float {
        val allQ = Regex("""[a-z0-9]{2,}""").findAll(query.lowercase(Locale.ROOT)).map { it.value }.toSet()
        val q = allQ.filter { it !in queryStopWords }.toSet().ifEmpty { allQ }
        if (q.isEmpty()) return 0.5f
        val t = Regex("""[a-z0-9]{2,}""").findAll(text.lowercase(Locale.ROOT)).map { it.value }.toSet()
        val overlap = q.count { qt ->
            qt in t || (qt.length >= 4 && t.any { tt -> tt.startsWith(qt.take(4)) || qt.startsWith(tt.take(4)) })
        }
        return (overlap / (q.size * 0.5f).coerceAtLeast(1f)).coerceIn(0f, 1f)
    }

    private fun overlaps(a: String, b: String): Boolean {
        val ta = Regex("""[a-z0-9]{3,}""").findAll(a.lowercase(Locale.ROOT)).map { it.value }.toSet()
        val tb = Regex("""[a-z0-9]{3,}""").findAll(b.lowercase(Locale.ROOT)).map { it.value }.toSet()
        return ta.intersect(tb).isNotEmpty()
    }
}
