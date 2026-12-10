package com.example.domain.memory

import com.example.data.local.OwnerMemoryIntelligenceSnapshot
import com.example.data.model.MemoryCertainty
import com.example.data.model.MemoryItem
import com.example.data.model.MemoryLayer
import java.security.MessageDigest
import kotlin.math.pow

sealed interface PolicyFormationOutcome {
    data class AutoSaved(
        val memory: MemoryItem,
        val metadata: MemoryLifecycleMetadata
    ) : PolicyFormationOutcome

    data class SupersedeUpdate(
        val supersededOldMemory: MemoryItem,
        val updatedOldMetadata: MemoryLifecycleMetadata,
        val replacementMemory: MemoryItem,
        val replacementMetadata: MemoryLifecycleMetadata
    ) : PolicyFormationOutcome

    data class PendingSuggestion(
        val candidate: MemoryCandidateSuggestion
    ) : PolicyFormationOutcome

    data class ConflictDetected(
        val candidate: MemoryCandidateSuggestion,
        val conflict: MemoryConflictItem
    ) : PolicyFormationOutcome

    data class DuplicateReinforced(
        val existing: MemoryItem,
        val updatedMetadata: MemoryLifecycleMetadata
    ) : PolicyFormationOutcome

    data class RejectedSensitive(
        val sensitivity: MemorySensitivity,
        val reason: String
    ) : PolicyFormationOutcome

    data class Ignored(val reason: String) : PolicyFormationOutcome
}

/**
 * Pure Kotlin Phase 33 Memory Intelligence domain logic:
 * - Explainable importance scoring & conservative decay
 * - Lifecycle expiration sweeps & version history preservation
 * - Duplicate prevention & non-destructive conflict / supersession handling
 * - Consent-gated extraction (inferred observations stay PENDING_APPROVAL until approved)
 */
object MemoryIntelligenceEngine {

    private val REMEMBER_PREFIX = Regex(
        """(?i)^\s*(?:please\s+)?(?:remember\s+(?:that|this)?|save\s+this\s+to\s+memory|note\s+that)\s*[:\-]?\s*(.+)$"""
    )
    private val CORRECTION_CUES = Regex(
        """(?i)\b(?:actually|correction|instead|not\s+anymore|switched\s+to|moved\s+to|no\s+longer|now\s+i|changed\s+to)\b"""
    )
    private val SHORT_TERM_CUES = listOf(
        "this week", "next week", "tomorrow", "today", "right now", "temporarily", "tonight", "visiting "
    )

    fun scoreImportance(
        layer: MemoryLayer,
        confirmed: Boolean,
        pinned: Boolean = false,
        observationCount: Int = 1
    ): Float {
        val layerWeight = when (layer) {
            MemoryLayer.PROCEDURAL -> 0.90f
            MemoryLayer.PROJECT -> 0.85f
            MemoryLayer.INTERACTION -> 0.85f
            MemoryLayer.SEMANTIC -> 0.78f
            MemoryLayer.EPISODIC -> 0.65f
            MemoryLayer.SHORT_TERM -> 0.40f
        }
        val certaintyWeight = if (confirmed) 0.95f else 0.52f
        val repBonus = minOf(0.12f, maxOf(0, observationCount - 1) * 0.04f)
        val pinBonus = if (pinned) 0.10f else 0f
        return (0.45f * layerWeight + 0.45f * certaintyWeight + repBonus + pinBonus).coerceIn(0.05f, 1.0f)
    }

    fun computeDecayedImportance(
        meta: MemoryLifecycleMetadata,
        layer: MemoryLayer,
        confirmed: Boolean,
        nowMs: Long
    ): Float {
        if (meta.pinned) return maxOf(meta.importanceScore, 0.85f)
        val anchor = maxOf(meta.lastAccessedAtMs, meta.updatedAtMs, meta.createdAtMs)
        if (anchor <= 0L || nowMs <= anchor) return meta.importanceScore
        val elapsedDays = (nowMs - anchor).toDouble() / 86_400_000.0
        val halfLifeDays = when (layer) {
            MemoryLayer.SHORT_TERM -> 7.0
            MemoryLayer.EPISODIC -> 60.0
            MemoryLayer.SEMANTIC -> 180.0
            MemoryLayer.PROJECT -> 150.0
            MemoryLayer.INTERACTION -> 240.0
            MemoryLayer.PROCEDURAL -> 240.0
        }
        val decay = 0.5.pow(elapsedDays / halfLifeDays).toFloat()
        val floor = if (confirmed) 0.25f else 0.10f
        val accessBoost = minOf(0.15f, meta.accessCount * 0.025f)
        return maxOf(floor, meta.importanceScore * decay + accessBoost).coerceAtMost(1.0f)
    }

