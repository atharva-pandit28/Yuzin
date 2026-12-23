package com.example.util

import android.Manifest
import android.app.AlarmManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.PowerManager
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.data.local.ReminderSchedulerTelemetry
import com.example.data.model.AuthState
import com.example.data.model.SyncStatusSummary
import com.example.data.model.UserProfile
import com.example.domain.ai.AiDiagnostic
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.speech.TtsPlaybackTelemetry
import com.example.domain.speech.VoiceDiagnosticsTelemetry
import com.example.domain.speech.VoicePipelineState
import com.example.domain.training.TrainingLabCheckStatus
import com.example.domain.training.TrainingLabDiagnosticCheck
import com.example.domain.training.TrainingSecurityPolicy
import com.example.domain.wake.WakeServiceStatus
import com.google.firebase.FirebaseApp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class DiagnosticCheckStatus {
    HEALTHY,
    WARNING,
    ACTION_REQUIRED,
    INFO
}

data class DiagnosticCheckItem(
    val id: String,
    val title: String,
    val status: DiagnosticCheckStatus,
    val summary: String,
    val guidance: String = ""
)

/**
 * Privacy-safe runtime diagnostic snapshot for investigating device-only failures.
 *
 * Strictly collects structural booleans, counts, service states, and redacted error categories.
 * Never logs or exports chat messages, memory contents, contact names, phone numbers, emails,
 * UIDs, access tokens, or API keys.
 */
