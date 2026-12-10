package com.example.domain.speech

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class AnnouncementCategory {
    REMINDER_DUE,
    REMINDER_BATCH,
    TIMER_COMPLETE
}

enum class AnnouncementPriority(val weight: Int) {
    URGENT_REMINDER(100),
    TIMER_COMPLETE(80),
    STANDARD_REMINDER(60)
}

data class AnnouncementRequest(
    val id: String,
    val targetKey: String,
    val targetIds: List<Long>,
    val category: AnnouncementCategory,
    val priority: AnnouncementPriority,
    val spokenText: String,
    val languageCode: String,
    val enqueuedAtMillis: Long,
    val expiresAtMillis: Long,
    val userName: String = "Friend",
    val speed: Float = 1.0f,
    val pitch: Float = 1.0f,
    val voiceName: String = "",
    val voiceGender: String = "Neutral",
    val onSpokenCompleted: suspend () -> Unit = {},
    val onCancelledOrExpired: suspend (String) -> Unit = {}
)

data class AnnouncementQueueState(
    val activeRequestId: String? = null,
    val activeTargetKey: String? = null,
    val pendingKeys: List<String> = emptyList(),
    val holdReason: String? = null,
    val lastSpokenTargetKey: String? = null,
    val lastCancelledReason: String? = null,
    val talkBackActive: Boolean = false
)

/**
 * Priority-ordered, collision-safe coordinator for spoken timer and reminder announcements.
 *
 * Guarantees:
 * - Never interrupts active speech recognition / microphone capture or Voice Overlay capture.
 * - Never clobbers active assistant chat TTS playback; waits until TTS finishes before dispatching.
 * - Preempts cleanly if user-initiated speech or assistant reply starts speaking.
 * - Coordinates gently when Accessibility / TalkBack touch exploration is active.
 * - Drops stale expired announcements and cancels queued speech immediately on dismiss/complete/cancel/snooze.
 * - Invokes [AnnouncementRequest.onSpokenCompleted] ONLY upon true `onDone` confirmation from TTS.
 */
