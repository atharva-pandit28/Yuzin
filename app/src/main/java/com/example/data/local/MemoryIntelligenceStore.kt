package com.example.data.local

import android.content.Context
import com.example.domain.memory.MemoryCandidateSuggestion
import com.example.domain.memory.MemoryConflictItem
import com.example.domain.memory.MemoryIntelligenceSettings
import com.example.domain.memory.MemoryLifecycleMetadata
import com.example.domain.memory.MemoryLifecycleState
import com.example.domain.memory.MemoryRetentionPolicy
import com.example.domain.memory.MemorySensitivity
import com.example.domain.memory.MemoryVersionSnapshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class OwnerMemoryIntelligenceSnapshot(
    val settings: MemoryIntelligenceSettings,
    val metadataByCloudId: Map<String, MemoryLifecycleMetadata>,
    val pendingCandidates: List<MemoryCandidateSuggestion>,
    val conflicts: List<MemoryConflictItem>,
    val lastRejectionNotice: String? = null
)

/**
 * Owner-isolated local persistence sidecar for Phase 33 Memory Intelligence metadata
 * (pending suggestions, lifecycle states, retention/expiration, conflict pairs, and version history).
 * Avoids mutating Room v16 database schema while guaranteeing strict owner isolation & wipe on account deletion.
 */
class MemoryIntelligenceStore(context: Context) {

    private val rootDir = File(context.applicationContext.filesDir, "yuzin_memory_intel").apply {
        mkdirs()
    }
    private val lock = Mutex()

    private fun ownerFile(ownerId: String): File {
        val safeName = ownerId.ifBlank { "local_user" }.replace(Regex("[^A-Za-z0-9_.-]"), "_")
        return File(rootDir, "$safeName.json")
    }

    suspend fun loadOwnerSnapshot(ownerId: String): OwnerMemoryIntelligenceSnapshot = withContext(Dispatchers.IO) {
        lock.withLock {
            val cleanOwner = ownerId.ifBlank { "local_user" }
            val file = ownerFile(cleanOwner)
            if (!file.exists()) {
                return@withLock OwnerMemoryIntelligenceSnapshot(
                    settings = MemoryIntelligenceSettings(ownerId = cleanOwner),
                    metadataByCloudId = emptyMap(),
                    pendingCandidates = emptyList(),
                    conflicts = emptyList(),
                    lastRejectionNotice = null
                )
            }
            return@withLock try {
                decodeSnapshot(cleanOwner, JSONObject(file.readText()))
            } catch (_: Exception) {
                OwnerMemoryIntelligenceSnapshot(
                    settings = MemoryIntelligenceSettings(ownerId = cleanOwner),
                    metadataByCloudId = emptyMap(),
                    pendingCandidates = emptyList(),
                    conflicts = emptyList(),
                    lastRejectionNotice = null
                )
            }
        }
    }

    suspend fun saveOwnerSnapshot(ownerId: String, snapshot: OwnerMemoryIntelligenceSnapshot) = withContext(Dispatchers.IO) {
        lock.withLock {
            val cleanOwner = ownerId.ifBlank { "local_user" }
            val json = encodeSnapshot(snapshot.copy(settings = snapshot.settings.copy(ownerId = cleanOwner)))
            val target = ownerFile(cleanOwner)
            val tmp = File(rootDir, "${target.name}.tmp")
            tmp.writeText(json.toString())
            if (!tmp.renameTo(target)) {
                target.writeText(json.toString())
                tmp.delete()
            }
        }
    }

    suspend fun clearAllOwnerData(ownerId: String) = withContext(Dispatchers.IO) {
        lock.withLock {
            val cleanOwner = ownerId.ifBlank { "local_user" }
            ownerFile(cleanOwner).delete()
            Unit
        }
    }

