package com.example.domain.research

import java.net.URI
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Evaluates URL safety, citation validity, source authority, publication recency,
 * cross-source corroboration, and conflicting/unconfirmed claim caveats.
 */
object SourceEvaluationEngine {

    private val placeholderHosts = setOf(
        "example.com", "example.org", "example.net", "test.com", "test.local",
        "placeholder.com", "placeholder.org", "your-site.com", "yoursite.com",
        "domain.com", "localhost", "127.0.0.1", "0.0.0.0"
    )

    private val conflictMarkers = listOf(
        "conflicting reports", "conflicting", "disagree", "disagrees", "disputed",
        "contradict", "contradicts", "contrary to", "however,", "on the other hand",
        "critics argue", "supporters argue", "opponents contend", "remains contested",
        "mixed findings", "inconclusive", "denied the claim", "rejected the allegation",
        "officials denied", "differing accounts", "diverging estimates", "diverging"
    )

    private val unconfirmedMarkers = listOf(
        "alleged", "allegedly", "unconfirmed", "reportedly", "rumor", "rumour",
        "claims without evidence", "preliminary finding", "preprint", "not yet peer-reviewed",
        "developing story", "ongoing investigation", "sub judice", "pending final order"
    )

    data class FilteredSourcesResult(
        val validSources: List<ResearchSource>,
        val rejectedUrls: List<String>
    )

    /**
     * Strictly validates external citation URLs for safe HTTP/HTTPS schemes, valid hosts,
     * and non-placeholder domains.
     */
    fun validateUrl(rawUrl: String, rejectPlaceholders: Boolean = true): Boolean {
        val clean = rawUrl.trim()
        if (clean.isBlank() || clean.length > 2048) return false
        if (clean.any { it.isWhitespace() || it.isISOControl() }) return false

        val lower = clean.lowercase(Locale.ROOT)
        if (lower.startsWith("javascript:") || lower.startsWith("data:") ||
            lower.startsWith("file:") || lower.startsWith("vbscript:") ||
            lower.startsWith("about:") || lower.startsWith("content:")
        ) {
            return false
        }

        val uri = try {
            URI(clean)
        } catch (_: Exception) {
            return false
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "https" && scheme != "http") return false

        if (uri.userInfo != null) return false
        val host = uri.host?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: return false
        if (host.isBlank() || !host.contains('.')) return false
        if (host.startsWith('.') || host.endsWith('.')) return false
        if (host.endsWith(".local") || host.endsWith(".internal") || host.endsWith(".invalid")) return false
        if (isPrivateIpLiteral(host)) return false

        if (rejectPlaceholders && host in placeholderHosts) return false
        if (rejectPlaceholders && lower.contains("placeholder")) return false

        return true
    }

    fun isSafeOpenableUrl(rawUrl: String): Boolean {
        return validateUrl(rawUrl, rejectPlaceholders = false)
    }

    private fun isPrivateIpLiteral(host: String): Boolean {
        val clean = host.trim('[', ']')
        if (clean == "localhost" || clean == "::1" ||
            clean.startsWith("fe80:") || clean.startsWith("fc") || clean.startsWith("fd")
        ) return true
        val ipv4 = Regex("""^(\d{1,3})\.(\d{1,3})\.(\d{1,3})\.(\d{1,3})$""").matchEntire(clean) ?: return false
        val a = ipv4.groupValues[1].toIntOrNull() ?: return true
        val b = ipv4.groupValues[2].toIntOrNull() ?: return true
        return a == 10 || a == 127 || a == 0 ||
            (a == 169 && b == 254) ||
            (a == 100 && b in 64..127) ||
            (a == 192 && b == 168) ||
            (a == 172 && b in 16..31)
    }

