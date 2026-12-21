package com.example.domain.personalization

import com.example.data.model.MemoryItem
import com.example.data.model.MemoryLayer
import com.example.domain.conversation.EmotionAnalysisResult
import com.example.domain.conversation.EmotionAssessmentState
import com.example.domain.conversation.EmotionCategory
import com.example.domain.knowledge.intel.RetrievedContentSanitizer
import com.example.domain.memory.MemoryPrivacyFilter
import java.util.UUID

/**
 * Phase 46 Controlled Preference Learning & Adaptive Communication Engine.
 *
 * Reuses Phase 33 MemoryPrivacyFilter & MemoryItem and Phase 34 EmotionAnalysisResult.
 * Never auto-promotes repeated behavior to a confirmed fact without user approval,
 * never stores sensitive personal attributes without explicit consent, and ALWAYS
 * lets current-message instructions override stored preferences.
 */
object PreferenceLearningEngine {

    const val DEFAULT_INFERRED_TTL_MS = 30L * 24L * 3600L * 1000L // 30 days
    const val DEFAULT_CONFIRMED_TTL_MS = 365L * 24L * 3600L * 1000L // 365 days

    fun evaluateUpdate(
        ownerId: String,
        category: PreferenceCategory,
        key: String,
        rawValue: String,
        provenance: PreferenceProvenance,
        existing: List<UserPreferenceRecord>,
        nowMillis: Long,
        explicitSensitiveConsent: Boolean = false,
        sourceNote: String = ""
    ): PreferenceUpdateOutcome {
        val safeOwner = ownerId.trim()
        if (safeOwner.isBlank()) {
            return PreferenceUpdateOutcome(saved = false, blockedReason = "Missing trusted owner identity.")
        }

        // Temporary instructions MUST NEVER be persisted as stored preferences.
        if (provenance == PreferenceProvenance.TEMPORARY_INSTRUCTION) {
            return PreferenceUpdateOutcome(
                saved = false,
                blockedReason = "Temporary instructions apply to the current turn only and are not persisted."
            )
        }

        val san = RetrievedContentSanitizer.sanitize(rawValue, maxChars = 240)
        val cleanKey = key.trim().lowercase().replace(Regex("""[^a-z0-9_.-]+"""), "_").take(64)
        val cleanValue = san.sanitizedText.trim()
        if (cleanKey.isBlank() || cleanValue.isBlank()) {
            return PreferenceUpdateOutcome(saved = false, blockedReason = "Preference key and value must be non-empty.")
        }

        // Strict sensitive-data & credential gate (Phase 33 reuse).
        val userExplicit = provenance == PreferenceProvenance.EXPLICITLY_STATED ||
            provenance == PreferenceProvenance.USER_CORRECTED
        if (!MemoryPrivacyFilter.isAllowedForMemoryCreation(
                rawValue,
                allowSensitivePersonalWithConsent = explicitSensitiveConsent,
                userExplicitlyRequested = userExplicit
            )
        ) {
            return PreferenceUpdateOutcome(
                saved = false,
                blockedReason = "Blocked sensitive personal attribute or credential from preference storage."
            )
        }

        val currentSame = existing.firstOrNull {
            it.ownerId == safeOwner && it.category == category && it.key == cleanKey
        }

        // Conflict resolution: never let weaker provenance silently overwrite stronger provenance.
        if (currentSame != null &&
            currentSame.provenance != PreferenceProvenance.OUTDATED &&
            currentSame.provenance.priorityRank > provenance.priorityRank
        ) {
            return PreferenceUpdateOutcome(
                saved = false,
                record = currentSame,
                conflictNote = "Existing ${currentSame.provenance.displayLabel} preference takes priority over ${provenance.displayLabel}.",
                requiresUserConfirmation = true
            )
        }

        val conflictNote = if (currentSame != null && !currentSame.value.equals(cleanValue, ignoreCase = true)) {
            "Replaced prior value '${currentSame.value}' (${currentSame.provenance.displayLabel}) with '$cleanValue' (${provenance.displayLabel})."
        } else null

        val observedCount = if (currentSame != null && currentSame.value.equals(cleanValue, ignoreCase = true)) {
            currentSame.observedCount + 1
        } else 1

        // Repeated behavior NEVER auto-promotes to confirmedByUser = true.
        val confirmed = provenance == PreferenceProvenance.EXPLICITLY_STATED ||
            provenance == PreferenceProvenance.USER_CORRECTED
        val confidence = when (provenance) {
            PreferenceProvenance.USER_CORRECTED -> 1.0f
            PreferenceProvenance.EXPLICITLY_STATED -> 0.95f
            PreferenceProvenance.REPEATED_BEHAVIOR -> (0.45f + observedCount * 0.08f).coerceAtMost(0.79f)
            PreferenceProvenance.UNCERTAIN_INFERENCE -> 0.35f
            PreferenceProvenance.OUTDATED -> 0.1f
            PreferenceProvenance.TEMPORARY_INSTRUCTION -> 0f
        }
        val ttl = if (confirmed) DEFAULT_CONFIRMED_TTL_MS else DEFAULT_INFERRED_TTL_MS

        val record = UserPreferenceRecord(
            id = currentSame?.id ?: "pref_${UUID.randomUUID().toString().take(10)}",
            ownerId = safeOwner,
            category = category,
            key = cleanKey,
            value = cleanValue,
            provenance = provenance,
            confidence = confidence,
            observedCount = observedCount,
            confirmedByUser = confirmed,
            createdAtMillis = currentSame?.createdAtMillis ?: nowMillis,
            updatedAtMillis = nowMillis,
            expiresAtMillis = nowMillis + ttl,
            sourceNote = RetrievedContentSanitizer.sanitize(sourceNote, maxChars = 140).sanitizedText
        )

        return PreferenceUpdateOutcome(
            saved = true,
            record = record,
            conflictNote = conflictNote,
            requiresUserConfirmation = !confirmed && provenance == PreferenceProvenance.REPEATED_BEHAVIOR
        )
    }

