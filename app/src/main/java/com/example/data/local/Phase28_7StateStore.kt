package com.example.data.local

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

enum class AnnouncementDeliveryState(val label: String) {
    PENDING("Pending"),
    DUE("Due"),
    NOTIFICATION_DELIVERED("Notified"),
    SPOKEN("Spoken"),
    DISMISSED("Dismissed"),
    COMPLETED("Completed"),
    CANCELLED("Cancelled");

    val isTerminal: Boolean
        get() = this == DISMISSED || this == COMPLETED || this == CANCELLED

    companion object {
        fun fromName(raw: String?): AnnouncementDeliveryState {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: PENDING
        }
    }
}

data class ReminderAnnouncementRecord(
    val reminderId: Long,
    val state: AnnouncementDeliveryState = AnnouncementDeliveryState.PENDING,
    val dueEpochMillis: Long = 0L,
    val notificationDeliveredAtMillis: Long? = null,
    val spokenAtMillis: Long? = null,
    val updatedAtMillis: Long = 0L,
    val lastError: String? = null
)

data class TimerRuntimeRecord(
    val timerId: Long,
    val remainingWhenPausedMillis: Long? = null,
    val lastPausedAtMillis: Long? = null,
    val lastResumedAtMillis: Long? = null,
    val completedHandledAtMillis: Long? = null,
    val spokenAtMillis: Long? = null,
    val dismissedFromUiAtMillis: Long? = null
)

/**
 * DataStore-backed Phase 28.7 state store tracking:
 * 1. Reminder announcement delivery lifecycle (Pending -> Due -> Notification delivered -> Spoken / Terminal)
 * 2. Timer pause/resume/reset/completion-announcement durability
 * 3. Spoken timer completion preference per owner
 *
 * Keeps Room Database v16 (25 entities, 13 DAOs) completely unmodified.
 */
