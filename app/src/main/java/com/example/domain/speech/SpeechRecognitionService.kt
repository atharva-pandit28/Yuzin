package com.example.domain.speech

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong

enum class VoicePipelineState {
    IDLE,
    REQUESTING_PERMISSION,
    INITIALIZING,
    LISTENING,
    PROCESSING,
    RESULT_RECEIVED,
    ERROR,
    CANCELLED
}

enum class RecognizerBackendMode {
    SYSTEM_DEFAULT,
    EXPLICIT_COMPONENT,
    ON_DEVICE
}

data class RecognitionProviderInfo(
    val isRecognitionAvailable: Boolean = false,
    val isOnDeviceAvailable: Boolean = false,
    val selectedBackendMode: RecognizerBackendMode = RecognizerBackendMode.SYSTEM_DEFAULT,
    val providerPackage: String = "NONE",
    val providerComponentName: String = "",
    val discoveredProvidersCount: Int = 0,
    val supportsMixedHinglishGuarantee: Boolean = false,
    val capabilitySummary: String = "Not inspected"
)

data class VoiceDiagnosticsTelemetry(
    val voiceState: VoicePipelineState = VoicePipelineState.IDLE,
    val recognitionProvider: String = "UNRESOLVED",
    val recognitionAvailable: Boolean = false,
    val onDeviceRecognitionAvailable: Boolean = false,
    val recognizerInitStatus: String = "NOT_INITIALIZED",
    val attemptCount: Int = 0,
    val successCount: Int = 0,
    val failureCount: Int = 0,
    val lastSuccessTimestampMillis: Long? = null,
    val lastErrorCode: Int? = null,
    val lastErrorLabel: String = "NONE",
    val selectedLanguageLocale: String = "en-IN",
    val backendModeUsed: String = RecognizerBackendMode.SYSTEM_DEFAULT.name,
    val multilingualCapabilitySummary: String = "en-IN / hi-IN single-locale intent; Hinglish uses en-IN fallback",
    val lastErrorMessage: String = "NONE",
    val voicePipelineHealthStatus: String = "CONFIGURED"
)

sealed class SpeechRecognitionState {
    abstract val voiceState: VoicePipelineState

    object Idle : SpeechRecognitionState() {
        override val voiceState: VoicePipelineState = VoicePipelineState.IDLE
    }

    object RequestingPermission : SpeechRecognitionState() {
        override val voiceState: VoicePipelineState = VoicePipelineState.REQUESTING_PERMISSION
    }

    object Starting : SpeechRecognitionState() {
        override val voiceState: VoicePipelineState = VoicePipelineState.INITIALIZING
    }

    data class Listening(
        val rmsDb: Float = 0f,
        val partialText: String = ""
    ) : SpeechRecognitionState() {
        override val voiceState: VoicePipelineState = VoicePipelineState.LISTENING
    }

    data class Processing(
        val partialText: String = ""
    ) : SpeechRecognitionState() {
        override val voiceState: VoicePipelineState = VoicePipelineState.PROCESSING
    }

    data class Success(
        val transcript: String,
        val utteranceToken: Long = System.nanoTime(),
        val languageLocale: String = "en-IN",
        val isFinal: Boolean = true
    ) : SpeechRecognitionState() {
        override val voiceState: VoicePipelineState = VoicePipelineState.RESULT_RECEIVED
    }

    data class Error(
        val message: String,
        val errorCode: Int = -1,
        val isPermissionError: Boolean = false
    ) : SpeechRecognitionState() {
        override val voiceState: VoicePipelineState = VoicePipelineState.ERROR
    }

    object Cancelled : SpeechRecognitionState() {
        override val voiceState: VoicePipelineState = VoicePipelineState.CANCELLED
    }

    companion object {
        val Initializing: SpeechRecognitionState
            get() = Starting
    }
}

interface RecognizerHandle {
    fun startListening(intent: Intent)
    fun stopListening()
    fun cancel()
    fun destroy()
}

interface SpeechRecognizerAdapter {
    fun isRecognitionAvailable(): Boolean
    fun hasRecordAudioPermission(): Boolean
    fun createRecognizer(listener: RecognitionListener): RecognizerHandle

    fun isOnDeviceRecognitionAvailable(): Boolean = false

