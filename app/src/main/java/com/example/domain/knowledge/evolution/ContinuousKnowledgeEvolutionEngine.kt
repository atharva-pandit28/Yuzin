package com.example.domain.knowledge.evolution

import com.example.domain.knowledge.intel.RetrievedContentSanitizer
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Phase 50 Continuous Knowledge Evolution Engine.
 * Extends existing Knowledge Engine without modifying Room v16 schema.
 * Enforces owner isolation, prompt-injection sanitization, duplicate/contradiction checks,
 * versioning, freshness expiry recommendations, safe scheduling, and approval-gated ingestion.
 */
class ContinuousKnowledgeEvolutionEngine(
    private val discoveryProvider: KnowledgeSourceDiscoveryProvider = UnconfiguredKnowledgeSourceDiscoveryProvider,
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val schedules = ConcurrentHashMap<String, KnowledgeUpdateSchedule>()
    private val candidates = ConcurrentHashMap<String, KnowledgeCandidate>()
    private val versions = ConcurrentHashMap<String, KnowledgeVersionRecord>()
    private val auditLog = CopyOnWriteArrayList<KnowledgeEvolutionAuditEvent>()

    private val authoritativeDomains = setOf(
        ".gov", ".edu", "who.int", "nasa.gov", "developer.android.com",
        "firebase.google.com", "arxiv.org", "wikipedia.org", "nature.com", "ieee.org"
    )
    private val negationTokens = setOf("not", "never", "no", "false", "cannot", "doesnt", "isn't", "isnt", "won't", "wont")
    private val numericRegex = Regex("""\b\d+(?:\.\d+)?\b""")

    val discoveryLifecycleState: CapabilityLifecycleState
        get() = discoveryProvider.lifecycleState

    fun discoverSources(query: String, maxResults: Int = 5): ExternalSourceDiscoveryResult {
        val safeMax = maxResults.coerceIn(1, 20)
        return discoveryProvider.discover(query.trim().take(240), safeMax)
    }

    fun planScheduledUpdate(
        ownerId: String,
        topic: String,
        cadenceHours: Int,
        maxCandidatesPerRun: Int = 5,
        consentGranted: Boolean
    ): Result<KnowledgeUpdateSchedule> {
        if (ownerId.isBlank()) return Result.failure(IllegalArgumentException("ownerId is required"))
        if (topic.isBlank()) return Result.failure(IllegalArgumentException("topic is required"))
        if (!consentGranted) return Result.failure(IllegalStateException("Explicit consent is required for scheduled knowledge updates"))
        if (cadenceHours < MIN_CADENCE_HOURS) {
            return Result.failure(IllegalArgumentException("cadenceHours must be >= $MIN_CADENCE_HOURS for safe scheduling"))
        }
        val safeBatch = maxCandidatesPerRun.coerceIn(1, MAX_BATCH_PER_RUN)
        val now = clock()
        val schedule = KnowledgeUpdateSchedule(
            scheduleId = "ksched_${UUID.randomUUID().toString().take(8)}",
            ownerId = ownerId,
            topic = topic.trim().take(120),
            cadenceHours = cadenceHours,
            maxCandidatesPerRun = safeBatch,
            consentGranted = true,
            enabled = true,
            nextRunAtMillis = now + cadenceHours * HOUR_MS,
            createdAtMillis = now
        )
        schedules[schedule.scheduleId] = schedule
        recordAudit(ownerId, "SCHEDULE_CREATED", schedule.scheduleId, "ALLOWED", "cadence=${cadenceHours}h batch=$safeBatch")
        return Result.success(schedule)
    }

    fun pauseSchedule(ownerId: String, scheduleId: String): Boolean {
        val existing = schedules[scheduleId] ?: return false
        if (existing.ownerId != ownerId) {
            recordAudit(ownerId, "SCHEDULE_PAUSE", scheduleId, "DENIED", "cross_owner_blocked")
            return false
        }
        schedules[scheduleId] = existing.copy(enabled = false)
        recordAudit(ownerId, "SCHEDULE_PAUSE", scheduleId, "ALLOWED", "paused")
        return true
    }

    fun scoreSourceCredibility(url: String, hasCitation: Boolean, domainCategory: String = "general"): Double {
        val cleanUrl = url.trim().lowercase(Locale.ROOT)
        if (cleanUrl.isBlank()) return 0.10
        var score = 0.25
        if (cleanUrl.startsWith("https://")) score += 0.20
        if (authoritativeDomains.any { cleanUrl.contains(it) }) score += 0.35
        if (hasCitation) score += 0.10
        if (domainCategory == "peer_reviewed" || domainCategory == "official_docs") score += 0.10
        return score.coerceIn(0.0, 1.0)
    }

    fun submitCandidate(
        ownerId: String,
        topic: String,
        claimKey: String,
        rawContent: String,
        sourceId: String,
        sourceUrl: String,
        hasCitation: Boolean = true,
        domainCategory: String = "general",
        publishedAtMillis: Long? = null
    ): KnowledgeCandidate {
        require(ownerId.isNotBlank()) { "ownerId required" }
        val now = clock()
        val sanitized = RetrievedContentSanitizer.sanitize(rawContent, maxChars = 1200)
        val credibility = scoreSourceCredibility(sourceUrl, hasCitation, domainCategory)
        val normalizedClaimKey = normalizeKey(claimKey)
        val dupOf = findDuplicateId(ownerId, sanitized.sanitizedText)
        val contradictions = detectContradictions(ownerId, normalizedClaimKey, sanitized.sanitizedText)
        val freshness = when {
            contradictions.isNotEmpty() -> KnowledgeFreshnessState.VERIFY_CONTRADICTION
            publishedAtMillis != null && (now - publishedAtMillis) > EXPIRY_MS -> KnowledgeFreshnessState.EXPIRED
            publishedAtMillis != null && (now - publishedAtMillis) > STALE_MS -> KnowledgeFreshnessState.STALE
            else -> KnowledgeFreshnessState.FRESH
        }
        val status = when {
            sanitized.injectionDetected -> KnowledgeCandidateStatus.QUARANTINED_INJECTION
            else -> KnowledgeCandidateStatus.PENDING_HUMAN_APPROVAL
        }
        val candidate = KnowledgeCandidate(
            candidateId = "kcand_${UUID.randomUUID().toString().take(8)}",
            ownerId = ownerId,
            topic = topic.trim().take(120),
            claimKey = normalizedClaimKey,
            content = sanitized.sanitizedText,
            sourceId = sourceId.trim().take(80),
            sourceUrl = sourceUrl.trim().take(240),
            credibilityScore = credibility,
            freshnessState = freshness,
            status = status,
            isDuplicate = dupOf != null,
            duplicateOfId = dupOf,
            contradictionIds = contradictions.map { it.existingVersionId },
            injectionDetected = sanitized.injectionDetected,
            createdAtMillis = now
        )
        candidates[candidate.candidateId] = candidate
        recordAudit(
            ownerId,
            "CANDIDATE_SUBMITTED",
            candidate.candidateId,
            status.name,
            "dup=${dupOf != null} contradictions=${contradictions.size} injected=${sanitized.injectionDetected}"
        )
        return candidate
    }

    /**
     * Approval-gated ingestion: ONLY explicit owner approval promotes a candidate
     * into versioned verified knowledge. Quarantined or cross-owner candidates are rejected.
     */
    fun approveCandidate(
        ownerId: String,
        actorId: String,
        candidateId: String,
        ttlDays: Int = DEFAULT_TTL_DAYS
    ): Result<KnowledgeVersionRecord> {
        val candidate = candidates[candidateId]
            ?: return Result.failure(NoSuchElementException("Candidate not found"))
        if (candidate.ownerId != ownerId) {
            recordAudit(ownerId, "CANDIDATE_APPROVE", candidateId, "DENIED", "cross_owner_blocked")
            return Result.failure(SecurityException("Cross-owner knowledge approval denied"))
        }
        if (actorId.isBlank()) {
            return Result.failure(IllegalArgumentException("Human actorId required for approval"))
        }
        if (candidate.status == KnowledgeCandidateStatus.QUARANTINED_INJECTION || candidate.injectionDetected) {
            return Result.failure(IllegalStateException("Quarantined prompt-injection candidate cannot be ingested"))
        }
        if (candidate.status == KnowledgeCandidateStatus.APPROVED_VERIFIED) {
            return Result.failure(IllegalStateException("Candidate already approved"))
        }

        val now = clock()
        val previous = versions.values
            .filter { it.ownerId == ownerId && it.claimKey == candidate.claimKey && it.isActive }
            .maxByOrNull { it.versionNumber }

        if (previous != null) {
            versions[previous.versionId] = previous.copy(isActive = false)
        }
        val nextVerNum = (previous?.versionNumber ?: 0) + 1
        val record = KnowledgeVersionRecord(
            versionId = "kver_${UUID.randomUUID().toString().take(8)}",
            ownerId = ownerId,
            claimKey = candidate.claimKey,
            topic = candidate.topic,
            content = candidate.content,
            versionNumber = nextVerNum,
            previousVersionId = previous?.versionId,
            sourceId = candidate.sourceId,
            sourceUrl = candidate.sourceUrl,
            credibilityScore = candidate.credibilityScore,
            verifiedAtMillis = now,
            expiresAtMillis = now + ttlDays.coerceIn(1, 365) * DAY_MS,
            verifiedBy = actorId.trim(),
            isActive = true
        )
        versions[record.versionId] = record
        candidates[candidateId] = candidate.copy(
            status = KnowledgeCandidateStatus.APPROVED_VERIFIED,
            approvedBy = actorId.trim(),
            approvedAtMillis = now
        )
        recordAudit(ownerId, "CANDIDATE_APPROVED", record.versionId, "ALLOWED", "v$nextVerNum claim=${record.claimKey}")
        return Result.success(record)
    }

    fun detectContradictions(
        ownerId: String,
        claimKey: String,
        candidateText: String
    ): List<ContradictionReport> {
        val normKey = normalizeKey(claimKey)
        val candNums = numericRegex.findAll(candidateText).map { it.value }.toSet()
        val candNeg = hasNegation(candidateText)
        return versions.values
            .filter { it.ownerId == ownerId && it.isActive && it.claimKey == normKey }
            .mapNotNull { existing ->
                val existNums = numericRegex.findAll(existing.content).map { it.value }.toSet()
                val existNeg = hasNegation(existing.content)
                val numericConflict = candNums.isNotEmpty() && existNums.isNotEmpty() && candNums != existNums
                val polarityConflict = candNeg != existNeg && jaccard(existing.content, candidateText) >= 0.25
                when {
                    numericConflict -> ContradictionReport(
                        existing.versionId, normKey, "NUMERIC_MISMATCH",
                        existing.content.take(120), candidateText.take(120)
                    )
                    polarityConflict -> ContradictionReport(
                        existing.versionId, normKey, "POLARITY_MISMATCH",
                        existing.content.take(120), candidateText.take(120)
                    )
                    else -> null
                }
            }
    }

    fun getFreshnessRecommendations(ownerId: String): List<KnowledgeFreshnessRecommendation> {
        val now = clock()
        return versions.values
            .filter { it.ownerId == ownerId && it.isActive }
            .mapNotNull { rec ->
                when {
                    now >= rec.expiresAtMillis -> KnowledgeFreshnessRecommendation(
                        rec.versionId, rec.claimKey, KnowledgeFreshnessState.EXPIRED,
                        "Verified knowledge passed expiry date; refresh and re-approve."
                    )
                    (rec.expiresAtMillis - now) <= STALE_WINDOW_MS -> KnowledgeFreshnessRecommendation(
                        rec.versionId, rec.claimKey, KnowledgeFreshnessState.STALE,
                        "Approaching expiry window; schedule a review."
                    )
                    else -> null
                }
            }
    }

    fun getVerifiedVersions(ownerId: String): List<KnowledgeVersionRecord> =
        versions.values.filter { it.ownerId == ownerId && it.isActive }.sortedByDescending { it.verifiedAtMillis }

    fun getVersionHistory(ownerId: String, claimKey: String): List<KnowledgeVersionRecord> =
        versions.values.filter { it.ownerId == ownerId && it.claimKey == normalizeKey(claimKey) }
            .sortedByDescending { it.versionNumber }

    fun getCandidates(ownerId: String): List<KnowledgeCandidate> =
        candidates.values.filter { it.ownerId == ownerId }.sortedByDescending { it.createdAtMillis }

    fun getSchedules(ownerId: String): List<KnowledgeUpdateSchedule> =
        schedules.values.filter { it.ownerId == ownerId }

    fun getAuditEvents(ownerId: String): List<KnowledgeEvolutionAuditEvent> =
        auditLog.filter { it.ownerId == ownerId }

    fun deleteAllForOwner(ownerId: String) {
        schedules.entries.removeIf { it.value.ownerId == ownerId }
        candidates.entries.removeIf { it.value.ownerId == ownerId }
        versions.entries.removeIf { it.value.ownerId == ownerId }
        auditLog.removeAll { it.ownerId == ownerId }
    }

    private fun findDuplicateId(ownerId: String, text: String): String? {
        val norm = normalizeText(text)
        if (norm.isBlank()) return null
        versions.values.firstOrNull {
            it.ownerId == ownerId && it.isActive &&
                (normalizeText(it.content) == norm || jaccard(it.content, text) >= DUPLICATE_JACCARD_THRESHOLD)
        }?.let { return it.versionId }
        candidates.values.firstOrNull {
            it.ownerId == ownerId && it.status == KnowledgeCandidateStatus.PENDING_HUMAN_APPROVAL &&
                (normalizeText(it.content) == norm || jaccard(it.content, text) >= DUPLICATE_JACCARD_THRESHOLD)
        }?.let { return it.candidateId }
        return null
    }

    private fun hasNegation(text: String): Boolean =
        tokenize(text).any { it in negationTokens }

    private fun jaccard(a: String, b: String): Double {
        val sa = tokenize(a)
        val sb = tokenize(b)
        if (sa.isEmpty() || sb.isEmpty()) return 0.0
        val inter = sa.intersect(sb).size.toDouble()
        val union = sa.union(sb).size.toDouble()
        return if (union == 0.0) 0.0 else inter / union
    }

    private fun tokenize(text: String): Set<String> =
        text.lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9\\u0900-\\u097f]+"))
            .filter { it.length >= 2 }
            .toSet()

    private fun normalizeText(text: String): String =
        text.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()

    private fun normalizeKey(key: String): String =
        key.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_\\-]"), "_").trim('_').ifBlank { "general" }

    private fun recordAudit(ownerId: String, action: String, targetId: String, outcome: String, detail: String) {
        auditLog.add(
            KnowledgeEvolutionAuditEvent(
                ownerId = ownerId,
                action = action,
                targetId = targetId,
                outcome = outcome,
                detail = detail,
                timestampMillis = clock()
            )
        )
    }

    companion object {
        const val MIN_CADENCE_HOURS = 1
        const val MAX_BATCH_PER_RUN = 20
        const val DEFAULT_TTL_DAYS = 90
        const val DUPLICATE_JACCARD_THRESHOLD = 0.85
        private const val HOUR_MS = 3_600_000L
        private const val DAY_MS = 86_400_000L
        private const val STALE_MS = 30 * DAY_MS
        private const val EXPIRY_MS = 180 * DAY_MS
        private const val STALE_WINDOW_MS = 7 * DAY_MS
    }
}
