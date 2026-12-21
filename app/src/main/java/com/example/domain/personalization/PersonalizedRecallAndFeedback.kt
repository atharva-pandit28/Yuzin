package com.example.domain.personalization

import com.example.data.model.MemoryItem
import com.example.data.model.MemoryLayer
import java.util.UUID
import kotlin.math.exp

/**
 * Phase 46 Personalized Recall & Bounded Feedback Loop.
 *
 * Reuses Phase 33 MemoryItem storage directly (zero duplicate DB or memory table).
 * Keeps personal memories separate from public knowledge and model interpretations.
 * Feedback updates preferences transparently — never alters model weights or trains
 * on private chats, and strictly blocks held-out eval leakage.
 */
object PersonalizedRecallAndFeedback {

    private const val STALE_MEMORY_MS = 180L * 24L * 3600L * 1000L // 180 days
    private const val HALF_LIFE_DAYS = 45.0

    fun rankMemories(
        ownerId: String,
        query: String,
        memories: List<MemoryItem>,
        activeGoalTitles: List<String> = emptyList(),
        nowMillis: Long,
        maxResults: Int = 6
    ): PersonalizedRecallResult {
        val safeOwner = ownerId.trim()
        val queryTokens = tokenize(query)
        val goalTokens = activeGoalTitles.flatMap(::tokenize).toSet()

        val ownerActive = memories.filter { !it.isDeleted && it.ownerId == safeOwner && it.content.isNotBlank() }

        // Duplicate suppression by normalized text
        val seenNorm = mutableSetOf<String>()
        val deduped = mutableListOf<MemoryItem>()
        var dupCount = 0
        for (m in ownerActive.sortedByDescending { it.timestamp }) {
            val norm = m.content.lowercase().replace(Regex("""\s+"""), " ").trim()
            if (seenNorm.add(norm)) deduped.add(m) else dupCount++
        }

        // Conflict detection across same category + confirmed memories with opposing hints
        val conflicts = mutableListOf<String>()
        val byCategory = deduped.filter { it.isConfirmed }.groupBy { it.category.lowercase() }
        for ((cat, items) in byCategory) {
            if (items.size >= 2 && cat in setOf("language", "style", "preference")) {
                val distinctVals = items.map { it.content.trim().lowercase() }.distinct()
                if (distinctVals.size >= 2) {
                    conflicts.add("Multiple confirmed '$cat' memories found — review which is current.")
                }
            }
        }

        val outdatedIds = mutableListOf<Long>()
        val reasons = mutableMapOf<Long, String>()

        val scored = deduped.map { mem ->
            val memTokens = tokenize(mem.content + " " + mem.category)
            val overlap = if (queryTokens.isEmpty()) 0.0 else memTokens.intersect(queryTokens).size.toDouble() / queryTokens.size
            val goalOverlap = if (goalTokens.isEmpty()) 0.0 else memTokens.intersect(goalTokens).size.toDouble() / goalTokens.size.coerceAtLeast(1)
            val ageDays = ((nowMillis - mem.timestamp).coerceAtLeast(0L)) / (24.0 * 3600.0 * 1000.0)
            val recencyBoost = exp(-ageDays / HALF_LIFE_DAYS)
            val confirmedBoost = if (mem.isConfirmed) 0.25 else 0.05
            val layerBoost = when (mem.memoryLayer) {
                MemoryLayer.PROJECT -> if (goalTokens.isNotEmpty()) 0.15 else 0.08
                MemoryLayer.INTERACTION, MemoryLayer.PROCEDURAL -> 0.12
                else -> 0.05
            }
            if ((nowMillis - mem.timestamp) > STALE_MEMORY_MS) {
                outdatedIds.add(mem.id)
            }
            val score = overlap * 0.55 + goalOverlap * 0.15 + recencyBoost * 0.15 + confirmedBoost + layerBoost
            val rParts = mutableListOf<String>()
            if (overlap > 0) rParts.add("query overlap")
            if (goalOverlap > 0) rParts.add("goal-related")
            if (mem.isConfirmed) rParts.add("confirmed") else rParts.add("inferred")
            if ((nowMillis - mem.timestamp) > STALE_MEMORY_MS) rParts.add("outdated>180d")
            reasons[mem.id] = rParts.joinToString(", ")
            mem to score
        }.sortedByDescending { it.second }
            .filter { it.second > 0.20 || queryTokens.isEmpty() }
            .take(maxResults.coerceIn(1, 20))
            .map { it.first }

        return PersonalizedRecallResult(
            query = query,
            rankedMemories = scored,
            relevanceReasons = reasons.filterKeys { id -> scored.any { it.id == id } },
            suppressedDuplicateCount = dupCount,
            conflictsDetected = conflicts,
            outdatedIds = outdatedIds,
            semanticEmbeddingsConfigured = false
        )
    }

