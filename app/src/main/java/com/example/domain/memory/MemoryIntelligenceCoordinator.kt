package com.example.domain.memory

import android.content.Context
import com.example.data.local.MemoryIntelligenceStore
import com.example.data.local.OwnerMemoryIntelligenceSnapshot
import com.example.data.model.MemoryCertainty
import com.example.data.model.MemoryItem
import com.example.data.model.MemoryLayer
import com.example.data.repository.YuzinRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

class MemoryIntelligenceCoordinator(
    appContext: Context,
    private val repository: YuzinRepository,
    private val scope: CoroutineScope
) {
    private val store = MemoryIntelligenceStore(appContext)
    private val mutationMutex = Mutex()

    private val _status = MutableStateFlow(MemoryIntelligenceStatus())
    val status: StateFlow<MemoryIntelligenceStatus> = _status.asStateFlow()

    private val _pendingCandidates = MutableStateFlow<List<MemoryCandidateSuggestion>>(emptyList())
    val pendingCandidates: StateFlow<List<MemoryCandidateSuggestion>> = _pendingCandidates.asStateFlow()

    private val _conflicts = MutableStateFlow<List<MemoryConflictItem>>(emptyList())
    val conflicts: StateFlow<List<MemoryConflictItem>> = _conflicts.asStateFlow()

    private val _lifecycleMetadata = MutableStateFlow<Map<String, MemoryLifecycleMetadata>>(emptyMap())
    val lifecycleMetadata: StateFlow<Map<String, MemoryLifecycleMetadata>> = _lifecycleMetadata.asStateFlow()

    private val _lastRejectionNotice = MutableStateFlow<String?>(null)
    val lastRejectionNotice: StateFlow<String?> = _lastRejectionNotice.asStateFlow()

    @Volatile
    private var latestSnapshot: OwnerMemoryIntelligenceSnapshot? = null

    init {
        scope.launch(Dispatchers.IO) {
            combine(
                repository.activeOwnerIdFlow,
                repository.allMemories
            ) { ownerId, memories ->
                ownerId to memories
            }.collect { (ownerId, memories) ->
                refreshForOwner(ownerId, memories)
            }
        }
    }

    private suspend fun <T> withIoLock(block: suspend () -> T): T =
        withContext(Dispatchers.IO) {
            mutationMutex.withLock { block() }
        }

    suspend fun refreshForOwner(
        ownerId: String,
        memories: List<MemoryItem>? = null,
        profileMemoryEnabled: Boolean? = null
    ) {
        withIoLock {
            val cleanOwner = ownerId.ifBlank { "local_user" }
            val resolvedMemories = memories ?: repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }
            val nowMs = System.currentTimeMillis()
            var snapshot = store.loadOwnerSnapshot(cleanOwner)
            if (profileMemoryEnabled != null && snapshot.settings.memoryEnabled != profileMemoryEnabled) {
                snapshot = snapshot.copy(
                    settings = snapshot.settings.copy(
                        memoryEnabled = profileMemoryEnabled,
                        updatedAtMs = nowMs
                    )
                )
                store.saveOwnerSnapshot(cleanOwner, snapshot)
            }
            val (swept, changed) = MemoryIntelligenceEngine.sweepExpirations(resolvedMemories, snapshot, nowMs)
            if (changed) {
                store.saveOwnerSnapshot(cleanOwner, swept)
                snapshot = swept
            }
            publishSnapshot(cleanOwner, resolvedMemories, snapshot, nowMs)
        }
    }

    suspend fun syncProfileMemoryEnabled(ownerId: String, enabled: Boolean) {
        withIoLock {
            val cleanOwner = ownerId.ifBlank { "local_user" }
            val nowMs = System.currentTimeMillis()
            val cur = store.loadOwnerSnapshot(cleanOwner)
            if (cur.settings.memoryEnabled != enabled) {
                val updated = cur.copy(
                    settings = cur.settings.copy(
                        memoryEnabled = enabled,
                        updatedAtMs = nowMs
                    )
                )
                store.saveOwnerSnapshot(cleanOwner, updated)
                val mems = repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }
                publishSnapshot(cleanOwner, mems, updated, nowMs)
            }
        }
    }

    suspend fun evaluateAndApplyUserMessage(
        ownerId: String,
        userMessage: String,
        conversationId: String,
        existingMemories: List<MemoryItem>,
        profileMemoryEnabled: Boolean
    ) {
        withIoLock {
            val cleanOwner = ownerId.ifBlank { "local_user" }
            val nowMs = System.currentTimeMillis()
            var snap = store.loadOwnerSnapshot(cleanOwner)
            val settingsChanged = snap.settings.memoryEnabled != profileMemoryEnabled
            if (settingsChanged) {
                snap = snap.copy(
                    settings = snap.settings.copy(memoryEnabled = profileMemoryEnabled, updatedAtMs = nowMs)
                )
            }
            val outcome = MemoryIntelligenceEngine.evaluateUserMessage(
                ownerId = cleanOwner,
                userMessage = userMessage,
                conversationId = conversationId,
                existingMemories = existingMemories,
                snapshot = snap,
                nowMs = nowMs
            )
            when (outcome) {
                is PolicyFormationOutcome.AutoSaved -> {
                    repository.addMemory(outcome.memory)
                    val updatedMeta = snap.metadataByCloudId + (outcome.metadata.memoryCloudId to outcome.metadata)
                    val nextSnap = snap.copy(metadataByCloudId = updatedMeta, lastRejectionNotice = null)
                    store.saveOwnerSnapshot(cleanOwner, nextSnap)
                    publishSnapshot(cleanOwner, repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }, nextSnap, nowMs)
                }

                is PolicyFormationOutcome.SupersedeUpdate -> {
                    val newMemory = outcome.replacementMemory
                    repository.addMemory(newMemory)
                    repository.deleteMemory(outcome.supersededOldMemory.id)
                    val updatedMeta = snap.metadataByCloudId +
                        (outcome.updatedOldMetadata.memoryCloudId to outcome.updatedOldMetadata) +
                        (outcome.replacementMetadata.memoryCloudId to outcome.replacementMetadata)
                    val nextSnap = snap.copy(metadataByCloudId = updatedMeta, lastRejectionNotice = null)
                    store.saveOwnerSnapshot(cleanOwner, nextSnap)
                    publishSnapshot(cleanOwner, repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }, nextSnap, nowMs)
                }

                is PolicyFormationOutcome.PendingSuggestion -> {
                    val deduped = snap.pendingCandidates.filterNot {
                        it.content.equals(outcome.candidate.content, ignoreCase = true)
                    }
                    val nextSnap = snap.copy(
                        pendingCandidates = (listOf(outcome.candidate) + deduped).take(100),
                        lastRejectionNotice = null
                    )
                    store.saveOwnerSnapshot(cleanOwner, nextSnap)
                    publishSnapshot(cleanOwner, existingMemories, nextSnap, nowMs)
                }

                is PolicyFormationOutcome.ConflictDetected -> {
                    val dedupedCands = snap.pendingCandidates.filterNot {
                        it.content.equals(outcome.candidate.content, ignoreCase = true)
                    }
                    val nextSnap = snap.copy(
                        pendingCandidates = (listOf(outcome.candidate) + dedupedCands).take(100),
                        conflicts = (listOf(outcome.conflict) + snap.conflicts).take(50),
                        lastRejectionNotice = null
                    )
                    store.saveOwnerSnapshot(cleanOwner, nextSnap)
                    publishSnapshot(cleanOwner, existingMemories, nextSnap, nowMs)
                }

                is PolicyFormationOutcome.DuplicateReinforced -> {
                    val nextSnap = snap.copy(
                        metadataByCloudId = snap.metadataByCloudId + (outcome.updatedMetadata.memoryCloudId to outcome.updatedMetadata),
                        lastRejectionNotice = null
                    )
                    store.saveOwnerSnapshot(cleanOwner, nextSnap)
                    publishSnapshot(cleanOwner, existingMemories, nextSnap, nowMs)
                }

                is PolicyFormationOutcome.RejectedSensitive -> {
                    val nextSnap = snap.copy(lastRejectionNotice = outcome.reason)
                    store.saveOwnerSnapshot(cleanOwner, nextSnap)
                    publishSnapshot(cleanOwner, existingMemories, nextSnap, nowMs)
                }

                is PolicyFormationOutcome.Ignored -> {
                    if (settingsChanged) {
                        store.saveOwnerSnapshot(cleanOwner, snap)
                        publishSnapshot(cleanOwner, existingMemories, snap, nowMs)
                    }
                }
            }
        }
    }

    suspend fun stageInferredHint(
        ownerId: String,
        category: String,
        content: String,
        sourceUserMessage: String,
        conversationId: String,
        profileMemoryEnabled: Boolean
    ) {
        withIoLock {
            val cleanOwner = ownerId.ifBlank { "local_user" }
            val nowMs = System.currentTimeMillis()
            var snap = store.loadOwnerSnapshot(cleanOwner)
            if (snap.settings.memoryEnabled != profileMemoryEnabled) {
                snap = snap.copy(
                    settings = snap.settings.copy(memoryEnabled = profileMemoryEnabled, updatedAtMs = nowMs)
                )
            }
            val sens = MemoryPrivacyFilter.classifySensitivity(content)
            if (!MemoryPrivacyFilter.isAllowedForMemoryCreation(content, snap.settings.allowSensitivePersonalWithConsent, false)) {
                val reason = if (sens == MemorySensitivity.CREDENTIAL_SECRET) {
                    "Blocked: sensitive credential detected in suggested memory."
                } else {
                    "Blocked: sensitive personal category excluded from auto-suggestion."
                }
                val nextSnap = snap.copy(lastRejectionNotice = reason)
                store.saveOwnerSnapshot(cleanOwner, nextSnap)
                publishSnapshot(cleanOwner, repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }, nextSnap, nowMs)
                return@withIoLock
            }
            val cand = MemoryIntelligenceEngine.stageInferredHintAsCandidate(
                ownerId = cleanOwner,
                category = category,
                content = content,
                sourceUserMessage = sourceUserMessage,
                conversationId = conversationId,
                settings = snap.settings,
                nowMs = nowMs
            ) ?: return@withIoLock

            val deduped = snap.pendingCandidates.filterNot { it.content.equals(cand.content, ignoreCase = true) }
            val nextSnap = snap.copy(pendingCandidates = (listOf(cand) + deduped).take(100))
            store.saveOwnerSnapshot(cleanOwner, nextSnap)
            publishSnapshot(cleanOwner, repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }, nextSnap, nowMs)
        }
    }

    suspend fun approveCandidate(
        ownerId: String,
        candidateId: String,
        editedContent: String? = null,
        retentionOverride: MemoryRetentionPolicy? = null,
        pinned: Boolean = false
    ) {
        withIoLock {
            val cleanOwner = ownerId.ifBlank { "local_user" }
            val nowMs = System.currentTimeMillis()
            val snap = store.loadOwnerSnapshot(cleanOwner)
            val cand = snap.pendingCandidates.find { it.candidateId == candidateId } ?: return@withIoLock
            val finalContent = editedContent?.trim()?.takeIf { it.isNotBlank() } ?: cand.content
            if (!MemoryPrivacyFilter.isAllowedForMemoryCreation(finalContent, snap.settings.allowSensitivePersonalWithConsent, true)) {
                val nextSnap = snap.copy(lastRejectionNotice = "Blocked: credentials or secrets cannot be saved to memory.")
                store.saveOwnerSnapshot(cleanOwner, nextSnap)
                publishSnapshot(cleanOwner, repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }, nextSnap, nowMs)
                return@withIoLock
            }

            val layer = MemoryLayer.fromString(cand.layer)
            val policy = retentionOverride ?: cand.retentionPolicy
            val linkedConflict = snap.conflicts.find { it.conflictingCandidateId == candidateId && it.status == "OPEN" }
            val currentMemories = repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }

            val newItem = MemoryItem(
                category = cand.category,
                content = finalContent,
                confidence = MemoryCertainty.CONFIRMED.displayName,
                layer = layer.name,
                sourceContext = "Approved suggestion",
                timestamp = nowMs,
                updatedAt = nowMs,
                ownerId = cleanOwner
            )
            repository.addMemory(newItem)

            var updatedMetadataMap = snap.metadataByCloudId
            if (linkedConflict != null) {
                val oldItem = currentMemories.find { it.cloudId == linkedConflict.existingMemoryCloudId || it.id == linkedConflict.existingMemoryId }
                if (oldItem != null) {
                    repository.deleteMemory(oldItem.id)
                    val oldMeta = snap.metadataByCloudId[oldItem.cloudId] ?: MemoryIntelligenceEngine.defaultMetaFor(oldItem, nowMs)
                    updatedMetadataMap = updatedMetadataMap + (
                        oldItem.cloudId to oldMeta.copy(
                            lifecycleState = MemoryLifecycleState.SUPERSEDED,
                            supersededByCloudId = newItem.cloudId,
                            version = oldMeta.version + 1,
                            updatedAtMs = nowMs,
                            versionHistory = oldMeta.versionHistory + MemoryVersionSnapshot(
                                version = oldMeta.version + 1,
                                content = oldItem.content,
                                lifecycleState = MemoryLifecycleState.SUPERSEDED,
                                updatedAtMs = nowMs,
                                reason = "Superseded via user conflict resolution"
                            )
                        )
                    )
                }
            }

            val newMeta = MemoryLifecycleMetadata(
                memoryCloudId = newItem.cloudId,
                ownerId = cleanOwner,
                lifecycleState = MemoryLifecycleState.ACTIVE,
                retentionPolicy = policy,
                sensitivity = cand.sensitivity,
                importanceScore = MemoryIntelligenceEngine.scoreImportance(layer, confirmed = true, pinned = pinned),
                topicKey = cand.topicKey,
                sourceConversationId = cand.sourceConversationId,
                sourceExcerpt = cand.sourceExcerpt,
                pinned = pinned,
                supersedesCloudId = linkedConflict?.existingMemoryCloudId,
                expiresAtMs = policy.ttlMs?.let { nowMs + it },
                createdAtMs = nowMs,
                updatedAtMs = nowMs,
                lastAccessedAtMs = nowMs,
                versionHistory = listOf(
                    MemoryVersionSnapshot(1, finalContent, MemoryLifecycleState.ACTIVE, nowMs, "Approved by user")
                )
            )

            val updatedConflicts = snap.conflicts.map { conf ->
                if (conf.conflictingCandidateId == candidateId && conf.status == "OPEN") {
                    conf.copy(status = "RESOLVED_USE_NEW", resolvedAtMs = nowMs)
                } else conf
            }
            val nextSnap = snap.copy(
                metadataByCloudId = updatedMetadataMap + (newMeta.memoryCloudId to newMeta),
                pendingCandidates = snap.pendingCandidates.filterNot { it.candidateId == candidateId },
                conflicts = updatedConflicts,
                lastRejectionNotice = null
            )
            store.saveOwnerSnapshot(cleanOwner, nextSnap)
            publishSnapshot(cleanOwner, repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }, nextSnap, nowMs)
        }
    }

    suspend fun rejectCandidate(ownerId: String, candidateId: String) {
        withIoLock {
            val cleanOwner = ownerId.ifBlank { "local_user" }
            val nowMs = System.currentTimeMillis()
            val snap = store.loadOwnerSnapshot(cleanOwner)
            val updatedConflicts = snap.conflicts.map { conf ->
                if (conf.conflictingCandidateId == candidateId && conf.status == "OPEN") {
                    conf.copy(status = "RESOLVED_KEEP_EXISTING", resolvedAtMs = nowMs)
                } else conf
            }
            val nextSnap = snap.copy(
                pendingCandidates = snap.pendingCandidates.filterNot { it.candidateId == candidateId },
                conflicts = updatedConflicts
            )
            store.saveOwnerSnapshot(cleanOwner, nextSnap)
            publishSnapshot(cleanOwner, repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }, nextSnap, nowMs)
        }
    }

    suspend fun resolveConflict(ownerId: String, conflictId: String, resolution: String) {
        val cleanOwner = ownerId.ifBlank { "local_user" }
        val snap = mutationMutex.withLock { store.loadOwnerSnapshot(cleanOwner) }
        val conflict = snap.conflicts.find { it.conflictId == conflictId } ?: return
        if (resolution.equals("USE_NEW", ignoreCase = true) && conflict.conflictingCandidateId != null) {
            approveCandidate(cleanOwner, conflict.conflictingCandidateId)
            return
        }
        withIoLock {
            val nowMs = System.currentTimeMillis()
            val latest = store.loadOwnerSnapshot(cleanOwner)
            val nextSnap = latest.copy(
                pendingCandidates = if (conflict.conflictingCandidateId != null) {
                    latest.pendingCandidates.filterNot { it.candidateId == conflict.conflictingCandidateId }
                } else latest.pendingCandidates,
                conflicts = latest.conflicts.map { c ->
                    if (c.conflictId == conflictId) c.copy(status = "RESOLVED_KEEP_EXISTING", resolvedAtMs = nowMs) else c
                }
            )
            store.saveOwnerSnapshot(cleanOwner, nextSnap)
            publishSnapshot(cleanOwner, repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }, nextSnap, nowMs)
        }
    }

    suspend fun registerManualOrUpdatedMemory(
        ownerId: String,
        item: MemoryItem,
        reason: String,
        retentionOverride: MemoryRetentionPolicy? = null,
        pinnedOverride: Boolean? = null
    ) {
        withIoLock {
            val cleanOwner = ownerId.ifBlank { "local_user" }
            val nowMs = System.currentTimeMillis()
            val snap = store.loadOwnerSnapshot(cleanOwner)
            val prev = snap.metadataByCloudId[item.cloudId] ?: MemoryIntelligenceEngine.defaultMetaFor(item, nowMs)
            val policy = retentionOverride ?: prev.retentionPolicy
            val pinned = pinnedOverride ?: prev.pinned
            val layer = item.memoryLayer
            val nextVer = if (snap.metadataByCloudId.containsKey(item.cloudId)) prev.version + 1 else 1
            val nextMeta = prev.copy(
                ownerId = cleanOwner,
                lifecycleState = if (item.isDeleted) MemoryLifecycleState.DELETED else MemoryLifecycleState.ACTIVE,
                retentionPolicy = policy,
                importanceScore = MemoryIntelligenceEngine.scoreImportance(layer, item.isConfirmed, pinned, prev.observationCount),
                topicKey = MemoryIntelligenceEngine.deriveTopicKey(item.content, layer),
                pinned = pinned,
                version = nextVer,
                expiresAtMs = policy.ttlMs?.let { nowMs + it },
                updatedAtMs = nowMs,
                versionHistory = prev.versionHistory + MemoryVersionSnapshot(
                    version = nextVer,
                    content = item.content,
                    lifecycleState = MemoryLifecycleState.ACTIVE,
                    updatedAtMs = nowMs,
                    reason = reason
                )
            )
            val nextSnap = snap.copy(
                metadataByCloudId = snap.metadataByCloudId + (item.cloudId to nextMeta),
                lastRejectionNotice = null
            )
            store.saveOwnerSnapshot(cleanOwner, nextSnap)
            publishSnapshot(cleanOwner, repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }, nextSnap, nowMs)
        }
    }

    suspend fun togglePinMemory(ownerId: String, item: MemoryItem) {
        val currentMeta = latestSnapshot?.metadataByCloudId?.get(item.cloudId)
        val targetPinned = !(currentMeta?.pinned ?: false)
        registerManualOrUpdatedMemory(
            ownerId = ownerId,
            item = item,
            reason = if (targetPinned) "Pinned by user" else "Unpinned by user",
            pinnedOverride = targetPinned
        )
    }

    suspend fun updateMemoryRetention(ownerId: String, item: MemoryItem, policy: MemoryRetentionPolicy) {
        registerManualOrUpdatedMemory(
            ownerId = ownerId,
            item = item,
            reason = "Retention changed to ${policy.label}",
            retentionOverride = policy
        )
    }

    suspend fun markMemoryOutdated(ownerId: String, item: MemoryItem) {
        withIoLock {
            val cleanOwner = ownerId.ifBlank { "local_user" }
            val nowMs = System.currentTimeMillis()
            val snap = store.loadOwnerSnapshot(cleanOwner)
            val prev = snap.metadataByCloudId[item.cloudId] ?: MemoryIntelligenceEngine.defaultMetaFor(item, nowMs)
            val nextVer = prev.version + 1
            val updatedMeta = prev.copy(
                lifecycleState = MemoryLifecycleState.OUTDATED,
                version = nextVer,
                updatedAtMs = nowMs,
                versionHistory = prev.versionHistory + MemoryVersionSnapshot(
                    version = nextVer,
                    content = item.content,
                    lifecycleState = MemoryLifecycleState.OUTDATED,
                    updatedAtMs = nowMs,
                    reason = "Marked outdated by user"
                )
            )
            val nextSnap = snap.copy(metadataByCloudId = snap.metadataByCloudId + (item.cloudId to updatedMeta))
            store.saveOwnerSnapshot(cleanOwner, nextSnap)
            publishSnapshot(cleanOwner, repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }, nextSnap, nowMs)
        }
    }

    suspend fun recordRejectedInput(ownerId: String, reason: String) {
        withIoLock {
            val cleanOwner = ownerId.ifBlank { "local_user" }
            val nowMs = System.currentTimeMillis()
            val snap = store.loadOwnerSnapshot(cleanOwner).copy(lastRejectionNotice = reason)
            store.saveOwnerSnapshot(cleanOwner, snap)
            publishSnapshot(cleanOwner, repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }, snap, nowMs)
        }
    }

    suspend fun dismissRejectionNotice(ownerId: String) {
        withIoLock {
            val cleanOwner = ownerId.ifBlank { "local_user" }
            val nowMs = System.currentTimeMillis()
            val snap = store.loadOwnerSnapshot(cleanOwner).copy(lastRejectionNotice = null)
            store.saveOwnerSnapshot(cleanOwner, snap)
            publishSnapshot(cleanOwner, repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }, snap, nowMs)
        }
    }

    suspend fun updateSettings(
        ownerId: String,
        transform: (MemoryIntelligenceSettings) -> MemoryIntelligenceSettings
    ): MemoryIntelligenceSettings {
        return withIoLock {
            val cleanOwner = ownerId.ifBlank { "local_user" }
            val nowMs = System.currentTimeMillis()
            val snap = store.loadOwnerSnapshot(cleanOwner)
            val nextSettings = transform(snap.settings).copy(ownerId = cleanOwner, updatedAtMs = nowMs)
            val nextSnap = snap.copy(settings = nextSettings)
            store.saveOwnerSnapshot(cleanOwner, nextSnap)
            publishSnapshot(cleanOwner, repository.getAllMemoriesSync().filter { it.ownerId == cleanOwner }, nextSnap, nowMs)
            nextSettings
        }
    }

    suspend fun clearAllOwnerData(ownerId: String) {
        withIoLock {
            val cleanOwner = ownerId.ifBlank { "local_user" }
            store.clearAllOwnerData(cleanOwner)
            val emptySnap = OwnerMemoryIntelligenceSnapshot(
                settings = MemoryIntelligenceSettings(ownerId = cleanOwner),
                metadataByCloudId = emptyMap(),
                pendingCandidates = emptyList(),
                conflicts = emptyList(),
                lastRejectionNotice = null
            )
            if (repository.activeOwnerId == cleanOwner) {
                publishSnapshot(cleanOwner, emptyList(), emptySnap, System.currentTimeMillis())
            }
        }
    }

    private fun publishSnapshot(
        ownerId: String,
        memories: List<MemoryItem>,
        snapshot: OwnerMemoryIntelligenceSnapshot,
        nowMs: Long
    ) {
        latestSnapshot = snapshot
        _pendingCandidates.value = snapshot.pendingCandidates
        _conflicts.value = snapshot.conflicts.filter { it.status == "OPEN" }
        _lifecycleMetadata.value = snapshot.metadataByCloudId
        _lastRejectionNotice.value = snapshot.lastRejectionNotice
        _status.value = MemoryIntelligenceEngine.buildStatus(ownerId, memories, snapshot, nowMs)
    }
}