    fun resolveProviderInfo(): RecognitionProviderInfo = RecognitionProviderInfo(
        isRecognitionAvailable = isRecognitionAvailable(),
        isOnDeviceAvailable = isOnDeviceRecognitionAvailable(),
        selectedBackendMode = if (isRecognitionAvailable()) RecognizerBackendMode.SYSTEM_DEFAULT else RecognizerBackendMode.ON_DEVICE,
        providerPackage = if (isRecognitionAvailable()) "adapter_default" else "NONE",
        discoveredProvidersCount = if (isRecognitionAvailable()) 1 else 0,
        capabilitySummary = if (isRecognitionAvailable()) "Adapter recognizer available" else "Unavailable"
    )

    fun resolveExplicitComponent(): ComponentName? = null

    fun createRecognizer(
        listener: RecognitionListener,
        mode: RecognizerBackendMode,
        explicitComponent: ComponentName? = null
    ): RecognizerHandle = createRecognizer(listener)
}

class AndroidSpeechRecognizerAdapter(private val context: Context) : SpeechRecognizerAdapter {
    private val appContext = context.applicationContext

    override fun isRecognitionAvailable(): Boolean {
        return try {
            SpeechRecognizer.isRecognitionAvailable(appContext)
        } catch (_: Exception) {
            false
        }
    }