    fun expireOutdated(
        records: List<UserPreferenceRecord>,
        nowMillis: Long
    ): List<UserPreferenceRecord> = records.map { rec ->
        val expired = rec.expiresAtMillis != null && nowMillis > rec.expiresAtMillis
        if (expired && rec.provenance != PreferenceProvenance.OUTDATED) {
            rec.copy(provenance = PreferenceProvenance.OUTDATED, confidence = rec.confidence.coerceAtMost(0.2f))
        } else rec
    }

    /**
     * Reads existing Phase 33 MemoryItem records directly so NO duplicate memory table is created.
     */
    fun deriveFromMemories(
        ownerId: String,
        memories: List<MemoryItem>,
        nowMillis: Long
    ): List<UserPreferenceRecord> {
        val safeOwner = ownerId.trim()
        if (safeOwner.isBlank()) return emptyList()
        return memories
            .filter { !it.isDeleted && it.ownerId == safeOwner && it.content.isNotBlank() }
            .filter {
                it.memoryLayer == MemoryLayer.INTERACTION ||
                    it.memoryLayer == MemoryLayer.PROCEDURAL ||
                    it.category.equals("Preference", ignoreCase = true) ||
                    it.category.equals("Language", ignoreCase = true) ||
                    it.category.equals("Style", ignoreCase = true)
            }
            .mapNotNull { mem ->
                val cat = when {
                    mem.category.equals("Language", ignoreCase = true) -> PreferenceCategory.LANGUAGE
                    mem.category.equals("Style", ignoreCase = true) -> PreferenceCategory.COMMUNICATION
                    mem.memoryLayer == MemoryLayer.PROCEDURAL -> PreferenceCategory.FORMATTING
                    mem.memoryLayer == MemoryLayer.INTERACTION -> PreferenceCategory.INTERACTION_STYLE
                    else -> PreferenceCategory.COMMUNICATION
                }
                val prov = if (mem.isConfirmed) {
                    PreferenceProvenance.EXPLICITLY_STATED
                } else {
                    PreferenceProvenance.UNCERTAIN_INFERENCE
                }
                val key = "mem_${mem.id}_${cat.id}"
                val outcome = evaluateUpdate(
                    ownerId = safeOwner,
                    category = cat,
                    key = key,
                    rawValue = mem.content,
                    provenance = prov,
                    existing = emptyList(),
                    nowMillis = mem.timestamp,
                    sourceNote = "Derived from Phase 33 Memory #${mem.id}"
                )
                outcome.record?.copy(
                    expiresAtMillis = nowMillis + if (mem.isConfirmed) DEFAULT_CONFIRMED_TTL_MS else DEFAULT_INFERRED_TTL_MS
                )
            }
    }

