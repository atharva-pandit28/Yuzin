package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.domain.assistant.AssistantActionLifecycle
import com.example.domain.assistant.AssistantAuditMetrics
import com.example.domain.assistant.PersonalGoal
import com.example.domain.assistant.ProactiveAssistantPrefs
import com.example.domain.assistant.TaskMetadata
import com.example.domain.assistant.TaskPriority
import com.example.domain.assistant.TaskProvenance
import com.example.domain.assistant.TaskRecurrence
import com.example.domain.assistant.TaskStatus
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

private val Context.personalAssistantDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "personal_assistant_store"
)

/**
 * Storage abstraction so pure unit/Robolectric tests can run deterministically without
 * singleton DataStore file contention while production uses owner-scoped Preferences DataStore.
 *
 * Preserves Room DB schema strictly at version 16 (zero new tables or duplicate SQLite DBs).
 */
interface AssistantKeyValueStorage {
    suspend fun read(key: String): String?
    suspend fun write(key: String, value: String)
    suspend fun remove(key: String)
}

class DataStoreAssistantStorage(
    private val context: Context
) : AssistantKeyValueStorage {
    override suspend fun read(key: String): String? {
        val prefKey = stringPreferencesKey(key)
        return context.personalAssistantDataStore.data.map { it[prefKey] }.first()
    }

    override suspend fun write(key: String, value: String) {
        val prefKey = stringPreferencesKey(key)
        context.personalAssistantDataStore.edit { prefs ->
            prefs[prefKey] = value
        }
    }

    override suspend fun remove(key: String) {
        val prefKey = stringPreferencesKey(key)
        context.personalAssistantDataStore.edit { prefs ->
            prefs.remove(prefKey)
        }
    }
}

class InMemoryAssistantStorage : AssistantKeyValueStorage {
    private val map = ConcurrentHashMap<String, String>()
    override suspend fun read(key: String): String? = map[key]
    override suspend fun write(key: String, value: String) {
        map[key] = value
    }
    override suspend fun remove(key: String) {
        map.remove(key)
    }
}

