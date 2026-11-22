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
import com.example.data.model.AuthState
import com.example.data.model.SyncStatusSummary
import com.example.data.model.UserProfile
import com.example.domain.ai.AiDiagnostic
import com.example.domain.speech.SpeechRecognitionState
import com.example.domain.wake.WakeServiceStatus
import com.google.firebase.FirebaseApp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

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
    val voiceSpeechState: String = "Idle",
    val wakeServiceStatus: String = WakeServiceStatus.DISABLED.name,
    val ttsEngineMode: String = "DEVICE_SYSTEM",
    val voiceConversationEnabled: Boolean = false,
    val spokenResponseEnabled: Boolean = true,
    val pendingRemindersCount: Int = 0,
    val activeTimersCount: Int = 0,
    val reminderNotificationsEnabled: Boolean = true,
    val globalNotificationsPaused: Boolean = false,
    val firebaseInitialized: Boolean = false,
    val appCheckProvider: String = "UNINITIALIZED",
    val appCheckDebugTokenConfigured: Boolean = false,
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
    val lastErrorTimestampMillis: Long? = null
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
            appendLine("[Permissions & Notifications]")
            appendLine("RECORD_AUDIO: ${grantedLabel(recordAudioGranted)}")
            appendLine("POST_NOTIFICATIONS: ${grantedLabel(postNotificationsGranted)}")
            appendLine("READ_CONTACTS: ${grantedLabel(readContactsGranted)}")
            appendLine("READ_CALENDAR: ${grantedLabel(readCalendarGranted)}")
            appendLine("OS Notifications Enabled: $osNotificationsEnabled")
            appendLine("Can Schedule Exact Alarms: $canScheduleExactAlarms")
            appendLine("Battery Optimization Exempt: $ignoringBatteryOptimizations")
            appendLine()
            appendLine("[Voice & Wake Service]")
            appendLine("Speech State: $voiceSpeechState")
            appendLine("Wake Service Status: $wakeServiceStatus")
            appendLine("TTS Engine Mode: $ttsEngineMode")
            appendLine("Voice Conversation Mode: $voiceConversationEnabled")
            appendLine("Spoken Responses Enabled: $spokenResponseEnabled")
            appendLine()
            appendLine("[Reminders & Timers]")
            appendLine("Pending Reminders Count: $pendingRemindersCount")
            appendLine("Active Timers Count: $activeTimersCount")
            appendLine("Reminder Notifications Enabled: $reminderNotificationsEnabled")
            appendLine("Global Notifications Paused: $globalNotificationsPaused")
            appendLine()
            appendLine("[Firebase, App Check & Sync]")
            appendLine("Firebase Initialized: $firebaseInitialized")
            appendLine("App Check Provider: $appCheckProvider")
            appendLine("App Check Debug Token Injected: $appCheckDebugTokenConfigured")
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
        nowMillis: Long = System.currentTimeMillis()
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
            is SpeechRecognitionState.Starting -> "STARTING"
            is SpeechRecognitionState.Listening -> "LISTENING"
            is SpeechRecognitionState.Processing -> "PROCESSING"
            is SpeechRecognitionState.Success -> "RESULT_READY"
            is SpeechRecognitionState.Error -> "ERROR"
        }

        val authMode = when (authState) {
            is AuthState.SignedIn -> "SIGNED_IN"
            AuthState.SigningIn -> "SIGNING_IN"
            AuthState.Guest -> "GUEST"
            is AuthState.Error -> "AUTH_ERROR"
        }

        val safeCategory = sanitizeCategory(lastErrorCategory)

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
            wakeServiceStatus = wakeStatus.name,
            ttsEngineMode = profile.ttsEngineMode,
            voiceConversationEnabled = profile.voiceConversationEnabled,
            spokenResponseEnabled = profile.spokenResponseEnabled,
            pendingRemindersCount = pendingRemindersCount.coerceAtLeast(0),
            activeTimersCount = activeTimersCount.coerceAtLeast(0),
            reminderNotificationsEnabled = profile.reminderNotificationsEnabled,
            globalNotificationsPaused = profile.globalNotificationsPaused,
            firebaseInitialized = firebaseInit || appCheckStatus.firebaseInitialized,
            appCheckProvider = appCheckStatus.providerName,
            appCheckDebugTokenConfigured = appCheckStatus.debugTokenProvided,
            authMode = authMode,
            syncState = syncSummary.state.name,
            pendingSyncChangesCount = syncSummary.pendingChangesCount.coerceAtLeast(0),
            syncConflictCount = syncConflictCount.coerceAtLeast(0),
            isNetworkOnline = isNetworkOnline,
            aiConnectionStatus = latestAiDiagnostic?.code?.name ?: if (!firebaseInit && !appCheckStatus.firebaseInitialized) {
                "FIREBASE_UNINITIALIZED"
            } else {
                "READY_UNVERIFIED"
            },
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
            lastErrorTimestampMillis = lastErrorTimestampMillis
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

    private fun hasPermission(context: Context, permission: String): Boolean {
        return try {
            ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
        } catch (_: Exception) {
            false
        }
    }
}