data class SafeDiagnosticsSnapshot(
    val generatedAtMillis: Long = System.currentTimeMillis(),
    val packageId: String = BuildConfig.APPLICATION_ID,
    val appVersionName: String = BuildConfig.VERSION_NAME,
    val appVersionCode: Int = BuildConfig.VERSION_CODE,
    val buildType: String = BuildConfig.BUILD_TYPE,
    val androidRelease: String = Build.VERSION.RELEASE ?: "unknown",
    val androidSdkInt: Int = Build.VERSION.SDK_INT,
    val recordAudioGranted: Boolean = false,
    val postNotificationsGranted: Boolean = true,
    val readContactsGranted: Boolean = false,
    val readCalendarGranted: Boolean = false,
    val osNotificationsEnabled: Boolean = true,
    val canScheduleExactAlarms: Boolean = true,
    val ignoringBatteryOptimizations: Boolean = false,
    val voiceSpeechState: String = "IDLE",
    val voicePipelineState: String = VoicePipelineState.IDLE.name,
    val recognitionProvider: String = "UNRESOLVED",
    val recognitionAvailable: Boolean = false,
    val onDeviceRecognitionAvailable: Boolean = false,
    val recognizerInitStatus: String = "NOT_INITIALIZED",
    val recognitionAttemptCount: Int = 0,
    val recognitionSuccessCount: Int = 0,
    val recognitionFailureCount: Int = 0,
    val lastRecognitionSuccessTimestampMillis: Long? = null,
    val lastRecognitionErrorCode: Int? = null,
    val lastRecognitionErrorLabel: String = "NONE",
    val selectedRecognitionLanguage: String = "en-IN",
    val multilingualCapabilitySummary: String = "Single-locale RecognitionIntent (en-IN / hi-IN); Hinglish uses en-IN best-effort",
    val ttsSpeakingState: Boolean = false,
    val audioFocusState: String = "IDLE",
    val wakeServiceStatus: String = WakeServiceStatus.DISABLED.name,
    val ttsEngineMode: String = "DEVICE_SYSTEM",
    val ttsQualityLabel: String = "Auto (Best Available)",
    val voiceConversationEnabled: Boolean = false,
    val spokenResponseEnabled: Boolean = true,
    val spokenRemindersEnabled: Boolean = true,
    val pendingRemindersCount: Int = 0,
    val activeTimersCount: Int = 0,
    val reminderNotificationsEnabled: Boolean = true,
    val globalNotificationsPaused: Boolean = false,
    val firebaseInitialized: Boolean = false,
    val appCheckProvider: String = "UNINITIALIZED",
    val appCheckDebugTokenConfigured: Boolean = false,
    val appCheckTokenSource: String = "UNINITIALIZED",
    val appCheckProjectId: String = "UNKNOWN",
    val appCheckAppIdPresent: Boolean = false,
    val appCheckTokenAcquisitionState: String = "NOT_CHECKED",
    val appCheckTokenAcquisitionError: String = "NONE",
    val authMode: String = "GUEST",
    val syncState: String = "LOCAL_ONLY",
    val pendingSyncChangesCount: Int = 0,
    val syncConflictCount: Int = 0,
    val isNetworkOnline: Boolean = false,
    val aiConnectionStatus: String = "NOT_CHECKED",
    val aiLastModelUsed: String = "NONE",
    val aiLastTaskCategory: String = "NONE",
    val aiBudgetMode: String = "BALANCED",
    val aiTodayTokens: Long = 0L,
    val aiMonthlyTokens: Long = 0L,
    val aiCacheHitsToday: Int = 0,
    val aiResearchCallsToday: Int = 0,
    val aiGroundedTurnsToday: Int = 0,
    val aiSearchFallbacksToday: Int = 0,
    val lastErrorCategory: String = "NONE",
    val lastErrorTimestampMillis: Long? = null,
    val checks: List<DiagnosticCheckItem> = emptyList(),
    val trainingLabSummary: String = "NOT_CONFIGURED",
    val trainingLabChecks: List<TrainingLabDiagnosticCheck> = emptyList(),
    val ragEmbeddingStatus: String = "EMBEDDING_PROVIDER_NOT_CONFIGURED",
    val ragApprovedLibraryChunksCount: Int = 0,
    val ragCrossLanguageSupport: String = "English, Hindi, Hinglish + Scientific Terms",
    val ragKnowledgeGapsCount: Int = 0,
    val behaviourTrainingReadiness: String = "INSUFFICIENT_APPROVED_EXAMPLES",
    val behaviourApprovedExamplesCount: Int = 0,
    val behaviourFeedbackCount: Int = 0,
    val ttsLastLocale: String = "en-IN",
    val ttsChunkCount: Int = 0,
    val ttsWasInterrupted: Boolean = false,
    val ttsLastOutcome: String = "IDLE",
    val reminderSchedulerStatus: String = "IDLE",
    val nextReminderDueAtMillis: Long? = null,
    val nextReminderIsExact: Boolean? = null,
    val nextReminderRecurrence: String = "NONE",
    val missedRemindersCount: Int = 0,
    val hideSensitiveReminderOnLockScreen: Boolean = true,
    val recoveryJobScheduled: Boolean = false,
    val lastScheduleResultCode: String = "IDLE",
    val lastScheduleError: String? = null,
    val lastRecoveryRunAtMillis: Long = 0L,
    val recoveryRunCount: Int = 0,
    val lastPlaybackOutcome: String = "IDLE",
    val lastPlaybackError: String? = null,
    val ttsEngineName: String = "Detecting...",
    val ttsSelectedVoiceId: String = "System Default",
    val ttsSelectedLanguageTag: String = "en-IN",
    val ttsInitStatus: String = "INITIALIZING",
    val ttsLastPlaybackError: String? = null,
    val lastRecognitionErrorMessage: String = "NONE",
    val voiceIntelligencePipelineStatus: String = "CONFIGURED",
    val spokenResponseBehavior: String = "BALANCED"
) {
    fun formatHumanReadableReport(): String {
        val formatter = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val generatedStr = formatter.format(Date(generatedAtMillis))
        val errorTimeStr = lastErrorTimestampMillis?.let { formatter.format(Date(it)) } ?: "Never"

        return buildString {
            appendLine("=== YUZIN SAFE DEVICE DIAGNOSTICS ===")
            appendLine("Generated: $generatedStr")
            appendLine("App: $packageId v$appVersionName ($appVersionCode, $buildType)")
            appendLine("Android: $androidRelease (API $androidSdkInt)")
            appendLine()
            if (checks.isNotEmpty()) {
                appendLine("[8-Check Readiness Matrix]")
                checks.forEach { check ->
                    appendLine("- ${check.title} [${check.status.name}]: ${check.summary}")
                    if (check.guidance.isNotBlank()) {
                        appendLine("  Guidance: ${check.guidance}")
                    }
                }
                appendLine()
            }
            appendLine("[Permissions & Notifications]")
            appendLine("RECORD_AUDIO: ${grantedLabel(recordAudioGranted)}")
            appendLine("POST_NOTIFICATIONS: ${grantedLabel(postNotificationsGranted)}")
            appendLine("READ_CONTACTS: ${grantedLabel(readContactsGranted)}")
            appendLine("READ_CALENDAR: ${grantedLabel(readCalendarGranted)}")
            appendLine("OS Notifications Enabled: $osNotificationsEnabled")
            appendLine("Can Schedule Exact Alarms: $canScheduleExactAlarms")
            appendLine("Battery Optimization Exempt: $ignoringBatteryOptimizations")
            appendLine()
            val lastSpeechSuccessStr = lastRecognitionSuccessTimestampMillis?.let { formatter.format(Date(it)) } ?: "Never"
            appendLine("[Voice & Wake Service]")
            appendLine("Voice State: $voicePipelineState ($voiceSpeechState)")
            appendLine("Recognition Provider: $recognitionProvider")
            appendLine("Recognition Available: $recognitionAvailable • On-Device Available: $onDeviceRecognitionAvailable")
            appendLine("Recognizer Init Status: $recognizerInitStatus")
            appendLine("Recognition Stats: Attempts=$recognitionAttemptCount • Success=$recognitionSuccessCount • Failures=$recognitionFailureCount")
            appendLine("Last Recognition Success: $lastSpeechSuccessStr")
            appendLine("Last Recognition Error: ${lastRecognitionErrorCode ?: "NONE"} ($lastRecognitionErrorLabel)")
            appendLine("Selected Recognition Language: $selectedRecognitionLanguage")
            appendLine("Multilingual Support: $multilingualCapabilitySummary")
            appendLine("Wake Service Status: $wakeServiceStatus")
            appendLine("TTS Speaking State: $ttsSpeakingState • Audio Focus: $audioFocusState")
            appendLine("TTS Playback Telemetry: Outcome=$ttsLastOutcome (Locale=$ttsLastLocale • Chunks=$ttsChunkCount • Interrupted=$ttsWasInterrupted)")
            appendLine("TTS Engine Mode: $ttsEngineMode")
            appendLine("TTS Active Voice Profile: $ttsQualityLabel")
            appendLine("Voice Conversation Mode: $voiceConversationEnabled")
            appendLine("Spoken Responses Enabled: $spokenResponseEnabled")
            appendLine("Spoken Reminder Announcements: $spokenRemindersEnabled")
            appendLine()
            appendLine("[Voice Intelligence]")
            appendLine("Voice Pipeline Status: $voiceIntelligencePipelineStatus")
            appendLine("SpeechRecognizer Availability: ${if (recognitionAvailable || onDeviceRecognitionAvailable) "AVAILABLE" else "UNAVAILABLE"} ($recognitionProvider)")
            appendLine("Microphone Permission: ${grantedLabel(recordAudioGranted)}")
            appendLine("Selected Language: $selectedRecognitionLanguage (TTS=$ttsSelectedLanguageTag)")
            appendLine("Available TTS Engine: $ttsEngineName ($ttsEngineMode)")
            appendLine("Selected Voice: $ttsSelectedVoiceId • $ttsQualityLabel")
            appendLine("Speech Initialization Status: $ttsInitStatus")
            appendLine("Audio Focus Status: $audioFocusState")
            appendLine("Spoken Response Behavior: $spokenResponseBehavior")
            appendLine("Last Recognition Error: $lastRecognitionErrorLabel (${lastRecognitionErrorMessage.take(80)})")
            appendLine("Last Speech Output Error: ${ttsLastPlaybackError?.take(80) ?: "NONE"}")
            appendLine()
            appendLine("[Reminders & Timers]")
            appendLine("Pending Reminders Count: $pendingRemindersCount")
            appendLine("Active Timers Count: $activeTimersCount")
            appendLine("Reminder Notifications Enabled: $reminderNotificationsEnabled")
            appendLine("Global Notifications Paused: $globalNotificationsPaused")
            appendLine()
            val nextReminderStr = nextReminderDueAtMillis?.let { formatter.format(Date(it)) } ?: "None"
            val recoveryAtStr = if (lastRecoveryRunAtMillis > 0L) formatter.format(Date(lastRecoveryRunAtMillis)) else "Never"
            appendLine("[Voice Reminders & Alarms Telemetry]")
            appendLine("Scheduler Status: $reminderSchedulerStatus")
            appendLine("Next Reminder Due: $nextReminderStr (Exact=${nextReminderIsExact ?: "N/A"} • Recurrence=$nextReminderRecurrence)")
            appendLine("Missed Reminders Count: $missedRemindersCount")
            appendLine("Lock-Screen Redaction: ${if (hideSensitiveReminderOnLockScreen) "ON" else "OFF"}")
            appendLine("Recovery Job Scheduled: $recoveryJobScheduled (Runs=$recoveryRunCount • Last=$recoveryAtStr)")
            appendLine("Last Schedule Result: $lastScheduleResultCode • Error=${lastScheduleError?.take(48) ?: "NONE"}")
            appendLine("Last Reminder Playback: $lastPlaybackOutcome • Error=${lastPlaybackError?.take(48) ?: "NONE"}")
            appendLine()
            appendLine("[Firebase, App Check & Sync]")
            appendLine("Firebase Initialized: $firebaseInitialized (Project=$appCheckProjectId • AppIdPresent=$appCheckAppIdPresent)")
            appendLine("App Check Provider: $appCheckProvider ($appCheckTokenSource)")
            appendLine("App Check Debug Token Injected: $appCheckDebugTokenConfigured")
            appendLine("App Check Token Exchange: $appCheckTokenAcquisitionState (Error=$appCheckTokenAcquisitionError)")
            appendLine("Auth Mode: $authMode")
            appendLine("Sync State: $syncState")
            appendLine("Pending Sync Changes: $pendingSyncChangesCount")
            appendLine("Sync Conflicts: $syncConflictCount")
            appendLine("Network Online: $isNetworkOnline")
            appendLine("AI Engine Status: $aiConnectionStatus")
            appendLine("AI Last Model & Route: $aiLastModelUsed ($aiLastTaskCategory)")
            appendLine("AI Usage & Budget: $aiBudgetMode • Today=${aiTodayTokens} tok • Month=${aiMonthlyTokens} tok • CacheHits=$aiCacheHitsToday")
            appendLine("AI Research Metrics: Calls=$aiResearchCallsToday • Grounded=$aiGroundedTurnsToday • Fallbacks=$aiSearchFallbacksToday")
            appendLine()
            appendLine("[Last Error Summary]")
            appendLine("Category: $lastErrorCategory")
            appendLine("Timestamp: $errorTimeStr")
            if (trainingLabChecks.isNotEmpty()) {
                appendLine()
                appendLine("[AI Training Lab Readiness ($trainingLabSummary)]")
                trainingLabChecks.forEach { check ->
                    appendLine("- ${check.title} [${check.status.name}]: ${TrainingSecurityPolicy.redactSensitiveText(check.summary, 200)}")
                    if (check.guidance.isNotBlank()) {
                        appendLine("  Guidance: ${TrainingSecurityPolicy.redactSensitiveText(check.guidance, 180)}")
                    }
                }
            }
            appendLine()
            appendLine("[Knowledge Intelligence & RAG]")
            appendLine("Embedding Provider: $ragEmbeddingStatus")
            appendLine("Approved Library Chunks Indexed: $ragApprovedLibraryChunksCount")
            appendLine("Cross-Language Pipeline: $ragCrossLanguageSupport")
            appendLine("Detected Knowledge Gaps: $ragKnowledgeGapsCount")
            appendLine()
            appendLine("[Behaviour Training Readiness]")
            appendLine("Readiness Status: $behaviourTrainingReadiness (TRAINING_PROVIDER_NOT_CONFIGURED)")
            appendLine("Approved Behaviour Examples: $behaviourApprovedExamplesCount")
            appendLine("Collected Feedback Count: $behaviourFeedbackCount")
            appendLine()
            appendLine("Privacy Notice: Zero messages, memories, contacts, phone numbers, UIDs, emails, tokens, or keys are included.")
        }.trim()
    }

    private fun grantedLabel(granted: Boolean): String = if (granted) "GRANTED" else "DENIED"
}

