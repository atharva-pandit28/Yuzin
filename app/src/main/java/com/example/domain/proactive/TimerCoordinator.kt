package com.example.domain.proactive

import android.os.SystemClock
import com.example.data.local.TimerRuntimeRecord
import com.example.data.model.ActiveTimer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

data class TimerDisplayState(
    val timerId: Long,
    val label: String,
    val totalDurationMillis: Long,
    val remainingMillis: Long,
    val elapsedMillis: Long,
    val progressFraction: Float,
    val status: String,
    val isRunning: Boolean,
    val isPaused: Boolean,
    val isCompleted: Boolean,
    val isCancelled: Boolean,
    val formattedRemaining: String,
    val endTimeEpochMillis: Long
)

private data class MonotonicTimerAnchor(
    val timerId: Long,
    val endWallMillis: Long,
    val totalDurationMillis: Long,
    val anchorWallMillis: Long,
    val anchorElapsedRealtimeMillis: Long,
    val remainingAtAnchorMillis: Long
)

/**
 * ViewModel-owned timer state controller with monotonic elapsed tracking,
 * wall-clock shift resynchronization, per-timer leaf StateFlows to eliminate
 * Actions Hub screen-wide 1-Hz recomposition, and single-fire completion events.
 */
class TimerCoordinator(
    private val scope: CoroutineScope,
    private val wallClockProvider: () -> Long = { System.currentTimeMillis() },
    private val elapsedRealtimeProvider: () -> Long = { SystemClock.elapsedRealtime() },
    private val onTimerExpired: suspend (ActiveTimer) -> Unit = {}
) {

    private val anchors = ConcurrentHashMap<Long, MonotonicTimerAnchor>()
    private val perTimerFlows = ConcurrentHashMap<Long, MutableStateFlow<TimerDisplayState>>()
    private val latestSourceTimers = ConcurrentHashMap<Long, ActiveTimer>()
    private var latestRuntimeRecords: Map<Long, TimerRuntimeRecord> = emptyMap()
    private val expirationDispatchedForEnd = ConcurrentHashMap<Long, Long>()

    private val _timerStates = MutableStateFlow<Map<Long, TimerDisplayState>>(emptyMap())
    val timerStates: StateFlow<Map<Long, TimerDisplayState>> = _timerStates.asStateFlow()

    private val _runningTimerCount = MutableStateFlow(0)
    val runningTimerCount: StateFlow<Int> = _runningTimerCount.asStateFlow()

    private var tickerJob: Job? = null

    fun observeTimer(timer: ActiveTimer): StateFlow<TimerDisplayState> {
        return perTimerFlows.getOrPut(timer.id) {
            MutableStateFlow(buildInitialDisplayState(timer, latestRuntimeRecords[timer.id]))
        }.asStateFlow()
    }

    fun observeTimerById(timerId: Long): StateFlow<TimerDisplayState>? = perTimerFlows[timerId]?.asStateFlow()

    fun currentDisplayState(timerId: Long): TimerDisplayState? = _timerStates.value[timerId]

    fun syncTimers(
        timers: List<ActiveTimer>,
        runtimeRecords: Map<Long, TimerRuntimeRecord>
    ) {
        latestRuntimeRecords = runtimeRecords
        val wallNow = wallClockProvider()
        val elapsedNow = elapsedRealtimeProvider()

        val activeIds = timers.map { it.id }.toSet()
        latestSourceTimers.keys.filter { it !in activeIds }.forEach { staleId ->
            latestSourceTimers.remove(staleId)
            anchors.remove(staleId)
            perTimerFlows.remove(staleId)
            expirationDispatchedForEnd.remove(staleId)
        }

        timers.forEach { timer ->
            latestSourceTimers[timer.id] = timer
            if (timer.status.equals("RUNNING", ignoreCase = true)) {
                val existing = anchors[timer.id]
                val needsNewAnchor = existing == null ||
                    existing.endWallMillis != timer.endTimeEpochMillis ||
                    existing.totalDurationMillis != timer.durationMillis
                if (needsNewAnchor) {
                    val remaining = (timer.endTimeEpochMillis - wallNow).coerceIn(0L, timer.durationMillis)
                    anchors[timer.id] = MonotonicTimerAnchor(
                        timerId = timer.id,
                        endWallMillis = timer.endTimeEpochMillis,
                        totalDurationMillis = timer.durationMillis,
                        anchorWallMillis = wallNow,
                        anchorElapsedRealtimeMillis = elapsedNow,
                        remainingAtAnchorMillis = remaining
                    )
                }
            } else {
                anchors.remove(timer.id)
                expirationDispatchedForEnd.remove(timer.id)
            }
        }

        recomputeAll(dispatchExpirations = true)
        updateTickerLifecycle()
    }

    /**
     * Computes exact paused remaining milliseconds without losing sub-second progress across pause/resume.
     */
    fun computeRemainingNow(timer: ActiveTimer, runtimeRecord: TimerRuntimeRecord? = null): Long {
        if (timer.status.equals("PAUSED", ignoreCase = true)) {
            return (runtimeRecord?.remainingWhenPausedMillis
                ?: latestRuntimeRecords[timer.id]?.remainingWhenPausedMillis
                ?: (timer.endTimeEpochMillis - timer.startedAtEpochMillis))
                .coerceIn(0L, timer.durationMillis)
        }
        if (!timer.status.equals("RUNNING", ignoreCase = true)) {
            return 0L
        }
        val wallNow = wallClockProvider()
        val elapsedNow = elapsedRealtimeProvider()
        val anchor = anchors[timer.id]
        if (anchor == null || anchor.endWallMillis != timer.endTimeEpochMillis) {
            return (timer.endTimeEpochMillis - wallNow).coerceIn(0L, timer.durationMillis)
        }
        val elapsedDelta = (elapsedNow - anchor.anchorElapsedRealtimeMillis).coerceAtLeast(0L)
        val wallDelta = wallNow - anchor.anchorWallMillis

        // Detect device clock / timezone shift OR test fake clock jumps
        if (abs(wallDelta - elapsedDelta) > CLOCK_SHIFT_THRESHOLD_MS) {
            val resyncedRemaining = (timer.endTimeEpochMillis - wallNow).coerceIn(0L, timer.durationMillis)
            anchors[timer.id] = anchor.copy(
                anchorWallMillis = wallNow,
                anchorElapsedRealtimeMillis = elapsedNow,
                remainingAtAnchorMillis = resyncedRemaining
            )
            return resyncedRemaining
        }
        return (anchor.remainingAtAnchorMillis - elapsedDelta).coerceIn(0L, timer.durationMillis)
    }

    fun refreshTickNow() {
        recomputeAll(dispatchExpirations = true)
        updateTickerLifecycle()
    }

    fun shutdown() {
        tickerJob?.cancel()
        tickerJob = null
    }

    private fun updateTickerLifecycle() {
        val runningCount = latestSourceTimers.values.count { it.status.equals("RUNNING", ignoreCase = true) }
        _runningTimerCount.value = runningCount
        if (runningCount > 0) {
            if (tickerJob?.isActive != true) {
                tickerJob = scope.launch {
                    while (isActive) {
                        delay(1000L)
                        val hasRunning = recomputeAll(dispatchExpirations = true)
                        if (!hasRunning) {
                            _runningTimerCount.value = 0
                            break
                        }
                    }
                }
            }
        } else {
            tickerJob?.cancel()
            tickerJob = null
        }
    }

    private fun recomputeAll(dispatchExpirations: Boolean): Boolean {
        val nextMap = LinkedHashMap<Long, TimerDisplayState>(latestSourceTimers.size)
        var anyRunning = false

        latestSourceTimers.values
            .sortedByDescending { it.startedAtEpochMillis }
            .forEach { timer ->
                val state = buildDisplayState(timer, latestRuntimeRecords[timer.id])
                nextMap[timer.id] = state
                val flow = perTimerFlows[timer.id]
                if (flow != null) {
                    flow.value = state
                } else {
                    perTimerFlows[timer.id] = MutableStateFlow(state)
                }
                if (state.isRunning) {
                    anyRunning = true
                    if (dispatchExpirations && state.remainingMillis <= 0L) {
                        val prevDispatched = expirationDispatchedForEnd[timer.id]
                        if (prevDispatched != timer.endTimeEpochMillis) {
                            expirationDispatchedForEnd[timer.id] = timer.endTimeEpochMillis
                            scope.launch { onTimerExpired(timer) }
                        }
                    }
                }
            }

        _timerStates.value = nextMap
        _runningTimerCount.value = nextMap.values.count { it.isRunning }
        return anyRunning
    }

    private fun buildInitialDisplayState(
        timer: ActiveTimer,
        runtimeRecord: TimerRuntimeRecord?
    ): TimerDisplayState {
        latestSourceTimers.putIfAbsent(timer.id, timer)
        return buildDisplayState(timer, runtimeRecord)
    }

    private fun buildDisplayState(
        timer: ActiveTimer,
        runtimeRecord: TimerRuntimeRecord?
    ): TimerDisplayState {
        val statusUpper = timer.status.uppercase(Locale.ROOT)
        val isRunning = statusUpper == "RUNNING"
        val isPaused = statusUpper == "PAUSED"
        val isCompleted = statusUpper == "COMPLETED"
        val isCancelled = statusUpper == "CANCELLED"

        val total = timer.durationMillis.coerceAtLeast(1L)
        val remaining = when {
            isRunning -> computeRemainingNow(timer, runtimeRecord)
            isPaused -> computeRemainingNow(timer, runtimeRecord)
            else -> 0L
        }
        val elapsed = (total - remaining).coerceIn(0L, total)
        val progress = (elapsed.toFloat() / total.toFloat()).coerceIn(0f, 1f)

        return TimerDisplayState(
            timerId = timer.id,
            label = timer.label.ifBlank { "Yuzin Timer" },
            totalDurationMillis = total,
            remainingMillis = remaining,
            elapsedMillis = elapsed,
            progressFraction = progress,
            status = statusUpper,
            isRunning = isRunning,
            isPaused = isPaused,
            isCompleted = isCompleted,
            isCancelled = isCancelled,
            formattedRemaining = formatCountdown(remaining),
            endTimeEpochMillis = timer.endTimeEpochMillis
        )
    }

    companion object {
        private const val CLOCK_SHIFT_THRESHOLD_MS = 2500L

        fun formatCountdown(remainingMillis: Long): String {
            val totalSeconds = (remainingMillis.coerceAtLeast(0L) + 999L) / 1000L
            val clampedSeconds = if (remainingMillis <= 0L) 0L else totalSeconds
            val hours = clampedSeconds / 3600L
            val minutes = (clampedSeconds % 3600L) / 60L
            val seconds = clampedSeconds % 60L
            return if (hours > 0L) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%02d:%02d", minutes, seconds)
            }
        }
    }
}