    private fun encodeSnapshot(s: OwnerMemoryIntelligenceSnapshot): JSONObject {
        val root = JSONObject()
        root.put("lastRejectionNotice", s.lastRejectionNotice ?: JSONObject.NULL)
        val setObj = JSONObject().apply {
            put("ownerId", s.settings.ownerId)
            put("memoryEnabled", s.settings.memoryEnabled)
            put("autoSuggestEnabled", s.settings.autoSuggestEnabled)
            put("autoSaveExplicit", s.settings.autoSaveExplicit)
            put("defaultRetentionPolicy", s.settings.defaultRetentionPolicy.name)
            put("allowProceduralMemories", s.settings.allowProceduralMemories)
            put("allowSensitivePersonalWithConsent", s.settings.allowSensitivePersonalWithConsent)
            put("updatedAtMs", s.settings.updatedAtMs)
        }
        root.put("settings", setObj)

        val metaArr = JSONArray()
        s.metadataByCloudId.values.forEach { m ->
            val histArr = JSONArray()
            m.versionHistory.forEach { v ->
                histArr.put(
                    JSONObject().apply {
                        put("version", v.version)
                        put("content", v.content)
                        put("lifecycleState", v.lifecycleState.name)
                        put("updatedAtMs", v.updatedAtMs)
                        put("reason", v.reason)
                    }
                )
            }
            metaArr.put(
                JSONObject().apply {
                    put("memoryCloudId", m.memoryCloudId)
                    put("ownerId", m.ownerId)
                    put("lifecycleState", m.lifecycleState.name)
                    put("retentionPolicy", m.retentionPolicy.name)
                    put("sensitivity", m.sensitivity.name)
                    put("importanceScore", m.importanceScore.toDouble())
                    put("topicKey", m.topicKey)
                    put("sourceConversationId", m.sourceConversationId)
                    put("sourceExcerpt", m.sourceExcerpt)
                    put("pinned", m.pinned)
                    put("observationCount", m.observationCount)
                    put("accessCount", m.accessCount)
                    put("version", m.version)
                    put("supersededByCloudId", m.supersededByCloudId ?: JSONObject.NULL)
                    put("supersedesCloudId", m.supersedesCloudId ?: JSONObject.NULL)
                    put("expiresAtMs", m.expiresAtMs ?: JSONObject.NULL)
                    put("createdAtMs", m.createdAtMs)
                    put("updatedAtMs", m.updatedAtMs)
                    put("lastAccessedAtMs", m.lastAccessedAtMs)
                    put("versionHistory", histArr)
                }
            )
        }
        root.put("metadata", metaArr)

        val candArr = JSONArray()
        s.pendingCandidates.forEach { c ->
            candArr.put(
                JSONObject().apply {
                    put("candidateId", c.candidateId)
                    put("ownerId", c.ownerId)
                    put("content", c.content)
                    put("category", c.category)
                    put("layer", c.layer)
                    put("certainty", c.certainty)
                    put("sensitivity", c.sensitivity.name)
                    put("retentionPolicy", c.retentionPolicy.name)
                    put("importanceScore", c.importanceScore.toDouble())
                    put("confidenceScore", c.confidenceScore.toDouble())
                    put("sourceConversationId", c.sourceConversationId)
                    put("sourceExcerpt", c.sourceExcerpt)
                    put("topicKey", c.topicKey)
                    put("isExplicitCorrection", c.isExplicitCorrection)
                    put("expiresAtMs", c.expiresAtMs ?: JSONObject.NULL)
                    put("createdAtMs", c.createdAtMs)
                    put("rationale", c.rationale)
                }
            )
        }
        root.put("candidates", candArr)

        val confArr = JSONArray()
        s.conflicts.forEach { f ->
            confArr.put(
                JSONObject().apply {
                    put("conflictId", f.conflictId)
                    put("ownerId", f.ownerId)
                    put("existingMemoryId", f.existingMemoryId)
                    put("existingMemoryCloudId", f.existingMemoryCloudId)
                    put("conflictingCandidateId", f.conflictingCandidateId ?: JSONObject.NULL)
                    put("existingContent", f.existingContent)
                    put("newContent", f.newContent)
                    put("topicKey", f.topicKey)
                    put("status", f.status)
                    put("createdAtMs", f.createdAtMs)
                    put("resolvedAtMs", f.resolvedAtMs ?: JSONObject.NULL)
                }
            )
        }
        root.put("conflicts", confArr)
        return root
    }