    fun resolveDefaultRetention(
        layer: MemoryLayer,
        confirmed: Boolean,
        content: String,
        settings: MemoryIntelligenceSettings
    ): MemoryRetentionPolicy {
        val lower = content.lowercase()
        if (layer == MemoryLayer.SHORT_TERM || SHORT_TERM_CUES.any { lower.contains(it) }) {
            return MemoryRetentionPolicy.TRANSIENT_7D
        }
        if (!confirmed) return MemoryRetentionPolicy.SHORT_30D
        return settings.defaultRetentionPolicy
    }

    fun deriveTopicKey(content: String, layer: MemoryLayer): String {
        val lower = content.lowercase()
        return when {
            listOf("hinglish", "hindi", "english", "spanish", "french").any { lower.contains(it) } -> "pref:language"
            listOf("short", "concise", "brief", "detailed", "in-depth").any { lower.contains(it) } -> "pref:verbosity"
            listOf("live in", "lives in", "lived in", "resides in", "moved to", "based in", "from ").any { lower.contains(it) } -> "fact:location"
            listOf("vegetarian", "vegan", "don't eat meat").any { lower.contains(it) } -> "fact:diet"
            listOf("flutter", "kotlin", "compose", "react", "vue", "swift", "python", "rust").any { lower.contains(it) } -> "project:tech_stack"
            else -> {
                val stop = setOf("i", "am", "im", "the", "a", "an", "to", "in", "my", "is", "are", "for", "and", "user")
                val words = Regex("[a-z0-9]+").findAll(lower)
                    .map { it.value }
                    .filter { it !in stop }
                    .take(6)
                    .toList()
                "${layer.name.lowercase()}:${if (words.isEmpty()) "general" else words.joinToString("_")}"
            }
        }
    }