class Phase28_7StateStore private constructor(
    private val dataStore: DataStore<Preferences>
) {

    private val reminderMemoryCache = ConcurrentHashMap<String, ConcurrentHashMap<Long, ReminderAnnouncementRecord>>()
    private val timerMemoryCache = ConcurrentHashMap<String, ConcurrentHashMap<Long, TimerRuntimeRecord>>()
    private val spokenTimersCache = ConcurrentHashMap<String, Boolean>()

    private val _stateVersion = MutableStateFlow(0L)
    val stateVersion: StateFlow<Long> = _stateVersion.asStateFlow()

    fun spokenTimersEnabledFlow(ownerId: String): Flow<Boolean> {
        val key = spokenTimersKeyFor(ownerId)
        return dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .map { prefs ->
                val value = prefs[key] ?: spokenTimersCache[normalizeOwner(ownerId)] ?: true
                spokenTimersCache[normalizeOwner(ownerId)] = value
                value
            }
    }

    suspend fun isSpokenTimersEnabled(ownerId: String): Boolean {
        val norm = normalizeOwner(ownerId)
        val prefs = safeReadPrefs()
        val value = prefs[spokenTimersKeyFor(norm)] ?: spokenTimersCache[norm] ?: true
        spokenTimersCache[norm] = value
        return value
    }

    suspend fun setSpokenTimersEnabled(ownerId: String, enabled: Boolean) {
        val norm = normalizeOwner(ownerId)
        spokenTimersCache[norm] = enabled
        dataStore.edit { prefs ->
            prefs[spokenTimersKeyFor(norm)] = enabled
        }
        _stateVersion.value += 1L
    }

    fun reminderRecordsFlow(ownerId: String): Flow<Map<Long, ReminderAnnouncementRecord>> {
        val norm = normalizeOwner(ownerId)
        val key = reminderRecordsKeyFor(norm)
        return dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .map { prefs ->
                val parsed = decodeReminderRecords(prefs[key])
                val cache = reminderMemoryCache.getOrPut(norm) { ConcurrentHashMap() }
                parsed.forEach { (id, record) ->
                    val existing = cache[id]
                    if (existing == null || record.updatedAtMillis >= existing.updatedAtMillis) {
                        cache[id] = record
                    }
                }
                cache.toMap()
            }
    }

    suspend fun getReminderRecords(ownerId: String): Map<Long, ReminderAnnouncementRecord> {
        val norm = normalizeOwner(ownerId)
        val prefs = safeReadPrefs()
        val parsed = decodeReminderRecords(prefs[reminderRecordsKeyFor(norm)])
        val cache = reminderMemoryCache.getOrPut(norm) { ConcurrentHashMap() }
        parsed.forEach { (id, record) ->
            val existing = cache[id]
            if (existing == null || record.updatedAtMillis >= existing.updatedAtMillis) {
                cache[id] = record
            }
        }
        return cache.toMap()
    }

    suspend fun getReminderRecord(ownerId: String, reminderId: Long): ReminderAnnouncementRecord? {
        return getReminderRecords(ownerId)[reminderId]
    }

    fun getReminderRecordSnapshot(ownerId: String, reminderId: Long): ReminderAnnouncementRecord? {
        return reminderMemoryCache[normalizeOwner(ownerId)]?.get(reminderId)
    }

    suspend fun markReminderPending(ownerId: String, reminderId: Long, dueEpochMillis: Long, nowMillis: Long) {
        updateReminderRecord(ownerId, reminderId) { current ->
            if (current != null && current.dueEpochMillis == dueEpochMillis &&
                current.state == AnnouncementDeliveryState.PENDING
            ) {
                current
            } else {
                ReminderAnnouncementRecord(
                    reminderId = reminderId,
                    state = AnnouncementDeliveryState.PENDING,
                    dueEpochMillis = dueEpochMillis,
                    updatedAtMillis = nowMillis
                )
            }
        }
    }

    suspend fun markReminderDue(ownerId: String, reminderId: Long, dueEpochMillis: Long, nowMillis: Long) {
        updateReminderRecord(ownerId, reminderId) { current ->
            if (current != null && (current.state.isTerminal || current.state == AnnouncementDeliveryState.SPOKEN)) {
                current
            } else {
                val nextState = if (current?.state == AnnouncementDeliveryState.NOTIFICATION_DELIVERED) {
                    AnnouncementDeliveryState.NOTIFICATION_DELIVERED
                } else {
                    AnnouncementDeliveryState.DUE
                }
                (current ?: ReminderAnnouncementRecord(reminderId = reminderId, dueEpochMillis = dueEpochMillis)).copy(
                    state = nextState,
                    dueEpochMillis = dueEpochMillis,
                    updatedAtMillis = nowMillis
                )
            }
        }
    }

    suspend fun markReminderNotificationDelivered(
        ownerId: String,
        reminderId: Long,
        dueEpochMillis: Long,
        nowMillis: Long
    ) {
        updateReminderRecord(ownerId, reminderId) { current ->
            if (current != null && (current.state.isTerminal || current.state == AnnouncementDeliveryState.SPOKEN)) {
                current
            } else {
                (current ?: ReminderAnnouncementRecord(reminderId = reminderId, dueEpochMillis = dueEpochMillis)).copy(
                    state = AnnouncementDeliveryState.NOTIFICATION_DELIVERED,
                    dueEpochMillis = if (dueEpochMillis > 0L) dueEpochMillis else (current?.dueEpochMillis ?: 0L),
                    notificationDeliveredAtMillis = current?.notificationDeliveredAtMillis ?: nowMillis,
                    updatedAtMillis = nowMillis
                )
            }
        }
    }

    /**
     * Transitions the reminder to [AnnouncementDeliveryState.SPOKEN].
     * Callers MUST invoke this strictly from TTS playback `onDone` confirmation.
     */
    suspend fun markReminderSpoken(
        ownerId: String,
        reminderId: Long,
        dueEpochMillis: Long,
        nowMillis: Long
    ) {
        updateReminderRecord(ownerId, reminderId) { current ->
            if (current != null && current.state.isTerminal) {
                current
            } else {
                (current ?: ReminderAnnouncementRecord(reminderId = reminderId, dueEpochMillis = dueEpochMillis)).copy(
                    state = AnnouncementDeliveryState.SPOKEN,
                    dueEpochMillis = if (dueEpochMillis > 0L) dueEpochMillis else (current?.dueEpochMillis ?: 0L),
                    spokenAtMillis = nowMillis,
                    updatedAtMillis = nowMillis,
                    lastError = null
                )
            }
        }
    }

    suspend fun markReminderSpeechError(ownerId: String, reminderId: Long, error: String, nowMillis: Long) {
        updateReminderRecord(ownerId, reminderId) { current ->
            if (current != null && (current.state.isTerminal || current.state == AnnouncementDeliveryState.SPOKEN)) {
                current
            } else {
                (current ?: ReminderAnnouncementRecord(reminderId = reminderId)).copy(
                    updatedAtMillis = nowMillis,
                    lastError = error.take(180)
                )
            }
        }
    }

    suspend fun markReminderTerminal(
        ownerId: String,
        reminderId: Long,
        terminalState: AnnouncementDeliveryState,
        nowMillis: Long
    ) {
        require(terminalState.isTerminal) { "Expected terminal state, got $terminalState" }
        updateReminderRecord(ownerId, reminderId) { current ->
            (current ?: ReminderAnnouncementRecord(reminderId = reminderId)).copy(
                state = terminalState,
                updatedAtMillis = nowMillis
            )
        }
    }

    suspend fun resetReminderForReschedule(
        ownerId: String,
        reminderId: Long,
        newDueEpochMillis: Long,
        nowMillis: Long
    ) {
        updateReminderRecord(ownerId, reminderId) {
            ReminderAnnouncementRecord(
                reminderId = reminderId,
                state = AnnouncementDeliveryState.PENDING,
                dueEpochMillis = newDueEpochMillis,
                notificationDeliveredAtMillis = null,
                spokenAtMillis = null,
                updatedAtMillis = nowMillis,
                lastError = null
            )
        }
    }

    fun timerRecordsFlow(ownerId: String): Flow<Map<Long, TimerRuntimeRecord>> {
        val norm = normalizeOwner(ownerId)
        val key = timerRecordsKeyFor(norm)
        return dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .map { prefs ->
                val parsed = decodeTimerRecords(prefs[key])
                val cache = timerMemoryCache.getOrPut(norm) { ConcurrentHashMap() }
                parsed.forEach { (id, record) ->
                    val existing = cache[id]
                    if (existing == null) {
                        cache[id] = record
                    } else {
                        cache[id] = existing.copy(
                            remainingWhenPausedMillis = record.remainingWhenPausedMillis ?: existing.remainingWhenPausedMillis,
                            lastPausedAtMillis = record.lastPausedAtMillis ?: existing.lastPausedAtMillis,
                            lastResumedAtMillis = maxNullable(record.lastResumedAtMillis, existing.lastResumedAtMillis),
                            completedHandledAtMillis = existing.completedHandledAtMillis ?: record.completedHandledAtMillis,
                            spokenAtMillis = existing.spokenAtMillis ?: record.spokenAtMillis,
                            dismissedFromUiAtMillis = existing.dismissedFromUiAtMillis ?: record.dismissedFromUiAtMillis
                        )
                    }
                }
                cache.toMap()
            }
    }

    suspend fun getTimerRecords(ownerId: String): Map<Long, TimerRuntimeRecord> {
        val norm = normalizeOwner(ownerId)
        val prefs = safeReadPrefs()
        val parsed = decodeTimerRecords(prefs[timerRecordsKeyFor(norm)])
        val cache = timerMemoryCache.getOrPut(norm) { ConcurrentHashMap() }
        parsed.forEach { (id, record) -> cache.putIfAbsent(id, record) }
        return cache.toMap()
    }

    fun getTimerRecordSnapshot(ownerId: String, timerId: Long): TimerRuntimeRecord? {
        return timerMemoryCache[normalizeOwner(ownerId)]?.get(timerId)
    }

    suspend fun saveTimerPaused(
        ownerId: String,
        timerId: Long,
        remainingMillis: Long,
        nowMillis: Long
    ) {
        updateTimerRecord(ownerId, timerId) { current ->
            (current ?: TimerRuntimeRecord(timerId = timerId)).copy(
                remainingWhenPausedMillis = remainingMillis.coerceAtLeast(0L),
                lastPausedAtMillis = nowMillis,
                completedHandledAtMillis = null
            )
        }
    }

    suspend fun clearTimerPausedOnResumeOrReset(
        ownerId: String,
        timerId: Long,
        nowMillis: Long
    ) {
        updateTimerRecord(ownerId, timerId) { current ->
            (current ?: TimerRuntimeRecord(timerId = timerId)).copy(
                remainingWhenPausedMillis = null,
                lastResumedAtMillis = nowMillis,
                completedHandledAtMillis = null,
                spokenAtMillis = null,
                dismissedFromUiAtMillis = null
            )
        }
    }

    /**
     * Atomically claims completion announcement handling for a finished timer.
     * Returns `true` ONLY on the first claim for this timer run so completion speech
     * cannot fire multiple times across recompositions, receivers, or foreground recovery.
     */
    suspend fun claimTimerCompletionHandling(
        ownerId: String,
        timerId: Long,
        nowMillis: Long
    ): Boolean {
        val norm = normalizeOwner(ownerId)
        var claimed = false
        val cache = timerMemoryCache.getOrPut(norm) { ConcurrentHashMap() }
        val existingInMem = cache[timerId]
        if (existingInMem?.completedHandledAtMillis != null) {
            return false
        }
        dataStore.edit { prefs ->
            val key = timerRecordsKeyFor(norm)
            val map = decodeTimerRecords(prefs[key]).toMutableMap()
            val current = map[timerId] ?: cache[timerId] ?: TimerRuntimeRecord(timerId = timerId)
            if (current.completedHandledAtMillis == null) {
                val updated = current.copy(
                    remainingWhenPausedMillis = null,
                    completedHandledAtMillis = nowMillis
                )
                map[timerId] = updated
                cache[timerId] = updated
                prefs[key] = encodeTimerRecords(map)
                claimed = true
            } else {
                cache[timerId] = current
            }
        }
        if (claimed) _stateVersion.value += 1L
        return claimed
    }

    suspend fun markTimerSpoken(ownerId: String, timerId: Long, nowMillis: Long) {
        updateTimerRecord(ownerId, timerId) { current ->
            (current ?: TimerRuntimeRecord(timerId = timerId)).copy(
                spokenAtMillis = nowMillis
            )
        }
    }

    suspend fun dismissCompletedTimer(ownerId: String, timerId: Long, nowMillis: Long) {
        updateTimerRecord(ownerId, timerId) { current ->
            (current ?: TimerRuntimeRecord(timerId = timerId)).copy(
                dismissedFromUiAtMillis = nowMillis
            )
        }
    }

    suspend fun removeTimerRecord(ownerId: String, timerId: Long) {
        val norm = normalizeOwner(ownerId)
        timerMemoryCache[norm]?.remove(timerId)
        dataStore.edit { prefs ->
            val key = timerRecordsKeyFor(norm)
            val map = decodeTimerRecords(prefs[key]).toMutableMap()
            if (map.remove(timerId) != null) {
                if (map.isEmpty()) prefs.remove(key) else prefs[key] = encodeTimerRecords(map)
            }
        }
        _stateVersion.value += 1L
    }

    suspend fun clearOwnerState(ownerId: String) {
        val norm = normalizeOwner(ownerId)
        reminderMemoryCache.remove(norm)
        timerMemoryCache.remove(norm)
        spokenTimersCache.remove(norm)
        dataStore.edit { prefs ->
            prefs.remove(reminderRecordsKeyFor(norm))
            prefs.remove(timerRecordsKeyFor(norm))
            prefs.remove(spokenTimersKeyFor(norm))
        }
        _stateVersion.value += 1L
    }

    @VisibleForTesting
    suspend fun clearAllForTest() {
        reminderMemoryCache.clear()
        timerMemoryCache.clear()
        spokenTimersCache.clear()
        dataStore.edit { prefs -> prefs.clear() }
        _stateVersion.value += 1L
    }

    private suspend fun updateReminderRecord(
        ownerId: String,
        reminderId: Long,
        transform: (ReminderAnnouncementRecord?) -> ReminderAnnouncementRecord
    ) {
        val norm = normalizeOwner(ownerId)
        val cache = reminderMemoryCache.getOrPut(norm) { ConcurrentHashMap() }
        val optimistic = transform(cache[reminderId])
        cache[reminderId] = optimistic

        dataStore.edit { prefs ->
            val key = reminderRecordsKeyFor(norm)
            val map = decodeReminderRecords(prefs[key]).toMutableMap()
            val updated = transform(map[reminderId] ?: cache[reminderId])
            map[reminderId] = updated
            cache[reminderId] = updated
            prefs[key] = encodeReminderRecords(map)
        }
        _stateVersion.value += 1L
    }

    private suspend fun updateTimerRecord(
        ownerId: String,
        timerId: Long,
        transform: (TimerRuntimeRecord?) -> TimerRuntimeRecord
    ) {
        val norm = normalizeOwner(ownerId)
        val cache = timerMemoryCache.getOrPut(norm) { ConcurrentHashMap() }
        val optimistic = transform(cache[timerId])
        cache[timerId] = optimistic

        dataStore.edit { prefs ->
            val key = timerRecordsKeyFor(norm)
            val map = decodeTimerRecords(prefs[key]).toMutableMap()
            val updated = transform(map[timerId] ?: cache[timerId])
            map[timerId] = updated
            cache[timerId] = updated
            prefs[key] = encodeTimerRecords(map)
        }
        _stateVersion.value += 1L
    }

    private suspend fun safeReadPrefs(): Preferences {
        return dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .first()
    }

    private fun encodeReminderRecords(records: Map<Long, ReminderAnnouncementRecord>): String {
        val root = JSONObject()
        // Keep bounded history to avoid unbounded DataStore growth
        val trimmedEntries = records.entries
            .sortedByDescending { it.value.updatedAtMillis }
            .take(150)
        trimmedEntries.forEach { (id, rec) ->
            val obj = JSONObject().apply {
                put("state", rec.state.name)
                put("due", rec.dueEpochMillis)
                put("notifAt", rec.notificationDeliveredAtMillis ?: -1L)
                put("spokenAt", rec.spokenAtMillis ?: -1L)
                put("updatedAt", rec.updatedAtMillis)
                put("err", rec.lastError ?: "")
            }
            root.put(id.toString(), obj)
        }
        return root.toString()
    }

    private fun decodeReminderRecords(raw: String?): Map<Long, ReminderAnnouncementRecord> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val root = JSONObject(raw)
            val result = LinkedHashMap<Long, ReminderAnnouncementRecord>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val id = key.toLongOrNull() ?: continue
                val obj = root.optJSONObject(key) ?: continue
                val notifAt = obj.optLong("notifAt", -1L).takeIf { it > 0L }
                val spokenAt = obj.optLong("spokenAt", -1L).takeIf { it > 0L }
                val err = obj.optString("err", "").takeIf { it.isNotBlank() }
                result[id] = ReminderAnnouncementRecord(
                    reminderId = id,
                    state = AnnouncementDeliveryState.fromName(obj.optString("state")),
                    dueEpochMillis = obj.optLong("due", 0L),
                    notificationDeliveredAtMillis = notifAt,
                    spokenAtMillis = spokenAt,
                    updatedAtMillis = obj.optLong("updatedAt", 0L),
                    lastError = err
                )
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun encodeTimerRecords(records: Map<Long, TimerRuntimeRecord>): String {
        val root = JSONObject()
        records.entries
            .sortedByDescending {
                maxOf(
                    it.value.completedHandledAtMillis ?: 0L,
                    it.value.lastPausedAtMillis ?: 0L,
                    it.value.lastResumedAtMillis ?: 0L
                )
            }
            .take(100)
            .forEach { (id, rec) ->
                val obj = JSONObject().apply {
                    put("pausedRem", rec.remainingWhenPausedMillis ?: -1L)
                    put("pausedAt", rec.lastPausedAtMillis ?: -1L)
                    put("resumedAt", rec.lastResumedAtMillis ?: -1L)
                    put("completedAt", rec.completedHandledAtMillis ?: -1L)
                    put("spokenAt", rec.spokenAtMillis ?: -1L)
                    put("dismissedAt", rec.dismissedFromUiAtMillis ?: -1L)
                }
                root.put(id.toString(), obj)
            }
        return root.toString()
    }

    private fun decodeTimerRecords(raw: String?): Map<Long, TimerRuntimeRecord> {
        if (raw.isNullOrBlank()) return emptyMap()
        return try {
            val root = JSONObject(raw)
            val result = LinkedHashMap<Long, TimerRuntimeRecord>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val id = key.toLongOrNull() ?: continue
                val obj = root.optJSONObject(key) ?: continue
                result[id] = TimerRuntimeRecord(
                    timerId = id,
                    remainingWhenPausedMillis = obj.optLong("pausedRem", -1L).takeIf { it >= 0L },
                    lastPausedAtMillis = obj.optLong("pausedAt", -1L).takeIf { it > 0L },
                    lastResumedAtMillis = obj.optLong("resumedAt", -1L).takeIf { it > 0L },
                    completedHandledAtMillis = obj.optLong("completedAt", -1L).takeIf { it > 0L },
                    spokenAtMillis = obj.optLong("spokenAt", -1L).takeIf { it > 0L },
                    dismissedFromUiAtMillis = obj.optLong("dismissedAt", -1L).takeIf { it > 0L }
                )
            }
            result
        } catch (_: Exception) {
            emptyMap()
        }
    }

    private fun maxNullable(a: Long?, b: Long?): Long? {
        return when {
            a == null -> b
            b == null -> a
            else -> maxOf(a, b)
        }
    }

    companion object {
        private const val STORE_FILE_NAME = "yuzin_phase28_7_state"
        private val instances = ConcurrentHashMap<String, Phase28_7StateStore>()

        private fun normalizeOwner(ownerId: String): String {
            return ownerId.ifBlank { "local_user" }
                .replace(Regex("[^A-Za-z0-9_.-]"), "_")
        }

        private fun spokenTimersKeyFor(ownerId: String): Preferences.Key<Boolean> =
            booleanPreferencesKey("spoken_timers_${normalizeOwner(ownerId)}")

        private fun reminderRecordsKeyFor(ownerId: String): Preferences.Key<String> =
            stringPreferencesKey("reminder_announcements_${normalizeOwner(ownerId)}")

        private fun timerRecordsKeyFor(ownerId: String): Preferences.Key<String> =
            stringPreferencesKey("timer_runtime_${normalizeOwner(ownerId)}")

        fun getInstance(context: Context): Phase28_7StateStore {
            val appCtx = context.applicationContext ?: context
            val file = appCtx.preferencesDataStoreFile(STORE_FILE_NAME)
            val pathKey = file.absolutePath
            return instances[pathKey] ?: synchronized(this) {
                instances[pathKey] ?: Phase28_7StateStore(
                    PreferenceDataStoreFactory.create(
                        scope = CoroutineScope(Dispatchers.IO + SupervisorJob()),
                        produceFile = { file }
                    )
                ).also { created ->
                    instances[pathKey] = created
                }
            }
        }
    }
}