    /**
     * Builds an adaptive communication plan blending stored preferences,
     * current-turn overrides (HIGHEST PRIORITY), voice/text continuity,
     * and cautious Phase 34 emotional awareness.
     */
    fun buildCommunicationPlan(
        ownerId: String,
        preferences: List<UserPreferenceRecord>,
        currentMessageOverride: TemporaryTurnOverride = TemporaryTurnOverride(),
        emotion: EmotionAnalysisResult? = null,
        isVoiceOutput: Boolean = false
    ): AdaptiveCommunicationPlan {
        val active = preferences
            .filter { it.ownerId == ownerId && it.provenance != PreferenceProvenance.OUTDATED }
            .sortedByDescending { it.provenance.priorityRank }

        val applied = mutableListOf<String>()
        fun pick(cat: PreferenceCategory, fallback: String): String {
            val found = active.firstOrNull { it.category == cat && (it.confirmedByUser || it.confidence >= 0.55f) }
            return if (found != null) {
                applied.add(found.id)
                found.value
            } else fallback
        }

        val storedLength = pick(PreferenceCategory.RESPONSE_LENGTH, if (isVoiceOutput) "concise" else "balanced")
        val storedDepth = pick(PreferenceCategory.EXPLANATION_DEPTH, "intermediate")
        val storedLang = pick(PreferenceCategory.LANGUAGE, "English")
        val storedFmt = pick(PreferenceCategory.FORMATTING, if (isVoiceOutput) "spoken_plain" else "structured_clean")
        val storedTone = pick(PreferenceCategory.COMMUNICATION, "warm_natural")

        val hasOverride = listOf(
            currentMessageOverride.preferredLength,
            currentMessageOverride.preferredDepth,
            currentMessageOverride.languageHint,
            currentMessageOverride.formattingHint,
            currentMessageOverride.toneHint
        ).any { !it.isNullOrBlank() }

        // Current message instructions ALWAYS beat stored preferences!
        val effectiveLength = currentMessageOverride.preferredLength?.takeIf { it.isNotBlank() } ?: storedLength
        val effectiveDepth = currentMessageOverride.preferredDepth?.takeIf { it.isNotBlank() } ?: storedDepth
        val effectiveLang = currentMessageOverride.languageHint?.takeIf { it.isNotBlank() } ?: storedLang
        val effectiveFmt = if (isVoiceOutput) {
            "spoken_plain"
        } else {
            currentMessageOverride.formattingHint?.takeIf { it.isNotBlank() } ?: storedFmt
        }

        val (effectiveTone, empathyNote) = when {
            emotion != null && emotion.correctedByUser ->
                "respect_user_correction" to "User corrected emotion interpretation; adapt smoothly without defending prior guesses."
            emotion != null && emotion.isDistress ->
                "grounded_safe" to "Stay calm, warm, and non-diagnostic; encourage trusted human support if needed."
            emotion != null && emotion.assessmentState !in setOf(
                EmotionAssessmentState.NEUTRAL,
                EmotionAssessmentState.INSUFFICIENT_CONTEXT,
                EmotionAssessmentState.UNCERTAIN
            ) && emotion.primaryEmotion == EmotionCategory.FRUSTRATED_ANNOYED ->
                "calm_direct" to "Acknowledge frustration briefly (uncertain inference — do not claim to know feelings) and focus on the clearest next step."
            emotion != null && emotion.assessmentState == EmotionAssessmentState.POSSIBLE_EMOTION ->
                (currentMessageOverride.toneHint?.takeIf { it.isNotBlank() } ?: storedTone) to "Possible emotional signal noted cautiously; keep response grounded."
            else ->
                (currentMessageOverride.toneHint?.takeIf { it.isNotBlank() } ?: storedTone) to ""
        }

        val summary = buildString {
            append("length=$effectiveLength, depth=$effectiveDepth, lang=$effectiveLang, fmt=$effectiveFmt, tone=$effectiveTone")
            if (hasOverride) append(" [current-turn override active]")
            if (isVoiceOutput) append(" [voice-optimized]")
            if (empathyNote.isNotBlank()) append(" | $empathyNote")
        }

        return AdaptiveCommunicationPlan(
            effectiveLength = effectiveLength,
            effectiveDepth = effectiveDepth,
            languageHint = effectiveLang,
            formattingStyle = effectiveFmt,
            toneHint = effectiveTone,
            isVoiceOutput = isVoiceOutput,
            empathyNote = empathyNote,
            emotionInterpretationCautious = true,
            appliedPreferenceIds = applied.distinct(),
            overriddenByCurrentMessage = hasOverride,
            directiveSummary = summary
        )
    }

    fun extractTemporaryOverride(message: String): TemporaryTurnOverride {
        val lower = message.lowercase()
        val length = when {
            Regex("""\b(be concise|keep it short|briefly|short answer|in one line|tldr|tl;dr|chhota answer)\b""").containsMatchIn(lower) -> "concise"
            Regex("""\b(in detail|detailed|deep dive|thoroughly|comprehensive|step by step)\b""").containsMatchIn(lower) -> "detailed"
            else -> null
        }
        val depth = when {
            Regex("""\b(eli5|beginner|for beginners|simply|like i'm new|aasan bhasha)\b""").containsMatchIn(lower) -> "beginner"
            Regex("""\b(advanced|expert level|production grade|deep technical)\b""").containsMatchIn(lower) -> "advanced"
            else -> null
        }
        val lang = when {
            Regex("""\b(in hindi|hindi mein|हिंदी में)\b""").containsMatchIn(lower) -> "Hindi"
            Regex("""\b(in hinglish|hinglish mein)\b""").containsMatchIn(lower) -> "Hinglish"
            Regex("""\b(in english|english mein)\b""").containsMatchIn(lower) -> "English"
            else -> null
        }
        val fmt = when {
            Regex("""\b(bullet points|bullets|as a list)\b""").containsMatchIn(lower) -> "bullets"
            Regex("""\b(in a table|table format)\b""").containsMatchIn(lower) -> "table"
            else -> null
        }
        return TemporaryTurnOverride(
            preferredLength = length,
            preferredDepth = depth,
            languageHint = lang,
            formattingHint = fmt
        )
    }
}