    fun normalizeUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        return try {
            val uri = URI(trimmed)
            val host = uri.host?.lowercase(Locale.ROOT)?.removePrefix("www.") ?: return trimmed.removeSuffix("/")
            val port = if (uri.port != -1 && uri.port != 80 && uri.port != 443) ":${uri.port}" else ""
            val path = (uri.rawPath ?: "").removeSuffix("/")
            val query = uri.rawQuery?.let { "?$it" } ?: ""
            "${uri.scheme?.lowercase(Locale.ROOT)}://$host$port$path$query"
        } catch (_: Exception) {
            trimmed.removeSuffix("/")
        }
    }

    fun validateAndFilterSources(
        rawSources: List<ResearchSource>,
        rejectPlaceholders: Boolean = true
    ): FilteredSourcesResult {
        val valid = mutableListOf<ResearchSource>()
        val rejected = mutableListOf<String>()
        val seen = mutableSetOf<String>()

        for (src in rawSources) {
            val trimmedUrl = src.url.trim()
            if (!validateUrl(trimmedUrl, rejectPlaceholders = rejectPlaceholders)) {
                if (trimmedUrl.isNotBlank()) rejected.add(trimmedUrl)
                continue
            }

            val normKey = normalizeUrl(trimmedUrl).lowercase(Locale.ROOT)
            if (!seen.add(normKey)) continue

            val domain = src.domain.trim().ifBlank { ResearchSource.extractDomain(trimmedUrl) }
            val (cleanTitle, _) = SourceSanitizer.sanitizeUntrustedText(src.title.trim().ifBlank { domain.ifBlank { "Web Source" } }, 220)
            val (cleanSnippet, _) = SourceSanitizer.sanitizeUntrustedText(src.snippet, 1200)
            val inferredDate = src.publicationDate?.takeIf { it.isNotBlank() }
                ?: extractDateHintFromText("$cleanTitle $cleanSnippet")
            val tier = SourceAuthorityTier.classify(domain, trimmedUrl)

            valid.add(
                src.copy(
                    title = cleanTitle.ifBlank { domain.ifBlank { "Web Source" } },
                    url = trimmedUrl,
                    snippet = cleanSnippet,
                    domain = domain,
                    publicationDate = inferredDate,
                    authorityTier = tier
                )
            )
        }

        val ranked = valid.sortedWith(
            compareByDescending<ResearchSource> { scoreSource(it) }
                .thenByDescending { parsePublicationDateMillis(it.publicationDate) ?: 0L }
                .thenByDescending { it.supportedClaims.size + if (it.snippet.isNotBlank()) 1 else 0 }
        )
        return FilteredSourcesResult(validSources = ranked, rejectedUrls = rejected)
    }

    fun scoreSource(source: ResearchSource): Int {
        val d = source.domain.lowercase(Locale.ROOT).trim()
        return when (source.authorityTier) {
            SourceAuthorityTier.PRIMARY_OFFICIAL ->
                if (d.endsWith(".gov") || d.endsWith(".gov.in") || d.endsWith(".nic.in") ||
                    d.endsWith(".gov.uk") || d.endsWith(".gov.au")
                ) 100 else 96
            SourceAuthorityTier.PEER_REVIEWED_ACADEMIC -> when {
                d.endsWith(".edu") || d.endsWith(".ac.in") || d.endsWith(".ac.uk") -> 90
                d.contains("nature.com") || d.contains("science.org") ||
                    d.contains("thelancet.com") || d.contains("nejm.org") -> 86
                else -> 84
            }
            SourceAuthorityTier.ESTABLISHED_INSTITUTION_NEWS -> when {
                d.contains("reuters.com") || d.contains("apnews.com") ||
                    d.contains("bbc.com") || d.contains("bbc.co.uk") ||
                    d.contains("bloomberg.com") -> 78
                else -> 72
            }
            else -> source.authorityTier.baseScore
        }
    }

    fun extractDateHintFromText(text: String): String? {
        if (text.isBlank()) return null
        val isoFull = Regex("""\b(20[12]\d-(?:0[1-9]|1[0-2])-(?:0[1-9]|[12]\d|3[01]))\b""").find(text)
        if (isoFull != null) return isoFull.groupValues[1]

        val isoMonth = Regex("""\b(20[12]\d-(?:0[1-9]|1[0-2]))\b""").find(text)
        if (isoMonth != null) return isoMonth.groupValues[1]

        val monthYear = Regex(
            """\b((?:Jan(?:uary)?|Feb(?:ruary)?|Mar(?:ch)?|Apr(?:il)?|May|Jun(?:e)?|Jul(?:y)?|Aug(?:ust)?|Sep(?:t(?:ember)?)?|Oct(?:ober)?|Nov(?:ember)?|Dec(?:ember)?)\s+\d{1,2},?\s+20[12]\d)\b""",
            RegexOption.IGNORE_CASE
        ).find(text)
        if (monthYear != null) return monthYear.groupValues[1].replace(",", "")

        val yearOnly = Regex("""\b(20[12]\d)\b""").find(text)
        return yearOnly?.groupValues?.get(1)
    }

    fun parsePublicationDateMillis(dateStr: String?): Long? {
        if (dateStr.isNullOrBlank()) return null
        val clean = dateStr.trim()
        val formats = listOf("yyyy-MM-dd", "yyyy-MM", "MMM dd yyyy", "MMMM dd yyyy", "dd MMM yyyy", "yyyy")
        for (pattern in formats) {
            try {
                val fmt = SimpleDateFormat(pattern, Locale.US).apply {
                    isLenient = false
                    timeZone = TimeZone.getTimeZone("UTC")
                }
                val parsed = fmt.parse(clean)
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return null
    }

    fun evaluateRecency(
        sources: List<ResearchSource>,
        nowMillis: Long = System.currentTimeMillis()
    ): RecencyStatus {
        val parsedDates = sources.mapNotNull { parsePublicationDateMillis(it.publicationDate) }
        if (parsedDates.isEmpty()) return RecencyStatus.UNDATED

        val newestMs = parsedDates.max()
        val ageDays = ((nowMillis - newestMs).coerceAtLeast(0L)) / (24L * 60L * 60L * 1000L)
        return when {
            ageDays <= 90L -> RecencyStatus.CURRENT
            ageDays <= 365L -> RecencyStatus.RECENT
            else -> RecencyStatus.DATED
        }
    }

    /**
     * Performs full verification assessment over retrieved sources + model reply text.
     * Ensures unverified or contradictory information is flagged transparently.
     */
    fun evaluate(
        rawSources: List<ResearchSource>,
        replyText: String = "",
        isTimeSensitive: Boolean = false,
        requiresMultipleSources: Boolean = false,
        nowMillis: Long = System.currentTimeMillis()
    ): ResearchVerificationReport {
        val filtered = validateAndFilterSources(rawSources, rejectPlaceholders = true)
        val vetted = filtered.validSources
        if (vetted.isEmpty()) {
            return ResearchVerificationReport(
                verified = false,
                confidence = VerificationConfidence.UNVERIFIED,
                vettedSources = emptyList(),
                rejectedUrlsCount = filtered.rejectedUrls.size,
                caveats = buildList {
                    if (filtered.rejectedUrls.isNotEmpty()) {
                        add("Filtered out ${filtered.rejectedUrls.size} invalid or non-verifiable citation URL(s).")
                    }
                    add("No verified external sources were returned for this response.")
                }
            )
        }

        val uniqueDomains = vetted
            .map { extractEffectivePublisherKey(it) }
            .filter { it.isNotBlank() }
            .toSet()

        val highestTier = vetted.maxByOrNull { it.authorityTier.baseScore }?.authorityTier
            ?: SourceAuthorityTier.GENERAL_WEB
        val recencyStatus = evaluateRecency(vetted, nowMillis)
        val outdatedWarning = isTimeSensitive && (recencyStatus == RecencyStatus.DATED || checkOlderYearMismatch(vetted, nowMillis))
        val singleSourceCaveat = (requiresMultipleSources || isTimeSensitive) && uniqueDomains.size < 2

        val combinedText = buildString {
            append(replyText.lowercase(Locale.ROOT))
            vetted.forEach { src ->
                append(' ').append(src.title.lowercase(Locale.ROOT))
                append(' ').append(src.snippet.lowercase(Locale.ROOT))
                src.supportedClaims.forEach { append(' ').append(it.lowercase(Locale.ROOT)) }
            }
        }

        val hasConflicts = conflictMarkers.any { combinedText.contains(it) } ||
            detectCrossSourceSentimentDivergence(vetted)
        val hasAllegations = unconfirmedMarkers.any { combinedText.contains(it) }

        val caveats = mutableListOf<String>()
        if (filtered.rejectedUrls.isNotEmpty()) {
            caveats.add("Excluded ${filtered.rejectedUrls.size} malformed or unverifiable URL(s).")
        }
        if (outdatedWarning) {
            caveats.add("Retrieved sources carry older publication dates; verify against the latest official updates.")
        } else if (isTimeSensitive && recencyStatus == RecencyStatus.UNDATED) {
            caveats.add("Source snippets did not include explicit publication timestamps; verify currentness before acting.")
        }
        if (singleSourceCaveat) {
            caveats.add("Supported by a single independent domain (${uniqueDomains.firstOrNull() ?: "web"}); treat single-source reporting cautiously.")
        }
        if (hasConflicts) {
            caveats.add("Sources or findings indicate conflicting or differing accounts across contested perspectives.")
        }
        if (hasAllegations) {
            caveats.add("Includes developing, preliminary, or unconfirmed reports—distinguish allegations from settled facts.")
        }

        val confidence = when {
            uniqueDomains.size >= 2 &&
                highestTier in setOf(
                    SourceAuthorityTier.PRIMARY_OFFICIAL,
                    SourceAuthorityTier.PEER_REVIEWED_ACADEMIC,
                    SourceAuthorityTier.ESTABLISHED_INSTITUTION_NEWS
                ) &&
                !outdatedWarning &&
                !hasConflicts -> VerificationConfidence.HIGH

            uniqueDomains.size >= 2 || highestTier.baseScore >= SourceAuthorityTier.ESTABLISHED_INSTITUTION_NEWS.baseScore ->
                VerificationConfidence.MODERATE

            else -> VerificationConfidence.LIMITED
        }

        return ResearchVerificationReport(
            verified = true,
            confidence = confidence,
            vettedSources = vetted,
            rejectedUrlsCount = filtered.rejectedUrls.size,
            uniqueDomainCount = uniqueDomains.size,
            highestAuthorityTier = highestTier,
            recencyStatus = recencyStatus,
            hasConflictingReports = hasConflicts,
            containsAllegationsOrUnconfirmed = hasAllegations,
            hasOutdatedSourceWarning = outdatedWarning,
            singleSourceCaveat = singleSourceCaveat,
            caveats = caveats
        )
    }

    private fun extractEffectivePublisherKey(source: ResearchSource): String {
        val d = source.domain.lowercase(Locale.ROOT).trim()
        if (d.isNotBlank() && d != "vertexaisearch.cloud.google.com") return d
        // Fallback: if Google Search Grounding returned a redirect URL, distinguish by normalized URL or title
        val normalizedTitle = source.title.lowercase(Locale.ROOT).trim().take(40)
        return normalizedTitle.ifBlank { source.url }
    }

    private fun checkOlderYearMismatch(sources: List<ResearchSource>, nowMillis: Long): Boolean {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = nowMillis }
        val currentYear = cal.get(Calendar.YEAR)
        val parsedYears = sources.mapNotNull { src ->
            parsePublicationDateMillis(src.publicationDate)?.let { ms ->
                Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { timeInMillis = ms }.get(Calendar.YEAR)
            }
        }
        if (parsedYears.isEmpty()) return false
        return parsedYears.max() <= currentYear - 2
    }

    private fun detectCrossSourceSentimentDivergence(sources: List<ResearchSource>): Boolean {
        if (sources.size < 2) return false
        val affirmative = listOf("approved", "confirmed", "upheld", "passed", "effective", "safe", "succeeded", "rose", "increased", "grew", "surged")
        val negative = listOf("rejected", "overturned", "struck down", "blocked", "denied", "ineffective", "failed", "withdrawn", "declined", "fell", "dropped", "shrank")
        var hasPos = false
        var hasNeg = false
        for (src in sources) {
            val text = "${src.title} ${src.snippet}".lowercase(Locale.ROOT)
            if (affirmative.any { text.contains(it) }) hasPos = true
            if (negative.any { text.contains(it) }) hasNeg = true
        }
        return hasPos && hasNeg
    }
}