object SafeDiagnosticsCollector {

    fun collect(
        context: Context,
        profile: UserProfile,
        authState: AuthState,
        syncSummary: SyncStatusSummary,
        syncConflictCount: Int,
        isNetworkOnline: Boolean,
        speechState: SpeechRecognitionState,
        wakeStatus: WakeServiceStatus,
        pendingRemindersCount: Int,
        activeTimersCount: Int,
        lastErrorCategory: String,
        lastErrorTimestampMillis: Long?,
        latestAiDiagnostic: AiDiagnostic? = null,
        aiUsageSnapshot: com.example.domain.ai.AiUsageSnapshot? = null,
        ttsQualityLabel: String = "Auto (Best Available)",
        trainingLabChecks: List<TrainingLabDiagnosticCheck> = emptyList(),
        voiceTelemetry: VoiceDiagnosticsTelemetry = VoiceDiagnosticsTelemetry(),
        ttsSpeakingState: Boolean = false,
        audioFocusState: String = "IDLE",
        nowMillis: Long = System.currentTimeMillis(),
        ttsPlaybackTelemetry: TtsPlaybackTelemetry = TtsPlaybackTelemetry(),
        reminderSchedulerTelemetry: ReminderSchedulerTelemetry = ReminderSchedulerTelemetry(),
        hideSensitiveReminderOnLockScreen: Boolean = true,
        recoveryJobScheduled: Boolean = false,
        missedRemindersCount: Int = 0,
        nextReminderDueAtMillis: Long? = null,
        nextReminderIsExact: Boolean? = null,
        nextReminderRecurrence: String = "NONE",
        ttsEngineName: String = "Detecting...",
        ttsSelectedVoiceId: String = "System Default",
        ttsSelectedLanguageTag: String = "en-IN",
        ttsInitStatus: String = "INITIALIZING",
        ttsLastPlaybackError: String? = null,
        spokenResponseBehavior: String = "BALANCED"
    ): SafeDiagnosticsSnapshot {
        val recordAudio = hasPermission(context, Manifest.permission.RECORD_AUDIO)
        val postNotifications = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            hasPermission(context, Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
        val readContacts = hasPermission(context, Manifest.permission.READ_CONTACTS)
        val readCalendar = hasPermission(context, Manifest.permission.READ_CALENDAR)

        val osNotificationsEnabled = try {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        } catch (_: Exception) {
            true
        }

        val canExactAlarms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
                alarmManager?.canScheduleExactAlarms() ?: false
            } catch (_: Exception) {
                false
            }
        } else {
            true
        }