    data class FeedbackApplicationResult(
        val accepted: Boolean,
        val event: PersonalizationFeedbackEvent? = null,
        val updatedPreference: UserPreferenceRecord? = null,
        val dismissSuggestionId: String? = null,
        val blockedReason: String? = null
    )

    fun applyFeedback(
        ownerId: String,
        kind: PersonalizationFeedbackKind,
        existingPreferences: List<UserPreferenceRecord>,
        targetPreferenceId: String? = null,
        targetSuggestionId: String? = null,
        note: String = "",
        split: String = "production",
        nowMillis: Long
    ): FeedbackApplicationResult {
        val safeOwner = ownerId.trim()
        if (safeOwner.isBlank()) {
            return FeedbackApplicationResult(accepted = false, blockedReason = "Missing owner_id.")
        }

        // Strict evaluation isolation: held-out feedback must NEVER leak into dev/production preferences.
        if (split.equals("held_out", ignoreCase = true)) {
            return FeedbackApplicationResult(
                accepted = false,
                blockedReason = "Held-out evaluation feedback is isolated and blocked from updating preferences or benchmarks."
            )
        }

        var updatedPref: UserPreferenceRecord? = null
        var dismissSug: String? = null
        val outcomeSummary: String

        when (kind) {
            PersonalizationFeedbackKind.TOO_DETAILED -> {
                val out = PreferenceLearningEngine.evaluateUpdate(
                    ownerId = safeOwner,
                    category = PreferenceCategory.RESPONSE_LENGTH,
                    key = "default_length",
                    rawValue = "concise",
                    provenance = PreferenceProvenance.USER_CORRECTED,
                    existing = existingPreferences,
                    nowMillis = nowMillis,
                    sourceNote = "User feedback: Too Detailed"
                )
                updatedPref = out.record
                outcomeSummary = "Updated response length preference to 'concise' (no model weights modified)."
            }
            PersonalizationFeedbackKind.TOO_BRIEF -> {
                val out = PreferenceLearningEngine.evaluateUpdate(
                    ownerId = safeOwner,
                    category = PreferenceCategory.RESPONSE_LENGTH,
                    key = "default_length",
                    rawValue = "detailed",
                    provenance = PreferenceProvenance.USER_CORRECTED,
                    existing = existingPreferences,
                    nowMillis = nowMillis,
                    sourceNote = "User feedback: Too Brief"
                )
                updatedPref = out.record
                outcomeSummary = "Updated response length preference to 'detailed' (no model weights modified)."
            }
            PersonalizationFeedbackKind.IRRELEVANT, PersonalizationFeedbackKind.UNWANTED -> {
                dismissSug = targetSuggestionId
                outcomeSummary = if (targetSuggestionId != null) {
                    "Dismissed suggestion $targetSuggestionId to prevent repeats."
                } else {
                    "Recorded negative relevance feedback without modifying model weights."
                }
            }
            PersonalizationFeedbackKind.OUTDATED_CONTEXT -> {
                val target = existingPreferences.firstOrNull { it.ownerId == safeOwner && it.id == targetPreferenceId }
                if (target != null) {
                    updatedPref = target.copy(
                        provenance = PreferenceProvenance.OUTDATED,
                        confidence = 0.1f,
                        confirmedByUser = false,
                        updatedAtMillis = nowMillis
                    )
                }
                dismissSug = targetSuggestionId
                outcomeSummary = "Marked referenced context/preference as outdated for review."
            }
            PersonalizationFeedbackKind.INCORRECTLY_PERSONALIZED -> {
                val target = existingPreferences.firstOrNull { it.ownerId == safeOwner && it.id == targetPreferenceId }
                if (target != null) {
                    updatedPref = target.copy(
                        provenance = PreferenceProvenance.UNCERTAIN_INFERENCE,
                        confidence = 0.2f,
                        confirmedByUser = false,
                        updatedAtMillis = nowMillis
                    )
                }
                outcomeSummary = "Downgraded preference confidence for user review."
            }
            PersonalizationFeedbackKind.HELPFUL -> {
                outcomeSummary = "Recorded positive feedback (no private chat added to training data)."
            }
        }

        val event = PersonalizationFeedbackEvent(
            id = "fb_${UUID.randomUUID().toString().take(8)}",
            ownerId = safeOwner,
            kind = kind,
            targetPreferenceId = targetPreferenceId,
            targetSuggestionId = targetSuggestionId,
            note = note.trim().take(200),
            split = split,
            outcomeSummary = outcomeSummary,
            timestampMillis = nowMillis
        )

        return FeedbackApplicationResult(
            accepted = true,
            event = event,
            updatedPreference = updatedPref,
            dismissSuggestionId = dismissSug
        )
    }

    private fun tokenize(text: String): Set<String> = text
        .lowercase()
        .split(Regex("""[^a-z0-9]+"""))
        .filter { it.length >= 3 }
        .toSet()
}