class PersonalAssistantStore(
    private val storage: AssistantKeyValueStorage
) {
    constructor(context: Context) : this(DataStoreAssistantStorage(context.applicationContext))

    private fun sanitizeOwner(ownerId: String): String {
        val cleaned = ownerId.trim().replace(Regex("[^a-zA-Z0-9_.-]"), "_")
        return cleaned.ifBlank { "local_user" }
    }

    private fun metaKey(ownerId: String) = "pa_task_meta_${sanitizeOwner(ownerId)}"
    private fun goalsKey(ownerId: String) = "pa_goals_${sanitizeOwner(ownerId)}"
    private fun prefsKey(ownerId: String) = "pa_prefs_${sanitizeOwner(ownerId)}"
    private fun auditKey(ownerId: String) = "pa_audit_${sanitizeOwner(ownerId)}"
    private fun idempotencyKey(ownerId: String) = "pa_idem_${sanitizeOwner(ownerId)}"

    suspend fun loadTaskMetadataMap(ownerId: String): Map<String, TaskMetadata> {
        val owner = sanitizeOwner(ownerId)
        val raw = storage.read(metaKey(owner)) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val result = linkedMapOf<String, TaskMetadata>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val cloudId = keys.next()
                val item = obj.optJSONObject(cloudId) ?: continue
                if (item.optString("ownerId", owner) != owner) continue
                result[cloudId] = TaskMetadata(
                    cloudId = cloudId,
                    ownerId = owner,
                    priority = TaskPriority.fromString(item.optString("priority")),
                    status = TaskStatus.fromString(item.optString("status")),
                    category = item.optString("category", "General").ifBlank { "General" },
                    description = item.optString("description", ""),
                    recurrence = TaskRecurrence.fromString(item.optString("recurrence")),
                    goalId = item.optString("goalId", "").takeIf { it.isNotBlank() },
                    idempotencyKey = item.optString("idempotencyKey", "").takeIf { it.isNotBlank() },
                    provenance = TaskProvenance.fromString(item.optString("provenance")),
                    sourceUrl = item.optString("sourceUrl", "").takeIf { it.isNotBlank() },
                    sourceTitle = item.optString("sourceTitle", "").takeIf { it.isNotBlank() },
                    estimatedMinutes = if (item.has("estimatedMinutes") && !item.isNull("estimatedMinutes")) {
                        item.optInt("estimatedMinutes").takeIf { it > 0 }
                    } else null,
                    parentTaskCloudId = item.optString("parentTaskCloudId", "").takeIf { it.isNotBlank() },
                    updatedAtMillis = item.optLong("updatedAtMillis", 0L)
                )
            }
            result
        }.getOrDefault(emptyMap())
    }

    suspend fun upsertTaskMetadata(ownerId: String, metadata: TaskMetadata) {
        val owner = sanitizeOwner(ownerId)
        val current = loadTaskMetadataMap(owner).toMutableMap()
        current[metadata.cloudId] = metadata.copy(ownerId = owner)
        saveTaskMetadataMap(owner, current)
    }

    suspend fun removeTaskMetadata(ownerId: String, cloudId: String) {
        val owner = sanitizeOwner(ownerId)
        val current = loadTaskMetadataMap(owner).toMutableMap()
        if (current.remove(cloudId) != null) {
            saveTaskMetadataMap(owner, current)
        }
    }

    private suspend fun saveTaskMetadataMap(owner: String, map: Map<String, TaskMetadata>) {
        val root = JSONObject()
        map.forEach { (cloudId, meta) ->
            val obj = JSONObject()
            obj.put("ownerId", owner)
            obj.put("priority", meta.priority.name)
            obj.put("status", meta.status.name)
            obj.put("category", meta.category)
            obj.put("description", meta.description)
            obj.put("recurrence", meta.recurrence.name)
            if (!meta.goalId.isNullOrBlank()) obj.put("goalId", meta.goalId)
            if (!meta.idempotencyKey.isNullOrBlank()) obj.put("idempotencyKey", meta.idempotencyKey)
            obj.put("provenance", meta.provenance.name)
            if (!meta.sourceUrl.isNullOrBlank()) obj.put("sourceUrl", meta.sourceUrl)
            if (!meta.sourceTitle.isNullOrBlank()) obj.put("sourceTitle", meta.sourceTitle)
            if (meta.estimatedMinutes != null && meta.estimatedMinutes > 0) {
                obj.put("estimatedMinutes", meta.estimatedMinutes)
            }
            if (!meta.parentTaskCloudId.isNullOrBlank()) {
                obj.put("parentTaskCloudId", meta.parentTaskCloudId)
            }
            obj.put("updatedAtMillis", meta.updatedAtMillis)
            root.put(cloudId, obj)
        }
        storage.write(metaKey(owner), root.toString())
    }

    suspend fun loadGoals(ownerId: String): List<PersonalGoal> {
        val owner = sanitizeOwner(ownerId)
        val raw = storage.read(goalsKey(owner)) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<PersonalGoal>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                if (obj.optString("ownerId", owner) != owner) continue
                val linkedArr = obj.optJSONArray("linkedTaskCloudIds") ?: JSONArray()
                val linked = mutableListOf<String>()
                for (j in 0 until linkedArr.length()) {
                    val v = linkedArr.optString(j)
                    if (v.isNotBlank()) linked.add(v)
                }
                list.add(
                    PersonalGoal(
                        id = obj.optString("id"),
                        ownerId = owner,
                        title = obj.optString("title"),
                        category = obj.optString("category", "Personal").ifBlank { "Personal" },
                        targetDateMillis = if (obj.has("targetDateMillis") && !obj.isNull("targetDateMillis")) {
                            obj.optLong("targetDateMillis").takeIf { it > 0L }
                        } else null,
                        notes = obj.optString("notes", ""),
                        linkedTaskCloudIds = linked,
                        isCompleted = obj.optBoolean("isCompleted", false),
                        createdAtMillis = obj.optLong("createdAtMillis", 0L),
                        updatedAtMillis = obj.optLong("updatedAtMillis", 0L)
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    suspend fun saveGoals(ownerId: String, goals: List<PersonalGoal>) {
        val owner = sanitizeOwner(ownerId)
        val arr = JSONArray()
        goals.filter { it.ownerId == owner || sanitizeOwner(it.ownerId) == owner }.forEach { goal ->
            val obj = JSONObject()
            obj.put("id", goal.id)
            obj.put("ownerId", owner)
            obj.put("title", goal.title)
            obj.put("category", goal.category)
            if (goal.targetDateMillis != null && goal.targetDateMillis > 0L) {
                obj.put("targetDateMillis", goal.targetDateMillis)
            }
            obj.put("notes", goal.notes)
            val linkedArr = JSONArray()
            goal.linkedTaskCloudIds.distinct().forEach { linkedArr.put(it) }
            obj.put("linkedTaskCloudIds", linkedArr)
            obj.put("isCompleted", goal.isCompleted)
            obj.put("createdAtMillis", goal.createdAtMillis)
            obj.put("updatedAtMillis", goal.updatedAtMillis)
            arr.put(obj)
        }
        storage.write(goalsKey(owner), arr.toString())
    }

    suspend fun loadPrefs(ownerId: String): ProactiveAssistantPrefs {
        val owner = sanitizeOwner(ownerId)
        val raw = storage.read(prefsKey(owner)) ?: return ProactiveAssistantPrefs()
        return runCatching {
            val obj = JSONObject(raw)
            ProactiveAssistantPrefs(
                enabled = obj.optBoolean("enabled", false),
                deadlineAlertsEnabled = obj.optBoolean("deadlineAlertsEnabled", false),
                overdueSurfacingEnabled = obj.optBoolean("overdueSurfacingEnabled", true),
                dailyPlanningNudgeEnabled = obj.optBoolean("dailyPlanningNudgeEnabled", false),
                conflictWarningsEnabled = obj.optBoolean("conflictWarningsEnabled", true),
                taskBreakdownSuggestionsEnabled = obj.optBoolean("taskBreakdownSuggestionsEnabled", false),
                respectQuietHours = obj.optBoolean("respectQuietHours", true),
                redactOnLockScreen = obj.optBoolean("redactOnLockScreen", true),
                maxDailyNudges = obj.optInt("maxDailyNudges", 3).coerceIn(1, 10),
                defaultDailyPlanningHour = obj.optInt("defaultDailyPlanningHour", 8).coerceIn(5, 22)
            )
        }.getOrDefault(ProactiveAssistantPrefs())
    }

    suspend fun savePrefs(ownerId: String, prefs: ProactiveAssistantPrefs) {
        val owner = sanitizeOwner(ownerId)
        val obj = JSONObject().apply {
            put("enabled", prefs.enabled)
            put("deadlineAlertsEnabled", prefs.deadlineAlertsEnabled)
            put("overdueSurfacingEnabled", prefs.overdueSurfacingEnabled)
            put("dailyPlanningNudgeEnabled", prefs.dailyPlanningNudgeEnabled)
            put("conflictWarningsEnabled", prefs.conflictWarningsEnabled)
            put("taskBreakdownSuggestionsEnabled", prefs.taskBreakdownSuggestionsEnabled)
            put("respectQuietHours", prefs.respectQuietHours)
            put("redactOnLockScreen", prefs.redactOnLockScreen)
            put("maxDailyNudges", prefs.maxDailyNudges.coerceIn(1, 10))
            put("defaultDailyPlanningHour", prefs.defaultDailyPlanningHour.coerceIn(5, 22))
        }
        storage.write(prefsKey(owner), obj.toString())
    }

    suspend fun loadAuditMetrics(ownerId: String): AssistantAuditMetrics {
        val owner = sanitizeOwner(ownerId)
        val raw = storage.read(auditKey(owner)) ?: return AssistantAuditMetrics()
        return runCatching {
            val obj = JSONObject(raw)
            val lifecycleRaw = obj.optString("lastLifecycle", AssistantActionLifecycle.IDLE.name)
            val lifecycle = AssistantActionLifecycle.entries
                .firstOrNull { it.name == lifecycleRaw } ?: AssistantActionLifecycle.IDLE
            AssistantAuditMetrics(
                lastLifecycle = lifecycle,
                lastActionTimestampMillis = obj.optLong("lastActionTimestampMillis", 0L),
                lastFailureRedacted = obj.optString("lastFailureRedacted", "").takeIf { it.isNotBlank() },
                duplicatePreventedCount = obj.optInt("duplicatePreventedCount", 0),
                proactiveSuppressedCount = obj.optInt("proactiveSuppressedCount", 0),
                nudgesSentToday = obj.optInt("nudgesSentToday", 0),
                nudgesDayKey = obj.optString("nudgesDayKey", "")
            )
        }.getOrDefault(AssistantAuditMetrics())
    }

    suspend fun saveAuditMetrics(ownerId: String, metrics: AssistantAuditMetrics) {
        val owner = sanitizeOwner(ownerId)
        val obj = JSONObject().apply {
            put("lastLifecycle", metrics.lastLifecycle.name)
            put("lastActionTimestampMillis", metrics.lastActionTimestampMillis)
            if (!metrics.lastFailureRedacted.isNullOrBlank()) {
                put("lastFailureRedacted", metrics.lastFailureRedacted.take(180))
            }
            put("duplicatePreventedCount", metrics.duplicatePreventedCount)
            put("proactiveSuppressedCount", metrics.proactiveSuppressedCount)
            put("nudgesSentToday", metrics.nudgesSentToday)
            put("nudgesDayKey", metrics.nudgesDayKey)
        }
        storage.write(auditKey(owner), obj.toString())
    }

    suspend fun loadRecentIdempotencyKeys(ownerId: String): Map<String, Long> {
        val owner = sanitizeOwner(ownerId)
        val raw = storage.read(idempotencyKey(owner)) ?: return emptyMap()
        return runCatching {
            val obj = JSONObject(raw)
            val map = linkedMapOf<String, Long>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.optLong(k, 0L)
            }
            map
        }.getOrDefault(emptyMap())
    }

    suspend fun recordIdempotencyKey(ownerId: String, key: String, timestampMillis: Long) {
        val owner = sanitizeOwner(ownerId)
        val cutoff = timestampMillis - 7L * 24L * 60L * 60L * 1000L
        val current = loadRecentIdempotencyKeys(owner)
            .filterValues { it >= cutoff }
            .toMutableMap()
        current[key] = timestampMillis
        val obj = JSONObject()
        current.entries.sortedByDescending { it.value }.take(120).forEach { (k, v) ->
            obj.put(k, v)
        }
        storage.write(idempotencyKey(owner), obj.toString())
    }

    suspend fun clearOwnerData(ownerId: String) {
        val owner = sanitizeOwner(ownerId)
        storage.remove(metaKey(owner))
        storage.remove(goalsKey(owner))
        storage.remove(prefsKey(owner))
        storage.remove(auditKey(owner))
        storage.remove(idempotencyKey(owner))
    }
}