    fun evaluateUserMessage(
        ownerId: String,
        userMessage: String,
        conversationId: String,
        existingMemories: List<MemoryItem>,
        snapshot: OwnerMemoryIntelligenceSnapshot,
        nowMs: Long = System.currentTimeMillis()
    ): PolicyFormationOutcome {
        val settings = snapshot.settings
        if (!settings.memoryEnabled) {
            return PolicyFormationOutcome.Ignored("Memory intelligence is paused.")
        }

        val trimmed = userMessage.trim()
        if (trimmed.length < 5) return PolicyFormationOutcome.Ignored("Too short")

        val explicitCmdMatch = REMEMBER_PREFIX.find(trimmed)
        val isExplicitCommand = explicitCmdMatch != null
        val targetText = explicitCmdMatch?.groupValues?.getOrNull(1)?.trim().orEmpty().ifBlank { trimmed }

        val sensitivity = MemoryPrivacyFilter.classifySensitivity(targetText)
        if (!MemoryPrivacyFilter.isAllowedForMemoryCreation(
                text = targetText,
                allowSensitivePersonalWithConsent = settings.allowSensitivePersonalWithConsent,
                userExplicitlyRequested = isExplicitCommand
            )
        ) {
            return PolicyFormationOutcome.RejectedSensitive(
                sensitivity = sensitivity,
                reason = if (sensitivity == MemorySensitivity.CREDENTIAL_SECRET) {
                    "Blocked: passwords, API keys, tokens, and financial numbers are never saved to memory."
                } else {
                    "Blocked: sensitive personal disclosures (health, politics, religion) are excluded from auto-memory."
                }
            )
        }

        val rawExtracted = MemoryFormationEngine.extractMemoryFromUserMessage(targetText, emptyList())
        val extractedItem: MemoryItem? = when {
            rawExtracted is MemoryFormationResult.NewMemory -> rawExtracted.memory
            isExplicitCommand && targetText.length >= 4 -> MemoryItem(
                category = "Fact",
                content = targetText.take(240),
                confidence = MemoryCertainty.CONFIRMED.displayName,
                layer = inferLayerForText(targetText, settings.allowProceduralMemories).name,
                sourceContext = "Explicit user request: \"$trimmed\"",
                ownerId = ownerId
            )
            else -> null
        }

        if (extractedItem == null) {
            return PolicyFormationOutcome.Ignored("No durable memory signal found.")
        }

        if (!isExplicitCommand && !settings.autoSuggestEnabled && !settings.autoSaveExplicit) {
            return PolicyFormationOutcome.Ignored("Auto-suggest and auto-save are disabled.")
        }

        val effectiveLayer = MemoryLayer.fromString(extractedItem.layer).let {
            if (it == MemoryLayer.PROCEDURAL && !settings.allowProceduralMemories) MemoryLayer.SEMANTIC else it
        }
        val effectiveContent = extractedItem.content.trim()
        val normNew = normalizeKey(effectiveContent)

        // Check active non-deleted, non-expired existing memories
        val activeExisting = existingMemories.filter { item ->
            val meta = snapshot.metadataByCloudId[item.cloudId]
            !item.isDeleted && (meta == null || meta.isRetrievable(nowMs))
        }

        for (ex in activeExisting) {
            if (normalizeKey(ex.content) == normNew || jaccardSimilarity(ex.content, effectiveContent) >= 0.85) {
                val prevMeta = snapshot.metadataByCloudId[ex.cloudId] ?: defaultMetaFor(ex, nowMs)
                val updatedMeta = prevMeta.copy(
                    observationCount = prevMeta.observationCount + 1,
                    updatedAtMs = nowMs
                )
                return PolicyFormationOutcome.DuplicateReinforced(ex, updatedMeta)
            }
        }

        val topicKey = deriveTopicKey(effectiveContent, effectiveLayer)
        val retention = resolveDefaultRetention(effectiveLayer, true, effectiveContent, settings)
        val expiresAt = retention.ttlMs?.let { nowMs + it }
        val isCorrection = CORRECTION_CUES.containsMatchIn(trimmed)
        val conflictingExisting = activeExisting.find { ex ->
            val exMeta = snapshot.metadataByCloudId[ex.cloudId]
            val sameTopic = exMeta?.topicKey?.isNotBlank() == true && exMeta.topicKey == topicKey
            sameTopic || isValueContradiction(ex.content, effectiveContent)
        }

        val requiresApproval = when {
            effectiveLayer == MemoryLayer.SHORT_TERM && !isExplicitCommand -> true
            isExplicitCommand -> false
            settings.autoSaveExplicit -> false
            else -> true
        }

        if (conflictingExisting != null) {
            if (isCorrection && isExplicitCommand) {
                return buildSupersedeOutcome(
                    ownerId = ownerId,
                    oldItem = conflictingExisting,
                    oldMeta = snapshot.metadataByCloudId[conflictingExisting.cloudId] ?: defaultMetaFor(conflictingExisting, nowMs),
                    newContent = effectiveContent,
                    category = extractedItem.category,
                    layer = effectiveLayer,
                    retention = retention,
                    sensitivity = sensitivity,
                    topicKey = topicKey,
                    conversationId = conversationId,
                    sourceExcerpt = trimmed.take(180),
                    nowMs = nowMs
                )
            }
            val candId = stableHash("cand:$ownerId:$effectiveContent:$nowMs")
            val candidate = MemoryCandidateSuggestion(
                candidateId = candId,
                ownerId = ownerId,
                content = effectiveContent,
                category = extractedItem.category,
                layer = effectiveLayer.name,
                certainty = MemoryCertainty.CONFIRMED.displayName,
                sensitivity = sensitivity,
                retentionPolicy = retention,
                importanceScore = scoreImportance(effectiveLayer, confirmed = true),
                confidenceScore = 0.85f,
                sourceConversationId = conversationId,
                sourceExcerpt = trimmed.take(180),
                topicKey = topicKey,
                isExplicitCorrection = isCorrection,
                expiresAtMs = expiresAt,
                createdAtMs = nowMs,
                rationale = "Conflicts with an existing active memory; review recommended."
            )
            val conflict = MemoryConflictItem(
                conflictId = stableHash("conf:$ownerId:${conflictingExisting.cloudId}:$nowMs"),
                ownerId = ownerId,
                existingMemoryId = conflictingExisting.id,
                existingMemoryCloudId = conflictingExisting.cloudId,
                conflictingCandidateId = candId,
                existingContent = conflictingExisting.content,
                newContent = effectiveContent,
                topicKey = topicKey,
                status = "OPEN",
                createdAtMs = nowMs
            )
            return PolicyFormationOutcome.ConflictDetected(candidate, conflict)
        }

        if (requiresApproval) {
            val cand = MemoryCandidateSuggestion(
                candidateId = stableHash("cand:$ownerId:$effectiveContent:$nowMs"),
                ownerId = ownerId,
                content = effectiveContent,
                category = extractedItem.category,
                layer = effectiveLayer.name,
                certainty = MemoryCertainty.CONFIRMED.displayName,
                sensitivity = sensitivity,
                retentionPolicy = retention,
                importanceScore = scoreImportance(effectiveLayer, confirmed = true),
                confidenceScore = 0.86f,
                sourceConversationId = conversationId,
                sourceExcerpt = trimmed.take(180),
                topicKey = topicKey,
                isExplicitCorrection = isCorrection,
                expiresAtMs = expiresAt,
                createdAtMs = nowMs,
                rationale = "Suggested from your message (${effectiveLayer.displayName})."
            )
            return PolicyFormationOutcome.PendingSuggestion(cand)
        }

        val newMemory = extractedItem.copy(
            layer = effectiveLayer.name,
            ownerId = ownerId,
            timestamp = nowMs,
            updatedAt = nowMs
        )
        val newMeta = MemoryLifecycleMetadata(
            memoryCloudId = newMemory.cloudId,
            ownerId = ownerId,
            lifecycleState = MemoryLifecycleState.ACTIVE,
            retentionPolicy = retention,
            sensitivity = sensitivity,
            importanceScore = scoreImportance(effectiveLayer, confirmed = true),
            topicKey = topicKey,
            sourceConversationId = conversationId,
            sourceExcerpt = trimmed.take(180),
            expiresAtMs = expiresAt,
            createdAtMs = nowMs,
            updatedAtMs = nowMs,
            lastAccessedAtMs = nowMs,
            versionHistory = listOf(
                MemoryVersionSnapshot(1, newMemory.content, MemoryLifecycleState.ACTIVE, nowMs, "Created from explicit command")
            )
        )
        return PolicyFormationOutcome.AutoSaved(newMemory, newMeta)
    }