    private fun decodeSnapshot(ownerId: String, root: JSONObject): OwnerMemoryIntelligenceSnapshot {
        val setJson = root.optJSONObject("settings")
        val settings = if (setJson != null) {
            MemoryIntelligenceSettings(
                ownerId = ownerId,
                memoryEnabled = setJson.optBoolean("memoryEnabled", true),
                autoSuggestEnabled = setJson.optBoolean("autoSuggestEnabled", true),
                autoSaveExplicit = setJson.optBoolean("autoSaveExplicit", false),
                defaultRetentionPolicy = runCatching {
                    MemoryRetentionPolicy.valueOf(setJson.optString("defaultRetentionPolicy", "STANDARD_180D"))
                }.getOrDefault(MemoryRetentionPolicy.STANDARD_180D),
                allowProceduralMemories = setJson.optBoolean("allowProceduralMemories", true),
                allowSensitivePersonalWithConsent = setJson.optBoolean("allowSensitivePersonalWithConsent", false),
                updatedAtMs = setJson.optLong("updatedAtMs", 0L)
            )
        } else {
            MemoryIntelligenceSettings(ownerId = ownerId)
        }

        val metaMap = linkedMapOf<String, MemoryLifecycleMetadata>()
        val metaArr = root.optJSONArray("metadata") ?: JSONArray()
        for (i in 0 until metaArr.length()) {
            val o = metaArr.getJSONObject(i)
            val histList = mutableListOf<MemoryVersionSnapshot>()
            val hArr = o.optJSONArray("versionHistory") ?: JSONArray()
            for (j in 0 until hArr.length()) {
                val ho = hArr.getJSONObject(j)
                histList.add(
                    MemoryVersionSnapshot(
                        version = ho.optInt("version", 1),
                        content = ho.optString("content", ""),
                        lifecycleState = runCatching {
                            MemoryLifecycleState.valueOf(ho.optString("lifecycleState", "ACTIVE"))
                        }.getOrDefault(MemoryLifecycleState.ACTIVE),
                        updatedAtMs = ho.optLong("updatedAtMs", 0L),
                        reason = ho.optString("reason", "")
                    )
                )
            }
            val meta = MemoryLifecycleMetadata(
                memoryCloudId = o.getString("memoryCloudId"),
                ownerId = ownerId,
                lifecycleState = runCatching {
                    MemoryLifecycleState.valueOf(o.optString("lifecycleState", "ACTIVE"))
                }.getOrDefault(MemoryLifecycleState.ACTIVE),
                retentionPolicy = runCatching {
                    MemoryRetentionPolicy.valueOf(o.optString("retentionPolicy", "STANDARD_180D"))
                }.getOrDefault(MemoryRetentionPolicy.STANDARD_180D),
                sensitivity = runCatching {
                    MemorySensitivity.valueOf(o.optString("sensitivity", "SAFE"))
                }.getOrDefault(MemorySensitivity.SAFE),
                importanceScore = o.optDouble("importanceScore", 0.78).toFloat(),
                topicKey = o.optString("topicKey", ""),
                sourceConversationId = o.optString("sourceConversationId", ""),
                sourceExcerpt = o.optString("sourceExcerpt", ""),
                pinned = o.optBoolean("pinned", false),
                observationCount = o.optInt("observationCount", 1),
                accessCount = o.optInt("accessCount", 0),
                version = o.optInt("version", 1),
                supersededByCloudId = o.optString("supersededByCloudId").takeIf { !o.isNull("supersededByCloudId") && it.isNotBlank() },
                supersedesCloudId = o.optString("supersedesCloudId").takeIf { !o.isNull("supersedesCloudId") && it.isNotBlank() },
                expiresAtMs = if (o.isNull("expiresAtMs")) null else o.optLong("expiresAtMs"),
                createdAtMs = o.optLong("createdAtMs", 0L),
                updatedAtMs = o.optLong("updatedAtMs", 0L),
                lastAccessedAtMs = o.optLong("lastAccessedAtMs", 0L),
                versionHistory = histList
            )
            metaMap[meta.memoryCloudId] = meta
        }

        val cands = mutableListOf<MemoryCandidateSuggestion>()
        val candArr = root.optJSONArray("candidates") ?: JSONArray()
        for (i in 0 until candArr.length()) {
            val o = candArr.getJSONObject(i)
            cands.add(
                MemoryCandidateSuggestion(
                    candidateId = o.getString("candidateId"),
                    ownerId = ownerId,
                    content = o.getString("content"),
                    category = o.optString("category", "Fact"),
                    layer = o.optString("layer", "SEMANTIC"),
                    certainty = o.optString("certainty", "Inferred"),
                    sensitivity = runCatching {
                        MemorySensitivity.valueOf(o.optString("sensitivity", "SAFE"))
                    }.getOrDefault(MemorySensitivity.SAFE),
                    retentionPolicy = runCatching {
                        MemoryRetentionPolicy.valueOf(o.optString("retentionPolicy", "STANDARD_180D"))
                    }.getOrDefault(MemoryRetentionPolicy.STANDARD_180D),
                    importanceScore = o.optDouble("importanceScore", 0.65).toFloat(),
                    confidenceScore = o.optDouble("confidenceScore", 0.65).toFloat(),
                    sourceConversationId = o.optString("sourceConversationId", ""),
                    sourceExcerpt = o.optString("sourceExcerpt", ""),
                    topicKey = o.optString("topicKey", ""),
                    isExplicitCorrection = o.optBoolean("isExplicitCorrection", false),
                    expiresAtMs = if (o.isNull("expiresAtMs")) null else o.optLong("expiresAtMs"),
                    createdAtMs = o.optLong("createdAtMs", 0L),
                    rationale = o.optString("rationale", "")
                )
            )
        }

        val confs = mutableListOf<MemoryConflictItem>()
        val confArr = root.optJSONArray("conflicts") ?: JSONArray()
        for (i in 0 until confArr.length()) {
            val o = confArr.getJSONObject(i)
            confs.add(
                MemoryConflictItem(
                    conflictId = o.getString("conflictId"),
                    ownerId = ownerId,
                    existingMemoryId = o.optLong("existingMemoryId", 0L),
                    existingMemoryCloudId = o.optString("existingMemoryCloudId", ""),
                    conflictingCandidateId = o.optString("conflictingCandidateId").takeIf {
                        !o.isNull("conflictingCandidateId") && it.isNotBlank()
                    },
                    existingContent = o.optString("existingContent", ""),
                    newContent = o.optString("newContent", ""),
                    topicKey = o.optString("topicKey", ""),
                    status = o.optString("status", "OPEN"),
                    createdAtMs = o.optLong("createdAtMs", 0L),
                    resolvedAtMs = if (o.isNull("resolvedAtMs")) null else o.optLong("resolvedAtMs")
                )
            )
        }

        return OwnerMemoryIntelligenceSnapshot(
            settings = settings,
            metadataByCloudId = metaMap,
            pendingCandidates = cands,
            conflicts = confs,
            lastRejectionNotice = root.optString("lastRejectionNotice").takeIf {
                !root.isNull("lastRejectionNotice") && it.isNotBlank()
            }
        )
    }
}