        val ignoringBattery = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            try {
                val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                powerManager?.isIgnoringBatteryOptimizations(context.packageName) ?: false
            } catch (_: Exception) {
                false
            }
        } else {
            true
        }

        val firebaseInit = try {
            FirebaseApp.getApps(context).isNotEmpty()
        } catch (_: Exception) {
            false
        }
        val appCheckStatus = AppCheckStatusTracker.latestStatus

        val speechLabel = when (speechState) {
            is SpeechRecognitionState.Idle -> "IDLE"
            is SpeechRecognitionState.RequestingPermission -> "REQUESTING_PERMISSION"
            is SpeechRecognitionState.Starting -> "INITIALIZING"
            is SpeechRecognitionState.Listening -> "LISTENING"
            is SpeechRecognitionState.Processing -> "PROCESSING"
            is SpeechRecognitionState.Success -> "RESULT_RECEIVED"
            is SpeechRecognitionState.Error -> "ERROR"
            is SpeechRecognitionState.Cancelled -> "CANCELLED"
        }

        val authMode = when (authState) {
            is AuthState.SignedIn -> "SIGNED_IN"
            AuthState.SigningIn -> "SIGNING_IN"
            AuthState.Guest -> "GUEST"
            is AuthState.Error -> "AUTH_ERROR"
        }

        val safeCategory = sanitizeCategory(lastErrorCategory)
        val resolvedFirebaseInit = firebaseInit || appCheckStatus.firebaseInitialized
        val aiStatus = latestAiDiagnostic?.code?.name ?: if (!resolvedFirebaseInit) {
            "FIREBASE_UNINITIALIZED"
        } else {
            "READY_UNVERIFIED"
        }

        val checks = buildChecks(
            resolvedFirebaseInit = resolvedFirebaseInit,
            appCheckStatus = appCheckStatus,
            isNetworkOnline = isNetworkOnline,
            latestAiDiagnostic = latestAiDiagnostic,
            aiUsageSnapshot = aiUsageSnapshot,
            authState = authState,
            syncSummary = syncSummary,
            syncConflictCount = syncConflictCount,
            recordAudio = recordAudio,
            speechLabel = speechLabel,
            voiceTelemetry = voiceTelemetry,
            wakeStatus = wakeStatus,
            ttsEngineMode = profile.ttsEngineMode,
            ttsQualityLabel = ttsQualityLabel,
            spokenResponseEnabled = profile.spokenResponseEnabled,
            postNotifications = postNotifications,
            osNotificationsEnabled = osNotificationsEnabled,
            canExactAlarms = canExactAlarms,
            spokenRemindersEnabled = profile.spokenRemindersEnabled,
            reminderNotificationsEnabled = profile.reminderNotificationsEnabled,
            globalNotificationsPaused = profile.globalNotificationsPaused
        )

        return SafeDiagnosticsSnapshot(
            generatedAtMillis = nowMillis,
            packageId = BuildConfig.APPLICATION_ID,
            appVersionName = BuildConfig.VERSION_NAME,
            appVersionCode = BuildConfig.VERSION_CODE,
            buildType = BuildConfig.BUILD_TYPE,
            androidRelease = Build.VERSION.RELEASE ?: "unknown",
            androidSdkInt = Build.VERSION.SDK_INT,
            recordAudioGranted = recordAudio,
            postNotificationsGranted = postNotifications,
            readContactsGranted = readContacts,
            readCalendarGranted = readCalendar,
            osNotificationsEnabled = osNotificationsEnabled,
            canScheduleExactAlarms = canExactAlarms,
            ignoringBatteryOptimizations = ignoringBattery,
            voiceSpeechState = speechLabel,
            voicePipelineState = speechState.voiceState.name,
            recognitionProvider = voiceTelemetry.recognitionProvider,
            recognitionAvailable = voiceTelemetry.recognitionAvailable,
            onDeviceRecognitionAvailable = voiceTelemetry.onDeviceRecognitionAvailable,
            recognizerInitStatus = voiceTelemetry.recognizerInitStatus,
            recognitionAttemptCount = voiceTelemetry.attemptCount,
            recognitionSuccessCount = voiceTelemetry.successCount,
            recognitionFailureCount = voiceTelemetry.failureCount,
            lastRecognitionSuccessTimestampMillis = voiceTelemetry.lastSuccessTimestampMillis,
            lastRecognitionErrorCode = voiceTelemetry.lastErrorCode,
            lastRecognitionErrorLabel = voiceTelemetry.lastErrorLabel,
            selectedRecognitionLanguage = voiceTelemetry.selectedLanguageLocale,
            multilingualCapabilitySummary = voiceTelemetry.multilingualCapabilitySummary,
            ttsSpeakingState = ttsSpeakingState,
            audioFocusState = audioFocusState,
            wakeServiceStatus = wakeStatus.name,
            ttsEngineMode = profile.ttsEngineMode,
            ttsQualityLabel = ttsQualityLabel,
            voiceConversationEnabled = profile.voiceConversationEnabled,
            spokenResponseEnabled = profile.spokenResponseEnabled,
            spokenRemindersEnabled = profile.spokenRemindersEnabled,
            pendingRemindersCount = pendingRemindersCount.coerceAtLeast(0),
            activeTimersCount = activeTimersCount.coerceAtLeast(0),
            reminderNotificationsEnabled = profile.reminderNotificationsEnabled,
            globalNotificationsPaused = profile.globalNotificationsPaused,
            firebaseInitialized = resolvedFirebaseInit,
            appCheckProvider = appCheckStatus.providerName,
            appCheckDebugTokenConfigured = appCheckStatus.debugTokenProvided,
            appCheckTokenSource = appCheckStatus.tokenSource,
            appCheckProjectId = sanitizeIdentifier(appCheckStatus.firebaseProjectId),
            appCheckAppIdPresent = appCheckStatus.firebaseAppIdPresent,
            appCheckTokenAcquisitionState = sanitizeCategory(appCheckStatus.tokenAcquisitionState),
            appCheckTokenAcquisitionError = sanitizeCategory(appCheckStatus.tokenAcquisitionError),
            authMode = authMode,
            syncState = syncSummary.state.name,
            pendingSyncChangesCount = syncSummary.pendingChangesCount.coerceAtLeast(0),
            syncConflictCount = syncConflictCount.coerceAtLeast(0),
            isNetworkOnline = isNetworkOnline,
            aiConnectionStatus = aiStatus,
            aiLastModelUsed = aiUsageSnapshot?.lastModelUsed ?: "NONE",
            aiLastTaskCategory = aiUsageSnapshot?.lastTaskCategory ?: "NONE",
            aiBudgetMode = aiUsageSnapshot?.budgetMode?.name ?: "BALANCED",
            aiTodayTokens = aiUsageSnapshot?.todayTokens ?: 0L,
            aiMonthlyTokens = aiUsageSnapshot?.monthlyTokens ?: 0L,
            aiCacheHitsToday = aiUsageSnapshot?.cacheHitsToday ?: 0,
            aiResearchCallsToday = aiUsageSnapshot?.researchCallsToday ?: 0,
            aiGroundedTurnsToday = aiUsageSnapshot?.groundedTurnsToday ?: 0,
            aiSearchFallbacksToday = aiUsageSnapshot?.searchFallbacksToday ?: 0,
            lastErrorCategory = safeCategory,
            lastErrorTimestampMillis = lastErrorTimestampMillis,
            checks = checks,
            trainingLabSummary = resolvedTrainingLabSummary(resolvedTrainingLabChecks(trainingLabChecks, resolvedFirebaseInit, authState)),
            trainingLabChecks = resolvedTrainingLabChecks(trainingLabChecks, resolvedFirebaseInit, authState),
            ragEmbeddingStatus = com.example.domain.knowledge.rag.HybridRagEngine.getEmbeddingProvider().status.name,
            ragApprovedLibraryChunksCount = com.example.domain.knowledge.SemanticKnowledgeRetriever.getApprovedLibraryChunksCount(
                (authState as? AuthState.SignedIn)?.uid ?: "local_user"
            ),
            ragCrossLanguageSupport = if (com.example.domain.knowledge.rag.HybridRagEngine.getConfig().enableMultilingualExpansion) {
                "English, Hindi, Hinglish + Scientific Terms"
            } else {
                "Exact Lexical Only"
            },
            ttsLastLocale = ttsPlaybackTelemetry.lastLocale,
            ttsChunkCount = ttsPlaybackTelemetry.chunkCount.coerceAtLeast(0),
            ttsWasInterrupted = ttsPlaybackTelemetry.wasInterrupted,
            ttsLastOutcome = ttsPlaybackTelemetry.lastOutcome,
            reminderSchedulerStatus = when {
                profile.globalNotificationsPaused -> "PAUSED"
                !postNotifications || !osNotificationsEnabled -> "NOTIFICATIONS_BLOCKED"
                missedRemindersCount > 0 -> "MISSED_PRESENT"
                !canExactAlarms -> "APPROXIMATE_ONLY"
                pendingRemindersCount > 0 -> "SCHEDULED_READY"
                else -> "IDLE"
            },
            nextReminderDueAtMillis = nextReminderDueAtMillis,
            nextReminderIsExact = nextReminderIsExact,
            nextReminderRecurrence = sanitizeCategory(nextReminderRecurrence),
            missedRemindersCount = missedRemindersCount.coerceAtLeast(0),
            hideSensitiveReminderOnLockScreen = hideSensitiveReminderOnLockScreen,
            recoveryJobScheduled = recoveryJobScheduled,
            lastScheduleResultCode = sanitizeCategory(reminderSchedulerTelemetry.lastScheduleResultCode),
            lastScheduleError = reminderSchedulerTelemetry.lastScheduleError?.let(::sanitizeCategory),
            lastRecoveryRunAtMillis = reminderSchedulerTelemetry.lastRecoveryRunAtMillis,
            recoveryRunCount = reminderSchedulerTelemetry.recoveryRunCount.coerceAtLeast(0),
            lastPlaybackOutcome = sanitizeCategory(reminderSchedulerTelemetry.lastPlaybackOutcome),
            lastPlaybackError = reminderSchedulerTelemetry.lastPlaybackError?.let(::sanitizeCategory),
            ttsEngineName = ttsEngineName.ifBlank { "UNAVAILABLE" }.take(64),
            ttsSelectedVoiceId = ttsSelectedVoiceId.ifBlank { "System Default" }.take(64),
            ttsSelectedLanguageTag = ttsSelectedLanguageTag.ifBlank { voiceTelemetry.selectedLanguageLocale }.take(24),
            ttsInitStatus = sanitizeCategory(ttsInitStatus),
            ttsLastPlaybackError = ttsLastPlaybackError?.take(96),
            lastRecognitionErrorMessage = voiceTelemetry.lastErrorMessage.ifBlank { "NONE" }.take(96),
            voiceIntelligencePipelineStatus = when {
                !recordAudio -> "UNAVAILABLE"
                ttsInitStatus.equals("FAILED", ignoreCase = true) ||
                    voiceTelemetry.voicePipelineHealthStatus.equals("FAILED", ignoreCase = true) ||
                    !ttsLastPlaybackError.isNullOrBlank() -> "FAILED"
                (!voiceTelemetry.recognitionAvailable && !voiceTelemetry.onDeviceRecognitionAvailable) -> "UNAVAILABLE"
                ttsInitStatus.equals("READY", ignoreCase = true) &&
                    (voiceTelemetry.recognitionAvailable || voiceTelemetry.onDeviceRecognitionAvailable) -> "AVAILABLE"
                else -> "CONFIGURED"
            },
            spokenResponseBehavior = sanitizeCategory(spokenResponseBehavior)
        )
    }

    private fun resolvedTrainingLabChecks(
        provided: List<TrainingLabDiagnosticCheck>,
        firebaseReady: Boolean,
        authState: AuthState
    ): List<TrainingLabDiagnosticCheck> {
        if (provided.isNotEmpty()) return provided
        val authStatus = when (authState) {
            is AuthState.SignedIn -> TrainingLabCheckStatus.CONNECTED
            AuthState.Guest -> TrainingLabCheckStatus.UNAUTHORIZED
            AuthState.SigningIn -> TrainingLabCheckStatus.DEGRADED
            is AuthState.Error -> TrainingLabCheckStatus.ERROR
        }
        return listOf(
            TrainingLabDiagnosticCheck("training_backend", "Backend Availability", TrainingLabCheckStatus.NOT_CONFIGURED, "No Cloud Run orchestrator URL configured"),
            TrainingLabDiagnosticCheck("training_storage", "Storage Connectivity", TrainingLabCheckStatus.NOT_CONFIGURED, "No GCS bucket configured"),
            TrainingLabDiagnosticCheck("training_dataset_registry", "Dataset Registry", TrainingLabCheckStatus.CONNECTED, "Room metadata store initialized"),
            TrainingLabDiagnosticCheck("training_model_registry", "Model Registry", TrainingLabCheckStatus.CONNECTED, "Room model registry initialized"),
            TrainingLabDiagnosticCheck("training_job_queue", "Training Job Queue", TrainingLabCheckStatus.NOT_CONFIGURED, "Cloud Tasks queue not configured"),
            TrainingLabDiagnosticCheck("training_gpu_worker", "GPU Worker Availability", TrainingLabCheckStatus.NOT_CONFIGURED, "No live GPU worker endpoint attached"),
            TrainingLabDiagnosticCheck("training_auth", "Training Authentication & RBAC", authStatus, if (authState is AuthState.SignedIn) "Signed-in session active" else "Guest read-only mode"),
            TrainingLabDiagnosticCheck("training_config", "Configuration Completeness", if (firebaseReady) TrainingLabCheckStatus.DEGRADED else TrainingLabCheckStatus.NOT_CONFIGURED, "Cloud infrastructure endpoints awaiting deployment")
        )
    }

    private fun resolvedTrainingLabSummary(checks: List<TrainingLabDiagnosticCheck>): String {
        return when {
            checks.any { it.status == TrainingLabCheckStatus.ERROR } -> TrainingLabCheckStatus.ERROR.name
            checks.any { it.status == TrainingLabCheckStatus.UNAUTHORIZED } -> TrainingLabCheckStatus.UNAUTHORIZED.name
            checks.any { it.status == TrainingLabCheckStatus.DISCONNECTED } -> TrainingLabCheckStatus.DISCONNECTED.name
            checks.all { it.status == TrainingLabCheckStatus.CONNECTED } -> TrainingLabCheckStatus.CONNECTED.name
            checks.any { it.status == TrainingLabCheckStatus.DEGRADED } -> TrainingLabCheckStatus.DEGRADED.name
            else -> TrainingLabCheckStatus.NOT_CONFIGURED.name
        }
    }

    private fun buildChecks(
        resolvedFirebaseInit: Boolean,
        appCheckStatus: AppCheckRuntimeStatus,
        isNetworkOnline: Boolean,
        latestAiDiagnostic: AiDiagnostic?,
        aiUsageSnapshot: com.example.domain.ai.AiUsageSnapshot?,
        authState: AuthState,
        syncSummary: SyncStatusSummary,
        syncConflictCount: Int,
        recordAudio: Boolean,
        speechLabel: String,
        voiceTelemetry: VoiceDiagnosticsTelemetry,
        wakeStatus: WakeServiceStatus,
        ttsEngineMode: String,
        ttsQualityLabel: String,
        spokenResponseEnabled: Boolean,
        postNotifications: Boolean,
        osNotificationsEnabled: Boolean,
        canExactAlarms: Boolean,
        spokenRemindersEnabled: Boolean,
        reminderNotificationsEnabled: Boolean,
        globalNotificationsPaused: Boolean
    ): List<DiagnosticCheckItem> {
        val firebaseCheck = when {
            !resolvedFirebaseInit -> DiagnosticCheckItem(
                id = "firebase_init",
                title = "Firebase Initialization",
                status = DiagnosticCheckStatus.ACTION_REQUIRED,
                summary = "FirebaseApp uninitialized",
                guidance = appCheckStatus.safeGuidance()
            )
            appCheckStatus.tokenAcquisitionState == "TOKEN_FAILED" -> DiagnosticCheckItem(
                id = "firebase_init",
                title = "Firebase Initialization",
                status = DiagnosticCheckStatus.ACTION_REQUIRED,
                summary = "App Check token exchange failed (${appCheckStatus.tokenAcquisitionError}) • ${appCheckStatus.providerName}",
                guidance = appCheckStatus.safeGuidance()
            )
            appCheckStatus.providerName == "DEBUG_PROVIDER" && !appCheckStatus.debugTokenProvided -> DiagnosticCheckItem(
                id = "firebase_init",
                title = "Firebase Initialization",
                status = DiagnosticCheckStatus.WARNING,
                summary = "Initialized • Debug App Check (${appCheckStatus.tokenSource})",
                guidance = appCheckStatus.safeGuidance()
            )
            else -> DiagnosticCheckItem(
                id = "firebase_init",
                title = "Firebase Initialization",
                status = DiagnosticCheckStatus.HEALTHY,
                summary = "Initialized • ${appCheckStatus.providerName} (${appCheckStatus.tokenSource}) • Token=${appCheckStatus.tokenAcquisitionState}"
            )
        }

        val liveGeminiCheck = when {
            latestAiDiagnostic != null && !latestAiDiagnostic.isLiveVerified &&
                latestAiDiagnostic.code != com.example.domain.ai.AiDiagnosticCode.OFFLINE_LOCAL_MODE -> {
                val isCritical = latestAiDiagnostic.code in setOf(
                    com.example.domain.ai.AiDiagnosticCode.APP_CHECK_FAILURE,
                    com.example.domain.ai.AiDiagnosticCode.CONFIG_OR_AUTH_FAILURE,
                    com.example.domain.ai.AiDiagnosticCode.FIREBASE_NOT_INITIALIZED
                )
                DiagnosticCheckItem(
                    id = "live_gemini",
                    title = "Live Gemini Connectivity",
                    status = if (isCritical) DiagnosticCheckStatus.ACTION_REQUIRED else DiagnosticCheckStatus.WARNING,
                    summary = "${latestAiDiagnostic.categoryDisplayName()}: ${latestAiDiagnostic.userFriendlyReason()}",
                    guidance = latestAiDiagnostic.actionableGuidance
                )
            }
            !isNetworkOnline -> DiagnosticCheckItem(
                id = "live_gemini",
                title = "Live Gemini Connectivity",
                status = DiagnosticCheckStatus.WARNING,
                summary = "Network Failure: Device appears offline",
                guidance = "Connect to Wi-Fi or cellular data, then tap TEST LIVE GEMINI."
            )
            latestAiDiagnostic == null -> DiagnosticCheckItem(
                id = "live_gemini",
                title = "Live Gemini Connectivity",
                status = DiagnosticCheckStatus.INFO,
                summary = "Not probed yet",
                guidance = "Tap 'TEST LIVE GEMINI' to verify live model reachability."
            )
            latestAiDiagnostic.isLiveVerified -> DiagnosticCheckItem(
                id = "live_gemini",
                title = "Live Gemini Connectivity",
                status = DiagnosticCheckStatus.HEALTHY,
                summary = "Verified • ${latestAiDiagnostic.modelAttempted ?: "gemini"}"
            )
            else -> DiagnosticCheckItem(
                id = "live_gemini",
                title = "Live Gemini Connectivity",
                status = DiagnosticCheckStatus.INFO,
                summary = "Awaiting live Gemini probe",
                guidance = latestAiDiagnostic.actionableGuidance.ifBlank {
                    "Tap 'TEST LIVE GEMINI' to verify live model reachability."
                }
            )
        }

        val researchCalls = aiUsageSnapshot?.researchCallsToday ?: 0
        val groundedTurns = aiUsageSnapshot?.groundedTurnsToday ?: 0
        val searchFallbacks = aiUsageSnapshot?.searchFallbacksToday ?: 0
        val searchCheck = when {
            !isNetworkOnline -> DiagnosticCheckItem(
                id = "google_search",
                title = "Google Search Grounding",
                status = DiagnosticCheckStatus.WARNING,
                summary = "Offline — live web research unavailable",
                guidance = "Yuzin will state when verified live sources are unreachable."
            )
            researchCalls == 0 -> DiagnosticCheckItem(
                id = "google_search",
                title = "Google Search Grounding",
                status = DiagnosticCheckStatus.INFO,
                summary = "Ready (0 searches run today)"
            )
            groundedTurns > 0 -> DiagnosticCheckItem(
                id = "google_search",
                title = "Google Search Grounding",
                status = DiagnosticCheckStatus.HEALTHY,
                summary = "$groundedTurns/$researchCalls search(es) grounded today ($searchFallbacks fallback)"
            )
            else -> DiagnosticCheckItem(
                id = "google_search",
                title = "Google Search Grounding",
                status = DiagnosticCheckStatus.WARNING,
                summary = "$researchCalls search attempt(s), $searchFallbacks fallback(s)",
                guidance = "Check live Gemini connectivity or Firebase AI Logic grounding availability."
            )
        }

        val signInCheck = when (authState) {
            is AuthState.SignedIn -> when {
                syncConflictCount > 0 -> DiagnosticCheckItem(
                    id = "google_sign_in",
                    title = "Google Sign-In",
                    status = DiagnosticCheckStatus.WARNING,
                    summary = "Signed in • $syncConflictCount sync conflict(s)",
                    guidance = "Review conflicts in Account & Sync settings."
                )
                syncSummary.state == com.example.data.model.CloudSyncState.SYNC_ERROR -> DiagnosticCheckItem(
                    id = "google_sign_in",
                    title = "Google Sign-In",
                    status = DiagnosticCheckStatus.WARNING,
                    summary = "Signed in • Sync error (${syncSummary.pendingChangesCount} queued)"
                )
                else -> DiagnosticCheckItem(
                    id = "google_sign_in",
                    title = "Google Sign-In",
                    status = DiagnosticCheckStatus.HEALTHY,
                    summary = "Signed in • ${syncSummary.state.name}"
                )
            }
            AuthState.SigningIn -> DiagnosticCheckItem(
                id = "google_sign_in",
                title = "Google Sign-In",
                status = DiagnosticCheckStatus.INFO,
                summary = "Google Sign-In in progress"
            )
            is AuthState.Error -> DiagnosticCheckItem(
                id = "google_sign_in",
                title = "Google Sign-In",
                status = DiagnosticCheckStatus.ACTION_REQUIRED,
                summary = "Sign-in needs attention",
                guidance = "Open the Google Sign-In page to retry or add a Google account in device Settings."
            )
            AuthState.Guest -> DiagnosticCheckItem(
                id = "google_sign_in",
                title = "Google Sign-In",
                status = DiagnosticCheckStatus.INFO,
                summary = "Guest mode (local-only)",
                guidance = "Optional: tap Account / Sign in with Google to enable cloud sync."
            )
        }

        val speechCheck = when {
            !recordAudio -> DiagnosticCheckItem(
                id = "speech_recognition",
                title = "Speech Recognition",
                status = DiagnosticCheckStatus.ACTION_REQUIRED,
                summary = "Microphone permission not granted",
                guidance = "Tap the mic button or grant RECORD_AUDIO in Android Settings."
            )
            !voiceTelemetry.recognitionAvailable && !voiceTelemetry.onDeviceRecognitionAvailable &&
                voiceTelemetry.recognitionProvider != "UNRESOLVED" -> DiagnosticCheckItem(
                id = "speech_recognition",
                title = "Speech Recognition",
                status = DiagnosticCheckStatus.ACTION_REQUIRED,
                summary = "No active Android speech provider (${voiceTelemetry.recognitionProvider})",
                guidance = "Install or enable Google Speech Services, then run Test Mic & Speech Recognition."
            )
            speechLabel == "ERROR" -> DiagnosticCheckItem(
                id = "speech_recognition",
                title = "Speech Recognition",
                status = DiagnosticCheckStatus.WARNING,
                summary = "Last Error=${voiceTelemetry.lastErrorLabel} • Provider=${voiceTelemetry.recognitionProvider} • Wake=${wakeStatus.name}"
            )
            else -> DiagnosticCheckItem(
                id = "speech_recognition",
                title = "Speech Recognition",
                status = DiagnosticCheckStatus.HEALTHY,
                summary = "Mic granted • State=$speechLabel • Provider=${voiceTelemetry.recognitionProvider} • Ok=${voiceTelemetry.successCount}/${voiceTelemetry.attemptCount}"
            )
        }

        val ttsCheck = when {
            !spokenResponseEnabled -> DiagnosticCheckItem(
                id = "text_to_speech",
                title = "Text-to-Speech",
                status = DiagnosticCheckStatus.INFO,
                summary = "Spoken output muted • $ttsQualityLabel"
            )
            else -> DiagnosticCheckItem(
                id = "text_to_speech",
                title = "Text-to-Speech",
                status = DiagnosticCheckStatus.HEALTHY,
                summary = "$ttsEngineMode • $ttsQualityLabel"
            )
        }

        val reminderCheck = when {
            globalNotificationsPaused -> DiagnosticCheckItem(
                id = "reminder_alerts",
                title = "Reminder Alerts",
                status = DiagnosticCheckStatus.INFO,
                summary = "All proactive alerts paused"
            )
            !postNotifications || !osNotificationsEnabled -> DiagnosticCheckItem(
                id = "reminder_alerts",
                title = "Reminder Alerts",
                status = DiagnosticCheckStatus.ACTION_REQUIRED,
                summary = "Notification permission or OS channel disabled",
                guidance = "Enable Notifications for Yuzin so due reminders alert reliably."
            )
            !canExactAlarms -> DiagnosticCheckItem(
                id = "reminder_alerts",
                title = "Reminder Alerts",
                status = DiagnosticCheckStatus.WARNING,
                summary = "Approximate alarms (Exact Alarm off) • Spoken=${if (spokenRemindersEnabled) "ON" else "OFF"}",
                guidance = "Grant Alarms & reminders in Settings for exact-minute delivery."
            )
            else -> DiagnosticCheckItem(
                id = "reminder_alerts",
                title = "Reminder Alerts",
                status = DiagnosticCheckStatus.HEALTHY,
                summary = "Exact alarms ready • Alerts=${if (reminderNotificationsEnabled) "ON" else "OFF"} • Spoken=${if (spokenRemindersEnabled) "ON" else "OFF"}"
            )
        }

        val appLaunchCheck = DiagnosticCheckItem(
            id = "app_launching",
            title = "App Launching",
            status = DiagnosticCheckStatus.HEALTHY,
            summary = "Local PackageManager resolver ready (privacy-scoped queries)"
        )

        return listOf(
            firebaseCheck,
            liveGeminiCheck,
            searchCheck,
            signInCheck,
            speechCheck,
            ttsCheck,
            reminderCheck,
            appLaunchCheck
        )
    }

    fun classifyDiagnosticErrorCategory(
        aiDiagnostic: AiDiagnostic?,
        syncSummary: SyncStatusSummary,
        speechState: SpeechRecognitionState,
        wakeStatus: WakeServiceStatus,
        uiErrorMessage: String?
    ): String? {
        if (aiDiagnostic != null && !aiDiagnostic.isLiveGemini) {
            return "AI_${aiDiagnostic.code.name}"
        }
        if (speechState is SpeechRecognitionState.Error) {
            return "SPEECH_RECOGNITION_ERROR"
        }
        if (!uiErrorMessage.isNullOrBlank()) {
            return when {
                uiErrorMessage.contains("microphone", ignoreCase = true) ||
                    uiErrorMessage.contains("permission", ignoreCase = true) -> "PERMISSION_REQUIRED"
                uiErrorMessage.contains("network", ignoreCase = true) ||
                    uiErrorMessage.contains("offline", ignoreCase = true) -> "NETWORK_UNAVAILABLE"
                uiErrorMessage.contains("speech", ignoreCase = true) ||
                    uiErrorMessage.contains("voice", ignoreCase = true) -> "VOICE_PIPELINE_ERROR"
                uiErrorMessage.contains("alarm", ignoreCase = true) ||
                    uiErrorMessage.contains("reminder", ignoreCase = true) -> "REMINDER_SCHEDULING_ERROR"
                else -> "UI_OPERATION_NOTICE"
            }
        }
        if (!syncSummary.lastErrorMessage.isNullOrBlank()) {
            return if (syncSummary.lastErrorMessage.contains("offline", ignoreCase = true)) {
                "SYNC_OFFLINE_QUEUED"
            } else {
                "CLOUD_SYNC_ERROR"
            }
        }
        if (wakeStatus == WakeServiceStatus.PERMISSION_MISSING) {
            return "WAKE_MIC_PERMISSION_MISSING"
        }
        if (wakeStatus == WakeServiceStatus.BATTERY_OPTIMIZATION_RESTRICTED) {
            return "WAKE_BATTERY_RESTRICTED"
        }
        if (wakeStatus == WakeServiceStatus.ERROR) {
            return "WAKE_SERVICE_ERROR"
        }
        return null
    }

    private fun sanitizeCategory(raw: String): String {
        val clean = raw.trim().uppercase(Locale.ROOT)
            .replace(Regex("[^A-Z0-9_\\-]"), "_")
            .take(64)
        return clean.ifBlank { "NONE" }
    }

    private fun sanitizeIdentifier(raw: String): String {
        val clean = raw.trim()
            .replace(Regex("[^A-Za-z0-9_\\-.]"), "")
            .take(64)
        return clean.ifBlank { "UNKNOWN" }
    }

    private fun hasPermission(context: Context, permission: String): Boolean {
        return try {
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
    }
}