    fun buildSupersedeOutcome(
        ownerId: String,
        oldItem: MemoryItem,
        oldMeta: MemoryLifecycleMetadata,
        newContent: String,
        category: String,
        layer: MemoryLayer,
        retention: MemoryRetentionPolicy,
        sensitivity: MemorySensitivity,
        topicKey: String,
        conversationId: String,
        sourceExcerpt: String,
        nowMs: Long
    ): PolicyFormationOutcome.SupersedeUpdate {
        val replacement = MemoryItem(
            category = category,
            content = newContent,
            confidence = MemoryCertainty.CONFIRMED.displayName,
            layer = layer.name,
            timestamp = nowMs,
            updatedAt = nowMs,
            sourceContext = "Updated by user (supersedes prior memory)",
            ownerId = ownerId
        )
        val updatedOldItem = oldItem.copy(
            isDeleted = true,
            updatedAt = nowMs
        )
        val updatedOldMeta = oldMeta.copy(
            lifecycleState = MemoryLifecycleState.SUPERSEDED,
            supersededByCloudId = replacement.cloudId,
            version = oldMeta.version + 1,
            updatedAtMs = nowMs,
            versionHistory = oldMeta.versionHistory + MemoryVersionSnapshot(
                version = oldMeta.version + 1,
                content = oldItem.content,
                lifecycleState = MemoryLifecycleState.SUPERSEDED,
                updatedAtMs = nowMs,
                reason = "Superseded by explicit user update"
            )
        )
        val replacementMeta = MemoryLifecycleMetadata(
            memoryCloudId = replacement.cloudId,
            ownerId = ownerId,
            lifecycleState = MemoryLifecycleState.ACTIVE,
            retentionPolicy = retention,
            sensitivity = sensitivity,
            importanceScore = scoreImportance(layer, confirmed = true),
            topicKey = topicKey,
            sourceConversationId = conversationId,
            sourceExcerpt = sourceExcerpt,
            supersedesCloudId = oldItem.cloudId,
            expiresAtMs = retention.ttlMs?.let { nowMs + it },
            createdAtMs = nowMs,
            updatedAtMs = nowMs,
            lastAccessedAtMs = nowMs,
            versionHistory = listOf(
                MemoryVersionSnapshot(1, replacement.content, MemoryLifecycleState.ACTIVE, nowMs, "Supersedes prior memory")
            )
        )
        return PolicyFormationOutcome.SupersedeUpdate(updatedOldItem, updatedOldMeta, replacement, replacementMeta)
    }