    override fun isOnDeviceRecognitionAvailable(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
            } catch (_: Exception) {
                false
            }
        } else {
            false
        }
    }

    override fun hasRecordAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    override fun resolveExplicitComponent(): ComponentName? {
        val services = queryRecognitionServices()
        if (services.isEmpty()) return null
        val preferred = services.firstOrNull {
            val pkg = it.serviceInfo?.packageName.orEmpty()
            pkg == "com.google.android.googlequicksearchbox" ||
                pkg == "com.google.android.tts" ||
                pkg == "com.google.android.as"
        } ?: services.first()
        val info = preferred.serviceInfo ?: return null
        return ComponentName(info.packageName, info.name)
    }

    override fun resolveProviderInfo(): RecognitionProviderInfo {
        val systemAvailable = isRecognitionAvailable()
        val onDeviceAvailable = isOnDeviceRecognitionAvailable()
        val services = queryRecognitionServices()
        val component = resolveExplicitComponent()
        val pkg = component?.packageName ?: if (systemAvailable) "system_default" else "NONE"
        val mode = when {
            systemAvailable -> RecognizerBackendMode.SYSTEM_DEFAULT
            component != null -> RecognizerBackendMode.EXPLICIT_COMPONENT
            onDeviceAvailable -> RecognizerBackendMode.ON_DEVICE
            else -> RecognizerBackendMode.SYSTEM_DEFAULT
        }
        val summary = buildString {
            append(if (systemAvailable) "System RecognitionService ready" else "System RecognitionService unavailable")
            append(" • OnDevice=")
            append(if (onDeviceAvailable) "YES" else "NO")
            if (services.isNotEmpty()) {
                append(" • Providers=")
                append(services.size)
            }
        }
        return RecognitionProviderInfo(
            isRecognitionAvailable = systemAvailable || component != null,
            isOnDeviceAvailable = onDeviceAvailable,
            selectedBackendMode = mode,
            providerPackage = pkg,
            providerComponentName = component?.flattenToShortString().orEmpty(),
            discoveredProvidersCount = services.size,
            supportsMixedHinglishGuarantee = false,
            capabilitySummary = summary
        )
    }

    private fun queryRecognitionServices(): List<android.content.pm.ResolveInfo> {
        return try {
            val pm = appContext.packageManager
            val intent = Intent(RecognitionService.SERVICE_INTERFACE)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentServices(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentServices(intent, 0)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    override fun createRecognizer(listener: RecognitionListener): RecognizerHandle {
        return createRecognizer(listener, RecognizerBackendMode.SYSTEM_DEFAULT, null)
    }

    override fun createRecognizer(
        listener: RecognitionListener,
        mode: RecognizerBackendMode,
        explicitComponent: ComponentName?
    ): RecognizerHandle {
        val sr = when {
            mode == RecognizerBackendMode.ON_DEVICE &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                isOnDeviceRecognitionAvailable() -> {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            }
            mode == RecognizerBackendMode.EXPLICIT_COMPONENT && explicitComponent != null -> {
                SpeechRecognizer.createSpeechRecognizer(appContext, explicitComponent)
            }
            else -> {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            }
        }.apply {
            setRecognitionListener(listener)
        }
        return object : RecognizerHandle {
            override fun startListening(intent: Intent) = sr.startListening(intent)
            override fun stopListening() = sr.stopListening()
            override fun cancel() = sr.cancel()
            override fun destroy() = sr.destroy()
        }
    }
}

class SpeechRecognitionService(
    private val context: Context,
    private val adapter: SpeechRecognizerAdapter = AndroidSpeechRecognizerAdapter(context)
) {
    private val appContext = context.applicationContext
    private var activeRecognizer: RecognizerHandle? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var initTimeoutRunnable: Runnable? = null
    private var listeningTimeoutRunnable: Runnable? = null
    private var processingTimeoutRunnable: Runnable? = null
    private var autoResetRunnable: Runnable? = null
    private var retryRunnable: Runnable? = null
    private var pendingStartRunnable: Runnable? = null

    private val sessionGenerator = AtomicLong(0L)
    private val utteranceTokenGenerator = AtomicLong(0L)
    private var activeSessionId: Long = 0L

    private val _state = MutableStateFlow<SpeechRecognitionState>(SpeechRecognitionState.Idle)
    val state: StateFlow<SpeechRecognitionState> = _state.asStateFlow()

    private val _voiceState = MutableStateFlow(VoicePipelineState.IDLE)
    val voiceState: StateFlow<VoicePipelineState> = _voiceState.asStateFlow()

    private val _telemetry = MutableStateFlow(buildInitialTelemetry())
    val telemetry: StateFlow<VoiceDiagnosticsTelemetry> = _telemetry.asStateFlow()

    private fun buildInitialTelemetry(): VoiceDiagnosticsTelemetry {
        val providerInfo = adapter.resolveProviderInfo()
        return VoiceDiagnosticsTelemetry(
            voiceState = VoicePipelineState.IDLE,
            recognitionProvider = providerInfo.providerPackage,
            recognitionAvailable = providerInfo.isRecognitionAvailable,
            onDeviceRecognitionAvailable = providerInfo.isOnDeviceAvailable,
            recognizerInitStatus = if (providerInfo.isRecognitionAvailable || providerInfo.isOnDeviceAvailable) {
                "AVAILABLE_IDLE"
            } else {
                "UNAVAILABLE"
            },
            backendModeUsed = providerInfo.selectedBackendMode.name,
            multilingualCapabilitySummary = buildMultilingualCapabilitySummary(providerInfo)
        )
    }

    private fun buildMultilingualCapabilitySummary(info: RecognitionProviderInfo): String {
        val providerNote = if (info.providerPackage != "NONE") info.providerPackage else "No active provider"
        return "Single-locale RecognitionIntent (en-IN / hi-IN); Hinglish uses en-IN best-effort ($providerNote; mixed-script support depends on device speech service)"
    }

    private fun updateState(newState: SpeechRecognitionState) {
        _voiceState.value = newState.voiceState
        _telemetry.update { it.copy(voiceState = newState.voiceState) }
        _state.value = newState
    }

    private fun runOnMainImmediate(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    private fun cancelTimers() {
        initTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        initTimeoutRunnable = null
        listeningTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        listeningTimeoutRunnable = null
        processingTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        processingTimeoutRunnable = null
        autoResetRunnable?.let { mainHandler.removeCallbacks(it) }
        autoResetRunnable = null
        retryRunnable?.let { mainHandler.removeCallbacks(it) }
        retryRunnable = null
        pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingStartRunnable = null
    }

    fun isAvailable(): Boolean = adapter.isRecognitionAvailable() || adapter.isOnDeviceRecognitionAvailable()

    fun isOnDeviceAvailable(): Boolean = adapter.isOnDeviceRecognitionAvailable()

    fun resolveProviderInfo(): RecognitionProviderInfo = adapter.resolveProviderInfo()

    fun hasRecordAudioPermission(): Boolean = adapter.hasRecordAudioPermission()

    fun refreshDiagnosticsTelemetry(selectedLanguageLocale: String = _telemetry.value.selectedLanguageLocale): VoiceDiagnosticsTelemetry {
        val info = adapter.resolveProviderInfo()
        val hasPerm = adapter.hasRecordAudioPermission()
        val anyAvailable = info.isRecognitionAvailable || info.isOnDeviceAvailable
        val healthStatus = when {
            !hasPerm -> "UNAVAILABLE"
            !anyAvailable -> "UNAVAILABLE"
            _state.value is SpeechRecognitionState.Error -> "FAILED"
            anyAvailable -> "AVAILABLE"
            else -> "CONFIGURED"
        }
        val updated = _telemetry.value.copy(
            voiceState = _state.value.voiceState,
            recognitionProvider = info.providerPackage,
            recognitionAvailable = info.isRecognitionAvailable,
            onDeviceRecognitionAvailable = info.isOnDeviceAvailable,
            recognizerInitStatus = when {
                !hasPerm -> "PERMISSION_DENIED"
                _state.value is SpeechRecognitionState.Listening -> "ACTIVE_LISTENING"
                _state.value is SpeechRecognitionState.Starting -> "INITIALIZING"
                _state.value is SpeechRecognitionState.Error && !anyAvailable -> "UNAVAILABLE"
                _telemetry.value.successCount > 0 -> "VERIFIED_READY"
                anyAvailable -> "AVAILABLE_IDLE"
                else -> "UNAVAILABLE"
            },
            selectedLanguageLocale = selectedLanguageLocale,
            multilingualCapabilitySummary = buildMultilingualCapabilitySummary(info),
            lastErrorMessage = (_state.value as? SpeechRecognitionState.Error)?.message ?: _telemetry.value.lastErrorMessage,
            voicePipelineHealthStatus = healthStatus
        )
        _telemetry.value = updated
        return updated
    }

    fun markRequestingPermission() {
        runOnMainImmediate {
            if (_state.value !is SpeechRecognitionState.Listening && _state.value !is SpeechRecognitionState.Starting) {
                updateState(SpeechRecognitionState.RequestingPermission)
            }
        }
    }

    fun startListening(
        languageLocale: String = "en-IN",
        preferOnDevice: Boolean = false
    ) {
        startListeningInternal(
            languageLocale = languageLocale,
            retryCount = 0,
            preferOnDevice = preferOnDevice,
            useMinimalIntentExtras = false
        )
    }

    private fun startListeningInternal(
        languageLocale: String,
        retryCount: Int,
        preferOnDevice: Boolean,
        useMinimalIntentExtras: Boolean
    ) {
        runOnMainImmediate {
            cancelTimers()

            val providerInfo = adapter.resolveProviderInfo()
            _telemetry.update {
                it.copy(
                    recognitionProvider = providerInfo.providerPackage,
                    recognitionAvailable = providerInfo.isRecognitionAvailable,
                    onDeviceRecognitionAvailable = providerInfo.isOnDeviceAvailable,
                    selectedLanguageLocale = languageLocale,
                    multilingualCapabilitySummary = buildMultilingualCapabilitySummary(providerInfo)
                )
            }

            if (!adapter.hasRecordAudioPermission()) {
                releaseRecognizerOnly()
                _telemetry.update {
                    it.copy(
                        attemptCount = if (retryCount == 0) it.attemptCount + 1 else it.attemptCount,
                        failureCount = it.failureCount + 1,
                        recognizerInitStatus = "PERMISSION_DENIED",
                        lastErrorCode = SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
                        lastErrorLabel = "ERROR_INSUFFICIENT_PERMISSIONS"
                    )
                }
                updateState(
                    SpeechRecognitionState.Error(
                        message = "Microphone permission is required for voice input.",
                        errorCode = SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS,
                        isPermissionError = true
                    )
                )
                return@runOnMainImmediate
            }

            val canUseOnDevice = adapter.isOnDeviceRecognitionAvailable()
            val systemAvailable = adapter.isRecognitionAvailable()
            val explicitComponent = adapter.resolveExplicitComponent()

            if (!systemAvailable && !canUseOnDevice && explicitComponent == null) {
                releaseRecognizerOnly()
                _telemetry.update {
                    it.copy(
                        attemptCount = if (retryCount == 0) it.attemptCount + 1 else it.attemptCount,
                        failureCount = it.failureCount + 1,
                        recognizerInitStatus = "SERVICE_UNAVAILABLE",
                        lastErrorCode = SpeechRecognizer.ERROR_CLIENT,
                        lastErrorLabel = "SERVICE_UNAVAILABLE"
                    )
                }
                updateState(
                    SpeechRecognitionState.Error(
                        message = "Speech recognition service is unavailable on this device. Please install or enable Google Speech Services, or use keyboard input.",
                        errorCode = SpeechRecognizer.ERROR_CLIENT
                    )
                )
                return@runOnMainImmediate
            }

            val backendMode = when {
                preferOnDevice && canUseOnDevice -> RecognizerBackendMode.ON_DEVICE
                systemAvailable -> RecognizerBackendMode.SYSTEM_DEFAULT
                explicitComponent != null -> RecognizerBackendMode.EXPLICIT_COMPONENT
                canUseOnDevice -> RecognizerBackendMode.ON_DEVICE
                else -> RecognizerBackendMode.SYSTEM_DEFAULT
            }

            val hadActiveRecognizer = activeRecognizer != null
            releaseRecognizerOnly()

            val sessionId = sessionGenerator.incrementAndGet()
            activeSessionId = sessionId
            if (retryCount == 0) {
                _telemetry.update {
                    it.copy(
                        attemptCount = it.attemptCount + 1,
                        recognizerInitStatus = "INITIALIZING",
                        backendModeUsed = backendMode.name
                    )
                }
            } else {
                _telemetry.update {
                    it.copy(
                        recognizerInitStatus = "RETRYING_${backendMode.name}",
                        backendModeUsed = backendMode.name
                    )
                }
            }
            // Never pretend microphone is listening until onReadyForSpeech fires
            updateState(SpeechRecognitionState.Starting)

            val launchBlock = Runnable {
                if (sessionId != activeSessionId) return@Runnable
                createAndStartSession(
                    sessionId = sessionId,
                    languageLocale = languageLocale,
                    retryCount = retryCount,
                    backendMode = backendMode,
                    explicitComponent = explicitComponent,
                    useMinimalIntentExtras = useMinimalIntentExtras
                )
            }

            // If we just tore down an active Binder SpeechRecognizer, give the remote service
            // brief settle time so destroy() does not race immediate create/startListening() on physical devices.
            if (hadActiveRecognizer) {
                pendingStartRunnable = launchBlock
                mainHandler.postDelayed(launchBlock, 100L)
            } else {
                launchBlock.run()
            }
        }
    }

    private fun createAndStartSession(
        sessionId: Long,
        languageLocale: String,
        retryCount: Int,
        backendMode: RecognizerBackendMode,
        explicitComponent: ComponentName?,
        useMinimalIntentExtras: Boolean
    ) {
        var terminalDelivered = false

        try {
            val listener = object : RecognitionListener {
                private fun isStale(): Boolean = sessionId != activeSessionId || terminalDelivered

                override fun onReadyForSpeech(params: Bundle?) {
                    if (isStale()) return
                    initTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                    initTimeoutRunnable = null
                    _telemetry.update { it.copy(recognizerInitStatus = "READY_LISTENING") }
                    updateState(SpeechRecognitionState.Listening(rmsDb = 0f, partialText = ""))

                    listeningTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
                    listeningTimeoutRunnable = Runnable {
                        if (sessionId == activeSessionId && !terminalDelivered && _state.value is SpeechRecognitionState.Listening) {
                            terminalDelivered = true
                            releaseRecognizerOnly()
                            recordFailureTelemetry(SpeechRecognizer.ERROR_SPEECH_TIMEOUT, "LISTENING_TIMEOUT")
                            updateState(
                                SpeechRecognitionState.Error(
                                    message = "Listening timed out with no completed speech. Tap mic and try again.",
                                    errorCode = SpeechRecognizer.ERROR_SPEECH_TIMEOUT
                                )
                            )
                            scheduleAutoResetToIdle(sessionId)
                        }
                    }
                    mainHandler.postDelayed(listeningTimeoutRunnable!!, 30_000L)
                }

                override fun onBeginningOfSpeech() {
                    if (isStale()) return
                    val currentPartial = (_state.value as? SpeechRecognitionState.Listening)?.partialText.orEmpty()
                    updateState(SpeechRecognitionState.Listening(rmsDb = 1.5f, partialText = currentPartial))
                }

                override fun onRmsChanged(rmsdB: Float) {
                    if (isStale()) return
                    val current = _state.value
                    if (current is SpeechRecognitionState.Listening) {
                        updateState(current.copy(rmsDb = rmsdB.coerceAtLeast(0f)))
                    }
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    if (isStale()) return
                    cancelTimers()
                    val partial = (_state.value as? SpeechRecognitionState.Listening)?.partialText.orEmpty()
                    _telemetry.update { it.copy(recognizerInitStatus = "PROCESSING_RESULTS") }
                    updateState(SpeechRecognitionState.Processing(partialText = partial))
                    processingTimeoutRunnable = Runnable {
                        if (sessionId == activeSessionId && !terminalDelivered && _state.value is SpeechRecognitionState.Processing) {
                            terminalDelivered = true
                            releaseRecognizerOnly()
                            recordFailureTelemetry(SpeechRecognizer.ERROR_NETWORK_TIMEOUT, "PROCESSING_TIMEOUT")
                            updateState(
                                SpeechRecognitionState.Error(
                                    message = "Speech processing timed out. Tap mic to try again.",
                                    errorCode = SpeechRecognizer.ERROR_NETWORK_TIMEOUT
                                )
                            )
                            scheduleAutoResetToIdle(sessionId)
                        }
                    }
                    mainHandler.postDelayed(processingTimeoutRunnable!!, 8000L)
                }

                override fun onError(error: Int) {
                    if (isStale()) return
                    terminalDelivered = true
                    cancelTimers()
                    releaseRecognizerOnly()

                    // 1. Transient busy -> clean retry once
                    if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY && retryCount == 0) {
                        updateState(SpeechRecognitionState.Starting)
                        retryRunnable = Runnable {
                            startListeningInternal(
                                languageLocale = languageLocale,
                                retryCount = retryCount + 1,
                                preferOnDevice = backendMode == RecognizerBackendMode.ON_DEVICE,
                                useMinimalIntentExtras = useMinimalIntentExtras
                            )
                        }
                        mainHandler.postDelayed(retryRunnable!!, 250L)
                        return
                    }

                    // 2. Language pack unavailable (12/13) -> fallback once to en-US
                    val isLangUnsupported = error == 12 /* ERROR_LANGUAGE_NOT_SUPPORTED */ ||
                        error == 13 /* ERROR_LANGUAGE_UNAVAILABLE */
                    if (isLangUnsupported && !languageLocale.equals("en-US", ignoreCase = true) && retryCount == 0) {
                        updateState(SpeechRecognitionState.Starting)
                        retryRunnable = Runnable {
                            startListeningInternal(
                                languageLocale = "en-US",
                                retryCount = retryCount + 1,
                                preferOnDevice = false,
                                useMinimalIntentExtras = true
                            )
                        }
                        mainHandler.postDelayed(retryRunnable!!, 150L)
                        return
                    }

                    // 3. System recognizer client/compatibility failure -> try explicit RecognitionService or minimal extras once
                    if (error == SpeechRecognizer.ERROR_CLIENT && retryCount == 0) {
                        val nextOnDevice = backendMode == RecognizerBackendMode.SYSTEM_DEFAULT &&
                            adapter.isOnDeviceRecognitionAvailable() && explicitComponent == null
                        updateState(SpeechRecognitionState.Starting)
                        retryRunnable = Runnable {
                            startListeningInternal(
                                languageLocale = languageLocale,
                                retryCount = retryCount + 1,
                                preferOnDevice = nextOnDevice,
                                useMinimalIntentExtras = true
                            )
                        }
                        mainHandler.postDelayed(retryRunnable!!, 200L)
                        return
                    }

                    // 4. Network error -> fallback once to supported On-Device recognizer if available
                    if ((error == SpeechRecognizer.ERROR_NETWORK || error == SpeechRecognizer.ERROR_SERVER) &&
                        backendMode != RecognizerBackendMode.ON_DEVICE &&
                        adapter.isOnDeviceRecognitionAvailable() &&
                        retryCount == 0
                    ) {
                        updateState(SpeechRecognitionState.Starting)
                        retryRunnable = Runnable {
                            startListeningInternal(
                                languageLocale = languageLocale,
                                retryCount = retryCount + 1,
                                preferOnDevice = true,
                                useMinimalIntentExtras = true
                            )
                        }
                        mainHandler.postDelayed(retryRunnable!!, 180L)
                        return
                    }

                    val errorLabel = errorCodeToLabel(error)
                    recordFailureTelemetry(error, errorLabel)
                    val isPerm = error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS
                    val message = errorCodeToUserMessage(error)
                    updateState(
                        SpeechRecognitionState.Error(
                            message = message,
                            errorCode = error,
                            isPermissionError = isPerm
                        )
                    )

                    if (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) {
                        scheduleAutoResetToIdle(sessionId)
                    }
                }

                override fun onResults(results: Bundle?) {
                    if (isStale()) return
                    terminalDelivered = true
                    cancelTimers()
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val text = matches?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                    releaseRecognizerOnly()

                    if (text.isNotEmpty()) {
                        _telemetry.update {
                            it.copy(
                                successCount = it.successCount + 1,
                                lastSuccessTimestampMillis = System.currentTimeMillis(),
                                recognizerInitStatus = "VERIFIED_READY",
                                lastErrorCode = null,
                                lastErrorLabel = "NONE"
                            )
                        }
                        updateState(
                            SpeechRecognitionState.Success(
                                transcript = text,
                                utteranceToken = utteranceTokenGenerator.incrementAndGet(),
                                languageLocale = languageLocale,
                                isFinal = true
                            )
                        )
                    } else {
                        recordFailureTelemetry(SpeechRecognizer.ERROR_NO_MATCH, "EMPTY_RESULTS")
                        updateState(
                            SpeechRecognitionState.Error(
                                message = "No words detected. Tap mic and speak clearly.",
                                errorCode = SpeechRecognizer.ERROR_NO_MATCH
                            )
                        )
                        scheduleAutoResetToIdle(sessionId)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    if (isStale()) return
                    val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val partial = matches?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                    if (partial.isNotEmpty()) {
                        val currentRms = (_state.value as? SpeechRecognitionState.Listening)?.rmsDb ?: 2f
                        updateState(SpeechRecognitionState.Listening(rmsDb = currentRms, partialText = partial))
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            }

            val handle = adapter.createRecognizer(listener, backendMode, explicitComponent)
            activeRecognizer = handle

            initTimeoutRunnable = Runnable {
                if (sessionId == activeSessionId && !terminalDelivered && _state.value is SpeechRecognitionState.Starting) {
                    terminalDelivered = true
                    releaseRecognizerOnly()
                    if (retryCount == 0 && backendMode == RecognizerBackendMode.ON_DEVICE && adapter.isRecognitionAvailable()) {
                        startListeningInternal(
                            languageLocale = languageLocale,
                            retryCount = 1,
                            preferOnDevice = false,
                            useMinimalIntentExtras = true
                        )
                    } else {
                        recordFailureTelemetry(SpeechRecognizer.ERROR_CLIENT, "INIT_WATCHDOG_TIMEOUT")
                        updateState(
                            SpeechRecognitionState.Error(
                                message = "Microphone speech service did not initialize in time. Tap mic to retry.",
                                errorCode = SpeechRecognizer.ERROR_CLIENT
                            )
                        )
                    }
                }
            }
            mainHandler.postDelayed(initTimeoutRunnable!!, 5500L)

            val intent = buildRecognizerIntent(
                languageLocale = languageLocale,
                preferOffline = backendMode == RecognizerBackendMode.ON_DEVICE,
                minimalExtras = useMinimalIntentExtras
            )
            handle.startListening(intent)
        } catch (e: Exception) {
            terminalDelivered = true
            cancelTimers()
            releaseRecognizerOnly()
            recordFailureTelemetry(SpeechRecognizer.ERROR_CLIENT, "START_EXCEPTION")
            updateState(
                SpeechRecognitionState.Error(
                    message = e.localizedMessage ?: "Failed to start speech recognition",
                    errorCode = SpeechRecognizer.ERROR_CLIENT
                )
            )
        }
    }

    private fun recordFailureTelemetry(errorCode: Int, label: String) {
        _telemetry.update {
            it.copy(
                failureCount = it.failureCount + 1,
                lastErrorCode = errorCode,
                lastErrorLabel = label,
                lastErrorMessage = errorCodeToUserMessage(errorCode),
                voicePipelineHealthStatus = if (errorCode == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    "UNAVAILABLE"
                } else {
                    "FAILED"
                },
                recognizerInitStatus = if (errorCode == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                    "PERMISSION_DENIED"
                } else {
                    "ERROR_$label"
                }
            )
        }
    }

    private fun scheduleAutoResetToIdle(sessionId: Long, delayMs: Long = 3500L) {
        autoResetRunnable?.let { mainHandler.removeCallbacks(it) }
        autoResetRunnable = Runnable {
            if (sessionId == activeSessionId &&
                (_state.value is SpeechRecognitionState.Error || _state.value is SpeechRecognitionState.Cancelled)
            ) {
                updateState(SpeechRecognitionState.Idle)
            }
        }
        mainHandler.postDelayed(autoResetRunnable!!, delayMs)
    }

    fun buildRecognizerIntent(
        languageLocale: String,
        preferOffline: Boolean = false,
        minimalExtras: Boolean = false
    ): Intent {
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, appContext.packageName)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageLocale)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageLocale)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            if (preferOffline) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
            if (!minimalExtras) {
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
            }
        }
    }

    /**
     * Stops active audio capture cleanly. If currently listening, allows recognizer
     * to finalize the utterance; otherwise cancels and returns to Idle/Cancelled.
     */
    fun stopListening() {
        runOnMainImmediate {
            val current = _state.value
            if (current is SpeechRecognitionState.Listening && activeRecognizer != null) {
                try {
                    activeRecognizer?.stopListening()
                } catch (_: Exception) {
                    cancelListeningInternal(immediateIdle = false)
                }
            } else if (current !is SpeechRecognitionState.Idle) {
                cancelListeningInternal(immediateIdle = false)
            }
        }
    }

    /**
     * Immediately cancels active recognition without submitting any partial transcript,
     * releases SpeechRecognizer resources, and emits Cancelled (or Idle immediately on background).
     */
    @JvmOverloads
    fun cancelListening(immediateIdle: Boolean = false) {
        runOnMainImmediate {
            cancelListeningInternal(immediateIdle = immediateIdle)
        }
    }

    private fun cancelListeningInternal(immediateIdle: Boolean) {
        val wasActive = _state.value is SpeechRecognitionState.Starting ||
            _state.value is SpeechRecognitionState.Listening ||
            _state.value is SpeechRecognitionState.Processing ||
            _state.value is SpeechRecognitionState.RequestingPermission
        val newSessionId = sessionGenerator.incrementAndGet()
        activeSessionId = newSessionId
        cancelTimers()
        releaseRecognizerOnly()
        if (wasActive && !immediateIdle) {
            updateState(SpeechRecognitionState.Cancelled)
            scheduleAutoResetToIdle(newSessionId, delayMs = 1200L)
        } else {
            updateState(SpeechRecognitionState.Idle)
        }
    }

    private fun releaseRecognizerOnly() {
        val current = activeRecognizer
        activeRecognizer = null
        if (current != null) {
            try {
                current.cancel()
            } catch (_: Exception) {}
            try {
                current.destroy()
            } catch (_: Exception) {}
        }
    }

    fun resetState() {
        runOnMainImmediate {
            cancelTimers()
            if (_state.value !is SpeechRecognitionState.Listening && _state.value !is SpeechRecognitionState.Starting) {
                updateState(SpeechRecognitionState.Idle)
            }
        }
    }

    fun shutdown() {
        runOnMainImmediate {
            cancelListeningInternal(immediateIdle = true)
            mainHandler.removeCallbacksAndMessages(null)
        }
    }

    companion object {
        fun errorCodeToLabel(error: Int): String = when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "ERROR_AUDIO"
            SpeechRecognizer.ERROR_CLIENT -> "ERROR_CLIENT"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "ERROR_INSUFFICIENT_PERMISSIONS"
            SpeechRecognizer.ERROR_NETWORK -> "ERROR_NETWORK"
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ERROR_NETWORK_TIMEOUT"
            SpeechRecognizer.ERROR_NO_MATCH -> "ERROR_NO_MATCH"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ERROR_RECOGNIZER_BUSY"
            SpeechRecognizer.ERROR_SERVER -> "ERROR_SERVER"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "ERROR_SPEECH_TIMEOUT"
            12 -> "ERROR_LANGUAGE_NOT_SUPPORTED"
            13 -> "ERROR_LANGUAGE_UNAVAILABLE"
            else -> "ERROR_CODE_$error"
        }

        fun errorCodeToUserMessage(error: Int): String = when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "Audio recording error. Check microphone access or close other mic apps."
            SpeechRecognizer.ERROR_CLIENT -> "Speech recognition service could not start. Tap Retry or try again."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
            SpeechRecognizer.ERROR_NETWORK -> "Network unavailable for cloud speech recognition."
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition timed out. Check connection."
            SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap mic and speak clearly."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer was busy. Wait a moment and tap mic."
            SpeechRecognizer.ERROR_SERVER -> "Speech recognition server unavailable. Try again."
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard. Tap mic and speak clearly."
            12, 13 -> "Selected speech language pack is unavailable on this device."
            else -> "Speech recognition error ($error)."
        }
    }
}