class SpeechAnnouncementCoordinator(
    private val scope: CoroutineScope,
    private val ttsSpeakingFlow: Flow<Boolean>,
    private val isTtsSpeakingNow: () -> Boolean,
    private val speechRecognitionStateFlow: Flow<SpeechRecognitionState>,
    private val currentSpeechState: () -> SpeechRecognitionState,
    private val isThinkingFlow: Flow<Boolean>,
    private val isThinkingNow: () -> Boolean,
    private val isWakeActiveNow: () -> Boolean = { false },
    private val talkBackEnabledProvider: () -> Boolean = { false },
    private val suppressDuringTalkBackProvider: () -> Boolean = { false },
    private val talkBackSettleDelayMs: Long = 550L,
    private val postChatTtsGapMs: Long = 160L,
    private val clockMillisProvider: () -> Long = { System.currentTimeMillis() },
    private val speakDispatcher: (
        request: AnnouncementRequest,
        onStart: () -> Unit,
        onDone: () -> Unit,
        onError: (String) -> Unit
    ) -> Unit,
    private val stopSpeechDispatcher: () -> Unit
) {

    private val queueMutex = Mutex()
    private val pendingQueue = mutableListOf<AnnouncementRequest>()
    private var activeRequest: AnnouncementRequest? = null
    private var activeWasInterrupted = false
    private var activeCompletedNormally = false
    private var lastTtsStoppedAtMillis = 0L
    private var waitingForScheduledRetry = false
    private var waitingForPostTtsSettle = false

    private var retryJob: Job? = null
    private var observerJob: Job? = null

    private val _queueState = MutableStateFlow(AnnouncementQueueState())
    val queueState: StateFlow<AnnouncementQueueState> = _queueState.asStateFlow()

    init {
        observerJob = scope.launch {
            launch {
                var wasSpeaking = false
                ttsSpeakingFlow.collectLatest { speaking ->
                    if (!speaking) {
                        if (wasSpeaking) {
                            lastTtsStoppedAtMillis = clockMillisProvider()
                            waitingForPostTtsSettle = false
                            scheduleEvaluate(delayMs = postChatTtsGapMs)
                        } else {
                            scheduleEvaluate(delayMs = 0L)
                        }
                    } else {
                        publishSnapshot(holdReason = "ACTIVE_TTS_SPEAKING")
                    }
                    wasSpeaking = speaking
                }
            }
            launch {
                speechRecognitionStateFlow.collectLatest { state ->
                    if (!isMicCaptureBusy(state)) {
                        scheduleEvaluate(delayMs = 0L)
                    } else {
                        publishSnapshot(holdReason = "MIC_LISTENING")
                    }
                }
            }
            launch {
                isThinkingFlow.collectLatest { thinking ->
                    if (!thinking) {
                        scheduleEvaluate(delayMs = 0L)
                    }
                }
            }
        }
    }

    fun enqueue(request: AnnouncementRequest) {
        if (request.spokenText.isBlank()) return
        scope.launch {
            enqueueAndEvaluate(request)
        }
    }

    suspend fun enqueueAndEvaluate(request: AnnouncementRequest) {
        if (request.spokenText.isBlank()) return
        var replacedOld: AnnouncementRequest? = null
        queueMutex.withLock {
            if (activeRequest?.targetKey == request.targetKey && !activeWasInterrupted) {
                return
            }
            val idx = pendingQueue.indexOfFirst { it.targetKey == request.targetKey }
            if (idx >= 0) {
                replacedOld = pendingQueue.removeAt(idx)
            }
            pendingQueue.add(request)
            sortQueueLocked()
        }
        replacedOld?.let {
            runCatching { it.onCancelledOrExpired("SUPERSEDED") }
        }
        publishSnapshot()
        tryDispatchNext()
    }

    /**
     * Called when user initiates a chat reply or voice input so an ongoing background
     * announcement yields immediately without marking itself SPOKEN.
     */
    fun onUserSpeechOrMicPreempting(reason: String = "PREEMPTED_BY_USER") {
        scope.launch {
            var preemptedActive: AnnouncementRequest? = null
            queueMutex.withLock {
                val active = activeRequest
                if (active != null && !activeCompletedNormally) {
                    activeWasInterrupted = true
                    preemptedActive = active
                    activeRequest = null
                }
            }
            if (preemptedActive != null) {
                stopSpeechDispatcher()
                runCatching { preemptedActive?.onCancelledOrExpired(reason) }
            }
            publishSnapshot(holdReason = reason, lastCancelledReason = reason)
        }
    }

    fun cancelByTargetKey(targetKey: String, reason: String = "TARGET_RESOLVED") {
        scope.launch {
            val removed = mutableListOf<AnnouncementRequest>()
            var shouldStopActive = false
            queueMutex.withLock {
                val it = pendingQueue.iterator()
                while (it.hasNext()) {
                    val item = it.next()
                    if (item.targetKey == targetKey) {
                        removed.add(item)
                        it.remove()
                    }
                }
                val active = activeRequest
                if (active != null && active.targetKey == targetKey && !activeCompletedNormally) {
                    activeWasInterrupted = true
                    shouldStopActive = true
                    removed.add(active)
                    activeRequest = null
                }
            }
            if (shouldStopActive) {
                stopSpeechDispatcher()
            }
            removed.forEach { runCatching { it.onCancelledOrExpired(reason) } }
            publishSnapshot(lastCancelledReason = if (removed.isNotEmpty()) reason else null)
        }
    }

    fun cancelMatchingTargetId(targetId: Long, reason: String = "ITEM_RESOLVED") {
        scope.launch {
            val removed = mutableListOf<AnnouncementRequest>()
            var shouldStopActive = false
            queueMutex.withLock {
                val it = pendingQueue.iterator()
                while (it.hasNext()) {
                    val item = it.next()
                    if (targetId in item.targetIds) {
                        removed.add(item)
                        it.remove()
                    }
                }
                val active = activeRequest
                if (active != null && targetId in active.targetIds && !activeCompletedNormally) {
                    activeWasInterrupted = true
                    shouldStopActive = true
                    removed.add(active)
                    activeRequest = null
                }
            }
            if (shouldStopActive) {
                stopSpeechDispatcher()
            }
            removed.forEach { runCatching { it.onCancelledOrExpired(reason) } }
            publishSnapshot(lastCancelledReason = if (removed.isNotEmpty()) reason else null)
        }
    }

    fun cancelAll(reason: String = "CANCELLED_ALL") {
        retryJob?.cancel()
        scope.launch {
            val removed = mutableListOf<AnnouncementRequest>()
            var shouldStopActive = false
            queueMutex.withLock {
                removed.addAll(pendingQueue)
                pendingQueue.clear()
                val active = activeRequest
                if (active != null && !activeCompletedNormally) {
                    activeWasInterrupted = true
                    shouldStopActive = true
                    removed.add(active)
                    activeRequest = null
                }
            }
            if (shouldStopActive) {
                stopSpeechDispatcher()
            }
            removed.forEach { runCatching { it.onCancelledOrExpired(reason) } }
            publishSnapshot(lastCancelledReason = reason)
        }
    }

    suspend fun evaluateNow() {
        tryDispatchNext()
    }

    fun shutdown() {
        retryJob?.cancel()
        observerJob?.cancel()
    }

    private fun scheduleEvaluate(delayMs: Long) {
        if (pendingQueue.isEmpty() && activeRequest == null) return
        retryJob?.cancel()
        retryJob = scope.launch {
            if (delayMs > 0L) delay(delayMs)
            tryDispatchNext()
        }
    }

    private suspend fun tryDispatchNext() {
        val expiredList = mutableListOf<AnnouncementRequest>()
        var nextToSpeak: AnnouncementRequest? = null
        var holdReason: String? = null
        var retryInMs: Long? = null

        queueMutex.withLock {
            val now = clockMillisProvider()
            val iter = pendingQueue.iterator()
            while (iter.hasNext()) {
                val item = iter.next()
                if (now > item.expiresAtMillis) {
                    expiredList.add(item)
                    iter.remove()
                }
            }
            if (pendingQueue.isEmpty()) {
                return@withLock
            }
            if (activeRequest != null) {
                holdReason = "ACTIVE_ANNOUNCEMENT"
                return@withLock
            }

            val speechState = currentSpeechState()
            if (isMicCaptureBusy(speechState) || isWakeActiveNow() || isThinkingNow()) {
                holdReason = if (isThinkingNow()) "AI_GENERATING" else "MIC_LISTENING"
                retryInMs = 350L
                return@withLock
            }

            if (isTtsSpeakingNow()) {
                holdReason = "ACTIVE_TTS_SPEAKING"
                retryInMs = 250L
                return@withLock
            }

            val talkBackActive = talkBackEnabledProvider()
            if (talkBackActive && suppressDuringTalkBackProvider()) {
                holdReason = "TALKBACK_SUPPRESSED"
                expiredList.addAll(pendingQueue)
                pendingQueue.clear()
                return@withLock
            }
            if (talkBackActive && talkBackSettleDelayMs > 0L && !waitingForScheduledRetry) {
                waitingForScheduledRetry = true
                holdReason = "TALKBACK_DEFER"
                retryInMs = talkBackSettleDelayMs
                return@withLock
            }
            waitingForScheduledRetry = false

            if (lastTtsStoppedAtMillis > 0L && (now - lastTtsStoppedAtMillis) in 0L until postChatTtsGapMs) {
                if (!waitingForPostTtsSettle) {
                    waitingForPostTtsSettle = true
                    val waitRemaining = (postChatTtsGapMs - (now - lastTtsStoppedAtMillis)).coerceAtLeast(25L)
                    holdReason = "POST_TTS_SETTLE"
                    retryInMs = waitRemaining
                    return@withLock
                } else {
                    lastTtsStoppedAtMillis = 0L
                    waitingForPostTtsSettle = false
                }
            } else {
                waitingForPostTtsSettle = false
            }

            sortQueueLocked()
            val candidate = pendingQueue.removeAt(0)
            activeRequest = candidate
            activeWasInterrupted = false
            activeCompletedNormally = false
            nextToSpeak = candidate
        }

        expiredList.forEach { expired ->
            val reason = if (holdReason == "TALKBACK_SUPPRESSED") "TALKBACK_SUPPRESSED" else "STALE_EXPIRED"
            runCatching { expired.onCancelledOrExpired(reason) }
        }

        if (nextToSpeak != null) {
            val req = nextToSpeak!!
            publishSnapshot(holdReason = null)
            dispatchRequest(req)
        } else {
            publishSnapshot(holdReason = holdReason)
            if (retryInMs != null && pendingQueue.isNotEmpty()) {
                scheduleEvaluate(retryInMs!!)
            }
        }
    }

    private fun dispatchRequest(req: AnnouncementRequest) {
        speakDispatcher(
            req,
            {
                publishSnapshot(holdReason = null)
            },
            {
                scope.launch {
                    var shouldInvokeCompleted = false
                    queueMutex.withLock {
                        if (activeRequest?.id == req.id && !activeWasInterrupted && !activeCompletedNormally) {
                            activeCompletedNormally = true
                            activeRequest = null
                            shouldInvokeCompleted = true
                        } else if (activeRequest?.id == req.id) {
                            activeRequest = null
                        }
                    }
                    if (shouldInvokeCompleted) {
                        runCatching { req.onSpokenCompleted() }
                        publishSnapshot(lastSpokenTargetKey = req.targetKey)
                    } else {
                        publishSnapshot()
                    }
                    lastTtsStoppedAtMillis = clockMillisProvider()
                    tryDispatchNext()
                }
            },
            { err ->
                scope.launch {
                    var notifyErr = false
                    queueMutex.withLock {
                        if (activeRequest?.id == req.id) {
                            notifyErr = !activeWasInterrupted
                            activeRequest = null
                        }
                    }
                    if (notifyErr) {
                        runCatching { req.onCancelledOrExpired("TTS_ERROR: $err") }
                    }
                    publishSnapshot(lastCancelledReason = err)
                    tryDispatchNext()
                }
            }
        )
    }

    private fun sortQueueLocked() {
        pendingQueue.sortWith(
            compareByDescending<AnnouncementRequest> { it.priority.weight }
                .thenBy { it.enqueuedAtMillis }
        )
    }

    private fun isMicCaptureBusy(state: SpeechRecognitionState): Boolean {
        return state is SpeechRecognitionState.RequestingPermission ||
            state is SpeechRecognitionState.Starting ||
            state is SpeechRecognitionState.Listening ||
            state is SpeechRecognitionState.Processing
    }

    private fun publishSnapshot(
        holdReason: String? = _queueState.value.holdReason,
        lastSpokenTargetKey: String? = _queueState.value.lastSpokenTargetKey,
        lastCancelledReason: String? = _queueState.value.lastCancelledReason
    ) {
        _queueState.value = AnnouncementQueueState(
            activeRequestId = activeRequest?.id,
            activeTargetKey = activeRequest?.targetKey,
            pendingKeys = pendingQueue.map { it.targetKey },
            holdReason = holdReason,
            lastSpokenTargetKey = lastSpokenTargetKey,
            lastCancelledReason = lastCancelledReason,
            talkBackActive = talkBackEnabledProvider()
        )
    }
}