    fun stageInferredHintAsCandidate(
        ownerId: String,
        category: String,
        content: String,
        sourceUserMessage: String,
        conversationId: String,
        settings: MemoryIntelligenceSettings,
        nowMs: Long = System.currentTimeMillis()
    ): MemoryCandidateSuggestion? {
        if (!settings.memoryEnabled || !settings.autoSuggestEnabled) return null
        val cleaned = content.trim()
        if (cleaned.length < 4) return null
        val sens = MemoryPrivacyFilter.classifySensitivity(cleaned)
        if (!MemoryPrivacyFilter.isAllowedForMemoryCreation(cleaned, settings.allowSensitivePersonalWithConsent, false)) {
            return null
        }
        val layer = MemoryLayer.fromString(category)
        val retention = MemoryRetentionPolicy.SHORT_30D
        return MemoryCandidateSuggestion(
            candidateId = stableHash("inf:$ownerId:$cleaned:$nowMs"),
            ownerId = ownerId,
            content = cleaned,
            category = category.ifBlank { layer.displayName },
            layer = layer.name,
            certainty = MemoryCertainty.INFERRED.displayName,
            sensitivity = sens,
            retentionPolicy = retention,
            importanceScore = scoreImportance(layer, confirmed = false),
            confidenceScore = 0.58f,
            sourceConversationId = conversationId,
            sourceExcerpt = sourceUserMessage.take(180),
            topicKey = deriveTopicKey(cleaned, layer),
            isExplicitCorrection = false,
            expiresAtMs = retention.ttlMs?.let { nowMs + it },
            createdAtMs = nowMs,
            rationale = "Observed pattern pending your approval (never auto-confirmed)."
        )
    }

    fun sweepExpirations(
        memories: List<MemoryItem>,
        snapshot: OwnerMemoryIntelligenceSnapshot,
        nowMs: Long
    ): Pair<OwnerMemoryIntelligenceSnapshot, Boolean> {
        var changed = false
        val updatedMeta = snapshot.metadataByCloudId.toMutableMap()
        memories.forEach { m ->
            val meta = updatedMeta[m.cloudId]
            if (meta != null && meta.lifecycleState == MemoryLifecycleState.ACTIVE &&
                meta.expiresAtMs != null && nowMs >= meta.expiresAtMs
            ) {
                updatedMeta[m.cloudId] = meta.copy(
                    lifecycleState = MemoryLifecycleState.EXPIRED,
                    version = meta.version + 1,
                    updatedAtMs = nowMs,
                    versionHistory = meta.versionHistory + MemoryVersionSnapshot(
                        version = meta.version + 1,
                        content = m.content,
                        lifecycleState = MemoryLifecycleState.EXPIRED,
                        updatedAtMs = nowMs,
                        reason = "Retention period expired"
                    )
                )
                changed = true
            }
        }
        return if (changed) snapshot.copy(metadataByCloudId = updatedMeta) to true else snapshot to false
    }

    fun resolveEngineState(
        memories: List<MemoryItem>,
        snapshot: OwnerMemoryIntelligenceSnapshot,
        nowMs: Long = System.currentTimeMillis()
    ): MemoryEngineState {
        if (!snapshot.settings.memoryEnabled) return MemoryEngineState.DISABLED
        if (snapshot.pendingCandidates.isNotEmpty() || snapshot.conflicts.any { it.status == "OPEN" }) {
            return MemoryEngineState.PENDING_APPROVAL
        }
        val active = memories.filter { m ->
            val meta = snapshot.metadataByCloudId[m.cloudId]
            !m.isDeleted && (meta == null || meta.isRetrievable(nowMs))
        }
        if (active.isNotEmpty()) return MemoryEngineState.ACTIVE
        return MemoryEngineState.EMPTY
    }

