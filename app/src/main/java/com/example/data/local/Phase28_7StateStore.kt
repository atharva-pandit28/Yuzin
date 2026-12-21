package com.example.data.local

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStoreFile
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

enum class AnnouncementDeliveryState(val label: String) {
    PENDING("Pending"),
    DUE("Due"),
    NOTIFICATION_DELIVERED("Notified"),
    SPOKEN("Spoken"),
    MISSED("Missed"),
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
    val lastError: String? = null,
    val zoneId: String? = null,
    val wallHour: Int? = null,
    val wallMinute: Int? = null,
    val missedAtMillis: Long? = null,
    val lastScheduledAtMillis: Long? = null,
    val scheduledExact: Boolean? = null,
    val lastScheduleError: String? = null,
    val lastSnoozeMinutes: Int? = null
)

data class ReminderSchedulerTelemetry(
    val lastScheduleAttemptAtMillis: Long = 0L,
    val lastScheduleResultCode: String = "IDLE",
    val lastScheduleMessage: String = "No reminder scheduled yet",
    val lastScheduleError: String? = null,
    val lastRecoveryRunAtMillis: Long = 0L,
    val recoveryRunCount: Int = 0,
    val missedDetectedCount: Int = 0,
    val lastPlaybackOutcome: String = "IDLE",
    val lastPlaybackError: String? = null,
    val lastPlaybackAtMillis: Long = 0L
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
 * DataStore-backed Phase 28.7 + Phase 40 state store tracking:
 * 1. Reminder announcement delivery lifecycle, wall-clock timezone metadata, missed status & scheduling results
 * 2. Timer pause/resume/reset/completion-announcement durability
 * 3. Spoken timer completion & lock-screen privacy preferences + scheduler/playback diagnostics per owner
 *
 * Keeps Room Database v16 (25 entities, 13 DAOs) completely unmodified.
 */
class Phase28_7StateStore private constructor(
    private val dataStore: DataStore<Preferences>
) {

    private val reminderMemoryCache = ConcurrentHashMap<String, ConcurrentHashMap<Long, ReminderAnnouncementRecord>>()
    private val timerMemoryCache = ConcurrentHashMap<String, ConcurrentHashMap<Long, TimerRuntimeRecord>>()
    private val spokenTimersCache = ConcurrentHashMap<String, Boolean>()
    private val lockScreenPrivacyCache = ConcurrentHashMap<String, Boolean>()
    private val telemetryCache = ConcurrentHashMap<String, ReminderSchedulerTelemetry>()

    private val _stateVersion = MutableStateFlow(0L)
    val stateVersion: StateFlow<Long> = _stateVersion.asStateFlow()

    fun hideSensitiveReminderOnLockScreenFlow(ownerId: String): Flow<Boolean> {
        val norm = normalizeOwner(ownerId)
        val key = lockScreenPrivacyKeyFor(norm)
        return dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .map { prefs ->
                val value = prefs[key] ?: lockScreenPrivacyCache[norm] ?: true
                lockScreenPrivacyCache[norm] = value
                value
            }
    }

    suspend fun isHideSensitiveReminderOnLockScreen(ownerId: String): Boolean {
        val norm = normalizeOwner(ownerId)
        val prefs = safeReadPrefs()
        val value = prefs[lockScreenPrivacyKeyFor(norm)] ?: lockScreenPrivacyCache[norm] ?: true
        lockScreenPrivacyCache[norm] = value
        return value
    }

    suspend fun setHideSensitiveReminderOnLockScreen(ownerId: String, hidden: Boolean) {
        val norm = normalizeOwner(ownerId)
        lockScreenPrivacyCache[norm] = hidden
        safeEdit { prefs ->
            prefs[lockScreenPrivacyKeyFor(norm)] = hidden
        }
        _stateVersion.value += 1L
    }

    fun schedulerTelemetryFlow(ownerId: String): Flow<ReminderSchedulerTelemetry> {
        val norm = normalizeOwner(ownerId)
        val key = telemetryKeyFor(norm)
        return dataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            }
            .map { prefs ->
                val decoded = decodeTelemetry(prefs[key])
                val current = telemetryCache[norm]
                val resolved = if (decoded != null && current != null) {
                    if (decoded.lastScheduleAttemptAtMillis >= current.lastScheduleAttemptAtMillis &&
                        decoded.lastRecoveryRunAtMillis >= current.lastRecoveryRunAtMillis &&
                        decoded.lastPlaybackAtMillis >= current.lastPlaybackAtMillis
                    ) decoded else current
                } else {
                    decoded ?: current ?: ReminderSchedulerTelemetry()
                }
                telemetryCache[norm] = resolved
                resolved
            }
    }

    suspend fun getSchedulerTelemetry(ownerId: String): ReminderSchedulerTelemetry {
        val norm = normalizeOwner(ownerId)
        val prefs = safeReadPrefs()
        val decoded = decodeTelemetry(prefs[telemetryKeyFor(norm)])
        return decoded ?: telemetryCache[norm] ?: ReminderSchedulerTelemetry()
    }

    suspend fun recordScheduleOutcome(
        ownerId: String,
        reminderId: Long?,
        scheduled: Boolean,
        isExact: Boolean,
        requiresExactAlarmPermission: Boolean,
        reason: String,
        nowMillis: Long
    ) {
        val code = when {
            scheduled && isExact -> "EXACT_ALARM_SCHEDULED"
            scheduled && !isExact -> "APPROXIMATE_FALLBACK"
            requiresExactAlarmPermission -> "PERMISSION_REQUIRED"
            reason.contains("past", ignoreCase = true) -> "FAILED_PAST_TIME"
            else -> "SCHEDULE_FAILED"
        }
        val safeMsg = when {
            scheduled && isExact -> "Exact alarm scheduled"
            scheduled -> reason.ifBlank { "Approximate alarm fallback scheduled" }
            else -> reason.ifBlank { "Alarm scheduling skipped or failed" }
        }.take(180)
        val err = if (!scheduled) safeMsg else null

        updateTelemetry(ownerId) { current ->
            current.copy(
                lastScheduleAttemptAtMillis = nowMillis,
                lastScheduleResultCode = code,
                lastScheduleMessage = safeMsg,
                lastScheduleError = err
            )
        }
        if (reminderId != null && reminderId > 0L) {
            updateReminderRecord(ownerId, reminderId) { current ->
                (current ?: ReminderAnnouncementRecord(reminderId = reminderId)).copy(
                    lastScheduledAtMillis = nowMillis,
                    scheduledExact = if (scheduled) isExact else false,
                    lastScheduleError = err,
                    updatedAtMillis = maxOf(current?.updatedAtMillis ?: 0L, nowMillis)
                )
            }
        }
    }

    suspend fun recordRecoveryRun(
        ownerId: String,
        missedAdded: Int,
        nowMillis: Long
    ) {
        updateTelemetry(ownerId) { current ->
            current.copy(
                lastRecoveryRunAtMillis = nowMillis,
                recoveryRunCount = current.recoveryRunCount + 1,
                missedDetectedCount = current.missedDetectedCount + missedAdded.coerceAtLeast(0)
            )
        }
    }

    suspend fun recordPlaybackOutcome(
        ownerId: String,
        outcomeCode: String,
        error: String? = null,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        updateTelemetry(ownerId) { current ->
            current.copy(
                lastPlaybackOutcome = outcomeCode.take(64),
                lastPlaybackError = error?.take(180),
                lastPlaybackAtMillis = nowMillis
            )
        }
    }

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
        safeEdit { prefs ->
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

    suspend fun saveReminderWallClockMeta(
        ownerId: String,
        reminderId: Long,
        dueEpochMillis: Long,
        zoneId: String,
        wallHour: Int,
        wallMinute: Int,
        snoozeMinutes: Int? = null,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        updateReminderRecord(ownerId, reminderId) { current ->
            (current ?: ReminderAnnouncementRecord(
                reminderId = reminderId,
                state = AnnouncementDeliveryState.PENDING,
                dueEpochMillis = dueEpochMillis
            )).copy(
                dueEpochMillis = dueEpochMillis,
                zoneId = zoneId,
                wallHour = wallHour.coerceIn(0, 23),
                wallMinute = wallMinute.coerceIn(0, 59),
                lastSnoozeMinutes = snoozeMinutes ?: current?.lastSnoozeMinutes,
                updatedAtMillis = maxOf(current?.updatedAtMillis ?: 0L, nowMillis)
            )
        }
    }

    suspend fun markReminderMissed(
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
                    state = AnnouncementDeliveryState.MISSED,
                    dueEpochMillis = if (dueEpochMillis > 0L) dueEpochMillis else (current?.dueEpochMillis ?: 0L),
                    missedAtMillis = current?.missedAtMillis ?: nowMillis,
                    updatedAtMillis = nowMillis
                )
            }
        }
    }

    suspend fun markReminderPending(ownerId: String, reminderId: Long, dueEpochMillis: Long, nowMillis: Long) {
        updateReminderRecord(ownerId, reminderId) { current ->
            if (current != null && current.dueEpochMillis == dueEpochMillis &&
                current.state == AnnouncementDeliveryState.PENDING
            ) {
                current
            } else {
                (current ?: ReminderAnnouncementRecord(reminderId = reminderId)).copy(
                    state = AnnouncementDeliveryState.PENDING,
                    dueEpochMillis = dueEpochMillis,
                    missedAtMillis = null,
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
        updateReminderRecord(ownerId, reminderId) { current ->
            ReminderAnnouncementRecord(
                reminderId = reminderId,
                state = AnnouncementDeliveryState.PENDING,
                dueEpochMillis = newDueEpochMillis,
                notificationDeliveredAtMillis = null,
                spokenAtMillis = null,
                updatedAtMillis = nowMillis,
                lastError = null,
                zoneId = current?.zoneId,
                wallHour = current?.wallHour,
                wallMinute = current?.wallMinute,
                missedAtMillis = null,
                lastScheduledAtMillis = current?.lastScheduledAtMillis,
                scheduledExact = current?.scheduledExact,
                lastScheduleError = null,
                lastSnoozeMinutes = current?.lastSnoozeMinutes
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
        safeEdit { prefs ->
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
        safeEdit { prefs ->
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
        lockScreenPrivacyCache.remove(norm)
        telemetryCache.remove(norm)
        safeEdit { prefs ->
            prefs.remove(reminderRecordsKeyFor(norm))
            prefs.remove(timerRecordsKeyFor(norm))
            prefs.remove(spokenTimersKeyFor(norm))
            prefs.remove(lockScreenPrivacyKeyFor(norm))
            prefs.remove(telemetryKeyFor(norm))
        }
        _stateVersion.value += 1L
    }

    @VisibleForTesting
    suspend fun clearAllForTest() {
        reminderMemoryCache.clear()
        timerMemoryCache.clear()
        spokenTimersCache.clear()
        lockScreenPrivacyCache.clear()
        telemetryCache.clear()
        safeEdit { prefs -> prefs.clear() }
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

        safeEdit { prefs ->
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

        safeEdit { prefs ->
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

    private suspend fun safeEdit(transform: suspend (MutablePreferences) -> Unit) {
        withContext(NonCancellable + Dispatchers.IO) {
            dataStore.edit(transform)
        }
    }

    private suspend fun updateTelemetry(
        ownerId: String,
        transform: (ReminderSchedulerTelemetry) -> ReminderSchedulerTelemetry
    ) {
        val norm = normalizeOwner(ownerId)
        val optimistic = transform(telemetryCache[norm] ?: ReminderSchedulerTelemetry())
        telemetryCache[norm] = optimistic
        safeEdit { prefs ->
            val key = telemetryKeyFor(norm)
            val base = decodeTelemetry(prefs[key]) ?: telemetryCache[norm] ?: ReminderSchedulerTelemetry()
            val updated = transform(base)
            telemetryCache[norm] = updated
            prefs[key] = encodeTelemetry(updated)
        }
        _stateVersion.value += 1L
    }

    private fun encodeTelemetry(telemetry: ReminderSchedulerTelemetry): String {
        return JSONObject().apply {
            put("schedAt", telemetry.lastScheduleAttemptAtMillis)
            put("schedCode", telemetry.lastScheduleResultCode)
            put("schedMsg", telemetry.lastScheduleMessage)
            put("schedErr", telemetry.lastScheduleError ?: "")
            put("recAt", telemetry.lastRecoveryRunAtMillis)
            put("recCount", telemetry.recoveryRunCount)
            put("missedCount", telemetry.missedDetectedCount)
            put("playOut", telemetry.lastPlaybackOutcome)
            put("playErr", telemetry.lastPlaybackError ?: "")
            put("playAt", telemetry.lastPlaybackAtMillis)
        }.toString()
    }

    private fun decodeTelemetry(raw: String?): ReminderSchedulerTelemetry? {
        if (raw.isNullOrBlank()) return null
        return try {
            val obj = JSONObject(raw)
            ReminderSchedulerTelemetry(
                lastScheduleAttemptAtMillis = obj.optLong("schedAt", 0L),
                lastScheduleResultCode = obj.optString("schedCode", "IDLE"),
                lastScheduleMessage = obj.optString("schedMsg", "No reminder scheduled yet"),
                lastScheduleError = obj.optString("schedErr", "").takeIf { it.isNotBlank() },
                lastRecoveryRunAtMillis = obj.optLong("recAt", 0L),
                recoveryRunCount = obj.optInt("recCount", 0),
                missedDetectedCount = obj.optInt("missedCount", 0),
                lastPlaybackOutcome = obj.optString("playOut", "IDLE"),
                lastPlaybackError = obj.optString("playErr", "").takeIf { it.isNotBlank() },
                lastPlaybackAtMillis = obj.optLong("playAt", 0L)
            )
        } catch (_: Exception) {
            null
        }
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
                put("zoneId", rec.zoneId ?: "")
                put("wallHour", rec.wallHour ?: -1)
                put("wallMin", rec.wallMinute ?: -1)
                put("missedAt", rec.missedAtMillis ?: -1L)
                put("schedAt", rec.lastScheduledAtMillis ?: -1L)
                put("schedExact", rec.scheduledExact?.toString() ?: "")
                put("schedErr", rec.lastScheduleError ?: "")
                put("snoozeMin", rec.lastSnoozeMinutes ?: -1)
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
                val zoneId = obj.optString("zoneId", "").takeIf { it.isNotBlank() }
                val wallHour = obj.optInt("wallHour", -1).takeIf { it in 0..23 }
                val wallMinute = obj.optInt("wallMin", -1).takeIf { it in 0..59 }
                val missedAt = obj.optLong("missedAt", -1L).takeIf { it > 0L }
                val schedAt = obj.optLong("schedAt", -1L).takeIf { it > 0L }
                val schedExactStr = obj.optString("schedExact", "")
                val schedExact = when (schedExactStr) {
                    "true" -> true
                    "false" -> false
                    else -> null
                }
                val schedErr = obj.optString("schedErr", "").takeIf { it.isNotBlank() }
                val snoozeMin = obj.optInt("snoozeMin", -1).takeIf { it > 0 }
                result[id] = ReminderAnnouncementRecord(
                    reminderId = id,
                    state = AnnouncementDeliveryState.fromName(obj.optString("state")),
                    dueEpochMillis = obj.optLong("due", 0L),
                    notificationDeliveredAtMillis = notifAt,
                    spokenAtMillis = spokenAt,
                    updatedAtMillis = obj.optLong("updatedAt", 0L),
                    lastError = err,
                    zoneId = zoneId,
                    wallHour = wallHour,
                    wallMinute = wallMinute,
                    missedAtMillis = missedAt,
                    lastScheduledAtMillis = schedAt,
                    scheduledExact = schedExact,
                    lastScheduleError = schedErr,
                    lastSnoozeMinutes = snoozeMin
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

        private fun lockScreenPrivacyKeyFor(ownerId: String): Preferences.Key<Boolean> =
            booleanPreferencesKey("lockscreen_privacy_reminders_${normalizeOwner(ownerId)}")

        private fun telemetryKeyFor(ownerId: String): Preferences.Key<String> =
            stringPreferencesKey("reminder_scheduler_telemetry_${normalizeOwner(ownerId)}")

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
