package com.example.domain.personalization

import com.example.domain.knowledge.intel.RetrievedContentSanitizer
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

enum class AdaptiveMemoryBucket(val label: String) {
    TEMPORARY_CONTEXT("Temporary Context"),
    STABLE_PREFERENCE("Stable Preference"),
    PROJECT_INFO("Project Information"),
    SENSITIVE_INFO("Sensitive Information"),
    UNVERIFIED_ASSUMPTION("Unverified Assumption")
}

enum class FeedbackSignalSource {
    EXPLICIT_CORRECTION,
    REPEATED_PREFERENCE,
    RESPONSE_DEPTH_FEEDBACK,
    LANGUAGE_PREFERENCE,
    APPROVED_WORKFLOW,
    PASSIVE_OBSERVATION
}

data class AdaptiveLearningRecord(
    val recordId: String,
    val ownerId: String,
    val bucket: AdaptiveMemoryBucket,
    val key: String,
    val value: String,
    val source: FeedbackSignalSource,
    val confidence: Double,
    val userApproved: Boolean,
    val consentGranted: Boolean,
    val isActive: Boolean = true,
    val supersededById: String? = null,
    val createdAtMillis: Long,
    val expiresAtMillis: Long? = null
)

data class AdaptiveLearningResult(
    val accepted: Boolean,
    val record: AdaptiveLearningRecord? = null,
    val reason: String
)

/**
 * Phase 50 Adaptive Learning Engine extending existing personalization.
 * Separates temporary context, stable preferences, project info, sensitive info,
 * and unverified assumptions. Never learns from private conversations without explicit consent,
 * enforces owner isolation and full deletion, and lets corrections replace outdated preferences.
 */
class AdaptiveLearningEngine(
    private val clock: () -> Long = { System.currentTimeMillis() }
) {
    private val records = ConcurrentHashMap<String, AdaptiveLearningRecord>()
    private val observationCounts = ConcurrentHashMap<String, Int>()
    private val sensitiveKeywords = setOf(
        "password", "pin", "otp", "aadhaar", "ssn", "bank", "card", "medical",
        "diagnosis", "therapy", "secret", "salary", "token", "api_key"
    )

    fun learnFromFeedback(
        ownerId: String,
        bucket: AdaptiveMemoryBucket,
        key: String,
        rawValue: String,
        source: FeedbackSignalSource,
        consentGranted: Boolean,
        isPrivateConversation: Boolean = false,
        userApproved: Boolean = false,
        temporaryTtlMinutes: Int = 60
    ): AdaptiveLearningResult {
        if (ownerId.isBlank() || key.isBlank() || rawValue.isBlank()) {
            return AdaptiveLearningResult(false, null, "ownerId, key, and value are required")
        }
        if (isPrivateConversation && !consentGranted) {
            return AdaptiveLearningResult(false, null, "Refused: private conversation learning requires explicit consent")
        }
        if (!consentGranted && source != FeedbackSignalSource.EXPLICIT_CORRECTION) {
            return AdaptiveLearningResult(false, null, "Refused: learning consent not granted")
        }

        val sanitized = RetrievedContentSanitizer.sanitize(rawValue, maxChars = 400)
        val normKey = normalizeKey(key)
        val lowerVal = sanitized.sanitizedText.lowercase(Locale.ROOT)
        val effectiveBucket = when {
            sensitiveKeywords.any { lowerVal.contains(it) || normKey.contains(it) } ->
                AdaptiveMemoryBucket.SENSITIVE_INFO
            else -> bucket
        }

        if (effectiveBucket == AdaptiveMemoryBucket.SENSITIVE_INFO && !userApproved) {
            return AdaptiveLearningResult(false, null, "Refused: sensitive information requires explicit per-item user approval")
        }

        // Unverified passive observations are quarantined until repeated or explicitly approved
        val finalBucket = if (source == FeedbackSignalSource.PASSIVE_OBSERVATION && !userApproved) {
            val counterKey = "$ownerId::$normKey::$lowerVal"
            val count = (observationCounts[counterKey] ?: 0) + 1
            observationCounts[counterKey] = count
            if (count >= REPEATED_THRESHOLD && effectiveBucket == AdaptiveMemoryBucket.STABLE_PREFERENCE) {
                AdaptiveMemoryBucket.STABLE_PREFERENCE
            } else {
                AdaptiveMemoryBucket.UNVERIFIED_ASSUMPTION
            }
        } else {
            effectiveBucket
        }

        val now = clock()
        val expiresAt = if (finalBucket == AdaptiveMemoryBucket.TEMPORARY_CONTEXT) {
            now + temporaryTtlMinutes.coerceIn(5, 1440) * 60_000L
        } else {
            null
        }

        val newId = "alearn_${UUID.randomUUID().toString().take(8)}"
        val shouldSupersede = source == FeedbackSignalSource.EXPLICIT_CORRECTION ||
            (userApproved && finalBucket != AdaptiveMemoryBucket.UNVERIFIED_ASSUMPTION)

        if (shouldSupersede) {
            records.values
                .filter { it.ownerId == ownerId && it.isActive && it.key == normKey && it.bucket == finalBucket }
                .forEach { old ->
                    records[old.recordId] = old.copy(isActive = false, supersededById = newId)
                }
        }

        val record = AdaptiveLearningRecord(
            recordId = newId,
            ownerId = ownerId,
            bucket = finalBucket,
            key = normKey,
            value = sanitized.sanitizedText,
            source = source,
            confidence = when {
                source == FeedbackSignalSource.EXPLICIT_CORRECTION || userApproved -> 0.95
                finalBucket == AdaptiveMemoryBucket.UNVERIFIED_ASSUMPTION -> 0.35
                else -> 0.78
            },
            userApproved = userApproved,
            consentGranted = consentGranted,
            isActive = true,
            createdAtMillis = now,
            expiresAtMillis = expiresAt
        )
        records[record.recordId] = record
        return AdaptiveLearningResult(true, record, "STORED_${finalBucket.name}")
    }

    fun getActiveRecords(ownerId: String, bucket: AdaptiveMemoryBucket? = null): List<AdaptiveLearningRecord> {
        val now = clock()
        return records.values
            .filter {
                it.ownerId == ownerId &&
                    it.isActive &&
                    (it.expiresAtMillis == null || now < it.expiresAtMillis) &&
                    (bucket == null || it.bucket == bucket)
            }
            .sortedByDescending { it.createdAtMillis }
    }

    fun getStablePreference(ownerId: String, key: String): AdaptiveLearningRecord? {
        val normKey = normalizeKey(key)
        return getActiveRecords(ownerId, AdaptiveMemoryBucket.STABLE_PREFERENCE)
            .firstOrNull { it.key == normKey }
    }

    fun getHistoryForKey(ownerId: String, key: String): List<AdaptiveLearningRecord> {
        val normKey = normalizeKey(key)
        return records.values
            .filter { it.ownerId == ownerId && it.key == normKey }
            .sortedByDescending { it.createdAtMillis }
    }

    fun deleteRecord(ownerId: String, recordId: String): Boolean {
        val existing = records[recordId] ?: return false
        if (existing.ownerId != ownerId) return false
        records.remove(recordId)
        return true
    }

    fun deleteAllForOwner(ownerId: String) {
        records.entries.removeIf { it.value.ownerId == ownerId }
        observationCounts.entries.removeIf { it.key.startsWith("$ownerId::") }
    }

    private fun normalizeKey(key: String): String =
        key.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9_\\-]"), "_").trim('_').ifBlank { "pref" }

    companion object {
        const val REPEATED_THRESHOLD = 3
    }
}