    fun buildStatus(
        ownerId: String,
        memories: List<MemoryItem>,
        snapshot: OwnerMemoryIntelligenceSnapshot,
        nowMs: Long = System.currentTimeMillis()
    ): MemoryIntelligenceStatus {
        val activeCount = memories.count { m ->
            val meta = snapshot.metadataByCloudId[m.cloudId]
            !m.isDeleted && (meta == null || meta.isRetrievable(nowMs))
        }
        val expiredCount = snapshot.metadataByCloudId.values.count {
            it.lifecycleState == MemoryLifecycleState.EXPIRED ||
                (it.lifecycleState == MemoryLifecycleState.ACTIVE && it.expiresAtMs != null && nowMs >= it.expiresAtMs)
        }
        val outdatedCount = snapshot.metadataByCloudId.values.count {
            it.lifecycleState == MemoryLifecycleState.OUTDATED || it.lifecycleState == MemoryLifecycleState.SUPERSEDED
        }
        return MemoryIntelligenceStatus(
            ownerId = ownerId,
            engineState = resolveEngineState(memories, snapshot, nowMs),
            retrievalMode = if (snapshot.settings.memoryEnabled) MemoryRetrievalMode.KEYWORD_ONLY else MemoryRetrievalMode.DISABLED,
            activeCount = activeCount,
            pendingApprovalCount = snapshot.pendingCandidates.size,
            openConflictCount = snapshot.conflicts.count { it.status == "OPEN" },
            outdatedOrSupersededCount = outdatedCount,
            expiredCount = expiredCount,
            lastRejectionNotice = snapshot.lastRejectionNotice,
            settings = snapshot.settings
        )
    }

    fun defaultMetaFor(item: MemoryItem, nowMs: Long): MemoryLifecycleMetadata {
        return MemoryLifecycleMetadata(
            memoryCloudId = item.cloudId,
            ownerId = item.ownerId,
            lifecycleState = if (item.isDeleted) MemoryLifecycleState.DELETED else MemoryLifecycleState.ACTIVE,
            retentionPolicy = MemoryRetentionPolicy.STANDARD_180D,
            sensitivity = MemorySensitivity.SAFE,
            importanceScore = scoreImportance(item.memoryLayer, item.isConfirmed),
            topicKey = deriveTopicKey(item.content, item.memoryLayer),
            createdAtMs = item.timestamp,
            updatedAtMs = item.updatedAt.takeIf { it > 0L } ?: nowMs,
            lastAccessedAtMs = item.lastAccessedAt.takeIf { it > 0L } ?: nowMs
        )
    }

    private fun inferLayerForText(text: String, allowProcedural: Boolean): MemoryLayer {
        val lower = text.lowercase()
        return when {
            SHORT_TERM_CUES.any { lower.contains(it) } -> MemoryLayer.SHORT_TERM
            allowProcedural && listOf("always ", "never ", "step-by-step", "use kotlin", "use compose", "prefer ")
                .any { lower.contains(it) } -> MemoryLayer.PROCEDURAL
            listOf("hinglish", "hindi", "english", "concise", "short answers").any { lower.contains(it) } -> MemoryLayer.INTERACTION
            listOf("building ", "working on ", "project", "app ").any { lower.contains(it) } -> MemoryLayer.PROJECT
            else -> MemoryLayer.SEMANTIC
        }
    }

    private fun isValueContradiction(oldText: String, newText: String): Boolean {
        val o = oldText.lowercase()
        val n = newText.lowercase()
        val langs = listOf("hinglish", "hindi", "english")
        val ol = langs.find { o.contains(it) }
        val nl = langs.find { n.contains(it) }
        if (ol != null && nl != null && ol != nl) return true

        val locCues = listOf("live in", "lives in", "lived in", "resides in", "moved to", "based in", "from ")
        if (locCues.any { o.contains(it) } && locCues.any { n.contains(it) }) return true

        val stacks = listOf("flutter", "kotlin", "compose", "react", "vue", "swift")
        val os = stacks.find { o.contains(it) }
        val ns = stacks.find { n.contains(it) }
        if (os != null && ns != null && os != ns) return true

        return false
    }

    private fun normalizeKey(text: String): String =
        text.lowercase().replace(Regex("[^a-z0-9]+"), " ").trim()

    private fun jaccardSimilarity(a: String, b: String): Double {
        val stop = setOf("i", "am", "im", "the", "a", "an", "to", "in", "my", "is", "are", "for", "and", "user")
        fun toks(s: String) = Regex("[a-z0-9]+").findAll(s.lowercase())
            .map { it.value }
            .filter { (it.length >= 2 || it.all(Char::isDigit)) && it !in stop }
            .toSet()
        val ta = toks(a)
        val tb = toks(b)
        if (ta.isEmpty() || tb.isEmpty()) return 0.0
        val inter = (ta intersect tb).size.toDouble()
        val union = (ta union tb).size.toDouble()
        return if (union > 0.0) inter / union else 0.0
    }

    private fun stableHash(seed: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(seed.toByteArray())
        return digest.joinToString("") { "%02x".format(it) }.take(16)
    }
}
